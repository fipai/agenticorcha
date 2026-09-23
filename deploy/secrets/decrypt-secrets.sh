#!/bin/bash
#
# decrypt-secrets.sh — 解密 secrets.enc.env → /etc/orcha/secrets.env
#
# ⚠️  这个脚本是 OPTIONAL 的。launch-orcha.sh / launch-direct-llm.sh
#     启动时已自动 sops --decrypt 到 in-memory (mktemp + source + rm),
#     不依赖本脚本, 也不需要文件落盘。
#
#     本脚本的存在是为了:
#       - 运维手动验证 "现在 ECS 上生效的 secrets 是什么"
#       - 应急: 有人误以为 secrets 必须落盘, 临时 cat 调试
#       - 审计: 合规检查要看明文 cat /etc/orcha/secrets.env
#
# 调用方式 (root 手工):
#   ssh ecs sudo /opt/orcha/deploy/secrets/decrypt-secrets.sh
#   cat /etc/orcha/secrets.env
#
# 不接 systemd ExecStartPre: launch 脚本已 in-memory 解密, 多此一举。
#
# 详细文档: deploy/secrets/README.md

set -euo pipefail

ENC_FILE="/opt/orcha/deploy/secrets/secrets.enc.env"
OUT_DIR="/etc/orcha"
OUT_FILE="${OUT_DIR}/secrets.env"
TMP_FILE="${OUT_DIR}/secrets.env.tmp"
AGE_KEY="${SOPS_AGE_KEY_FILE:-/etc/orcha/age.key}"

# ── 前置检查 ──────────────────────────────────────────────────────────────────

if [ ! -f "$ENC_FILE" ]; then
  echo "❌ 加密文件不存在: $ENC_FILE" >&2
  echo "   解决: 把 secrets.enc.env 推到 ECS (见 deploy/secrets/README.md)" >&2
  exit 1
fi

if ! command -v sops >/dev/null 2>&1; then
  echo "❌ sops 未安装" >&2
  echo "   解决: apt install sops 或下二进制 https://github.com/getsops/sops/releases" >&2
  exit 1
fi

if [ ! -f "$AGE_KEY" ]; then
  echo "❌ age 私钥不存在: $AGE_KEY" >&2
  echo "   解决: 把 keys/age.key 拷到 ECS (mode 600 root:root)" >&2
  exit 1
fi

# 私钥 mode 必须 600 (防误改成 644 后密钥泄漏)
KEY_MODE=$(stat -c%a "$AGE_KEY" 2>/dev/null || stat -f%Lp "$AGE_KEY")
if [ "$KEY_MODE" != "600" ]; then
  echo "❌ age 私钥 mode = $KEY_MODE, 应为 600" >&2
  echo "   解决: chmod 600 $AGE_KEY" >&2
  exit 1
fi

# /etc/orcha 必须存在 (本脚本要写到那里);不存在就建
if [ ! -d "$OUT_DIR" ]; then
  install -m 0755 -d "$OUT_DIR"
fi

# ── 解密 + 写文件 ─────────────────────────────────────────────────────────────
# SOPS_AGE_KEY_FILE 是 sops 找私钥的环境变量;显式设比 .sops.yaml 里的 default 优先级高
export SOPS_AGE_KEY_FILE="$AGE_KEY"

if ! sops --decrypt "$ENC_FILE" > "$TMP_FILE"; then
  echo "❌ sops 解密失败 (私钥不匹配 / 加密文件损坏 / .sops.yaml 收件人错)" >&2
  rm -f "$TMP_FILE"
  exit 1
fi

# mode 600 root:root
chmod 600 "$TMP_FILE"
chown root:root "$TMP_FILE" 2>/dev/null || true

# 原子替换 (mv 是同分区 rename, 不会读到半写)
mv -f "$TMP_FILE" "$OUT_FILE"

echo "✅ secrets.env 已写入 $OUT_FILE ($(wc -l < "$OUT_FILE") 行, mode 600)"
echo "   ⚠️  注意: launch-orcha.sh 不依赖这个文件 (in-memory 解密优先)"
echo "   ⚠️  本文件存在是为了 调试 / 审计 / 应急"