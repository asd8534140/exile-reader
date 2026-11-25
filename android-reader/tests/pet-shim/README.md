# 桌寵預覽圖（JVM，不需手機）
用 Java2D 模擬 android.graphics 的最小介面，直接呼叫 PetView.onDraw 畫出各動作，輸出 pet-preview.png。
```
d=$(mktemp -d); mkdir -p $d/src/tw/poepocket/reader
cp -r android-reader/tests/pet-shim/android $d/src/
cp android-reader/src/tw/poepocket/reader/{PetView,PetMath}.java android-reader/tests/pet-shim/Render.java $d/src/tw/poepocket/reader/
javac -d $d/out $(find $d/src -name '*.java') && java -cp $d/out tw.poepocket.reader.Render android-reader/pet-preview.png
```
