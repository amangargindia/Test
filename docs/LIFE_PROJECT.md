# The Life project

Built since 1.28, reworked in 1.30 and 1.31, with notes since 1.34. **What is built, and how, is at the end of this page** (the Status
sections). Everything before that is the plan as it was discussed, kept because it says why things are as they are.

## The idea

Focus should work like an operating system for life: one place for almost everything, without third-party apps.
Life is one built-in, **permanent** project. Like the flashcard review habit, it makes no sense to delete it,
so it cannot be deleted.

It does not use the usual Project > Phase > Habit > Task structure. It is a set of modules instead, and it can be
driven entirely through the AI.

## Added from the voice call of 21 Dec 2026

These are the owner's own words, tidied.

### Where things live (tabs)
- **Journal tab** is the home base. Inside it, as mini tabs:
  - Entries, with **people mentions**: mention someone in an entry, then search for that person and see every entry
    about them in one place.
  - **Books**: the books being read, with quotes. Highlights sync from the Kindle (the KOReader plugin side is in
    the RusReader repository).
  - **Lists**: for example things to watch.
  - **Collections**: the cool things found along the way (books, YouTube videos, articles, places, photos), each
    saved with a small summary.
  - Memories (photos, audio).
- **Documents tab**: upload and keep documents. Journal, documents and passwords may share one tab. It also holds a
  **password section** for saved passwords. A password vault is a big security responsibility: it needs the
  encryption and the separate lock (see Privacy) before anything is stored there.
- **Calendar tab**: tasks and days share one view, with the scripts (recurring things). Tasks have sections, for
  example **groceries** (a list type under life-admin tasks).
- **Money tab**: see Money. It should have every hook and value Money Lover has.
- **Habits tab**: the usual habit tracker, plus **war mode**: habits to get rid of. Log progress on each bad habit,
  and when it is beaten, mark it done and completed. After a relapse the war can be restarted. (It could also sit
  inside the journal; to decide.)
- Also mentioned: birthdays, goals, trackers, sleep (see Modules).

### Reports and export
- **Everything is easy to export to Google Sheets.**
- **Full report for any period** (a week, a month, or any chosen range): a recap of literally everything done,
  compiled from all projects, tasks, calendar events, birthdays, photos and the rest of what was collected. For
  money it lists the transactions and adds an **AI analysis** of the period.
- The report is a clean, premium, coloured roundup that can be **printed**, to keep an offline copy.

### Search
- Everything is **RAG supported**: one search finds anything, including transactions. (The app already has note
  chunks and an index for notes; this would extend it to every Life module.)

### Send to Kindle
- Anything can be sent to the Kindle: a selection of notes or documents, a journal entry, any text box. Pick it,
  compile it, and send. This builds on the existing KindleStack sync (see `SYNC.md` and the RusReader repository).

### Not in the Life project
- **RusReader is not part of Life.** It is a different project, called **Russian** (see `RUSSIAN_PROJECT.md`),
  just as Life is a different project.

### Architecture decision: modules inside one app, not separate add-ons
- Decision (recommended, to confirm before building): build one app, with each feature (Journal, Money, Habits,
  Documents, Calendar, Collections, Russian) as an **internal module** that is developed and tested on its own, but
  ships in the same APK. Not separate apps or plug-in add-ons.
- Why:
  - Everything is meant to link and be searched together (a memory links to a person, a goal, a transaction). Separate
    apps would need to share one database, one search index, one backup and one set of AI actions across app
    boundaries, which Android makes hard and which breaks the links.
  - Android has no safe plug-in system for loading other people's code into an app. Add-ons would be separate APKs
    talking over IPC, each with its own permissions, lock, backup and updates. The password vault and money data
    must not be spread over several apps.
  - One APK is what a friend installs, with one update.
  - A single app can still be plug and play: the modules can be switched on or off in Settings, and a module that is
    off costs nothing.
- How to keep them independent inside the app:
  - Each module is its own package (later its own Gradle module) with its own tables, screens, AI actions and
    report section, and talks to the rest only through a small module interface: id, name, tabs, actions, what it
    adds to search, what it adds to the monthly report, what it adds to backups.
  - The Life shell reads the list of modules and builds the tabs, search, reports and backups from it. A new
    module is then added without touching the others.
  - Shared parts stay shared: links (`LINKS.md`), the AI action registry, backups, encryption, the lock.
- Revisit only if a module needs to be used by other people without the rest (for example a friend who only wants
  the habit tracker): then that module can be built as its own app from the same code.

## Modules

| Module | What it holds |
|---|---|
| **Journal** | Daily entries |
| **Memories** (part of the journal) | Photos, audio recordings and captured moments |
| **Money** | A full budget app inside Focus (see "Money" below) |
| **Habits to break** | Bad habits being removed: streaks, slips, triggers. Can use app blocking and focus lock |
| **Custom trackers** | Name anything and track it, with statistics. Types: count, amount, yes/no, 1-10 scale, duration |
| **Sleep** | Bedtime, wake time, quality, notes |
| **People and birthdays** | Everyone's birthday with reminders. Maybe gift ideas and notes per person |
| **Goals** | Goals with progress, linked to trackers or tasks |
| **Quotes** | A place to keep many quotes |
| **Media and finds** | Images, videos, links, articles and places found along the way, with tags and categories |
| **Tasks and calendar** | Life admin tasks, in the calendar view, with sections such as groceries |
| **Documents and passwords** | Uploaded documents, and a password vault (needs encryption and its own lock first) |
| **Books** | Books being read, quotes, Kindle highlight sync |
| **Lists and collections** | Things to watch; cool finds with a short summary |
| **War-mode habits** | Habits to get rid of, with relapse and restart (same as Habits to break) |
| **Reports** | A full recap for any period, exportable and printable |

Notes:
- Sleep, water and mood could be custom trackers with ready-made presets.
- Money and birthdays need their own structure.
- Items should link to each other the way notes, mistakes and sources do (see LINKS.md). For example, a memory
  can link to a journal entry, a place, a person or a goal.

## Money

Money is a full budget app inside Focus, using the same kind of structure as Money Lover. That structure is the
reference; the look and the names are Focus's own.

- **Wallets**
  - Several wallets: cash, bank accounts, cards, savings. Each has a balance and a currency.
  - Choose which wallets count toward the total.
  - A view of all wallets together.
- **Transactions**
  - Kinds: expense, income, and transfer between wallets.
  - Each one has an amount, category, date, note, people involved, place, and receipt photos.
- **Categories**
  - Categories with subcategories, each with an icon. Expense and income categories are separate.
  - A good default set to start with, which can be edited.
- **Debts and loans**
  - Money you owe and money owed to you, per person.
  - Repayments are logged against the debt, so you can see what is still open.
- **Budgets**
  - A limit per category, or overall, for a period (week, month, custom).
  - Shows what has been spent and what is left, with a warning before the limit is reached.
- **Recurring transactions and bills**
  - Rent, subscriptions and salary repeat on their own.
  - Bills have due dates, reminders, and "mark as paid".
- **Events**
  - Tag transactions to an event, such as a trip, to see what it cost in total.
- **Savings goals**
  - A target amount and date, with progress. These link to the Goals module.
- **Reports**
  - Income against expense, by period.
  - Spending by category, with drill-down into subcategories.
  - Trends over months, and cash flow.
  - Opening and closing balance for a period.
- **Search and filters**
  - Search by any field.
  - Filter by wallet, category, person, event and date range.
- **Several currencies,** with conversion for totals.
- **Import and export:** CSV both ways. Possibly import a Money Lover export to bring in existing history.
- **AI:** "paid 1200 rent from HDFC", "lent 500 to a friend" or "how much did I spend on food this month"
  all work by voice. The evening check-in asks about anything not logged yet.

## AI first

- Everything in Life can be read and changed by the AI. You talk; it logs.
  - Example: "spent 450 on dinner, slept at 1, no smoking today" becomes three entries.
- Each module adds actions to the existing action registry, for example `log_expense`, `log_sleep`,
  `add_birthday`, `track`, `journal_entry`, `add_memory`, `add_quote`, `add_find`, `goal_progress`.
- Suggested style: log straight away, then show a short summary with **Undo**, rather than asking first.

### Check-ins at set times

- At times you choose (for example morning and night), the AI asks about whatever it still needs:
  - How did you sleep?
  - Anything spent today?
  - Did the bad habit slip?
  - Tracker values not logged yet.
- You answer by voice or text, and it fills everything in.
- It only asks about what is missing today. If you already logged your sleep, it doesn't ask again.
- To settle: a notification that opens a short chat, quiet hours, skip or snooze, and which questions belong
  to which check-in.

### Reachable from every project

- The AI can talk about Life while you are working in any other project.
- It always keeps the two apart: it knows Life is a separate project and never files Life entries under the
  current project, or the reverse.
- The AI's context carries a short summary of Life next to the current project, and Life actions name Life
  explicitly.

## Backups

The app should back up everything, to more than one place.
- **Today:** a local folder and Google Drive.
- **Cloud apps in Android's file picker:** OneDrive, Dropbox, Proton Drive, Nextcloud and others. This mostly
  reuses the existing folder backup.
- **S3-compatible storage:** Amazon S3, Backblaze B2, Cloudflare R2. One piece of code covers all of them.
  Keys stay on the phone, never in the repo.
- **WebDAV,** for a home server or Nextcloud.
- **Several places at once,** each on its own schedule, with a status screen showing the last good backup in
  each place.
- **Encryption with a password only the user knows,** before anything leaves the phone. This is required once
  money and journal data exist.

## Privacy

- Life could sit behind its own PIN or fingerprint, separate from the rest of Focus.
- The app's signing key is currently public in the repository. That matters more once the app holds money and a
  journal: decide whether to make the repository private and move to a new key.
- A friend uses the same APK. Life starts empty for everyone, and nothing personal ships with the app.

## Decisions of 21 Dec 2026 (second part of the call)

- **Architecture settled:** one app with internal modules, not add-ons. The deciding reason is the data: one shared
  database with a versioned schema, one backup, one set of links. Keep an export format (Sheets, plain files) so the
  data outlives any code. This is a long-term app, to be used for years, so the structure has to be robust.
- **Build order changed: Life first, Russian after.** Life is useful the moment it exists: start writing the
  journal, tracking money, importing birthdays straight away. Russian (see `RUSSIAN_PROJECT.md`) follows as a
  contained second project.
- **One native calendar module.** The owner likes Google Calendar's look, but Google Calendar draws short tasks
  badly: a short focus or break block gets a minimum height and many of them sit side by side (seen in 1.27.0). So
  the app gets its own Google-Calendar-style day, week and month view, with proper time blocks sized to their real
  length, one below the other, breaks in their own colour and every task in its own stable colour.
  - It is **one calendar module used everywhere**, not a copy per screen. Life tasks and days, the timer's sessions,
    the timeline, dates and streaks, birthdays, bills and due dates all draw on it.
  - The existing Timeline screen and the Google Calendar sync (`CalendarSync.kt`) stay as they are; the native view
    reads the same data (segments, tasks, Life events) and is the view that shows short blocks well.
  - The Google Calendar mirror can stay as an optional copy.

## Suggested order

0. The native calendar module (see Decisions), because Life's tasks, days, bills and birthdays all use it
1. Life shell (permanent, own layout), custom trackers, AI logging, check-ins
2. Journal and memories
3. Money: wallets, transactions and categories first; then budgets, recurring and bills; then debts, events,
   reports and import
4. Habits to break, sleep, birthdays
5. Goals, quotes, media and finds
6. More backup places and encryption

Encryption should land before money and the journal get real use.

## Open questions
- Calendar: which views first (day and week, then month), and whether the Google Calendar mirror stays.
- First thing to use on day one: journal, money and birthdays import are the owner's first uses, so the order inside
  stage 1 and 2 may move them earlier.
- Where the habit tracker sits: its own tab or inside the journal.
- Whether journal, documents and passwords are one tab or three.
- Confirm the architecture decision above (internal modules in one app).
- Report design: which sections, and how the AI analysis is written and priced (it uses the user's own key).
- Which Google Sheets layout to export to (one sheet per module?).

- Money: the structure is settled (see Money). Still open: import from bank SMS or statements, and whether to
  import an existing Money Lover export.
- Separate lock for Life: yes or no?
- Check-in times and which questions each check-in asks.
- How far the AI may change things without confirming, for example deleting entries.
- Words that were unclear when this was dictated:
  - "lock students": probably "log streaks"?
  - "how much m a": money? water?
  - "sleeve tracker" was taken as sleep tracker, and "markups" as backups.


## Status: built in 1.28.0

Journal, Money, Habits, Calendar and Vault are in the app (see `docs/RELEASE_1_28.md`). Not built yet: reminders and notifications, encryption of journal and money rows, meaning-based search, Kindle highlight sync.

### Column meanings per kind (`life_items`)

The meanings are written next to each constant in `data/LifeData.kt` (`LifeKind`). In short: journal = day, title, body, amount = mood 0 to 5; person = title, extra = birthday, body = notes; book = title, extra = author, tag = TO_READ|READING|DONE, amount = rating; quote = body, title = source, ref = book; find = title, url, tag, body; list = LISTNAME rows and LISTITEM rows (tag = list name, flag = ticked); task/event = day, at, amount = minutes, tag = repeat; tracker/track; badhabit/slip; goal; wallet/category/budget/bill/debt; doc (file `life-docs/<id>.enc`); password (extra = encrypted JSON).

## Status: rebuilt in 1.30.0

See `docs/RELEASE_1_30.md`. Reminders and search by meaning are built. Not built: encryption of journal and money rows, Kindle highlight sync.

### How it fits together
- `ui/life/LifeLayer.kt`: Life has its own navigation, drawn over the app. Any `life/...` route opens the layer; the page below stays as it was.
- `life/LifeFacts.kt`: everything about a day in one place (`DayFacts`). The overview, the report and the AI read this. A new kind of data goes here first.
- `life/TimeBlocks.kt`: study, tracked and event blocks, and which of them really overlap.
- `life/LifePeople.kt`: finds @names in text. Names are matched, not stored; when a person is renamed, `LifeStore.put` writes the new name wherever they were @mentioned.
- `life/LifeIndex.kt`: the search index (table `life_chunks`), rebuilt for what changed.
- `life/TrashBox.kt`: what was deleted outside Life's own tables, and how to put it back. A new Delete button must use `ConfirmDelete` and something the recycle bin can restore.
- `bubble/LifeBallService.kt`: the round ball. Its pages come from `LifeArea.minis`.

## Status: reworked in 1.31.0

See `docs/RELEASE_1_31.md`. Still not built: encryption of journal and money rows, Kindle highlight sync.

### Shared parts: use these, do not copy them
| For | Use | Where |
|---|---|---|
| Any calendar | `MonthCalendar`, `WeekStrip`, `DayPicker`, `TimePick` | `ui/calendar/MonthCalendar.kt` |
| A page or sheet to write in | `FullPage`, `Sheet`; never a small dialog with a text field | `ui/Overlay.kt` |
| A Life page, a card, a number | `LifeScaffold`, `LifeCard`, `Stat`, `Segments`, `Idea`, `Hint` | `ui/life/LifeKit.kt`, `Editors.kt` |
| Movement | `glide()`, `appear()`, `FoldingRows`, `rememberTick`, `counted`; all follow `LocalMotion` | `ui/Motion.kt` |
| Text with names and links | `MentionText`, `LifeText.plain` for previews | `ui/life/LifeKit.kt`, `life/` |
| A text field | `app.focusproject.ui.OutlinedTextField` and `TextField`, not Material's: they have the microphone, offer names on @, and keep links whole | `ui/VoiceFields.kt` |
| A page to write on, with photos, recordings, @ and AI | `rememberPaper`, `PaperBody`, `PaperTools`, `PaperOverlays`: the journal and notes both use them | `ui/life/Paper.kt` |
| Notes inside another page's card | `NoteLines`; a new one: `nav.newNote(...)` | `ui/life/NotesKit.kt` |
| "Where else is this?" | `InLife`, `NextPlan`, `LifeLinks.around` | `ui/life/InLife.kt`, `life/` |
| A web page | `SteadyClient`, `webOr` | `ui/WebPages.kt` |

### Links between things
Any text can hold `[name](focus:kind/id)`. Kinds: task, habit, project, note, event, todo, book, goal, tracker, find,
list, person, day, lifenote, notebook. Writing @ offers them. `LifeLinks.route` turns one into a page, and a thing's page lists every text
that links to it, so nothing about a link is stored twice.

### Plans
A plan is a `LifeItem` (event or task). What Google Calendar would keep beside it is JSON in `extra` (`LifePlan`): place,
reminders, repeat rule, last day, days left out. `LifeWhen` reads dates, times, lengths, repeats and reminders from a
sentence; `LifeQuick` reads one whole line of any kind. Both are tested word by word in `WordsTest`.

### Reports
`LifeReport` collects, `ReportArt` draws every chart as SVG, `ReportStyle` is the page. The AI's words are a REVIEW row
(JSON) and are drawn like the rest. The PDF is made by Android's own print code through `android.print.PdfFile`.
Old phones have old web views: the page must not depend on flex gaps, `inset` or `aspect-ratio`.

### Search
`LifeIndex` and `NoteIndex` share `Embeddings`. Words are looked for at once, meaning a moment later. When the service
says it has no embeddings, that is remembered for a day; when the connection fails, or it is busy, it is not.
Passwords and vault documents never reach the index.

### Safe changes
A change that first reads and then writes goes through `LifeStore`, inside a transaction or a lock (`setDone`,
`payBill`, `skipDue`, `repay`), and looks at the row as it is stored now, not as the screen had it.

## Status: notes added in 1.34.0

See `docs/RELEASE_1_34.md`.

- **Rows:** a note is a `LifeItem` of kind `lifenote` (title, body, `ref` = its notebook, `flag` = pinned), a notebook of
  kind `notebook` (title, body = what it is for, `amount2` = colour, `extra` = cover, `url` = a link to what it belongs
  to). No table was added, so search, links, backups and the recycle bin know them.
- **A photo in a note** is a PHOTO row with `ref` = the note. Moving a journal day leaves it alone.
- **What is worked out from a note's text** (name, preview, boxes, order, search) is in `life/LifeNotes.kt`, without Android, tested in `NotesTest`.
- **Saving** goes through `LifeStore.editNote` and `saveNoteText`, one at a time: what the assistant or the quick box adds while a note is open stays.
- **Not the same as study notes** (`notes` table, `ui/screens/NotesScreen.kt`): those belong to a project and go to the Kindle. "Copy to study notes" makes one from a Life note.
- **Pages:** `NotesScreen.kt` (first page, notebooks), `NotePage.kt` (one note), `NotesHtml.kt` (the PDF). `NotesPagesTest` opens all of them in light, dark and on a small phone.
