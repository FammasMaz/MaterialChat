#!/usr/bin/env bash
# Paired rounds: is the assistant alive after updating to the old build, and to the fixed build?
set -uo pipefail
out="$1"; api="$2"; mode="$3"; mkdir -p "$out"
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
st='NONE' if not comp else 'NOT-OURS' if not ours else 'DEAD' if conns==0 else 'alive' if ms and ms.group(1)!='null' else 'starting'
print(st,'mBound=%s'%(mb.group(1) if mb else '?'),'record=%s conns=%d'%(app[:14],conns))
P
}

shots() { # name: press the assist key and keep three pictures
  sh_ input keyevent KEYCODE_HOME >/dev/null; sleep 2; sh_ input keyevent KEYCODE_ASSIST >/dev/null
  local n; for n in 1 2 3; do sleep 6; adb exec-out screencap -p > "$out/$1-$n.png"; done
  sh_ dumpsys voiceinteraction > "$out/$1.vi.txt"
  sh_ input keyevent KEYCODE_BACK >/dev/null; sleep 1; sh_ input keyevent KEYCODE_HOME >/dev/null; sleep 1
}
await_alive() { local i; for i in $(seq 1 15); do case "$(binding)" in alive*) return 0;; esac; sleep 2; done; return 1; }
reselect() { # what the user does by hand; also clears Android's retry counter
  sh_ cmd role add-role-holder android.app.role.ASSISTANT com.google.android.googlequicksearchbox >/dev/null; sleep 3
  sh_ cmd role add-role-holder android.app.role.ASSISTANT $pkg >/dev/null; await_alive || say "  reselect did not connect: $(binding)"
}
update() { sh_ pm install -r -i com.google.android.packageinstaller /data/local/tmp/$1.apk | tail -1; }
kill_binding() { sh_ am broadcast -a android.intent.action.PACKAGE_REMOVED -d package:$pkg --ei android.intent.extra.UID $uid --ez android.intent.extra.REPLACING true >/dev/null; sleep 3; }
component_state() { sh_ dumpsys package $pkg | grep -A3 -E 'disabledComponents|enabledComponents' | grep -E 'Components|VoiceInteractionService' | tr -s ' ' | tr '\n' ' '; }

adb root; sleep 3; adb wait-for-device
adb logcat -G 32M; adb logcat -c
( adb logcat -v threadtime > "$out/logcat.txt" ) & logpid=$!
sh_ svc power stayon true >/dev/null; sh_ settings put global package_verifier_enable 0
sh_ getprop ro.build.fingerprint | tee "$out/device.txt"
adb push apks/old.apk /data/local/tmp/old.apk >/dev/null; adb push apks/fixed.apk /data/local/tmp/fixed.apk >/dev/null
say "first install (old): $(adb install apks/old.apk 2>&1 | tail -1)"
sh_ pm grant $pkg android.permission.RECORD_AUDIO; sh_ pm grant $pkg android.permission.POST_NOTIFICATIONS
sh_ am start -W -n $pkg/.MainActivity >/dev/null; sleep 10; sh_ input keyevent KEYCODE_HOME
reselect; say "selected: $(binding)"; shots 00-healthy
uid=$(sh_ pm list packages -U $pkg | grep -oE 'uid:[0-9]+' | cut -d: -f2)

if [ "$mode" = busy ]; then
  adb shell 'for i in 1 2 3 4 5 6; do (while :; do :; done) & done; sleep 3000' >/dev/null 2>&1 & loadpid=$!
fi
rounds=6; [ "$api" = 37.2 ] && rounds=20
declare -A dead=([old]=0 [fixed]=0); shot_old=0; shot_fixed=0
for i in $(seq 1 $rounds); do
  for build in old fixed; do
    reselect
    [ $((i % 2)) = 0 ] && { sh_ am start -n $pkg/.MainActivity >/dev/null; sleep 3; }
    sh_ log -t PROBE "update-$build-$i" >/dev/null
    r=$(update $build); sleep 22; b=$(binding)
    case "$b" in alive*) ;; *) sleep 20; b=$(binding);; esac
    case "$b" in
      alive*) say "  #$i $build $r: alive";;
      *) dead[$build]=$((dead[$build]+1)); say "  #$i $build $r: BROKEN $b"
         [ $shot_old = 0 ] && [ $build = old ] && { shot_old=1; shots broken-old-$i; };;
    esac
  done
done
say "RESULT real updates: old broken ${dead[old]}/$rounds, fixed broken ${dead[fixed]}/$rounds"

# Fixed build only: a binding that is already dead, healed by the update event and by opening the app.
[ -n "${loadpid:-}" ] && { kill $loadpid; adb shell pkill -f 'while :' ; }
reselect; shots 90-fixed-healthy
if [ "$api" != 37.2 ]; then
  for i in 1 2 3; do
    kill_binding; a=$(binding)
    sh_ am broadcast -a android.intent.action.MY_PACKAGE_REPLACED -n $pkg/.assistant.service.AssistantRebindReceiver >/dev/null; sleep 14
    say "  forced dead #$i: ${a%% *} -> after the update event: $(binding)"
  done
  kill_binding; a=$(binding); sh_ am start -W -n $pkg/.MainActivity >/dev/null; sleep 14
  say "  forced dead: ${a%% *} -> after opening the app: $(binding)"; sh_ input keyevent KEYCODE_HOME
  shots 91-fixed-repaired
fi
say "component state: $(component_state) role=$(sh_ cmd role get-role-holders android.app.role.ASSISTANT)"
sleep 2; kill $logpid
grep -E 'PROBE   |VoiceInteraction(Manager|Service)|Force stopping com.materialchat|Start proc .*materialchat|assistant binding|FATAL|ANR in com.materialchat' "$out/logcat.txt" > "$out/logcat-short.txt" || true
say "repairs logged: $(grep -c 'assistant binding: Reconnected' "$out/logcat.txt"), already connected: $(grep -c 'assistant binding: AlreadyConnected' "$out/logcat.txt"), failed: $(grep -c 'assistant binding: StillDisconnected' "$out/logcat.txt"), crashes/ANRs of our app: $(grep -cE 'ANR in com.materialchat|FATAL EXCEPTION.*materialchat|Process: com.materialchat' "$out/logcat.txt")"
gzip -f "$out/logcat.txt"; rm -f "$out"/*.tmp
exit 0
