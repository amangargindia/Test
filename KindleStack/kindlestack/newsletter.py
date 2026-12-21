"""Sign in to a mailbox over IMAP, turn newsletters into EPUB files."""
import email
import hashlib
import imaplib
import os
import re
from email import policy
from email.message import EmailMessage
from email.utils import parsedate_to_datetime
from typing import Iterable, List, Optional

from . import epub
from .store import Store


class MailConfig:
    def __init__(self, host, user, password, port=993, folder="INBOX", senders=(), only_unseen=True, ssl=True):
        self.host, self.user, self.password, self.port = host, user, password, port
        self.folder, self.senders, self.only_unseen, self.ssl = folder, tuple(senders), only_unseen, ssl

    @classmethod
    def from_env(cls, env=os.environ):
        for k in ("KINDLESTACK_IMAP_HOST", "KINDLESTACK_IMAP_USER", "KINDLESTACK_IMAP_PASSWORD"):
            if not env.get(k):
                raise SystemExit("Missing %s (see README: Mail sign-in)" % k)
        senders = [s.strip() for s in env.get("KINDLESTACK_SENDERS", "").split(",") if s.strip()]
        return cls(env["KINDLESTACK_IMAP_HOST"], env["KINDLESTACK_IMAP_USER"], env["KINDLESTACK_IMAP_PASSWORD"],
                   int(env.get("KINDLESTACK_IMAP_PORT", "993")), env.get("KINDLESTACK_FOLDER", "INBOX"), senders,
                   env.get("KINDLESTACK_ONLY_UNSEEN", "1") != "0")


def is_newsletter(msg: EmailMessage, senders: Iterable[str] = ()) -> bool:
    frm = (msg.get("From") or "").lower()
    senders = [s.lower() for s in senders]
    if senders:
        return any(s in frm for s in senders)
    return msg.get("List-Unsubscribe") is not None or msg.get("List-Id") is not None


def message_to_epub(msg: EmailMessage) -> Optional[tuple]:
    """Returns (title, sender, bytes) or None when the message has no readable body."""
    subject = str(msg.get("Subject") or "(no subject)").strip()
    sender = str(msg.get("From") or "unknown")
    html = msg.get_body(preferencelist=("html",))
    if html is not None:
        body = epub.clean_html(html.get_content())
    else:
        plain = msg.get_body(preferencelist=("plain",))
        body = epub.text_to_xhtml(plain.get_content()) if plain is not None else ""
    if not body.strip():
        return None
    return subject, sender, epub.build_epub(subject, sender, [(subject, body)])


def safe_name(subject: str, msgid: str) -> str:
    base = re.sub(r"[^A-Za-z0-9]+", "-", subject).strip("-")[:60] or "newsletter"
    return "%s-%s.epub" % (base, hashlib.sha1(msgid.encode()).hexdigest()[:8])


def process_message(msg: EmailMessage, store: Store, outdir: str, senders=()) -> Optional[str]:
    msgid = str(msg.get("Message-ID") or "") or "%s|%s" % (msg.get("From"), msg.get("Date"))
    if not is_newsletter(msg, senders) or store.has_newsletter(msgid):
        return None
    built = message_to_epub(msg)
    if not built:
        return None
    subject, sender, data = built
    os.makedirs(outdir, exist_ok=True)
    filename = safe_name(subject, msgid)
    with open(os.path.join(outdir, filename), "wb") as f:
        f.write(data)
    try:
        sent = parsedate_to_datetime(str(msg.get("Date"))).isoformat()
    except (TypeError, ValueError):
        sent = ""
    store.add_newsletter(msgid, subject, sender, sent, filename)
    return filename


def fetch_newsletters(cfg: MailConfig, store: Store, outdir: str, limit: int = 25) -> List[str]:
    cls = imaplib.IMAP4_SSL if cfg.ssl else imaplib.IMAP4
    conn = cls(cfg.host, cfg.port)
    made: List[str] = []
    try:
        conn.login(cfg.user, cfg.password)
        conn.select(cfg.folder, readonly=True)
        typ, data = conn.search(None, "UNSEEN" if cfg.only_unseen else "ALL")
        ids = data[0].split()[-limit:]
        for num in ids:
            typ, parts = conn.fetch(num, "(BODY.PEEK[])")
            raw = next((p[1] for p in parts if isinstance(p, tuple)), None)
            if not raw:
                continue
            msg = email.message_from_bytes(raw, policy=policy.default)
            name = process_message(msg, store, outdir, cfg.senders)
            if name:
                made.append(name)
    finally:
        try:
            conn.logout()
        except Exception:
            pass
    return made
