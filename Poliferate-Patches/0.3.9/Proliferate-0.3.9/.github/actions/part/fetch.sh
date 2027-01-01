#!/bin/bash
# gets the branch "checks" of the private repository into work/, unlocks what an earlier part left, and removes the key before anything of it runs
set -euo pipefail; umask 077
[ -n "$KEY" ] && [ -n "$PASS" ] || { echo "no key here"; exit 1; }
git config --global core.longpaths true; t="$(mktemp -d)"; trap 'rm -rf "$t"' EXIT
printf '%s\n' "$KEY" | tr -d '\r' > "$t/key"
# GitHub's own keys, from api.github.com/meta
echo 'github.com ssh-ed25519 AAAAC3NzaC1lZDI1NTE5AAAAIOMqqnkVzrm0SdG6UOoqKLsabgH5C9okWi0dh2l9GKJl' > "$t/hosts"
mkdir work; git -C work init -q
export GIT_SSH_COMMAND="ssh -i '$t/key' -o IdentitiesOnly=yes -o StrictHostKeyChecking=yes -o UserKnownHostsFile='$t/hosts'"
git -C work fetch -q --depth 1 "${FROM:-$HOST:$WHERE}" refs/heads/checks > /dev/null 2>&1 || { echo "could not fetch"; exit 1; }
git -C work -c advice.detachedHead=false checkout -q FETCH_HEAD > /dev/null 2>&1; echo fetched
if [ -d locked-in ]; then mkdir -p work/in; for f in locked-in/*.locked; do
  openssl enc -d -aes-256-cbc -pbkdf2 -iter 600000 -md sha256 -pass env:PASS -in "$f" | tar xzf - -C work/in; done; echo unlocked; fi
