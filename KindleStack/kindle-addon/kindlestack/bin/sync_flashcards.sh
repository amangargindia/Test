#!/bin/sh
# Pulls the flashcard deck as an EPUB into the library so it can be read like a book.
. "$(dirname "$0")/common.sh"
mkdir -p "$DOCS/KindleStack"
tmp="$DOCS/KindleStack/.deck.tmp"
if get "/flashcards.epub" "$tmp" && [ -s "$tmp" ]; then
  mv "$tmp" "$DOCS/KindleStack/Flashcards.epub"; notify "Flashcard deck updated"
else rm -f "$tmp"; notify "Flashcard sync failed"; exit 1; fi
