#!/usr/bin/env bash
#
# lib-image.sh — 共享函数给 build-prod-image.sh / push-prod-image.sh / CI 复用
#
# 不直接执行;由其他脚本 source。
#
# 设计:
#   IMAGE_REGISTRY  默认 registry.fipai.cn(可在 env 覆盖)
#   IMAGE_REPO      默认 agenticorcha-console
#   IMAGE_TAG       默认 $(git rev-parse --short=12 HEAD),可显式 TAG=... 覆盖
#   IMAGE_TAG_LATEST  总是额外打一个 :latest(除非 SKIP_LATEST=1)
#
# 用法(在 caller 里):
#   source "$(dirname "$0")/lib-image.sh"
#   image::resolve   # 设置 IMAGE / IMAGE_FULL_SHA / IMAGE_FULL_LATEST 等变量
#   image::print_plan

set -euo pipefail

# ── 默认值(可被 caller 通过 env 覆盖)───────────────────────────────────
: "${IMAGE_REGISTRY:=registry.fipai.cn}"
: "${IMAGE_REPO:=agenticorcha-console}"
# 既支持 IMAGE_TAG= 也支持 TAG= (后者优先级低,但作为命令行简短形式)
: "${IMAGE_TAG:=${TAG:-}}"
: "${SKIP_LATEST:=}"
: "${PROJECT_ROOT:=$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)}"

image::resolve() {
  if [[ -z "$IMAGE_TAG" ]]; then
    if git -C "$PROJECT_ROOT" rev-parse --short=12 HEAD >/dev/null 2>&1; then
      IMAGE_TAG="$(git -C "$PROJECT_ROOT" rev-parse --short=12 HEAD)"
    else
      # 兜底:detached HEAD / 无仓库
      IMAGE_TAG="$(date -u +%Y%m%d-%H%M%S)"
    fi
  fi

  IMAGE_FULL_SHA="${IMAGE_REGISTRY}/${IMAGE_REPO}:${IMAGE_TAG}"
  IMAGE_FULL_LATEST="${IMAGE_REGISTRY}/${IMAGE_REPO}:latest"
}

image::print_plan() {
  cat <<PLAN
─────────────────────────────────────────────
  IMAGE_REGISTRY   = ${IMAGE_REGISTRY}
  IMAGE_REPO       = ${IMAGE_REPO}
  IMAGE_TAG        = ${IMAGE_TAG}
  build target     = ${IMAGE_FULL_SHA}
  + latest tag     = $([[ -n "$SKIP_LATEST" ]] && echo "(skipped)" || echo "${IMAGE_FULL_LATEST}")
  project root     = ${PROJECT_ROOT}
─────────────────────────────────────────────
PLAN
}

image::require_docker() {
  if ! command -v docker >/dev/null 2>&1; then
    echo "ERROR: docker not on PATH" >&2
    exit 1
  fi
  if ! docker buildx version >/dev/null 2>&1; then
    echo "ERROR: docker buildx not available (Docker 19.03+ required)" >&2
    exit 1
  fi
}

image::require_login() {
  if [[ -n "${REGISTRY_USERNAME:-}" && -n "${REGISTRY_PASSWORD:-}" ]]; then
    echo "→ docker login ${IMAGE_REGISTRY}"
    echo "$REGISTRY_PASSWORD" | docker login "$IMAGE_REGISTRY" -u "$REGISTRY_USERNAME" --password-stdin
  else
    echo "→ assuming already logged in to ${IMAGE_REGISTRY} (REGISTRY_USERNAME/PASSWORD not set)"
  fi
}