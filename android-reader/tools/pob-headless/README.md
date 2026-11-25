# PoB 在 JVM 上跑（LuaJ）— 可行性測試工具（不在 App 裡）

在電腦上用純 Java 的 Lua（LuaJ 3.0.1，MIT）執行 Path of Building Community（MIT）官方的 `src/HeadlessWrapper.lua`，
載入一個 PoB XML，印出 DPS／生命／能量護盾／抗性，再改 Config（敵人感電、暴擊球、藥劑）看數字變化。不修改 PoB 原始碼：
PoB 的 LuaJIT 專用語法在載入時改寫（`x ?.: m()`、`x ..= y`），LuaJIT 專用函式庫用 shim（`bit`、`jit`、`lua-utf8`、collectgarbage 參數）。

```
pob=<PathOfBuilding checkout，含 src/ 與 runtime/lua/>
curl -fsSL -o luaj.jar https://repo.maven.apache.org/maven2/org/luaj/luaj-jse/3.0.1/luaj-jse-3.0.1.jar
javac -cp luaj.jar -d out PobRun.java
cd "$pob/src" && java -Dprelude=<這裡>/prelude.lua -Xss16m -Xmx3g -cp <luaj.jar>:<out> PobRun "$pob" <這裡>/build.xml <這裡>/report.lua < /dev/null
```
注意 stdin 要接 /dev/null：PoB 出錯時會 `io.read()` 等按鍵。
