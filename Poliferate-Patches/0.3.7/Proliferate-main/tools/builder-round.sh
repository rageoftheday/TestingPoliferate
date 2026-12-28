#!/bin/bash
# Deck Builder: one round of self-tests, offline. Usage: tools/builder-round.sh <name> [decks|play|all]   -> $OUT/<name>/SUMMARY.md
# ASIDE=true shows the numbers of the commanders kept aside: only for the last round.
# decks: about 10 minutes, one process, no game. play: AI games in turns of 9 minutes with a minute's pause, behind the shared test lock.
OUT=${OUT:-E:/Proliferate-qa-out/builder/rounds}/${1:?name}; DO=${2:-all}
B=${B:-E:/Proliferate-builder/bridge}; CLS=${CLS:-E:/Proliferate-qa-out/builder/cls}; DATA=${DATA:-E:/Proliferate-qa-out/collection/bench/data}
RUN=${RUN:-/e/Proliferate-qa-out/builder/run}; LOCKS=/e/Proliferate-qa-out
JAVA="/c/Program Files/Eclipse Adoptium/jdk-17.0.21.10002-hotspot/bin/java.exe"
CP="$CLS;E:/Proliferate-qa-out/036/eng11;E:/Proliferate-forge-out/build5/new-forge.jar;E:/Proliferate-engine-out/libs.jar"
mkdir -p "$OUT"; cd "$RUN" || exit 1
j() { timeout "$1" "$JAVA" -Xmx1400m -Daside=${ASIDE:-false} -Djava.awt.headless=true -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 -cp "$CP" mtgar.bridge.BuilderRounds "$2" "$B" "$DATA" "$OUT" $3 >"$OUT/$2.log" 2>"$OUT/$2.err" </dev/null; }
free() { awk '/MemFree/{print int($2/1024)}' /proc/meminfo; }
[ "$DO" = play ] || j 2400 decks
if [ "$DO" != decks ]; then
  for turn in $(seq 1 12); do
    L=""; END=$((SECONDS+10800))
    until [ -n "$L" ]; do
      F=$(free)
      if [ "$F" -ge 6600 ] && mkdir $LOCKS/java-test.lock 2>/dev/null; then L=$LOCKS/java-test.lock
      elif [ "$F" -ge 8000 ] && mkdir $LOCKS/java-test-2.lock 2>/dev/null; then L=$LOCKS/java-test-2.lock
      else [ $SECONDS -gt $END ] && { echo "no turn in 3 hours"; break 2; }; sleep 3; fi
    done
    trap 'rmdir "$L"' EXIT
    j 590 play 9
    rmdir "$L"; trap - EXIT
    grep -q "ALL GAMES PLAYED" "$OUT/play.log" && break
    sleep 60
  done
fi
j 200 sum
echo "done: $OUT/SUMMARY.md"
