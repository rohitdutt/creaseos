#!/usr/bin/env bash
# Dumps the creaseos database and uploads it to R2/S3. Run from cron on the host:
#   0 2 * * * cd /opt/creaseos && ./infra/scripts/backup-mysql-to-r2.sh >> /var/log/creaseos-backup.log 2>&1
# Needs: docker compose, the aws CLI, and these in the environment or .env:
#   DB_ROOT_PASSWORD, BACKUP_BUCKET, BACKUP_ENDPOINT (R2: https://<account>.r2.cloudflarestorage.com), and AWS_ACCESS_KEY_ID /
#   AWS_SECRET_ACCESS_KEY for a key that can only write to the backup bucket. Expire old backups with a bucket lifecycle rule.
set -euo pipefail

cd "$(dirname "$0")/../.."
if [ -f .env ]; then set -a; . ./.env; set +a; fi
: "${BACKUP_BUCKET:?set BACKUP_BUCKET}" "${BACKUP_ENDPOINT:?set BACKUP_ENDPOINT}" "${DB_ROOT_PASSWORD:?set DB_ROOT_PASSWORD}"

stamp="$(date -u +%Y%m%dT%H%M%SZ)"
file="creaseos-${stamp}.sql.gz"
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT

# single-transaction gives a consistent snapshot without locking the tables; the password is passed by environment, not argv
docker compose exec -T -e MYSQL_PWD="$DB_ROOT_PASSWORD" mysql \
  mysqldump -uroot --single-transaction --routines --triggers --no-tablespaces creaseos | gzip -9 > "$tmp/$file"

[ -s "$tmp/$file" ] || { echo "backup is empty, not uploading" >&2; exit 1; }
aws s3 cp "$tmp/$file" "s3://${BACKUP_BUCKET}/mysql/${file}" --endpoint-url "$BACKUP_ENDPOINT" --only-show-errors
echo "uploaded mysql/${file} ($(du -h "$tmp/$file" | cut -f1))"
