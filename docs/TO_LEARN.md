# To learn

A "To learn" mark keeps things you still have to study properly easy to find.

| What | Mark it | Find it |
|---|---|---|
| Note | Note menu > Mark To learn, or long-press several notes and tap the cap icon | Notes tab > To learn |
| Source | Source dialog > To learn | Sources tab > To learn |
| Flashcard | Card editor > To learn (also for every card saved at once) | Flashcards > To learn: list and Practise |
| Mistake | The "Learned" switch: a mistake not learned yet is To learn | Mistakes tab > To learn |

- Marked items show a cap icon (notes, sources) or a "To learn" label (cards). Tapping the chip at the top of
  an open note takes the mark off.
- Practise studies all the marked cards now, due or not; answers schedule them as usual. The mark stays until
  you take it off.
- The AI and the local API: `set_to_learn` with type NOTE, SOURCE, CARD or MISTAKE.
- Stored as a `toLearn` column on notes, sources and cards (database 13). It is in backups; it is not sent to
  the Kindle.

Tests: `V123Test`.
