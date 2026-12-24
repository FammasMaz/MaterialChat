"""Scrolls one long chat over and over, with glass on or off, and records who runs out of what."""
import os, re, subprocess, sys, time
src = open("probe/tour.py").read()
cut = src.index("if GLASS:\n    # Glass must be on")
exec(compile(src[:cut], "tour-setup", "exec"))
GLASS_ON = os.environ["GLASS_ON"] == "yes"
START = time.time()

def emulator():
    out = subprocess.run("ps -eo pid,rss,nlwp,comm | grep -i qemu-system | sort -k2 -n | tail -1", shell=True, capture_output=True, text=True).stdout.split()
    return f"emulator {int(out[1]) // 1024} MB {out[2]} threads" if out else "EMULATOR GONE"

def app():
    m = sh(f"dumpsys meminfo {PKG}", check=False)
    pick = lambda k: (re.search(k + r":?\s+(\d+)", m) or [0, "?"])[1]
    g = sh(f"dumpsys gfxinfo {PKG}", check=False)
    rows = [l.strip() for l in g.splitlines() if re.search(r"Total frames|Janky frames:|50th|90th|Total GPU memory|GPU Caches|bytes|RenderNode|RenderTarget|Texture", l)]
    return f"app KB: total {pick('TOTAL PSS')} native {pick('Native Heap')} graphics {pick('Graphics')}", rows

if GLASS_ON:
    fresh(); go("Settings"); time.sleep(1.5)
    for _ in range(14):
        if find("Glass controls", 1): break
        sh("input swipe 540 1700 540 1000 300"); time.sleep(.6)
    tap("Glass controls", 5); time.sleep(2); shot("switch")

def frames():
    g = sh(f"dumpsys gfxinfo {PKG}", check=False)
    get = lambda k: (re.search(k + r":\s+(\S+)", g) or [0, "?"])[1]
    rt = re.search(r"RenderTarget:\s+([\d.]+ \w+)", g)
    return f"{get('Total frames rendered')} frames, 50% {get('50th percentile')}, 90% {get('90th percentile')}, 99% {get('99th percentile')}, buffers {rt[1] if rt else '?'}"

def scroll(name, rounds):
    shot(f"{name}-start"); sh(f"dumpsys gfxinfo {PKG} reset", check=False)
    for i in range(1, rounds + 1):
        sh("input swipe 540 700 540 1500 250"); time.sleep(.4); sh("input swipe 540 1500 540 700 250"); time.sleep(.4)
        if i % 10 == 0:
            alive = sh(f"pidof {PKG}", check=False).strip() or "APP GONE"
            print(f"{time.time() - START:.0f}s {name} round {i} | {emulator()} | {frames()} | {alive}", flush=True)
    shot(f"{name}-end")

try:
    if os.environ.get("RACE"):
        fresh(); scroll("home", 12); print("RACE home", frames(), flush=True)
        fresh(); time.sleep(3); go("Long reference chat"); find("Ask anything", 40); time.sleep(3)
        scroll("chat", 16); print("RACE chat", frames(), flush=True); sys.exit(0)
    fresh(); scroll("home", 10)
    fresh(); time.sleep(4); t = time.time(); go("Long reference chat"); print("chat opened:", bool(find("Ask anything", 40)), f"{time.time() - t:.0f}s", flush=True); time.sleep(3)
    scroll("chat", 30)
    sh("cmd uimode night yes"); time.sleep(4); scroll("chat-dark", 30)
    print("SURVIVED", flush=True)
finally:
    log = adb("logcat", "-d", "-b", "all", check=False); open(f"{OUT}/logcat.txt", "w").write(log)
    for l in log.splitlines():
        if re.search(rf"ANR in|FATAL|am_kill.*materialchat|am_proc_died.*materialchat|am_crash|am_anr|lowmemorykiller.*materialchat|Process {PKG}.*died", l): print("LOG", l[:260], flush=True)
