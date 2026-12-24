#!/usr/bin/env bash
# All unit and context tests, against a throwaway PostgreSQL.
set -euo pipefail
cd "$(dirname "$0")/.."
db="attendance-test-db-$$"
trap 'docker rm -f "$db" > /dev/null 2>&1 || true' EXIT
docker run -d --name "$db" -p 127.0.0.1::5432 -e POSTGRES_DB=shecancode -e POSTGRES_PASSWORD=test postgres:15-alpine > /dev/null
for _ in $(seq 30); do docker exec "$db" pg_isready -q -h 127.0.0.1 -U postgres -d shecancode && break; sleep 1; done
export SPRING_DATASOURCE_URL="jdbc:postgresql://$(docker port "$db" 5432/tcp | head -1)/shecancode"
export SPRING_DATASOURCE_USERNAME=postgres SPRING_DATASOURCE_PASSWORD=test SQL_INIT_MODE=always
# Nothing listens here: the tests must not talk to a real broker.
export SPRING_KAFKA_BOOTSTRAP_SERVERS=127.0.0.1:1
mvn -B -ntp test
