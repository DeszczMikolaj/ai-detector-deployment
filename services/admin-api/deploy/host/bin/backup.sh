#!/bin/bash
# Kopia bazy panelu do S3 (#47; backups/db/, wygasanie po 30 dniach — U-28). Uruchamia admin-backup.timer.
# Zrzut najpierw do pliku i sprawdzenie spisu treści archiwum — do S3 trafia tylko kompletna kopia.
set -euo pipefail
. /opt/admin/host.env
cd /opt/admin

for _ in $(seq 1 24); do
  docker compose exec -T db pg_isready -q -U detector_app -d detector && break
  sleep 5
done

dump=$(mktemp /var/tmp/admin-db-XXXXXX.dump)
trap 'rm -f "$dump"' EXIT
docker compose exec -T db sh -c 'pg_dump -Fc -U "$POSTGRES_USER" -d detector' > "$dump"
docker compose exec -T db pg_restore --list < "$dump" > /dev/null

key="backups/db/$(date -u +%Y-%m-%dT%H%M%SZ).dump"
aws s3 cp "$dump" "s3://$BUCKET/$key" --region "$REGION" --only-show-errors
echo "event=db_backup_saved key=$key bytes=$(stat -c %s "$dump")"
