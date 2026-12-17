# Ideas saved for later

## AI card writer (GPT Luna 6 API)
- In the voice card assistant, send everything said about a card, spoken in any order, to the
  user's GPT Luna 6 API.
- It returns a well-formed card: a clear question, the answer, and examples.
- The user can edit the card template: what fields a card has and how questions are phrased.
- Keep the API key in a settings file that is left out of backups. Show the card for review before
  saving it.
- Not started. The current on-phone "make cards from that" stays as the offline fallback.

## Fix: Whisper model download does not work (reported on the phone)
- In Settings, Voice typing, downloading a model fails on the user's phone. Nothing yet about where
  it fails: no progress, an error, or stuck at a percentage.
- Downloads come from huggingface.co (ggerganov/whisper.cpp); they resume from a ".part" file and
  follow redirects by hand.
- To look into: the redirect to the HuggingFace CDN (cas-bridge.xethub.hf.co and similar), the
  Range header on the first request, mobile data and Doze stopping a long download, free storage
  space, and showing the real error message in the app.
- Probably move the download into a WorkManager job or a foreground service with a notification,
  so it carries on when the screen is off.

## Notes sync with the Kindle companion
- Notes already have a sync sequence and are included in sync_pull / sync_push (latest edit wins).
- Still to do when the companion is built:
  - Merge edits made on both sides at once (keep both copies, or merge Markdown by line) instead of
    last writer wins.
  - Decide how notes look on the Kindle: Markdown shown as plain text, or turned into simple HTML
    for KOReader.
  - Send KOReader highlights and notes from books back as Focus notes, linked to a task.
  - Bring note links ([[note]]) and the note's task along with it.
