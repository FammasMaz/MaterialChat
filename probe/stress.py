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
fresh(); go("Long reference chat"); time.sleep(3)
for night in ("no", "yes"):
    sh(f"cmd uimode night {night}"); time.sleep(4); shot(f"start-night-{night}")
    for i in range(30):
        sh("input swipe 540 700 540 1500 250"); time.sleep(.4); sh("input swipe 540 1500 540 700 250"); time.sleep(.4)
        if i % 5 == 0:
            a, rows = app()
            print(f"{time.time() - START:.0f}s night={night} round {i} | {emulator()} | {a}", flush=True)
            if i in (0, 25): print("   " + " ; ".join(rows), flush=True)
    shot(f"end-night-{night}")
print("SURVIVED", flush=True)
