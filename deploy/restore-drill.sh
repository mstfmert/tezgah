#!/bin/sh
# Proves the newest backup can be restored: loads it into a scratch database next to the live one,
# checks the schema version and row counts, prints how long it took, and drops the copy. Run it
# monthly (and after every schema change); a backup that was never restored is a hope, not a plan.
#
#   docker compose run --rm backup /scripts/restore-drill.sh
#
# Uses the same PG* variables as backup.sh. Never touches the live database's data.
set -eu

dir="${BACKUP_DIR:-/backups}"
scratch="tezgah_restore_drill"
live="${PGDATABASE:-tezgah}"

latest="$(ls -1t "$dir"/tezgah-*.dump 2>/dev/null | head -n 1)"
[ -n "$latest" ] || { echo "no backups in $dir" >&2; exit 1; }
if [ -f "$latest.sha256" ]; then
  ( cd "$(dirname "$latest")" && sha256sum -c "$(basename "$latest").sha256" > /dev/null ) || { echo "checksum mismatch: $latest" >&2; exit 1; }
fi

started=$(date +%s)
dropdb --if-exists "$scratch"
createdb "$scratch"
trap 'dropdb --if-exists "$scratch"' EXIT
pg_restore --exit-on-error --no-owner --no-privileges --dbname="$scratch" "$latest"

count() { psql --dbname="$1" --tuples-only --no-align --command="$2"; }
version="$(count "$scratch" "SELECT max(version::int) FROM flyway_schema_history WHERE success")"
live_version="$(count "$live" "SELECT max(version::int) FROM flyway_schema_history WHERE success")"
echo "schema version: backup $version, live $live_version"

for table in users listings messages conversations reports; do
  restored="$(count "$scratch" "SELECT count(*) FROM $table")"
  current="$(count "$live" "SELECT count(*) FROM $table")"
  echo "$table: backup $restored, live $current"
  # The live database keeps growing after the dump, but it never has rows the dump lacked so badly
  # that the backup is empty while the live table is not.
  if [ "$restored" -eq 0 ] && [ "$current" -gt 0 ]; then
    echo "backup has no $table rows but the live database does" >&2
    exit 1
  fi
done

echo "restore drill ok: $(basename "$latest") restored in $(( $(date +%s) - started )) s"
