#!/usr/bin/env bash
# Run from capture-screens.sh on its disposable, freshly installed test device.
set -Eeuo pipefail
fixture="$1"
logdir="$2"
app=com.saif.downloader

run_download_test() {
  local test_case="$1" count="$2" log="$logdir/$1.log"
  timeout 180 adb shell am instrument -w -r -e class "$app.$test_case" \
    "$app.test/androidx.test.runner.AndroidJUnitRunner" | tee "$log"
  grep -Fq "OK ($count)" "$log"
}

run_download_test TransferMigrationTest "3 tests"
run_download_test DownloadRestartTest#prepare "1 test"
adb shell am force-stop "$app"
run_download_test DownloadRestartTest#resumeInNewProcess "1 test"

adb exec-out run-as "$app" cat files/resumed.bin > "$fixture/saved.bin"
cmp "$fixture/resume.bin" "$fixture/saved.bin"
adb exec-out run-as "$app" cat files/resumed.mp4 > "$fixture/paired.mp4"
ffprobe -v error -show_entries stream=codec_type -of csv=p=0 "$fixture/paired.mp4" > "$logdir/streams.txt"
grep -qx video "$logdir/streams.txt"
grep -qx audio "$logdir/streams.txt"
test "$(grep -c 'GET /resume.bin HTTP/.* 206 ' /tmp/downloader-fixture.log)" = 1
if grep -q 'GET /already-cached.mp4 ' /tmp/downloader-fixture.log; then
  echo "Paired resume tried to fetch the cached track" >&2
  exit 1
fi
echo "Verified restart, exact Range and If-Range, output bytes and both paired tracks"
