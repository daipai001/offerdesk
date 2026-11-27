#!/usr/bin/env bash
#
# 生产 Docker 部署：解包源码 release，保留现有 .env，重新构建并启动 Compose。
# 由 GitHub Actions 通过 sudo 调用；只依赖 bash、tar、docker compose、curl。
#
set -euo pipefail

SHA="${1:?release sha is required}"
UPLOAD_DIR="${2:?upload dir is required}"

APP_DIR="${APP_DIR:-/opt/offerdesk-src}"
HEALTH_URL="${HEALTH_URL:-https://myhyw.asia/api/v1/health/ready}"
HEALTH_ATTEMPTS="${HEALTH_ATTEMPTS:-30}"
HEALTH_INTERVAL="${HEALTH_INTERVAL:-5}"

if [ ! -f "$UPLOAD_DIR/offerdesk-src.tar.gz" ]; then
  echo "ERROR: offerdesk-src.tar.gz not found in $UPLOAD_DIR" >&2
  exit 1
fi
if [ ! -f "$APP_DIR/.env" ]; then
  echo "ERROR: $APP_DIR/.env not found; Docker secrets must exist on the server" >&2
  exit 1
fi
if ! command -v docker >/dev/null 2>&1; then
  echo "ERROR: docker is not installed" >&2
  exit 1
fi
if ! docker compose version >/dev/null 2>&1; then
  echo "ERROR: docker compose v2 is required" >&2
  exit 1
fi

# 源码 release 不含 .env；先备份配置，便于人工回滚。
STAMP="$(date +%Y%m%d-%H%M%S)"
BACKUP_DIR="$APP_DIR/.deploy-backup/$STAMP"
mkdir -p "$BACKUP_DIR"
cp "$APP_DIR/.env" "$BACKUP_DIR/.env"
if [ -f "$APP_DIR/docker-compose.yml" ]; then
  cp "$APP_DIR/docker-compose.yml" "$BACKUP_DIR/docker-compose.yml"
fi
echo "backup saved to $BACKUP_DIR"

# git archive 生成的 tarball 不含 .env，直接覆盖源码不会丢密钥。
tar -xzf "$UPLOAD_DIR/offerdesk-src.tar.gz" -C "$APP_DIR"
cd "$APP_DIR"

docker compose config --quiet
docker compose up -d --build

if [ -n "$HEALTH_URL" ]; then
  for attempt in $(seq 1 "$HEALTH_ATTEMPTS"); do
    if curl -fsS --max-time 5 "$HEALTH_URL" >/dev/null; then
      echo "health check OK: $HEALTH_URL"
      echo "release $SHA deployed successfully"
      exit 0
    fi
    echo "health check attempt $attempt/$HEALTH_ATTEMPTS failed; retrying in ${HEALTH_INTERVAL}s"
    sleep "$HEALTH_INTERVAL"
  done
  echo "ERROR: health check failed after $HEALTH_ATTEMPTS attempts" >&2
  docker compose ps >&2 || true
  docker compose logs --tail=80 backend >&2 || true
  exit 1
fi

echo "release $SHA deployed successfully (health check skipped)"
