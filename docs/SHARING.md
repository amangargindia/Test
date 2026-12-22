# Sharing into Focus and files in notes

## Add to Focus (share menu)

In any app, Share, then "Add to Focus". It takes text, links, pictures, PDFs, HTML pages and any other
file, one or several at a time, and offers:

- **New note**: the text (and the subject, as the title) plus every file.
- **Add to a note**: the same, at the end of a note you pick (with search).
- **New source**: a shared link becomes a link source (type guessed: video, PDF, article); each shared
  file becomes a file source (HTML page, PDF, video, book or other). Shared text goes in the description.
- **Run the page now**: for an HTML file, opens it in the viewer without saving.

Then "Open" goes to the note or source. Notes and sources go into the active project. Code:
`share/ShareActivity.kt` (`ShareText` holds the text rules). Tests: `ShareTest.kt`.

## Files in notes

The note editor's paper-clip button (also in the three-dot menu, "Attach files") adds any files:

- pictures go in as pictures (`![name](att:...)`, shrunk to 1600 pixels);
- HTML pages become a card that runs the page in the app, with a full-screen button;
- other files (PDF, Word, slides, audio...) become a card that opens the file in an app that can show it.

Files are copied into the app (`files/attachments/`), so they stay when the original is moved or
deleted, and they are in the Google Drive backup. In the note text a file is a plain Markdown link
`[name](att:<id>.<ext>)`, so it can be moved or deleted like any line.
