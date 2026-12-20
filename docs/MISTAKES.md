# Mistake log

Notes > Mistakes. "Learn from your mistakes": the more you log, the more you learn.

- Log a mistake with the plus button: its name in a few words, the habit and task it happened in (a task sets its
  habit), what happened, and what you will do differently. Also from a habit's page or a task's notebook (Mistakes >
  Log), which fills in the habit or task.
- Tap a mistake to open it: what happened, the lesson, a Learned switch, its sources (Link or New) and its notes
  (Attach an existing note, or New to write one that belongs to it). Habit and task chips open those pages.
- Notes join mistakes from the mistake's page, from a note's attach menu ("Attach to a mistake", and "Open mistake"
  for each it belongs to), or by selecting notes in the list (long press) and tapping the mistake icon.
- The list filters by habit and by "Not learned yet", and the search box searches names, details and lessons.
- Deleting puts a mistake in the recycle bin with its links; restoring brings it all back.
- Tables: `mistakes`, `mistake_notes` (note links are kept outside the note, so Kindle note sync never drops them);
  sources use `source_links` with target `MISTAKE`. Database 12, backup schema 8.
- Assistant tools: `list_mistakes`, `log_mistake`, `update_mistake`, `attach_note_to_mistake`, `delete_mistake`,
  and `link_source` with target MISTAKE. Tests: `MistakesTest`.

## Dictation in every text box

Every text box has a microphone (Whisper on the phone, or Android speech, as set in Voice settings), except fields for
numbers, keys, passwords and links. The words go in where the cursor is. Shared component: `ui/VoiceFields.kt`.

## Pictures

In the mistake form, under "What happened", "Add picture" picks pictures from the phone (several at a
time) and "Take photo" uses the camera, for a photo of the worked problem or a screenshot of the wrong
answer. They show as thumbnails with a remove button. The mistake's page shows them under "What
happened"; tap one to see it full screen.

Pictures are stored like note pictures (shrunk to 1600 pixels, in `files/attachments/`, in the Google
Drive backup), and in the mistake's text as `![picture](att:<id>.jpg)` lines after the words.
`Attachments.splitPictures` / `joinPictures` move them between the text and the thumbnails.
Test: `MistakePicturesTest.kt`.

## Pictures in notes

In a note, "Add a picture" (in the menu, or the picture button on the format bar) offers two choices:
- Take a photo with the camera.
- Choose from the gallery.

Either way, the picture is copied into the note.

See [LINKS.md](LINKS.md) for how mistakes link to notes and sources.
