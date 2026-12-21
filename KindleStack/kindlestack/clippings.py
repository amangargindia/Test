"""Parser for the Kindle ``My Clippings.txt`` file."""
import hashlib
import re
from dataclasses import dataclass
from datetime import datetime
from typing import Iterator, Optional

SEPARATOR = "=========="
_TITLE_RE = re.compile(r"^(?P<title>.*?)(?:\s*\((?P<author>[^()]*)\))?\s*$")
_KIND_RE = re.compile(r"Your\s+(Highlight|Note|Bookmark)", re.I)
_PAGE_RE = re.compile(r"page\s+([\w\-]+)", re.I)
_LOC_RE = re.compile(r"Location\s+(\d+)(?:\s*-\s*(\d+))?", re.I)
_ADDED_RE = re.compile(r"Added on\s+(.*)$", re.I)
_DATE_FORMATS = (
    "%A, %d %B %Y %H:%M:%S",
    "%A, %B %d, %Y %I:%M:%S %p",
    "%A, %d %B %Y %I:%M:%S %p",
)


@dataclass
class Clipping:
    book: str
    author: str
    kind: str  # highlight | note | bookmark
    page: str
    loc_start: Optional[int]
    loc_end: Optional[int]
    added: str  # ISO-8601 if parseable, else the raw string
    text: str

    @property
    def uid(self) -> str:
        key = "|".join([self.book, self.kind, str(self.loc_start), str(self.loc_end), self.text])
        return hashlib.sha1(key.encode("utf-8")).hexdigest()


def _parse_date(raw: str) -> str:
    raw = raw.strip()
    for fmt in _DATE_FORMATS:
        try:
            return datetime.strptime(raw, fmt).isoformat()
        except ValueError:
            continue
    return raw


def parse_clippings(text: str) -> Iterator[Clipping]:
    text = text.lstrip("\ufeff").replace("\r\n", "\n")
    for block in text.split(SEPARATOR):
        lines = [l for l in block.strip("\n").split("\n")]
        while lines and not lines[0].strip():
            lines.pop(0)
        if len(lines) < 2:
            continue
        m = _TITLE_RE.match(lines[0].strip().lstrip("\ufeff"))
        meta = lines[1]
        kind_m = _KIND_RE.search(meta)
        if not m or not kind_m:
            continue
        kind = kind_m.group(1).lower()
        body = "\n".join(lines[2:]).strip()
        if kind != "bookmark" and not body:
            continue
        page = _PAGE_RE.search(meta)
        loc = _LOC_RE.search(meta)
        added = _ADDED_RE.search(meta)
        yield Clipping(
            book=m.group("title").strip(),
            author=(m.group("author") or "").strip(),
            kind=kind,
            page=page.group(1) if page else "",
            loc_start=int(loc.group(1)) if loc else None,
            loc_end=int(loc.group(2) or loc.group(1)) if loc else None,
            added=_parse_date(added.group(1)) if added else "",
            text=body,
        )
