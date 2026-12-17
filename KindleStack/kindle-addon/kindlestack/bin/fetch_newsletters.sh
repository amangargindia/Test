#!/bin/sh
# Asks the server to check the mailbox, then downloads every undelivered newsletter EPUB.
. "$(dirname "$0")/common.sh"
mkdir -p "$DOCS/Newsletters"
post_file "/api/newsletters/fetch" /dev/null >/dev/null 2>&1   # best effort: server may poll on its own
list="$EXT_DIR/.pending"
get "/api/newsletters/pending.txt" "$list" || { notify "Newsletter list failed"; exit 1; }
n=0
while IFS= read -r f; do
  [ -n "$f" ] || continue
  if get "/newsletters/$f" "$DOCS/Newsletters/$f"; then post_file "/api/newsletters/$f/delivered" /dev/null >/dev/null 2>&1; n=$((n+1)); else rm -f "$DOCS/Newsletters/$f"; fi
done < "$list"
rm -f "$list"
notify "$n new newsletter(s) in Newsletters/"
