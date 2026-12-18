#!/bin/sh
. "$(dirname "$0")/common.sh"
[ -f "$CLIPPINGS" ] || { notify "No My Clippings.txt found"; exit 1; }
if out=$(post_file "/api/clippings" "$CLIPPINGS"); then notify "Notes synced: $out"
else notify "Notes sync failed (see log)"; exit 1; fi
