#!/usr/bin/env bash
# release-deploy.sh — 在 ECS 上把 release tar.gz 部署为"current" 版本.
#
# 设计:
#   /opt/orcha/
#   ├── releases/<ver>/              本次要部署的 release 内容 (解压到这里)
#   ├── releases/<ver>.prev          上一个版本(rollback 切这个)
#   └── current -> releases/<ver>    当前激活 (symlink)
#
#   /opt/console/agenticorcha-console-web.jar -> /opt/orcha/current/console/...
#   /var/www/orcha/dist             -> /opt/orcha/current/orcha/dist
#   /var/www/console/dist           -> /opt/orcha/current/console/dist
#   /etc/systemd/system/{orcha-gateway,direct-llm,fipai-console}.service -> /opt/orcha/current/systemd/<name>.service
#
# 用法 (root 或 sudo):
#   sudo bash release-deploy.sh /tmp/release-2026-09-28-abc123.tar.gz
#   sudo bash release-deploy.sh /tmp/release-2026-09-28-abc123.tar.gz --skip-restart   # 只切 symlink 不重启
#
# 回滚:
#   sudo bash release-rollback.sh

set -euo pipefail

TAR="${1:?usage: $0 <release.tar.gz> [--skip-restart]}"
SKIP_RESTART=0
[ "${2:-}" = "--skip-restart" ] && SKIP_RESTART=1

ORCHA_ROOT=/opt/orcha
RELEASES_DIR="$ORCHA_ROOT/releases"
CURRENT_LINK="$ORCHA_ROOT/current"

# ── 1. 前置检查 ───────────────────────────────────────────
[ "$(id -u)" = "0" ] || { echo "❌ 必须 root" >&2; exit 1; }
[ -f "$TAR" ] || { echo "❌ tar.gz 不存在: $TAR" >&2; exit 1; }

VER="$(basename "$TAR" .tar.gz | sed 's/^release-//')"
DEST="$RELEASES_DIR/$VER"

if [ -d "$DEST" ]; then
  echo "❌ $DEST 已存在 (避免覆盖), 改版本号或 rm 后重试" >&2
  exit 1
fi

mkdir -p "$RELEASES_DIR"

# ── 2. 解压 release ──────────────────────────────────────
# 防呆: 先看 tar 顶层目录名, 必须 == $VER, 否则是 stale tar (老 build 输出
# release-X/ 顶层), 拒绝 — 避免在 releases/ 下留一个 release-X/ 的 stale 目录
# (历史教训: 2026-09-28 部署时有人手动解 tar 留了 release-2026-09-28-p2/,
# current symlink 没问题, 但多占 177M 盘 + manifest 永远报两条 release).
TOP_IN_TAR="$(tar -tzf "$TAR" 2>/dev/null | awk -F/ '{print $1}' | sort -u | head -1)"
if [ -n "$TOP_IN_TAR" ] && [ "$TOP_IN_TAR" != "$VER" ]; then
  echo "❌ tar 顶层目录 [$TOP_IN_TAR] != VER [$VER], 拒绝 (老 build 脚本输出 release-X/, 防 stale)" >&2
  echo "   应来自 build-release.sh, 顶层目录 == VER" >&2
  exit 1
fi

echo "→ 解压 $TAR → $DEST"
tar -xzf "$TAR" -C "$RELEASES_DIR"

# 二次校验: 解压后 $DEST 必须存在 (tar 顶层对但意外没解压出来)
if [ ! -d "$DEST" ]; then
  echo "❌ 解压后 $DEST 不存在, tar 内容跟预期不符" >&2
  echo "   当前 $RELEASES_DIR 内容: $(ls -1 "$RELEASES_DIR")" >&2
  exit 1
fi

# 校验 SHA256SUMS (排除自校验行 — SHA256SUMS 包含自身但永远拿不到自身内容的 hash)
echo "→ 校验 SHA256SUMS"
( cd "$DEST" && sha256sum -c SHA256SUMS 2>&1 | grep -v 'SHA256SUMS: FAILED' | grep -E 'FAILED|OK' | grep -v 'OK$' ) \
  && { echo "❌ checksum 失败"; rm -rf "$DEST"; exit 1; } || true

# ── 3. 记下旧版本 (rollback 用) ──────────────────────────
if [ -L "$CURRENT_LINK" ] || [ -d "$ORCHA_ROOT/.prev" ]; then
  rm -rf "$ORCHA_ROOT/.prev"
  if [ -L "$CURRENT_LINK" ]; then
    OLD_VER="$(readlink "$CURRENT_LINK" | sed 's|^releases/||')"
    [ -d "$RELEASES_DIR/$OLD_VER" ] && cp -al "$RELEASES_DIR/$OLD_VER" "$ORCHA_ROOT/.prev" 2>/dev/null || \
      cp -a "$RELEASES_DIR/$OLD_VER" "$ORCHA_ROOT/.prev"  # hardlink 失败时 fallback
    echo "   (rollback target = releases/$OLD_VER)"
  fi
fi

# ── 4. 切 current symlink (原子) ─────────────────────────
ln -sfn "releases/$VER" "$CURRENT_LINK"
echo "→ $CURRENT_LINK → releases/$VER"

# ── 5. 维护静态路径的 symlink ───────────────────────────
# Console jar (Java unit 直接读 /opt/console/agenticorcha-console-web.jar)
install -d -m 0755 /opt/console
ln -sfn "$CURRENT_LINK/console/agenticorcha-console-web.jar" /opt/console/agenticorcha-console-web.jar

# 两个 SPA dist
# 注意:必须先 rm 旧的 (可能是普通目录),再 ln -sfn,否则 ln 会把 symlink
# 创建在旧目录内部 (e.g. /var/www/console/dist/dist → ...),nginx 仍服务旧 dist.
# 这是 2026-09-30 复现的 bug:ed7adba SSO fix 部署后 console jar 换了但 /admin/assets/
# 仍 serve 9-25 老 bundle,因为 /var/www/console/dist 是普通目录、不是 symlink.
for p in /var/www/orcha/dist /var/www/console/dist; do
  rm -rf "$p"
  ln -sfn "$(case "$p" in
    */orcha/dist)   echo "$CURRENT_LINK/orcha/dist";;
    */console/dist) echo "$CURRENT_LINK/console/dist";;
  esac)" "$p"
done

# systemd unit
for u in orcha-gateway orcha-direct-llm fipai-console; do
  ln -sfn "$CURRENT_LINK/systemd/$u.service" "/etc/systemd/system/$u.service"
done

# nginx SSL conf: 真正 install 到 /etc/nginx/conf.d/, 让 repo 成为 source of truth
# (之前是手动维护在 ECS 上, 跟 repo deploy/nginx/orcha.fipai.cn-ssl.conf 长期 drift).
# syntax test 失败时 abort, 不 reload, 避免线上 nginx crash.
if [ -f "$CURRENT_LINK/nginx/orcha.fipai.cn-ssl.conf" ]; then
  echo "→ install nginx conf → /etc/nginx/conf.d/orcha.fipai.cn-ssl.conf"
  install -m 0644 -o root -g root "$CURRENT_LINK/nginx/orcha.fipai.cn-ssl.conf" /etc/nginx/conf.d/orcha.fipai.cn-ssl.conf
  if nginx -t 2>/dev/null; then
    systemctl reload nginx
    echo "   nginx reloaded"
  else
    echo "❌ nginx -t failed, NOT reloading (线上不受影响, 但新 conf 没生效)" >&2
    nginx -t >&2
  fi
fi

echo "→ symlink 已切"

# ── 6. chown (SystemD hardening 要求 wangsheng 可写) ──────
chown -R wangsheng:wangsheng "$DEST" 2>/dev/null || true

# ── 7. 重启服务 ───────────────────────────────────────────
if [ "$SKIP_RESTART" = "0" ]; then
  echo "→ reload systemd + restart 3 个 unit"
  systemctl daemon-reload
  systemctl reset-failed orcha-gateway.service orcha-direct-llm.service fipai-console.service 2>/dev/null || true
  systemctl restart orcha-gateway.service
  systemctl restart orcha-direct-llm.service
  systemctl restart fipai-console.service

  echo
  echo "→ 验证 (curl https://orcha.fipai.cn/...)"
  for p in / /api/v1/me /admin/ /admin/api/v1/me; do
    code="$(curl -sk -o /dev/null -w '%{http_code}' "https://orcha.fipai.cn$p" || echo 000)"
    echo "  $p → $code"
  done

  echo
  echo "✅ Deploy $VER 完成, current → releases/$VER"
  echo "   rollback: bash release-rollback.sh"
else
  echo "✅ Symlink 已切 (--skip-restart), 记得 systemctl restart orcha-gateway orcha-direct-llm fipai-console"
fi