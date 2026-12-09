#!/usr/bin/env bash
set -euo pipefail

BACKEND_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$BACKEND_DIR"

if [[ ! -f .env ]]; then
  echo "Missing backend/.env. Copy .env.example to .env and set the database values first." >&2
  exit 1
fi

set -a
. ./.env
set +a

UPLOAD_DIR="${APP_UPLOAD_DIR:-./uploads}"
if [[ "$UPLOAD_DIR" != /* ]]; then
  UPLOAD_DIR="$BACKEND_DIR/$UPLOAD_DIR"
fi
if [[ ! -d "$UPLOAD_DIR" ]]; then
  echo "Upload directory does not exist: $UPLOAD_DIR" >&2
  exit 1
fi

TIMESTAMP="$(date '+%Y%m%d-%H%M%S')"
BACKUP_DIR="${1:-$BACKEND_DIR/backups/pre-migration-$TIMESTAMP}"
mkdir -p "$BACKUP_DIR"

docker compose exec -T postgres pg_dump \
  -U "${DB_USERNAME:-systemdesign}" \
  -d "${DB_NAME:-systemdesign_marketplace}" \
  --format=custom > "$BACKUP_DIR/marketplace.dump"

tar -czf "$BACKUP_DIR/uploads.tar.gz" -C "$UPLOAD_DIR" .

cat > "$BACKUP_DIR/manifest.txt" <<EOF
created_at=$TIMESTAMP
database=${DB_NAME:-systemdesign_marketplace}
upload_dir=$UPLOAD_DIR
EOF

echo "Database and uploads backed up to: $BACKUP_DIR"
