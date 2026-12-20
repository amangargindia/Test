# Sources

Long-term references, kept apart from notes: PDFs, YouTube videos and other videos, articles, textbooks.

- Notes > Sources tab. The plus button adds one: paste a link (the type is guessed: YouTube and Vimeo are videos,
  a .pdf link is a PDF, other links are articles) or upload a file. Give it a title, an author or channel, and what
  it is for (chapters, timestamps). Star the key ones.
- Uploaded files are copied into the app's own storage (files/sources), so they stay if the original is moved.
  Tapping a source opens the file or the link in the right app.
- Attach sources to a note: note menu > Attach a source (search, tick several, or add a new link or file).
  The note's reading view lists them under the text, with open, edit and unlink. A source's dialog shows the
  notes it is attached to.
- Link a source to any number of habits and tasks. A habit's page and a task's notebook show their sources with
  Link and New buttons.
- Deleting puts a source in the recycle bin with its links; restoring brings both back.
- Backups and restore include sources, their links and scheduled AI tasks (backup schema 7). The uploaded files
  themselves are not in the backup file (they can be large); keep the originals.
- The assistant can list, add (from links), link and delete sources (`list_sources`, `create_source`, `link_source` (habit, task, mistake or note),
  `delete_source`), and read them with SQL.
- Tables: `sources`, `source_links` (database 11). Tests: `V116Test`.
