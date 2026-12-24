# Focus (Android study tracker)

The Android app is in `app/` (package `app.focusproject`). Hierarchy: Project > Phase > Habit > Task.

**New session? Read `docs/HANDOFF.md` first.** It covers the Android SDK setup (new containers don't have it),
the branch (`claude/vibrant-newton-eni1lp`, because `main` is empty), the build, test and release flow, the
user's standing rules, and where things stand.

The project **Russian** (Rus Reader on the phone) is the module `russian/`; read `docs/RUSSIAN_PROJECT.md` before touching it.
Keep it removable: nothing in `app/` may use it except `addons/RussianAddOn.kt`, and it may not use anything of Focus.

## Standing rules
- Never use emoji in the app or docs; use SVG / Material vector icons.
- Never put keys, PINs, app passwords or personal details in this repo, or in requests to outside services.
- Commit trailers and branch rules come from the session; do not put model names in commits or PRs.

## "Kindle stack" features: two repositories

The Kindle side is **not in this repo**. It is the KOReader plugin **Rus Reader** in
https://github.com/amangargindia/RusReader, files in `kindle/rusreader.koplugin/`. It updates itself over
the air from that repo's `main` branch and is tested with `npm run test:kindle`. "KindleStack" is the part
of the plugin that adds My Clippings import, flashcards with SM-2 scheduling, newsletters fetched over IMAP
and turned into EPUBs, and notes/card sync with this app. Code: `rr_stack.lua`, `rr_mail.lua`, `rr_epub.lua`.

`KindleStack/` in this repo is an older Python server that the plugin **no longer uses**.

How the two talk:
- Both read and write one JSON document, `stack`, through RusReader's existing Supabase edge function
  `leximeter-sync`. Header `x-lexi-token` carries the sync key (the user's GitHub token). No own server;
  the Kindle syncs only on Wi-Fi.
- Format and merge rules: RusReader `docs/kindlestack-sync.md`. Newer `ts` wins per item; deletes are
  tombstones (`x: true`).
- Phone side: `app/src/main/java/app/focusproject/cloud/` (`StackDoc.kt` merge, `CloudSync.kt` sync and
  worker). Settings screen "Kindle sync". Tests `CloudSyncTest.kt`. Phone-side rules in `docs/SYNC.md`.
- Phone cards and notes appear on the Kindle with ids starting `a:`. Kindle items appear on the phone in
  decks named "Kindle · book".

Rules:
- Change the sync format in both repos together, and update `docs/kindlestack-sync.md` in RusReader.
- RusReader's own CLAUDE.md applies there: commit to `main`, bump the plugin version in `_meta.lua`, run
  `npm run build`, update docs and changelog, never hand-edit generated files.
- Kindle answers travel in each card's answer log `h`; the app imports them as reviews (`kr:` ids) and replays
  the card through FSRS, then sends the FSRS schedule back. Cards without `h` (old plugins) keep the adopt-newer rule.
