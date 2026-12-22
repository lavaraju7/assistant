#!/usr/bin/env bash
# Runs a golden set on the connected device and keeps every log line, whatever the logcat ring buffer
# or the USB connection does.
#
#   bash scripts/golden-set.sh                        start the communication set (20 answers) and follow it
#   bash scripts/golden-set.sh testStoryGoldenSet     the story set
#   bash scripts/golden-set.sh collect <run>          follow an already started run again
#
# The test and its logs live on the device (/data/local/tmp/golden-<run>/), started with nohup, so losing
# adb does not stop or lose anything. This computer only copies them, into scratch/golden-runs/<run>/
# (git-ignored, one folder per run, never overwritten):
#   test.log        the benchmark's lines
#   full.log        the whole logcat, for crashes and engine messages
#   instrument.txt  the test runner's own output
#   meta.txt        commit, device and model
#
# Needs the chat model on the device (see MODEL below). It installs with `adb install -r` and runs
# `am instrument`, because Gradle's connected tests uninstall the app and its data afterwards.
set -euo pipefail
cd "$(dirname "$0")/.."

ADB="${ADB:-$LOCALAPPDATA/Android/Sdk/platform-tools/adb.exe}"
CLASS=com.assistant.DeviceEvaluationBenchmarkTest
TAG=DeviceEvalBenchmark
MODEL=/data/local/tmp/llama/models/gemma-4-E2B-it.litertlm
POLL_SECONDS=30
# Git Bash would otherwise rewrite /data/... into a Windows path.
adb_() { MSYS_NO_PATHCONV=1 "$ADB" "$@"; }

start() {
    local test="$1"
    adb_ shell "test -r $MODEL" || { echo "No readable model at $MODEL"; exit 1; }
    RUN="$(date +%Y%m%d-%H%M%S)-$test"
    local out="scratch/golden-runs/$RUN" dir="/data/local/tmp/golden-$RUN"
    mkdir -p "$out"
    ./gradlew :app:assembleDebug :app:assembleDebugAndroidTest --console=plain -q
    adb_ install -r app/build/outputs/apk/debug/app-debug.apk
    adb_ install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk

    {
        echo "commit $(git rev-parse --short HEAD)$(git diff --quiet || echo ' with uncommitted changes')"
        echo "test $CLASS#$test"
        echo "device $(adb_ shell getprop ro.product.model | tr -d '\r')"
        echo "model $(adb_ shell ls -l $MODEL | tr -d '\r')"
        echo "battery $(adb_ shell dumpsys battery | grep -m1 level | tr -d '\r ')"
    } > "$out/meta.txt"

    # Read from this moment on; the buffer is not cleared, so nothing anyone else wants is destroyed.
    local since
    since="$(adb_ shell "date '+%m-%d %H:%M:%S.000'" | tr -d '\r')"
    adb_ shell "mkdir -p $dir
        nohup sh -c \"logcat -v threadtime -T '$since' -s $TAG:V > $dir/test.log\" >/dev/null 2>&1 &
        nohup sh -c \"logcat -v threadtime -T '$since' > $dir/full.log\" >/dev/null 2>&1 &
        nohup sh -c \"am instrument -w -r -e class $CLASS#$test com.assistant.test/androidx.test.runner.AndroidJUnitRunner > $dir/instrument.txt 2>&1\" >/dev/null 2>&1 &"
}

# Copies the run's files until the test runner reports that it has ended. A lost connection is waited out.
collect() {
    local out="scratch/golden-runs/$RUN" dir="/data/local/tmp/golden-$RUN"
    mkdir -p "$out"
    echo "Following $RUN; logs in $out (stop with Ctrl+C, the test carries on)"
    until grep -q "INSTRUMENTATION_CODE:" "$out/instrument.txt" 2>/dev/null; do
        sleep "$POLL_SECONDS"
        adb_ pull "$dir/instrument.txt" "$out/instrument.txt" >/dev/null 2>&1 || { echo "Device unreachable, retrying"; continue; }
        adb_ pull "$dir/test.log" "$out/test.log" >/dev/null 2>&1 || true
    done
    sleep 3 # let the last lines arrive
    adb_ shell "pkill -f 'golden-$RUN|logcat -v threadtime -T'" >/dev/null 2>&1 || true
    adb_ pull "$dir/test.log" "$out/test.log" >/dev/null
    adb_ pull "$dir/full.log" "$out/full.log" >/dev/null
    grep -E "GOLDEN SET|category=|expected=" "$out/test.log" || echo "No result lines; see instrument.txt and full.log"
}

if [ "${1:-}" = collect ]; then
    RUN="${2:?usage: golden-set.sh collect <run>}"
else
    start "${1:-testGoldenSetAgreement_AllTwentyAnswers}"
fi
collect
