#!/usr/bin/env bash
# Build a debug-signed assessment APK only after the unit tests succeed.
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"

./gradlew :app:testDebugUnitTest :app:assembleDebug

SOURCE="$ROOT/app/build/outputs/apk/debug/app-debug.apk"
DEST="$ROOT/dist/PaperTrade.apk"
if [[ ! -s "$SOURCE" ]]; then
    printf 'Expected APK was not found: %s\n' "$SOURCE" >&2
    exit 1
fi

mkdir -p "$ROOT/dist"
TEMP_APK="$(mktemp "$ROOT/dist/.PaperTrade.XXXXXX")"
trap 'rm -f "$TEMP_APK"' EXIT
cp "$SOURCE" "$TEMP_APK"
if ! command -v unzip >/dev/null 2>&1; then
    printf 'unzip is required to validate the generated APK.\n' >&2
    exit 1
fi
unzip -tq "$TEMP_APK" >/dev/null
# A ZIP alone is not enough: require the Android manifest and primary DEX.
unzip -p "$TEMP_APK" AndroidManifest.xml >/dev/null
unzip -p "$TEMP_APK" classes.dex >/dev/null
mv -f "$TEMP_APK" "$DEST"

printf '\nAssessment APK: %s\n' "$DEST"
ls -lh "$DEST"
if command -v shasum >/dev/null 2>&1; then
    shasum -a 256 "$DEST"
elif command -v sha256sum >/dev/null 2>&1; then
    sha256sum "$DEST"
fi
printf '\nInstall on a fresh device or emulator and verify before committing the APK.\n'
