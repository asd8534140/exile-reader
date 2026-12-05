#!/usr/bin/env bash
# 桌寵動畫移植測試（Linux/mono）。Windows 請用 tests\run-pet-tests.bat。
set -e
cd "$(dirname "$0")/.."
mcs -langversion:5 -out:tests/pettests.exe \
  -resource:data/affix-mods.tsv.gz,PoePet.affix-mods.tsv.gz -resource:data/bases.tsv.gz,PoePet.bases.tsv.gz -resource:data/base-names-tw.tsv.gz,PoePet.base-names-tw.tsv.gz \
  -r:System.Web.Extensions.dll -r:System.Security.dll -r:System.Windows.Forms.dll -r:System.Drawing.dll \
  tests/PetTests.cs src/PetSprite.cs src/PetMotion.cs src/Chronicle.cs src/StatDb.cs src/Affix.cs src/ItemParser.cs src/CopyGate.cs src/Settings.cs
mono tests/pettests.exe
