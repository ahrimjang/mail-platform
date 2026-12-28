# 운영 매뉴얼

Outpace 운영의 일상 절차서. 장애 이력·진단 런북은 [OPS-LOG.md](OPS-LOG.md), 확장 계획은
[ROADMAP-scale.md](ROADMAP-scale.md). 여기는 "평소에 뭘 보고, 뭘 어떻게 하는가"만 담는다.

## 1. 접속 정보

| 대상 | 방법 |
|---|---|
| 서비스 | https://outpacemail.com (Cloudflare → nginx 443) |
| 서버 SSH | `ssh -i ~/.ssh/LightsailDefaultKey-ap-northeast-2.pem ubuntu@<서버-IP>` |
| Grafana | SSH 터널 후 http://localhost:3000 (admin / `.env`의 `GRAFANA_ADMIN_PASSWORD`) |
| 발송 메일 확인 | SES 실발송 — 본인 주소로 테스트 발송해 받은편지함에서 확인 (MailHog 은 2026-09 SES 전환 후 제거) |
| DB | 서버에서 `docker compose -f docker-compose.prod.yml exec postgres psql -U maildb maildb` |
| **운영 콘솔** | https://outpacemail.com/ops — `APP_PLATFORM_OPERATORS` 에 등록된 계정으로 로그인하면 상단 네비에 "운영" 이 뜬다. 워크스페이스 정지/해제·플랜 조정·API 키 폐기·전 테넌트 캠페인 검색/중단·운영 신호·감사 로그 (2026-09-11부터, psql 대체) |

SSH 터널(모니터링용 포트 묶음) — PC에서 창을 열어둔 동안만 유효:

```bash
ssh -i C:\Users\user\.ssh\LightsailDefaultKey-ap-northeast-2.pem -L 3000:localhost:3000 -L 5432:localhost:5432 ubuntu@<서버-IP>
```

시크릿 소재: 서버 `~/mail-platform/.env`(chmod 600) · TLS 인증서 `~/mail-platform/certs/` ·
SSH 키와 Origin 인증서 사본은 PC `C:\Users\user\.ssh\`. **어느 것도 저장소에 커밋 금지.**

## 2. 모니터링 — 어디서 무엇을 보나

### 매일 1분 (습관)

- **Grafana "메일 플랫폼" 대시보드**: 발송 처리량·실패율·큐 깊이가 평소 모양인지
- **가입/발송 이상 징후**: 대시보드 급증(어뷰즈 가능성)이나 급감(장애 가능성) 모두 신호

### 매주

- **SES 콘솔 → Account dashboard → Reputation**: 바운스율(경고 5%/정지 10%)·컴플레인율(0.1%).
  플랫폼 전체 평판이므로 여기가 나빠지면 모든 테넌트가 영향받는다
- **AWS Budgets**: $40 예산 대비 소진 추이 (80%/100% 이메일 알림이 오면 즉시 원인 확인)
- **Lightsail 콘솔 → Metrics**: CPU burst capacity 잔고 — 지속 소모 중이면 부하 원인 조사
- **서버 자원**: `free -h`(available 500MB↑, 스왑 사용 500MB↓), `df -h /`(80%↓),
  `docker stats --no-stream`(LIMIT 근접 컨테이너 없는지)

### 알림으로 오는 것 (능동 확인 불필요)

- AWS Budgets 80%/100% 초과 — 이메일
- **CloudWatch 경보 3종**(2026-09-10 설정, 서울 리전) — SNS 주제 `outpace-alarms` → 이메일.
  경보·회복(OK) 둘 다 온다. 누락 데이터는 "정상" 처리라 발송이 없는 날엔 조용하다.

  | 경보 | 지표 (AWS/SES 계정 지표) | 조건 | 뜻 |
  |---|---|---|---|
  | SES 바운스율 3% 초과 | `Reputation.BounceRate` 최대/1h | > 0.03 | SES 경고선 5%·정지선 10% 전의 여유 |
  | SES 컴플레인율 초과 | `Reputation.ComplaintRate` 최대/1h | > 0.0008 | SES 경고선 0.1%·정지선 0.5% 전의 여유 |
  | SES 일일 발송 폭주 | `Send` 합계/1d | > 40,000 | 일 할당량 50,000 의 80% — 어뷰즈·루프 감지 |

  **경보 메일이 오면**: 콘솔 `수신자 → 억제 목록`에서 최근 사유별 급증을 확인 → 원인
  워크스페이스를 특정해 5절 "특정 워크스페이스만 발송 정지" → 명단 출처를 사용자에게
  묻는다. 바운스율이 5% 를 넘어가면 5절의 "워커만 정지"로 먼저 멈추고 조사한다.
  ⚠️ 주제 두 개를 혼동하지 말 것 — `outpace-ses-notifications` 는 SES → 우리 웹훅 전용이다.
- **DLQ 유입**(2026-09-10부터 자동 처리) — 발송 잡이 재시도 3회를 소진해 `mail.send.dlq` 로
  빠지면 워커의 DLQ 리스너가 메시지를 FAILED 로 확정하고 캠페인 완료 판정을 돌린 뒤,
  해당 워크스페이스에 **인앱 알림**(캠페인당 1시간에 1회)을 보낸다. 팬아웃 잡이 빠지면
  알림만(상태 복구는 스위퍼 몫). 운영자가 볼 곳: 워커 로그의 `DLQ:` ERROR, 지표
  `mail_dlq_received_total{type=send|fanout|unknown}`(Grafana — 0 보다 크면 조사),
  RabbitMQ UI 의 `mail.send.dlq` 깊이(리스너가 소비하므로 평소 0 이어야 한다).
- **복구 스위퍼**(2026-09-10부터, 워커 60초 주기) — "claim 에 이긴 뒤 죽은" 고착을 자동으로
  걷는다: 10분 넘게 EXPANDING 인 캠페인은 QUEUED 로 되돌려 팬아웃 재발행(이미 만든
  메시지 뒤부터 재개), 릴리스됐는데 잡이 없는 QUEUED 는 팬아웃 재발행 또는(메시지가
  하나도 없으면) CANCELED, 10분 넘게 PENDING/SENDING 인 메시지는 재발행(한 번에 200건).
  지표 `mail_recovery_total{kind}` — **0 이 아닌 값이 반복되면 무언가 계속 죽고 있다는
  뜻**이니 워커 로그의 `복구:` WARN 으로 원인을 본다. 스위퍼 자체는 상태를 새로 만들지
  않고 재발행만 하므로 오탐이어도 발송 결과는 바뀌지 않는다(중복 잡은 claim 에서 진다).

### 공개 페이지 방문 수 보기 (2026-12-28)

프론트(nginx) 컨테이너의 접속 기록을 날짜·경로·유입 경로(`?ref=`)별로 센다. 새로 수집하는 것은 없고, 접속 주소는 읽지도 출력하지도 않는다.

```bash
bash ~/mail-platform/docs/ops/visit-stats.sh        # 남아 있는 기록 전부
bash ~/mail-platform/docs/ops/visit-stats.sh 14d    # 최근 14일
```

- 칸의 수는 `사람/전체` **요청 수**다(순방문자 아님). "사람"은 사용자 에이전트가 봇·수집기·점검 도구로 보이는 것을 뺀 수 — 완전히 걸러지지는 않으니 자릿수(수십·수백·수천)만 본다.
- 세는 경로: `/`, `/makers`, `/pricing`, `/pricing/calculator`, `/guide/*`, `/tools/*`, `/developers`, `/signup`. 응답이 200·304 인 GET 만.
- **맨 위의 "기록 범위"를 먼저 본다.** 접속 기록은 컨테이너 로그에만 있다(nginx 기본 설정 — 파일로 따로 남기지 않는다). 그래서 **프론트 컨테이너가 다시 만들어지면 그 전 기록은 사라진다** — 프론트가 바뀐 배포마다 그렇다. 며칠에 한 번 배포하는 동안에는 "마지막 프론트 배포 이후"의 수만 볼 수 있다.
- 기간을 이어서 보려면 배포 전에 한 번 돌려 결과를 남겨 둔다: `bash ~/mail-platform/docs/ops/visit-stats.sh >> ~/visit-stats.log`.
- 반대로 배포가 오래 없으면 컨테이너 로그가 계속 쌓인다(로그 크기 상한 설정이 compose 에 없다 — 서버의 Docker 기본 설정을 따른다). 디스크가 걱정되면 `docker inspect --format '{{.LogPath}}' mail-platform-prod-front-1 | xargs sudo ls -lh` 로 크기를 본다.
- 접속 기록을 배포와 무관하게 보관하거나 크기 상한을 두는 것은 디스크·보관 기간에 관한 결정이라 따로 정한다(아직 하지 않았다).

## 3. 배포

**master 에 푸시하면 배포된다**([deploy.yml](../.github/workflows/deploy.yml)). GitHub 러너가 이미지 3종
(api·worker·front)을 빌드해 ghcr 에 올리고, 서버에 SSH 로 들어가 `git reset --hard origin/master` →
`docker compose pull api worker front` → `up -d --no-build` 를 실행한다. **서버에서는 빌드하지 않는다**
(4GB 노드에서 빌드가 운영 컨테이너와 메모리를 다퉜다 — OPS-LOG 1호).

- **배포되지 않는 푸시**: `**.md`, `docs/**`, `loadtest/**`, `jenkins/**`, `Jenkinsfile`, `.claude/**` 만 바뀐 푸시.
  이 경우 서버의 저장소도 갱신되지 않는다 — `docs/ops/` 의 스크립트를 바로 쓰려면 서버에서 `git pull`.
- **배포 중 영향**: api 컨테이너가 교체되는 약 1분(최악 7분) 동안 `/api/*` 가 502 다 — 추적 픽셀·클릭·수신거부도
  포함된다. 하루에 여러 번 나가면 그만큼 반복되므로 묶어서 내보낸다.
- **확인**: `gh run watch` 로 워크플로 성공 → `curl https://outpacemail.com/api/health` 가 200 으로 돌아오는지.
  워크플로 마지막의 `docker compose ps` 출력에서 컨테이너가 교체됐는지 볼 수 있다.
- **코드 변경 없이 다시 배포**(Actions 변수·시크릿만 바꿨을 때): Actions → deploy → Run workflow(master).
- 설정(`.env`)만 바꿨을 때는 서버에서 `docker compose -f docker-compose.prod.yml up -d` (해당 컨테이너만 재생성).
  `docker-compose.prod.yml` 의 환경변수 기본값이 바뀐 배포는 그 서비스가 재생성된다(Kafka·Postgres 포함).
- 프론트 env(`GOOGLE_CLIENT_ID`, 검색엔진 소유 확인 값)는 **빌드 시점 주입** — Actions 변수를 바꾸고 다시 배포한다.
  프론트 빌드는 구글 로그인이 켜진 조건으로 돈다. 로컬에서 미리 볼 때는 `VITE_GOOGLE_CLIENT_ID=dummy npm run build`.
- DB 마이그레이션(Flyway V*)은 api 기동 시 자동 적용 — 파괴적 마이그레이션은 덤프·스냅샷 확인 후(4절).
- 빌드가 외부 저장소(Maven Central 등)의 일시 거부(429)로 깨지면 코드 문제가 아니다 — 실패한 실행을 다시 돌린다.

**롤백** — 두 가지 방법이 있다.

1. **되돌리는 커밋을 푸시**(기본): `git revert <해시>` → 푸시. 평소 배포와 같은 경로라 가장 안전하다. 빌드 시간만큼 걸린다.
2. **이전 이미지 태그로 즉시**(빌드를 기다릴 수 없을 때): 이미지마다 커밋 해시 태그가 ghcr 에 남아 있다.
   서버에서 직전 정상 커밋의 태그를 받아 `latest` 로 다시 붙이고 올린다.

```bash
cd ~/mail-platform
SHA=<직전 정상 커밋의 전체 해시>
for s in api worker front; do
  docker pull ghcr.io/ahrimjang/mail-platform-$s:$SHA
  docker tag  ghcr.io/ahrimjang/mail-platform-$s:$SHA ghcr.io/ahrimjang/mail-platform-$s:latest
done
docker compose -f docker-compose.prod.yml up -d --no-build
```

   - 이 방법은 **다음 배포가 다시 덮어쓴다** — 급한 불을 끈 뒤 반드시 1번(되돌리는 커밋)으로 저장소를 맞춘다.
   - **마이그레이션이 이미 적용된 뒤의 롤백**: 스키마는 되돌아가지 않는다. 지금까지의 마이그레이션은 전부 추가형
     (테이블·열 추가)이라 옛 코드가 새 스키마에서 그대로 돈다. 열을 지우거나 바꾸는 마이그레이션을 넣는 날에는
     이 전제가 깨지므로 그 배포는 롤백 계획을 따로 적는다.
   - 롤백한 사실과 이유를 [OPS-LOG.md](OPS-LOG.md) 에 남긴다.

### 오래된 배포 이미지 정리 (2026-12-24)

배포마다 이미지 3종(api·worker·front)에 커밋 해시 태그가 하나씩 쌓인다. `prune-images` 워크플로
([.github/workflows/prune-images.yml](../.github/workflows/prune-images.yml))가 최근 20개만 남기고 지운다.
**지운 버전으로는 위 2번(이미지 태그 롤백)을 할 수 없고, 되돌릴 방법이 없다.**

- **기본은 dry-run** — 매주 월요일 자동 실행과 수동 실행 모두 "남김 / 지움" 목록만 실행 로그에 찍고 아무것도 지우지 않는다.
- **처음에는 목록부터 본다**: Actions → prune-images → Run workflow(mode = dry-run) → 로그에서 이미지별로 지워질 태그와 날짜를 확인.
- **실제로 지우려면** 둘 중 하나: 수동 실행에서 mode 를 `delete` 로 고르거나(그 한 번만), 저장소 변수 `IMAGE_PRUNE_MODE=delete` 를 둔다(주간 자동 실행도 지운다).
- **절대 지우지 않는 것**: `latest` 가 붙은 버전(운영이 쓰는 이미지), 최근 20개, 만든 지 7일이 안 된 버전, 저장소 변수 `IMAGE_PRUNE_PROTECT`(쉼표로 구분한 태그)에 적은 버전, 그리고 남기는 버전이 가리키는 하위 매니페스트.
- 특정 커밋으로 돌아갈 일이 있을 것 같으면 그 커밋 해시를 `IMAGE_PRUNE_PROTECT` 에 적어 둔다.
- 보관 개수는 저장소 변수 `IMAGE_PRUNE_KEEP`(기본 20, 5 미만은 거부).
- `latest` 를 못 찾거나 이미지 구성을 읽지 못한 이미지는 건드리지 않고 실행이 실패로 끝난다.

## 4. 백업과 복구

- **자동**: Lightsail 일일 스냅샷(03:00 KST 무렵) — 디스크 전체(DB·업로드·인증서·.env 포함)
- **복구**: Lightsail 콘솔 → Snapshots → 해당 시점 → "Create new instance" → 고정 IP를 새
  인스턴스로 재연결(Cloudflare 는 IP 그대로라 무변경). 데이터는 스냅샷 시점으로 돌아간다
- **수동 DB 덤프**(파괴적 작업 직전 보험):

```bash
docker compose -f docker-compose.prod.yml exec postgres pg_dump -U maildb maildb | gzip > ~/maildb-$(date +%F).sql.gz
```

### 4.1 두 가지 백업의 역할 (2026-12-22)

| | Lightsail 스냅샷 | DB 일일 덤프 (`docs/ops/db-backup.sh`) |
|---|---|---|
| 담는 것 | 디스크 전체(DB·업로드·인증서·`.env`) | Postgres `maildb` 하나 |
| 두는 곳 | AWS(서버 밖) | **서버 디스크**(`~/db-backups`, 최근 7개) |
| 쓰는 때 | 서버·디스크가 죽었을 때 | 서버는 멀쩡한데 데이터만 되돌려야 할 때(실수로 삭제·잘못된 수정·마이그레이션 사고) |
| 되돌리는 범위 | 서버 전체를 스냅샷 시점으로 | DB 전체, 또는 테이블을 골라서 |
| 비용 | 스냅샷 용량 요금 | 없음(디스크 일부 사용) |

**덤프는 스냅샷을 대신하지 못한다** — 같은 디스크에 있으므로 디스크 장애에는 같이 사라진다. 서버 밖에도
덤프를 두려면 S3 등 외부 저장소가 필요하고 요금이 붙는다(미도입 — 결정 사항).

### 4.2 일일 덤프 설치 (서버에서 한 번)

스크립트는 저장소에 있고(`git reset --hard` 로 배포 때마다 최신이 된다), cron 등록만 서버에서 한다.

```bash
# 1) 한 번 손으로 돌려 본다 — "완료 — maildb-….dump (NNMB), 보관 1/7개" 가 나와야 한다
bash ~/mail-platform/docs/ops/db-backup.sh

# 2) cron 등록 — 매일 03:30 (보존 작업 04:30, 스냅샷 03:00 무렵과 겹치지 않게)
crontab -e
30 3 * * * bash $HOME/mail-platform/docs/ops/db-backup.sh >> $HOME/db-backups/backup.log 2>&1
```

- 보관 개수·위치는 환경변수로 바꾼다: `KEEP=14 BACKUP_DIR=/data/db-backups bash …/db-backup.sh`
- 디스크 여유가 5GB(`MIN_FREE_MB`) 아래면 덤프를 뜨지 않고 실패로 끝난다 — 백업이 디스크를 채워 서비스를 멈추지 않게.
- 덤프에는 회원 이메일·수신자 주소·결제 원장이 들어 있다. 디렉터리는 본인만 읽게 만들어지며(`umask 077`),
  서버 밖으로 옮길 때는 암호화한다.
- **점검**(주 1회, 일일 보고 항목): `tail -3 ~/db-backups/backup.log` 에 어제 날짜의 "완료"가 있는가,
  `ls -lh ~/db-backups` 의 파일 크기가 갑자기 줄지 않았는가.

### 4.3 복구 리허설 — 덤프가 정말 복원되는가

"백업이 있다"와 "복구할 수 있다"는 다르다. 분기에 한 번, 그리고 큰 마이그레이션 전에 돌린다.

```bash
bash ~/mail-platform/docs/ops/db-restore-check.sh            # 가장 최근 덤프
bash ~/mail-platform/docs/ops/db-restore-check.sh ~/db-backups/maildb-20261222-033000.dump
```

덤프를 운영 Postgres 안의 **임시 데이터베이스**(`restore_check_…`)에 복원하고, 핵심 테이블(계정·결제 원장·
수신거부·캠페인)의 행 수를 운영 DB 와 나란히 보여 준 뒤 임시 데이터베이스를 지운다. 운영 DB(`maildb`)에는
쓰지 않는다. 복원하는 동안 DB 크기만큼 디스크와 CPU 를 쓰므로 발송이 없는 시간에 돌린다.
출력의 "복원 소요 N초"가 실제 복구 때 서비스가 멈춰 있을 시간의 하한이다 — 결과를 [OPS-LOG.md](OPS-LOG.md) 에 적어 둔다.

### 4.4 실제로 되돌려야 할 때

**경우 A — 데이터만 되돌린다(서버는 정상).** 순서를 지킨다: 쓰기를 멈추고 → 지금 상태를 한 번 더 뜨고 → 복원한다.

```bash
cd ~/mail-platform
docker compose -f docker-compose.prod.yml stop api worker          # 쓰기 중단(사이트는 정적 페이지만 뜬다)
bash docs/ops/db-backup.sh                                         # 되돌리기 직전 상태도 남긴다
docker compose -f docker-compose.prod.yml exec -T postgres psql -U maildb -d postgres \
  -c "alter database maildb rename to maildb_broken_$(date +%Y%m%d)"
docker compose -f docker-compose.prod.yml exec -T postgres createdb -U maildb maildb
docker compose -f docker-compose.prod.yml exec -T postgres pg_restore -U maildb -d maildb --no-owner --exit-on-error \
  < ~/db-backups/maildb-YYYYMMDD-HHMMSS.dump
docker compose -f docker-compose.prod.yml start api worker
```

- 옛 DB 는 지우지 않고 이름만 바꿔 둔다 — 복원이 잘못됐으면 이름을 되돌리면 된다. 확인이 끝난 뒤 `dropdb`.
- 덤프 시점 이후의 변경(가입·결제·수신거부·발송 기록)은 사라진다. **수신거부가 되살아나면 법적 문제**가 되므로,
  되돌린 구간의 수신거부는 `maildb_broken_…` 의 `suppressions`·`list_unsubscribes` 에서 꺼내 다시 넣는다.
- 테이블 하나만 필요하면 전체를 덮지 말고 임시 DB 에 복원해 필요한 행만 옮긴다(`pg_restore -t 테이블`).

**경우 B — 서버가 죽었다.** 위 "복구"의 Lightsail 스냅샷 절차. 새 인스턴스가 뜬 뒤 스냅샷 이후의 덤프가
어딘가(외부 보관)에 있다면 경우 A 로 더 최근 시점까지 되돌린다 — 지금은 외부 보관이 없으므로 스냅샷 시점이 끝이다.

**스냅샷 복구 리허설**(새 인스턴스를 실제로 띄워 보기)은 아직 해 본 적이 없다. 임시 인스턴스는 시간 단위로
요금이 붙으므로 실행 전 승인이 필요하다. 절차: 스냅샷 → "Create new instance"(같은 플랜) → 고정 IP 는
옮기지 않는다 → 새 인스턴스의 공인 IP 로 SSH → `docker compose -f docker-compose.prod.yml ps` 와
`curl -s localhost/api/health` 확인 → `db-restore-check.sh` 대신 `psql` 로 계정·결제 건수 확인 →
**워커는 띄우지 않는다**(예약 캠페인이 임시 인스턴스에서 실제로 발송될 수 있다: 기동 전에
`docker compose … stop worker`) → 확인 후 인스턴스 삭제. 소요 시간과 결과를 OPS-LOG 에 남긴다.

## 5. 긴급 대응

### 서버 전체가 응답 없음 (SSH 불가 포함)
Lightsail 콘솔 → 인스턴스 ⋮ → **Reboot**. 컨테이너는 자동 복구된다.
복구 후 [OPS-LOG.md](OPS-LOG.md) 런북으로 원인 조사 → 항목 기록.

### 특정 캠페인만 멈춰야 할 때 (오발송·잘못된 명단)
콘솔 캠페인 상세의 **발송 중단**(= `POST /api/campaigns/{id}/abort`, 2026-09-11부터).
캠페인을 CANCELED 로 전이하고 남은 PENDING 을 일괄 취소한다 — 팬아웃은 다음 페이지에서
멈추고 디스패치는 취소된 잡을 건너뛴다. 이미 SMTP 로 넘어간 몇 통(워커 동시성 ≤16)은
회수되지 않는다. 사용자가 직접 누를 수 있는 기능이라 운영자 개입 없이도 된다.

**남의 테넌트 캠페인**(어뷰즈 신고 등)은 운영 콘솔 **/ops → 캠페인** 탭에서 검색해 "중단".
같은 조건부 UPDATE 를 타고, 사유가 감사 로그에 남는다.

### 발송을 당장 전부 멈춰야 할 때 (어뷰즈·평판 사고)
1. **워커만 정지** — 큐는 쌓이고 발송만 멈춘다(가장 부드러움):
   `docker compose -f docker-compose.prod.yml stop worker`
   재개: `docker compose -f docker-compose.prod.yml start worker`
2. **SES 계정 발송 차단**(승인 후 사용 가능) — AWS 쪽에서 전면 중단:
   `aws ses update-account-sending-enabled --no-enabled --region ap-northeast-2`

### 특정 워크스페이스만 발송 정지/해제
자동 정지(7일 바운스율 10%↑, 표본 50통↑)는 `workspaces.sending_suspended_at` 스탬프로 동작.
수동 개입은 **운영 콘솔 /ops → 워크스페이스 → 상세 → 발송 정지 / 정지 해제** — 사유 필수,
테넌트에 인앱 알림이 가고 감사 로그에 남는다. 해제 전에 상세 화면의 30일 바운스율과 최근
캠페인의 실패·반송 수를 보고 원인(명단 출처)을 확인한다.

"왜 발송이 정지됐나요" 문의 → /ops 목록에서 소유자 이메일로 검색 → 정지 사유 확인 → 답변.

콘솔이 죽었을 때의 최후 수단만 psql:

```sql
-- 해제:   UPDATE workspaces SET sending_suspended_at = NULL, suspension_reason = NULL WHERE id = <id>;
```

## 6. 운영 레시피

- **베타 정원 조정**: 서버 `.env`의 `APP_BETA_SIGNUP_CAP` 수정 → `up -d` (0 = 무제한)
- **플랫폼 운영자 추가**: `.env`의 `APP_PLATFORM_OPERATORS` 에 이메일 추가(쉼표 구분) → `up -d api`.
  그 계정이 **이미 가입돼 있어야** 부여된다(없으면 api 로그에 경고, 가입 후 재기동). 회수는
  `UPDATE users SET platform_role = NULL WHERE email = '<email>'` — 환경변수에서 빼도 회수되지 않는다.
- **운영 콘솔을 구글 로그인 세션으로만 열기**: `.env` 에 `APP_OPS_REQUIRE_GOOGLE_LOGIN=true` → `up -d api`.
  켜면 비밀번호로 로그인한 운영자는 /ops 에서 403(안내 문구가 뜬다) — 로그아웃 후 **같은 이메일의 구글 계정**으로
  로그인하면 열린다. 그 구글 계정에 2단계 인증을 걸어 두는 것이 이 설정의 목적이다.
  **켜기 전 확인**: 운영자 계정 이메일로 구글 로그인이 실제로 되는지(구글 계정이 아닌 주소면 들어올 길이 없다).
  **잠겼을 때 복구**: `.env` 에서 값을 `false` 로(또는 줄 삭제) → `up -d api`. DB 는 건드릴 것이 없다.
  어떤 수단의 세션이 조치했는지는 /ops → 감사 로그의 운영자 칸 아래에 남는다(`platform_audit_log.login_method`).
- **플랜 수동 조정**(보상·체험·엔터프라이즈 계약): /ops → 워크스페이스 상세 → 플랜 변경. 결제 없이
  적용되고 발송 속도 설정이 새 상한으로 클램프된다. 월 마감 청구(`usage_snapshots`)는 그 시점 플랜
  기준이므로 무상 제공이면 청구 전에 되돌릴 것.
- **구독 API 키 유출 신고**: /ops → 워크스페이스 상세 → API 키 폐기. 테넌트는 관리 화면에서 재발급.
- **SMTP 자격증명 교체**(SES 키 로테이션 등): `.env`의 `SMTP_USERNAME/PASSWORD` 수정 → `up -d api worker` →
  본인 주소로 테스트 발송 → 받은편지함 도착·헤더의 DKIM/SPF pass 확인.
  `SMTP_HOST` 가 비면 compose 가 기동을 거부한다(mailhog 폴백 없음 — 2026-09 제거)
- **클릭 추적 서명키 교체**(`APP_TRACKING_SIGNING_KEY` 유출·정기 교체): 한 번에 갈아치우면
  **이미 보낸 메일의 클릭이 전부 400** 이 된다 — 링크의 서명에는 만료가 없어 과거 발송분은
  당시 키로만 검증되기 때문이다. 아래 순서로 두 키를 겹쳐서 넘긴다.
  ```bash
  # ① 지금 키를 이전 키 목록으로 옮기고, ② 새 키를 발급해 현재 키로 (서버 ~/mail-platform/.env)
  #    APP_TRACKING_PREVIOUS_SIGNING_KEYS=<지금 APP_TRACKING_SIGNING_KEY 값>
  #    APP_TRACKING_SIGNING_KEY=$(openssl rand -base64 48 | tr -d '\n')
  docker compose -f ~/mail-platform/docker-compose.prod.yml up -d api worker   # ③ 양쪽 동시 재기동
  ```
  검증: 새로 테스트 발송해 링크 클릭(정상 리다이렉트) + **교체 전에 받은 메일**의 링크 클릭도
  여전히 열리는지 확인. ④ 옛 캠페인 클릭이 실질적으로 끊긴 뒤(권장 90일)
  `APP_TRACKING_PREVIOUS_SIGNING_KEYS` 를 비우고 다시 `up -d` 하면 교체 완료.
  주의: **두 변수 모두 api·worker 에 같은 값**이어야 한다(워커가 서명, api 가 검증).
  값을 비워 두면 `APP_JWT_SECRET` 으로 폴백하므로, 그 상태에서 JWT 키를 바꾸면 같은 사고가 난다.
- **Grafana 비밀번호 분실**: `grep GRAFANA ~/mail-platform/.env`
- **GitHub 배포 토큰 만료**(90일): 재발급 후 서버에서
  `git remote set-url origin https://<새토큰>@github.com/ahrimjang/mail-platform.git`
  - 서버가 GitHub 에 쓰는 자격은 둘이다: ① `git fetch` 의 원격 URL 에 든 토큰 ② ghcr 이미지 pull 용
    `docker login ghcr.io`(read:packages 토큰 — `~/.docker/config.json` 에 저장). **둘 중 하나라도 만료되면
    배포 워크플로의 "서버 pull + 재기동" 단계가 실패한다** — 빌드는 성공해 이미지가 ghcr 에 올라가지만 서버는
    옛 버전으로 남는다. 워크플로가 빨갛게 끝나므로 조용히 지나가지는 않지만, 알림을 켜 두지 않으면 모른다.
  - **만료일 확인**: GitHub → Settings → Developer settings → Personal access tokens 에서 두 토큰의 만료일을 본다.
    서버에서 지금 유효한지는 `cd ~/mail-platform && git fetch origin` 과
    `docker pull ghcr.io/ahrimjang/mail-platform-api:latest` 가 인증 오류 없이 끝나는지로 확인한다.
  - **갱신**: ①은 위 `git remote set-url`, ②는 `echo <새토큰> | docker login ghcr.io -u ahrimjang --password-stdin`.
    갱신한 날과 다음 만료일을 7절 점검 캘린더에 적어 둔다(만료 2주 전에 갈아 끼운다).
  - 워크플로 쪽의 `LIGHTSAIL_SSH_KEY`·`LIGHTSAIL_HOST` 시크릿은 만료가 없다. 인스턴스를 스냅샷으로 새로 띄웠을 때
    고정 IP 를 새 인스턴스로 옮기지 않았다면 `LIGHTSAIL_HOST` 를 새 주소로 바꿔야 배포가 그 서버로 간다.
  - 위 두 토큰의 **현재 만료일은 이 문서에 적혀 있지 않다**(2026-12-23 기준 미확인) — 확인해서 7절에 적을 것.
- **디스크 정리**(이미지 누적 시): `docker image prune -af` (미사용 빌드 레이어 회수)

## 7. 정기 점검 캘린더

| 주기 | 항목 |
|---|---|
| 매일 | Grafana 대시보드 1분 훑기 · /ops **운영 신호** 탭(정지·진행 중·24시간 실패) |
| 매주 | SES 평판 · Budgets · CPU burst · 서버 자원 |
| 매월 | 스냅샷 복구 가능 여부 눈확인 · `docker image prune` · 의존성 보안 업데이트(`apt upgrade`) |
| 90일 | GitHub 배포 토큰 재발급 |
