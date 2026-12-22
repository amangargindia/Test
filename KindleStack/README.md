# KindleStack

A self-hosted companion for a (jailbroken) Kindle. Zero third-party Python dependencies.

| Feature | How it works |
|---|---|
| **Notes sync** | The Kindle add-on uploads `My Clippings.txt`; the server parses highlights/notes/bookmarks into SQLite (idempotent). |
| **Flashcard sync** | Highlights become cloze cards; a note written `question :: answer` becomes a Q&A card. SM-2 spaced repetition. Review on the Kindle browser (e-ink friendly page) or read the deck as an EPUB pulled into your library. |
| **Newsletter delivery** | Sign in to a mailbox over IMAP; newsletters are converted to clean EPUBs, served over HTTP/OPDS, and downloaded to `documents/Newsletters/` by the add-on. |

```
Kindle (KUAL add-on)  <--HTTP-->  KindleStack server  <--IMAP-->  your mail account
```

## Server

```sh
export KINDLESTACK_IMAP_HOST=imap.gmail.com
export KINDLESTACK_IMAP_USER=you@example.com
export KINDLESTACK_IMAP_PASSWORD=app-password   # use an app password, not your main one
export KINDLESTACK_SENDERS="substack.com,morningbrew.com"  # optional; default = any mail with List-Unsubscribe/List-Id
# optional: KINDLESTACK_FOLDER=Newsletters  KINDLESTACK_ONLY_UNSEEN=0  KINDLESTACK_IMAP_PORT=993

python -m kindlestack serve --token SECRET --port 8765   # needs Python 3.8+
python -m kindlestack import "/path/to/My Clippings.txt"  # manual import
python -m kindlestack fetch                               # manual newsletter pull
```
Mail is opened read-only (`BODY.PEEK`), so your messages are not marked as read. Run the server on a LAN machine and keep it off the public internet (HTTP + bearer token only).

Endpoints: `POST /api/clippings`, `GET /api/notes`, `GET /api/flashcards/due`, `POST /api/flashcards/<id>/review`, `GET /flashcards.epub`, `POST /api/newsletters/fetch`, `GET /newsletters`, `GET /opds`, `GET /review`.

## Kindle add-on

Requires a jailbroken Kindle with [KUAL](https://wiki.mobileread.com/wiki/KUAL). Copy `kindle-addon/kindlestack/` to `/mnt/us/extensions/kindlestack/`, copy `kindlestack.conf.example` to `kindlestack.conf` and set `SERVER`/`TOKEN`. Menu: KUAL → KindleStack → Sync notes / Sync flashcards / Fetch newsletters / Review flashcards / Sync everything. Uses `curl` if present, else BusyBox `wget`. Log: `kindlestack.log` in the add-on folder.

Alternative without a jailbreak: open `http://<server>:8765/opds?token=SECRET` in the Kindle browser (or any OPDS reader) to download newsletter EPUBs.

## Tests
`python -m unittest discover -s tests -t .`

## Caveats
- The add-on scripts and KUAL menu are untested on real hardware (only syntax-checked); Kindle firmware differs in `curl`/`lipc` availability and `wget` HTTPS support, so the server speaks plain HTTP on your LAN.
- Newsletter images are dropped to keep EPUBs small; Kindle's native EPUB support varies by firmware (newer ones read EPUB directly).
