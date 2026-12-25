#!/usr/bin/env bash
# Tests exporting and importing saves on this computer.
. "$(dirname "$0")/common.sh"
OUT=$(mktemp -d)
trap 'rm -rf "$OUT"' EXIT
APP=$ROOT/android/app/src/main/java/com/rr6/recomp
javac --release 17 -encoding UTF-8 -d "$OUT" "$APP/SaveDataManager.java" "$APP/XdvdfsExtractor.java" \
    "$ROOT/android/tests/SaveDataManagerTest.java"
java -cp "$OUT" com.rr6.recomp.SaveDataManagerTest
