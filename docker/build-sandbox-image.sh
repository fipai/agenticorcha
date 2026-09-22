#!/usr/bin/env bash
# Build (and optionally export) the sandbox base image used by docker-compose.
#
# Usage:
#   ./build-sandbox-image.sh              # docker build only
#   ./build-sandbox-image.sh --save       # build and save image tar under docker/
#   IMAGE_TAG=3.13-test ./build-sandbox-image.sh
#
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
IMAGE_NAME="${IMAGE_NAME:-agenticorcha-sandbox}"
IMAGE_TAG="${IMAGE_TAG:-3.13}"
FULL_IMAGE="${IMAGE_NAME}:${IMAGE_TAG}"
SAVE_TAR=0

for arg in "$@"; do
  case "${arg}" in
    --save)
      SAVE_TAR=1
      ;;
    -h|--help)
      sed -n '2,8p' "$0"
      exit 0
      ;;
    *)
      echo "Unknown argument: ${arg}" >&2
      exit 1
      ;;
  esac
done

echo "Building ${FULL_IMAGE} ..."
docker build \
  --build-arg HTTP_PROXY= \
  --build-arg HTTPS_PROXY= \
  --build-arg http_proxy= \
  --build-arg https_proxy= \
  -f "${SCRIPT_DIR}/Dockerfile.sandbox" \
  -t "${FULL_IMAGE}" \
  "${SCRIPT_DIR}"

echo "Built ${FULL_IMAGE}"

if [[ "${SAVE_TAR}" -eq 1 ]]; then
  TAR_PATH="${SCRIPT_DIR}/${IMAGE_NAME}-${IMAGE_TAG}.tar"
  echo "Saving image to ${TAR_PATH} ..."
  docker save -o "${TAR_PATH}" "${FULL_IMAGE}"
  echo "Saved ${TAR_PATH}"
fi
