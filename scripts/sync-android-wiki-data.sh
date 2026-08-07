#!/usr/bin/env bash
# Varmista wiki-testidata ennen Android-buildia (index.dump + snapshotit).
# Käyttö (Katselin/scripts):
#   ./sync-android-wiki-data.sh
#
# Vaatii: Meilisearch käynnissä http://127.0.0.1:7700 wiki-indekseillä.
# Windows-kehityksessä aja ensin:
#   cd ../Kotisatama && .\scripts\sync-android-wiki-test-data.ps1

set -euo pipefail

KATSELIN_ROOT="$(cd "$(dirname "$0")/.." && pwd)"
ENGINE_ROOT="${KATSELIN_ENGINE_ROOT:-$KATSELIN_ROOT/../Kotisatama}"
DATA="$ENGINE_ROOT/index-data"
DUMP="$DATA/index.dump"
MEILI_URL="${MEILI_URL:-http://127.0.0.1:7700}"

if [[ ! -f "$ENGINE_ROOT/mach" ]]; then
  echo "Engine root not found: $ENGINE_ROOT" >&2
  exit 1
fi

missing=0
for snap in snapshots-full snapshots-lapsi; do
  articles="$DATA/$snap/articles"
  if [[ ! -d "$articles" ]] || [[ -z "$(ls -A "$articles"/*.html 2>/dev/null || true)" ]]; then
    echo "Missing wiki snapshots: $articles" >&2
    missing=1
  fi
done

if [[ -f "$DUMP" ]]; then
  size=$(stat -c%s "$DUMP" 2>/dev/null || stat -f%z "$DUMP")
  min_size=2000
  if [[ "$size" -lt "$min_size" ]]; then
    echo "index.dump too small ($size bytes, need >= $min_size): $DUMP" >&2
    echo "Re-export wiki dump on Windows:" >&2
    echo "  cd ../Kotisatama && .\\scripts\\sync-android-wiki-test-data.ps1" >&2
    exit 1
  fi
  echo "index.dump OK ($size bytes): $DUMP"
  exit 0
fi

echo "index.dump missing at $DUMP" >&2

if command -v curl >/dev/null 2>&1; then
  if curl -sf "$MEILI_URL/health" >/dev/null 2>&1; then
    echo "Exporting Meilisearch dump from $MEILI_URL ..."
    dump_dir="$DATA/meilisearch-dumps"
    mkdir -p "$dump_dir"
    task=$(curl -sf -X POST "$MEILI_URL/dumps" | sed -n 's/.*"taskUid"[[:space:]]*:[[:space:]]*\([0-9]*\).*/\1/p')
    if [[ -n "$task" ]]; then
      for _ in $(seq 1 120); do
        status=$(curl -sf "$MEILI_URL/tasks/$task" | sed -n 's/.*"status"[[:space:]]*:[[:space:]]*"\([^"]*\)".*/\1/p')
        if [[ "$status" == "succeeded" ]]; then
          latest=$(ls -t "$dump_dir"/*.dump 2>/dev/null | head -1)
          if [[ -n "$latest" ]]; then
            cp -f "$latest" "$DUMP"
            echo "index.dump created: $DUMP"
            exit 0
          fi
        fi
        if [[ "$status" == "failed" ]]; then
          echo "Meilisearch dump export failed" >&2
          exit 1
        fi
        sleep 0.5
      done
    fi
  fi
fi

echo "" >&2
echo "Run on Windows (PowerShell, Kotisatama repo):" >&2
echo "  .\\scripts\\start-meilisearch-dev.ps1" >&2
echo "  .\\scripts\\sync-android-wiki-test-data.ps1" >&2
exit 1
