"""Command line: ``python -m kindlestack <command>``."""
import argparse
import os

from .newsletter import MailConfig, fetch_newsletters
from .server import App, serve
from .store import Store


def main(argv=None):
    ap = argparse.ArgumentParser(prog="kindlestack")
    ap.add_argument("--data", default=os.environ.get("KINDLESTACK_DATA", "./data"), help="data directory")
    sub = ap.add_subparsers(dest="cmd", required=True)
    sv = sub.add_parser("serve", help="run the sync/delivery server")
    sv.add_argument("--host", default="0.0.0.0")
    sv.add_argument("--port", type=int, default=8765)
    sv.add_argument("--token", default=os.environ.get("KINDLESTACK_TOKEN", ""))
    im = sub.add_parser("import", help="import a My Clippings.txt file")
    im.add_argument("file")
    sub.add_parser("fetch", help="fetch newsletters from the mailbox now")
    a = ap.parse_args(argv)

    os.makedirs(a.data, exist_ok=True)
    store = Store(os.path.join(a.data, "kindlestack.db"))
    if a.cmd == "import":
        with open(a.file, encoding="utf-8-sig") as f:
            print(store.import_clippings(f.read()))
    elif a.cmd == "fetch":
        names = fetch_newsletters(MailConfig.from_env(), store, os.path.join(a.data, "newsletters"))
        print("created %d epub(s)" % len(names), *names, sep="\n  ")
    else:
        cfg = MailConfig.from_env() if os.environ.get("KINDLESTACK_IMAP_HOST") else None
        if not a.token:
            print("WARNING: no --token set; anyone on your network can read your notes.")
        print("KindleStack listening on %s:%d" % (a.host, a.port))
        serve(App(store, a.data, a.token, cfg), a.host, a.port)


if __name__ == "__main__":
    main()
