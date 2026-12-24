"""Walk the real release build through chat and home, with a local server standing in for the AI provider."""
import json, os, re, sqlite3, subprocess, sys, threading, time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
import xml.etree.ElementTree as ET

PKG = "com.materialchat"
DB = f"/data/data/{PKG}/databases/materialchat.db"
OUT = "evidence"
GLASS = os.environ.get("GLASS") == "yes"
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
    for i in range(14):
        cid, at = f"seed-{i}", now - i * 3_600_000
        title = "Long reference chat" if i == 0 else f"Seeded chat {i}"
        c.execute("insert into conversations(id,title,provider_id,model_name,created_at,updated_at) values(?,?,?,?,?,?)",
                  (cid, title, provider, "test-model", at - 9_000_000, at))
        for m in range(40 if i == 0 else 6):
            user = m % 2 == 0
            text = body(m, 20) if user else (rich if i == 0 else "") + body(m + i, 330)
            c.execute("insert into messages(id,conversation_id,role,content,is_streaming,created_at) values(?,?,?,?,0,?)",
                      (f"{cid}-{m}", cid, "USER" if user else "ASSISTANT", text, at - 8_000_000 + m * 60_000))
    c.execute("update conversations set is_pinned=1 where id in ('seed-3','seed-5')")
    c.execute("update conversations set parent_id='seed-1', title='Another angle' where id='seed-2'")
    c.execute("update conversations set is_archived=1, archive_time=? where id in ('seed-12','seed-13')", (now,))
    c.execute("update conversations set title='A much longer chat title that has to wrap or be cut off somewhere sensible' where id='seed-4'")
    c.commit(); c.execute("pragma wal_checkpoint(truncate)"); c.execute("pragma journal_mode=delete"); c.commit(); c.close()
    owner = sh(f"stat -c %u:%g /data/data/{PKG}/databases").strip()
    adb("push", "db", "/data/local/tmp/db")
    sh(f"rm -f {DB}-wal {DB}-shm; cp /data/local/tmp/db {DB}; chown {owner} {DB}; restorecon {DB}; rm /data/local/tmp/db")
    print("seeded database MB:", round(os.path.getsize("db") / 1e6, 1))


REPLY = """## Which phone should you buy?

The short answer is **the middle one**. It costs less than the `Pro` and lasts longer.

| Phone | Price | Battery | Weight | Camera |
| --- | --- | --- | --- | --- |
| Small | 499 | 18 h | 160 g | 48 MP |
| Middle | 699 | 26 h | 187 g | 50 MP |
| Pro | 1099 | 24 h | 221 g | 50 MP |

1. Set a budget first
2. Hold it in your hand
3. Check the repair price

> Battery life drops by about 20% in two years.

The cost per hour is $c = p / h$, so:

$$c = \\frac{699}{26} \\approx 26.9$$

```kotlin
val best = phones
    .filter { it.price < 800 }
    .maxBy { it.batteryHours }
println("Buy the ${best.name}")
```

That is why the middle phone wins for most people. If you take many photos in the dark, the Pro is worth a look, but its extra weight is something you notice every day.
"""
THINKING = "The user wants a phone. I should compare price, battery and weight, then give one clear pick. Let me line up the three options and work out the cost per hour of battery."

requests = []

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
        names = any("[[chat:" in (m.get("content") or "") for m in req.get("messages") or []) or "[[chat:" in (req.get("system") or "")
        requests.append((self.path, bool(req.get("stream")), names, last[-60:]))
        print("request", self.path, "stream", req.get("stream"), "asks for a title", names, last[-60:].replace("\n", " "), flush=True)
        if req.get("stream") is False or "title" in last.lower()[:400]:
            m = {"role": "assistant", "content": "\U0001F4F1 Phone comparison"}
            return self.answer(json.dumps({"model": "test-model", "message": m, "response": m["content"], "done": True}).encode())
        self.send_response(200); self.send_header("Content-Type", "application/x-ndjson")
        self.send_header("Transfer-Encoding", "chunked"); self.end_headers()
        def line(o):
            b = (json.dumps(o) + "\n").encode(); self.wfile.write(b"%x\r\n%s\r\n" % (len(b), b)); self.wfile.flush()
        try:
            time.sleep(1.2)
            for part in re.findall(r"\S+\s*", THINKING):
                line({"message": {"role": "assistant", "content": "", "thinking": part}, "done": False}); time.sleep(.05)
            text = REPLY * (4 if "long" in last else 1)
            if names: text += "\n[[chat: \U0001F4F1 | Phone comparison | Choosing between three phones by price and battery]]"
            for k, part in enumerate(re.findall(r"\s*\S+\s*", text)):
                line({"message": {"role": "assistant", "content": part}, "done": False}); time.sleep(.04)
                if k == 24: time.sleep(1.5)  # a pause in the middle of the answer
            line({"model": "test-model", "message": {"role": "assistant", "content": ""}, "done": True})
            self.wfile.write(b"0\r\n\r\n")
        except (BrokenPipeError, ConnectionResetError): print("client stopped the reply", flush=True)

def size(): return list(map(int, re.findall(r"\d+", sh("wm size").split(":")[-1])))[:2]
def back(): sh("input keyevent 4"); time.sleep(1)
def long_press(p): sh(f"input swipe {p[0]} {p[1]} {p[0]} {p[1]} 900"); time.sleep(1.5)
def step(name, wait=1.5): time.sleep(wait); shot(name); print("step", name, flush=True)
def go(text, name=None, wait=8):
    p = tap(text, wait, required=False)
    if p and name: step(name)
    return p
def fresh(): sh(f"am force-stop {PKG}"); start(); time.sleep(4)

def record(name, seconds):
    sh("rm -f /sdcard/r.mp4", check=False)
    return subprocess.Popen(["adb", "shell", f"screenrecord --size 720x1600 --bit-rate 6000000 --time-limit {seconds} /sdcard/r.mp4"]), name
def save(rec):
    rec[0].wait(); time.sleep(1); adb("pull", "/sdcard/r.mp4", f"{OUT}/{rec[1]}.mp4", check=False)

def send(words):
    p = tap("Ask anything", 10); time.sleep(1.5)
    sh("input text " + words.replace(" ", "%s")); time.sleep(1)
    tap("Send", 10)

def home(tag):
    fresh(); step(f"{tag}-home")
    sh("input swipe 540 1700 540 900 250"); step(f"{tag}-home-scrolled")
    sh("input swipe 540 900 540 1900 250"); time.sleep(1)
    rec = record(f"{tag}-archive-switch", 9); time.sleep(1); go("Archive", f"{tag}-archive"); go("Chats"); save(rec)
    if go("Search", f"{tag}-search-empty"):
        sh("input text Seeded"); step(f"{tag}-search-results", 2.5); back(); back()
    fresh()
    p = find("Seeded chat 6", 6)
    if find("test-model", 1) or find("llama3.2", 1): raise Exception("the model is still on a chat row")
    if p:
        long_press(p); step(f"{tag}-row-menu")
        if not find("test-model", 5): raise Exception("the long-press details do not show the model")
        back()
    p = find("New chat", 6)
    if p:
        rec = record(f"{tag}-new-chat-menu", 8); time.sleep(1); long_press(p); step(f"{tag}-plus-menu")
        for kind in ("New chat without memory", "Temporary chat"):
            if not find(kind, 3): raise Exception(kind + " is missing from the + button")
        back(); save(rec)

def chat(tag):
    fresh(); go("New chat", f"{tag}-empty-chat", 10)
    rec = record(f"{tag}-reply", 34); time.sleep(1); send("Which phone should I buy")
    for i in range(5): time.sleep(2.2); shot(f"{tag}-reply-live-{i}")
    save(rec); step(f"{tag}-reply-done", 3)
    if any("[[" in (n.get("text") or "") for n in nodes()): raise Exception("part of the title line is on screen")
    sh("input keyevent 111", check=False); time.sleep(1)
    if go("Redo with different", None, 5): step(f"{tag}-redo", 9); back()
    sh("input swipe 540 900 540 1700 250"); step(f"{tag}-reply-middle")
    sh("input swipe 540 700 540 1800 200"); time.sleep(1); sh("input swipe 540 900 540 1700 200"); step(f"{tag}-reply-top")
    go("Thought", f"{tag}-thinking-open", 4)
    for label, name in (("Meta", "provider-picker"), ("Llama3.2", "model-picker"), ("Context window", "context"), ("Reasoning", "reasoning"), ("Image actions", "plus")):
        if go(label, f"{tag}-{name}", 5): back()
    if go("More options", f"{tag}-chat-menu", 5):
        if go("Export", None, 5): step(f"{tag}-export", 9); back()

def follow_up(tag):
    """A long reply that is scrolled while it is written, then stopped."""
    rec = record(f"{tag}-long", 24); time.sleep(1); send("Now a long version")
    time.sleep(7); sh("input keyevent 111", check=False)
    sh("input swipe 540 900 540 1500 250"); time.sleep(2); shot(f"{tag}-long-scrolled-up")
    save(rec)
    w, h = size(); shot(f"{tag}-long-before-stop")
    p = find("Stop", 4)
    sh(f"input tap {p[0]} {p[1]}" if p else f"input tap {int(w * .92)} {int(h * .94)}")
    step(f"{tag}-long-stopped", 2.5)

def leave_mid_answer(tag):
    """Go home while the answer is written: its row must get a name, a line and a dot, and lose the dot once opened."""
    fresh(); before = len(requests); go("New chat", None, 10); time.sleep(1.5); send("Which phone should I buy")
    time.sleep(4); sh("input keyevent 111", check=False); time.sleep(.5); back(); step(f"{tag}-home-while-answering", .5)
    time.sleep(14); step(f"{tag}-home-new-answer")
    sent = requests[before:]
    print("requests for one new chat:", sent, flush=True)
    # The memory feature sends its own request; no other one may ask for a title.
    if [r[2] for r in sent].count(True) != 1 or any("title" in r[3].lower() for r in sent[1:]): raise Exception(f"expected one request that asks for the title: {sent}")
    if not find("New answer", 5): raise Exception("no dot")
    if not find("Choosing between three phones", 5): raise Exception("no line about the chat")
    go("Phone comparison"); time.sleep(2); back(); step(f"{tag}-home-answer-seen", 2)
    if find("New answer", 2): raise Exception("the dot stayed")

def title_settings(tag):
    fresh(); go("Settings"); time.sleep(1.5)
    for label in ("Model assignments", "Replies without bubbles"):
        for _ in range(12):
            if find(label, 1): break
            sh("input swipe 540 1700 540 800 300"); time.sleep(.6)
        step(f"{tag}-settings-{label.split()[0].lower()}")
        if label == "Model assignments":
            go(label, f"{tag}-model-assignments", 5); back(); time.sleep(1)

for _ in range(10):  # the first call can arrive before the emulator accepts connections
    adb("wait-for-device"); adb("root", check=False); time.sleep(4); adb("wait-for-device")
    if sh("id -u", check=False).strip() == "0": break
else: sys.exit("no root")
# A slow emulator shows "Pixel Launcher isn't responding" over the app. Our own crashes are read from the log.
sh("settings put global hide_error_dialogs 1", check=False); sh("input keyevent 3", check=False); time.sleep(20)
threading.Thread(target=ThreadingHTTPServer(("127.0.0.1", 11434), Fake).serve_forever, daemon=True).start()
adb("install", "apks/old.apk"); start(); time.sleep(4)
if not find("Welcome to Material", 120):
    shot("no-welcome"); open(f"{OUT}/logcat.txt", "w").write(adb("logcat", "-d"))
    print([n.get("text") for n in nodes()]); sys.exit("no welcome screen")
step("light-onboarding")
for _ in range(5):
    if find("Skip and explore the app", 1): break
    sh("input swipe 540 1700 540 600 300"); time.sleep(1)
time.sleep(1); tap("Skip and explore the app"); time.sleep(4); seed()
print("update:", adb("install", "-r", "apks/new.apk").strip()); fresh(); step("updated-home"); tap("Got it", 5, required=False); time.sleep(1); step("updated-home-list")
if not find("The quick answer is", 5): print("NO LINE FOR OLD CHATS", flush=True)
adb("reverse", "tcp:11434", "tcp:11434"); adb("logcat", "-c", check=False)
failed = []
def run(f, *a):
    try: f(*a)
    except (SystemExit, Exception) as e:
        failed.append(f"{f.__name__}{a}: {e!r}"); print("FAILED", failed[-1], flush=True)
        shot("failed-" + f.__name__ + "-" + a[0])
def glass_on(tag):
    """Turns the switch on in Settings, like a user would."""
    fresh(); go("Settings"); time.sleep(1.5)
    for _ in range(14):
        if find("Glass controls", 1): break
        sh("input swipe 540 1700 540 1000 300"); time.sleep(.6)
    step(f"{tag}-settings-before"); tap("Glass controls", 5); step(f"{tag}-settings-on", 2)
    rec = record(f"{tag}-bar", 14); time.sleep(1); go("Chat"); time.sleep(1.5)
    sh("input swipe 540 1700 540 700 400"); time.sleep(1.8); shot(f"{tag}-bar-folded")
    sh("input swipe 540 900 540 1700 400"); time.sleep(1.5); save(rec)
    fresh(); go("Long reference chat"); time.sleep(3); sh("input swipe 540 900 540 1500 300"); step(f"{tag}-chat-scrolled")
    rec = record(f"{tag}-scroll", 8); time.sleep(.5)
    for _ in range(3): sh("input swipe 540 1500 540 700 250"); time.sleep(.3); sh("input swipe 540 700 540 1500 250"); time.sleep(.3)
    save(rec)
def glass_pages(tag):
    """The pages whose buttons became glass: search, Explore, personas, an inner settings page."""
    fresh(); rec = record(f"{tag}-search-open", 8); time.sleep(1); go("Search"); time.sleep(2.5)
    sh("input text phone", check=False); time.sleep(1.5); shot(f"{tag}-glass-search"); save(rec)
    for _ in range(2): sh("input keyevent 67", check=False)
    p = find("test-model", 1)
    if p: raise Exception("a search result shows its model")
    fresh(); rec = record(f"{tag}-glass-tabs", 12); time.sleep(1)
    for tab in ("Explore", "Settings", "Chat"): go(tab); time.sleep(2)
    save(rec)
    fresh(); go("Explore"); step(f"{tag}-glass-explore", 2)
    if find("Personas", 1): raise Exception("personas are still in Explore")
    go("Insights"); step(f"{tag}-glass-insights", 3)
    sh("input swipe 540 1700 540 700 300"); step(f"{tag}-glass-insights-lower", 2); back(); time.sleep(1)
    fresh(); go("Settings"); time.sleep(1.5)
    for _ in range(12):
        if find("Model assignments", 1): break
        sh("input swipe 540 1700 540 800 300"); time.sleep(.6)
    go("Model assignments"); step(f"{tag}-glass-settings-page", 2); back()
    fresh(); go("Long reference chat"); time.sleep(3)
    rec = record(f"{tag}-header-fold", 10); time.sleep(.5)
    for _ in range(2): sh("input swipe 540 900 540 1700 250"); time.sleep(1.2); sh("input swipe 540 1700 540 900 250"); time.sleep(1.2)
    shot(f"{tag}-glass-header-folded"); save(rec)
    p = find("Copy message", 5)
    if not p: go("Scroll to bottom"); time.sleep(3); p = find("Copy message", 5)
    if not p: raise Exception("no buttons under the reply")
    press = subprocess.Popen(["adb", "shell", f"input swipe {p[0]} {p[1]} {p[0]} {p[1]} 350"]); shot(f"{tag}-glass-buttons-pressed"); press.wait()
    shot(f"{tag}-glass-notice")
def glass_menus(tag):
    """The menus that pour out of their button, as the phone shows them by itself."""
    fresh(); go("Long reference chat"); time.sleep(3)
    for label, name in (("Reasoning", "thinking"), ("Image actions", "plus")):
        rec = record(f"{tag}-glass-{name}", 9); time.sleep(1); go(label); shot(f"{tag}-glass-{name}-soon"); time.sleep(3); shot(f"{tag}-glass-{name}"); save(rec); back(); time.sleep(1)
def versus(tag):
    """Two models answer the last question, from the card behind the model's name."""
    fresh(); go("Phone comparison", None, 10); time.sleep(2)
    go("Llama3.2"); time.sleep(3); go("Vs: ask two models", f"{tag}-vs-card", 10)
    go("Ask both"); time.sleep(3); shot(f"{tag}-vs-waiting")
    end = time.time() + 60
    while time.time() < end and not find("B is better", 1):
        if find("Scroll to bottom", 1): go("Scroll to bottom")
        time.sleep(1)
    shot(f"{tag}-vs-answers"); go("B is better"); time.sleep(3)
    if not find("You picked B", 10): raise Exception("no result under the reply")
    shot(f"{tag}-vs-voted")
def still_menus(tag):
    fresh(); go("Long reference chat"); time.sleep(3)
    for label, name in (("Reasoning", "thinking"), ("Image actions", "plus")):
        go(label); time.sleep(.5); shot(f"{tag}-{name}-soon"); time.sleep(4); shot(f"{tag}-{name}"); back(); time.sleep(1)
    fresh(); p = find("New chat", 6); long_press(p); time.sleep(2); shot(f"{tag}-new-chat")
def settings_pages(tag):
    """Every part of Settings and the pages in it, for looking at the glass on its buttons."""
    fresh(); go("Settings"); time.sleep(2)
    for i in range(12): shot(f"{tag}-settings-{i:02d}"); sh("input swipe 540 1700 540 700 400"); time.sleep(1)
    for page in ("Model assignments", "Interaction & motion", "On-device models"):
        fresh(); go("Settings"); time.sleep(1.5)
        for _ in range(14):
            if find(page, 1): break
            sh("input swipe 540 1700 540 900 300"); time.sleep(.6)
        if go(page, None, 2):
            time.sleep(2)
            for i in range(4): shot(f"{tag}-page-{page.split()[0]}-{i}"); sh("input swipe 540 1700 540 900 400"); time.sleep(1)
    fresh(); go("Explore"); time.sleep(1.5); go("Insights"); time.sleep(3); shot(f"{tag}-insights")
    p = find("30 days", 3)
    if p:
        press = subprocess.Popen(["adb", "shell", f"input swipe {p[0]} {p[1]} {p[0]} {p[1]} 500"]); time.sleep(.2); shot(f"{tag}-insights-pressed"); press.wait()
glass_on("light")
run(settings_pages, "light")
sh("cmd uimode night yes"); run(settings_pages, "dark")
log = adb("logcat", "-d"); open(f"{OUT}/logcat.txt", "w").write(log)
crash = [l for l in log.splitlines() if "FATAL EXCEPTION" in l or f"ANR in {PKG}" in l or "StrictMode" in l and PKG in l]
print("failed steps:", failed, "crash lines:", crash)
sys.exit(1 if crash else 0)
