#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT_DIR"

if [[ -f ".env" ]]; then
  set -a
  # shellcheck disable=SC1091
  source ".env"
  set +a
fi

if [[ "${SPRING_PROFILES_ACTIVE:-}" == *"prod"* ]]; then
  echo "ERROR: Refusing to run local seed script with SPRING_PROFILES_ACTIVE=${SPRING_PROFILES_ACTIVE}" >&2
  exit 1
fi

LOAD_CANDIDATES="${SEED_LOAD_CANDIDATES:-0}"
for arg in "$@"; do
  case "$arg" in
    --load)
      LOAD_CANDIDATES=500
      ;;
    --load-candidates=*)
      LOAD_CANDIDATES="${arg#*=}"
      ;;
    *)
      echo "Unknown option: $arg" >&2
      echo "Usage: $0 [--load | --load-candidates=N]" >&2
      exit 1
      ;;
  esac
done

export SPRING_PROFILES_ACTIVE=dev
export MAIL_ENABLED=false
export MAIL_OUTBOX_ENABLED=false
export ATTEMPT_EXPIRY_ENABLED=false
export ATTEMPT_STOP_RECOVERY_ENABLED=false

./services/assessment-service/mvnw -f services/assessment-service/pom.xml spring-boot:run \
  -Dspring-boot.run.arguments="--spring.main.web-application-type=none --app.seed.enabled=true --app.seed.exit-after-run=true --app.seed.load-candidates=${LOAD_CANDIDATES}"
