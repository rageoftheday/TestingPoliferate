#!/bin/bash
# Deck Builder: are the reasons beside the cards about the deck? Builds 200 random commanders + the names files, writes <out.tsv>, counts.
# Usage: tools/builder-reasons.sh <out.tsv> <old.tsv or -> <names.txt ...>    (old.tsv = an earlier run: the decks must be the same)
W() { cygpath -m "$(realpath -m "$1")"; }
OUT=$(W "$1"); OLD=$2; [ "$OLD" = - ] && OLD= || OLD=$(W "$OLD"); shift 2
N=(); for f in "$@"; do N+=("$(W "$f")"); done
B=${B:-E:/Proliferate-builder/bridge}; CLS=${CLS:-E:/Proliferate-qa-out/builder/cls}; DATA=${DATA:-E:/Proliferate-qa-out/collection/bench/data}
CP="$CLS;E:/Proliferate-qa-out/036/eng11;E:/Proliferate-forge-out/build5/new-forge.jar;E:/Proliferate-engine-out/libs.jar"
J="/c/Program Files/Eclipse Adoptium/jdk-17.0.21.10002-hotspot/bin/java.exe"
cd ${RUN:-/e/Proliferate-qa-out/builder/run} && "$J" -Xmx1400m -Djava.awt.headless=true -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 -cp "$CP" mtgar.bridge.BuilderReasonTests dump "$B" "$DATA" "$OUT" "${N[@]}" > "$OUT.log" 2>&1 </dev/null || { tail -5 "$OUT.log"; exit 1; }
"$J" -Xmx600m -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 -cp "$CP" mtgar.bridge.BuilderReasonTests judge "$OUT" $OLD
