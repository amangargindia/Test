# The Life project (ideas, not started)

Everything discussed so far about the Life project lives here, so the ideas are in one place when work starts.
Nothing on this page is built yet.

## The idea

Focus should work like an operating system for life: one place for almost everything, without third-party apps.
Life is one built-in, **permanent** project. Like the flashcard review habit, it makes no sense to delete it,
so it cannot be deleted.

It does not use the usual Project > Phase > Habit > Task structure. It is a set of modules instead, and it can be
driven entirely through the AI.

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
| **Tasks and calendar** | Life admin tasks, in the calendar view |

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

## Suggested order

1. Life shell (permanent, own layout), custom trackers, AI logging, check-ins
2. Journal and memories
3. Money: wallets, transactions and categories first; then budgets, recurring and bills; then debts, events,
   reports and import
4. Habits to break, sleep, birthdays
5. Goals, quotes, media and finds
6. More backup places and encryption

Encryption should land before money and the journal get real use.

## Open questions

- Money: the structure is settled (see Money). Still open: import from bank SMS or statements, and whether to
  import an existing Money Lover export.
- Separate lock for Life: yes or no?
- Check-in times and which questions each check-in asks.
- How far the AI may change things without confirming, for example deleting entries.
- Words that were unclear when this was dictated:
  - "lock students": probably "log streaks"?
  - "how much m a": money? water?
  - "sleeve tracker" was taken as sleep tracker, and "markups" as backups.
