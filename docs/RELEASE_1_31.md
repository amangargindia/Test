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
12. **No more small text pop-ups,** in Life or on the study side. Everything you write in opens as a page or a sheet made for it: a password has a generator and a strength check, a document has its scan and expiry date, a list takes "milk, eggs and bread" as three things. A project is written on its cover, a phase stands on the project's line, a series of tasks and a KPI show what they will be before you save them, and a mistake has what happened above what you will do differently. A list to choose from has a search box. A page or sheet you wrote in asks before it closes.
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
- That job steps aside while Focus is open. Android holds waiting jobs back and starts them the moment an app is opened, so the backup and the indexes used to run just while the first page was being drawn.
- Clocks, widgets, the bubble and the timer stand still when the screen is off or nobody can see them.
- Settings > Battery shows what Focus did in the background, for how long, and what you can turn off.

## Speed and size
- The app is 38 MB, down from 49.
- Backups are packed: about a tenth of the size. Focus keeps up to 90 copies of itself, and with three years of data that was more than 2 GB. The old copies are packed too, a few at a time, each compared with the original before that goes. Versions before 1.31 cannot read them.
- With three years of made-up data (9,000 logs, 6,000 payments, 2,500 photos), today's facts take 30 ms instead of 238, a month 34 instead of 391, and a year 87 instead of 2,454, measured on a server.
- Opening Focus takes a third to a half less work than before: about 46 seconds of processor time instead of 70 to 90, on a slow emulator with those three years of data. The file check at every start, two searches through every word of Life and the making of the whole assistant are gone from it, jobs and alarms are set off the main thread, and Life is read once the first page is drawn.
- A long list of tasks draws only the rows on the screen. Plan and Focus used to draw all of them.
- The page with everyone (Journal, People) read all your days again for each person, and did so after every change: 2.8 seconds of full work with 60 people, 28 thousandths of a second now. Photo albums by person, "Get in touch" on the front page, "With people" in a money report and the filter for payments had the same fault.
- All 66 pages were opened on an emulator with those three years of data to see whether they come to rest. That is how the page with everyone was found.

## The parts know each other
- Plan a study task from its page and it is a block in Life's calendar. The study home shows the next plan of the day.
- Study tasks are in the calendar's Tasks tab. Tick them there, or start the timer.
- A task, habit, project or note shows which journal entries, plans and payments mention it.
- A payment that names a person is on that person's page, and bills, renewals, debts and expiring documents are in the calendar.
- A plan's reminder for a study task has "Start the timer" on it.
- The assistant can add plans and read what is planned between two dates.

## Reports on paper
Day, week, month or year. The PDF is A4, with nothing cut across pages, also on a phone whose web engine is years old. The AI review (headline, best moment, wins, what to watch, next steps) is written once, can be corrected by hand, and is kept with the report. Money, or anything private, can be left out for a report you want to show to someone.

## Bugs found on the way
- **A damaged data file was deleted without a word.** When the phone's storage spoils the database file, Android's own answer is to delete it, and Focus would have opened as if it were new. Now the file is kept, Focus starts again by itself and shows your backups to choose from. Until you choose, nothing is backed up or synced, so an empty app cannot push the good copies out. The whole file is checked once a week in the background.
- **A big backup could be too big to read back.** It was read as one text, which took about six times its size in memory. It is read piece by piece now.
- **A source's file could be lost.** Picking another file for a source wrote over the old one at once, even if you then left without saving. Now nothing is written over, and a file that was replaced is in the recycle bin.
- A long name opened for editing showed its end and not its beginning. Names wrap now.
- A photo taken with the camera could take the place of the one before it, if that one was still being read.
- A page shared from Drive or another cloud held Focus still until it had arrived.
- A very large page attached to flashcards was read whole into memory.
- **What you wrote in the journal could land on the wrong day.** The journal button on the widget and on the round ball went back to the page that was still open: from the evening before, or moved to another day by hand. It always opens today now.
- A tap on a widget or on the timer's notification seemed to do nothing when Life was open over that very page. Life makes room for it now.
- A half-written payment, plan or quote was thrown away by a tap on "+" on a widget or on "Add transaction" in the balance notification. It is still there now.
- **Typing the note of a payment could freeze.** For each letter, every earlier payment was read again to find the category. They are read once now, away from the screen; the quick box on the Life home and "Find a quote" had the same fault. Every text field in the app was measured (`TypingSpeedTest`).
- Tapped quickly enough, "Add" beside the quick box saved the line and left it in the box, ready to be saved twice.
- "Speak", "Note", "Voice note" and "Study" on a widget did nothing when their page was still open from the last time. They begin anew each time.
- After a link in Life to the page that lay under it, Back from the next page opened Life out of nowhere.
- **Half-written things vanished.** Dark mode at sunset, turning the phone, split screen or a larger font built the window again, and an open plan, payment, quote or book was gone. It stays now, also when Android closes Focus while the camera or another app is in front.
- **Open over midnight, Focus could go on showing yesterday,** and a habit, a mood or a check-in tapped then was saved for the day before. Everything on the screen follows the date now. A page left on today, or on this month, moves to the new one; what you were writing stays.
- After such a rebuild, the page a widget or notification had once asked for opened again.
- An all-day plan was reminded of at 08:50, from "10 minutes before". It is nine o'clock that day now, and the choices say so: "On the day, 09:00", "The day before, 21:00".
- A backup that was cut off left its half-written file behind for good. It is cleared at the next one.
- On a full phone, a photo could be saved as half a file without a word. Nothing is added then, and a line says there is no room.
- With a full backup folder, every backup left half a file in it and the old copies on the phone were never cleared, so they piled up. Now it costs that one copy, and Settings says so.
- "Hide amounts" left the amounts in the calendar, on goals and on the study pages.
- **The report lay over its own buttons.** Day, Week, Month, Year and the date above the page could not be seen.
- On a phone without a file app or a camera, choosing a backup folder, a file or a photo closed Focus. It says so now.
- On Android 16, Back did nothing while the round ball or the study bubble was open. It closes them now, and what was typed in the bubble stays.
- Words sent to a journal section whose name cannot be a heading ("C#") were lost. They go to the end of the entry then.
- A restore went on even if the copy of what is on the phone could not be saved first. Now nothing is changed in that case.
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
`V131Test`, `BatteryTest`, `DamagedTest`, `NextDayTest`, `SearchTest`, `WordsTest`, `LifeStoreTest`, `TextTest`, `ReportTest`, `PeopleTest`, `OutsideTest`, `GuessTest`, `QuickBoxTest`, `StudyFormsTest` and `LifeFormsTest` are new. `DeviceTest` runs on a real Android and covers what a simulator cannot: the PDF, and smaller photos, recordings and videos. How to run each is in `HANDOFF.md`.
