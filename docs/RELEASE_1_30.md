# Focus 1.30.0: Life, rebuilt

Life now opens as a layer over the app. Close it (the arrow at the top, the cross, or Back) and the page you were on is there as you left it.

## The 26 requests
1. **Time tracker:** a tracker of kind "Time" has Start and Stop (it keeps running with the app closed), or log a stretch by hand. Its page has totals, a bar per day and when in the day it happens. Tracked time shows in the calendar.
2. **Avoidable and Waste** on each expense, with a filter, totals in the reports, and what a year like this would cost.
3. **Journal entry is a full screen,** saved as you type.
4. **Sections:** a line such as `# Job` makes a tab at the top of the entry. Tap + to add one.
5. **Overview:** the first tab of each day's entry shows the whole day: study, tasks, events, birthdays, money, habits, flashcards, notes, photos, quotes, books, and the same day in past years. It is read live, not copied.
6. **Recordings are kept** with the entry they were dictated into. Switch: Life settings.
7. **People pages:** write @ and a name in a journal entry, event, task, payment or photo caption. The person's page gathers all of it, with birthday, debts and when you last met. Rename a person and every mention follows. Fixes @ not showing or tagging a name.
8. **Every delete in the app** asks first and goes to the recycle bin.
9. **Journal** has a year of moods at a glance, filters by section and tag, and tabs for people, photos, books, quotes, lists and collections.
10. **Money on the Life home:** balance, spending graph, categories, add a transaction, links to every part.
11. **War mode logs:** urge, resisted or note, with strength, place and trigger; patterns on the war's page.
12. The "Recently deleted" section and the "Tell the assistant" box are gone. Restoring is in the recycle bin.
13. **Report** is in the menu at the top of Life.
14. **Reminders** are in the same menu, under Life settings.
15. **Life home** is new: today, money, habits, what is coming up. "Add anything" reads one line, such as "120 dinner with @Asha" or "call the bank tomorrow at 6".
16. **Widget:** the balance of a wallet you choose.
17. **Widget:** a random quote; tap for the next.
18. **Tasks** tab in the calendar.
19. **Study time is drawn as blocks** in the colour of its project, at its real time.
20. **Blocks sit side by side only if they overlap.**
21. **Subscriptions:** price, cycle, next renewal, trial end, monthly and yearly cost, mark paid.
22. **AI across Life:** see below.
23. **Days off** stand out on Home, Stats, the heatmap, the calendar and the report.
24. **Life is a layer** over the page you were on.
25. **Round ball** over every app: tap it for the parts of Life as balls, each with its pages. Turn it on in Life settings; Android asks for "Display over other apps".
26. **Report** for a day, week, month or year: time blocks, charts, money, habits, journal, patterns. Print, save as PDF or share.

## RAG: Ask your life
Search or ask in plain words ("where did my money go in March?", "when did I last meet Asha?"). Life is cut into passages with an index in the database. Questions are matched by words and by meaning, and by the time and the people named in them. Answers name their sources; tap one to open it. Without an AI key it still searches. Meaning-based matching needs a service that offers embeddings; otherwise it uses words only. Passwords and vault documents are never indexed.

## Added beyond the list
- Third widget: Life today.
- Share anything from another app into today's entry, Life, quotes or tasks.
- "Patterns" in the report: what went together, only when there are enough days on both sides, and never said to be a cause.
- "Catch up" on a person's page, "Help me now" for an urge, "What stands out?" for money, and an AI review of a report.
- Assistant actions: add a subscription, start and stop a time tracker, log a war mode event, mark waste, recall from Life.
- Days off can be undone. Rewards, measures and suggested cards can be restored too.

## Good to know
- Database version 17. Older data is kept.
- AI features need the AI key set in the app. They send only the parts they need, to the service you chose.
- Journal and money rows are not encrypted on the phone; the vault is.

## Tests
`V130Test` covers the logic. `LifeFlowTest.kt` walks through the real app, in light and dark: every Life page, a transaction, an @mention, a delete, closing Life. Run it on its own, with pictures:

```
./gradlew testDebugUnitTest -PlifeFlow -PtestForks=3 -PlifeShots=/tmp/shots --tests "app.focusproject.LifeFlow*"
```
