"""Minimal EPUB 3 writer (stdlib only) and HTML -> clean XHTML sanitiser."""
import re
import uuid
import zipfile
from datetime import datetime, timezone
from html import escape
from html.parser import HTMLParser
from io import BytesIO
from typing import List, Tuple

ALLOWED = {"p", "h1", "h2", "h3", "h4", "h5", "h6", "ul", "ol", "li", "blockquote", "em", "strong",
           "b", "i", "u", "a", "pre", "code", "table", "thead", "tbody", "tr", "td", "th", "div", "span"}
ALIAS = {"div": "p", "span": None, "b": "strong", "i": "em", "center": "p", "section": "p", "article": "p"}
DROP = {"script", "style", "head", "title", "svg", "noscript", "iframe", "form", "button"}
VOID_OUT = {"br", "hr"}


class _Clean(HTMLParser):
    def __init__(self):
        super().__init__(convert_charrefs=True)
        self.out: List[str] = []
        self.stack: List[str] = []
        self.skip = 0

    def handle_starttag(self, tag, attrs):
        if tag in DROP:
            self.skip += 1
            return
        if self.skip:
            return
        if tag in VOID_OUT:
            self.out.append("<%s/>" % tag)
            return
        tag = ALIAS.get(tag, tag)
        if tag not in ALLOWED:
            return
        if tag == "a":
            href = dict(attrs).get("href") or ""
            if href.startswith(("http://", "https://", "mailto:")):
                self.out.append('<a href="%s">' % escape(href, quote=True))
            else:
                self.out.append("<a>")
        else:
            self.out.append("<%s>" % tag)
        self.stack.append(tag)

    def handle_endtag(self, tag):
        if tag in DROP:
            self.skip = max(0, self.skip - 1)
            return
        if self.skip:
            return
        tag = ALIAS.get(tag, tag)
        if tag in self.stack:
            while self.stack:
                t = self.stack.pop()
                self.out.append("</%s>" % t)
                if t == tag:
                    break

    def handle_data(self, data):
        if not self.skip:
            self.out.append(escape(data))

    def result(self) -> str:
        while self.stack:
            self.out.append("</%s>" % self.stack.pop())
        body = "".join(self.out)
        body = re.sub(r"<p>\s*(<br/>)*\s*</p>", "", body)
        return body.strip()


def clean_html(html: str) -> str:
    p = _Clean()
    p.feed(html)
    p.close()
    return p.result()


def text_to_xhtml(text: str) -> str:
    paras = [p.strip() for p in re.split(r"\n\s*\n", text) if p.strip()]
    return "".join("<p>%s</p>" % escape(p).replace("\n", "<br/>") for p in paras)


def _xhtml(title: str, body: str) -> str:
    return ('<?xml version="1.0" encoding="utf-8"?>\n<!DOCTYPE html>\n'
            '<html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops">'
            "<head><title>%s</title><link rel=\"stylesheet\" type=\"text/css\" href=\"style.css\"/></head>"
            "<body>%s</body></html>" % (escape(title), body))


CSS = "body{font-family:serif;line-height:1.4}h1,h2,h3{font-family:sans-serif}pre{white-space:pre-wrap}blockquote{margin-left:1em;font-style:italic}"


def build_epub(title: str, author: str, chapters: List[Tuple[str, str]], lang: str = "en") -> bytes:
    """chapters: list of (chapter_title, body_xhtml). Returns EPUB bytes."""
    book_id = "urn:uuid:%s" % uuid.uuid4()
    now = datetime.now(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")
    manifest = ['<item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/>',
                '<item id="css" href="style.css" media-type="text/css"/>']
    spine, nav = [], []
    buf = BytesIO()
    with zipfile.ZipFile(buf, "w") as z:
        z.writestr(zipfile.ZipInfo("mimetype"), "application/epub+zip", compress_type=zipfile.ZIP_STORED)
        z.writestr("META-INF/container.xml",
                   '<?xml version="1.0"?><container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">'
                   '<rootfiles><rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/>'
                   "</rootfiles></container>", compress_type=zipfile.ZIP_DEFLATED)
        for i, (ctitle, body) in enumerate(chapters, 1):
            name = "ch%d.xhtml" % i
            manifest.append('<item id="ch%d" href="%s" media-type="application/xhtml+xml"/>' % (i, name))
            spine.append('<itemref idref="ch%d"/>' % i)
            nav.append('<li><a href="%s">%s</a></li>' % (name, escape(ctitle)))
            z.writestr("OEBPS/" + name, _xhtml(ctitle, "<h1>%s</h1>%s" % (escape(ctitle), body)),
                       compress_type=zipfile.ZIP_DEFLATED)
        z.writestr("OEBPS/nav.xhtml", _xhtml(title, '<nav epub:type="toc"><h1>Contents</h1><ol>%s</ol></nav>' % "".join(nav)),
                   compress_type=zipfile.ZIP_DEFLATED)
        z.writestr("OEBPS/style.css", CSS, compress_type=zipfile.ZIP_DEFLATED)
        z.writestr("OEBPS/content.opf",
                   '<?xml version="1.0" encoding="utf-8"?><package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="id">'
                   '<metadata xmlns:dc="http://purl.org/dc/elements/1.1/"><dc:identifier id="id">%s</dc:identifier>'
                   "<dc:title>%s</dc:title><dc:creator>%s</dc:creator><dc:language>%s</dc:language>"
                   '<meta property="dcterms:modified">%s</meta></metadata><manifest>%s</manifest><spine>%s</spine></package>'
                   % (book_id, escape(title), escape(author), lang, now, "".join(manifest), "".join(spine)),
                   compress_type=zipfile.ZIP_DEFLATED)
    return buf.getvalue()


def flashcards_epub(cards: List[dict]) -> bytes:
    """Deck as a book: one chapter per source book, answers shown after each question."""
    by_book = {}
    for c in cards:
        by_book.setdefault(c["book"], []).append(c)
    chapters = []
    for book, cs in sorted(by_book.items()):
        body = "".join(
            "<h3>Card %d</h3>%s<p><strong>Answer:</strong></p>%s<hr/>"
            % (i, text_to_xhtml(c["front"]), text_to_xhtml(c["back"])) for i, c in enumerate(cs, 1))
        chapters.append((book, body))
    if not chapters:
        chapters = [("No cards yet", "<p>Sync your My Clippings.txt first.</p>")]
    return build_epub("KindleStack Flashcards", "KindleStack", chapters)
