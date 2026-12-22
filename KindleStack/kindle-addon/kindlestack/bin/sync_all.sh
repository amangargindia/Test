#!/bin/sh
d="$(dirname "$0")"
sh "$d/sync_notes.sh"; sh "$d/sync_flashcards.sh"; sh "$d/fetch_newsletters.sh"
