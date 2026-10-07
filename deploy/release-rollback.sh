#!/usr/bin/env bash
# release-rollback.sh — 切回上一个版本.
#
# 用法:
#   sudo bash release-rollback.sh              # 切回上一个
#   sudo bash release-rollback.sh <ver>        # 切到任意已存版本

set -euo pipefail

ORCHA_ROOT=/opt/orcha
RELEASES_DIR="$ORCHA_ROOT/releases"
CURRENT_LINK="$ORCHA_ROOT/current"

[ "$(id -u)" = "0" ] || { echo "❌ 必须 root" >&2; exit 1; }

if [ -n "${1:-}" ]; then
  TARGET="$1"
  [ -d "$RELEASES_DIR/$TARGET" ] || { echo "❌ $RELEASES_DIR/$TARGET 不存在"; exit 1; }
else
  [ -d "$ORCHA_ROOT/.prev" ] || { echo "❌ 没有 .prev (上次 deploy 没记这记过)"; exit 1; }
  TARGET="$(basename "$(readlink -f "$ORCHA_ROOT/.prev")")"
fi

echo "→ 切 current → releases/$TARGET"
ln -sfn "releases/$TARGET" "$CURRENT_LINK"

# 同步 4 个静态路径 symlink
ln -sfn "$CURRENT_LINK/console/agenticorcha-console-web.jar" /opt/console/agenticorcha-console-web.jar
ln -sfn "$CURRENT_LINK/orcha/dist"   /var/www/orcha/dist
ln -sfn "$CURRENT_LINK/console/dist" /var/www/console/dist
for u in orcha-gateway orcha-direct-llm fipai-console; do
  ln -sfn "$CURRENT_LINK/systemd/$u.service" "/etc/systemd/system/$u.service"
done

# 重启
systemctl daemon-reload
systemctl restart orcha-gateway.service orcha-direct-llm.service fipai-console.service

echo
echo "→ 验证"
for p in / /api/v1/me /admin/ /admin/api/v1/me; do
  code="$(curl -sk -o /dev/null -w '%{http_code}' "https://orcha.fipai.cn$p" || echo 000)"
  echo "  $p → $code"
done

echo
echo "✅ Rollback 到 $TARGET 完成"