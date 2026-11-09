#!/usr/bin/env bash
#
# 一键生成 .env（随机数据库密码 / JWT 密钥）并启动 Docker Compose。
#
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
ENV_FILE="$ROOT_DIR/.env"
EXAMPLE="$ROOT_DIR/.env.docker.example"

new_hex() {
  local bytes="${1:-32}"
  if command -v openssl >/dev/null 2>&1; then
    openssl rand -hex "$bytes"
  else
    # 用 od 而不是 head，避免 pipefail 把 tr 的 SIGPIPE 当成失败。
    od -An -N "$bytes" -tx1 /dev/urandom | tr -d ' \n'
  fi
}

if [ ! -f "$EXAMPLE" ]; then
  echo "ERROR: $EXAMPLE not found" >&2
  exit 1
fi

if [ ! -f "$ENV_FILE" ]; then
  echo "Creating .env with random database password and JWT secrets..."
  mysql_root_password="$(new_hex 24)"
  db_password="$(new_hex 24)"
  jwt_secret="$(new_hex 48)"
  admin_jwt_secret="$(new_hex 48)"
  sed \
    -e "s/__MYSQL_ROOT_PASSWORD__/$mysql_root_password/g" \
    -e "s/__DB_PASSWORD__/$db_password/g" \
    -e "s/__JWT_SECRET__/$jwt_secret/g" \
    -e "s/__ADMIN_JWT_SECRET__/$admin_jwt_secret/g" \
    "$EXAMPLE" > "$ENV_FILE"
  chmod 600 "$ENV_FILE" 2>/dev/null || true
  echo "Created $ENV_FILE"
  echo "AI_API_KEY is empty by default; edit .env if you want external AI enabled."
else
  echo "Using existing .env"
fi

cd "$ROOT_DIR"
docker compose up -d --build

cat <<'EOF'

OfferDesk is starting:
  Admin: http://localhost:8081
  API:   http://localhost:8080

First admin account: follow docs/deployment.md (Docker section) to bootstrap one admin.
Check status: docker compose ps
EOF
