"""Old release -> seed a large history -> measure -> update in place -> check and measure again."""
import json, os, re, sqlite3, statistics, subprocess, sys, threading, time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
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

SENT = threading.Event()
PROSE = "\n\n".join(f"Paragraph {i} starts here. " + "The **middle one** costs less than the `Pro` and lasts longer, so it is the one most people should look at first. " * 3 for i in range(22))
class Fake(BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"
    def log_message(self, *a): pass
    def answer(self, data):
        self.send_response(200); self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(data))); self.end_headers(); self.wfile.write(data)
    def do_GET(self):
        self.answer(json.dumps({"models": [{"name": n, "model": n} for n in ("test-model", "llama3.2", "qwen3:8b")]}).encode())
    def do_POST(self):
        req = json.loads(self.rfile.read(int(self.headers.get("Content-Length") or 0)) or b"{}")
        last = (req.get("messages") or [{}])[-1].get("content", "")
        print("request", self.path, "stream", req.get("stream"), last[-60:].replace("\n", " "), flush=True)
        if req.get("stream") is False or "title" in last.lower()[:400]:
            m = {"role": "assistant", "content": "\U0001F4F1 Phone comparison"}
            return self.answer(json.dumps({"model": "test-model", "message": m, "response": m["content"], "done": True}).encode())
        self.send_response(200); self.send_header("Content-Type", "application/x-ndjson")
        self.send_header("Transfer-Encoding", "chunked"); self.end_headers()
        def line(o):
            b = (json.dumps(o) + "\n").encode(); self.wfile.write(b"%x\r\n%s\r\n" % (len(b), b)); self.wfile.flush()
        try:
            time.sleep(1)
            for part in re.findall(r"\s*\S+\s*", PROSE):
                line({"message": {"role": "assistant", "content": part}, "done": False}); time.sleep(.025)
            line({"model": "test-model", "message": {"role": "assistant", "content": ""}, "done": True})
            self.wfile.write(b"0\r\n\r\n"); SENT.set()
        except (BrokenPipeError, ConnectionResetError): print("client stopped the reply", flush=True)


def cpu():
    """Processor time of the app so far, in ms: the main thread and the whole process."""
    pid = sh(f"pidof {PKG}").split()[0]
    ms = lambda f: sum(map(int, sh(f"cat {f}").rsplit(")", 1)[1].split()[11:13])) * 10
    return ms(f"/proc/{pid}/task/{pid}/stat"), ms(f"/proc/{pid}/stat")
def used(before): return dict(zip(("main_ms", "all_ms"), (b - a for a, b in zip(before, cpu()))))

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
    result["cold_start_ms"] = cold_starts(10)
    if not find("Long reference chat"): shot(name + "-no-chats"); sys.exit(f"{name}: chats missing")
    shot(name + "-home")
    time.sleep(3); gfx_reset(); time.sleep(6)
    result["home_idle_6s"] = gfx()
    gfx_reset(); c = cpu()
    for _ in range(4): sh("input swipe 540 1700 540 700 180"); time.sleep(.7)
    result["home_scroll"] = gfx() | used(c)
    result["open_chat"] = []
    for i in range(6):
        sh(f"am force-stop {PKG}"); start(); time.sleep(3)
        p = find("Long reference chat"); gfx_reset(); c = cpu()
        sh(f"input tap {p[0]} {p[1]}"); time.sleep(3)
        result["open_chat"].append(gfx() | used(c))
    shot(name + "-chat")
    gfx_reset(); c = cpu()
    for _ in range(5): sh("input swipe 540 800 540 1600 150"); time.sleep(.8)
    result["chat_scroll"] = gfx() | used(c)
    shot(name + "-chat-scrolled")
    sh(f"am force-stop {PKG}"); start(); time.sleep(3); tap("Long reference chat"); time.sleep(3)
    gfx_reset(); tap("Ask anything"); time.sleep(2.5)
    result["keyboard_open"] = gfx(); shot(name + "-keyboard")
    gfx_reset(); c = cpu()
    for w in ("hello", "there", "friend", "typing", "test"): sh(f"input text {w}%s"); time.sleep(.4)
    result["typing"] = gfx() | used(c); shot(name + "-typed")
    # A long reply, written into a chat that is already long.
    SENT.clear(); p = find("Send", 10)
    if not p: shot(name + "-no-send"); sys.exit("no send button")
    sh(f"input tap {p[0]} {p[1]}"); time.sleep(.5); gfx_reset(); c = cpu()
    if not SENT.wait(150): shot(name + "-no-reply"); sys.exit("the reply was never asked for or never finished")
    time.sleep(4)
    result["long_reply"] = gfx() | used(c); shot(name + "-reply")
    return result

def crashes(name):
    log = adb("logcat", "-d"); open(f"{OUT}/{name}-logcat.txt", "w").write(log)
    if "FATAL EXCEPTION" in log and PKG in log[log.index("FATAL EXCEPTION"):][:600]:
        print(log[log.index("FATAL EXCEPTION") - 200:][:4000]); sys.exit(f"{name}: crashed")

for _ in range(10):  # the first call can arrive before the emulator accepts connections
    adb("wait-for-device"); adb("root", check=False); time.sleep(4); adb("wait-for-device")
    if sh("id -u", check=False).strip() == "0": break
else: sys.exit("no root")
sh("settings put global window_animation_scale 1")
threading.Thread(target=ThreadingHTTPServer(("127.0.0.1", 11434), Fake).serve_forever, daemon=True).start()
adb("reverse", "tcp:11434", "tcp:11434")

def block(version, turn):
    """A clean install with the same history, so no version profits from what ran before it."""
    adb("uninstall", PKG, check=False); adb("logcat", "-c", check=False)
    adb("install", f"apks/{version}.apk"); start(); time.sleep(4)
    assert find("Welcome to Material", 40)
    for _ in range(5):  # the button is below the fold
        if find("Skip and explore the app", 1): break
        sh("input swipe 540 1700 540 600 300"); time.sleep(1)
    time.sleep(1); tap("Skip and explore the app"); time.sleep(4); seed()
    start(); time.sleep(4); tap("Got it", 3, required=False)
    r = measure(f"{version}{turn}"); crashes(f"{version}{turn}")
    print(version, turn, json.dumps(r), flush=True)
    return r

block("old", 0)  # warm-up, thrown away
results = {"old": [], "new": []}
for turn, version in enumerate(("new", "old", "old", "new", "new", "old"), 1):
    results[version].append(block(version, turn))
    json.dump(results, open(f"{OUT}/results.json", "w"), indent=1)
for v, rs in results.items():
    starts = [t for r in rs for t in r["cold_start_ms"]]
    print(v, "cold start median", statistics.median(starts), "per turn", [statistics.median(r["cold_start_ms"]) for r in rs], flush=True)
