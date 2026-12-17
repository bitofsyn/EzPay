#!/usr/bin/env bash
# home-server(ezpay-api.devpathlab.com) 백엔드 배포.
# GitHub Actions self-hosted runner(home-server)에서 CD 가 실행하며, 서버에서 직접 실행해도 된다.
#   사용: scripts/deploy-home-server.sh <커밋 SHA>
# 저장소 checkout 의 backend 로 이미지를 빌드하고, compose.yml 의 이미지 태그만 바꿔 백엔드 컨테이너를 교체한다.
# 헬스 체크에 실패하면 이전 태그로 되돌린다. 공개 저장소의 Actions 로그로 남으므로 env·컨테이너 로그는 출력하지 않는다.
set -euo pipefail

SHA="${1:?배포할 커밋 SHA 가 필요합니다}"
[[ "$SHA" =~ ^[0-9a-f]{7,40}$ ]] || { echo "커밋 SHA 형식이 아닙니다: $SHA"; exit 2; }
TAG="${SHA:0:7}"

DEPLOY_DIR="${EZPAY_DEPLOY_DIR:-/opt/home-server/ezpay-deploy}"
ENV_FILE="${EZPAY_ENV_FILE:-/opt/home-server/secrets/ezpay/backend.env}"
HEALTH_URL="${EZPAY_HEALTH_URL:-http://127.0.0.1:18081/health}"
IMAGE=ezpay-home-backend
COMPOSE_FILE="$DEPLOY_DIR/compose.yml"
REPO_ROOT="$(cd "$(dirname "$0")/.." && pwd)"
# --env-file 이 없으면 compose 가 DB_PASSWORD 를 찾지 못해 실패한다.
compose() { docker compose --env-file "$ENV_FILE" -f "$COMPOSE_FILE" "$@"; }

set_tag() { sed -i -E "s#(image: $IMAGE:)[0-9a-f]+#\1$1#" "$COMPOSE_FILE"; grep -q "image: $IMAGE:$1\$" "$COMPOSE_FILE"; }

wait_healthy() {
  # 최대 약 200초 기다린다. 기동이 끝나는 즉시 알아채도록 1초 간격으로 확인한다.
  local deadline=$((SECONDS + 200))
  while [ "$SECONDS" -lt "$deadline" ]; do
    curl -fs -m 5 "$HEALTH_URL" >/dev/null && return 0
    sleep 1
  done
  return 1
}

replace_backend() { compose up -d --no-build --no-deps backend; }

current="$(grep -oE "image: $IMAGE:[0-9a-f]+" "$COMPOSE_FILE" | sed -E 's#.*:##')"
[ -n "$current" ] || { echo "compose.yml 에서 현재 백엔드 이미지 태그를 찾지 못했습니다"; exit 1; }
echo "현재 $current → 배포 $TAG"

if [ "$current" = "$TAG" ] && curl -fs -m 5 "$HEALTH_URL" >/dev/null; then
  echo "이미 $TAG 가 배포되어 정상 동작 중입니다"
  exit 0
fi

docker build -t "$IMAGE:$TAG" "$REPO_ROOT/backend"

cp -p "$COMPOSE_FILE" "$COMPOSE_FILE.before-$TAG"
set_tag "$TAG"
replace_backend

if wait_healthy; then
  echo "배포 완료: $IMAGE:$TAG"
else
  echo "헬스 체크 실패, $current 로 되돌립니다 (원인은 home-server 에서 docker logs ezpay-home-backend-1 로 확인)"
  set_tag "$current"
  replace_backend
  wait_healthy && echo "되돌리기 완료: $IMAGE:$current" || echo "되돌린 버전도 응답하지 않습니다. 서버를 직접 확인해야 합니다"
  exit 1
fi

# 최근 이미지 3개와 compose.yml 백업 5개만 남긴다.
docker image ls "$IMAGE" --format '{{.Tag}}' | grep -vxE "$TAG|$current" | tail -n +2 \
  | xargs -r -I{} docker image rm "$IMAGE:{}" >/dev/null 2>&1 || true
ls -1t "$COMPOSE_FILE".before-* 2>/dev/null | tail -n +6 | xargs -r rm -f || true
