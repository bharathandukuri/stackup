#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT_DIR"

JAR_PATH="services/assessment-service/target/assessment-service-0.8.0.jar"
LOAD_DB="stackup_loadtest"
LOAD_REDIS_DB="1"
APP_PORT="18080"
NGINX_PORT="18081"
NGINX_CONTAINER="stackup-loadtest-nginx"
TMP_DIR="$(mktemp -d)"
APP_PID=""
STATS_PID=""

cleanup() {
  if [[ -n "$STATS_PID" ]]; then
    kill "$STATS_PID" 2>/dev/null || true
  fi
  if [[ -n "$APP_PID" ]]; then
    kill "$APP_PID" 2>/dev/null || true
    wait "$APP_PID" 2>/dev/null || true
  fi
  docker rm -f "$NGINX_CONTAINER" >/dev/null 2>&1 || true
  rm -rf "$TMP_DIR"
}
trap cleanup EXIT

reset_db_and_redis() {
  docker exec stackup-postgres-postgres-1 psql -U postgres -d postgres -c "DROP DATABASE IF EXISTS ${LOAD_DB} WITH (FORCE);" >/dev/null
  docker exec stackup-postgres-postgres-1 psql -U postgres -d postgres -c "CREATE DATABASE ${LOAD_DB};" >/dev/null
  docker exec stackup-redis-redis-1 redis-cli -n "${LOAD_REDIS_DB}" FLUSHDB >/dev/null
}

start_app() {
  local docker_host_ip
  docker_host_ip=$(docker network inspect bridge -f '{{(index .IPAM.Config 0).Gateway}}' 2>/dev/null || echo "172.17.0.1")
  cat > "${TMP_DIR}/nginx-api-proxy.conf" <<EOF
proxy_connect_timeout 10s;
proxy_send_timeout 60s;
proxy_read_timeout 60s;

set \$backend http://${docker_host_ip}:${APP_PORT};
rewrite ^/api/(.*)$ /\$1 break;
proxy_pass \$backend;
proxy_http_version 1.1;
proxy_set_header Host \$host;
proxy_set_header X-Real-IP \$remote_addr;
proxy_set_header X-Forwarded-For \$proxy_add_x_forwarded_for;
proxy_set_header X-Forwarded-Proto \$forwarded_proto;
proxy_set_header X-Forwarded-Prefix /api;
EOF

  docker rm -f "$NGINX_CONTAINER" >/dev/null 2>&1 || true
  docker run -d --name "$NGINX_CONTAINER" \
    --add-host=host.docker.internal:host-gateway \
    -p "${NGINX_PORT}:8080" \
    -v "${ROOT_DIR}/services/web-client/nginx.conf:/etc/nginx/conf.d/default.conf:ro" \
    -v "${TMP_DIR}/nginx-api-proxy.conf:/etc/nginx/includes/api-proxy.conf:ro" \
    nginx:1.27-alpine >/dev/null

  SPRING_PROFILES_ACTIVE=prod \
  SERVER_PORT="${APP_PORT}" \
  DATABASE_URL="jdbc:postgresql://localhost:5432/${LOAD_DB}" \
  DATABASE_USERNAME=postgres \
  DATABASE_PASSWORD=postgres \
  REDIS_HOST=localhost \
  REDIS_PORT=6379 \
  REDIS_USERNAME="" \
  REDIS_PASSWORD="" \
  REDIS_DATABASE="${LOAD_REDIS_DB}" \
  CORS_ALLOWED_ORIGIN="http://localhost:${NGINX_PORT}" \
  JWT_SECRET="load-test-only-jwt-secret-key-at-least-32-bytes" \
  MAIL_ENABLED=false \
  MAIL_OUTBOX_ENABLED=false \
  CAPTCHA_ENABLED=false \
  MEDIA_STORAGE_DIR="${TMP_DIR}/media" \
  TRUSTED_PROXY_REGEX=".*" \
  java -jar "$JAR_PATH" \
    --server.port="${APP_PORT}" \
    --app.rate-limit.rules.auth-login-ip.enabled=false \
    > "${TMP_DIR}/app.log" 2>&1 &
  APP_PID=$!

  for _ in $(seq 1 60); do
    if curl -fsS "http://localhost:${APP_PORT}/actuator/health/readiness" >/dev/null 2>&1; then
      for _ in $(seq 1 20); do
        if curl -fsS "http://localhost:${NGINX_PORT}/api/auth/captcha-config" >/dev/null 2>&1; then
          return 0
        fi
        sleep 0.5
      done
      echo "Nginx proxy failed to respond:" >&2
      docker logs "$NGINX_CONTAINER" >&2 || true
      exit 1
    fi
    sleep 1
  done
  echo "App failed to start:" >&2
  cat "${TMP_DIR}/app.log" >&2
  exit 1
}

stop_app() {
  if [[ -n "$APP_PID" ]]; then
    kill "$APP_PID" 2>/dev/null || true
    wait "$APP_PID" 2>/dev/null || true
    APP_PID=""
  fi
  docker rm -f "$NGINX_CONTAINER" >/dev/null 2>&1 || true
}

seed_db() {
  SPRING_PROFILES_ACTIVE=dev \
  DATABASE_URL="jdbc:postgresql://localhost:5432/${LOAD_DB}" \
  DATABASE_USERNAME=postgres \
  DATABASE_PASSWORD=postgres \
  REDIS_HOST=localhost \
  REDIS_PORT=6379 \
  REDIS_DATABASE="${LOAD_REDIS_DB}" \
  CORS_ALLOWED_ORIGIN="http://localhost:${NGINX_PORT}" \
  MAIL_ENABLED=false \
  MAIL_OUTBOX_ENABLED=false \
  ATTEMPT_EXPIRY_ENABLED=false \
  ATTEMPT_STOP_RECOVERY_ENABLED=false \
  MEDIA_STORAGE_DIR="${TMP_DIR}/media" \
  java -jar "$JAR_PATH" \
    --spring.main.web-application-type=none \
    --app.seed.enabled=true \
    --app.seed.exit-after-run=true \
    --app.seed.load-candidates=500 >/dev/null
}

sample_stats() {
  local out_file="$1"
  echo "timestamp,cpu_pct,rss_mb,pg_active,pg_idle,pg_total" > "$out_file"
  while true; do
    if [[ -n "$APP_PID" ]] && kill -0 "$APP_PID" 2>/dev/null; then
      local ps_line
      ps_line=$(ps -p "$APP_PID" -o %cpu=,rss= 2>/dev/null || echo "0 0")
      local cpu_pct rss_kb rss_mb
      cpu_pct=$(echo "$ps_line" | awk '{print $1}')
      rss_kb=$(echo "$ps_line" | awk '{print $2}')
      rss_mb=$(awk -v kb="${rss_kb:-0}" 'BEGIN {printf "%.1f", kb/1024}')
      local pg_counts
      pg_counts=$(docker exec stackup-postgres-postgres-1 psql -U postgres -d "${LOAD_DB}" -t -A -c \
        "SELECT COALESCE(SUM(CASE WHEN state='active' THEN 1 ELSE 0 END),0), COALESCE(SUM(CASE WHEN state='idle' THEN 1 ELSE 0 END),0), COUNT(*) FROM pg_stat_activity WHERE datname='${LOAD_DB}';" 2>/dev/null || echo "0|0|0")
      local pg_active pg_idle pg_total
      IFS='|' read -r pg_active pg_idle pg_total <<< "$pg_counts"
      echo "$(date +%H:%M:%S),${cpu_pct},${rss_mb},${pg_active},${pg_idle},${pg_total}" >> "$out_file"
    fi
    sleep 2
  done
}

echo "=== Building packaged JAR ==="
./services/assessment-service/mvnw -f services/assessment-service/pom.xml package -DskipTests -q
JAR_PATH="$(ls -t services/assessment-service/target/assessment-service-*.jar | head -1)"

echo "=== Run 1: Reset DB & Redis, Seed 500 Candidates, Run Main Load Test ==="
reset_db_and_redis
seed_db
start_app
sample_stats "${TMP_DIR}/stats_main.csv" &
STATS_PID=$!
LOAD_BASE_URL="http://localhost:${NGINX_PORT}/api" node scripts/load-test-500.mjs main
kill "$STATS_PID" 2>/dev/null || true
STATS_PID=""
stop_app

echo "=== Run 1 Resource Stats Summary (CPU%, RSS MB, PG Connections) ==="
awk -F',' 'NR>1 {
  if ($2+0 > max_cpu) max_cpu=$2+0;
  if ($3+0 > max_rss) max_rss=$3+0;
  if ($4+0 > max_act) max_act=$4+0;
  if ($6+0 > max_tot) max_tot=$6+0;
  sum_cpu+=$2+0; n++
} END {
  printf "samples=%d avg_cpu=%.1f%% max_cpu=%.1f%% max_rss=%.1fMB max_pg_active=%d max_pg_total=%d\n", n, (n?sum_cpu/n:0), max_cpu, max_rss, max_act, max_tot
}' "${TMP_DIR}/stats_main.csv"

echo "=== Run 2: Reset DB & Redis, Seed 500 Candidates, Run Ramp-Up Breaking Point Test ==="
reset_db_and_redis
seed_db
start_app
sample_stats "${TMP_DIR}/stats_ramp.csv" &
STATS_PID=$!
LOAD_BASE_URL="http://localhost:${NGINX_PORT}/api" node scripts/load-test-500.mjs ramp
kill "$STATS_PID" 2>/dev/null || true
STATS_PID=""
stop_app

echo "=== Run 2 Resource Stats Summary (CPU%, RSS MB, PG Connections) ==="
awk -F',' 'NR>1 {
  if ($2+0 > max_cpu) max_cpu=$2+0;
  if ($3+0 > max_rss) max_rss=$3+0;
  if ($4+0 > max_act) max_act=$4+0;
  if ($6+0 > max_tot) max_tot=$6+0;
  sum_cpu+=$2+0; n++
} END {
  printf "samples=%d avg_cpu=%.1f%% max_cpu=%.1f%% max_rss=%.1fMB max_pg_active=%d max_pg_total=%d\n", n, (n?sum_cpu/n:0), max_cpu, max_rss, max_act, max_tot
}' "${TMP_DIR}/stats_ramp.csv"
