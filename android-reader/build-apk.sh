#!/usr/bin/env bash
# Run from the directory containing android-reader and android-build-tools.
set -euo pipefail
: "${POE_SIGN_KEYSTORE:?Set the local signing keystore path}"
: "${POE_SIGN_PASSWORD_FILE:?Set the local password file path}"
tools_dir="${POE_ANDROID_TOOLS:-android-build-tools}"
source_dir=android-reader
out="$source_dir/out/v1.7.9"
mkdir -p "$out/classes" "$out/dex"

# The official Android AAR supplies the Java API and native libraries for each supported ABI.
ort_aar="${POE_ORT_AAR:-$out/onnxruntime-android-1.20.0.aar}"
if [[ ! -f "$ort_aar" ]]; then
    curl -fLsS --max-time 120 https://repo.maven.apache.org/maven2/com/microsoft/onnxruntime/onnxruntime-android/1.20.0/onnxruntime-android-1.20.0.aar -o "$ort_aar.tmp"
    mv "$ort_aar.tmp" "$ort_aar"
fi
printf '%s  %s\n' '07a8f71ef890afed8c6087a56220e6d558a492804276ee2dd7cb7f6262242027' "$ort_aar" | sha256sum -c -
unzip -p "$ort_aar" classes.jar > "$out/ort.jar"
python3 - "$ort_aar" "$out/native" <<'ANDROID_AAR'
import sys
import zipfile
from pathlib import Path
with zipfile.ZipFile(sys.argv[1]) as source:
    for entry in source.namelist():
        if entry.startswith("jni/") and entry.endswith(".so"):
            output = Path(sys.argv[2], "lib", *entry.split("/")[1:])
            output.parent.mkdir(parents=True, exist_ok=True)
            output.write_bytes(source.read(entry))
ANDROID_AAR

# ECJ uses the host JDK for Java core types and the SDK jar for Android APIs.
python3 - "$tools_dir/android.jar" "$out/android-compile.jar" <<'PY'
import sys
import zipfile
with zipfile.ZipFile(sys.argv[1]) as source, zipfile.ZipFile(sys.argv[2], 'w') as output:
    for entry in source.infolist():
        if not entry.filename.startswith(('java/', 'javax/', 'org/w3c/', 'org/xml/sax/')):
            output.writestr(entry, source.read(entry))
PY
mapfile -t sources < <(find "$source_dir/src" -name '*.java' -print)
java -jar "$tools_dir/ecj.jar" -17 -proc:none -classpath "$out/android-compile.jar:$tools_dir/jsoup.jar:$out/ort.jar" -d "$out/classes" "${sources[@]}"
(cd "$out/classes" && zip -q -r ../compiled.jar .)
java -cp "$tools_dir/d8.jar" com.android.tools.r8.D8 --min-api 26 --lib "$tools_dir/android.jar" --output "$out/dex" "$out/compiled.jar" "$tools_dir/jsoup.jar" "$out/ort.jar"
"$tools_dir/aapt2" compile --dir "$source_dir/res" -o "$out/res.zip"
"$tools_dir/aapt2" link -I "$tools_dir/android.jar" --manifest "$source_dir/AndroidManifest.xml" -A "$source_dir/assets" -o "$out/unsigned.apk" "$out/res.zip"
(cd "$out/dex" && zip -q -j ../unsigned.apk classes*.dex)
(cd "$out/native" && zip -q -r ../unsigned.apk lib)
"$tools_dir/zipalign" -f 4 "$out/unsigned.apk" "$out/aligned.apk"
java -jar "$tools_dir/apksigner.jar" sign --ks "$POE_SIGN_KEYSTORE" --ks-pass "file:$POE_SIGN_PASSWORD_FILE" --out POE-Reader-Float-v1.7.9.apk "$out/aligned.apk"
java -jar "$tools_dir/apksigner.jar" verify --print-certs POE-Reader-Float-v1.7.9.apk
