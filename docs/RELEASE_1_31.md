# Focus 1.31.0: Life, rebuilt

Life is new from the ground up: its own full-screen pages, one look, and everything in it linked to everything else.
Nothing was lost: the database goes from version 16 to 18 by adding columns and one table.

**Why not 1.30.0:** two chats got the same list and each built Life. The other one is the 1.30.0 on the branch
`claude/busy-ride-gyfs9w`. Both used database version 17 with different columns, so neither could have opened the other's data.
This one is 1.31.0 with database version 18 and opens both: install it over 1.29.0 or over that 1.30.0
(`data/Migration18.kt`). Android does not install that 1.30.0 over this one.

## How Life opens now
- **A layer over the app.** Life slides up over whatever is open. Closing it gives back the same screen at the same place.
- **Five places:** Today, Journal, Money, Habits, Calendar. Forms are full pages with big, tappable choices.
- **Today** shows the day as a 24-hour clock, the week, money, what is next, trackers, wars and a quote. Report and
  reminders are small buttons at the top. The "Recently deleted" section and the AI banner are gone.
- **Round button over every app** (Life menu, or Settings): tap it for a ball with every part of Focus, tap a part for its
  tabs, hold it to say something. It can be dragged, fades when idle, and is off until you turn it on.
- **Life on the main Home:** today at a glance, with Write, Spent and Say it.

## Journal
- Full-screen writing. A `# Heading` becomes a tab at the top of the day (`# Job` gives a Job tab).
- **The Day tab fills itself in:** clock of the day, study by task, flashcards, money, events, tasks, birthdays, trackers,
  war log, quotes, notes, people, photos, and the same day in other years.
- Recordings are kept with the entry: play them, write them out again, or delete them.
- Moods, people, quotes, books, lists and saved links each have a page of their own.

## People and mentions
- **Mentions work everywhere:** typing @ offers names, a new name can be added on the spot, the name shows in colour and
  opens the person. In the journal, events, tasks, payments, trackers and notes.
- **Each person has a page:** every entry, event, payment, note and photo that names them, what is owed, their birthday.
- Someone you delete stays deleted, even when an old entry that names them is saved again.

## Money
- On Life's front page: balance, spending for each day, categories, and a plus to add. Bills and renewals are in the calendar.
- **Avoidable** and **Wastage** switches on a payment, with what they add up to each month.
- **Subscriptions:** next renewal, cost for a month and a year, trials, pause, and payments that log themselves.
- A keypad that calculates, chips from what you enter most, and a category that fills itself in from the note.

## Habits
- **Time trackers** with a timer that keeps counting when the app is closed; the time shows in the calendar.
- **War log:** urges, wins and notes for each war, a guided minute for an urge, and when it is hardest.

## Calendar
- Study time from every project shows as blocks in the colour of its habit. Breaks of a few minutes no longer cut a block up.
- Blocks sit side by side only when they really overlap.
- Day, Week, Month and a **Tasks** section with overdue, today, tomorrow and the next seven days.

## Report
Day, week, month and year, in colour: the time of every day as blocks, study, flashcards, money, mood, habits, goals,
people and the journal. It prints, too.

## Ask your life (search by meaning)
- One search over journal, money, people, events, trackers, quotes, books, notes and study days. It understands dates
  ("last month", "in March").
- With an AI key it answers in words and shows the passages it used. Without one it still searches by words.
- The index stays on the phone. Passwords and documents never go in. To answer, the passages that fit the question are sent
  to the AI service you chose, and the texts are sent there once to be indexed by meaning.

## AI in more places
Say anything (one sentence becomes several entries, checked before they are saved), questions about your day, a draft from
the facts of the day, tidying dictated text, a title and mood, a look at the month's money, payments that look avoidable,
what to remember about a person, help in an urge, first steps for a goal, and the story of a period. What it writes is kept,
so it is not paid for twice. New assistant actions: `life_recall`, `about_person`, `mark_spending`, `add_subscription`,
`change_subscription`, `log_war`, `time_tracker`.

## Deleting, in the whole app
Every delete asks first and goes to the recycle bin. That now includes off days, recordings, tracker and war log
entries, scheduled AI tasks, things the assistant remembers and break reasons, which used to vanish. The bin is never
emptied. (Voices and voice models are downloads, not your data: they ask first and can be downloaded again.)

## Off days
A clear mark on Home, in Stats (how many, why, by month), the heat maps, both calendars, the timeline, the mood map and the report.

## Widgets
- **Wallet balance:** one wallet or all, what you spent today, a plus to add. It can hide the amount until it is tapped.
- **Quote:** a quote from your own list. Tap for another.

## Sharing into Focus
Sharing from another app now offers Life first: save a link, keep a line as a quote, or put text and photos on today's page.

## Tests
- `V130Test`: migration 16 to 17 and from the other 1.30.0, mentions, sections, people, blocks, subscriptions, the bin, search, "say anything",
  periods, streaks, the ball, and the assistant's new actions.
- `LifeShotsLightTest`, `LifeShotsDarkTest`: open every Life page and the main screens with sixty days of invented data,
  and draw both widgets. With `-Pshots=<folder>` they also save a picture of each.
- `LifeFlowTest`: a day in the real app, from an entry and a payment to a person's page and the recycle bin.

## Not checked on a phone
There is no phone or emulator here. The round button over other apps, widget placing on a launcher, the microphone and
answers from a real AI service were built and tested as far as unit tests go, and need a look on the phone.

## Not done
Journal and money rows are not encrypted on the phone. Kindle highlights do not come into Books yet.
