#!/bin/bash
# Deck Builder: reads a text file of commander names (one a line; anything after " | " is ignored) and writes style, deck and reasons.
# Usage: tools/builder-list.sh <names.txt> [bracket, default 3] > decks.txt
F=$(cygpath -m "$(realpath "${1:?file with commander names}")")
B=${B:-E:/Proliferate-builder/bridge}; CLS=${CLS:-E:/Proliferate-qa-out/builder/cls}; DATA=${DATA:-E:/Proliferate-qa-out/collection/bench/data}
CP="$CLS;E:/Proliferate-qa-out/036/eng11;E:/Proliferate-forge-out/build5/new-forge.jar;E:/Proliferate-engine-out/libs.jar"
cd ${RUN:-/e/Proliferate-qa-out/builder/run} && "/c/Program Files/Eclipse Adoptium/jdk-17.0.21.10002-hotspot/bin/java.exe" -Xmx1400m -Djava.awt.headless=true -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 -cp "$CP" mtgar.bridge.BuilderRounds list "$B" "$DATA" E:/Proliferate-qa-out/builder/rounds/list "$F" ${2:-3} 2>/dev/null </dev/null | sed -n '/^===/,$p'
