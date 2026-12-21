#!/usr/bin/env bash
# Sync the Bruno collection (bruno/WCC Platform) with the API defined by the current source.
#
#   ./scripts/bruno-sync.sh            create/refresh requests and their documentation
#   ./scripts/bruno-sync.sh --check    change nothing, exit 1 if the collection is outdated (CI)
#   ./scripts/bruno-sync.sh --prune    also delete requests whose endpoint no longer exists
#   ./scripts/bruno-sync.sh --spec F   use an existing OpenAPI JSON file instead of the source
#
# The OpenAPI document comes from booting the application on a free port with an empty in-memory
# database, so neither Docker, PostgreSQL nor credentials are needed.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SPEC=""
ARGS=()
while [ $# -gt 0 ]; do
  case "$1" in
    --check | --prune | --fail-on-change) ARGS+=("$1") ;;
    --spec) SPEC="${2:?--spec needs a file}"; shift ;;
    -h | --help) sed -n '2,10p' "$0" | sed 's/^# \{0,1\}//'; exit 0 ;;
    *) echo "Unknown option: $1" >&2; exit 2 ;;
  esac
  shift
done

if [ -z "$SPEC" ]; then
  WORK="$(mktemp -d)"
  APP_PID=""
  cleanup() {
    if [ -n "$APP_PID" ]; then
      kill "$APP_PID" 2>/dev/null || true
      wait "$APP_PID" 2>/dev/null || true
    fi
    rm -rf "$WORK"
  }
  trap cleanup EXIT

  echo "Building the application..."
  (cd "$ROOT" && ./gradlew -q bootJar)
  JAR="$(ls -t "$ROOT"/build/libs/*.jar | grep -v -- '-plain\.jar$' | head -1)"
  PORT="$(python3 -c 'import socket; s = socket.socket(); s.bind(("127.0.0.1", 0)); print(s.getsockname()[1])')"

  echo "Reading the OpenAPI document..."
  # Command-line arguments outrank environment variables, so a SPRING_DATASOURCE_URL exported in
  # the caller's shell can never make this connect to a real database.
  (cd "$WORK" && exec java -jar "$JAR" \
    --spring.profiles.active=memory \
    --spring.datasource.url="jdbc:h2:mem:bruno;MODE=PostgreSQL" \
    --spring.datasource.driver-class-name=org.h2.Driver \
    --spring.datasource.username=sa \
    --spring.datasource.password= \
    --spring.flyway.enabled=false \
    --app.seed.enabled=false \
    --storage.type=local \
    --server.address=127.0.0.1 \
    --server.port="$PORT") >"$WORK/app.log" 2>&1 &
  APP_PID=$!

  SPEC="$WORK/openapi.json"
  for _ in $(seq 1 90); do
    curl -sf -o "$SPEC" "http://127.0.0.1:$PORT/api-docs" && break
    if ! kill -0 "$APP_PID" 2>/dev/null; then break; fi
    sleep 1
  done
  if [ ! -s "$SPEC" ]; then
    echo "The application did not serve its OpenAPI document. Last log lines:" >&2
    tail -40 "$WORK/app.log" >&2
    exit 1
  fi
fi

python3 "$ROOT/scripts/bruno_sync.py" "$SPEC" ${ARGS[@]+"${ARGS[@]}"}
