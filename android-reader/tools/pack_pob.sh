#!/usr/bin/env bash
# Pack the parts of Path of Building Community (MIT) the in-app calculator needs into assets/pob/pob.zip.
# usage: tools/pack_pob.sh <PathOfBuilding checkout> <out.zip>
#   Lua sources (src/*.lua, Modules, Classes, Data), PoB's small data files (no timeless-jewel tables, ~170 MB),
#   passive trees 3.25–3.30 (Lua only, no images) plus TreeData/3_19/Assets.lua and legion, runtime/lua libraries,
#   and PoB's licence. Nothing is modified.
set -euo pipefail
pob="$(cd "$1" && pwd)"; out="$(realpath -m "$2")"
work="$(mktemp -d)"; d="$work/pob"
mkdir -p "$d/src/TreeData" "$d/runtime"
cp "$pob"/src/*.lua "$d/src/"
(cd "$pob/src" && find Modules Classes Data -type f \( -name '*.lua' -o -name '*.jsonc' -o -name '*.json' \) ! -path 'Data/TimelessJewelData/*.zip' -print0 \
  | while IFS= read -r -d '' f; do mkdir -p "$d/src/$(dirname "$f")"; cp "$f" "$d/src/$f"; done)
for v in 3_25 3_26 3_27 3_28 3_29 3_30 legion; do mkdir -p "$d/src/TreeData/$v"; cp "$pob"/src/TreeData/$v/*.lua "$d/src/TreeData/$v/"; done
mkdir -p "$d/src/TreeData/3_19"; cp "$pob/src/TreeData/3_19/Assets.lua" "$d/src/TreeData/3_19/"
cp -r "$pob/runtime/lua" "$d/runtime/"
cp "$pob/LICENSE.md" "$d/LICENSE-PathOfBuilding.md"
git -C "$pob" rev-parse HEAD > "$d/POB_COMMIT" 2>/dev/null || true
mkdir -p "$(dirname "$out")"; rm -f "$out"
(cd "$d" && zip -qr9 "$out" .)
rm -rf "$work"
ls -la "$out"
