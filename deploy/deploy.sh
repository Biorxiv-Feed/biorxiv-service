#!/usr/bin/env bash
# Pulls the app image and restarts the prod compose stack. Run by the deploy job in
# .github/workflows/docker-publish.yml through a forced command in ~/.ssh/authorized_keys:
#   command="/home/<user>/biorxiv-service/deploy.sh",restrict ssh-ed25519 AAAA... biorxiv-github-deploy
# The image tag comes from APP_TAG in .env (default latest); pin sha-<short> there to pause auto-deploy.
set -euo pipefail

APP_DIR="$(cd "$(dirname "$0")" && pwd)"
cd "$APP_DIR"

echo "deploy started $(date -Is)"
docker compose -f docker-compose.prod.yaml pull --quiet app
docker compose -f docker-compose.prod.yaml up -d
docker image prune -f
docker compose -f docker-compose.prod.yaml ps app
echo "deploy finished $(date -Is)"
