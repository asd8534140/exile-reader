#!/usr/bin/env bash
# Linux/mono 版回歸測試（開發用）。Windows 請用 tests\run-tests.bat。
set -e
cd "$(dirname "$0")/.."
mcs -langversion:5 -define:TEST -out:tests/tests.exe \
  -resource:data/affix-mods.tsv.gz,PoePet.affix-mods.tsv.gz -resource:data/bases.tsv.gz,PoePet.bases.tsv.gz -resource:data/base-names-tw.tsv.gz,PoePet.base-names-tw.tsv.gz \
  -r:System.Web.Extensions.dll -r:System.Security.dll -r:System.Windows.Forms.dll -r:System.Drawing.dll \
  tests/RegressionTests.cs src/ItemParser.cs src/StatDb.cs src/Settings.cs src/Http.cs src/TradeClient.cs src/BuyClient.cs src/Affix.cs src/CopyGate.cs
mono tests/tests.exe
