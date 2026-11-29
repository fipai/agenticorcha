#!/usr/bin/env bash
# build-release.sh - collect all build artifacts into dist/release-<ver>/,
# then tar.gz for ECS deploy. Usage:
#   bash deploy/build-release.sh [version]
#
# Output:
#   dist/release-<ver>/
#     orcha/dist/                       user SPA (Vite build)
#     console/dist/                     admin SPA (Vite build)
#     console/agenticorcha-console-web.jar
#     nginx/orcha.fipai.cn-ssl.conf
#     VERSION
#     SHA256SUMS
#   dist/release-<ver>.tar.gz
#
# **systemd unit 不进 release 包**: unit 是部署单元不是代码产物 ——
# 它的 source of truth 是仓库 deploy/systemd/, 由 release-deploy.sh 装成
# /etc/systemd/system/ 下的实体文件。以前 unit 跟着 release 走, 结果是
# 「回滚把旧 unit 一起装回去」+「release 里那份比仓库旧, 修好的修复没上线」。

set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"

VER="${1:-$(date -u +%Y-%m-%d)-$(git rev-parse --short HEAD 2>/dev/null || echo local)}"
# 重要:OUT 名 = VER (不带 release- 前缀), 这样 release-deploy.sh 解析 VER 后能 cd 进去
OUT="$ROOT/dist/$VER"
TAR="$ROOT/dist/$VER.tar.gz"

if [ -d "$OUT" ]; then
  echo "release $OUT already exists, rm -rf it first"
  exit 1
fi

mkdir -p "$OUT"/{orcha,console,nginx}

# 1. user SPA
echo "==> user SPA"
(cd frontend && pnpm install --ignore-workspace --silent && pnpm run build)
cp -R frontend/dist "$OUT/orcha/dist"

# 2. admin SPA
echo "==> admin SPA"
(cd console-frontend && pnpm install --ignore-workspace --silent && pnpm run build)
cp -R console-frontend/dist "$OUT/console/dist"

# 3. Java backend
echo "==> Java backend bootJar"
# 构建目录被 console-backend/settings.gradle 重定向到 ~/.gradle-build/（避开 iCloud
# 冲突副本），所以不能去 build/libs 里猜路径 —— 那里可能躺着重定向之前的旧 jar，
# 悄悄发出去就等于把本轮改动全丢了。直接问 Gradle 要产物路径。
JAR="$(cd console-backend && ./gradlew :agenticorcha-console-web:printJarPath -q 2>/dev/null | tail -1)"
[ -n "$JAR" ] || { echo "jar not found (gradle printJarPath failed)"; exit 1; }
[ -f "$JAR" ] || { echo "jar path does not exist: $JAR"; exit 1; }
echo "    jar: $JAR"
cp "$JAR" "$OUT/console/agenticorcha-console-web.jar"

# 4. nginx conf (systemd unit 不进包 —— 见文件头说明)
cp deploy/nginx/orcha.fipai.cn-ssl.conf "$OUT/nginx/"

# 5. 防呆: release 里不许有跟别处共享 inode 的文件(硬链)
#    硬链会让「就地改这个 release」同时改到另一个 release —— 实测踩过:
#    2026-11-08 那个 release 里的 systemd unit 就是跟 20261104-token-usage-r2
#    硬链的(服务器上两个 release 的那个 unit 是同一个 inode),
#    于是旧 unit 被原样带上线, 第 7 轮修好的修复根本没上线。
#    (build-release.sh 自己用 cp -R 拷, 不产生硬链; 有人手工 cp -al 复用
#     旧 release 省空间时才会中招, 所以在这里拦一道。)
SHARED="$(find "$OUT" -type f -links +1 2>/dev/null | head -5)"
if [ -n "$SHARED" ]; then
  echo "❌ release 里有文件跟别处共享 inode (硬链):" >&2
  echo "$SHARED" | sed 's/^/   /' >&2
  echo "   先 rm 掉再重新拷 (别用 cp -al 复用), 否则就地改会污染别的 release。" >&2
  exit 1
fi

# 6. VERSION + SHA256SUMS
#    清单**不包含它自己** ——
#    旧写法 `( … ) > "$OUT/SHA256SUMS"` 里 shell **先创建**目标文件,
#    find 再扫到刚建的空文件并把它算进清单 ⇒ 清单里多一行指向自身,
#    那一行永远 FAILED ⇒ deploy/rollback 两边都被迫写
#    `grep -v 'SHA256SUMS: FAILED'` 才能绕过, 整个校验链都建立在
#    「有一条行是假失败」这个前提上。
#    现在从源头去掉: find 排除 SHA256SUMS*, 清单写 tmp 再 mv
#    (tmp 文件名也匹配 SHA256SUMS*, 所以同样不会被扫进去)。
echo "$VER" > "$OUT/VERSION"
( cd "$OUT" && find . -type f ! -name 'SHA256SUMS*' -print0 | sort -z | xargs -0 sha256sum ) > "$OUT/SHA256SUMS.tmp"
mv "$OUT/SHA256SUMS.tmp" "$OUT/SHA256SUMS"

# 7. tar.gz (top-level dir 用 $VER, 跟 OUT 和 release-deploy.sh 期望一致)
COPYFILE_DISABLE=1 tar --no-xattrs --no-mac-metadata -czf "$TAR" -C "$ROOT/dist" "$VER"

echo
echo "Release built: $OUT"
echo "tar.gz:        $TAR ($(du -h "$TAR" | awk '{print $1}'))"
echo
echo "Next:"
echo "  scp $TAR ecs:/tmp/$VER.tar.gz"
echo "  ssh ecs sudo bash /opt/orcha/deploy/release-deploy.sh /tmp/$VER.tar.gz"
