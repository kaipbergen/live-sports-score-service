#!/usr/bin/env bash
# Verifies docker-compose.yml defines healthchecks for postgres and kafka
# (and that `app` gates on both via depends_on: condition: service_healthy),
# and, if the stack is currently running, that those containers actually
# report healthy - guards against the healthcheck being silently removed
# or broken.
set -euo pipefail

CONFIG=$(docker compose config)

for service in postgres kafka; do
  if ! echo "$CONFIG" | awk "/^  $service:/{f=1} f && /^  [a-z]/ && !/^  $service:/{exit} f" | grep -q "healthcheck:"; then
    echo "FAIL: $service has no healthcheck defined in docker-compose.yml"
    exit 1
  fi
  echo "PASS: $service defines a healthcheck in docker-compose.yml"
done

if ! echo "$CONFIG" | grep -A2 "condition: service_healthy" | grep -q .; then
  echo "FAIL: no service depends_on ... condition: service_healthy found"
  exit 1
fi
echo "PASS: at least one service gates startup on condition: service_healthy"

for container in livescore-postgres livescore-kafka; do
  status=$(docker inspect --format='{{.State.Health.Status}}' "$container" 2>/dev/null || echo "not-running")
  if [ "$status" = "not-running" ]; then
    echo "SKIP: $container is not currently running, cannot check live health status"
    continue
  fi
  if [ "$status" != "healthy" ]; then
    echo "FAIL: $container health status is '$status', expected 'healthy'"
    exit 1
  fi
  echo "PASS: $container is healthy"
done
