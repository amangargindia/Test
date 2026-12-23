#!/usr/bin/env python3
"""Says where a page of the installed app spends its processor time: opens it on an emulator (tools/emulator.sh) and samples every thread.

    tools/page_time.py 'life/journal?tab=People' [seconds]

For each busy thread: what it was in itself, and which of the app's own functions it was in (R8 joins small lambdas, so their
names can be those of another page). tools/walk_pages.py --calm 30 finds the pages worth asking about.
"""
import collections, os, re, struct, subprocess, sys, tempfile, time

ADB = os.path.join(os.environ.get("ANDROID_HOME", "/opt/android-sdk"), "platform-tools", "adb")
APP = "app.focusproject"


def sh(command): return subprocess.run([ADB, "shell", command], capture_output=True, timeout=120).stdout.decode("utf8", "replace").strip()


def used(pid): f = sh(f"cat /proc/{pid}/stat").rpartition(") ")[2].split(); return int(f[11]) + int(f[12])


def until_calm(pid, limit):
    before, still, end = used(pid), 0, time.time() + limit
    while time.time() < end and still < 3:
        time.sleep(1); now = used(pid); still = still + 1 if now - before < 8 else 0; before = now


def record(route, seconds, path):
    if not sh(f"pidof {APP}"): sh(f"am start -W -n {APP}/.MainActivity")
    sh(f"am start -n {APP}/.MainActivity --es route home"); pid = sh(f"pidof {APP}"); until_calm(pid, 60)
    sh(f"am profile start --sampling 10000 {APP} /data/local/tmp/page.trace"); sh(f"am start -n {APP}/.MainActivity --es route '{route}'"); until_calm(pid, seconds)
    sh(f"am profile stop {APP}"); time.sleep(3); subprocess.run([ADB, "pull", "/data/local/tmp/page.trace", path], capture_output=True); sh("rm /data/local/tmp/page.trace")


def read(path):
    """Android's trace file: names as text, then one record for every step into and out of a function."""
    data = open(path, "rb").read(); at = data.index(b"*end\n") + 5; part = ""; threads = {}; names = {}
    for line in data[:at].decode("utf8", "replace").split("\n"):
        q = line.split("\t")
        if line.startswith("*"): part = line
        elif part == "*threads" and len(q) > 1: threads[int(q[0])] = q[1]
        elif part == "*methods" and len(q) > 2: names[int(q[0], 16)] = ("FOCUS " if q[1].startswith("app") else "") + re.sub(r".*[./]", "", q[1]) + "." + q[2]
    _, version, start = struct.unpack_from("<IHH", data, at); size = struct.unpack_from("<H", data, at + 16)[0] if version >= 3 else 14
    own = collections.defaultdict(collections.Counter); within = collections.defaultdict(collections.Counter); stacks = collections.defaultdict(list); clock = {}
    for p in range(at + start, len(data) - size + 1, size):
        thread, method, now = struct.unpack_from("<HII", data, p); stack = stacks[thread]; spent = now - clock.get(thread, now); clock[thread] = now
        if stack and spent > 0:
            own[thread][stack[-1]] += spent
            for x in set(stack): within[thread][x] += spent
        if method & 3 == 0: stack.append(method)
        elif stack: stack.pop()
    return threads, names, own, within


def main():
    if len(sys.argv) < 2: sys.exit(__doc__)
    if sh("getprop ro.kernel.qemu") != "1": sys.exit("This opens pages by itself, so it only runs on an emulator.")
    with tempfile.TemporaryDirectory() as d:
        record(sys.argv[1], float(sys.argv[2]) if len(sys.argv) > 2 else 40, os.path.join(d, "page.trace")); threads, names, own, within = read(os.path.join(d, "page.trace"))
    for thread, c in sorted(own.items(), key=lambda x: -sum(x[1].values()))[:5]:
        total = sum(c.values()) / 1e6
        if total < 0.3: continue
        print(f"{threads.get(thread, thread)}: {total:.1f} s of processor"); print("   itself in: " + ", ".join(f"{names.get(m, m)} {n / 1e6:.2f}" for m, n in c.most_common(6)))
        for m, n in [(m, n) for m, n in within[thread].most_common(500) if names.get(m, "").startswith("FOCUS")][:14]: print(f"   {n / 1e6:6.2f}  {names[m][6:]}")


if __name__ == "__main__":
    main()
