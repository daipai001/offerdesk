#!/usr/bin/env bash
#
# 在部署服务器上执行：解包管理端静态文件、切换 current 软链并 reload Nginx。
# 由 GitHub Actions 通过 sudo 调用。
#
set -euo pipefail

SHA="${1:?release sha is required}"
UPLOAD_DIR="${2:?upload dir is required}"

ADMIN_DIR="${ADMIN_DIR:-/var/www/offerdesk-admin}"
NGINX_SERVICE="${NGINX_SERVICE:-nginx}"
WEB_USER="${WEB_USER:-www-data}"
KEEP_RELEASES="${KEEP_RELEASES:-5}"
RELEASE_DIR="$ADMIN_DIR/releases/$SHA"

if [ ! -f "$UPLOAD_DIR/admin-dist.tar.gz" ]; then
  echo "ERROR: admin-dist.tar.gz not found in $UPLOAD_DIR" >&2
  exit 1
fi

mkdir -p "$RELEASE_DIR"
tar -xzf "$UPLOAD_DIR/admin-dist.tar.gz" -C "$RELEASE_DIR"
chmod -R a+rX "$RELEASE_DIR"
if id -u "$WEB_USER" >/dev/null 2>&1; then
  chown -R "$WEB_USER:$WEB_USER" "$RELEASE_DIR"
fi
ln -sfn "$RELEASE_DIR" "$ADMIN_DIR/current"

if command -v nginx >/dev/null 2>&1; then
  nginx -t
else
  echo "ERROR: nginx binary not found" >&2
  exit 1
fi
systemctl reload "$NGINX_SERVICE"

if [ "$KEEP_RELEASES" -gt 0 ] 2>/dev/null; then
  ls -1dt "$ADMIN_DIR"/releases/* 2>/dev/null | tail -n +$((KEEP_RELEASES + 1)) | xargs -r rm -rf
fi

echo "Admin release $SHA deployed successfully"
