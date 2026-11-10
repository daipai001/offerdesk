#!/usr/bin/env bash
#
# 快速初始化 OfferDesk 数据库：
#   1. 建库（如果不存在）
#   2. 首次初始化时执行基础 schema
#   3. 按 schema_migrations 执行全部未应用的增量迁移
#
# 用法（已有数据库第一次接入迁移时，先备份；确认结构已是最新后再用 BASELINE=true）：
#   MYSQL_HOST=127.0.0.1 MYSQL_ROOT_PASSWORD=xxx \
#   SCHEMA_DIR=docs bash deploy/init-db.sh
#
# 新库默认在迁移完成后灌入职业方向/能力基线；不需要时设置 SEED_CAREER=false。
# Docker Compose 的 db-init 服务会自动调用本脚本，SCHEMA_DIR=/schema。
#
set -euo pipefail

MYSQL_BIN="${MYSQL_BIN:-mysql}"
MYSQL_HOST="${MYSQL_HOST:-127.0.0.1}"
MYSQL_PORT="${MYSQL_PORT:-3306}"
MYSQL_ROOT_USER="${MYSQL_ROOT_USER:-root}"
MYSQL_ROOT_PASSWORD="${MYSQL_ROOT_PASSWORD:-}"
MYSQL_DATABASE="${MYSQL_DATABASE:-offerdesk}"
SCHEMA_DIR="${SCHEMA_DIR:-/schema}"
MIGRATIONS_DIR="${MIGRATIONS_DIR:-$SCHEMA_DIR/migrations}"
MANUAL_DIR="${MANUAL_DIR:-$MIGRATIONS_DIR/manual}"
BASELINE="${BASELINE:-false}"
SEED_CAREER="${SEED_CAREER:-true}"

if ! [[ "$MYSQL_DATABASE" =~ ^[A-Za-z0-9_]+$ ]]; then
  echo "ERROR: MYSQL_DATABASE must match [A-Za-z0-9_]+" >&2
  exit 1
fi
if [ -z "$MYSQL_ROOT_PASSWORD" ]; then
  echo "ERROR: MYSQL_ROOT_PASSWORD is required" >&2
  exit 1
fi
if ! command -v "$MYSQL_BIN" >/dev/null 2>&1; then
  echo "ERROR: mysql client not found: $MYSQL_BIN" >&2
  exit 1
fi

BASE_SCHEMA="$SCHEMA_DIR/schema-v1.8(1).sql"
ADMIN_SCHEMA="$SCHEMA_DIR/schema-v1.9-admin.sql"

if [ ! -f "$BASE_SCHEMA" ]; then
  echo "ERROR: base schema not found: $BASE_SCHEMA" >&2
  exit 1
fi
if [ ! -f "$ADMIN_SCHEMA" ]; then
  echo "ERROR: admin schema not found: $ADMIN_SCHEMA" >&2
  exit 1
fi
if [ ! -d "$MIGRATIONS_DIR" ]; then
  echo "ERROR: migrations directory not found: $MIGRATIONS_DIR" >&2
  exit 1
fi

mysql_args=(
  --host="$MYSQL_HOST"
  --port="$MYSQL_PORT"
  --user="$MYSQL_ROOT_USER"
  --default-character-set=utf8mb4
)

run_mysql() {
  MYSQL_PWD="$MYSQL_ROOT_PASSWORD" "$MYSQL_BIN" "${mysql_args[@]}" "$@"
}

echo "Creating database $MYSQL_DATABASE if missing..."
run_mysql -e "CREATE DATABASE IF NOT EXISTS \`$MYSQL_DATABASE\` CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;"

users_table="$(run_mysql --batch --skip-column-names -e \
  "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema='$MYSQL_DATABASE' AND table_name='users';")"

FRESH_DB=false
if [ "$users_table" = "0" ]; then
  FRESH_DB=true
  echo "Fresh database detected. Applying base schema..."
  MYSQL_PWD="$MYSQL_ROOT_PASSWORD" "$MYSQL_BIN" "${mysql_args[@]}" "$MYSQL_DATABASE" < "$BASE_SCHEMA"
  MYSQL_PWD="$MYSQL_ROOT_PASSWORD" "$MYSQL_BIN" "${mysql_args[@]}" "$MYSQL_DATABASE" < "$ADMIN_SCHEMA"
else
  echo "Existing database detected. Skipping base schema."
fi

run_mysql "$MYSQL_DATABASE" -e \
  "CREATE TABLE IF NOT EXISTS schema_migrations (filename VARCHAR(255) PRIMARY KEY, applied_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3)) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;"

migration_sort_key() {
  case "$1" in
    2026-10-27-multi-resume.sql) printf '%s' '2026-10-27-01-multi-resume.sql' ;;
    2026-10-27-multi-resume-purge.sql) printf '%s' '2026-10-27-02-multi-resume-purge.sql' ;;
    2026-10-27-multi-resume-import-target.sql) printf '%s' '2026-10-27-03-multi-resume-import-target.sql' ;;
    *) printf '%s' "$1" ;;
  esac
}

migrations=()
while IFS= read -r migration; do
  migrations+=("$migration")
done < <(
  for file in "$MIGRATIONS_DIR"/*.sql; do
    [ -e "$file" ] || continue
    printf '%s\t%s\n' "$(migration_sort_key "$(basename "$file")")" "$file"
  done | sort | cut -f2-
)

if [ "$BASELINE" = "true" ]; then
  echo "BASELINE=true: marking migrations as applied without executing them."
  for migration in "${migrations[@]}"; do
    name="$(basename "$migration")"
    run_mysql "$MYSQL_DATABASE" -e \
      "INSERT IGNORE INTO schema_migrations (filename) VALUES ('$name');"
    echo "mark $name"
  done
  echo "Baseline complete."
  exit 0
fi

for migration in "${migrations[@]}"; do
  name="$(basename "$migration")"
  applied="$(run_mysql "$MYSQL_DATABASE" --batch --skip-column-names \
    -e "SELECT 1 FROM schema_migrations WHERE filename='$name' LIMIT 1;")"
  if [ "$applied" = "1" ]; then
    echo "skip  $name"
    continue
  fi
  echo "apply $name"
  sed '/^[[:space:]]*USE[[:space:]]\+offerdesk[[:space:]]*;[[:space:]]*$/d' "$migration" \
    | MYSQL_PWD="$MYSQL_ROOT_PASSWORD" "$MYSQL_BIN" "${mysql_args[@]}" "$MYSQL_DATABASE"
  run_mysql "$MYSQL_DATABASE" -e \
    "INSERT INTO schema_migrations (filename) VALUES ('$name');"
done

if [ "$FRESH_DB" = "true" ] && [ "$SEED_CAREER" = "true" ] && [ -d "$MANUAL_DIR" ]; then
  echo "Seeding career baseline data..."
  for seed in \
    seed-career-families.sql \
    seed-career-baseline.sql \
    seed-career-expanded-directions.sql \
    seed-career-alias-fixes.sql \
    seed-match-aliases.sql
  do
    if [ -f "$MANUAL_DIR/$seed" ]; then
      echo "seed  $seed"
      MYSQL_PWD="$MYSQL_ROOT_PASSWORD" "$MYSQL_BIN" "${mysql_args[@]}" "$MYSQL_DATABASE" < "$MANUAL_DIR/$seed"
    fi
  done
fi

fk_count="$(run_mysql "$MYSQL_DATABASE" --batch --skip-column-names -e \
  "SELECT COUNT(*) FROM information_schema.REFERENTIAL_CONSTRAINTS WHERE CONSTRAINT_SCHEMA='$MYSQL_DATABASE';")"
if [ "$fk_count" != "0" ]; then
  echo "ERROR: physical foreign keys remain: $fk_count (expected 0)" >&2
  exit 1
fi
echo "Physical foreign keys: 0"

echo "Database initialization complete."
