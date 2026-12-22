#!/usr/bin/env bash
# 덤프 복구 리허설 — "이 백업으로 정말 되돌릴 수 있는가"를 실제로 확인한다(docs/OPS-MANUAL.md 4절).
#
# 하는 일: 덤프 하나를 운영 Postgres 안의 **임시 데이터베이스**에 복원하고, 핵심 테이블의 행 수를
#          운영 DB 와 나란히 보여 준 뒤 임시 데이터베이스를 지운다. 운영 데이터베이스(maildb)는
#          읽기만 한다 — 이 스크립트는 maildb 에 아무것도 쓰지 않는다.
# 주의:   복원하는 동안 DB 크기만큼 디스크와 CPU 를 쓴다. 발송이 없는 시간에 돌릴 것.
#          디스크 여유가 MIN_FREE_MB 보다 적으면 시작하지 않는다.
#
# 사용:   db-restore-check.sh [덤프 파일]      (생략하면 BACKUP_DIR 의 가장 최근 덤프)
#
# 환경변수(전부 선택): APP_DIR, COMPOSE_FILE, BACKUP_DIR, MIN_FREE_MB, DB_NAME, DB_USER — db-backup.sh 와 같다.
set -euo pipefail

APP_DIR="${APP_DIR:-$HOME/mail-platform}"
COMPOSE_FILE="${COMPOSE_FILE:-$APP_DIR/docker-compose.prod.yml}"
BACKUP_DIR="${BACKUP_DIR:-$HOME/db-backups}"
MIN_FREE_MB="${MIN_FREE_MB:-5120}"
DB_NAME="${DB_NAME:-maildb}"
DB_USER="${DB_USER:-maildb}"

# 행 수를 비교할 테이블 — 잃으면 안 되는 것들(계정·결제 원장·수신거부·캠페인)
TABLES="workspaces users payments workspace_subscriptions contacts suppressions campaigns mail_messages"

log() { echo "$(date '+%F %T') db-restore-check: $*"; }
fail() { log "실패 — $*" >&2; exit 1; }
compose() { docker compose -f "$COMPOSE_FILE" "$@"; }
psql_in() { compose exec -T postgres psql -U "$DB_USER" -d "$1" -At -v ON_ERROR_STOP=1 -c "$2"; }

dump="${1:-$(ls -1t "$BACKUP_DIR"/maildb-*.dump 2>/dev/null | head -1)}"
[ -n "$dump" ] && [ -f "$dump" ] || fail "덤프 파일을 찾지 못했다(BACKUP_DIR=$BACKUP_DIR)"

free_mb="$(df -Pm "$BACKUP_DIR" | awk 'NR==2 {print $4}')"
[ "${free_mb:-0}" -ge "$MIN_FREE_MB" ] || fail "디스크 여유 ${free_mb}MB < ${MIN_FREE_MB}MB — 복원하지 않는다"

# 임시 데이터베이스 이름 — 운영 DB 와 절대 겹치지 않게 접두어 + 시각
scratch="restore_check_$(date '+%Y%m%d%H%M%S')"
[ "$scratch" != "$DB_NAME" ] || fail "임시 데이터베이스 이름이 운영 DB 와 같다"

cleanup() {
  compose exec -T postgres dropdb -U "$DB_USER" --if-exists "$scratch" >/dev/null 2>&1 || true
}
trap cleanup EXIT

log "덤프: $(basename "$dump") ($(du -m "$dump" | awk '{print $1}')MB) → 임시 DB '$scratch' 에 복원"
compose exec -T postgres createdb -U "$DB_USER" "$scratch" || fail "임시 데이터베이스를 만들지 못했다"

started="$(date +%s)"
# --no-owner: 역할이 달라도 복원되게. --exit-on-error: 첫 오류에서 멈춘다(조용한 반쪽 복원 방지)
compose exec -T postgres pg_restore -U "$DB_USER" -d "$scratch" --no-owner --exit-on-error < "$dump" \
  || fail "pg_restore 가 실패했다 — 이 덤프로는 복구할 수 없다"
elapsed="$(( $(date +%s) - started ))"

printf '\n%-26s %12s %12s\n' "테이블" "운영(지금)" "복원본"
ok=1
for t in $TABLES; do
  live="$(psql_in "$DB_NAME" "select count(*) from $t" 2>/dev/null || echo '?')"
  restored="$(psql_in "$scratch" "select count(*) from $t" 2>/dev/null || echo '없음')"
  printf '%-26s %12s %12s\n' "$t" "$live" "$restored"
  case "$restored" in ''|*[!0-9]*) ok=0;; esac
done
version="$(psql_in "$scratch" "select version from flyway_schema_history where version is not null order by installed_rank desc limit 1" 2>/dev/null || echo '?')"
printf '\n복원본의 스키마 버전(Flyway): V%s\n' "$version"
echo "복원 소요: ${elapsed}초 — 실제 복구 때 서비스가 멈춰 있을 시간의 하한이다."
echo "행 수는 덤프 시점과 지금의 차이만큼 다를 수 있다(복원본이 조금 적은 것이 정상)."

[ "$ok" -eq 1 ] || fail "복원본에 없는 테이블이 있다 — 덤프를 믿을 수 없다"
log "성공 — 이 덤프는 복원된다. 임시 DB '$scratch' 를 지운다"
