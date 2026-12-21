#!/bin/sh
# Shared helpers. Sourced by the other scripts.
EXT_DIR="$(cd "$(dirname "$0")/.." && pwd)"
DOCS="/mnt/us/documents"
CLIPPINGS="$DOCS/My Clippings.txt"
LOG="$EXT_DIR/kindlestack.log"

[ -f "$EXT_DIR/kindlestack.conf" ] || { echo "Missing kindlestack.conf" >> "$LOG"; exit 1; }
. "$EXT_DIR/kindlestack.conf"

log() { echo "$(date '+%F %T') $*" >> "$LOG"; }
notify() { command -v lipc-set-prop >/dev/null 2>&1 && lipc-set-prop com.lab126.pillow pillowAlert "{\"clientParams\":{\"alertId\":\"ks\",\"show\":true,\"customStrings\":[{\"matchFirst\":\"TITLE\",\"replaceWith\":\"KindleStack\"},{\"matchFirst\":\"MESSAGE\",\"replaceWith\":\"$1\"}]}}" 2>/dev/null; log "$1"; }

# get URL OUTFILE   (curl preferred, busybox wget fallback)
get() {
  if command -v curl >/dev/null 2>&1; then curl -fsS -H "Authorization: Bearer $TOKEN" -o "$2" "$SERVER$1"
  else wget -q --header="Authorization: Bearer $TOKEN" -O "$2" "$SERVER$1"; fi
}
# post_file URL FILE
post_file() {
  if command -v curl >/dev/null 2>&1; then curl -fsS -H "Authorization: Bearer $TOKEN" --data-binary "@$2" "$SERVER$1"
  else wget -q -O - --header="Authorization: Bearer $TOKEN" --post-file="$2" "$SERVER$1"; fi
}
