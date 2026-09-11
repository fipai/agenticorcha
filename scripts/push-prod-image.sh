#!/usr/bin/env bash
#
# push-prod-image.sh — 把本地已构建的 prod 镜像推到 registry
#
# 假设:本地已有 $IMAGE_REGISTRY/$IMAGE_REPO:$IMAGE_TAG(由 build-prod-image.sh 产出)
#
# 用法:
#   ./scripts/push-prod-image.sh                       # 默认 :<git-sha> + :latest
#   TAG=2026-08-31-hotfix ./scripts/push-prod-image.sh
#   SKIP_LATEST=1 ./scripts/push-prod-image.sh         # 只推 :<sha>
#   DRY_RUN=1 ./scripts/push-prod-image.sh             # 只打印命令
#
# 设计:
#   - 与 build-prod-image.sh 复用 lib-image.sh,保持 tag 命名一致
#   - 失败时自动 docker logout(若本脚本 login 的话)
#   - DRY_RUN 模式只 echo 不真推,CI 试跑用
#
# 关联:lib-image.sh、.github/workflows/prod-image.yml

set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
# shellcheck source=lib-image.sh
source "$SCRIPT_DIR/lib-image.sh"
: "${DRY_RUN:=}"

image::resolve
image::require_docker
image::print_plan

LOGGED_IN_BY_US=0
if [[ -n "${REGISTRY_USERNAME:-}" && -n "${REGISTRY_PASSWORD:-}" ]]; then
  image::require_login
  LOGGED_IN_BY_US=1
fi

# ── 校验本地有镜像 ──────────────────────────────────────────────────
echo "→ checking local images..."
if ! docker image inspect "$IMAGE_FULL_SHA" >/dev/null 2>&1; then
  echo "ERROR: local image $IMAGE_FULL_SHA not found. Run build-prod-image.sh first." >&2
  exit 1
fi

# ── push ────────────────────────────────────────────────────────────
push_one() {
  local img="$1"
  echo ""
  echo "→ docker push $img"
  if [[ -n "$DRY_RUN" ]]; then
    echo "  (DRY_RUN — not pushing)"
  else
    docker push "$img"
  fi
}

push_one "$IMAGE_FULL_SHA"
if [[ -z "$SKIP_LATEST" ]]; then
  push_one "$IMAGE_FULL_LATEST"
fi

# ── cleanup ─────────────────────────────────────────────────────────
if [[ "$LOGGED_IN_BY_US" == "1" ]]; then
  echo ""
  echo "→ docker logout $IMAGE_REGISTRY"
  docker logout "$IMAGE_REGISTRY" >/dev/null 2>&1 || true
fi

echo ""
echo "✓ pushed:"
echo "    $IMAGE_FULL_SHA"
if [[ -z "$SKIP_LATEST" ]]; then
  echo "    $IMAGE_FULL_LATEST"
fi