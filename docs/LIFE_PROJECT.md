# The Life project

What Life is meant to be, in the owner's words, and how it is stored. Most of it is built: `RELEASE_1_31.md` says what
the app does now. The sections below are the original ideas and decisions; the last sections are about the code.

## The idea

Focus should work like an operating system for life: one place for almost everything, without third-party apps.
Life is one built-in, **permanent** project. Like the flashcard review habit, it makes no sense to delete it,
so it cannot be deleted.

It does not use the usual Project > Phase > Habit > Task structure. It is a set of modules instead, and it can be
driven entirely through the AI.

## Added from the voice call of 21 Dec 2026

These are the owner's own words, tidied. Still ideas; nothing is built.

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

## Status: rebuilt in 1.31.0

See `docs/RELEASE_1_31.md`. Not built yet: encryption of journal and money rows, Kindle highlight sync, sending Life pages
to the Kindle, separate lock for all of Life, several currencies with conversion.

### New in the tables (versions 17 and 18)
- `money_tx`: `avoidable`, `wastage`.
- `life_items` kinds: `subscription`, `warlog`, `timing` (a running timer), `insight` (kept AI text), `bin` (a removed thing
  without a table of its own). The columns are explained in `data/LifeData.kt`.
- `life_chunks`: the search index. It is made from the data, so it is not in backups.

### Rules worth keeping
- Life never writes to Project, Phase, Habit or Task. It reads study sessions for the calendar, the day page and the report.
- Everything shown comes from one `World` snapshot, so two pages never disagree.
- Text that is still being typed is saved with `typing = true`, so half a name does not become a person.
- A subscription's payment has an id made from its renewal day, so it can never be logged twice.
- Colours follow the thing: study in its habit's colour, categories in a fixed order, red only for what is wrong.
