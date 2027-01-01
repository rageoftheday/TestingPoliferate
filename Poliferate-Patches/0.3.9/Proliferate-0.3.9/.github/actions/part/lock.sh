#!/bin/bash
# out/ becomes one locked file; without the password nobody can read it
set -euo pipefail; mkdir -p locked-out work/out
tar czf - -C work/out . | openssl enc -aes-256-cbc -pbkdf2 -iter 600000 -md sha256 -salt -pass env:PASS -out locked-out/part.locked
echo "locked: $(wc -c < locked-out/part.locked) bytes"
