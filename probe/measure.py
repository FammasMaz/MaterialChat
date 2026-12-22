"""Old release -> seed a large history -> measure -> update in place -> check and measure again."""
import json, os, re, sqlite3, statistics, subprocess, sys, time, uuid
import xml.etree.ElementTree as ET

PKG = "com.materialchat"
DB = f"/data/data/{PKG}/databases/materialchat.db"
OUT = "evidence"
os.makedirs(OUT, exist_ok=True)

def adb(*args, check=True, binary=False):
    for _ in range(3):
        r = subprocess.run(["adb", *args], capture_output=True, timeout=300)
        if r.returncode != 255: break
        subprocess.run(["adb", "wait-for-device"], timeout=90)
    if check and r.returncode: sys.exit(f"adb {args}: {r.stdout.decode()} {r.stderr.decode()}")
    return r.stdout if binary else r.stdout.decode(errors="replace")

def sh(cmd, check=True): return adb("shell", cmd, check=check)
def shot(name): open(f"{OUT}/{name}.png", "wb").write(adb("exec-out", "screencap", "-p", binary=True))

def nodes():
    for _ in range(6):
        sh("rm -f /sdcard/u.xml; uiautomator dump /sdcard/u.xml", check=False)
        xml = adb("exec-out", "cat", "/sdcard/u.xml", check=False)
        if xml.startswith("<?xml"): return list(ET.fromstring(xml).iter("node"))
        time.sleep(1)
    return []

def find(text, wait=20):
    end = time.time() + wait
    while time.time() < end:
        for n in nodes():
            if text in (n.get("text") or "") or text in (n.get("content-desc") or ""):
                a = list(map(int, re.findall(r"\d+", n.get("bounds"))))
                return (a[0] + a[2]) // 2, (a[1] + a[3]) // 2
        time.sleep(1)
    return None

def tap(text, wait=20, required=True):
    p = find(text, wait)
    if not p:
        shot("missing-" + re.sub(r"\W+", "-", text))
        if required: sys.exit(f"not on screen: {text}")
        return None
    sh(f"input tap {p[0]} {p[1]}")
    return p

def start(): return sh(f"am start -W -n {PKG}/.MainActivity")

def gfx():
    t = sh(f"dumpsys gfxinfo {PKG}")
    g = lambda p: int((re.search(p, t) or [0, 0])[1])
    return dict(frames=g(r"Total frames rendered: (\d+)"), janky=g(r"Janky frames: (\d+)"),
                p50=g(r"50th percentile: (\d+)ms"), p90=g(r"90th percentile: (\d+)ms"), p99=g(r"99th percentile: (\d+)ms"))
def gfx_reset(): sh(f"dumpsys gfxinfo {PKG} reset >/dev/null")

def compile_like_the_store():
    sh(f"am broadcast -a androidx.profileinstaller.action.INSTALL_PROFILE {PKG}/androidx.profileinstaller.ProfileInstallReceiver", check=False)
    time.sleep(3)
    return sh(f"cmd package compile -m speed-profile -f {PKG}", check=False).strip()

def cold_starts(n):
    times = []
    for _ in range(n):
        sh(f"am force-stop {PKG}"); time.sleep(1.5)
        sh("sync; echo 3 > /proc/sys/vm/drop_caches", check=False); time.sleep(.5)
        m = re.search(r"TotalTime: (\d+)", start())
        if m: times.append(int(m[1]))
        time.sleep(2)
    return times

def seed():
    sh(f"am force-stop {PKG}")
    for s in ("", "-wal", "-shm"): adb("pull", DB + s, "db" + s, check=False)
    c = sqlite3.connect("db")
    provider, = c.execute("select id from providers order by is_active desc limit 1").fetchone()
    now = int(time.time() * 1000)
    words = "The quick answer is that every option works, but the second one keeps the data where it is. ".split()
    body = lambda i, n: " ".join(words[(i + k) % len(words)] for k in range(n))
    rich = ("## Comparison\n\nHere is **what changed** and `why`:\n\n| Option | Price | Battery | Weight |\n| --- | --- | --- | --- |\n"
            + "".join(f"| Item {r} | {r*37} | {r+8} h | {r*11} g |\n" for r in range(6))
            + "\n```kotlin\nval pick = options.first { it.price < 300 }\nprintln(pick)\n```\n\n1. First step\n2. Second step\n\n")
    cols = [r[1] for r in c.execute("pragma table_info(messages)")]
    assert "is_streaming" in cols
    for i in range(300):
        cid, at = f"seed-{i}", now - i * 3_600_000
        title = "Long reference chat" if i == 0 else f"Seeded chat {i}"
        c.execute("insert into conversations(id,title,provider_id,model_name,created_at,updated_at) values(?,?,?,?,?,?)",
                  (cid, title, provider, "test-model", at - 9_000_000, at))
        for m in range(80 if i == 0 else 40):
            user = m % 2 == 0
            text = body(m, 20) if user else (rich if i == 0 else "") + body(m + i, 330)
            c.execute("insert into messages(id,conversation_id,role,content,is_streaming,created_at) values(?,?,?,?,0,?)",
                      (f"{cid}-{m}", cid, "USER" if user else "ASSISTANT", text, at - 8_000_000 + m * 60_000))
    c.commit(); c.execute("pragma wal_checkpoint(truncate)"); c.execute("pragma journal_mode=delete"); c.commit(); c.close()
    owner = sh(f"stat -c %u:%g /data/data/{PKG}/databases").strip()
    adb("push", "db", "/data/local/tmp/db")
    sh(f"rm -f {DB}-wal {DB}-shm; cp /data/local/tmp/db {DB}; chown {owner} {DB}; restorecon {DB}; rm /data/local/tmp/db")
    print("seeded database MB:", round(os.path.getsize("db") / 1e6, 1))

def measure(name):
    result = {"compile": compile_like_the_store()}
    result["cold_start_ms"] = cold_starts(15)
    if not find("Long reference chat"): shot(name + "-no-chats"); sys.exit(f"{name}: chats missing")
    shot(name + "-home")
    time.sleep(3); gfx_reset(); time.sleep(6)
    result["home_idle_6s"] = gfx()
    gfx_reset()
    for _ in range(4): sh("input swipe 540 1700 540 700 180"); time.sleep(.7)
    result["home_scroll"] = gfx()
    result["open_chat"] = []
    for i in range(6):
        sh(f"am force-stop {PKG}"); start(); time.sleep(3)
        p = find("Long reference chat"); gfx_reset()
        sh(f"input tap {p[0]} {p[1]}"); time.sleep(3)
        result["open_chat"].append(gfx())
    shot(name + "-chat")
    gfx_reset()
    for _ in range(5): sh("input swipe 540 800 540 1600 150"); time.sleep(.8)
    result["chat_scroll"] = gfx()
    shot(name + "-chat-scrolled")
    sh(f"am force-stop {PKG}"); start(); time.sleep(3); tap("Long reference chat"); time.sleep(3)
    gfx_reset(); tap("Ask anything"); time.sleep(2.5)
    result["keyboard_open"] = gfx(); shot(name + "-keyboard")
    gfx_reset(); 
    for w in ("hello", "there", "friend", "typing", "test"): sh(f"input text {w}%s"); time.sleep(.4)
    result["typing"] = gfx(); shot(name + "-typed")
    return result

def crashes(name):
    log = adb("logcat", "-d"); open(f"{OUT}/{name}-logcat.txt", "w").write(log)
    if "FATAL EXCEPTION" in log and PKG in log[log.index("FATAL EXCEPTION"):][:600]:
        print(log[log.index("FATAL EXCEPTION") - 200:][:4000]); sys.exit(f"{name}: crashed")

adb("root"); time.sleep(3); adb("wait-for-device"); sh("settings put global window_animation_scale 1")
adb("install", "apks/old.apk"); start(); time.sleep(4)
assert find("Welcome to Material", 40)
for _ in range(5):  # the button is below the fold
    if find("Skip and explore the app", 1): break
    sh("input swipe 540 1700 540 600 300"); time.sleep(1)
time.sleep(1); tap("Skip and explore the app"); time.sleep(4); seed()
adb("logcat", "-c", check=False)
results = {"old": measure("old")}; crashes("old")
json.dump(results, open(f"{OUT}/results.json", "w"), indent=1)

adb("logcat", "-c", check=False); sh(f"am force-stop {PKG}")
print(adb("install", "-r", "apks/new.apk"))
results["first_start_after_update_ms"] = int(re.search(r"TotalTime: (\d+)", start())[1])
time.sleep(4); shot("new-after-update")
sheet = tap("Got it", 15, required=False)
results["whats_new_shown"] = bool(sheet); time.sleep(2); shot("new-after-got-it")
results["new"] = measure("new"); crashes("new")
results["whats_new_shown_again"] = bool(find("Got it", 2))
version = subprocess.run(["true"]) and None
sh(f"am force-stop {PKG}")
for s in ("", "-wal", "-shm"): adb("pull", DB + s, "after" + s, check=False)
c = sqlite3.connect("after")
results["after_update"] = dict(user_version=c.execute("pragma user_version").fetchone()[0],
    chats=c.execute("select count(*) from conversations where id like 'seed-%'").fetchone()[0],
    messages=c.execute("select count(*) from messages where id like 'seed-%'").fetchone()[0])
json.dump(results, open(f"{OUT}/results.json", "w"), indent=1)
for n in ("old", "new"):
    t = results[n]["cold_start_ms"]; print(n, "cold start median", statistics.median(t), t)
print(json.dumps(results, indent=1))
assert results["after_update"] == dict(user_version=26, chats=300, messages=299 * 40 + 80), results["after_update"]
