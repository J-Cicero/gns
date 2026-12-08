#!/usr/bin/env bash
set -Eeuo pipefail

APP_DIR="${APP_DIR:-/opt/apps/gns}"
COMPOSE_PROJECT="gns"
DB_SERVICE="gns-db"
BACKEND_SERVICE="gns-backend"
IMAGE_NAME="gns-backend:latest"
ROLLBACK_IMAGE="gns-backend:previous"
MAX_WAIT_SECONDS=120

log() {
  printf '[%s] %s\n' "$(date -u '+%Y-%m-%dT%H:%M:%SZ')" "$*"
}

fail() {
  printf '[%s] ERROR: %s\n' "$(date -u '+%Y-%m-%dT%H:%M:%SZ')" "$*" >&2
  exit 1
}

require_cmd() {
  command -v "$1" >/dev/null 2>&1 || fail "Missing required command: $1"
}

check_prerequisites() {
  require_cmd docker
  require_cmd curl
  docker compose version >/dev/null 2>&1 || fail "Docker Compose v2 ('docker compose') is required"
  [[ -d "$APP_DIR" ]] || fail "Deployment directory not found: $APP_DIR"
  cd "$APP_DIR"
  [[ -f "docker-compose.yml" ]] || fail "docker-compose.yml not found in $APP_DIR"
  [[ -f ".env" ]] || fail ".env file not found in $APP_DIR. Create it from .env.example before deploying."

  set -a
  # shellcheck disable=SC1091
  source ".env"
  set +a

  [[ -n "${PGPASSWORD:-}" ]] || fail "PGPASSWORD must be set in .env"
  [[ -n "${JWT_SECRET:-}" ]] || fail "JWT_SECRET must be set in .env"
  if [[ ${#JWT_SECRET} -lt 32 ]]; then
    fail "JWT_SECRET must be at least 32 characters long for HMAC-SHA256"
  fi
}

check_port_availability() {
  local host_port="${GNS_HOST_PORT:-18080}"
  local backend_running="false"

  if docker ps --filter "name=^${BACKEND_SERVICE}$" --filter "status=running" --format '{{.Names}}' | grep -qx "${BACKEND_SERVICE}"; then
    backend_running="true"
  fi

  if [[ "$backend_running" == "false" ]] && command -v ss >/dev/null 2>&1; then
    if ss -ltn | awk '{print $4}' | grep -Eq "(:|\\[):?${host_port}$"; then
      fail "Port ${host_port} is already in use by another process on the VPS. Aborting."
    fi
  fi
  log "Port ${host_port} check passed."
}

wait_for_container_healthy() {
  local container="$1"
  local elapsed=0
  log "Waiting for container '${container}' to become healthy (timeout: ${MAX_WAIT_SECONDS}s)..."
  while [[ $elapsed -lt $MAX_WAIT_SECONDS ]]; do
    local status
    status="$(docker inspect --format='{{if .State.Health}}{{.State.Health.Status}}{{else}}{{.State.Status}}{{end}}' "$container" 2>/dev/null || echo "missing")"
    if [[ "$status" == "healthy" ]]; then
      log "Container '${container}' is healthy."
      return 0
    fi
    if [[ "$status" == "exited" || "$status" == "dead" ]]; then
      log "Container '${container}' stopped unexpectedly (status: ${status})."
      return 1
    fi
    sleep 3
    elapsed=$((elapsed + 3))
  done
  log "Timed out waiting for '${container}' to become healthy."
  return 1
}

verify_http_health() {
  local host_port="${GNS_HOST_PORT:-18080}"
  local url="http://127.0.0.1:${host_port}/api/public/system-status"
  local response
  response="$(curl -fsS --max-time 10 "$url")" || return 1
  log "Health endpoint ${url} responded: ${response}"
}

rollback() {
  log "Initiating rollback of '${BACKEND_SERVICE}' without touching database volume..."
  if docker image inspect "$ROLLBACK_IMAGE" >/dev/null 2>&1; then
    docker tag "$ROLLBACK_IMAGE" "$IMAGE_NAME"
    docker compose -p "$COMPOSE_PROJECT" up -d --no-deps --no-build "$BACKEND_SERVICE"
    if wait_for_container_healthy "$BACKEND_SERVICE" && verify_http_health; then
      log "Rollback succeeded. Previous version is healthy."
    else
      log "CRITICAL: Rollback container did not pass health check. Inspect logs with: docker compose -p ${COMPOSE_PROJECT} logs --tail=100 ${BACKEND_SERVICE}"
    fi
  else
    log "No previous image (${ROLLBACK_IMAGE}) found for automatic rollback."
  fi
}

main() {
  check_prerequisites
  check_port_availability

  if docker image inspect "$IMAGE_NAME" >/dev/null 2>&1; then
    log "Tagging current image as ${ROLLBACK_IMAGE} for rollback safety..."
    docker tag "$IMAGE_NAME" "$ROLLBACK_IMAGE"
  fi

  log "Building ${BACKEND_SERVICE} image..."
  docker compose -p "$COMPOSE_PROJECT" build "$BACKEND_SERVICE"

  log "Ensuring ${DB_SERVICE} is running and healthy..."
  docker compose -p "$COMPOSE_PROJECT" up -d --no-deps "$DB_SERVICE"
  wait_for_container_healthy "$DB_SERVICE" || fail "${DB_SERVICE} failed to become healthy."

  log "Deploying ${BACKEND_SERVICE}..."
  docker compose -p "$COMPOSE_PROJECT" up -d --no-deps "$BACKEND_SERVICE"

  if ! wait_for_container_healthy "$BACKEND_SERVICE" || ! verify_http_health; then
    log "Deployment health check failed. Recent backend logs:"
    docker compose -p "$COMPOSE_PROJECT" logs --tail=50 "$BACKEND_SERVICE" || true
    rollback
    fail "Deployment failed and was rolled back."
  fi

  log "GNS deployment completed successfully."
}

main "$@"
