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
