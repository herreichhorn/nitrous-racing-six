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
MARK=
if [ "${RR6_NATIVE_GPU:-0}" = 1 ]; then  # see build_apk.sh: for your own devices only
    APK=$WORK/build/apk-private/nitrous-racing-six-PRIVATE.apk
    MARK=-PRIVATE
fi
DEST=${1:-$ROOT/dist}
ANDROID_HOME=${ANDROID_HOME:-$(brew --prefix 2>/dev/null || echo /opt/homebrew)/share/android-commandlinetools}
BT=${ANDROID_BUILD_TOOLS:-$ANDROID_HOME/build-tools/36.0.0}
[ -x "$BT/apksigner" ] || die "$BT/apksigner is missing. Set ANDROID_HOME."
[ -f "$APK" ] || die "Run android/scripts/build_apk.sh first."

# Asks for the password; what is typed does not show. Java's tools take plain ASCII only and say little about it.
ask() {
    printf '%s ' "$1"
    IFS= read -rs PASSWORD </dev/tty || die "No password was typed."
    echo
    # What some terminals add by themselves: marks around pasted text, and when their window comes to the front.
    local mark
    for mark in $'\e[200~' $'\e[201~' $'\e[I' $'\e[O'; do PASSWORD=${PASSWORD//"$mark"/}; done
}
problem() {
    local others
    others=$(printf '%s' "$PASSWORD" | LC_ALL=C tr -d '\040-\176' | wc -c)
    case $PASSWORD in
        *$'\e'*) echo "An arrow or function key got into it." ;;
        *) if [ "$others" -gt 0 ]; then
               echo "It has a character other than a-z, A-Z, 0-9 and simple signs like - . ! (perhaps an umlaut or a long dash)."
           elif [ ${#PASSWORD} -lt 6 ]; then
               echo "It is too short: ${#PASSWORD} characters. At least 6, better many more."
           fi ;;
    esac
}

if [ ! -f "$KEY" ]; then
    echo "Making the release key: $KEY"
    while :; do
        ask "Choose a password (what you type does not show):"
        wrong=$(problem)
        if [ -n "$wrong" ]; then echo "$wrong Try again."; continue; fi
        first=$PASSWORD
        ask "The same once more:"
        [ "$PASSWORD" = "$first" ] && break
        echo "The two were different. Try again."
    done
    # Through a pipe, so that the password is never on a command line.
    printf '%s\n%s\n' "$PASSWORD" "$PASSWORD" | keytool -genkeypair -keystore "$KEY" -storetype PKCS12 \
        -alias "$ALIAS" -keyalg RSA -keysize 4096 -validity 18250 -dname "CN=Nitrous Racing Six" 2>&1 |
        { grep -iE "error|fehler|exception" || true; } || true
    [ -f "$KEY" ] || die "The key was not made."
    chmod 600 "$KEY"
    echo "The key is made. Keep a copy of the file and the password."
else
    ask "Password of $KEY:"
    while [ -z "$PASSWORD" ]; do  # a stray Enter, for example from a terminal that starts the command by itself
        ask "Nothing arrived. The password again:"
    done
fi
VERSION=$("$BT/aapt2" dump badging "$APK" | sed -n "s/^package:.* versionName='\([^']*\)'.*/\1/p")
mkdir -p "$DEST"
OUT=$DEST/NitrousRacingSix-$VERSION$MARK-android.apk
said=$(printf '%s\n' "$PASSWORD" | "$BT/apksigner" sign --ks "$KEY" --ks-pass stdin --ks-key-alias "$ALIAS" \
    --out "$OUT" "$APK" 2>&1) || { echo "$said" | grep -m1 -i exception; die "Not signed. Was the password right?"; }
rm -f "$OUT.idsig"
"$BT/apksigner" verify --print-certs "$OUT" | grep "SHA-256"
(cd "$DEST" && echo "$(sha256 "$OUT")  $(basename "$OUT")")
