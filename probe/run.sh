#!/usr/bin/env bash
# 1) What a dead main binding looks like to the user, and which repair revives it.
# 2) How often real updates leave the binding dead, idle and under load.
set -uo pipefail
out="$1"; mkdir -p "$out"
pkg=com.materialchat
svc=$pkg/.assistant.service.MaterialChatVoiceInteractionService
results="$out/results.txt"; : > "$results"
say() { echo "$(date +%T) $*" | tee -a "$results"; }
sh_() { adb shell "$@" 2>&1 | tr -d '\r'; }

binding() { # prints alive|starting|DEAD plus the raw facts
  sh_ dumpsys voiceinteraction > "$out/vi.tmp"; sh_ dumpsys activity services $pkg > "$out/sv.tmp"
  python3 - "$out/vi.tmp" "$out/sv.tmp" <<'P'
import re,sys
v=open(sys.argv[1],errors='replace').read(); s=open(sys.argv[2],errors='replace').read()
comp=re.search(r'mComponent=(\S+)',v); ms=re.search(r'mService=(\S+)',v); mb=re.search(r'mBound=(\S+)',v)
rec=[b for b in re.split(r'\n(?=  \* )',s) if b.lstrip().startswith('* ServiceRecord') and 'VoiceInteractionService}' in b.split('\n')[0].replace(' c:android','')]
app=re.search(r'\n\s+app=(\S+)',rec[0]).group(1) if rec else 'no-record'
conns=len(set(re.findall(r'ConnectionRecord\{(\w+)',rec[0]))) if rec else 0
ours=bool(comp and 'materialchat' in comp.group(1))
st='NOT-OURS' if not ours else 'DEAD' if conns==0 else 'alive' if ms and ms.group(1)!='null' else 'starting'
print(st,'mBound=%s'%(mb.group(1) if mb else '?'),'record=%s conns=%d'%(app[:14],conns))
P
}
caps() { sh_ dumpsys activity processes $pkg | grep -oE 'curProcState=[0-9]+|curCapability=\S+|setCapability=\S+' | sort -u | tr '\n' ' '; }

look() { # name trigger
  sh_ input keyevent KEYCODE_HOME >/dev/null; sleep 2
  sh_ log -t PROBE "open-$1" >/dev/null
  case "$2" in
    key) sh_ input keyevent KEYCODE_ASSIST >/dev/null;;
    power) sh_ input keyevent --longpress KEYCODE_POWER >/dev/null;;
    corner) sh_ input swipe 5 2395 420 1900 220 >/dev/null;;
  esac
  local n; for n in 1 2 3; do sleep 6; adb exec-out screencap -p > "$out/$1-$n.png"; done
  local win=no; sh_ dumpsys window windows | grep -q 'VoiceInteractionSession' && win=yes
  say "[$1/$2] session-window=$win binding=$(binding) | $(caps)"
  sh_ input keyevent KEYCODE_BACK >/dev/null; sleep 1; sh_ input keyevent KEYCODE_HOME >/dev/null; sleep 2
}

adb root; sleep 3; adb wait-for-device
adb logcat -G 32M; adb logcat -c
( adb logcat -v threadtime > "$out/logcat.txt" ) & logpid=$!
sh_ svc power stayon true >/dev/null; sh_ settings put global package_verifier_enable 0
sh_ getprop ro.build.fingerprint | tee "$out/device.txt"
say "first install: $(adb install apks/2.52.0.apk 2>&1 | tail -1)"
sh_ pm grant $pkg android.permission.RECORD_AUDIO; sh_ pm grant $pkg android.permission.POST_NOTIFICATIONS
sh_ am start -W -n $pkg/.MainActivity >/dev/null; sleep 10; sh_ input keyevent KEYCODE_HOME
sh_ cmd role add-role-holder android.app.role.ASSISTANT $pkg; sleep 6
sh_ settings put global power_button_long_press 5
say "selected: $(binding)"
look 00-warm key
look 01-healthy key
look 02-healthy power
look 03-healthy corner

# The same event the update sends, without the "added" that normally follows it.
uid=$(sh_ pm list packages -U $pkg | grep -oE 'uid:[0-9]+' | cut -d: -f2)
kill_binding() { sh_ am broadcast -a android.intent.action.PACKAGE_REMOVED -d package:$pkg --ei android.intent.extra.UID $uid --ez android.intent.extra.REPLACING true >/dev/null; sleep 5; }
kill_binding; say "forced: $(binding)"
if binding | grep -q DEAD; then
  look 10-dead key; look 11-dead key; look 12-dead power; look 13-dead corner
  say "after opening overlay: $(binding)"
  sh_ am start -W -n $pkg/.MainActivity >/dev/null; sleep 6; sh_ input keyevent KEYCODE_HOME; sleep 2
  say "after opening app: $(binding)"
  # Candidate repair A: today's disable+enable of the service. B: enable only.
  sh_ pm disable $svc >/dev/null; sh_ pm enable $svc >/dev/null; sleep 6
  say "repair A disable+enable: $(binding) role=$(sh_ cmd role get-role-holders android.app.role.ASSISTANT) vis=$(sh_ settings get secure voice_interaction_service)"
  look 20-repaired key
  kill_binding; say "forced again: $(binding)"
  sh_ pm default-state $svc >/dev/null; sleep 4; say "repair B1 default-state: $(binding)"
  kill_binding; sh_ pm enable $svc >/dev/null; sleep 4; say "repair B2 enable: $(binding)"
  kill_binding; sh_ pm enable $svc >/dev/null; sleep 4; say "repair B3 enable when already enabled: $(binding)"
  # The user's own workaround.
  sh_ cmd role add-role-holder android.app.role.ASSISTANT com.google.android.googlequicksearchbox; sleep 4
  sh_ cmd role add-role-holder android.app.role.ASSISTANT $pkg; sleep 6
  say "workaround google and back: $(binding)"
fi

adb push apks/2.52.0.apk /data/local/tmp/u.apk >/dev/null
loop() { # name count
  local dead=0 i b
  for i in $(seq 1 "$2"); do
    sh_ log -t PROBE "update-$1-$i" >/dev/null
    [ $((i % 3)) = 0 ] && { sh_ am start -n $pkg/.MainActivity >/dev/null; sleep 2; }
    r=$(sh_ pm install -r -i com.google.android.packageinstaller /data/local/tmp/u.apk | tail -1)
    sleep 12; b=$(binding)
    case "$b" in starting*) sleep 15; b=$(binding);; esac
    case "$b" in alive*) ;; *) dead=$((dead+1)); say "  $1 #$i $r -> $b"; adb exec-out screencap -p > "$out/$1-$i.png"
      sh_ cmd role remove-role-holder android.app.role.ASSISTANT $pkg; sleep 3; sh_ cmd role add-role-holder android.app.role.ASSISTANT $pkg; sleep 5;; esac
  done
  say "loop $1: $dead of $2 updates left the binding dead"
}
loop idle 15
sh_ "for i in 1 2 3 4 5 6 7 8; do (while :; do :; done) & done; sleep 420; kill 0" >/dev/null 2>&1 & loadpid=$!
sleep 3; loop busy 15
kill $loadpid 2>/dev/null
sh_ dumpsys package $pkg > "$out/package.txt"
sleep 2; kill $logpid
grep -E 'PROBE   |VoiceInteraction|Force stopping .*materialchat|Start proc .*materialchat|Killing .*materialchat|onBindingDied|onServiceStartListening|RecognitionService#|SpeechRecognitionManager|MaterialChatAssistant|AppOps.*materialchat|Speech recognition error' "$out/logcat.txt" > "$out/logcat-short.txt" || true
gzip -f "$out/logcat.txt"; rm -f "$out"/*.tmp
exit 0
