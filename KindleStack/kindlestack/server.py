"""HTTP server: sync API for the Kindle add-on, e-ink flashcard review, EPUB delivery."""
import json
import os
from html import escape
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import parse_qs, urlparse

from . import epub
from .store import Store

PAGE = ('<!DOCTYPE html><html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width">'
        "<title>KindleStack</title><style>body{font-family:serif;font-size:140%%;margin:1em;color:#000;background:#fff}"
        "button,a.btn{font-size:120%%;padding:.6em 1em;margin:.3em;border:2px solid #000;background:#fff;color:#000;"
        "text-decoration:none;display:inline-block}</style></head><body>%s</body></html>")


class App:
    def __init__(self, store: Store, data_dir: str, token: str = "", mail_cfg=None):
        self.store, self.data_dir, self.token, self.mail_cfg = store, data_dir, token, mail_cfg
        self.news_dir = os.path.join(data_dir, "newsletters")


def make_handler(app: App):
    class H(BaseHTTPRequestHandler):
        def log_message(self, *a):
            pass

        # -- helpers
        def _send(self, code, body, ctype="text/html; charset=utf-8", extra=None):
            if isinstance(body, str):
                body = body.encode("utf-8")
            self.send_response(code)
            self.send_header("Content-Type", ctype)
            self.send_header("Content-Length", str(len(body)))
            for k, v in (extra or {}).items():
                self.send_header(k, v)
            self.end_headers()
            self.wfile.write(body)

        def _json(self, obj, code=200):
            self._send(code, json.dumps(obj), "application/json")

        def _authed(self, q):
            if not app.token:
                return True
            got = self.headers.get("Authorization", "").replace("Bearer ", "") or (q.get("token") or [""])[0]
            return got == app.token

        def _body(self) -> bytes:
            return self.rfile.read(int(self.headers.get("Content-Length") or 0))

        def _tok(self):
            return "?token=" + app.token if app.token else ""

        # -- routing
        def do_GET(self):
            u = urlparse(self.path)
            q = parse_qs(u.query)
            if not self._authed(q):
                return self._send(401, "unauthorized", "text/plain")
            p, s = u.path, app.store
            if p == "/":
                t = self._tok()
                return self._send(200, PAGE % (
                    "<h1>KindleStack</h1><p><a class='btn' href='/review%s'>Review flashcards (%d due)</a></p>"
                    "<p><a class='btn' href='/newsletters%s'>Newsletters</a></p>"
                    "<p><a class='btn' href='/flashcards.epub%s'>Flashcards EPUB</a></p>"
                    % (t, len(s.due_cards()), t, t)))
            if p == "/api/notes":
                return self._json(s.notes((q.get("book") or [None])[0]))
            if p == "/api/flashcards/due":
                return self._json(s.due_cards())
            if p == "/api/newsletters":
                return self._json(s.newsletters(undelivered=bool(q.get("pending"))))
            if p == "/api/newsletters/pending.txt":  # one filename per line, for the shell add-on
                return self._send(200, "".join(n["filename"] + "\n" for n in s.newsletters(True)), "text/plain")
            if p == "/flashcards.epub":
                return self._send(200, epub.flashcards_epub(s.all_cards()), "application/epub+zip")
            if p == "/newsletters":
                return self._newsletter_page()
            if p == "/opds":
                return self._opds()
            if p.startswith("/newsletters/") and p.endswith(".epub"):
                return self._serve_epub(os.path.basename(p))
            if p == "/review":
                return self._review_page()
            self._send(404, "not found", "text/plain")

        def do_POST(self):
            u = urlparse(self.path)
            q = parse_qs(u.query)
            if not self._authed(q):
                return self._send(401, "unauthorized", "text/plain")
            p, s = u.path, app.store
            if p == "/api/clippings":
                return self._json(s.import_clippings(self._body().decode("utf-8", "replace")))
            if p == "/api/newsletters/fetch":
                if not app.mail_cfg:
                    return self._json({"error": "mail not configured"}, 400)
                from .newsletter import fetch_newsletters
                try:
                    return self._json({"new": fetch_newsletters(app.mail_cfg, s, app.news_dir)})
                except Exception as e:  # login/network failures
                    return self._json({"error": str(e)}, 502)
            if p.startswith("/api/newsletters/") and p.endswith("/delivered"):
                # the client confirms it saved the EPUB; only then does it stop being offered
                name = os.path.basename(p[len("/api/newsletters/"):-len("/delivered")])
                app.store.mark_delivered(name)
                return self._json({"ok": True})
            if p.startswith("/api/flashcards/") and p.endswith("/review"):
                try:
                    cid = int(p.split("/")[3])
                    body = self._body().decode()
                    ctype = self.headers.get("Content-Type", "")
                    grade = (json.loads(body) if "json" in ctype else {k: v[0] for k, v in parse_qs(body).items()})["grade"]
                    res = s.review(cid, grade)
                except (KeyError, ValueError):
                    return self._json({"error": "bad request"}, 400)
                if "json" not in ctype:  # form post from the e-ink review page
                    return self._send(303, "", extra={"Location": "/review" + self._tok()})
                return self._json(res)
            self._send(404, "not found", "text/plain")

        # -- pages
        def _review_page(self):
            due = app.store.due_cards(1)
            if not due:
                return self._send(200, PAGE % "<h1>All done</h1><p>No cards due.</p><a class='btn' href='/%s'>Home</a>" % self._tok())
            c = due[0]
            q = parse_qs(urlparse(self.path).query)
            action = "/api/flashcards/%d/review%s" % (c["id"], self._tok())
            show = "show" in q
            body = "<p><small>%s</small></p><p>%s</p>" % (escape(c["book"]), escape(c["front"]).replace("\n", "<br>"))
            if show:
                body += "<hr><p>%s</p><form method='post' action='%s'>" % (escape(c["back"]).replace("\n", "<br>"), action)
                body += "".join("<button name='grade' value='%s'>%s</button>" % (g, g.title()) for g in ("again", "hard", "good", "easy"))
                body += "</form>"
            else:
                body += "<a class='btn' href='/review?show=1%s'>Show answer</a>" % (("&token=" + app.token) if app.token else "")
            self._send(200, PAGE % body)

        def _newsletter_page(self):
            rows = "".join("<li><a href='/newsletters/%s%s'>%s</a><br><small>%s</small></li>" % (
                n["filename"], self._tok(), escape(n["subject"]), escape(n["sender"])) for n in app.store.newsletters())
            self._send(200, PAGE % ("<h1>Newsletters</h1><ul>%s</ul>" % (rows or "<li>None yet</li>")))

        def _opds(self):
            entries = "".join(
                "<entry><title>%s</title><id>%s</id><author><name>%s</name></author><updated>%s</updated>"
                '<link rel="http://opds-spec.org/acquisition" href="/newsletters/%s%s" type="application/epub+zip"/></entry>'
                % (escape(n["subject"]), escape(n["msgid"]), escape(n["sender"]), n["sent"] or "1970-01-01T00:00:00Z",
                   n["filename"], escape(self._tok())) for n in app.store.newsletters())
            self._send(200, '<?xml version="1.0" encoding="utf-8"?><feed xmlns="http://www.w3.org/2005/Atom">'
                       "<title>KindleStack Newsletters</title><id>kindlestack</id>%s</feed>" % entries,
                       "application/atom+xml")

        def _serve_epub(self, name):
            path = os.path.join(app.news_dir, name)
            if not os.path.isfile(path):
                return self._send(404, "not found", "text/plain")
            with open(path, "rb") as f:
                data = f.read()
            self._send(200, data, "application/epub+zip", {"Content-Disposition": 'attachment; filename="%s"' % name})

    return H


def serve(app: App, host="0.0.0.0", port=8765):
    ThreadingHTTPServer((host, port), make_handler(app)).serve_forever()
