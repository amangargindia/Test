# HTML pages and maths

## HTML pages (Claude artifacts and the like)

Focus runs `.html` files inside the app, with JavaScript, local storage and the scripts and styles a
page loads from the web (React, Tailwind, chart libraries).

- **Sources**: add a source, choose an `.html` file. Its type becomes "HTML page"; tapping it runs it.
- **Notes**: three-dot menu, "Attach an HTML page". The note gets a line `[name](att:<id>.html)`, shown
  as a card. Tap the card to run the page, or the full-screen button to open it straight in full screen.
- **From other apps**: open or share an `.html` file and choose "Open in Focus".

The viewer has Reload, "Open in another app" and Full screen. In full screen the system bars hide
(swipe from an edge to see them for a moment). A small round button in the corner, or Back, leaves full
screen. Turning the phone does not reload the page. Pages can ask for files (`<input type="file">`),
play video and use the browser's own full-screen mode. A link you tap to another site opens in the browser.

How it works: pages are served from a private address
`https://appassets.androidplatform.net/<folder>/<file>` (`WebViewAssetLoader`), not `file://`, so they
behave as on the web and keep their local storage. Only the app's `sources/` and `attachments/`
folders (and a page opened from another app, copied to `html-open/`) can be shown. File and content
access from pages is off.

Backups: note attachments and source files (PDFs and pages) are in the Google Drive backup.

Code: `ui/HtmlViewerActivity.kt`, `ui/MarkdownView.kt` (`HtmlPageCard`), `notes/Attachments.kt`
(`importPage`), `ui/screens/SourcesScreen.kt` (`SourceFiles.isPage`).

### Live previews

An HTML page attached to a note, and a page source in the Sources tab, show a live preview: the page itself
runs (scripts, charts, CDN libraries) in a small window under its card. The preview cannot be scrolled or
clicked into, so the list scrolls normally; tapping it opens the full viewer, where everything works.
Links inside a preview never navigate away. "Online" libraries load from their CDN as in the full viewer.

Notes > Notes tab > **With pages** lists the notes that hold a page (an attached HTML file, or a page source
attached to the note), with the first page running in the list.

Code: `ui/HtmlPreview.kt` (`HtmlPreview`, `notePages`).

## Maths (LaTeX)

Write LaTeX in notes, flashcards and anywhere else Markdown is shown (AI answers, AI notes):

| Write | For |
|---|---|
| `$x^2 + y^2 = r^2$` or `\(...\)` | a formula inside a sentence |
| `$$ ... $$` or `\[ ... \]` | a formula on its own line, centred and larger; may span several lines |
| `\$` | a plain dollar sign |

Prices stay text: a single `$` is maths only with no space just inside it and no digit straight after
the closing `$`, so "costs $5 and $10" is not maths. LaTeX that cannot be read is shown as written, in red.

The note editor's formatting bar has a maths button (inline or on its own line). The AI card writer,
note writer and assistant are told to write maths in LaTeX.

`$$ ... $$` or `\[ ... \]` written inside a sentence is drawn at text size, as part of the sentence;
only on a line of its own is it a centred display formula.

Wide formulas shrink to fit the screen (down to about 60%), and scroll sideways beyond that. In a table,
columns with words give way (down to 90dp) so the columns with formulas keep the width they need.

While editing, formulas are tinted and their characters are never hidden by the live preview (so `a*b*c`
inside a formula does not turn into italics). A "Formula preview" under the text box draws the formula
the cursor is in, and one still being typed (a `$` opened on the current line, once what follows looks
like maths, or a `$$` block still open in the paragraph).

Formulas are drawn on the phone with jlatexmath (no web view, works offline). The Kindle shows the
LaTeX source as text.

Code: `notes/Markdown.kt` (`Math`, `MathBlock`, `mathAt`, `mathRanges`, `formulaAt`), `notes/NoteEditing.kt`,
`ui/MathView.kt`. Tests: `MathAndPagesTest.kt`, `MathEditingTest.kt`.
