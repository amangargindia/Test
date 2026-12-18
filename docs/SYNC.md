# Flashcard and note sync (for the Kindle / KOReader companion)

The phone is the hub. A companion (for example a KOReader plugin on a jailbroken Kindle) talks to
the app's local API over Wi-Fi. Turn it on in Settings, AI access, and copy the token and address.

All calls are `POST http://<phone>:<port>/v1/actions/<name>` with
`Authorization: Bearer <token>` and a JSON body.

## Pull: `sync_pull`

```json
{"since": 0, "limit": 2000}
```

Returns a `SyncBatch`:

| field | meaning |
|---|---|
| `cursor` | save it; send it as `since` next time |
| `more` | true: pull again right away with the new cursor |
| `serverTime`, `deviceId` | the phone's clock and id |
| `cards`, `decks`, `notes`, `reviews` | every row changed after `since`, deleted rows included (`deletedAt` set) |
| `tasks`, `habits` | the active project's tasks and habits, so cards and notes can show their topic |

Every card has `taskId` (the task it belongs to), `noteId` (the note it was made from, if any) and
`reverseOf` (for a reverse card, the id of the card it mirrors).

## Push: `sync_push`

```json
{"batch": {"deviceId": "kindle-1", "reviews": [...], "cards": [...], "notes": [...], "decks": [...]}}
```

- **Reviews** are the source of truth for scheduling. Each review has a unique `id` that the
  companion makes (a UUID). A review id already known is ignored, so pushing the same batch twice is
  safe. After new reviews arrive, each affected card is rescheduled by replaying all of its reviews in
  time order through FSRS-5, so reviews from both devices merge correctly whatever order they arrive in.
- **Cards, decks, notes**: the copy with the later `updatedAt` wins. To delete, send the row with
  `deletedAt` set.

Returns `{"accepted": n, "cursor": c, "rescheduled": m}`.

## A sync round

1. `sync_push` with everything changed on the companion since its last sync.
2. `sync_pull` with the saved cursor, repeating while `more` is true.
3. Save the new cursor.

## Scheduling on the companion

The companion may schedule offline with the same FSRS-5 rules (default weights, desired retention
from the phone's settings, learning steps 1 and 10 minutes, relearning step 10 minutes). Whatever it
computes, the phone recomputes from the reviews on the next push, so the two never drift apart.

## Cloud sync with the Kindle plugin (Supabase)

Besides the local API above, the phone can sync by itself through the Supabase function that Rus Reader (the
KOReader plugin) already uses. Settings → Backup → **Kindle sync**: paste the sync key (the GitHub token Rus Reader
uses; stored in the `secrets` file, not in backups), then it syncs in the background (every 1/3/6/24 h, optionally
only on Wi-Fi) and on **Sync now**. Code: `cloud/StackDoc.kt` (pure merge, unit-tested), `cloud/CloudSync.kt`.

Both sides read and write one JSON document, `stack` (format: RusReader `docs/kindlestack-sync.md`):

* Phone cards go to `cards["a:<id>"]` (front `f`, back `k`, deck name as book `b`, ease `n`, interval `i`, reps `r`,
  due date `d`); phone notes to `notes["a:<id>"]` with kind `"a"` (title in `b`, body in `t`).
* Notes written or edited in the Kindle's notes browser (kind `"a"`, ids `k:a:<hash>`) arrive as ordinary notes titled `b`;
  renaming them on either side updates `b`.
* Kindle highlights and cards come in as notes `kn:<cloud id>` and cards `kc:<cloud id>` inside decks named
  `Kindle · <book>` of the active project, and go back under their own cloud id.
* The newer `ts` (whole seconds, UTC) wins per item; an item taken from the cloud keeps the cloud's time, so it is not
  sent back. Deleting writes a tombstone (`x: true`) both ways.
* Answers given on the Kindle (plugin 0.14.0 and later) arrive in the card's answer log `h` (`[unix seconds, grade]`).
  Each answer not yet seen becomes a `CardReview` with id `kr:<card>:<seconds>:<n>` and device `kindle` (again 0 ->
  Again, hard 3 -> Hard, good 4 -> Good, easy 5 -> Easy). The card is then rescheduled by replaying all its reviews,
  phone and Kindle, in time order through FSRS-5, and the sync runs one more round so the FSRS schedule (`i`, `r`, `d`)
  goes back to the Kindle at once. The phone always keeps `h` when it writes a card.
* A card from an older plugin without `h` still has its newer Kindle schedule adopted as is.
* Not synced: tasks, habits, review history, and Kindle bookmarks without text. Everything else in every project is sent.

## The task of a note (plugin 0.13.0)

A note attached to a task goes to the cloud with `tid` (task id), `tk` (task title), `hb` (habit) and `ph` (phase), so
the Kindle can list notes by task. When the task changes or is renamed, the note is sent again with a newer `ts`; if the
cloud copy's text is newer (an edit on the Kindle), that text is kept and only the task fields change. A note written on
the Kindle inside a task's list carries that `tid` and is filed under the task here. Code: `StackDoc.taskFields`,
`StackDoc.TaskInfo`, `Repository.cloudLocal`. Tests: `CloudSyncTest`.
