#!/bin/sh
# Run with PostgreSQL client tools. Backups must be stored off-host separately.
set -eu
umask 077
base=${BACKUP_DIR:-/backups}
media=${MEDIA_DIR:-/data}
mkdir -p "$base"
while :; do
 stamp=$(date -u +%Y%m%dT%H%M%SZ)
 tmp=$(mktemp -d "$base/.pending.XXXXXXXX")
 trap 'rm -rf "$tmp"' EXIT
 pg_dump -Fc -f "$tmp/database.dump"
 pg_restore --list "$tmp/database.dump" >/dev/null
 tar -C "$media" -czf "$tmp/media.tar.gz" .
 (cd "$tmp" && sha256sum database.dump media.tar.gz > SHA256SUMS)
 mv "$tmp" "$base/tako-$stamp"
 trap - EXIT
 echo "Backup $stamp OK"
 [ "${BACKUP_LOOP:-0}" = 1 ] || exit 0
 sleep 86400
done
