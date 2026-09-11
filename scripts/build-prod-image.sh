#!/usr/bin/env bash
#
# build-prod-image.sh — 构建 agenticorcha-console 生产镜像
#
# 用法:
#   ./scripts/build-prod-image.sh                     # 默认 :<git-sha> + :latest
#   TAG=2026-08-31-hotfix ./scripts/build-prod-image.sh
#   SKIP_LATEST=1 ./scripts/build-prod-image.sh       # 只打 :<sha>
#   PLATFORMS=linux/amd64,linux/arm64 ./scripts/build-prod-image.sh   # 多架构
#   PUSH=1 ./scripts/build-prod-image.sh              # 构建后直接 push(等价于 push-prod-image.sh)
#
# 输出:
#   $IMAGE_REGISTRY/$IMAGE_REPO:$IMAGE_TAG     (必打)
#   $IMAGE_REGISTRY/$IMAGE_REPO:latest         (可选,默认开启)
#
# 设计:
#   - 使用 docker buildx + cache-from/to,首次构建耗时与本地一致,二次构建秒级
#   - 多架构默认关闭(节省 CI 时间);生产实际部署只需 linux/amd64
#   - 不依赖 git LFS / 网络;只 COPY 源代码
#
# 关联:lib-image.sh、push-prod-image.sh、.github/workflows/prod-image.yml

set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
# shellcheck source=lib-image.sh
source "$SCRIPT_DIR/lib-image.sh"

: "${PLATFORMS:=linux/amd64}"
: "${CACHE_FROM:=}"
: "${CACHE_TO:=}"
: "${PUSH:=}"
: "${BUILDER_NAME:=agenticorcha-console-builder}"

image::resolve
image::require_docker

image::print_plan

# ── buildx builder(支持多架构 + 缓存导出)───────────────────────────────
if ! docker buildx inspect "$BUILDER_NAME" >/dev/null 2>&1; then
  echo "→ creating buildx builder '$BUILDER_NAME'"
  docker buildx create --name "$BUILDER_NAME" --driver docker-container --bootstrap
fi

# ── 组装 buildx 参数 ────────────────────────────────────────────────
BUILD_ARGS=(
  --builder "$BUILDER_NAME"
  --platform "$PLATFORMS"
  --tag "$IMAGE_FULL_SHA"
  --build-arg "JAVA_OPTS=${JAVA_OPTS:--Xms256m -Xmx1024m -Dfile.encoding=UTF-8 -Duser.timezone=Asia/Shanghai}"
  --label "org.opencontainers.image.revision=$(git -C "$PROJECT_ROOT" rev-parse HEAD 2>/dev/null || echo unknown)"
  --label "org.opencontainers.image.created=$(date -u +%Y-%m-%dT%H:%M:%SZ)"
  --label "org.opencontainers.image.source=https://github.com/fipai/agenticorcha-console"
)

if [[ -n "$SKIP_LATEST" ]]; then
  : # 不打 latest
else
  BUILD_ARGS+=(--tag "$IMAGE_FULL_LATEST")
fi

# 缓存参数(opt-in):CI 用 type=gha / type=s3 / type=registry
if [[ -n "$CACHE_FROM" ]]; then
  BUILD_ARGS+=(--cache-from "$CACHE_FROM")
fi
if [[ -n "$CACHE_TO" ]]; then
  BUILD_ARGS+=(--cache-to "$CACHE_TO")
fi

# 加载输出(避免本地缓存膨胀)
if [[ -n "$PUSH" ]]; then
  BUILD_ARGS+=(--push)
  image::require_login
else
  BUILD_ARGS+=(--load)
fi

echo "→ docker buildx build $PROJECT_ROOT ${BUILD_ARGS[*]}"
docker buildx build "${BUILD_ARGS[@]}" "$PROJECT_ROOT"

echo ""
echo "✓ built:"
echo "    $IMAGE_FULL_SHA"
if [[ -z "$SKIP_LATEST" ]]; then
  echo "    $IMAGE_FULL_LATEST"
fi