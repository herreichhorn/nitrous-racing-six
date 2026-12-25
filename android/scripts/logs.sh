#!/usr/bin/env bash
# Fetches the logs from the device into work/logs.
. "$(dirname "$0")/common.sh"
ADB=$(command -v adb || echo "${ANDROID_HOME:-$HOME/Library/Android/sdk}/platform-tools/adb")
DEST=$WORK/logs/$(date +%Y%m%d-%H%M%S)
mkdir -p "$DEST"
"$ADB" shell getprop ro.product.model > "$DEST/device.txt"
"$ADB" shell getprop ro.build.version.release >> "$DEST/device.txt"
"$ADB" logcat -d -v time RR6:V SDL:V ReXGlue:V DEBUG:V AndroidRuntime:E '*:F' > "$DEST/logcat.txt"
"$ADB" pull /sdcard/Android/data/com.rr6.recomp/files/home/rr6_recomp/logs "$DEST/" ||
    echo "No log on the device yet."
echo "$DEST"
