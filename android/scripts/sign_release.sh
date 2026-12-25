#!/usr/bin/env bash
# Signs the APK just built with the release key, for others to install.
#   android/scripts/sign_release.sh [output folder]
#
# The key is a file outside the project, $RR6_KEYSTORE or ~/nitrous-racing-six.keystore.
# The first run makes it. You choose its password; it is asked for each time and
# stored nowhere. KEEP A COPY OF THE FILE AND THE PASSWORD: Android only updates an
# app whose key is the same. Without it every player has to remove the app first,
# with all saves.
. "$(dirname "$0")/common.sh"
KEY=${RR6_KEYSTORE:-$HOME/nitrous-racing-six.keystore}
ALIAS=nitrous
APK=$WORK/build/apk/nitrous-racing-six.apk
DEST=${1:-$ROOT/dist}
ANDROID_HOME=${ANDROID_HOME:-$(brew --prefix 2>/dev/null || echo /opt/homebrew)/share/android-commandlinetools}
BT=${ANDROID_BUILD_TOOLS:-$ANDROID_HOME/build-tools/36.0.0}
[ -x "$BT/apksigner" ] || die "$BT/apksigner is missing. Set ANDROID_HOME."
[ -f "$APK" ] || die "Run android/scripts/build_apk.sh first."
if [ ! -f "$KEY" ]; then
    echo "Making the release key: $KEY"
    keytool -genkeypair -keystore "$KEY" -storetype PKCS12 -alias "$ALIAS" -keyalg RSA \
        -keysize 4096 -validity 18250 -dname "CN=Nitrous Racing Six"
    chmod 600 "$KEY"
fi
VERSION=$("$BT/aapt2" dump badging "$APK" | sed -n "s/^package:.* versionName='\([^']*\)'.*/\1/p")
mkdir -p "$DEST"
OUT=$DEST/NitrousRacingSix-$VERSION-android.apk
"$BT/apksigner" sign --ks "$KEY" --ks-key-alias "$ALIAS" --out "$OUT" "$APK"
rm -f "$OUT.idsig"
"$BT/apksigner" verify --print-certs "$OUT" | grep "SHA-256"
(cd "$DEST" && echo "$(sha256 "$OUT")  $(basename "$OUT")")
