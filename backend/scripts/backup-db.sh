#!/usr/bin/env bash
set -euo pipefail
umask 077

BACKUP_DIR="${BACKUP_DIR:-/srv/backups/inventory}"
REMOTE="${REMOTE:-gdrive:inventory-backups}"
LOCAL_RETENTION_DAYS="${LOCAL_RETENTION_DAYS:-14}"
REMOTE_RETENTION_DAYS="${REMOTE_RETENTION_DAYS:-90d}"

PG_USER="${PG_USER:-iiitnr}"
PG_DATABASE="${PG_DATABASE:-iiitnr_inventory}"

log() { echo "[$(date '+%Y-%m-%d %H:%M:%S')] $*"; }

if [[ -z "${CONTAINER:-}" ]]; then
    mapfile -t postgres_containers < <(
        podman ps --format '{{.Names}} {{.Image}}' | awk '$2 ~ /postgres/ {print $1}'
    )
    if (( ${#postgres_containers[@]} == 0 )); then
        log "ERROR: no running postgres container found. Set CONTAINER=<name> explicitly."
        exit 1
    fi
    if (( ${#postgres_containers[@]} > 1 )); then
        log "ERROR: multiple running postgres containers found (${postgres_containers[*]}). Set CONTAINER=<name> explicitly."
        exit 1
    fi
    CONTAINER="${postgres_containers[0]}"
fi

mkdir -p "$BACKUP_DIR"
chmod 700 "$BACKUP_DIR"

STAMP="$(date +%Y%m%d_%H%M%S)"
FILE="$BACKUP_DIR/inventory_${STAMP}.sql.gz"
PARTIAL="$FILE.partial"

# Only ever remove an incomplete temp file. A completed dump stays on disk even
# if a later upload or pruning step fails.
cleanup() {
    local rc=$?
    if [[ -f "$PARTIAL" ]]; then
        if [[ $rc -ne 0 ]]; then
            log "ERROR: backup failed (exit $rc), removing partial file $PARTIAL"
        fi
        rm -f "$PARTIAL"
    fi
}
trap cleanup EXIT

log "Starting backup of db '$PG_DATABASE' from container '$CONTAINER'"

podman exec "$CONTAINER" pg_dump -U "$PG_USER" -d "$PG_DATABASE" | gzip > "$PARTIAL"

if [[ ! -s "$PARTIAL" ]]; then
    log "ERROR: dump file $PARTIAL is empty or missing — aborting before upload."
    exit 1
fi

if ! gzip -t "$PARTIAL"; then
    log "ERROR: dump file $PARTIAL failed gzip integrity check — aborting before upload."
    exit 1
fi

chmod 600 "$PARTIAL"
mv "$PARTIAL" "$FILE"

SIZE="$(du -h "$FILE" | cut -f1)"
log "Dump created: $FILE ($SIZE)"

log "Uploading to $REMOTE"
rclone copy "$FILE" "$REMOTE" --transfers 1

log "Pruning local backups older than ${LOCAL_RETENTION_DAYS} days"
find "$BACKUP_DIR" -type f -name 'inventory_*.sql.gz' -mtime +"$LOCAL_RETENTION_DAYS" -delete

log "Pruning remote backups older than ${REMOTE_RETENTION_DAYS}"
rclone delete "$REMOTE" --min-age "$REMOTE_RETENTION_DAYS" --include 'inventory_*.sql.gz'

log "Backup complete."
