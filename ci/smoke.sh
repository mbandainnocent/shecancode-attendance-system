#!/usr/bin/env bash
# Starts the built image with its own database and checks that it really serves.
#   ci/smoke.sh <image>
set -euo pipefail
IMAGE="${1:?usage: smoke.sh <image>}"
id="attendance-smoke-$$"
cleanup() { docker logs "$id" > smoke.log 2>&1 || true; docker rm -f "$id" "$id-db" > /dev/null 2>&1 || true; docker network rm "$id" > /dev/null 2>&1 || true; }
trap cleanup EXIT
docker network create "$id" > /dev/null
docker run -d --name "$id-db" --network "$id" -e POSTGRES_DB=app -e POSTGRES_PASSWORD=smoke postgres:15-alpine > /dev/null
for _ in $(seq 30); do docker exec "$id-db" pg_isready -q -h 127.0.0.1 -U postgres -d app && break; sleep 1; done
docker run -d --name "$id" --network "$id" -p 127.0.0.1::8081 \
  -e SPRING_DATASOURCE_URL="jdbc:postgresql://$id-db:5432/app" -e SPRING_DATASOURCE_USERNAME=postgres \
  -e SPRING_DATASOURCE_PASSWORD=smoke -e SPRING_KAFKA_BOOTSTRAP_SERVERS=127.0.0.1:1 \
  -e APP_JWT_SECRET=smoke-only-secret-smoke-only-secret-smoke "$IMAGE" > /dev/null
url="http://$(docker port "$id" 8081/tcp | head -1)"
for _ in $(seq 90); do curl -fsS -o /dev/null "$url/actuator/health" 2> /dev/null && break; sleep 1; done
expect() { got=$(curl -s -o /dev/null -w '%{http_code}' "${@:2}"); [ "$got" = "$1" ] && echo "PASS $1 ${*: -1}" || { echo "FAIL expected $1, got $got: ${*: -1}"; exit 1; }; }
expect 200 "$url/actuator/health"
expect 200 "$url/v3/api-docs"
expect 401 "$url/api/v1/programs"
expect 401 -X POST -H 'Content-Type: application/json' -d '{"email":"admin@shecancode.org","password":"wrong"}' "$url/api/v1/auth/login"
