"""Does the release build open on a clean phone? Looks at the screen and the crash log, for the old and the new build."""
import os, subprocess, sys, time
PKG = "com.materialchat"
OUT = "evidence"
os.makedirs(OUT, exist_ok=True)
def adb(*args, binary=False):
    r = subprocess.run(["adb", *args], capture_output=True, timeout=300)
    return r.stdout if binary else (r.stdout + r.stderr).decode(errors="replace")
def shot(name): open(f"{OUT}/{name}.png", "wb").write(adb("exec-out", "screencap", "-p", binary=True))
adb("wait-for-device"); time.sleep(10)
bad = []
for name in ("new", "old", "new"):
    tag = f"{name}{len([f for f in os.listdir(OUT) if f.startswith(name) and f.endswith('-1.png')])}"
    print("==", tag, adb("uninstall", PKG).strip(), adb("install", f"apks/{name}.apk").strip())
    adb("logcat", "-c"); adb("logcat", "-b", "crash", "-c")
    print(adb("shell", "am", "start", "-W", "-n", f"{PKG}/.MainActivity"))
    for i, wait in enumerate((1, 4, 10, 25)):
        time.sleep(wait); shot(f"{tag}-{i}")
        dump = adb("shell", "rm -f /sdcard/u.xml; uiautomator dump /sdcard/u.xml; cat /sdcard/u.xml")
        open(f"{OUT}/{tag}-{i}.xml", "w").write(dump)
        print(i, "welcome" if "Welcome to Material" in dump else "no welcome", "pid", adb("shell", "pidof", PKG).strip(), dump[:160].replace("\n", " "))
    print(adb("shell", "dumpsys window | grep -E 'mCurrentFocus|mFocusedApp'"))
    crash = adb("logcat", "-d", "-b", "crash"); print("crash log:", crash[-6000:])
    open(f"{OUT}/{tag}-logcat.txt", "w").write(adb("logcat", "-d"))
    if "Welcome to Material" not in dump: bad.append(tag)
print("without the welcome screen:", bad)
sys.exit(1 if bad else 0)
