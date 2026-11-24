#!/usr/bin/env bash
# Build POE-Reader without an Android SDK install (used for v1.8.0; dl.google.com was unreachable).
#
# Tools (put them in $POE_ANDROID_TOOLS, default ../android-build-tools next to android-reader):
#   android.jar   SDK platform 35 android.jar for javac/d8 (e.g. raw.githubusercontent.com/Sable/android-platforms/master/android-35/android.jar)
#   android-34.jar  platform 34 jar for aapt v1 resource linking (Ubuntu aapt cannot read the API 35 resource table)
#   r8lib.jar     R8/D8 8.7.18 (storage.googleapis.com/r8-releases/raw/8.7.18/r8lib.jar)
#   ort.aar       onnxruntime-android 1.20.0 (Maven Central, sha256 checked below)
#   jsoup.jar     jsoup 1.19.1 (Maven Central)
#   aapt, zipalign, apksigner from Ubuntu packages (apt-get install aapt zipalign apksigner); JDK 17+.
# Signing: POE_SIGN_KEYSTORE (PKCS12) and POE_SIGN_PASSWORD_FILE.
# Usage: run from the directory that contains android-reader/.
set -euo pipefail
tools="${POE_ANDROID_TOOLS:-android-build-tools}"
src=android-reader
out="${POE_BUILD_OUT:-$src/out/v1.8.0}"
: "${POE_SIGN_KEYSTORE:?Set the signing keystore path}"
: "${POE_SIGN_PASSWORD_FILE:?Set the signing password file path}"
apk="${POE_APK:-POE-Reader-Float-v1.8.0.apk}"

rm -rf "${out:?}/classes" "${out:?}/dex" "${out:?}/native" "${out:?}/unsigned.apk" "${out:?}/aligned.apk"
mkdir -p "$out/classes" "$out/dex"
printf '%s  %s\n' 07a8f71ef890afed8c6087a56220e6d558a492804276ee2dd7cb7f6262242027 "$tools/ort.aar" | sha256sum -c -
unzip -p "$tools/ort.aar" classes.jar > "$out/ort.jar"

# Compile against android.jar without its java.* copies (host JDK supplies core types).
python3 -I - "$tools/android.jar" "$out/android-compile.jar" <<'PY'
import sys, zipfile
with zipfile.ZipFile(sys.argv[1]) as s, zipfile.ZipFile(sys.argv[2], 'w') as o:
    for e in s.infolist():
        if e.filename.endswith('.class') and not e.filename.startswith(('java/', 'javax/', 'org/w3c/', 'org/xml/sax/')):
            o.writestr(e, s.read(e))
PY
mapfile -t sources < <(find "$src/src" -name '*.java' -print)
javac -nowarn -encoding UTF-8 -source 17 -target 17 -proc:none \
  -cp "$out/android-compile.jar:$tools/jsoup.jar:$out/ort.jar" -d "$out/classes" "${sources[@]}"
(cd "$out/classes" && rm -f ../compiled.jar && zip -q -r -X ../compiled.jar .)
java -cp "$tools/r8lib.jar" com.android.tools.r8.D8 --release --min-api 26 --lib "$tools/android.jar" \
  --output "$out/dex" "$out/compiled.jar" "$tools/jsoup.jar" "$out/ort.jar"

python3 -I - "$tools/ort.aar" "$out/native" <<'PY'
import sys, zipfile
from pathlib import Path
with zipfile.ZipFile(sys.argv[1]) as z:
    for e in z.namelist():
        if e.startswith("jni/") and e.endswith(".so"):
            target = Path(sys.argv[2], "lib", *e.split("/")[1:])
            target.parent.mkdir(parents=True, exist_ok=True)
            target.write_bytes(z.read(e))
PY

# resources.arsc must stay uncompressed (targetSdk >= 30).  Assets are NOT passed to aapt v1:
# it silently gunzips *.gz assets and drops the suffix, but the app opens them by their .gz names.
aapt package -f -0 arsc -M "$src/AndroidManifest.xml" -S "$src/res" \
  -I "$tools/android-34.jar" -F "$out/unsigned.apk"
python3 -I - "$src/assets" "$out/unsigned.apk" <<'ASSETS'
import sys, zipfile
from pathlib import Path
root = Path(sys.argv[1])
stored = ('.gz', '.onnx', '.png', '.jpg', '.webp')
with zipfile.ZipFile(sys.argv[2], 'a') as apk:
    for file in sorted(p for p in root.rglob('*') if p.is_file()):
        name = 'assets/' + file.relative_to(root).as_posix()
        info = zipfile.ZipInfo(name, date_time=(1980, 1, 1, 0, 0, 0))
        info.compress_type = zipfile.ZIP_STORED if name.endswith(stored) else zipfile.ZIP_DEFLATED
        apk.writestr(info, file.read_bytes())
ASSETS
(cd "$out/dex" && zip -q -X -j ../unsigned.apk classes*.dex)
# ARM only (phones); the x86/x86_64 ONNX Runtime libraries are for emulators and add ~40 MB.
(cd "$out/native" && zip -q -X -r ../unsigned.apk lib/arm64-v8a lib/armeabi-v7a)
zipalign -p -f 4 "$out/unsigned.apk" "$out/aligned.apk"
apksigner sign --ks "$POE_SIGN_KEYSTORE" --ks-type PKCS12 --ks-pass "file:$POE_SIGN_PASSWORD_FILE" \
  --v1-signing-enabled true --v2-signing-enabled true --out "$apk" "$out/aligned.apk"
apksigner verify --print-certs "$apk"
sha256sum "$apk"
