#!/usr/bin/env bash
#
# 在部署服务器上执行：解包后端 release、执行未应用的数据库迁移、切换 current 并重启服务。
# 由 GitHub Actions 通过 sudo 调用；只依赖 bash、tar、mysql、systemctl。
#
set -euo pipefail

SHA="${1:?release sha is required}"
UPLOAD_DIR="${2:?upload dir is required}"

APP_DIR="${APP_DIR:-/opt/offerdesk}"
SERVICE_NAME="${SERVICE_NAME:-offerdesk-backend}"
ENV_FILE="${ENV_FILE:-/etc/offerdesk/backend.env}"
APP_USER="${APP_USER:-offerdesk}"
RUN_MIGRATIONS="${RUN_MIGRATIONS:-true}"
KEEP_RELEASES="${KEEP_RELEASES:-5}"

RELEASE_DIR="$APP_DIR/releases/$SHA"

if [ ! -f "$UPLOAD_DIR/offerdesk-backend.jar" ]; then
  echo "ERROR: offerdesk-backend.jar not found in $UPLOAD_DIR" >&2
  exit 1
fi
if [ ! -f "$UPLOAD_DIR/migrations.tar.gz" ]; then
  echo "ERROR: migrations.tar.gz not found in $UPLOAD_DIR" >&2
  exit 1
fi
if ! id -u "$APP_USER" >/dev/null 2>&1; then
  echo "ERROR: application user '$APP_USER' does not exist" >&2
  exit 1
fi

mkdir -p "$RELEASE_DIR"
cp "$UPLOAD_DIR/offerdesk-backend.jar" "$RELEASE_DIR/offerdesk-backend.jar"
tar -xzf "$UPLOAD_DIR/migrations.tar.gz" -C "$RELEASE_DIR"
chmod 0644 "$RELEASE_DIR/offerdesk-backend.jar"

run_migrations() {
  if [ "$RUN_MIGRATIONS" != "true" ]; then
    echo "Migrations disabled (RUN_MIGRATIONS=$RUN_MIGRATIONS)"
    return
  fi
  if [ ! -f "$ENV_FILE" ]; then
    echo "ERROR: env file not found: $ENV_FILE" >&2
    exit 1
  fi
  if ! command -v mysql >/dev/null 2>&1; then
    echo "ERROR: mysql client is required for migrations" >&2
    exit 1
  fi

  # systemd EnvironmentFile 与 shell 的 KEY=value 格式兼容；只在该子 shell 中加载。
  set -a
  # shellcheck disable=SC1090
  . "$ENV_FILE"
  set +a

  : "${DB_URL:?DB_URL is required for migrations}"
  : "${DB_USERNAME:?DB_USERNAME is required for migrations}"
  : "${DB_PASSWORD:?DB_PASSWORD is required for migrations}"

  local db_spec authority database host port
  db_spec="${DB_URL#jdbc:mysql://}"
  authority="${db_spec%%/*}"
  database="${db_spec#*/}"
  database="${database%%\?*}"
  host="${authority%%:*}"
  port="${authority##*:}"
  if [ "$port" = "$authority" ]; then
    port=3306
  fi

  local mysql_args=(
    --host="$host"
    --port="$port"
    --user="$DB_USERNAME"
    --default-character-set=utf8mb4
    "$database"
  )

  export MYSQL_PWD="$DB_PASSWORD"
  mysql "${mysql_args[@]}" -e \
    "CREATE TABLE IF NOT EXISTS schema_migrations (filename VARCHAR(255) PRIMARY KEY, applied_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3)) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;"

  local migration name applied
  shopt -s nullglob
  for migration in "$RELEASE_DIR"/migrations/*.sql; do
    name="$(basename "$migration")"
    applied="$(mysql "${mysql_args[@]}" --batch --skip-column-names \
      -e "SELECT 1 FROM schema_migrations WHERE filename='${name}' LIMIT 1;")"
    if [ "$applied" = "1" ]; then
      echo "skip migration $name"
      continue
    fi
    echo "apply migration $name"
    mysql "${mysql_args[@]}" < "$migration"
    mysql "${mysql_args[@]}" -e "INSERT INTO schema_migrations (filename) VALUES ('${name}');"
  done
  unset MYSQL_PWD
}

run_migrations

chown -R "$APP_USER:$APP_USER" "$RELEASE_DIR"
PREVIOUS_RELEASE="$(readlink -f "$APP_DIR/current" 2>/dev/null || true)"
ln -sfn "$RELEASE_DIR" "$APP_DIR/current"

systemctl restart "$SERVICE_NAME"
sleep 2
if ! systemctl is-active --quiet "$SERVICE_NAME"; then
  systemctl --no-pager --lines=30 status "$SERVICE_NAME" || true
  if [ -n "$PREVIOUS_RELEASE" ] && [ -d "$PREVIOUS_RELEASE" ]; then
    echo "Rolling back to $PREVIOUS_RELEASE" >&2
    ln -sfn "$PREVIOUS_RELEASE" "$APP_DIR/current"
    systemctl restart "$SERVICE_NAME" || true
  fi
  echo "ERROR: service $SERVICE_NAME failed to start" >&2
  exit 1
fi

# 保留最近若干个 release，失败不影响本次部署结果。
if [ "$KEEP_RELEASES" -gt 0 ] 2>/dev/null; then
  ls -1dt "$APP_DIR"/releases/* 2>/dev/null | tail -n +$((KEEP_RELEASES + 1)) | xargs -r rm -rf
fi

echo "Backend release $SHA deployed successfully"
