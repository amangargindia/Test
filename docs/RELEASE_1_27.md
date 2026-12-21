# 1.27.0

## Backups include files
- The backup folder now also gets a `focus-files` folder with every picture and file attached to notes, every
  source file (PDFs and saved pages) and every dictation recording. Each run copies only what is new. Restoring a
  backup brings back files the phone does not have.
- The Google Drive zip now holds the recordings too (`recordings/`), and Restore puts them back.

## Notes
- Pressing Enter on a list line (`- `, `* `, `1. `, `- [ ] `, `> `) carries the mark to the next line. Enter on an
  empty item ends the list.
- Menu, "Mark Flashcards made": a marker for notes whose cards exist. It shows as a small cards icon in the list.
- A third tab, **Practice**, holds practice questions for the note. They are not part of the note, never show in the
  note or in the notes list.
- Reading a note: scrolling the text up hides the top bar and tabs for a full-screen note; scrolling down brings them back.
- Formulas (LaTeX) in list previews, card lists and the card assistant now show as readable text or drawn maths,
  not raw `\frac{a}{b}`.

## Timer
- **Abandon session** (below End session) throws the running session away without a review. It goes to the recycle
  bin and can be restored. AI action: `abandon_session`.

## Off days
- Statistics, "Off days": mark any date off with a reason (Sick, Travel, Holiday, Festival, Exam day, Family, Rest,
  Other). Off days keep the streak going and do not count as focus days. Stored in the setting `offDays`.

## Calendar
- Every task gets its own colour, the same every time (from its id); breaks are graphite. If the phone does not list
  Google's event colours, the standard eleven are used. Events already in the calendar are rewritten once.
- Google Calendar draws very short events at a minimum height, so many short focus and break blocks next to each other
  can look side by side. That is the calendar's display, not overlapping times.

## Google Drive sign-in error 8
- See `docs/DRIVE_SIGN_IN.md`: the app must be registered once in Google Cloud (package and SHA-1). The error text in
  the app now says so.

## Not done
- Dictation in ordinary text boxes still stops with the screen. Carrying on in the background with the audio attached
  is in `docs/IDEAS.md`.

## 1.27.1
- Notes list: turning formulas into readable text in previews is now capped to the first 4000 characters of a note and
  can never throw, after a report that opening Notes closed the app. Not reproduced off the phone; if it still
  happens, the crash log is needed (see the PR).
