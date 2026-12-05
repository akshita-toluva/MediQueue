#!/usr/bin/env bash
# MediQueue database backup (runs on the server, nightly via cron).
#   Manual run:   bash ~/mediqueue/deploy/backup.sh
#   Output:       ~/backups/mediqueue-YYYY-MM-DD-HHMM.dump  (pg_dump custom format, compressed)
#   Restore:      docker compose exec -T postgres pg_restore -U mediqueue -d <db> < <file>.dump
# Keeps 14 days of dumps. A failed dump never leaves a half-written file behind.
set -euo pipefail

BACKUP_DIR="$HOME/backups"
KEEP_DAYS=14
FILE="$BACKUP_DIR/mediqueue-$(date +%F-%H%M).dump"

mkdir -p "$BACKUP_DIR"
trap 'rm -f "$FILE"; echo "$(date -Is) backup FAILED" >> "$BACKUP_DIR/backup.log"' ERR

# Run from the project folder so docker compose finds docker-compose.yml
cd "$(dirname "$0")/.."

docker compose exec -T postgres pg_dump -U mediqueue -d mediqueue -Fc > "$FILE"

find "$BACKUP_DIR" -name 'mediqueue-*.dump' -mtime +"$KEEP_DAYS" -delete
echo "$(date -Is) backup ok: $FILE ($(du -h "$FILE" | cut -f1))" >> "$BACKUP_DIR/backup.log"
