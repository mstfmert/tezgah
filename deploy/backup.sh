#!/bin/sh
# Writes a compressed, self-contained dump of the Tezgah database and prunes old ones.
#
# Connection comes from the standard libpq variables (PGHOST, PGPORT, PGUSER, PGPASSWORD,
# PGDATABASE). BACKUP_DIR (default /backups) and KEEP_DAYS (default 14) control where dumps go
# and how long they stay. Copy BACKUP_DIR off the machine (restic, rclone, a provider snapshot):
# a backup on the same disk as the database is not a backup.
#
# The dump holds emails, phone numbers and messages only in encrypted form, but listings and
# display names in clear. It is useless without TEZGAH_KEYS, so keep the keys backed up too,
# and in a different place from the dumps.
set -eu

dir="${BACKUP_DIR:-/backups}"
keep="${KEEP_DAYS:-14}"
stamp="$(date -u +%Y%m%dT%H%M%SZ)"
file="$dir/tezgah-$stamp.dump"

mkdir -p "$dir"
started=$(date +%s)
# Custom format: compressed, restorable table by table, and checked by pg_restore below.
pg_dump --format=custom --compress=6 --no-owner --no-privileges --file="$file.partial"
# A dump pg_restore can't read is worse than none: it looks like a backup.
pg_restore --list "$file.partial" > /dev/null
mv "$file.partial" "$file"
sha256sum "$file" > "$file.sha256"

find "$dir" -name 'tezgah-*.dump*' -type f -mtime +"$keep" -delete
echo "backup ok: $file ($(wc -c < "$file") bytes, $(( $(date +%s) - started )) s)"
