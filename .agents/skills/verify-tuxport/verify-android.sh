#!/usr/bin/env bash
set -euo pipefail

readonly PACKAGE=io.github.sajadxdp0.tuxport
HOST_ARCH=$(uname -m)
case "$HOST_ARCH" in
    x86_64)
        IMAGE='system-images;android-36;google_apis;x86_64'
        EXPECTED_ABI=x86_64
        NEEDS_ARM_TRANSLATION=1
        ;;
    aarch64|arm64)
        IMAGE='system-images;android-36;google_apis;arm64-v8a'
        EXPECTED_ABI=arm64-v8a
        NEEDS_ARM_TRANSLATION=0
        ;;
    *) printf 'verify-android: unsupported host architecture: %s\n' "$HOST_ARCH" >&2; exit 1 ;;
esac
ROOT=$(cd "$(dirname "$0")/../../.." && pwd)
SDK=${ANDROID_SDK_ROOT:-${ANDROID_HOME:-$HOME/Android/Sdk}}
AVD=${TUXPORT_VERIFY_AVD:-tuxport-verify-$(id -u)}
PORT=${TUXPORT_VERIFY_PORT:-5560}
SERIAL="emulator-$PORT"
AVD_HOME=${ANDROID_AVD_HOME:-$HOME/.android/avd}
STATE=${TMPDIR:-/tmp}/tuxport-verify-state-$(id -u)
EVIDENCE=${TUXPORT_VERIFY_EVIDENCE:-}
ADB="$SDK/platform-tools/adb"
AVDMANAGER="$SDK/cmdline-tools/latest/bin/avdmanager"
SDKMANAGER="$SDK/cmdline-tools/latest/bin/sdkmanager"
EMULATOR="$SDK/emulator/emulator"

fail() { printf 'verify-android: %s\n' "$*" >&2; exit 1; }

if [[ -z "$EVIDENCE" && -f "$STATE/evidence-dir" ]]; then
    EVIDENCE=$(<"$STATE/evidence-dir")
fi
if [[ -z "$EVIDENCE" ]]; then
    EVIDENCE="${TMPDIR:-/tmp}/tuxport-verify-$(date +%Y%m%d-%H%M%S)-$(id -u)"
fi

require_owned() {
    [[ -f "$STATE/owned-avd" ]] || fail 'no helper-owned AVD; run setup first'
    [[ $(<"$STATE/owned-avd") == "$AVD" ]] || fail "ownership marker does not match $AVD"
}

capture() {
    local name=${1:-}
    [[ "$name" =~ ^[A-Za-z0-9._-]+$ ]] || fail 'capture name must contain only letters, digits, dot, underscore, or hyphen'
    mkdir -p "$EVIDENCE"
    "$ADB" -s "$SERIAL" exec-out screencap -p >"$EVIDENCE/$name.png"
    "$ADB" -s "$SERIAL" shell uiautomator dump /sdcard/tuxport-window.xml \
        >"$EVIDENCE/$name-uiautomator.txt" 2>&1 || true
    "$ADB" -s "$SERIAL" pull /sdcard/tuxport-window.xml "$EVIDENCE/$name-window.xml" \
        >>"$EVIDENCE/$name-uiautomator.txt" 2>&1 || true
    "$ADB" -s "$SERIAL" logcat -d -t 2500 -v threadtime >"$EVIDENCE/$name-logcat.txt"
    printf 'Captured %s under %s\n' "$name" "$EVIDENCE"
}

setup() {
    [[ -x "$SDKMANAGER" && -x "$AVDMANAGER" ]] || fail "Android command-line tools not found under $SDK"
    [[ -x "$EMULATOR" && -x "$ADB" ]] || fail "Android emulator/platform tools not found under $SDK"
    [[ ! -e "$STATE" ]] || fail "state directory exists at $STATE; run cleanup only if its ownership marker is yours"
    [[ ! -e "$AVD_HOME/$AVD.avd" && ! -e "$AVD_HOME/$AVD.ini" ]] || fail "AVD $AVD already exists; refusing to reuse or wipe it"
    mkdir -m 700 -p "$STATE"
    mkdir -p "$EVIDENCE"
    printf '%s\n' "$EVIDENCE" >"$STATE/evidence-dir"
    printf '%s\n' "$AVD" >"$STATE/owned-avd"
    "$SDKMANAGER" "$IMAGE"
    if ! printf 'no\n' | "$AVDMANAGER" create avd --name "$AVD" --package "$IMAGE" --abi "$EXPECTED_ABI" --device pixel_6; then
        "$AVDMANAGER" delete avd --name "$AVD" >/dev/null 2>&1 || true
        rm -rf "$STATE"
        fail "could not create AVD $AVD"
    fi
    printf '%s\n' "$AVD" >"$STATE/owned-avd"
    printf 'Created isolated AVD %s. Evidence: %s\n' "$AVD" "$EVIDENCE"
}

start() {
    require_owned
    [[ ! -f "$STATE/emulator.pid" ]] || fail 'an emulator PID is already recorded; run doctor or cleanup'
    if "$ADB" -s "$SERIAL" get-state >/dev/null 2>&1; then
        fail "$SERIAL is already connected; refusing to take over an existing emulator"
    fi
    mkdir -p "$EVIDENCE"
    "$EMULATOR" -avd "$AVD" -port "$PORT" -wipe-data -no-snapshot -no-window -no-audio \
        -no-boot-anim >"$EVIDENCE/emulator.log" 2>&1 </dev/null &
    local pid=$!
    disown "$pid" 2>/dev/null || true
    printf '%s\n' "$pid" >"$STATE/emulator.pid"
    timeout 60 "$ADB" -s "$SERIAL" wait-for-device
    local deadline=$((SECONDS + 300))
    while [[ $("$ADB" -s "$SERIAL" shell getprop sys.boot_completed 2>/dev/null | tr -d '\r') != 1 ]]; do
        if (( SECONDS >= deadline )); then
            fail "Android did not finish booting; see $EVIDENCE/emulator.log"
        fi
        sleep 2
    done
    printf 'Booted %s on %s. Evidence: %s\n' "$AVD" "$SERIAL" "$EVIDENCE"
}

install_app() {
    require_owned
    ANDROID_SERIAL="$SERIAL" "$ROOT/android/gradlew" -p "$ROOT/android" installDebug --console=plain
}

launch_app() {
    require_owned
    "$ADB" -s "$SERIAL" shell am force-stop "$PACKAGE"
    "$ADB" -s "$SERIAL" shell monkey -p "$PACKAGE" -c android.intent.category.LAUNCHER 1
    local deadline=$((SECONDS + 60))
    local resumed
    while :; do
        resumed=$("$ADB" -s "$SERIAL" shell dumpsys activity activities 2>/dev/null | sed -n '/topResumedActivity=/p' | tr -d '\r')
        [[ "$resumed" =~ topResumedActivity=.*io\.github\.sajadxdp0\.tuxport/\.MainActivity([[:space:]]|$) ]] && break
        if (( SECONDS >= deadline )); then fail 'MainActivity did not become top-resumed'; fi
        sleep 1
    done
    printf 'Launched %s. Wait for the Alpine prompt before the smoke action.\n' "$PACKAGE"
}

doctor() {
    require_owned
    [[ $("$ADB" -s "$SERIAL" get-state 2>/dev/null || true) == device ]] || fail "$SERIAL is not ready"
    local avd abi api package_path version pid resumed bridge
    avd=$("$ADB" -s "$SERIAL" shell getprop ro.boot.qemu.avd_name | tr -d '\r')
    abi=$("$ADB" -s "$SERIAL" shell getprop ro.product.cpu.abi | tr -d '\r')
    api=$("$ADB" -s "$SERIAL" shell getprop ro.build.version.sdk | tr -d '\r')
    [[ "$avd" == "$AVD" ]] || fail "connected AVD is $avd, expected $AVD"
    [[ "$abi" == "$EXPECTED_ABI" ]] || fail "device ABI is $abi, expected $EXPECTED_ABI"
    [[ "$api" == 36 ]] || fail "Android API is $api, expected 36"
    if [[ "$NEEDS_ARM_TRANSLATION" == 1 ]]; then
        bridge=$("$ADB" -s "$SERIAL" shell getprop ro.dalvik.vm.native.bridge | tr -d '\r')
        [[ -n "$bridge" && "$bridge" != 0 ]] || fail 'x86_64 AVD does not advertise an ARM native bridge'
    fi
    package_path=$("$ADB" -s "$SERIAL" shell pm path "$PACKAGE" | tr -d '\r')
    [[ "$package_path" == package:* ]] || fail 'Tuxport is not installed'
    version=$("$ADB" -s "$SERIAL" shell dumpsys package "$PACKAGE" | sed -n 's/.*versionName=//p' | sed -n '1p' | tr -d '\r')
    pid=$("$ADB" -s "$SERIAL" shell pidof "$PACKAGE" | tr -d '\r')
    [[ -n "$pid" ]] || fail 'Tuxport process is not running'
    resumed=$("$ADB" -s "$SERIAL" shell dumpsys activity activities 2>/dev/null | sed -n '/topResumedActivity=/p' | tr -d '\r')
    [[ "$resumed" =~ topResumedActivity=.*io\.github\.sajadxdp0\.tuxport/ ]] || fail "No Tuxport activity is top-resumed: ${resumed:-unknown}"
    printf 'AVD=%s\nAPI=%s\nABI=%s\nPACKAGE=%s\nVERSION=%s\nPID=%s\n' \
        "$avd" "$api" "$abi" "$PACKAGE" "$version" "$pid"
}

smoke() {
    doctor
    capture before
    "$ADB" -s "$SERIAL" shell input text 'echo%sTUXPORT_VERIFY_OK'
    "$ADB" -s "$SERIAL" shell input keyevent 66
    sleep 2
    capture after
    printf 'Inspect %s/after.png: TUXPORT_VERIFY_OK must be visible in terminal output.\n' "$EVIDENCE"
}

cleanup() {
    require_owned
    local pid='' command_line='' running_avd=''
    if "$ADB" -s "$SERIAL" get-state >/dev/null 2>&1; then
        running_avd=$("$ADB" -s "$SERIAL" shell getprop ro.boot.qemu.avd_name | tr -d '\r')
        [[ "$running_avd" == "$AVD" ]] || fail "refusing to stop $SERIAL; it runs $running_avd, not $AVD"
        "$ADB" -s "$SERIAL" emu kill >/dev/null
    fi
    if [[ -f "$STATE/emulator.pid" ]]; then
        pid=$(<"$STATE/emulator.pid")
        if [[ -r "/proc/$pid/cmdline" ]]; then
            command_line=$(tr '\0' ' ' <"/proc/$pid/cmdline")
            [[ "$command_line" == *"-avd $AVD"* ]] || fail "PID $pid no longer belongs to $AVD"
            for _ in {1..20}; do
                kill -0 "$pid" 2>/dev/null || break
                sleep 1
            done
            kill -0 "$pid" 2>/dev/null && kill -TERM "$pid" 2>/dev/null || true
        fi
    fi
    if [[ -e "$AVD_HOME/$AVD.avd" || -e "$AVD_HOME/$AVD.ini" ]]; then
        "$AVDMANAGER" delete avd --name "$AVD"
    fi
    rm -rf "$STATE"
    printf 'Removed helper-owned AVD %s. Evidence preserved at %s\n' "$AVD" "$EVIDENCE"
}

case "${1:-}" in
    setup) setup ;;
    start) start ;;
    install) install_app ;;
    launch) launch_app ;;
    doctor) doctor ;;
    smoke) smoke ;;
    capture) [[ $# -eq 2 ]] || fail 'usage: verify-android.sh capture NAME'; require_owned; capture "$2" ;;
    cleanup) cleanup ;;
    *) fail 'usage: verify-android.sh {setup|start|install|launch|doctor|smoke|capture NAME|cleanup}' ;;
esac
