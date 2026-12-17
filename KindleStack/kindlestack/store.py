"""SQLite persistence for clippings, flashcards and newsletters."""
import sqlite3
from datetime import date
from typing import Dict, List, Optional

from . import flashcards as fc
from .clippings import Clipping, parse_clippings

SCHEMA = """
CREATE TABLE IF NOT EXISTS clippings(
  uid TEXT PRIMARY KEY, book TEXT, author TEXT, kind TEXT, page TEXT,
  loc_start INTEGER, loc_end INTEGER, added TEXT, text TEXT);
CREATE TABLE IF NOT EXISTS cards(
  id INTEGER PRIMARY KEY AUTOINCREMENT, clipping_uid TEXT UNIQUE, book TEXT,
  front TEXT, back TEXT, ease REAL DEFAULT 2.5, interval INTEGER DEFAULT 0,
  reps INTEGER DEFAULT 0, due TEXT);
CREATE TABLE IF NOT EXISTS newsletters(
  msgid TEXT PRIMARY KEY, subject TEXT, sender TEXT, sent TEXT, filename TEXT,
  delivered INTEGER DEFAULT 0);
"""


class Store:
    def __init__(self, path: str = "kindlestack.db"):
        self.db = sqlite3.connect(path, check_same_thread=False)
        self.db.row_factory = sqlite3.Row
        self.db.executescript(SCHEMA)

    # ---- notes -------------------------------------------------------
    def import_clippings(self, text: str) -> Dict[str, int]:
        clips: List[Clipping] = list(parse_clippings(text))
        new = 0
        for c in clips:
            cur = self.db.execute(
                "INSERT OR IGNORE INTO clippings VALUES (?,?,?,?,?,?,?,?,?)",
                (c.uid, c.book, c.author, c.kind, c.page, c.loc_start, c.loc_end, c.added, c.text))
            new += cur.rowcount
        cards = self._generate_cards()
        self.db.commit()
        return {"parsed": len(clips), "new": new, "new_cards": cards}

    def _generate_cards(self) -> int:
        made = 0
        rows = self.db.execute(
            "SELECT * FROM clippings WHERE kind IN ('highlight','note') AND uid NOT IN "
            "(SELECT clipping_uid FROM cards)").fetchall()
        for r in rows:
            card = None
            if r["kind"] == "note":
                card = fc.cards_for_note(r["text"])
            else:
                note = self.db.execute(
                    "SELECT text FROM clippings WHERE kind='note' AND book=? AND loc_start BETWEEN ? AND ?",
                    (r["book"], r["loc_start"] or -1, r["loc_end"] or -1)).fetchone()
                card = fc.cards_for_highlight(r["text"], note["text"] if note else "")
            if card:
                self.db.execute(
                    "INSERT OR IGNORE INTO cards(clipping_uid,book,front,back,due) VALUES (?,?,?,?,?)",
                    (r["uid"], r["book"], card[0], card[1], date.today().isoformat()))
                made += 1
        return made

    def notes(self, book: Optional[str] = None) -> List[dict]:
        q, args = "SELECT * FROM clippings", ()
        if book:
            q, args = q + " WHERE book=?", (book,)
        return [dict(r) for r in self.db.execute(q + " ORDER BY book, loc_start", args)]

    # ---- flashcards --------------------------------------------------
    def due_cards(self, limit: int = 50) -> List[dict]:
        rows = self.db.execute("SELECT * FROM cards WHERE due<=? ORDER BY due, id LIMIT ?",
                               (date.today().isoformat(), limit))
        return [dict(r) for r in rows]

    def all_cards(self) -> List[dict]:
        return [dict(r) for r in self.db.execute("SELECT * FROM cards ORDER BY book, id")]

    def review(self, card_id: int, grade) -> dict:
        g = fc.GRADES[grade] if isinstance(grade, str) else int(grade)
        row = self.db.execute("SELECT * FROM cards WHERE id=?", (card_id,)).fetchone()
        if not row:
            raise KeyError(card_id)
        ease, interval, reps = fc.sm2(row["ease"], row["interval"], row["reps"], g)
        due = fc.next_due(interval)
        self.db.execute("UPDATE cards SET ease=?,interval=?,reps=?,due=? WHERE id=?",
                        (ease, interval, reps, due, card_id))
        self.db.commit()
        return {"id": card_id, "ease": ease, "interval": interval, "reps": reps, "due": due}

    # ---- newsletters -------------------------------------------------
    def has_newsletter(self, msgid: str) -> bool:
        return self.db.execute("SELECT 1 FROM newsletters WHERE msgid=?", (msgid,)).fetchone() is not None

    def add_newsletter(self, msgid, subject, sender, sent, filename):
        self.db.execute("INSERT OR IGNORE INTO newsletters(msgid,subject,sender,sent,filename) VALUES (?,?,?,?,?)",
                        (msgid, subject, sender, sent, filename))
        self.db.commit()

    def newsletters(self, undelivered: bool = False) -> List[dict]:
        q = "SELECT * FROM newsletters" + (" WHERE delivered=0" if undelivered else "") + " ORDER BY sent DESC"
        return [dict(r) for r in self.db.execute(q)]

    def mark_delivered(self, filename: str):
        self.db.execute("UPDATE newsletters SET delivered=1 WHERE filename=?", (filename,))
        self.db.commit()
