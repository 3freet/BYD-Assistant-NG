#!/usr/bin/env bash
# Runs on the emulator: installs the debug build, turns on the accessibility service, checks the floating mic overlay, and taps it.
# The emulator runner runs each line of its own script separately, so the steps live in this file instead.
set -u
mkdir -p artifacts
APK=under-test.apk
PKG=com.bydassistantng.dev
SVC=$PKG/com.bydassistantng.service.WheelKeyService

echo "=== install ==="
adb install -r "$APK"
adb shell pm grant $PKG android.permission.RECORD_AUDIO || true
adb shell settings put secure enabled_accessibility_services "$SVC"
adb shell settings put secure accessibility_enabled 1
adb shell monkey -p $PKG -c android.intent.category.LAUNCHER 1 || true
sleep 8
adb shell input keyevent KEYCODE_HOME
sleep 4

echo "=== service running? ==="
adb shell dumpsys activity services $PKG | grep -i "WheelKeyService" | head -3 || true

echo "=== windows (before tap) ==="
adb shell dumpsys window windows > artifacts/windows-before.txt
grep -i "bydassistant\|ACCESSIBILITY_OVERLAY" artifacts/windows-before.txt | head -20 || echo "none found"
adb exec-out screencap -p > artifacts/home-before-tap.png

D=$(adb shell wm density | grep -o '[0-9]*' | tail -n1)
X=$((48 * D / 160))
Y=$((98 * D / 160))
echo "=== tap at $X,$Y (density $D) ==="
adb shell input tap $X $Y
sleep 4
adb exec-out screencap -p > artifacts/after-tap.png
echo "=== overlay windows (after tap) ==="
adb shell dumpsys window windows > artifacts/windows-after.txt
grep -i "type=2032\|bydassistant" artifacts/windows-after.txt | head -20 || echo "no overlay window found"

adb logcat -d > artifacts/logcat.txt || true
echo "=== relevant log lines ==="
grep -i "FloatingMic\|floating\|WheelKeyService\|AndroidRuntime\|FATAL\|bydassistant" artifacts/logcat.txt | tail -60 || echo "no matching lines"
exit 0
