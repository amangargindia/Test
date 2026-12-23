#!/usr/bin/env python3
"""Opens every page of the installed app on an emulator (tools/emulator.sh) and says what crashed and what stayed in memory.

    tools/walk_pages.py --apk app-release.apk --seed /tmp/seed.db --shots /tmp/pages --rounds 2
    tools/walk_pages.py --calm 30

--apk     installs it first
--seed    replaces the app's data with this database (./gradlew testDebugUnitTest -PspeedTest -PseedTo=/tmp/seed.db
          --tests app.focusproject.SpeedTest makes one with three years of made-up data). Only ever used on an emulator.
--shots   a picture of every page in the first round (needs Pillow)
--rounds  the numbers after the second round tell a leak from a cache: they must not keep growing
--calm    instead of the rounds, stays on each page until it comes to rest and names the pages that are still working after
          so many seconds: a page that never rests drains the battery (tools/page_time.py says what it does)

Run it on the release build before every release: R8 takes code away, and what is missing shows only when a page opens.
"""
import argparse, os, random, re, shutil, sqlite3, struct, subprocess, sys, tempfile, time

ADB = os.path.join(os.environ.get("ANDROID_HOME", "/opt/android-sdk"), "platform-tools", "adb")
APP = "app.focusproject"
DATA = f"/data/data/{APP}"
TODAY = int(time.time() // 86400)
PAGES = """home plan stats logs timeline calendar notes note/n0 cards deck/d card/d/c0 study/d card_stats task/t0 task/t1 habit/b0 kpis projects
settings settings?area=timer battery trash strict app_blocks voice roadmap log/s0 ai_settings ai_log ai_schedules
life life/journal life/journal?tab=Photos life/journal?tab=Books life/journal?tab=People life/journal?tab=Lists life/journal?tab=Saved life/journal?tab=Quotes
life/day/{day} life/entry/{day} life/entry/{before} life/person/pp1 life/photos life/notes life/notes?tab=All life/notes?tab=Notebooks life/notebook/nb1 life/note/ln1 life/note/new life/money life/money?tab=Transactions life/money?tab=Planning
life/money?tab=Reports life/money?tab=Budgets life/money?tab=Wallets life/money?tab=Categories life/money?tab=Debts life/habits life/habits?tab=War%20mode life/habits?tab=Goals
life/tracker/tr0 life/calendar?tab=Day life/calendar?tab=Week life/calendar?tab=Month life/calendar?tab=Tasks life/vault life/vault?tab=Documents
life/report?kind=DAY life/report?kind=MONTH life/ask?q=walk life/settings life/settings?area=MONEY""".format(day=TODAY, before=TODAY - 1).split()


def adb(*args, wait=120):
    r = subprocess.run([ADB, *args], capture_output=True, timeout=wait)
    return (r.stdout + r.stderr).decode("utf8", "replace").replace("\r", "").strip()


def sh(command, wait=120):
    return adb("shell", command, wait=wait)


def photos(folder, n=60):
    """Made-up photos of the size a phone takes after shrinking, so the picture cache has real work."""
    from PIL import Image
    r = random.Random(3)
    for k in range(n):
        w, h = (1600, 1200) if k % 3 else (1200, 1600)
        a, b, c = (r.randrange(256) for _ in range(3)); i = Image.new("RGB", (w // 8, h // 8)); px = i.load()
        for y in range(h // 8):
            for x in range(w // 8): px[x, y] = ((a + x + r.randrange(24)) % 256, (b + y + r.randrange(24)) % 256, (c + x - y + r.randrange(24)) % 256)
        i.resize((w, h), Image.BICUBIC).save(os.path.join(folder, f"x{k}.jpg"), quality=82)


def seed(database):
    if not sh("getprop ro.kernel.qemu").strip() == "1":
        sys.exit("--seed replaces everything in the app, so it only runs on an emulator.")
    sh(f"am force-stop {APP}; pm clear {APP}; mkdir -p {DATA}/databases {DATA}/shared_prefs")
    owner = sh(f"stat -c %u {DATA}")
    with tempfile.TemporaryDirectory() as d:
        copy = os.path.join(d, "focus.db"); shutil.copy(database, copy); pictures = os.path.join(d, "attachments"); os.mkdir(pictures); photos(pictures)
        with sqlite3.connect(copy) as db:
            db.execute("PRAGMA journal_mode=DELETE"); db.execute("UPDATE life_items SET url = 'att:x' || (CAST(substr(id, 3) AS INTEGER) % 60) || '.jpg' WHERE kind = 'photo'")
        db.close(); sh(f"mkdir -p {DATA}/files")
        adb("push", copy, f"{DATA}/databases/focus.db"); adb("push", pictures, f"{DATA}/files/")
    for name, line in (("settings", '<boolean name="onboardingDone" value="true" />'), ("assistant", '<long name="keyPromptDismissedAt" value="1" />')):
        with tempfile.NamedTemporaryFile("w", suffix=".xml") as f:
            f.write(f"<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map>\n    {line}\n</map>\n"); f.flush()
            adb("push", f.name, f"{DATA}/shared_prefs/{name}.xml")
    sh(f"chown -R {owner}:{owner} {DATA}/databases {DATA}/shared_prefs {DATA}/files; restorecon -R {DATA}")


def picture(path):
    # The raw picture: making a PNG on the emulator takes five seconds.
    from PIL import Image
    b = subprocess.run([ADB, "exec-out", "screencap"], capture_output=True, timeout=60).stdout
    if len(b) < 16: return  # The vault forbids pictures.
    w, h = struct.unpack("<II", b[:8])
    Image.frombytes("RGBA", (w, h), b[len(b) - w * h * 4:]).convert("RGB").save(path)


def memory():
    pid = sh(f"pidof {APP}")
    for _ in range(2): sh(f"kill -10 {pid}"); time.sleep(2)  # Collects garbage.
    text = sh(f"dumpsys meminfo {APP}")
    find = lambda k: (re.search(k + r"\s*:?\s+(\d+)", text) or [0, "?"])[1]
    # What native code has asked for and not given back; the size of its heap also counts holes, which come and go.
    asked = (re.search(r"^\s*Native Heap(?:\s+\d+){6}\s+(\d+)", text, re.M) or [0, "?"])[1]
    return ", ".join(f"{k} {find(k)}" for k in ("TOTAL PSS", "Java Heap", "Native Heap", "Views", "ViewRootImpl", "Activities", "WebViews")) + f", native in use {asked}"


def ticks(stat):
    f = stat[stat.rindex(")") + 2:].split(); return int(f[11]) + int(f[12])


def calm(pages, limit):
    """At rest is under 3% of a processor for two seconds running."""
    busy = []; began = time.time()
    for page in pages:
        pid = sh(f"pidof {APP}"); start = time.time(); before = None; still = 0; share = []; rest = None
        q = subprocess.Popen([ADB, "shell", f"am start -n {APP}/.MainActivity --es route '{page}' > /dev/null; for i in $(seq 1 {limit}); do cat /proc/{pid}/stat; sleep 1; done"], stdout=subprocess.PIPE, stderr=subprocess.DEVNULL, text=True)
        for line in q.stdout:
            if ")" not in line: continue
            n, now = ticks(line), time.time()
            if before:
                share.append((n - before[0]) / (now - before[1])); still = still + 1 if share[-1] <= 3 else 0
                if still >= 2: rest = now - start; break
            before = (n, now)
        q.kill()
        if rest is None: busy.append(page); print(f"NOT AT REST after {limit} s: {page}, in the last seconds {[round(x) for x in share[-5:]]}% of a processor", flush=True)
        elif rest > 12: print(f"  {page}: at rest after {rest:.0f} s", flush=True)
    print(f"{len(pages)} pages in {time.time() - began:.0f} s; still working at the end: {', '.join(busy) or 'none'}")
    return len(busy)


def main():
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("--apk"); p.add_argument("--seed"); p.add_argument("--shots"); p.add_argument("--rounds", type=int, default=2)
    p.add_argument("--only", default="", help="only pages whose address starts with this"); p.add_argument("--rest", type=float, default=2.5, help="seconds on each page"); p.add_argument("--calm", type=int, default=0, help="seconds a page has to come to rest")
    a = p.parse_args()
    pages = [x for x in PAGES if x.startswith(a.only)]
    if a.apk: print(adb("install", "-r", "-g", a.apk, wait=900).split("\n")[-1], flush=True)
    if a.seed: seed(a.seed)
    if a.shots: os.makedirs(a.shots, exist_ok=True)
    adb("logcat", "-c"); adb("logcat", "-b", "crash", "-c"); sh(f"am force-stop {APP}")
    sh(f"am start -W -n {APP}/.MainActivity"); time.sleep(8)
    if a.calm: sys.exit(1 if calm(pages, a.calm) else 0)
    pid = sh(f"pidof {APP}"); crashes = 0
    print("start:", memory(), flush=True)
    for n in range(a.rounds):
        began = time.time()
        for i, page in enumerate(pages):
            sh(f"am start -n {APP}/.MainActivity --es route '{page}'"); time.sleep(a.rest)
            if a.shots and n == 0: picture(os.path.join(a.shots, f"{i:02d}-{re.sub('[^A-Za-z0-9]+', '_', page)}.png"))
            if sh(f"pidof {APP}") != pid:
                crashes += 1; print("CRASH at", page); print(adb("logcat", "-b", "crash", "-d")[-3500:], flush=True)
                adb("logcat", "-b", "crash", "-c"); sh(f"am start -W -n {APP}/.MainActivity"); time.sleep(6); pid = sh(f"pidof {APP}")
        sh(f"am start -n {APP}/.MainActivity --es route home"); time.sleep(4)
        print(f"round {n + 1} ({time.time() - began:.0f} s):", memory(), flush=True)
    odd = [l for l in adb("logcat", "-d", "-v", "brief").split("\n") if re.search(r"^[EWF]/(AndroidRuntime|Focus|System.err)|NoSuch(Method|Field)|ClassNotFound|VerifyError", l) and "ProviderInstaller" not in l]
    print(f"{crashes} crashes, {len(odd)} odd lines in the log"); print("\n".join(odd[:30]))
    sys.exit(1 if crashes else 0)


if __name__ == "__main__":
    main()
