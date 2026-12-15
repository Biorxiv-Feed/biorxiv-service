#!/usr/bin/env bash
# Daily Postgres dump for the prod compose stack. Keeps the last 14 days.
# Run from cron, e.g.:  30 3 * * * /home/<user>/biorxiv-service/backup.sh >> /home/<user>/backups/biorxiv-backup.log 2>&1
set -euo pipefail

APP_DIR="$(cd "$(dirname "$0")" && pwd)"
BACKUP_DIR="${BACKUP_DIR:-$HOME/backups}"
KEEP_DAYS="${KEEP_DAYS:-14}"

cd "$APP_DIR"
mkdir -p "$BACKUP_DIR"

file="$BACKUP_DIR/biorxiv_$(date +%F_%H%M).sql.gz"
# POSTGRES_USER / POSTGRES_DB are read inside the container, where compose already set them
docker compose -f docker-compose.prod.yaml exec -T db \
  sh -c 'pg_dump -U "$POSTGRES_USER" "$POSTGRES_DB"' | gzip > "$file.tmp"
mv "$file.tmp" "$file"

find "$BACKUP_DIR" -name 'biorxiv_*.sql.gz' -mtime +"$KEEP_DAYS" -delete
echo "$(date -Is) backup written: $file"
