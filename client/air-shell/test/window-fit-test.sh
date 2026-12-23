#!/bin/sh
# Where the stage goes in a floating or split window (StageFit) and which refresh rate the game gets (RefreshRate);
# no Android, AIR or devices.
set -eu
HERE=$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)
OUT=$(mktemp -d "${TMPDIR:-/tmp}/reflipped-window-fit-XXXXXX")
trap 'rm -rf "$OUT"' EXIT HUP INT TERM
javac -source 8 -target 8 -Xlint:-options -encoding UTF-8 -d "$OUT" \
    "$HERE/../java/src/reflipped/shell/window/StageFit.java" \
    "$HERE/../java/src/reflipped/shell/window/RefreshRate.java" \
    "$HERE/src/reflipped/shell/window/StageFitTest.java" \
    "$HERE/src/reflipped/shell/window/RefreshRateTest.java"
java -cp "$OUT" reflipped.shell.window.StageFitTest
java -cp "$OUT" reflipped.shell.window.RefreshRateTest
