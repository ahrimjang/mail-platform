#!/usr/bin/env bash
# 공개 페이지 방문 수 집계 — 프론트(nginx) 컨테이너의 접속 기록을 센다.
# 새로 수집하는 것은 없다. 이미 남아 있는 접속 기록을 날짜·경로·유입 경로(ref)별로 세기만 한다.
# 접속 주소(IP)는 읽지도 출력하지도 않는다.
#
# 사용:
#   bash ~/mail-platform/docs/ops/visit-stats.sh            # 남아 있는 기록 전부
#   bash ~/mail-platform/docs/ops/visit-stats.sh 14d        # 최근 14일(docker logs --since 형식: 24h, 7d, 2026-12-28 …)
#   cat access.log | bash visit-stats.sh --stdin            # 파일·다른 출처의 기록을 그대로 세기
#
# 읽는 법:
#   - 수는 "요청 수"다. 순방문자가 아니다(한 사람이 새로 고치면 두 번 센다).
#   - "사람"은 사용자 에이전트가 봇·수집기·점검 도구로 보이는 것을 뺀 수, "전체"는 포함한 수다.
#     봇을 완전히 걸러내지는 못한다 — 자릿수(수십·수백·수천)를 보는 용도다.
#   - 맨 위의 "기록 범위"를 먼저 볼 것. 컨테이너 로그는 프론트 컨테이너가 다시 만들어지면(프론트가 바뀐 배포)
#     사라지므로, 범위가 며칠뿐이면 그 며칠의 수다.
set -euo pipefail

COMPOSE_DIR="${COMPOSE_DIR:-$HOME/mail-platform}"
COMPOSE_FILE="${COMPOSE_FILE:-docker-compose.prod.yml}"

read_logs() {
  if [ "${1:-}" = "--stdin" ]; then
    cat
  elif [ -n "${1:-}" ]; then
    (cd "$COMPOSE_DIR" && docker compose -f "$COMPOSE_FILE" logs --no-color --no-log-prefix --since "$1" front 2>/dev/null)
  else
    (cd "$COMPOSE_DIR" && docker compose -f "$COMPOSE_FILE" logs --no-color --no-log-prefix front 2>/dev/null)
  fi
}

read_logs "${1:-}" | awk -F'"' '
BEGIN {
  split("Jan Feb Mar Apr May Jun Jul Aug Sep Oct Nov Dec", m, " ")
  for (i = 1; i <= 12; i++) mon[m[i]] = sprintf("%02d", i)
  ngroups = split("/ /makers /pricing /pricing/calculator /guide/* /tools/* /developers /signup", order, " ")
}
# nginx 기본 형식: 주소 - 사용자 [날짜] "요청" 상태 크기 "리퍼러" "사용자 에이전트" …
NF >= 6 {
  if (!match($1, /\[[0-9]+\/[A-Za-z]+\/[0-9]+:/)) next
  stamp = substr($1, RSTART + 1, RLENGTH - 2)            # 28/Dec/2026
  split(stamp, d, "/")
  day = d[3] "-" mon[d[2]] "-" d[1]
  lines++
  if (first == "" || day < first) first = day
  if (day > last) last = day

  split($2, req, " ")                                     # GET /path?query HTTP/1.1
  if (req[1] != "GET") next
  split($3, st, " ")
  if (st[1] != "200" && st[1] != "304") next

  url = req[2]; query = ""
  q = index(url, "?")
  if (q > 0) { query = substr(url, q + 1); url = substr(url, 1, q - 1) }
  if (length(url) > 1) sub(/\/$/, "", url)

  if (url == "/" || url == "/makers" || url == "/pricing" || url == "/pricing/calculator" || url == "/developers" || url == "/signup") group = url
  else if (url == "/guide" || url ~ /^\/guide\/[^.]+$/) group = "/guide/*"
  else if (url == "/tools" || url ~ /^\/tools\/[^.]+$/) group = "/tools/*"
  else next

  ua = tolower($6)
  bot = (ua == "" || ua == "-" || ua ~ /bot|crawl|spider|slurp|preview|scrap|monitor|uptime|curl|wget|python|go-http|java\/|okhttp|axios|node-fetch|headless|lighthouse|pagespeed|facebookexternalhit|yeti|daum|feedfetcher|gptbot|claude|perplexity|bytespider|semrush|ahrefs|mj12/)

  days[day] = 1
  all[day, group]++; tall[group]++
  if (!bot) { human[day, group]++; thuman[group]++ }

  if (match(query, /(^|&)ref=[A-Za-z0-9_-]+/)) {
    r = substr(query, RSTART, RLENGTH); sub(/^&?ref=/, "", r); r = substr(r, 1, 32)
    refs[r] = 1; rall[r]++
    if (!bot) rhuman[r]++
  }
}
END {
  if (lines == 0) {
    print "접속 기록이 없습니다 — 프론트 컨테이너의 로그가 비어 있거나 읽지 못했습니다."
    print "확인: cd ~/mail-platform && docker compose -f docker-compose.prod.yml logs --tail 5 front"
    exit 1
  }
  printf "기록 범위: %s ~ %s (접속 기록 %d줄)\n", first, last, lines
  print "칸의 수는 사람/전체 (요청 수, 순방문자 아님)\n"

  printf "%-12s", "날짜"
  for (g = 1; g <= ngroups; g++) printf "%20s", order[g]
  print ""
  n = 0
  for (day in days) list[++n] = day
  for (i = 1; i <= n; i++) for (j = i + 1; j <= n; j++) if (list[j] < list[i]) { t = list[i]; list[i] = list[j]; list[j] = t }
  for (i = 1; i <= n; i++) {
    printf "%-12s", list[i]
    for (g = 1; g <= ngroups; g++) printf "%20s", (human[list[i], order[g]] + 0) "/" (all[list[i], order[g]] + 0)
    print ""
  }
  printf "%-12s", "합계"
  for (g = 1; g <= ngroups; g++) printf "%20s", (thuman[order[g]] + 0) "/" (tall[order[g]] + 0)
  print "\n"

  print "유입 경로(ref)별 — 공개 페이지에 ?ref= 가 붙어 들어온 요청"
  k = 0
  for (r in refs) rl[++k] = r
  for (i = 1; i <= k; i++) for (j = i + 1; j <= k; j++) if (rall[rl[j]] > rall[rl[i]]) { t = rl[i]; rl[i] = rl[j]; rl[j] = t }
  if (k == 0) print "  (없음)"
  for (i = 1; i <= k; i++) printf "  %-34s %s\n", rl[i], (rhuman[rl[i]] + 0) "/" rall[rl[i]]
}'
