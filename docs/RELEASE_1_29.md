# Focus 1.29.0: Life polish

**Fixes a crash in 1.28.0:** opening Journal, then the Lists tab, with no list yet crashed the app. Found by the new UI test that opens every Life screen.

## New
- **Day page** (Life tab, calendar, journal long-press, money day headers): one day across every module: journal, money, tasks (tick them), trackers, slips, bills, birthdays, focus time per task, and "on this day" memories. "Add the day's facts" writes a one-line summary (spent, tasks done, focus time, slips) into the journal entry.
- **Reminders:** a morning notification (bills due today or tomorrow, birthdays, tasks) and an evening check-in (no journal entry, trackers not logged, war-mode streaks). Hours are set on the Life tab (or Off). Alarms survive battery saving like the due-date reminder.
- **Money:** pie chart of spending, spending per day bars with average and busiest day, quick-fill chips from what you entered most, "leave out of reports" (for loans, refunds, mistakes; the wallet still moves), duplicate a transaction to today, tap a day header to open the day page. Database version 16.
- **Journal:** hashtags with a tag filter, favourites, writing streak, word count, mood chart for the last 30 days with the average, "on this day" memories, templates (Gratitude, Highlights, Lesson, Tomorrow, Daily review).
- **Habits:** seven-day mini chart per tracker. Savings goals follow a wallet's balance and say how much a month is needed to finish on time.
- **Recently deleted** on the Life tab: restore anything deleted in Life. Nothing is ever erased for good.
- **Assistant:** `day_summary` action.

## Tests
`V129Test` (migration 15 to 16, exclusion, 400-transaction random check that transfers never change the total and balances add up, budgets with subcategories, tags and streaks, day summary, reminders text, restore, bill paying) and `LifeFlowTest`, which runs the real app: opens every Life screen and tab, adds a transaction and a journal entry through the forms, opens the day page.

Note: `LifeFlowTest` shares on-disk app data with `AppFlowTest`, so it is excluded from the normal run. Run it alone: `./gradlew testDebugUnitTest -PlifeFlow --tests app.focusproject.LifeFlowTest`.

## Still not done
Journal and money rows are not encrypted at rest; search is keyword only; no Kindle highlight sync; dictation in ordinary text boxes does not continue in the background.
