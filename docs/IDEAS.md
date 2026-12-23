# Ideas saved for later

## AI card writer (GPT Luna 6 API)
- In the voice card assistant, send everything said about a card, spoken in any order, to the
  user's GPT Luna 6 API.
- It returns a well-formed card: a clear question, the answer, and examples.
- The user can edit the card template: what fields a card has and how questions are phrased.
- Keep the API key in a settings file that is left out of backups. Show the card for review before
  saving it.
- Done in 1.3.0: Settings, AI card writer. Works with any OpenAI-format service (default model
  gpt-6-luna). The key is kept in its own file and left out of every backup. The on-phone maker stays
  as the offline fallback.

## Fix: Whisper model download does not work (reported on the phone)
- In Settings, Voice typing, downloading a model fails on the user's phone. Nothing yet about where
  it fails: no progress, an error, or stuck at a percentage.
- Downloads come from huggingface.co (ggerganov/whisper.cpp); they resume from a ".part" file and
  follow redirects by hand.
- To look into: the redirect to the HuggingFace CDN (cas-bridge.xethub.hf.co and similar), the
  Range header on the first request, mobile data and Doze stopping a long download, free storage
  space, and showing the real error message in the app.
- Done in 1.3.0: the download runs as a background job with a notification. It retries up to five
  times, checks free space first and shows the real error. Still to confirm on the phone.

## Notes sync with the Kindle companion
- Planned next (paused at the user's request): line-by-line merge of notes edited on both sides,
  importing KOReader highlights as notes, and the KOReader plugin itself.
- Notes already have a sync sequence and are included in sync_pull / sync_push (latest edit wins).
- Still to do when the companion is built:
  - Merge edits made on both sides at once (keep both copies, or merge Markdown by line) instead of
    last writer wins.
  - Decide how notes look on the Kindle: Markdown shown as plain text, or turned into simple HTML
    for KOReader.
  - Send KOReader highlights and notes from books back as Focus notes, linked to a task.
  - Bring note links ([[note]]) and the note's task along with it.

## Timeline of time spent
- A timeline view showing when each task was worked on and how long it took: sessions laid out by day,
  coloured by habit, with totals per task, habit and phase.
- Done in 1.3.0: Plan, Timeline.

## Plan the whole project in advance
- Lay out every phase, habit and task up front, with dependencies (finishing one unlocks the next),
  and see the whole chain as a roadmap.
- Done in 1.3.0: Plan, Roadmap.

## Rewards
- Set a reward for finishing a task, habit, phase or the whole project; it is announced and shown when
  the goal is completed.
- Done in 1.3.0: from the task editor and the phase and habit menus.

## Due dates
- Due dates on tasks, with overdue tasks highlighted and a reminder.
- Done in 1.3.0: a morning reminder at 8:00 lists tasks due that day and overdue tasks.

## Natural-sounding text to speech
- Replace or add to the phone's own voice with an open-source voice that sounds natural, used by the
  coach, the card assistant, reward announcements and anything else the app reads aloud.
- Runs on the phone, like Whisper: a voice model downloaded once, with a choice of voices, speed and
  pitch, and the phone's voice kept as a fallback.
- Candidates to compare when building it: Kokoro (82M), Piper and other voices that run through
  sherpa-onnx on Android. Check how natural each sounds, its size, speed on a phone, languages and licence.
- Done in 1.4.0: Settings, Spoken coach, Natural voice. Kokoro (19 voices, American, British and Hindi)
  and four Piper voices, downloaded once and run on the phone. The phone's voice is the fallback.

## Better widgets
- The current widgets look bare and do little. Redesign them to look polished (Material You colours,
  the project colour, rounded cards, icons) and do much more from the home screen.
- Ideas for what they could do: start, pause, take a break and stop the timer with a live count;
  pick the task to focus on; today's focus time and goal progress; next tasks and due or overdue
  tasks, ticked off in place; flashcards due, and quick review on the widget; streak and weekly chart;
  quick note or voice note; reward progress.
- Several sizes, each with a layout that makes use of the space.
- Done in 1.4.0: redesigned Timer, Today and Tasks widgets (tick off tasks, due dates, rewards, cards
  due) and two new ones: Flashcards (review on the home screen) and Quick actions (note, voice note,
  study, due).

## Fix: voice card making with Whisper works badly (reported on the phone)
- What happens: it is very slow, almost never writes anything, sometimes writes random words, and
  does not pick up "question" and "answer".
- Possible causes to check:
  - Microphone: recording uses the voice recognition source with the phone's default mic. It does not
    use a Bluetooth headset mic (that needs Bluetooth SCO turned on, or the headset chosen as the
    preferred input). Let the user pick the mic (phone, headset, Bluetooth), use the best available
    one by default, and show a live level so it is clear the app hears them.
  - Speed: the default model and the number of threads may be too heavy for the phone. Measure the
    time per phrase, suggest a smaller or English-only model, and show a "writing" status while it works.
  - Random words: Whisper makes up text for silence or noise. Drop phrases that are too short or too
    quiet, use the voice detector, and filter out its usual made-up phrases ("Thank you.", "you").
  - Commands: "question" and "answer" may be heard as other words (for example "questions",
    "answer is", "and sir"). Accept close matches, and give Whisper a prompt with the command words
    so it expects them.
- Add a test screen that records a phrase and shows what was heard and how long it took, to help find
  the cause.
- Done in 1.5.0:
  - The microphone can be chosen in Voice settings. "Best available" uses a Bluetooth headset first
    (its call mic is switched on while dictating), then a wired or USB one, then the phone.
  - Language detection on every short phrase was a main cause of random words. Whisper now uses the
    phone's language unless another is chosen, and settings saved by older versions are moved off "auto".
  - The assistant no longer speaks "Answer?" after each phrase, which closed the mic just as the next
    words came; a short tone plays instead. The mic is only closed while sound actually plays, never
    with a headset, and words already being said are kept.
  - Made-up text is dropped: segments Whisper itself marks as not speech, its usual phrases ("Thank
    you.", "you", "Thanks for watching"), too many words for the time, repeats, and the prompt read back.
  - Quiet speech is raised before Whisper hears it; very short noises are ignored.
  - "Question" and "answer" are recognised when misheard ("Answers", "And sir", "Questions"), as are
    "next car", "safe it" and "reversed". Whisper is given an example with the command words.
  - At most 4 threads by default, so the slow cores do not hold every phrase back.
  - Voice settings show which mic is recording, a level bar, and how long each phrase took to write,
    with advice when the model is too slow for the phone. The card assistant shows the same.

## AI writes notes
- Done in 1.5.0: "Write with AI" in the note editor and the Notes list. It writes a new note on a
  topic, tidies a note (or dictated rambling) into study notes, summarises, explains with examples,
  or changes the note as asked. The result is shown first; it can replace the note or go below it,
  and Undo puts the old note back. Uses the same AI writer settings as the cards.

## AI writes the answer to a flashcard
- When writing a card, type (or say) only the question and tap a button to have the AI card writer fill
  in a short answer, in the user's card style. The user checks and edits it before saving.
- Not started.

## Paper theme
- A paper-like theme that is soft on the eyes: warm off-white paper colour, dark brown-grey ink, low
  contrast accents, a gentle paper texture, and a serif font for notes and cards. Ideally a dark
  version too (warm dark paper). Selectable in Settings next to the project colour theme.
- Not started.

## Done in 1.7.0: the floating bubble panel does not fit the screen (reported on the phone, 1.6.0)
- When the bubble sits at the right edge and is tapped, its panel (quick card, quick note, Open Focus)
  opens to the right of the bubble and is cut off past the screen edge: only the first letters of
  "Quick card", the task chip, the question and answer fields and "Save" are visible.
- Fix: keep the panel fully on screen. Open it toward the side with more room (left when the
  bubble is on the right), limit its width to the screen width minus a margin, and move it up when
  it would run past the bottom. Possibly show it as a centred card instead of beside the bubble.
- Not started.

## The Life project
- A permanent life project with journal, money, trackers, habits to break, sleep, birthdays, goals,
  a collection, AI check-ins and more backups. All ideas are in [LIFE_PROJECT.md](LIFE_PROJECT.md).
- Not started.

## Dictation that keeps going in the background, in any text box
- Anything dictated in any text box should keep transcribing in the background after leaving the screen, with the
  audio attached to the box until the words are in.
- Notes already do this for their recordings (`PendingTranscripts`). Ordinary fields (`VoiceFields.kt`, `MicButton`)
  still drop unwritten words when the screen closes. Needs a recording file per field, a pending marker with a target
  for the field, and a place to deliver the text when the screen is gone.

## Life and Russian projects
- Planned, not started: see `LIFE_PROJECT.md` (journal, documents and passwords, money, calendar, habits with war mode,
  reports, send to Kindle, search) and `RUSSIAN_PROJECT.md` (Rus Reader as its own project).

## Book metadata by AI, book mentions, and the finishing date
- Look up a book's details (author, year, pages, cover, genre) with AI from its title, for books added in Life.
- Book mentions on a book's page, the same way people mentions work: a book is mentioned with `@` in any journal entry,
  note or quote and its page lists them.
- Choose the date a book was finished, not only that it is read.
- Not started.
