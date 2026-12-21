# The Russian project (idea, not started)

Rus Reader is not part of the Life project. It lives in its own built-in project called **Russian**, the way Life
is its own project. From inside the Focus app you reach everything Rus Reader does, just as you can on the Kindle.

Nothing on this page is built yet. It was dictated on 21 Dec 2026 and saved so there is something to refer back to.

## What Rus Reader is today

Rus Reader is in the repository `amangargindia/RusReader`: a reader website (GitHub Pages), a story job that makes
graded Russian stories from the words known, and a KOReader plugin for the Kindle with flashcards, a word list,
stories and settings. Its own handbook is `docs/about-rus-reader.md` there. The Kindle and the phone already share
one `stack` document through the `leximeter-sync` edge function (see `SYNC.md` and `kindlestack-sync.md`).

## The idea

- A built-in project, **Russian**, next to Life. Like Life it has its own structure instead of Project > Phase >
  Habit > Task.
- All of Rus Reader's features can be used inside it, as they can on the Kindle:
  - the story reader and "make a story",
  - the word list and word statuses,
  - the flashcards, with the same grading,
  - the settings that the Kindle plugin has.
- It uses the existing Supabase documents (`reader`, the word list, the kobox events) rather than a copy, so the
  Kindle, the website and the app agree.
- It follows the same rules: the reader side never calls an AI API itself; stories are made ahead by the story job.

## To decide before building

- Does the app call the same edge function endpoints as the website, or reuse the sync document only?
- Should Russian be permanent like Life, or removable?
- How the word statuses and the app's own flashcards (FSRS) relate: one scheduler or two.
- Which parts first: reading stories, then flashcards, then the word list and settings.
- Any change to the sync format must be made in both repositories together (see `CLAUDE.md`).

## Links

- Life project: `LIFE_PROJECT.md`.
- Sync: `SYNC.md`, and `docs/kindlestack-sync.md` in RusReader.
