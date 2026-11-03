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
#     systemd/{orcha-gateway,orcha-direct-llm,fipai-console}.service
#     VERSION
#     SHA256SUMS
#   dist/release-<ver>.tar.gz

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

mkdir -p "$OUT"/{orcha,console,nginx,systemd}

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

# 4. nginx + systemd
cp deploy/nginx/orcha.fipai.cn-ssl.conf "$OUT/nginx/"
cp deploy/systemd/orcha-gateway.service  "$OUT/systemd/"
cp deploy/systemd/orcha-direct-llm.service "$OUT/systemd/"
cp deploy/systemd/fipai-console.service  "$OUT/systemd/"

# 5. VERSION + SHA256SUMS
echo "$VER" > "$OUT/VERSION"
( cd "$OUT" && find . -type f -print0 | sort -z | xargs -0 sha256sum ) > "$OUT/SHA256SUMS"

# 6. tar.gz (top-level dir 用 $VER, 跟 OUT 和 release-deploy.sh 期望一致)
COPYFILE_DISABLE=1 tar --no-xattrs --no-mac-metadata -czf "$TAR" -C "$ROOT/dist" "$VER"

echo
echo "Release built: $OUT"
echo "tar.gz:        $TAR ($(du -h "$TAR" | awk '{print $1}'))"
echo
echo "Next:"
echo "  scp $TAR ecs:/tmp/$VER.tar.gz"
echo "  ssh ecs sudo bash /opt/orcha/deploy/release-deploy.sh /tmp/$VER.tar.gz"
