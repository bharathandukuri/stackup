#!/usr/bin/env bash
set -euo pipefail

ENV_FILE="/opt/stackup/.env.prod"
COMPOSE_FILE="/opt/stackup/compose.prod.yaml"

if [[ ! -f "$ENV_FILE" ]]; then
  echo "Missing ${ENV_FILE} on EC2" >&2
  exit 1
fi

get_env() {
  local key="$1"
  local line
  line="$(grep -E "^${key}=" "$ENV_FILE" | tail -n 1 || true)"
  line="${line#*=}"
  line="${line%$'\r'}"
  if [[ "$line" == \"*\" && "$line" == *\" ]]; then
    line="${line:1:${#line}-2}"
  elif [[ "$line" == \'*\' && "$line" == *\' ]]; then
    line="${line:1:${#line}-2}"
  fi
  printf '%s' "$line"
}

upsert_env() {
  local key="$1"
  local value="$2"
  if grep -q "^${key}=" "$ENV_FILE"; then
    sed -i "s|^${key}=.*|${key}=${value}|" "$ENV_FILE"
  else
    printf '%s=%s\n' "$key" "$value" >> "$ENV_FILE"
  fi
}

mkdir -p /opt/stackup/services/postgres-database /opt/stackup/services/redis-database
curl -fsSL "${RAW_URL}/${COMPOSE_REF}/compose.prod.yaml" -o "$COMPOSE_FILE"
curl -fsSL "${RAW_URL}/${COMPOSE_REF}/services/postgres-database/compose.yaml" -o /opt/stackup/services/postgres-database/compose.yaml
curl -fsSL "${RAW_URL}/${COMPOSE_REF}/services/redis-database/compose.yaml" -o /opt/stackup/services/redis-database/compose.yaml

upsert_env "IMAGE_TAG" "${IMAGE_TAG}"

auto_sslip="$(get_env AUTO_SSLIP)"
if [[ "$auto_sslip" == "true" && -n "${PUBLIC_IP:-}" && "$PUBLIC_IP" != "None" ]]; then
  sslip_host="${PUBLIC_IP//./-}.sslip.io"
  sslip_url="https://${sslip_host}"
  upsert_env "SITE_ADDRESS" "$sslip_host"
  upsert_env "MAIL_BASE_URL" "$sslip_url"
  upsert_env "CORS_ALLOWED_ORIGIN" "$sslip_url"
  upsert_env "COOKIE_SECURE" "true"
  echo "Configured temporary sslip.io domain: ${sslip_url}"
fi

required_vars=(
  DOCKERHUB_USERNAME
  DATABASE_USERNAME
  DATABASE_PASSWORD
  REDIS_PASSWORD
  JWT_SECRET
)
missing_vars=()
for var in "${required_vars[@]}"; do
  if [[ -z "$(get_env "$var")" ]]; then
    missing_vars+=("$var")
  fi
done
if (( ${#missing_vars[@]} > 0 )); then
  echo "Missing or empty required variables in ${ENV_FILE}: ${missing_vars[*]}" >&2
  exit 1
fi

jwt_secret="$(get_env JWT_SECRET)"
if (( ${#jwt_secret} < 32 )); then
  echo "JWT_SECRET in ${ENV_FILE} must be at least 32 characters long" >&2
  exit 1
fi

chmod 600 "$ENV_FILE"

compose() {
  docker compose -f "$COMPOSE_FILE" --env-file "$ENV_FILE" "$@"
}

compose pull
if ! compose up -d --wait --remove-orphans; then
  echo "=== docker compose ps -a ===" >&2
  compose ps -a >&2 || true
  echo "=== assessment-service logs (tail 150) ===" >&2
  compose logs --no-color --tail 150 assessment-service >&2 || true
  echo "=== other service logs (tail 40) ===" >&2
  compose logs --no-color --tail 40 postgres redis web-client caddy >&2 || true
  exit 1
fi

site_address="$(get_env SITE_ADDRESS)"
case "$site_address" in
  ""|":80"|http://*)
    curl -fsS --retry 5 --retry-delay 2 --retry-connrefused http://127.0.0.1/api/health
    ;;
  *)
    host="${site_address#https://}"
    host="${host%%/*}"
    curl -fsSk --retry 8 --retry-delay 3 --retry-connrefused \
      --resolve "${host}:443:127.0.0.1" \
      "https://${host}/api/health"
    ;;
esac
echo ""
docker image prune -f
