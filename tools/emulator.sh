#!/bin/bash
# Starts an Android 11 emulator that works without hardware acceleration, and makes it calm enough to test on.
# Takes about 4 minutes. Usage: tools/emulator.sh [folder for the virtual phone]
# Afterwards: tools/walk_pages.py, or the device tests (docs/HANDOFF.md, section 3).
set -e
SDK=${ANDROID_HOME:-/opt/android-sdk}
export ANDROID_AVD_HOME=${1:-/tmp/focus-avd} ANDROID_I_WANT_MY_TCG=yes
IMAGE="system-images;android-30;aosp_atd;x86_64"
ADB="$SDK/platform-tools/adb"
mkdir -p "$ANDROID_AVD_HOME"
if [ ! -d "$SDK/emulator" ] || [ ! -d "$SDK/system-images/android-30/aosp_atd/x86_64" ]; then
  yes | "$SDK/cmdline-tools/latest/bin/sdkmanager" "emulator" "$IMAGE" >/dev/null
fi
if [ ! -d "$ANDROID_AVD_HOME/focus.avd" ]; then
  echo no | "$SDK/cmdline-tools/latest/bin/avdmanager" create avd -n focus -k "$IMAGE" -p "$ANDROID_AVD_HOME/focus.avd" >/dev/null
  printf 'hw.lcd.width=720\nhw.lcd.height=1520\nhw.lcd.density=300\nhw.ramSize=2560\ndisk.dataPartition.size=4096M\n' >> "$ANDROID_AVD_HOME/focus.avd/config.ini"
fi
(unset HTTP_PROXY HTTPS_PROXY http_proxy https_proxy
 nohup nice -n 5 "$SDK/emulator/emulator" -avd focus -no-window -no-audio -accel off -gpu swiftshader_indirect -no-boot-anim -memory 2560 -cores 4 -no-snapshot -no-metrics > "$ANDROID_AVD_HOME/emulator.log" 2>&1 &)
# While it starts, a slow part of Android must get a dialog, not be ended: ended parts start again and again.
until [ "$(timeout 15 "$ADB" shell 'settings put secure anr_show_background 1 && settings get secure anr_show_background' 2>/dev/null | tr -d '\r')" = 1 ]; do sleep 3; done
"$ADB" shell 'settings put global bluetooth_on 0; settings put global window_animation_scale 0; settings put global transition_animation_scale 0' || true
until timeout 15 "$ADB" shell 'pm path android; dumpsys window | grep -m1 mCurrentFocus' 2>/dev/null | tr '\r\n' '  ' | grep -q 'package:.*mCurrentFocus'; do sleep 5; done
# From here on such a dialog would only cover the app.
"$ADB" shell 'settings put secure anr_show_background 0'
"$ADB" root >/dev/null 2>&1 || true
sleep 3; "$ADB" wait-for-device
# This image is made for tests and draws nothing until told to: every picture would be black.
"$ADB" shell 'setprop debug.hwui.drawing_enabled 1' || true
echo "The emulator is ready."
