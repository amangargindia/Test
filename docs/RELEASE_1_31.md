# Focus 1.31.0: one app, not many

Mostly your list from using 1.30 on the phone, plus a long hunt for bugs, battery use and slowness. No new modules: the parts that were there now know about each other.

## Your list
1. **Photos sit where you put them.** A photo goes in at the cursor, as a block you swipe through. Recordings stay under the words they were dictated with. The strip at the top of the entry is gone.
2. **Smaller files:** Settings > Attachments sets the size of photos, videos and recordings as they come in, and makes the ones already there smaller. It shows what each choice saves before you start.
3. **Dates can be changed** on journal entries, payments, plans, quotes, books and the rest. Moving a journal entry takes its photos and recordings along.
4. **Finished tasks** on the day's overview are one card: a ring for the day, then the tasks by project with their time. A long list shows its first five.
5. **A day off is asked once.** When today is marked, the day says so, with a way to undo it.
6. **Reports** are pages to print: drawn charts, a review written by the AI, nothing to tap. See below.
7. **The journal opens on the calendar,** the same one used everywhere else, with each day in the shade of its mood or its photo. The year in moods is behind the grid button.
8. **Each part has its own settings** (the cog on its page). Settings itself is a short index.
9. **Animations** in the whole app: lists glide, a finished task folds away, charts draw themselves, pages slide. One setting makes them slower, faster or none.
10. **New plan** is a full page like Google Calendar, and understands a sentence: "dentist tomorrow 5pm for 40 min at City Clinic, remind me 1 h before", "gym every Mon and Thu 7am until March". Write @ to link a person, task, habit, project or note; the link opens it.
11. **Photos are albums:** one for each month or each person, opened day by day.
12. **No more small text pop-ups.** Everything you write in opens as a page or a sheet made for it: a password has a generator and a strength check, a document has its scan and expiry date, a list takes "milk, eggs and bread" as three things.
13. **Money,** rebuilt: Overview, Transactions and Planning. One colour per meaning, sections with room between them, categories in a grid with their own pictures.
14. **Tab strips are gone** from the journal: people, photos, books, quotes, lists and saved things are tiles on its first page.
15. **Life keeps its place** when you change project or open a task from its calendar. Back brings you to where you were.
16. **The ball** has the big circles on the right and none of the labels cut off. A setting puts them on the left.
17. **Balance in the notifications:** one wallet or all of them, with a button to add a payment (Money settings).
18. **Money card on the Life home:** balance, spending so far against last month, categories, add a payment, and the way to every money page.
19. **Is RAG in search now? Yes.** "Ask your life" and the search in Notes look for words and for meaning. It had a fault: one failed connection switched the meaning half off for a day. Fixed.

## Battery
The main cause was a loop. The app lock and the notification blocker listened for changes in their own notes, and their check wrote a time into those same notes, so every check started the next one at once, for as long as the phone was awake with the app lock allowed. In the test that repeats it: 10,000 rounds in ten idle seconds before, three now.

Also:
- Backups, both search indexes and the calendar upload are one job, done together once you leave Focus, and never on a low battery. A switch makes it wait for the charger.
- Clocks, widgets, the bubble and the timer stand still when the screen is off or nobody can see them.
- Settings > Battery shows what Focus did in the background, for how long, and what you can turn off.

## Speed and size
- The app is 38 MB, down from 53.
- With three years of made-up data (9,000 logs, 6,000 payments, 2,500 photos), today's facts take 30 ms instead of 238, a month 34 instead of 391, and a year 87 instead of 2,454, measured on a server.
- A long list of tasks draws only the rows on the screen. Plan and Focus used to draw all of them.

## The parts know each other
- Plan a study task from its page and it is a block in Life's calendar. The study home shows the next plan of the day.
- Study tasks are in the calendar's Tasks tab. Tick them there, or start the timer.
- A task, habit, project or note shows which journal entries, plans and payments mention it.
- A payment that names a person is on that person's page, and bills, renewals, debts and expiring documents are in the calendar.
- A plan's reminder for a study task has "Start the timer" on it.
- The assistant can add plans and read what is planned between two dates.

## Reports on paper
Day, week, month or year. The PDF is A4, with nothing cut across pages. The AI review (headline, best moment, wins, what to watch, next steps) is written once, can be corrected by hand, and is kept with the report. Money, or anything private, can be left out for a report you want to show to someone.

## Bugs found on the way
- **The recycle bin put things back incomplete.** A habit came back without its tasks, a deck without its cards, a study session without its timeline, a flashcard without its reverse side. Each now comes back with everything that went with it, and with the project or phase it belongs in. Nothing was erased: what is missing from something you restored earlier is in the bin under its own name.
- The "Life today" widget showed a weekly plan on its first day only.
- A quick double tap on a flashcard answer counted as two reviews.
- With a note or a day open, a widget or link for another one showed the old one again.
- A plan past midnight was missing from the second day.
- A double tap on a repeating task moved it two steps on, and a double tap on "Paid" could pay a bill twice.
- A page without a preview because of a bad connection was not asked again for a day.
- Android ending a web page's process closed the whole app.
- An address that no longer exists (an old widget or shortcut) closed the app.
- Statistics and the home page counted today's time in two ways.

## Good to know
- Same database version (17). Your data stays as it is.
- Passwords and vault documents are never searched, indexed or sent to the AI.
- Video is made smaller by the phone's own encoder; how long it takes depends on the phone.

## Tests
`V131Test`, `BatteryTest`, `SearchTest`, `WordsTest`, `LifeStoreTest`, `TextTest` and `ReportTest` are new. `DeviceTest` runs on a real Android and covers what a simulator cannot: the PDF, and smaller photos, recordings and videos. How to run each is in `HANDOFF.md`.
