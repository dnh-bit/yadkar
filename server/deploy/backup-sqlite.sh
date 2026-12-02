#!/usr/bin/env bash
set -euo pipefail
DB="${1:-/var/lib/yadkar/yadkar.db}"
OUT_DIR="${2:-/var/backups/yadkar}"
KEEP="${3:-14}"
TS="$(date -u +%Y%m%dT%H%M%SZ)"
mkdir -p "$OUT_DIR"
TMP="$OUT_DIR/yadkar-$TS.db"
sqlite3 "$DB" ".backup '$TMP'"
gzip -9 "$TMP"
find "$OUT_DIR" -maxdepth 1 -name "yadkar-*.db.gz" -type f | sort -r | tail -n +"$((KEEP+1))" | while read -r f; do rm -f "$f"; done
