#!/bin/bash
# runs one part; everything it prints goes into out/log.txt, which is locked afterwards
cd work && mkdir -p out && set +e
export OUT="$PWD/out" PLAN="$PWD/out/plan.txt"; summary="$GITHUB_STEP_SUMMARY" output="$GITHUB_OUTPUT"
unset GITHUB_STEP_SUMMARY GITHUB_OUTPUT GITHUB_ENV GITHUB_PATH   # nothing in there can write on this page by itself
bash tools/publish/ci/run.sh "$JOB" "$NAME" > out/log.txt 2>&1; code=$?
if [ "$JOB" = plan ] && [ $code = 0 ]; then
  # only a list of machines may come out: {"os":"...","name":"..."}
  p="$(sed -n 's/^package=\(yes\|no\)$/\1/p' "$PLAN")"; t="$(sed -n 's/^tests=//p' "$PLAN")"
  printf '%s' "$t" | grep -qxE '\[(\{"os":"(macos-15|macos-15-intel|windows-latest)","name":"[a-z]+-[0-9]+"\},?)*\]' || { echo "the plan isn't a plan"; exit 1; }
  echo "package=$p" >> "$output"; echo "tests=$t" >> "$output"
fi
said="$(head -c 200 out/said.txt 2>/dev/null | head -1 | grep -xE '([0-9]+|of|passed|failed|skipped|without|a|result|built|started|,| )+')"
[ $code = 0 ] && end=ok || end="NOT OK"
echo "$JOB $NAME: ${said:-} $end" | tee -a "$summary"; exit $code
