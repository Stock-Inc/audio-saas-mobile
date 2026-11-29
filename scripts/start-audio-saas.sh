#!/bin/sh
# Optional overrides. Blank means automatic discovery.
EMULATOR_PATH=""
ADB_PATH=""
SDK_ROOT=""
AVD_NAME=""
DEVICE_SERIAL=""
PACKAGE_NAME=""
APK_ASSET=""
REPOSITORY=""
GITHUB_TOKEN_OVERRIDE=""

set -eu
BOOT_TIMEOUT_SECONDS=300

fail() { printf '%s\n' "Error: $*" >&2; exit 1; }
version_compare() {
    # Stable release tags only. Refuse unknown versions instead of guessing.
    printf '%s\n%s\n' "$1" "$2" | awk '
        { sub(/^v/, ""); if ($0 !~ /^[0-9]+\.[0-9]+\.[0-9]+$/) exit 2 }
        NR == 1 { split($0, a, ".") }
        NR == 2 {
            split($0, b, ".")
            for (i = 1; i <= 3; i++) {
                if (a[i]+0 > b[i]+0) { print 1; exit }
                if (a[i]+0 < b[i]+0) { print -1; exit }
            }
            print 0
        }'
}
read_app_version() {
    printf '%s\n' "$1" | tr -d '\r' | awk '
        /^[[:space:]]*versionName=/ {
            sub(/^[[:space:]]*versionName=/, "")
            if ($0 == "" || $0 == "null") exit 1
            print; found=1; exit
        }
        END { if (!found) exit 1 }'
}
if [ "$#" -gt 1 ]; then fail "Usage: sh $0 [--check|--self-test]"; fi
mode=""
if [ "$#" -eq 1 ]; then mode="$1"; fi
case "$mode" in
    --self-test)
        [ "$(version_compare v0.0.2 0.0.1)" = 1 ] || fail "Version test failed"
        [ "$(version_compare v0.0.2 0.0.2)" = 0 ] || fail "Version test failed"
        [ "$(version_compare v0.0.2 0.0.3)" = -1 ] || fail "Version test failed"
        [ "$(version_compare 1.10.0 1.9.9)" = 1 ] || fail "Version test failed"
        if version_compare bad 0.0.1 >/dev/null; then fail "Invalid version accepted"; fi
        sample=$(printf 'Packages:\r\n    versionName=0.0.2\r\nUser 0: installed=true\r\n')
        [ "$(read_app_version "$sample")" = 0.0.2 ] || fail "Version parsing test failed"
        if read_app_version "Package query not ready" >/dev/null; then fail "Unreadable version accepted"; fi
        printf '%s\n' "Version and installed-package self-tests passed."
        exit 0 ;;
    ""|--check) ;;
    *) fail "Usage: sh $0 [--check|--self-test]" ;;
esac

[ -n "$PACKAGE_NAME" ] || PACKAGE_NAME="dev.alnoer.audiosaas"
[ -n "$APK_ASSET" ] || APK_ASSET="app-release.apk"
[ -n "$REPOSITORY" ] || REPOSITORY="Stock-Inc/audio-saas-mobile"
case "$PACKAGE_NAME" in ""|*[!a-zA-Z0-9_.]*) fail "Invalid package name" ;; esac
for tool in curl jq awk; do command -v "$tool" >/dev/null 2>&1 || fail "Install required tool: $tool"; done
[ -n "$GITHUB_TOKEN_OVERRIDE" ] || GITHUB_TOKEN_OVERRIDE=$(printenv GITHUB_TOKEN || true)
[ -n "$(printenv TMPDIR || true)" ] || TMPDIR=/tmp
script_dir=$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)
properties_sdk=""
if [ -f "$script_dir/../local.properties" ]; then
    properties_sdk=$(sed -n 's/^sdk\.dir=//p' "$script_dir/../local.properties" | sed 's/\\:/:/g;s/\\\\/\\/g;s/\\ / /g' | head -n 1)
fi

normalize_path() {
    if command -v cygpath >/dev/null 2>&1; then cygpath -u "$1"; else printf '%s\n' "$1"; fi
}
find_tool() {
    explicit="$1"; name="$2"; relative="$3"
    if [ -n "$explicit" ]; then
        explicit=$(normalize_path "$explicit")
        [ -x "$explicit" ] || fail "Tool does not exist or is not executable: $explicit"
        printf '%s\n' "$explicit"; return
    fi
    for root in "$SDK_ROOT" "$(printenv ANDROID_SDK_ROOT || true)" "$(printenv ANDROID_HOME || true)" \
        "$properties_sdk" "$HOME/Android/Sdk" "$HOME/Library/Android/sdk" "$(printenv LOCALAPPDATA || true)/Android/Sdk"; do
        [ -n "$root" ] || continue
        root=$(normalize_path "$root")
        for candidate in "$root/$relative/$name" "$root/$relative/$name.exe"; do
            if [ -x "$candidate" ]; then printf '%s\n' "$candidate"; return; fi
        done
    done
    command -v "$name" 2>/dev/null || command -v "$name.exe" 2>/dev/null ||
        fail "Cannot find $name. Set its path above or install it with Android Studio SDK Manager."
}
EMULATOR_PATH=$(find_tool "$EMULATOR_PATH" emulator emulator)
ADB_PATH=$(find_tool "$ADB_PATH" adb platform-tools)
temporary=$(mktemp -d "$TMPDIR/audiosaas.XXXXXX")
trap 'rm -rf "$temporary"' EXIT
trap 'exit 130' INT
trap 'exit 143' TERM

fetch_release() {
    if [ -n "$GITHUB_TOKEN_OVERRIDE" ]; then
        curl --fail --silent --show-error --location --connect-timeout 15 --max-time 30 \
            -H "Accept: application/vnd.github+json" -H "User-Agent: AudioSaaS-Launcher" \
            -H "Authorization: Bearer $GITHUB_TOKEN_OVERRIDE" \
            "https://api.github.com/repos/$REPOSITORY/releases/latest" -o "$temporary/release.json"
    else
        curl --fail --silent --show-error --location --connect-timeout 15 --max-time 30 \
            -H "Accept: application/vnd.github+json" -H "User-Agent: AudioSaaS-Launcher" \
            "https://api.github.com/repos/$REPOSITORY/releases/latest" -o "$temporary/release.json"
    fi
    latest=$(jq -er '.tag_name' "$temporary/release.json")
    version_compare "$latest" 0.0.0 >/dev/null || fail "Unsupported release tag: $latest"
    asset_count=$(jq --arg name "$APK_ASSET" '[.assets[] | select(.name == $name)] | length' "$temporary/release.json")
    [ "$asset_count" = 1 ] || fail "Release must contain exactly one $APK_ASSET"
    url=$(jq -er --arg name "$APK_ASSET" '.assets[] | select(.name == $name) | .browser_download_url' "$temporary/release.json")
    digest=$(jq -r --arg name "$APK_ASSET" '.assets[] | select(.name == $name) | .digest // empty' "$temporary/release.json")
}
if [ "$mode" = --check ]; then
    fetch_release
    printf 'emulator: %s\nadb: %s\npackage: %s; latest: %s\n' "$EMULATOR_PATH" "$ADB_PATH" "$PACKAGE_NAME" "$latest"
    printf '%s\n' "Configuration and GitHub release checked; no emulator or app changed."
    exit 0
fi

launch_lock="$TMPDIR/audiosaas-launcher-$(id -u).lock"
mkdir "$launch_lock" 2>/dev/null || fail "Another launcher is running. If it was force-closed, remove the stale lock directory: $launch_lock"
trap 'rm -rf "$temporary"; rmdir "$launch_lock" 2>/dev/null || true' EXIT
"$ADB_PATH" start-server
serials=$("$ADB_PATH" devices | tr -d '\r' | awk '$1 ~ /^emulator-[0-9]+$/ && ($2 == "device" || $2 == "offline") { print $1 }')
if [ -n "$DEVICE_SERIAL" ]; then
    printf '%s\n' "$DEVICE_SERIAL" | awk '/^emulator-[0-9]+$/ { ok=1 } END { exit !ok }' ||
        fail "DEVICE_SERIAL must name an emulator, not a physical device"
elif [ -n "$AVD_NAME" ]; then
    for serial in $serials; do
        name=$("$ADB_PATH" -s "$serial" emu avd name 2>/dev/null | tr -d '\r' | head -n 1) || name=""
        if [ "$name" = "$AVD_NAME" ]; then DEVICE_SERIAL="$serial"; break; fi
    done
else
    count=$(printf '%s\n' "$serials" | awk 'NF { n++ } END { print n+0 }')
    [ "$count" -le 1 ] || fail "Multiple emulators are running. Set DEVICE_SERIAL or AVD_NAME."
    DEVICE_SERIAL="$serials"
fi
emulator_pid=""
if [ -z "$DEVICE_SERIAL" ] || ! printf '%s\n' "$serials" | grep -qx "$DEVICE_SERIAL"; then
    if [ -n "$serials" ] || ps -A -o comm= | awk '$1 ~ /(^|\/)(emulator|qemu-system[^/]*)$/ { found=1 } END { exit !found }'; then
        fail "An emulator is already running or starting but cannot be identified. Wait for it or close it normally; no second instance was started."
    fi
    avds=$("$EMULATOR_PATH" -list-avds | tr -d '\r' | sort)
    [ -n "$AVD_NAME" ] || AVD_NAME=$(printf '%s\n' "$avds" | awk 'NF { print; exit }')
    [ -n "$AVD_NAME" ] || fail "No AVD exists. Create one in Android Studio Device Manager."
    case "$AVD_NAME" in *[!a-zA-Z0-9_.-]*) fail "Unsupported AVD name" ;; esac
    printf '%s\n' "$avds" | grep -Fxq "$AVD_NAME" || fail "AVD not found: $AVD_NAME"
    if [ -z "$DEVICE_SERIAL" ]; then
        port=5554
        while printf '%s\n' "$serials" | grep -qx "emulator-$port"; do port=$((port + 2)); done
        DEVICE_SERIAL="emulator-$port"
    fi
    port=$(printf '%s' "$DEVICE_SERIAL" | sed 's/^emulator-//')
    [ "$port" -ge 5554 ] && [ "$port" -le 5682 ] && [ "$((port % 2))" -eq 0 ] || fail "Choose an even port between 5554 and 5682"
    emulator_log=$(mktemp "$TMPDIR/audiosaas-emulator.XXXXXX")
    printf 'Starting %s (%s); emulator log: %s\n' "$AVD_NAME" "$DEVICE_SERIAL" "$emulator_log"
    nohup "$EMULATOR_PATH" -avd "$AVD_NAME" -port "$port" -no-snapshot >"$emulator_log" 2>&1 </dev/null &
    emulator_pid=$!
fi
deadline=$(($(date +%s) + BOOT_TIMEOUT_SECONDS))
printf '%s\n' "Checking GitHub while the emulator starts..."
fetch_release
while [ "$("$ADB_PATH" -s "$DEVICE_SERIAL" shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" != 1 ] ||
    ! "$ADB_PATH" -s "$DEVICE_SERIAL" shell pm path android 2>/dev/null | grep -q 'package:'; do
    [ "$(date +%s)" -lt "$deadline" ] || fail "Timed out waiting for Package Manager on $DEVICE_SERIAL"
    if [ -n "$emulator_pid" ]; then kill -0 "$emulator_pid" 2>/dev/null || fail "Emulator exited; inspect $emulator_log"; fi
    sleep 2
done
printf 'Device: %s; package: %s\n' "$DEVICE_SERIAL" "$PACKAGE_NAME"
package_list=$("$ADB_PATH" -s "$DEVICE_SERIAL" shell pm list packages --user 0) || fail "Cannot query installed packages"
printf '%s\n' "$package_list" | tr -d '\r' | grep -Fxq 'package:android' || fail "Package Manager did not return a valid package list"
installed=""
if printf '%s\n' "$package_list" | tr -d '\r' | grep -Fxq "package:$PACKAGE_NAME"; then
    package_dump=$("$ADB_PATH" -s "$DEVICE_SERIAL" shell dumpsys package "$PACKAGE_NAME") || fail "Cannot read installed package"
    installed=$(read_app_version "$package_dump") || fail "Package is installed but its version is unreadable; refusing to reinstall blindly"
elif [ "$PACKAGE_NAME" = dev.alnoer.audiosaas ] &&
    printf '%s\n' "$package_list" | tr -d '\r' | grep -Fxq 'package:dev.alnoer.audiosaas.debug'; then
    printf '%s\n' "The Android Studio debug app is installed, but the GitHub release package is not."
fi
update=yes
if [ -n "$installed" ]; then
    comparison=$(version_compare "$latest" "$installed") || fail "Unsupported installed version: $installed"
    if [ "$comparison" -le 0 ]; then update=no; fi
fi
printf 'Installed: %s; GitHub: %s\n' "$installed" "$latest"
if [ "$update" = yes ]; then
    case "$url" in "https://github.com/$REPOSITORY/releases/download/"*) ;; *) fail "Unexpected APK download URL" ;; esac
    # Do not forward the API token to asset redirects.
    curl --fail --location --show-error --connect-timeout 15 --max-time 180 "$url" -o "$temporary/app-release.apk"
    case "$digest" in
        sha256:*)
            expected=$(printf '%s' "$digest" | cut -d: -f2)
            if command -v sha256sum >/dev/null 2>&1; then
                actual=$(sha256sum "$temporary/app-release.apk" | awk '{print $1}')
            elif command -v shasum >/dev/null 2>&1; then
                actual=$(shasum -a 256 "$temporary/app-release.apk" | awk '{print $1}')
            else fail "Install sha256sum or shasum to verify the APK"; fi
            [ "$expected" = "$actual" ] || fail "APK checksum does not match GitHub" ;;
    esac
fi
while [ "$("$ADB_PATH" -s "$DEVICE_SERIAL" shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" != 1 ]; do
    [ "$(date +%s)" -lt "$deadline" ] || fail "Timed out waiting for Android boot on $DEVICE_SERIAL"
    sleep 2
done
if [ "$update" = yes ]; then
    # No downgrade flag or uninstall: preserve data on version/signature conflicts.
    "$ADB_PATH" -s "$DEVICE_SERIAL" install -r "$temporary/app-release.apk"
fi
for port in 9090 8081; do "$ADB_PATH" -s "$DEVICE_SERIAL" reverse "tcp:$port" "tcp:$port"; done
component=$("$ADB_PATH" -s "$DEVICE_SERIAL" shell cmd package resolve-activity --brief \
    -a android.intent.action.MAIN -c android.intent.category.LAUNCHER "$PACKAGE_NAME" |
    tr -d '\r' | awk '/^[a-zA-Z0-9_.]+\/[a-zA-Z0-9_.$]+$/ { result=$0 } END { print result }')
[ -n "$component" ] || fail "No launcher activity found for $PACKAGE_NAME"
"$ADB_PATH" -s "$DEVICE_SERIAL" shell am start -W -n "$component"
printf 'Audio SaaS is running on %s; ports 9090 and 8081 are reversed.\n' "$DEVICE_SERIAL"
