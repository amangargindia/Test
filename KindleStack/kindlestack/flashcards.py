"""Flashcard generation from clippings and SM-2 spaced repetition."""
import re
from datetime import date, timedelta
from typing import List, Optional, Tuple

STOPWORDS = set("""a about above after again all also am an and any are as at be because been before being below
between both but by can did do does doing down during each few for from further had has have having he her here hers
him his how i if in into is it its just me more most my no nor not now of off on once only or other our out over own
same she should so some such than that the their them then there these they this those through to too under until up
very was we were what when where which while who whom why will with would you your""".split())

GRADES = {"again": 0, "hard": 3, "good": 4, "easy": 5}


def pick_cloze_word(text: str) -> Optional[str]:
    """Pick the most 'informative' word: longest non-stopword, ties -> latest."""
    words = [w for w in re.findall(r"[A-Za-z][A-Za-z'\-]{3,}", text) if w.lower() not in STOPWORDS]
    if not words:
        return None
    return max(reversed(words), key=len)


def make_cloze(text: str) -> Optional[Tuple[str, str]]:
    word = pick_cloze_word(text)
    if not word:
        return None
    front = re.sub(r"\b%s\b" % re.escape(word), "_____", text, count=1)
    return front, word


def cards_for_note(note_text: str) -> Optional[Tuple[str, str]]:
    """A note written as ``question :: answer`` becomes an explicit Q&A card."""
    if "::" in note_text:
        q, a = (p.strip() for p in note_text.split("::", 1))
        if q and a:
            return q, a
    return None


def cards_for_highlight(text: str, note: str = "") -> Optional[Tuple[str, str]]:
    cl = make_cloze(text)
    if not cl:
        return None
    front, word = cl
    back = "%s\n\n%s" % (word, text)
    if note and "::" not in note:
        back += "\n\nNote: " + note
    return front, back


def sm2(ease: float, interval: int, reps: int, grade: int) -> Tuple[float, int, int]:
    """SuperMemo-2. grade 0..5. Returns (ease, interval_days, reps)."""
    if grade < 3:
        return max(1.3, ease), 1, 0
    ease = max(1.3, ease + 0.1 - (5 - grade) * (0.08 + (5 - grade) * 0.02))
    if reps == 0:
        interval = 1
    elif reps == 1:
        interval = 6
    else:
        interval = max(1, round(interval * ease))
    return ease, interval, reps + 1


def next_due(interval: int, today: Optional[date] = None) -> str:
    return ((today or date.today()) + timedelta(days=interval)).isoformat()
