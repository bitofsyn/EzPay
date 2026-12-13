#!/bin/sh
# ─────────────────────────────────────────────────────────────────────────────
# Prometheus 기동 스크립트
#
# 백엔드의 /actuator/prometheus 는 ACTUATOR_SCRAPE_TOKEN 토큰을 요구한다(PrometheusScrapeFilter).
# Prometheus 설정 파일은 환경변수를 치환하지 못하므로, 컨테이너 시작 시점에 토큰을 파일로 쓰고
# prometheus.yml 의 authorization.credentials_file 로 읽게 한다. 토큰은 저장소에 남기지 않는다.
#
#   ACTUATOR_SCRAPE_TOKEN : backend 와 같은 값 (start.sh 가 backend/.env 를 --env-file 로 넘긴다)
# ─────────────────────────────────────────────────────────────────────────────
set -eu

TOKEN_FILE=/tmp/actuator_scrape_token

umask 077
printf '%s' "${ACTUATOR_SCRAPE_TOKEN:-}" > "$TOKEN_FILE"

if [ -z "${ACTUATOR_SCRAPE_TOKEN:-}" ]; then
  echo "WARN: ACTUATOR_SCRAPE_TOKEN 이 비어 있습니다. 토큰을 요구하는 백엔드 메트릭 수집은 401 로 실패합니다." >&2
fi

exec /bin/prometheus "$@"
