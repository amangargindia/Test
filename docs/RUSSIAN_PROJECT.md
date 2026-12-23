# The Russian project

Rus Reader inside Focus, as a project of its own called **Russian**. Built in 1.32.0. It stands in the project switcher
beside Life and the study projects, looks like nothing else in the app, and can be taken out again without losing
anything (see "Taking it out").

## What it does

Everything the Kindle's Rus Reader does with stories, words and cards:

- **Stories:** read by page or by scrolling, tap a word for its meaning and status, translate a sentence, tags, search,
  dates, earlier stories from the cloud, "Make a story" with its live progress, words and grammar at the end of a story.
- **Cards:** all due, test my learning words, review known words, cards of one story. Same scheduling as the website and
  the Kindle, answer for answer.
- **Words:** ten learning places and the queue for them, all lists, search in any form, sort new words, add your own.
- **The website's settings**, error codes, and a log.

More than the Kindle:

- **Grammar:** 43 topics with a short lesson each, your own stories as examples, and exercises made from them. A circle
  fills with ten right answers in a row. Studying and done topics are remembered on the phone.
- Reading aloud with the phone's Russian voice, sentence by sentence; cards that ask by ear or from English.
- Your own texts: paste any Russian text and read it like a story.
- Notes to words, words you keep forgetting, examples from your stories on every word page.
- Progress: days in a row, two weeks, month by month, milestones. A daily reminder if you want one.
- Works offline. Answers wait and are sent later.

Focus's own tools, for Russian (since 1.33.0), in two more tabs:

- **Focus:** the Focus and Plan pages in one. Today's numbers, a small Stats button, assistant, KPIs, calendar and
  roadmap, then phases, habits and tasks with their start buttons.
- **Notes:** notes, flashcards, sources and mistakes in one row. These cards are Focus's; the tab Cards beside Grammar
  keeps the word cards of Rus Reader.

In the rest of the phone (since 1.32.1):

- The project switcher and the project list say what waits: "15 cards due, 2 stories to read".
- **Share** a Russian text to Focus: "Read it in Russian" puts it into Add a text, a single word is looked up.
- **Select** a Russian word or text in any app: "Russian" in the menu over the selection does the same.
- Hold Focus's icon for "Russian cards" and "Read Russian".

Newsletters, My Clippings and the note browser stay on the Kindle; notes and cards from there already reach Focus
through the Kindle sync (`SYNC.md`).

## How it is built

| Part | Where |
|---|---|
| All of it | module `russian/`, package `app.rusreader`. It knows nothing of Focus. |
| Rules without Android (words, cards, texts, grammar) | `russian/.../core/` |
| Files, network, background work, voice | `russian/.../data/` |
| Screens | `russian/.../ui/` |
| What Focus knows about add-ons | `app/.../addons/AddOns.kt` |
| The only file that knows both | `app/.../addons/RussianAddOn.kt` |
| "Russian" in the selection menu | `russian/.../data/LookUpActivity.kt` and the module's own manifest |

**Sync.** No format was changed. The phone reads the cloud documents `data` (word list) and `reader` (stories) and never
writes them. What you do goes as events into `kobox`, exactly as from the Kindle, and the website applies them. Until
that has happened the phone shows its own changes on top. Kindle and phone share `kobox`: each adds its events and
leaves the other's alone. The phone never calls an AI service for Russian.

**Its project in Focus.** Tasks, sessions, notes and cards of the two tabs belong to an ordinary project called
"Russian". It is made when one of the tabs is first opened (one that already has this name is taken over), it is the
project on show while Russian is open, and the lists of projects leave it out. Back in Focus, the project from before is
shown again. `addons/AddOnProject.kt` does this for any add-on. Pages opened from the two tabs (task, note, timer, Stats)
are Focus's, and Back leads to Russian again.

**Undo** of a card or status works until the change may have been sent. If a sync breaks off, nobody knows whether it
arrived, so undo is off until the next good one.

**Ten places.** A Known word you forget becomes Learning again only if one of the ten places is free; otherwise it stays
Known and comes back tomorrow. The website decides this, so the phone does the same (`Core(places = true)`). The Kindle
shows it as Learning until the next sync.

**Key.** If Focus's Kindle sync has a key, it is used. Otherwise the PIN of the website unlocks it once. The key is in a
folder Android and Focus leave out of backups, and never in a log.

**Data.** Everything is in the app's `files/russian/`. `keep/` is what exists only on the phone (waiting answers, topics,
notes, own texts, shelf) and goes into Focus's backups. The rest comes from the cloud again. Focus's database is not
touched.

**Word forms.** `assets/russian/forms.bin` is `data/lemma_index.json` of RusReader (`forms`: word, tab, its forms), one
line each, gzipped. Rebuild it when that file changes:

```
python3 -c "import json,gzip; f=json.load(open('RusReader/data/lemma_index.json'))['forms']; open('Test/russian/src/main/assets/russian/forms.bin','wb').write(gzip.compress(''.join(k+chr(9)+v+chr(10) for k,v in f.items()).encode(),9,mtime=0))"
```

The fonts and their licence are in `assets/russian/FONTS-OFL.txt`.

## Tests

- `./gradlew :russian:testDebugUnitTest` runs all of the module; `-PrussianShots=<folder>` also saves a picture of every
  page, in light and dark, on a tablet, sideways and with very large letters.
- `LuaParityTest` replays 2,400 card answers and changes recorded from the Kindle plugin's own code
  (`src/test/lua/make_scenarios.lua`) and compares every result. Record them again when the plugin's rules change.
- `PolishTest`, `SizeTest` (10,000 words, 400 stories, a text of 336,000 letters, with time limits) and `RandomUseTest`,
  which taps anything in any order; `-PrussianSteps=6000` makes it long.
- `RUSREADER=<clone> tools/live/run.sh 1 2 3` is the deepest one: weeks of use on the phone, the real website in a browser
  and the real Kindle code at once, against the real sync function on a database of its own. Each number is another
  course of events. Nothing leaves the computer. Run it after any change to words, cards or sync, on any of the three.
- `V133Test` in the app checks the Focus and Notes tabs and their project.
- `V132Test` in the app checks the connection: switcher, Back, notifications, timer, backup, sharing, shortcuts.
- On an emulator (`HANDOFF.md`, section 3) the optimised release build was walked through with invented words and stories.
- The test data is invented. Never put real words or stories in this repository.

## Taking it out

1. Delete the folder `russian/` and the file `app/src/main/java/app/focusproject/addons/RussianAddOn.kt`.
2. In `AddOns.kt` make the list empty: `val all: List<AddOn> = emptyList()`.
3. Delete the line `include(":russian")` in `settings.gradle.kts` and `implementation(project(":russian"))` in
   `app/build.gradle.kts`.
4. Delete `V132Test.kt`, `V133Test.kt` and the folder `tools/live/`.

Nothing else mentions it; the selection menu, the share choice and the shortcuts go with it. The words, stories and answers are in the cloud, the Kindle and the website go on as before,
and `files/russian/` stays on the phone, so putting the code back brings everything back. Sync once before taking it
out, so that no answer is left waiting. The project "Russian" with its tasks, sessions, notes
and cards then stands in the list of projects like any other. The rest of `AddOns` can stay; with an empty list it does nothing.

## What the owner said on 21 Dec 2026

- The way Rus Reader works on the Kindle is liked and is how it should work on the phone. Keep it as it is now:
  ten learning words, refreshed as they are learned, with the full lists of known and unknown words. No change to
  the reviewing is wanted for now.
- The Kindle and the phone must stay in sync: **sync the stories and the words as they are today.** Nothing more is
  asked of sync yet.
- **Grammar section (new idea).** A place to add the grammar topics being studied now, which remembers the topics
  already completed. Grammar circles and lessons fit here. The aim of the whole project: finish vocabulary
  acquisition and reach natural understanding of Russian text.
- The words section could get more integration on the phone than on the Kindle.
- Rough assessment given on the call (not from reading the code): medium difficulty. The reader logic, word lists,
  story format and the sync document exist already, but the plugin is Lua for KOReader, so the phone needs the
  reading screen, word lookup and the learning-words flow built natively. Keeping both sides in one format is the
  hard part. Life comes first (see `LIFE_PROJECT.md`); Russian follows.

## Links

- Life project: `LIFE_PROJECT.md`.
- Sync: `SYNC.md`, and `docs/kindlestack-sync.md` in RusReader.
