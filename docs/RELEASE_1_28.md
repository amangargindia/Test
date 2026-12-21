# Focus 1.28.0: the Life project

One app, new modules. A sixth tab, **Life**, opens five modules that share two database tables (`life_items`, `money_tx`; database version 15). Every text box has the microphone, and the assistant can log everything by voice.

## Modules

- **Journal**: daily entries with mood and `@Name` mentions (a person's page counts what you wrote about them), people with birthdays, books (to read, reading, finished, rating), quotes (linked to books), lists (Groceries and any other; tick, clear done), and saved finds with links and categories.
- **Money**: wallets with opening balances (can be left out of the total), transactions (expense, income, transfer) with category and subcategory, note, person and event or trip, month view with search and filters, budgets (week or month, overall or per category, warning near the limit), bills and salary that repeat and are marked paid or received in one tap, debts and loans per person with repayments, categories you can edit, and reports (week, month, year, drill into a category, six-month bars, cost per event, opening and closing balance).
- **Habits**: trackers (count, amount, yes/no, scale, minutes) with a streak; **war mode** for bad habits (clean days, best run, slips with triggers and the most common triggers); goals with a target, date and progress.
- **Calendar**: day, week and month. Focus sessions are drawn at their real length, one colour per task, breaks in graphite, next to Life tasks and events (repeating tasks roll to the next date when done), bills and birthdays. Tap an empty hour to add something.
- **Vault**: passwords and documents, encrypted with a passphrase (PBKDF2, 210,000 rounds, AES-256-GCM). The passphrase is never stored and cannot be recovered. Documents are copied encrypted into the app and travel in both backups (folder and Drive) still encrypted. Password generator; copy marks the clipboard as sensitive.

## Across everything

- Life tab home: today (birthdays, bills due, tasks, war streaks, untracked trackers), search across all modules (passwords are never searched), report for any month (print or save as PDF, share as HTML, for example to Kindle by email), CSV export of every module for Google Sheets, and a button that opens the assistant for analysis.
- Assistant: 28 new actions (`log_expense`, `journal_entry`, `track`, `log_slip`, `add_list_item`, `add_life_task`, and so on) and a Life summary in its prompt. None deletes anything.
- Backups: Life rows are in the JSON backup, so the local folder and Drive carry them. Restoring a backup from before 1.28 leaves Life untouched.

## Not done

- Journal and money rows are not encrypted in the database or the JSON backups (only passwords and documents are).
- No reminders or notifications for bills, birthdays or check-ins yet.
- Search is keyword search, not meaning-based.
- Books do not yet sync Kindle highlights (needs work in the RusReader repository).
- Dictation in ordinary text boxes still does not continue in the background.
