package tw.poepocket.pobbench;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.ApplicationExitInfo;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.FileOutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.util.List;

/** Launcher: shows what happened last time PoB (separate process ":pob") started, so a phone-only user can copy the report. */
public class Diag extends Activity {
    private static final String BASE = "https://github.com/asd8534140/exile-reader/releases/download/pobdata-5606cc64-v3/";
    private TextView out;
    private TextView status;
    private volatile boolean downloading;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        recoverPackDirs();
        final int BG = 0xFF0F1426, PANEL = 0xFF1A2140, GOLD = 0xFFE6C36A, INK = 0xFFE9E3D4, MUTED = 0xFF9AA3BD;
        // ---- widgets (same ones as before; they now live on two screens: main = 啟動 + 設定, settings = everything else) ----
        Button start = pill("▶  啟動 PoB", 0xFFD9822B, 0xFFFFFFFF, 22);
        Button settings = pill("⚙  設定", PANEL, INK, 16);
        Button refresh = pill("展開診斷報告", PANEL, INK, 14);
        Button reportIssue = pill("回報問題", PANEL, INK, 14);
        Button copy = pill("複製報告", PANEL, INK, 14);
        Button miss = pill("複製缺詞（給 GPT 補譯）", PANEL, INK, 14);
        Button dli = pill("圖片包", PANEL, INK, 14);
        Button impLang = pill("匯入語言包", PANEL, INK, 14);
        Button delLang = pill("移除語言包", PANEL, INK, 14);
        Button restoreLang = pill("回復上一版語言包", PANEL, INK, 14);
        Button back = pill("← 返回", PANEL, INK, 14);

        // main screen
        final LinearLayout mainScreen = new LinearLayout(this);
        mainScreen.setOrientation(LinearLayout.VERTICAL);
        mainScreen.setGravity(android.view.Gravity.CENTER_HORIZONTAL);
        mainScreen.setPadding(dp(28), dp(72), dp(28), dp(28));
        mainScreen.addView(new TreeLogo(this), new LinearLayout.LayoutParams(dp(150), dp(150)));
        TextView title = new TextView(this);
        title.setText("PoB 流亡構築");
        title.setTextColor(GOLD); title.setTextSize(28); title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setGravity(android.view.Gravity.CENTER);
        title.setPadding(0, dp(14), 0, dp(4));
        mainScreen.addView(title);
        TextView sub = new TextView(this);
        sub.setText("繁體中文版 Path of Building");
        sub.setTextColor(MUTED); sub.setTextSize(14); sub.setGravity(android.view.Gravity.CENTER);
        mainScreen.addView(sub);
        status = new TextView(this);
        status.setTextSize(12); status.setTextColor(MUTED); status.setGravity(android.view.Gravity.CENTER);
        status.setPadding(0, dp(18), 0, dp(24));
        mainScreen.addView(status);
        mainScreen.addView(start, new LinearLayout.LayoutParams(-1, dp(64)));
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-1, dp(52)); sp.topMargin = dp(14);
        mainScreen.addView(settings, sp);

        // settings screen
        final ScrollView settingsScreen = new ScrollView(this);
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(20), dp(48), dp(20), dp(24));
        settingsScreen.addView(form);
        form.addView(back, new LinearLayout.LayoutParams(dp(110), dp(44)));
        TextView st = new TextView(this);
        st.setText("設定"); st.setTextColor(GOLD); st.setTextSize(24); st.setTypeface(Typeface.DEFAULT_BOLD);
        st.setPadding(0, dp(12), 0, dp(8));
        form.addView(st);
        form.addView(section("語言包", GOLD));
        form.addView(impLang, rowParams()); form.addView(delLang, rowParams()); form.addView(restoreLang, rowParams());
        form.addView(miss, rowParams());
        form.addView(section("畫面縮放（預設 1.4，數字越小畫面越多）", GOLD));
        LinearLayout sc = new LinearLayout(this);
        sc.setOrientation(LinearLayout.HORIZONTAL);
        for (final String v : new String[]{"1.0", "1.2", "1.4", "1.8", "2.2"}) {
            Button b2 = pill(v, PANEL, INK, 14);
            b2.setOnClickListener(w -> {
                try (java.io.FileWriter fw = new java.io.FileWriter(new File(getFilesDir(), "ui-scale.txt"))) { fw.write(v); } catch (Throwable t) { }
                Toast.makeText(this, "縮放 " + v + "（下次啟動 PoB 生效）", Toast.LENGTH_SHORT).show();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(46), 1f); lp.rightMargin = dp(6);
            sc.addView(b2, lp);
        }
        form.addView(sc);
        form.addView(section("資料", GOLD));
        form.addView(dli, rowParams());
        form.addView(section("版本與更新", GOLD));
        TextView ver = new TextView(this);
        ver.setTextColor(INK); ver.setTextSize(13);
        try {
            android.content.pm.PackageInfo pi = getPackageManager().getPackageInfo(getPackageName(), 0);
            ver.setText("PobBench " + pi.versionName + "（versionCode " + pi.versionCode + "）\nPoB 核心：2.69.0（" + POB_COMMIT.substring(0, 8) + "）\n套件：" + getPackageName());
        } catch (Throwable t) { ver.setText("版本資訊讀取失敗"); }
        form.addView(ver);
        Button upd = pill("檢查更新", PANEL, INK, 14);
        upd.setOnClickListener(v -> {
            String src = "";
            try (InputStream in = getAssets().open("update/update-source.txt")) { byte[] ub = new byte[2048]; int un = in.read(ub); if (un > 0) src = new String(ub, 0, un, "UTF-8").trim(); } catch (Throwable none) { }
            say(src.isEmpty() ? "尚未設定更新來源，所以還不能檢查更新。（新版請向分享的人取得 APK，直接覆蓋安裝即可，設定與語言包會保留）" : "已設定更新來源，下一版開放檢查。");
        });
        form.addView(upd, rowParams());
        form.addView(section("授權與致謝", GOLD));
        TextView credits = new TextView(this);
        credits.setTextColor(INK); credits.setTextSize(12);
        credits.setText("本 App 是非官方的 Android 移植，與 Path of Building Community、Grinding Gear Games 沒有官方關係。\n"
            + "・Path of Building Community（PoB 2.69.0，" + POB_COMMIT.substring(0, 8) + "）：MIT\n"
            + "・rusty-path-of-building（67cc995f，執行環境）：MIT\n"
            + "・圖示：PathOfBuilding-Launcher 的 PathOfBuilding.ico（未改圖形）：MIT\n"
            + "・Noto Sans TC（字型子集）：SIL Open Font License 1.1\n"
            + "・繁中語言包 v0.1：GPT／Work 製作，以 PoB（MIT）的英文為原文\n"
            + "・憑證清單 cacert.pem（certifi）：MPL-2.0\n"
            + "遊戲名稱與物品資料 © Grinding Gear Games。你自己匯入的語言包只存在這支手機。");
        form.addView(credits);
        Button licenses = pill("授權全文", PANEL, INK, 14);
        licenses.setOnClickListener(v -> showLicenses());
        form.addView(licenses, rowParams());
        form.addView(section("診斷與問題回報", GOLD));
        form.addView(refresh, rowParams()); form.addView(copy, rowParams()); form.addView(reportIssue, rowParams());
        out = new TextView(this);
        out.setTextSize(11); out.setTextColor(MUTED);
        out.setTypeface(Typeface.MONOSPACE);
        out.setTextIsSelectable(true);
        out.setPadding(0, dp(10), 0, dp(10));
        out.setVisibility(View.GONE);   // the long report stays folded until asked for
        form.addView(out);

        final android.widget.FrameLayout root = new android.widget.FrameLayout(this);
        root.setBackgroundColor(BG);
        root.addView(mainScreen);
        root.addView(settingsScreen);
        settingsScreen.setVisibility(View.GONE);
        settings.setOnClickListener(v -> { mainScreen.setVisibility(View.GONE); settingsScreen.setVisibility(View.VISIBLE); inSettings = true; });
        back.setOnClickListener(v -> { settingsScreen.setVisibility(View.GONE); mainScreen.setVisibility(View.VISIBLE); inSettings = false; showStatus(); });
        backAction = () -> { if (settingsScreen.getVisibility() == View.VISIBLE) { back.performClick(); return true; } return false; };
        setContentView(root);
        dli.setOnClickListener(v -> say("圖片包（448 MB）因為專案是私人的，App 無法直接下載；先不影響測試。有 Wi-Fi 時再另外處理。"));
        start.setOnClickListener(v -> {
            if (!dataReady()) { say("核心資料已內建，不需下載"); return; }
            // make sure no half-dead :pob process from an earlier run is still around (winit cannot start a second event loop in it)
            try { ((ActivityManager) getSystemService(Context.ACTIVITY_SERVICE)).killBackgroundProcesses(getPackageName()); } catch (Throwable t) { }
            appendTrace("start pressed");
            new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> {
                try { startActivity(new Intent(this, PobActivity.class)); }
                catch (Throwable t) { say("PoB 啟動失敗：" + t); }
            }, 300);
        });
        refresh.setOnClickListener(v -> {
            boolean open = out.getVisibility() != View.VISIBLE;
            if (open) out.setText(report());
            out.setVisibility(open ? View.VISIBLE : View.GONE);
            refresh.setText(open ? "收起診斷報告" : "展開診斷報告");
            showStatus();
        });
        reportIssue.setOnClickListener(v -> {
            final String full = report();
            new android.app.AlertDialog.Builder(this).setTitle("回報問題")
                .setMessage("1. 按「複製報告並開啟回報頁」：完整診斷報告會複製到剪貼簿（不含金鑰、帳號或機體內容），再用瀏覽器開啟回報頁。\n"
                    + "2. 在回報頁寫：發生什麼事、怎麼重現（第幾步按了什麼）、App 版本，然後把報告貼上。\n"
                    + "回報頁需要有專案權限的 GitHub 帳號；沒有的話，把報告直接傳給分享 App 給你的人即可。不會自動上傳任何東西。")
                .setPositiveButton("複製報告並開啟回報頁", (d, w) -> {
                    if (copyReport(full)) {
                        try { startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://github.com/asd8534140/exile-reader/issues/new"))); }
                        catch (Throwable t) { say("找不到瀏覽器；報告已複製，可以直接貼給分享 App 的人。"); }
                    }
                })
                .setNeutralButton("只複製報告", (d, w) -> copyReport(full))
                .setNegativeButton("取消", null).show();
        });
        impLang.setOnClickListener(v -> {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("*/*");
            try { startActivityForResult(i, 7001); } catch (Throwable t) { say("開啟檔案選擇器失敗：" + t); }
        });
        delLang.setOnClickListener(v -> {
            // the removed pack becomes the "previous" one, so 回復上一版 can bring it back
            synchronized (PACK_LOCK) { PackDirs.removeCurrent(getFilesDir()); }
            appendTrace("private language pack removed");
            say("已移除自備語言包，回到內建繁中（下次啟動 PoB 生效）；要找回來按「回復上一版語言包」");
        });
        restoreLang.setOnClickListener(v -> say(restorePreviousPack()));
        miss.setOnClickListener(v -> {
            String t = read(new File(getFilesDir(), "untranslated.txt"), 200000);
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            cm.setPrimaryClip(ClipData.newPlainText("untranslated", t));
            Toast.makeText(this, "已複製缺詞清單（給 GPT／Work 補譯）", Toast.LENGTH_SHORT).show();
        });
        copy.setOnClickListener(v -> copyReport(report()));
        showStatus();
        installBundledPack();
    }

    /** 隨 APK 附的語言包（assets/lang/lang-pack.zip，若有）：第一次啟動或換了新版語言包時自動匯入，別人不用自己找檔案。 */
    private void installBundledPack() {
        new Thread(() -> {
            try {
                byte[] zip;
                try (InputStream in = getAssets().open("lang/lang-pack.zip"); java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream()) {
                    byte[] buf = new byte[1 << 16]; int n;
                    while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
                    zip = bo.toByteArray();
                } catch (java.io.FileNotFoundException none) { return; }
                String id = sha256(zip);
                File mark = new File(getFilesDir(), "lang-bundled.id");
                if (id.equals(read(mark, 200).trim())) return;
                String msg = importPack(new java.io.ByteArrayInputStream(zip));
                try (java.io.FileWriter fw = new java.io.FileWriter(mark)) { fw.write(id); }
                appendTrace("bundled language pack: " + msg);
                runOnUiThread(() -> { status.setText(msg); });
            } catch (Throwable t) {
                appendTrace("bundled language pack failed: " + t);
            }
        }).start();
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != 7001 || res != RESULT_OK || data == null || data.getData() == null) return;
        final android.net.Uri uri = data.getData();
        say("匯入語言包中…");
        new Thread(() -> {
            String msg;
            try { msg = importPack(uri); } catch (Throwable t) { msg = "匯入失敗（保留原本的語言包）：" + t.getMessage(); }
            final String m = msg;
            appendTrace("language pack import: " + m);
            runOnUiThread(() -> say(m));
        }).start();
    }

    private static final String[] PACK_FILES = {"ui.json", "calculations.json", "tree.json", "gems.json", "items.json", "templates.json", "glyphs.txt"};
    private static final String POB_COMMIT = "5606cc64fa9f15694e69001a52b90aa968d01a86";

    private static String sha256(byte[] b) throws Exception {
        java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
        StringBuilder sb = new StringBuilder();
        for (byte x : md.digest(b)) sb.append(String.format("%02x", x));
        return sb.toString();
    }

    private static void deleteDir(File d) {
        File[] fs = d.listFiles();
        if (fs != null) for (File f : fs) { if (f.isDirectory()) deleteDir(f); else f.delete(); }
        d.delete();
    }

    /** Swaps the current private pack with the previous one (both directions, so it can be undone); never leaves neither. */
    private String restorePreviousPack() {
        synchronized (PACK_LOCK) { return restorePreviousPackLocked(); }
    }

    private String restorePreviousPackLocked() {
        String problem = PackDirs.swapWithPrevious(getFilesDir());
        if (problem != null) return problem;
        appendTrace("private language pack restored to previous");
        String v = "";
        try { v = " v" + new org.json.JSONObject(read(new File(dir(PackDirs.CUR), "MANIFEST.json"), 100000)).optString("version"); } catch (Throwable t) { }
        return "已回復上一版語言包" + v + "，重新啟動 PoB 生效";
    }

    /** Validates a private language-pack ZIP (flat files + MANIFEST.json with sizes and SHA-256), then atomically replaces <files>/lang-user. */
    private String importPack(android.net.Uri uri) throws Exception {
        try (InputStream raw = getContentResolver().openInputStream(uri)) { return importPack(raw); }
    }

    /** One pack change at a time (the bundled pack is imported on a background thread while the player may import one). */
    private static final Object PACK_LOCK = new Object();

    /**
     * A pack change stopped between its two renames (the app was killed) leaves no lang-user: put back a complete one.
     * Import: lang-user → .old, .new → lang-user  ⇒ use .new when it is complete (it was fully checked and written first), else .old.
     * Restore: lang-user → .swap, .prev → lang-user ⇒ undo with .swap. Leftovers are tidied; nothing is guessed from partial files.
     */
    private void recoverPackDirs() {
        synchronized (PACK_LOCK) { PackDirs.recover(getFilesDir(), this::appendTrace); }
    }

    private String importPack(InputStream raw) throws Exception {
        synchronized (PACK_LOCK) { return importPackLocked(raw); }
    }

    private String importPackLocked(InputStream raw) throws Exception {
        java.util.HashMap<String, byte[]> got = new java.util.HashMap<>();
        long total = 0;
        try (java.util.zip.ZipInputStream z = new java.util.zip.ZipInputStream(raw)) {
            java.util.zip.ZipEntry e;
            while ((e = z.getNextEntry()) != null) {
                String name = e.getName();
                if (e.isDirectory()) continue;
                if (name.contains("/") || name.contains("\\") || name.contains("..")) throw new Exception("ZIP 內有子資料夾或不安全的檔名：" + name);
                boolean ok = name.equals("MANIFEST.json");
                for (String n : PACK_FILES) if (n.equals(name)) ok = true;
                if (!ok) throw new Exception("ZIP 內有不認得的檔案：" + name);
                if (got.containsKey(name)) throw new Exception("ZIP 內有重複的檔案：" + name);
                java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                byte[] buf = new byte[1 << 16]; int n;
                while ((n = z.read(buf)) > 0) { bo.write(buf, 0, n); total += n; if (total > 30L * 1048576) throw new Exception("ZIP 內容超過 30 MB"); }
                got.put(name, bo.toByteArray());
            }
        }
        byte[] mb = got.get("MANIFEST.json");
        if (mb == null) throw new Exception("缺少 MANIFEST.json");
        org.json.JSONObject m = new org.json.JSONObject(new String(mb, "UTF-8"));
        if (m.optInt("schemaVersion", 0) != 1) throw new Exception("MANIFEST schemaVersion 不是 1");
        if (!"zh-Hant-TW".equals(m.optString("locale"))) throw new Exception("MANIFEST locale 不是 zh-Hant-TW");
        if (!POB_COMMIT.equals(m.optString("pobCommit"))) throw new Exception("PoB commit 與本 App 內建的不同（" + m.optString("pobCommit") + "）");
        org.json.JSONObject files = m.getJSONObject("files");
        int keys = 0;
        for (String n : PACK_FILES) {
            if (!files.has(n)) { if (got.containsKey(n)) throw new Exception("MANIFEST 沒有列出 " + n); continue; }
            byte[] b = got.get(n);
            if (b == null) throw new Exception("MANIFEST 列出但 ZIP 缺少 " + n);
            org.json.JSONObject fe = files.getJSONObject(n);
            if (fe.getLong("bytes") != b.length) throw new Exception(n + " 大小不符");
            if (!fe.getString("sha256").equalsIgnoreCase(sha256(b))) throw new Exception(n + " SHA-256 不符");
            if (n.endsWith(".json")) {
                org.json.JSONObject j = new org.json.JSONObject(new String(b, "UTF-8"));
                org.json.JSONObject ex = j.optJSONObject("exact");
                if (ex == null) throw new Exception(n + " 沒有 exact");
                keys += ex.length();
            }
        }
        for (String n : got.keySet()) if (!n.equals("MANIFEST.json") && !files.has(n)) throw new Exception("MANIFEST 沒有列出 " + n);
        if (keys == 0) throw new Exception("語言包沒有任何詞條（不會用空包蓋掉現在的）");
        File nw = dir(PackDirs.NEW);
        deleteDir(nw);
        if (!nw.mkdirs()) throw new Exception("無法建立暫存資料夾");
        for (java.util.Map.Entry<String, byte[]> en : got.entrySet()) {
            if (en.getKey().equals("MANIFEST.json")) continue;   // written last: a .new with MANIFEST.json is complete
            try (FileOutputStream o = new FileOutputStream(new File(nw, en.getKey()))) { o.write(en.getValue()); o.getFD().sync(); }
        }
        try (FileOutputStream o = new FileOutputStream(new File(nw, "MANIFEST.json"))) { o.write(got.get("MANIFEST.json")); o.getFD().sync(); }
        PackDirs.activate(getFilesDir());   // the replaced pack is kept as the last usable one (回復上一版語言包)
        return "已匯入語言包 v" + m.optString("version") + (m.optBoolean("importTestOnly", false) ? "（匯入測試包）" : "") + "：" + keys + " 個詞條。重新啟動 PoB 生效（按「離開」再「啟動 PoB」）。";
    }

    private File dir(String n) { return new File(getFilesDir(), n); }
    private boolean dataReady() { return true; }
    private void showStatus() {
        if (downloading) return;
        String pack = "；語言包：內建 v0.1";
        try { pack = "；語言包：自備 v" + new org.json.JSONObject(read(new File(dir("lang-user"), "MANIFEST.json"), 100000)).optString("version"); } catch (Throwable t) { }
        status.setText((dir("src/lua/xml.lua").exists() ? "核心資料：已解壓" : "核心資料：內建於 APK，第一次啟動時解壓") + (dir("pob-images.zip").exists() ? "；圖片包已下載待解壓" : "") + pack);
    }

    private void download(String name) {
        if (downloading) return;
        if (name.equals("pob-core.zip") && dataReady()) { say("核心資料已就緒，不需要再下載"); return; }
        downloading = true;
        new Thread(() -> {
            File part = dir(name + ".part"), fin = dir(name);
            try {
                long have = part.exists() ? part.length() : 0;
                HttpURLConnection c = (HttpURLConnection) new URL(BASE + name).openConnection();
                c.setConnectTimeout(20000); c.setReadTimeout(30000);
                if (have > 0) c.setRequestProperty("Range", "bytes=" + have + "-");
                int code = c.getResponseCode();
                if (code != 200 && code != 206) throw new java.io.IOException("HTTP " + code);
                if (code == 200) have = 0;
                long total = have + c.getContentLengthLong();
                long done = have, last = 0;
                try (InputStream in = c.getInputStream(); OutputStream o = new FileOutputStream(part, have > 0)) {
                    byte[] buf = new byte[1 << 16]; int n;
                    while ((n = in.read(buf)) > 0) {
                        o.write(buf, 0, n); done += n;
                        long now = System.currentTimeMillis();
                        if (now - last > 400) { last = now; final long d = done, t = total; runOnUiThread(() -> say("下載中 " + d / 1048576 + " / " + t / 1048576 + " MB")); }
                    }
                }
                if (!part.renameTo(fin)) throw new java.io.IOException("rename failed");
                runOnUiThread(() -> say("下載完成（" + fin.length() / 1048576 + " MB）。現在可按「啟動 PoB」，第一次會解壓。"));
            } catch (Throwable t) {
                runOnUiThread(() -> say("下載失敗：" + t + "（再按一次會從中斷處續傳）"));
            } finally { downloading = false; }
        }).start();
    }

    private void appendTrace(String m) {
        try (java.io.FileOutputStream o = new java.io.FileOutputStream(new File(getFilesDir(), "pob-trace.txt"), true)) {
            o.write(("[" + System.currentTimeMillis() / 1000 + "] diag: " + m + "\n").getBytes("UTF-8"));
        } catch (Throwable t) { }
    }

    private Button btn(String t) { Button x = new Button(this); x.setText(t); return x; }

    private interface BackAction { boolean run(); }
    private BackAction backAction;
    @Override public void onBackPressed() { if (backAction == null || !backAction.run()) super.onBackPressed(); }

    /** Copies the whole report (fresh, even while it is folded); says so only when the clipboard really took it. */
    private boolean copyReport(String text) {
        try {
            if (text == null || text.trim().isEmpty()) { Toast.makeText(this, "報告是空的，沒有複製", Toast.LENGTH_SHORT).show(); return false; }
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            cm.setPrimaryClip(ClipData.newPlainText("pobbench", text));
            Toast.makeText(this, "已複製完整診斷報告（" + text.length() + " 字）", Toast.LENGTH_SHORT).show();
            return true;
        } catch (Throwable t) {
            Toast.makeText(this, "複製失敗：" + t.getClass().getSimpleName(), Toast.LENGTH_LONG).show();
            return false;
        }
    }

    /** Full license texts that ship in the APK: PoB's (inside pob-core.zip) and the font's OFL; never fetched from the network. */
    private void showLicenses() {
        StringBuilder text = new StringBuilder();
        try (java.util.zip.ZipInputStream z = new java.util.zip.ZipInputStream(getAssets().open("pob-core.zip"))) {
            for (java.util.zip.ZipEntry e; (e = z.getNextEntry()) != null; ) {
                if (!e.getName().endsWith("LICENSE-PathOfBuilding.md")) continue;
                text.append("== Path of Building Community ==\n").append(readSmall(z)).append("\n\n");
                break;
            }
        } catch (Throwable none) { }
        try (InputStream in = getAssets().open("lang/OFL.txt")) { text.append("== Noto Sans TC（SIL OFL 1.1）==\n").append(readSmall(in)); } catch (Throwable none) { }
        if (text.length() == 0) text.append("這個版本的 APK 裡找不到授權全文（請回報）。");
        TextView body = new TextView(this);
        body.setText(text); body.setTextSize(11); body.setTextIsSelectable(true); body.setPadding(dp(16), dp(8), dp(16), dp(8));
        android.widget.ScrollView box = new android.widget.ScrollView(this);
        box.addView(body);
        new android.app.AlertDialog.Builder(this).setTitle("授權全文").setView(box).setPositiveButton("關閉", null).show();
    }

    private static String readSmall(InputStream in) throws java.io.IOException {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        for (int n; (n = in.read(buf)) > 0; ) { out.write(buf, 0, n); if (out.size() > 200_000) break; }
        return out.toString("UTF-8");
    }

    private boolean inSettings;
    private void say(String m) {
        status.setText(m);
        if (inSettings) Toast.makeText(this, m, Toast.LENGTH_LONG).show();
    }

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density + 0.5f); }

    private Button pill(String text, int bg, int fg, int sizeSp) {
        Button x = new Button(this);
        x.setText(text); x.setAllCaps(false); x.setTextColor(fg); x.setTextSize(sizeSp);
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setColor(bg); g.setCornerRadius(dp(16)); g.setStroke(dp(1), 0x33FFFFFF);
        x.setBackground(g);
        x.setStateListAnimator(null);
        return x;
    }

    private TextView section(String t, int color) {
        TextView v = new TextView(this);
        v.setText(t); v.setTextColor(color); v.setTextSize(15); v.setTypeface(Typeface.DEFAULT_BOLD);
        v.setPadding(0, dp(18), 0, dp(6));
        return v;
    }

    private LinearLayout.LayoutParams rowParams() {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, dp(48)); p.bottomMargin = dp(8); return p;
    }

    /** 啟動畫面的圖案：天賦樹節點與連線（程式畫的，不需要圖檔）。 */
    private static final class TreeLogo extends View {
        private final android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        TreeLogo(Context c) { super(c); }
        @Override protected void onDraw(android.graphics.Canvas c) {
            float w = getWidth(), h = getHeight(), cx = w / 2, cy = h / 2, r = Math.min(w, h) / 2 - 6;
            p.setStyle(android.graphics.Paint.Style.FILL); p.setColor(0xFF1A2140); c.drawCircle(cx, cy, r, p);
            p.setStyle(android.graphics.Paint.Style.STROKE); p.setStrokeWidth(5); p.setColor(0xFFE6C36A); c.drawCircle(cx, cy, r, p);
            float[][] n = {{0f, 0f}, {0f, -0.55f}, {0.48f, 0.3f}, {-0.48f, 0.3f}, {0f, -0.85f}, {0.8f, 0.45f}, {-0.8f, 0.45f}, {0.75f, 0.05f}, {-0.75f, 0.05f}};
            int[][] e = {{0, 1}, {0, 2}, {0, 3}, {1, 4}, {2, 5}, {3, 6}, {1, 7}, {1, 8}};
            p.setStrokeWidth(4); p.setColor(0xFFB8913F);
            for (int[] l : e) c.drawLine(cx + n[l[0]][0] * r * 0.85f, cy + n[l[0]][1] * r * 0.85f, cx + n[l[1]][0] * r * 0.85f, cy + n[l[1]][1] * r * 0.85f, p);
            p.setStyle(android.graphics.Paint.Style.FILL);
            for (int i = 0; i < n.length; i++) {
                p.setColor(i == 0 ? 0xFFFF8A3D : i == 4 || i == 5 || i == 6 ? 0xFFFFE08A : 0xFFE6C36A);
                c.drawCircle(cx + n[i][0] * r * 0.85f, cy + n[i][1] * r * 0.85f, i == 0 ? 15 : i > 3 ? 11 : 8, p);
            }
        }
    }

    private String report() {
        StringBuilder sb = new StringBuilder();
        sb.append("PobBench 診斷報告\n");
        sb.append(Build.MANUFACTURER).append(' ').append(Build.MODEL).append("  Android ").append(Build.VERSION.RELEASE)
          .append(" (API ").append(Build.VERSION.SDK_INT).append(")  abi=").append(Build.SUPPORTED_ABIS[0]).append('\n');
        ActivityManager am = (ActivityManager) getSystemService(Context.ACTIVITY_SERVICE);
        ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
        am.getMemoryInfo(mi);
        sb.append("RAM total ").append(mi.totalMem / 1048576).append(" MB, avail ").append(mi.availMem / 1048576).append(" MB\n");
        sb.append("pageSize=").append(android.system.Os.sysconf(android.system.OsConstants._SC_PAGESIZE)).append('\n');
        sb.append("\n== 原生端足跡（pob-trace.txt）==\n");
        sb.append(read(new File(getFilesDir(), "pob-trace.txt"), 6000));
        if (Build.VERSION.SDK_INT >= 30) {
            sb.append("\n== 上次結束原因（ApplicationExitInfo）==\n");
            try {
                List<ApplicationExitInfo> l = am.getHistoricalProcessExitReasons(getPackageName(), 0, 5);
                for (ApplicationExitInfo e : l) {
                    sb.append(e.getProcessName()).append(" reason=").append(e.getReason()).append(" status=").append(e.getStatus())
                      .append(" desc=").append(e.getDescription()).append(" t=").append(e.getTimestamp()).append('\n');
                }
            } catch (Throwable t) { sb.append("n/a ").append(t).append('\n'); }
        }
        sb.append("\n== logcat（本程式）==\n");
        sb.append(logcat());
        return sb.toString();
    }

    private String read(File f, int max) {
        if (!f.exists()) return "(沒有檔案：原生程式碼還沒執行到寫第一行)\n";
        try (BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(f)))) {
            StringBuilder sb = new StringBuilder(); String s;
            while ((s = r.readLine()) != null) sb.append(s).append('\n');
            return sb.length() > max ? sb.substring(sb.length() - max) : sb.toString();
        } catch (Throwable t) { return "read failed " + t + "\n"; }
    }

    private String logcat() {
        try {
            Process p = new ProcessBuilder("logcat", "-d", "-t", "400", "-v", "threadtime").redirectErrorStream(true).start();
            StringBuilder sb = new StringBuilder();
            try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()))) {
                String s;
                while ((s = r.readLine()) != null) {
                    if (s.contains("PobBench") || s.contains("AndroidRuntime") || s.contains("DEBUG") || s.contains("libc")
                        || s.contains("rusty") || s.contains("linker") || s.contains("panic") || s.contains("Fatal")
                        || s.contains("tw.poepocket.pobbench") || s.contains("vulkan") || s.contains("wgpu") || s.contains("EGL"))
                        sb.append(s).append('\n');
                }
            }
            return sb.length() == 0 ? "(沒有相關紀錄)\n" : (sb.length() > 14000 ? sb.substring(sb.length() - 14000) : sb.toString());
        } catch (Throwable t) { return "logcat failed " + t + "\n"; }
    }

    /**
     * 私人語言包資料夾的切換與復原（Work #7241484951 P2：staging、上次可用版本、兩次 rename 之間中止也能復原）。
     * 只用 File，JVM 可測（tests/PobPackDirsCheck）。目前生效的永遠是 lang-user；lang-user.prev 是上一個可用版本。
     */
    static final class PackDirs {
        static final String CUR = "lang-user", NEW = "lang-user.new", OLD = "lang-user.old", SWAP = "lang-user.swap", PREV = "lang-user.prev";

        private PackDirs() {}

        /**
         * Swap in a checked, fully written {@code lang-user.new}: lang-user → .old, .new → lang-user, then the replaced pack becomes
         * .prev. Throws (nothing changed) when a rename fails.
         */
        static void activate(File files) throws Exception {
            File nw = new File(files, NEW), cur = new File(files, CUR), old = new File(files, OLD);
            if (!new File(nw, "MANIFEST.json").isFile()) throw new Exception("暫存的語言包不完整");
            deleteDir(old);
            if (cur.exists() && !cur.renameTo(old)) throw new Exception("無法替換舊語言包");
            if (!nw.renameTo(cur)) { if (old.exists()) old.renameTo(cur); throw new Exception("無法啟用新語言包"); }
            keepAsPrevious(files, old);
        }

        /** The current pack and the previous one change places (so it can be undone); null = done, else why nothing changed. */
        static String swapWithPrevious(File files) {
            File cur = new File(files, CUR), prev = new File(files, PREV), swap = new File(files, SWAP);
            if (!prev.isDirectory()) return "沒有上一版語言包";
            deleteDir(swap);
            if (cur.exists() && !cur.renameTo(swap)) return "回復失敗：無法移開目前的語言包（沒有改動）";
            if (!prev.renameTo(cur)) { if (swap.exists()) swap.renameTo(cur); return "回復失敗（沒有改動）"; }
            if (swap.exists() && !swap.renameTo(prev)) deleteDir(swap);
            return null;
        }

        /** Remove the current pack; it becomes the previous one (回復上一版 brings it back). */
        static void removeCurrent(File files) {
            File cur = new File(files, CUR), prev = new File(files, PREV);
            if (!cur.isDirectory()) return;
            deleteDir(prev);
            if (!cur.renameTo(prev)) deleteDir(cur);
        }

        /**
         * After a stop between two renames there is no lang-user: put back a complete one. Import interrupted ⇒ the checked .new
         * (complete = has MANIFEST.json), else .old; restore interrupted ⇒ undo with .swap. Then tidy leftovers. Never guesses
         * from partial files.
         */
        static void recover(File files, java.util.function.Consumer<String> trace) {
            File cur = new File(files, CUR), nw = new File(files, NEW), old = new File(files, OLD), swap = new File(files, SWAP), prev = new File(files, PREV);
            if (!cur.isDirectory()) {
                if (swap.isDirectory() && swap.renameTo(cur)) trace.accept("language pack recovered (restore interrupted)");
                else if (new File(nw, "MANIFEST.json").isFile() && nw.renameTo(cur)) trace.accept("language pack recovered (import interrupted, new pack kept)");
                else if (old.isDirectory() && old.renameTo(cur)) trace.accept("language pack recovered (import interrupted, old pack kept)");
            }
            if (cur.isDirectory()) {
                deleteDir(nw);
                if (old.isDirectory()) keepAsPrevious(files, old);
                if (swap.isDirectory()) { if (!prev.isDirectory()) swap.renameTo(prev); else deleteDir(swap); }
            } else deleteDir(nw);   // an incomplete .new is never used
        }

        private static void keepAsPrevious(File files, File replaced) {
            if (!replaced.exists()) return;
            File prev = new File(files, PREV);
            deleteDir(prev);
            if (!replaced.renameTo(prev)) deleteDir(replaced);
        }

        static void deleteDir(File d) {
            File[] kids = d.listFiles();
            if (kids != null) for (File k : kids) { if (k.isDirectory()) deleteDir(k); else k.delete(); }
            d.delete();
        }
    }
}
