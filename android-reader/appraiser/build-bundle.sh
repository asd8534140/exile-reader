#!/usr/bin/env bash
# Bundle the ExileAppraiser v0.3.13 PoE1 core + src/entry.ts into assets/appraiser/exile-core.js.
# Usage: appraiser/build-bundle.sh <exile-appraiser checkout at tag v0.3.13 with `npm ci` done>
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
upstream="$(cd "$1" && pwd)"
test "$(git -C "$upstream" rev-parse HEAD)" = 9c08051922e538780ddc0099a0374ab4808d36d7
stage="$upstream/android-entry"
mkdir -p "$stage"
cp "$here/src/entry.ts" "$stage/entry.ts"
out="$here/../assets/appraiser"
mkdir -p "$out"
(cd "$upstream" && node_modules/.bin/esbuild android-entry/entry.ts --bundle --format=iife --global-name=ExileCore \
  --platform=browser --target=chrome100 --charset=utf8 --legal-comments=eof --minify-syntax --tsconfig=poe1/tsconfig.json \
  --outfile="$out/exile-core.js")
# Node/test copy (same code, CommonJS export) for the offline harness.
(cd "$upstream" && node_modules/.bin/esbuild android-entry/entry.ts --bundle --format=cjs --platform=node \
  --target=node20 --charset=utf8 --tsconfig=poe1/tsconfig.json --outfile="$here/build/exile-core.cjs" --log-level=warning)
rm -rf "$stage"
sha256sum "$out/exile-core.js"
# Upstream data used by the core (7 files per language + item-drop.json), copied unchanged.
data="$out/data/poe1"
rm -rf "$data"
for lang in cmn-Hant en; do
  mkdir -p "$data/$lang"
  for f in items.ndjson items-name.index.bin items-ref.index.bin stats.ndjson stats-ref.index.bin stats-matcher.index.bin client_strings.js; do
    cp "$upstream/data/poe1/$lang/$f" "$data/$lang/$f"
  done
done
cp "$upstream/data/poe1/item-drop.json" "$data/item-drop.json"
cp "$upstream/LICENSE" "$out/ExileAppraiser-LICENSE.txt"
cp "$upstream/NOTICE.md" "$out/ExileAppraiser-NOTICE.md"
