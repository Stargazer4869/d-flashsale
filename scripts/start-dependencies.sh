#!/usr/bin/env bash
set -euo pipefail

CONTAINER_NAME="${FLASHSALE_REDIS_CONTAINER:-d-flashsale-redis}"
HOST="${FLASHSALE_REDIS_HOST:-127.0.0.1}"
PORT="${FLASHSALE_REDIS_PORT:-6380}"
IMAGE="${FLASHSALE_REDIS_IMAGE:-docker.io/library/redis:8-alpine}"

if ! command -v podman >/dev/null 2>&1; then
  echo "podman is required but was not found on PATH" >&2
  exit 1
fi

if podman container exists "${CONTAINER_NAME}"; then
  if [[ "$(podman inspect -f '{{.State.Running}}' "${CONTAINER_NAME}")" != "true" ]]; then
    podman start "${CONTAINER_NAME}" >/dev/null
  fi
else
  podman run -d \
    --name "${CONTAINER_NAME}" \
    -p "${HOST}:${PORT}:6379" \
    "${IMAGE}" \
    redis-server --save "" --appendonly no >/dev/null
fi

for _ in {1..60}; do
  if podman exec "${CONTAINER_NAME}" redis-cli ping 2>/dev/null | grep -q PONG; then
    echo "Redis is running in Podman: ${CONTAINER_NAME} on ${HOST}:${PORT}"
    exit 0
  fi
  sleep 0.5
done

echo "Timed out waiting for Redis container ${CONTAINER_NAME}" >&2
exit 1
