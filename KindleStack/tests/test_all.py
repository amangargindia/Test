import io, json, os, tempfile, threading, unittest, urllib.request, zipfile
from email.message import EmailMessage
from http.server import ThreadingHTTPServer
from xml.dom import minidom

from kindlestack import epub, flashcards as fc
from kindlestack.clippings import parse_clippings
from kindlestack.newsletter import process_message
from kindlestack.server import App, make_handler
from kindlestack.store import Store

CLIPS = """\ufeffDeep Work (Cal Newport)
- Your Highlight on page 12 | Location 183-184 | Added on Monday, 5 March 2018 10:22:11

The ability to perform deep work is becoming increasingly rare.
==========
Deep Work (Cal Newport)
- Your Note on page 12 | Location 184 | Added on Monday, 5 March 2018 10:23:00

What is rare? :: deep work ability
==========
Deep Work (Cal Newport)
- Your Bookmark on page 20 | Location 300 | Added on Monday, 5 March 2018 10:30:00


==========
"""


class T(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.mkdtemp()
        self.store = Store(os.path.join(self.tmp, "t.db"))

    def test_parse(self):
        cs = list(parse_clippings(CLIPS))
        self.assertEqual([c.kind for c in cs], ["highlight", "note", "bookmark"])
        self.assertEqual(cs[0].author, "Cal Newport")
        self.assertEqual((cs[0].loc_start, cs[0].loc_end), (183, 184))
        self.assertTrue(cs[0].added.startswith("2018-03-05"))

    def test_import_idempotent_and_cards(self):
        r = self.store.import_clippings(CLIPS)
        self.assertEqual((r["new"], r["new_cards"]), (3, 2))
        r = self.store.import_clippings(CLIPS)
        self.assertEqual((r["new"], r["new_cards"]), (0, 0))
        cards = self.store.all_cards()
        self.assertIn("_____", cards[0]["front"] + cards[1]["front"])
        self.assertTrue(any(c["front"] == "What is rare?" for c in cards))

    def test_sm2(self):
        e, i, r = fc.sm2(2.5, 0, 0, 4); self.assertEqual((i, r), (1, 1))
        e, i, r = fc.sm2(e, i, r, 4); self.assertEqual((i, r), (6, 2))
        self.assertEqual(fc.sm2(2.5, 6, 2, 0)[1:], (1, 0))

    def test_epub_valid(self):
        data = epub.build_epub("T & T", "A", [("c1", "<p>hi</p>")])
        z = zipfile.ZipFile(io.BytesIO(data))
        self.assertEqual(z.namelist()[0], "mimetype")
        self.assertEqual(z.getinfo("mimetype").compress_type, zipfile.ZIP_STORED)
        for n in z.namelist():
            if n.endswith((".xhtml", ".opf", ".xml")):
                minidom.parseString(z.read(n))

    def test_clean_html(self):
        out = epub.clean_html("<html><head><style>x{}</style></head><body><script>bad()</script>"
                              "<div>Hi <b>there</b> <a href='javascript:x'>l</a><img src=x><p>unclosed</body>")
        minidom.parseString("<r>%s</r>" % out)
        self.assertNotIn("bad()", out); self.assertNotIn("javascript", out); self.assertIn("<strong>there</strong>", out)

    def test_newsletter(self):
        m = EmailMessage(); m["Subject"] = "Weekly <Digest>"; m["From"] = "a@news.io"
        m["Message-ID"] = "<1@x>"; m["List-Unsubscribe"] = "<mailto:u@x>"
        m.set_content("plain"); m.add_alternative("<h2>Hello</h2><p>World</p>", subtype="html")
        out = os.path.join(self.tmp, "n")
        name = process_message(m, self.store, out)
        self.assertTrue(os.path.getsize(os.path.join(out, name)) > 0)
        self.assertIsNone(process_message(m, self.store, out))  # dedup
        plain = EmailMessage(); plain["From"] = "friend@x"; plain.set_content("hi")
        self.assertIsNone(process_message(plain, self.store, out))  # not a newsletter

    def test_server(self):
        app = App(self.store, self.tmp, token="s3")
        srv = ThreadingHTTPServer(("127.0.0.1", 0), make_handler(app))
        threading.Thread(target=srv.serve_forever, daemon=True).start()
        base = "http://127.0.0.1:%d" % srv.server_port
        def req(path, data=None, hdr=None):
            r = urllib.request.Request(base + path, data=data, headers={"Authorization": "Bearer s3"} if hdr is None else hdr)
            return urllib.request.urlopen(r)
        with self.assertRaises(urllib.error.HTTPError) as c:
            req("/api/notes", hdr={})
        self.assertEqual(c.exception.code, 401)
        res = json.load(req("/api/clippings", CLIPS.encode()))
        self.assertEqual(res["new"], 3)
        due = json.load(req("/api/flashcards/due"))
        self.assertEqual(len(due), 2)
        r = req("/api/flashcards/%d/review" % due[0]["id"], json.dumps({"grade": "good"}).encode(),
                {"Authorization": "Bearer s3", "Content-Type": "application/json"})
        self.assertEqual(json.load(r)["interval"], 1)
        self.assertEqual(len(json.load(req("/api/flashcards/due"))), 1)
        self.assertIn(b"Show answer", req("/review?token=s3").read())
        z = zipfile.ZipFile(io.BytesIO(req("/flashcards.epub").read())); self.assertIn("OEBPS/content.opf", z.namelist())
        # delivery is confirmed by the client, not by the download itself
        self.store.add_newsletter("m1", "S", "a@b", "", "x.epub")
        os.makedirs(app.news_dir, exist_ok=True)
        open(os.path.join(app.news_dir, "x.epub"), "wb").write(b"PK")
        req("/newsletters/x.epub").read()
        self.assertEqual(req("/api/newsletters/pending.txt").read(), b"x.epub\n")
        req("/api/newsletters/x.epub/delivered", b"{}")
        self.assertEqual(req("/api/newsletters/pending.txt").read(), b"")
        srv.shutdown()


if __name__ == "__main__":
    unittest.main()
