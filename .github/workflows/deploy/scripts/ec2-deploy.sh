set -euo pipefail

if [ ! -f /opt/stackup/.env.prod ]; then
  echo "Missing /opt/stackup/.env.prod on EC2" >&2
  exit 1
fi

mkdir -p /opt/stackup/services/postgres-database /opt/stackup/services/redis-database
curl -fsSL "${RAW_URL}/${COMPOSE_REF}/compose.prod.yaml" -o /opt/stackup/compose.prod.yaml
curl -fsSL "${RAW_URL}/${COMPOSE_REF}/services/postgres-database/compose.yaml" -o /opt/stackup/services/postgres-database/compose.yaml
curl -fsSL "${RAW_URL}/${COMPOSE_REF}/services/redis-database/compose.yaml" -o /opt/stackup/services/redis-database/compose.yaml

if grep -q '^IMAGE_TAG=' /opt/stackup/.env.prod; then
  sed -i "s|^IMAGE_TAG=.*|IMAGE_TAG=${IMAGE_TAG}|" /opt/stackup/.env.prod
else
  echo "IMAGE_TAG=${IMAGE_TAG}" >> /opt/stackup/.env.prod
fi
chmod 600 /opt/stackup/.env.prod

docker compose -f /opt/stackup/compose.prod.yaml --env-file /opt/stackup/.env.prod pull
docker compose -f /opt/stackup/compose.prod.yaml --env-file /opt/stackup/.env.prod up -d --wait --remove-orphans

curl -fsS --retry 5 --retry-delay 2 --retry-connrefused http://127.0.0.1/api/health
echo ""
docker image prune -f
