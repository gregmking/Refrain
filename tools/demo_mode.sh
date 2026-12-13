#!/usr/bin/env sh
# Android's System UI demo mode, for screenshots: a fixed 9:41 clock, full battery and signal,
# and no notification icons. Usage: tools/demo_mode.sh on | off
set -e
ADB="${ADB:-adb}"
demo() { "$ADB" shell am broadcast -a com.android.systemui.demo -e command "$@" > /dev/null; }

case "$1" in
  on)
    "$ADB" shell settings put global sysui_demo_allowed 1
    demo enter
    demo clock -e hhmm 0941
    demo battery -e level 100 -e plugged false -e powersave false
    demo network -e wifi show -e level 4 -e fully true
    demo network -e mobile show -e level 4 -e datatype none -e fully true
    demo notifications -e visible false
    demo status -e bluetooth hide -e volume hide -e alarm hide -e location hide -e zen hide -e mute hide -e speakerphone hide
    echo "Demo mode on"
    ;;
  off)
    demo exit
    "$ADB" shell settings put global sysui_demo_allowed 0
    echo "Demo mode off"
    ;;
  *)
    echo "Usage: $0 on | off" >&2
    exit 1
    ;;
esac
