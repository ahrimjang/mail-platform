#!/usr/bin/env bash
# 운영 DB 일일 덤프 — 서버 cron 이 돌린다(설치·점검은 docs/OPS-MANUAL.md 4절).
#
# 하는 일: 운영 Postgres 컨테이너에서 pg_dump(custom 포맷, 압축 포함)를 떠서 서버 디스크에 두고,
#          최근 KEEP 개만 남긴다. 추가 비용은 없다.
# 한계:   덤프가 DB 와 같은 디스크에 있다 — 디스크·인스턴스가 죽으면 같이 사라진다.
#          그 경우의 복구 수단은 Lightsail 스냅샷이다. 이 덤프는 "실수로 지웠다·잘못 고쳤다"처럼
#          서버는 멀쩡한데 데이터만 되돌려야 할 때를 위한 것이다.
#
# 안전장치:
#   - 남은 디스크가 MIN_FREE_MB 보다 적으면 뜨지 않는다(백업이 디스크를 채워 서비스를 멈추면 안 된다)
#   - 임시 파일에 뜬 뒤 읽을 수 있는 덤프인지 확인하고 나서야 이름을 바꾼다(반쪽 파일이 백업으로 남지 않게)
#   - 새 덤프가 확인된 뒤에만 오래된 것을 지운다
#   - 동시에 두 번 돌지 않는다(flock)
#
# 환경변수(전부 선택):
#   APP_DIR       저장소 위치                (기본 ~/mail-platform)
#   COMPOSE_FILE  compose 파일               (기본 $APP_DIR/docker-compose.prod.yml)
#   BACKUP_DIR    덤프를 둘 곳               (기본 ~/db-backups)
#   KEEP          남길 개수                  (기본 7)
#   MIN_FREE_MB   이보다 여유가 적으면 중단  (기본 5120 = 5GB)
#   DB_NAME / DB_USER                        (기본 maildb / maildb)
set -euo pipefail

APP_DIR="${APP_DIR:-$HOME/mail-platform}"
COMPOSE_FILE="${COMPOSE_FILE:-$APP_DIR/docker-compose.prod.yml}"
BACKUP_DIR="${BACKUP_DIR:-$HOME/db-backups}"
KEEP="${KEEP:-7}"
MIN_FREE_MB="${MIN_FREE_MB:-5120}"
DB_NAME="${DB_NAME:-maildb}"
DB_USER="${DB_USER:-maildb}"

log() { echo "$(date '+%F %T') db-backup: $*"; }
fail() { log "실패 — $*" >&2; exit 1; }

case "$KEEP" in ''|*[!0-9]*|0) fail "KEEP 은 1 이상의 정수여야 한다: '$KEEP'";; esac

umask 077                      # 덤프에는 회원 이메일·수신자 주소가 들어 있다 — 본인만 읽게
mkdir -p "$BACKUP_DIR"

# 동시에 두 번 돌지 않게(cron 이 겹치거나 수동 실행과 겹칠 때)
if command -v flock >/dev/null 2>&1; then
  exec 9>"$BACKUP_DIR/.lock"
  flock -n 9 || fail "다른 백업이 돌고 있다"
fi

compose() { docker compose -f "$COMPOSE_FILE" "$@"; }

free_mb="$(df -Pm "$BACKUP_DIR" | awk 'NR==2 {print $4}')"
if [ "${free_mb:-0}" -lt "$MIN_FREE_MB" ]; then
  fail "디스크 여유 ${free_mb}MB < ${MIN_FREE_MB}MB — 덤프를 뜨지 않는다(디스크부터 확인할 것)"
fi

stamp="$(date '+%Y%m%d-%H%M%S')"
partial="$BACKUP_DIR/.maildb-$stamp.dump.partial"
final="$BACKUP_DIR/maildb-$stamp.dump"
trap 'rm -f "$partial"' EXIT

# -T: cron 에는 TTY 가 없다. -Fc: pg_restore 로 골라 복원할 수 있는 포맷(자체 압축)
compose exec -T postgres pg_dump -U "$DB_USER" -d "$DB_NAME" -Fc > "$partial" \
  || fail "pg_dump 가 실패했다"

[ -s "$partial" ] || fail "덤프가 비어 있다"
# 목차를 읽을 수 있어야 온전한 덤프다(중간에 끊긴 파일은 여기서 걸린다)
compose exec -T postgres pg_restore --list < "$partial" > /dev/null \
  || fail "덤프를 읽을 수 없다(손상) — 기존 백업은 그대로 둔다"

mv "$partial" "$final"
trap - EXIT
size_mb="$(du -m "$final" | awk '{print $1}')"

# 새 덤프가 확인된 뒤에만 오래된 것을 지운다 — 최신 KEEP 개 유지
ls -1t "$BACKUP_DIR"/maildb-*.dump 2>/dev/null | tail -n +"$((KEEP + 1))" | while read -r old; do
  rm -f -- "$old"
  log "오래된 덤프 삭제: $(basename "$old")"
done

count="$(ls -1 "$BACKUP_DIR"/maildb-*.dump 2>/dev/null | wc -l | tr -d ' ')"
log "완료 — $(basename "$final") (${size_mb}MB), 보관 ${count}/${KEEP}개, 디스크 여유 ${free_mb}MB"
