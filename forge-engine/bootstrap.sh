#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
if [ -e upstream ]; then echo 'upstream exists; refusing overwrite'; exit 1; fi
git clone --depth 1 --branch 4.4.1-stable https://github.com/godotengine/godot.git upstream
# Fail closed if the upstream release tag is moved.
expected_revision='49a5bc7b616bd04689a2c89e89bda41f50241464'
actual_revision="$(git -C upstream rev-parse HEAD)"
if [ "$actual_revision" != "$expected_revision" ]; then
  printf 'Unexpected Godot revision: %s (expected %s)\n' "$actual_revision" "$expected_revision" >&2
  exit 1
fi
printf '%s\n' "$actual_revision" > upstream-revision.txt
printf 'Godot sources ready; preserve upstream license and notices.\n'
