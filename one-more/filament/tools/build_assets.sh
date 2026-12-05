#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
BLENDER="${BLENDER:-blender}"
if [ -x /opt/blender-4.3/launch ]; then
  BLENDER=/opt/blender-4.3/launch
fi
"$BLENDER" -b -t 4 --python-exit-code 1 -P "$ROOT/tools/generate_assets.py"
mkdir -p "$ROOT/filament/app/src/main/assets/models"
cp "$ROOT/assets/models/"*.glb "$ROOT/filament/app/src/main/assets/models/"
"$BLENDER" -b -t 4 --python-exit-code 1 -P "$ROOT/filament/tools/export_filament_assets.py"
echo "Generated $(ls "$ROOT/filament/app/src/main/assets/models/"*.glb | wc -l) GLB models for Google Filament."
