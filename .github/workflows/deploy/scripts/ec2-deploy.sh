set -euo pipefail

if [ ! -f /opt/stackup/.env.prod ]; then
  echo "Missing /opt/stackup/.env.prod on EC2" >&2
  exit 1
fi

upsert_env() {
  local key="$1"
  local value="$2"
  local file="/opt/stackup/.env.prod"
  if grep -q "^${key}=" "$file"; then
    sed -i "s|^${key}=.*|${key}=${value}|" "$file"
  else
    echo "${key}=${value}" >> "$file"
  fi
}

mkdir -p /opt/stackup/services/postgres-database /opt/stackup/services/redis-database
curl -fsSL "${RAW_URL}/${COMPOSE_REF}/compose.prod.yaml" -o /opt/stackup/compose.prod.yaml
curl -fsSL "${RAW_URL}/${COMPOSE_REF}/services/postgres-database/compose.yaml" -o /opt/stackup/services/postgres-database/compose.yaml
curl -fsSL "${RAW_URL}/${COMPOSE_REF}/services/redis-database/compose.yaml" -o /opt/stackup/services/redis-database/compose.yaml

upsert_env "IMAGE_TAG" "${IMAGE_TAG}"

auto_sslip="$(grep -E '^AUTO_SSLIP=' /opt/stackup/.env.prod | tail -n 1 | cut -d= -f2- | tr -d '\r"' || true)"
if [ "$auto_sslip" = "true" ] && [ -n "${PUBLIC_IP:-}" ] && [ "$PUBLIC_IP" != "None" ]; then
  sslip_host="${PUBLIC_IP//./-}.sslip.io"
  sslip_url="https://${sslip_host}"
  upsert_env "SITE_ADDRESS" "$sslip_host"
  upsert_env "MAIL_BASE_URL" "$sslip_url"
  upsert_env "CORS_ALLOWED_ORIGIN" "$sslip_url"
  upsert_env "COOKIE_SECURE" "true"
  echo "Configured temporary sslip.io domain: ${sslip_url}"
fi

chmod 600 /opt/stackup/.env.prod

docker compose -f /opt/stackup/compose.prod.yaml --env-file /opt/stackup/.env.prod pull
docker compose -f /opt/stackup/compose.prod.yaml --env-file /opt/stackup/.env.prod up -d --wait --remove-orphans

site_address="$(grep -E '^SITE_ADDRESS=' /opt/stackup/.env.prod | tail -n 1 | cut -d= -f2- | tr -d '\r"' || true)"
if [ -n "$site_address" ] && [ "$site_address" != ":80" ] && [[ "$site_address" != http://* ]]; then
  host="${site_address#https://}"
  host="${host%%/*}"
  curl -fsSk --retry 8 --retry-delay 3 --retry-connrefused \
    --resolve "${host}:443:127.0.0.1" \
    "https://${host}/api/health"
else
  curl -fsS --retry 5 --retry-delay 2 --retry-connrefused http://127.0.0.1/api/health
fi
echo ""
docker image prune -f
