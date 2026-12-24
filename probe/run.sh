#!/usr/bin/env bash
# Does the assistant still open after the app was updated? Released APKs, no settings touched.
set -uo pipefail
out="$1"; mkdir -p "$out"
pkg=com.materialchat
results="$out/results.txt"; : > "$results"
say() { echo "$(date +%T) $*" | tee -a "$results"; }
sh_() { adb shell "$@" 2>&1 | tr -d '\r'; }

state() { # name
  { echo "vis=$(sh_ settings get secure voice_interaction_service)"
    echo "assistant=$(sh_ settings get secure assistant)"
    echo "recognizer=$(sh_ settings get secure voice_recognition_service)"
    echo "role=$(sh_ cmd role get-role-holders android.app.role.ASSISTANT)"
    echo "pid=$(sh_ pidof $pkg)"; } > "$out/$1.state.txt"
  sh_ dumpsys voiceinteraction > "$out/$1.vi.txt"
  sh_ dumpsys role > "$out/$1.role.txt"
  sh_ dumpsys activity services $pkg > "$out/$1.services.txt"
  local bound; bound=$(grep -m1 'mBound=' "$out/$1.vi.txt" | sed 's/^ *//')
  say "[$1] $(tr '\n' ' ' < "$out/$1.state.txt")| $bound"
}

shown() { sh_ dumpsys window windows | grep -Eq 'ty=VOICE_INTERACTION( |$)|type=2031 '; }

open_check() { # name [assist|cmd]
  local how="${2:-assist}" t0 seen=no i
  sh_ input keyevent KEYCODE_WAKEUP >/dev/null; sh_ wm dismiss-keyguard >/dev/null; sleep 1
  sh_ input keyevent KEYCODE_HOME >/dev/null; sleep 1
  sh_ log -t PROBE "open $1" >/dev/null
  t0=$(date +%s)
  if [ "$how" = assist ]; then sh_ input keyevent KEYCODE_ASSIST >/dev/null; else sh_ cmd voiceinteraction show >/dev/null; fi
  for i in $(seq 1 25); do
    sh_ dumpsys window windows > "$out/$1.windows.txt"
    if python3 - "$out/$1.windows.txt" <<'PY'
import re,sys
t=open(sys.argv[1],errors='replace').read()
for b in re.split(r'\n(?=  Window #)',t):
    if ('ty=VOICE_INTERACTION ' in b or 'ty=VOICE_INTERACTION\n' in b) and 'com.materialchat' in b and re.search(r'isVisible=true|Surface: shown=true|mHasSurface=true',b):
        sys.exit(0)
sys.exit(1)
PY
    then seen=yes; break; fi
    sleep 1
  done
  sleep 3
  adb exec-out screencap -p > "$out/$1.png"
  say "[$1] OPENED=$seen after $(( $(date +%s) - t0 ))s via $how"
  sh_ dumpsys voiceinteraction > "$out/$1.vi-open.txt"
  sh_ cmd voiceinteraction hide >/dev/null; sh_ input keyevent KEYCODE_BACK >/dev/null; sleep 1
  sh_ input keyevent KEYCODE_HOME >/dev/null; sleep 1
}

install_update() { say "--- install -r $1: $(adb install -r "apks/$1.apk" 2>&1 | tail -1)"; }

adb root; sleep 3; adb wait-for-device
adb logcat -G 16M; adb logcat -c
( adb logcat -v threadtime > "$out/logcat.txt" ) & logpid=$!
sh_ settings put global window_animation_scale 1 >/dev/null
sh_ svc power stayon true >/dev/null
{ sh_ getprop ro.build.fingerprint; sh_ getprop ro.product.cpu.abilist; sh_ getprop ro.build.version.release; } | tee "$out/device.txt"
sh_ pm list packages | grep -Ei 'quicksearchbox|tts|assistant|\.as$|permissioncontroller' | tee "$out/packages.txt"
state 00-fresh

say "first install: $(adb install apks/2.51.0.apk 2>&1 | tail -1)"
sh_ pm grant $pkg android.permission.RECORD_AUDIO
sh_ pm grant $pkg android.permission.POST_NOTIFICATIONS
sh_ am start -W -n $pkg/.MainActivity; sleep 8
adb exec-out screencap -p > "$out/01-app.png"
sh_ input keyevent KEYCODE_HOME
sh_ cmd role add-role-holder android.app.role.ASSISTANT $pkg
sleep 5
state 02-selected
open_check 02-healthy
state 02-after

# A: a plain update, and every later moment the user could try.
install_update 2.51.1
state 10-a-now
open_check 10-a-now
sleep 30
state 11-a-30s
open_check 11-a-30s
open_check 12-a-cmd cmd
sh_ am start -W -n $pkg/.MainActivity >/dev/null; sleep 5; sh_ input keyevent KEYCODE_HOME; sleep 2
open_check 13-a-after-app
sh_ input keyevent KEYCODE_SLEEP; sleep 5; sh_ input keyevent KEYCODE_WAKEUP; sleep 1; sh_ wm dismiss-keyguard; sleep 2
open_check 14-a-after-lock
sh_ "kill -9 \$(pidof $pkg)"; sleep 5
state 15-a-killed
open_check 15-a-killed

# B: the update installed by a named installer while the app is on screen, like the in-app updater.
sh_ am start -W -n $pkg/.MainActivity >/dev/null; sleep 5
adb push apks/2.51.2.apk /data/local/tmp/u.apk >/dev/null
say "--- pm install -r -i packageinstaller 2.51.2: $(sh_ pm install -r -i com.google.android.packageinstaller /data/local/tmp/u.apk | tail -1)"
sleep 20
state 20-b-20s
open_check 20-b-20s

# C: the overlay itself is open while the update lands.
sh_ input keyevent KEYCODE_HOME; sleep 1; sh_ input keyevent KEYCODE_ASSIST; sleep 6
install_update 2.52.0
sleep 20
state 30-c-20s
open_check 30-c-20s
sh_ "dumpsys activity exit-info $pkg" > "$out/exit-info.txt"
sh_ dumpsys package $pkg > "$out/package.txt"
sleep 2; kill $logpid
grep -E 'PROBE|VoiceInteraction|RoleController|RoleService|Force stopping|Start proc .*materialchat|Killing .*materialchat|materialchat.*(died|crash|ANR)|Scheduling restart|AssistManager|Failure starting|frozen|FATAL' "$out/logcat.txt" > "$out/logcat-short.txt" || true
gzip -f "$out/logcat.txt"
exit 0
