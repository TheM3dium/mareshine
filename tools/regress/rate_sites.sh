#!/bin/bash
# Runs rate_sites.py: rate_sites.sh <exe> <disc> <fps> <warp> <log>
# with RATE_SITES / RATE_VALUES / RATE_STAGES in the environment.
HERE=$(cd "$(dirname "$0")" && pwd)
W=$(mktemp -d)
for v in $(env | grep -o '^SMS_[A-Z_0-9]*'); do unset "$v"; done
export SMS_SETTINGS=$HERE/empty-settings.txt SMS_TEXTURE_PACKS=0 SMS_HEADLESS=1 SMS_AUDIO=0 SMS_SKIP_MOVIES=1 \
       SMS_VI_DETERMINISTIC=1 SMS_QUIET_STUBS=1 SMS_SAVE_DIR=$W SMS_FRAME_RATE=$3 SMS_WARP=$4 \
       SMS_AUTOPRESS='START@1400,STICK_LEFT@2000,A@2400,STICK_LEFT@3100,A@3250,A@3450,A@3800,A@4100,A@4400'
cd "$(dirname "$1")" && timeout 5400 taskset -c 0-7 nice gdb -q -batch -nx -ex 'set debuginfod enabled off' -ex 'set pagination off' \
    -ex 'set confirm off' -ex 'handle SIG34 nostop noprint' -ex 'handle SIGPIPE nostop noprint' \
    -x "$HERE/rate_sites.py" -ex run --args "$1" "$2" > "$5" 2>&1
rm -rf "$W"
grep '^rate: ' "$5"
