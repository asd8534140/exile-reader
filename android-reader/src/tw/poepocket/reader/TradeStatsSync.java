package tw.poepocket.reader;

import android.content.Context;
import android.content.SharedPreferences;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import org.json.JSONObject;

/**
 * 官方交易市集完整詞綴庫（國際服英文＋台服繁中，用同一套官方編號配對）的「免重裝自動同步」：
 * GitHub Actions 每週從官方抓好放在公開倉庫 android-reader/assets/remote/trade-stats.*；App 啟動時在背景
 * 比版本，新的才下載，SHA-256 對得上才換上（存在 App 私人資料夾）。失敗就照用手上的（App 內附的那份）。
 * 只讀資料，不下載程式碼。只有截圖查價用它，幫我買不受影響。
 */
final class TradeStatsSync {
    private static final String BASE = "https://raw.githubusercontent.com/" + UpdateCheck.REPO + "/";
    private static final String[] BRANCHES = {"ccr-91b85b83-2czs2d", "main"};
    private static final String PATH = "/android-reader/assets/remote/";
    private static final String DATA = "trade-stats.tsv.gz", MANIFEST = "trade-stats.json";
    private static final int MAX_BYTES = 8 * 1024 * 1024;
    private static volatile boolean started;

    private TradeStatsSync() {}

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("trade_stats_sync", Context.MODE_PRIVATE);
    }

    /** App 啟動時呼叫一次：背景檢查倉庫有沒有新版。 */
    static void start(Context context) {
        if (started) return;
        started = true;
        Context app = context.getApplicationContext();
        new Thread(() -> {
            try { refresh(app); } catch (Throwable ignored) { }
        }, "trade-stats-sync").start();
    }

    /** 手上最新的版本：下載過的（驗證過）或 App 內附的。 */
    static String[] current(Context context) {
        String bundled = "", stored = "";
        try (InputStream in = context.getAssets().open("remote/" + MANIFEST)) { bundled = new JSONObject(read(in, 4096)).optString("version"); } catch (Exception ignored) { }
        File m = new File(context.getFilesDir(), MANIFEST), d = new File(context.getFilesDir(), DATA);
        if (m.isFile() && d.isFile()) try (InputStream in = new FileInputStream(m)) { stored = new JSONObject(read(in, 4096)).optString("version"); } catch (Exception ignored) { }
        return stored.compareTo(bundled) > 0 ? new String[]{stored, "file"} : new String[]{bundled, "asset"};
    }

    /** 把官方清單載進兩份字庫（截圖查價用）；同一版本不重讀。讀不到就算了（照用 App 內建字庫）。 */
    static void apply(Context context, OfficialTerms zh, OfficialTerms en) {
        String[] use = current(context);
        if (use[0].isEmpty()) return;
        try (InputStream in = use[1].equals("file") ? new FileInputStream(new File(context.getFilesDir(), DATA))
                : AssetStreams.open(context.getAssets(), "remote/" + DATA)) {
            OfficialTerms.addOfficial(zh, en, in, use[0]);
        } catch (Exception | OutOfMemoryError ignored) {
            if (use[1].equals("file")) {   // 下載的那份壞了：刪掉，下次用 App 內附的
                new File(context.getFilesDir(), DATA).delete();
                new File(context.getFilesDir(), MANIFEST).delete();
            }
        }
    }

    static void refresh(Context context) {
        SharedPreferences p = prefs(context);
        String result = "沒有連上";
        for (String branch : BRANCHES) {
            try {
                String manifestText = get(BASE + branch + PATH + MANIFEST, 4096);
                JSONObject manifest = new JSONObject(manifestText);
                String version = manifest.optString("version"), sha = manifest.optString("sha256");
                if (version.isEmpty() || sha.length() != 64) { result = "清單格式不對"; continue; }
                if (version.compareTo(current(context)[0]) <= 0) { result = "已是最新（" + current(context)[0] + "）"; break; }
                byte[] data = getBytes(BASE + branch + PATH + DATA, MAX_BYTES);
                if (!sha.equalsIgnoreCase(hex(java.security.MessageDigest.getInstance("SHA-256").digest(data)))) { result = "下載內容驗證失敗"; continue; }
                File tmp = new File(context.getFilesDir(), DATA + ".tmp");
                try (FileOutputStream out = new FileOutputStream(tmp)) { out.write(data); }
                if (!tmp.renameTo(new File(context.getFilesDir(), DATA))) throw new IOException("存檔失敗");
                try (FileOutputStream out = new FileOutputStream(new File(context.getFilesDir(), MANIFEST))) { out.write(manifestText.getBytes(StandardCharsets.UTF_8)); }
                result = "已更新到 " + version + "（" + manifest.optInt("count") + " 條）";
                break;
            } catch (Exception error) {
                result = "同步失敗：" + (error.getMessage() == null ? error.getClass().getSimpleName() : error.getMessage());
            }
        }
        p.edit().putString("last_result", result).putLong("last_time", System.currentTimeMillis()).apply();
    }

    /** 給「版本與更新」頁看的一行狀態。 */
    static String status(Context context) {
        SharedPreferences p = prefs(context);
        long when = p.getLong("last_time", 0);
        String time = when == 0 ? "還沒同步過" : android.text.format.DateFormat.format("MM/dd HH:mm", when) + " " + p.getString("last_result", "");
        return "官方詞綴庫版本：" + current(context)[0] + "（上次同步：" + time + "）";
    }

    private static String get(String url, int max) throws IOException { return new String(getBytes(url, max), StandardCharsets.UTF_8); }

    private static byte[] getBytes(String url, int max) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        try {
            c.setConnectTimeout(8000);
            c.setReadTimeout(20000);
            c.setRequestProperty("User-Agent", "PoeReader-tradestats/1.0");
            if (c.getResponseCode() != 200) throw new IOException("倉庫回應 " + c.getResponseCode());
            try (InputStream in = c.getInputStream()) { return readBytes(in, max); }
        } finally { c.disconnect(); }
    }

    private static String read(InputStream in, int max) throws IOException { return new String(readBytes(in, max), StandardCharsets.UTF_8); }

    private static byte[] readBytes(InputStream in, int max) throws IOException {
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        byte[] chunk = new byte[16384];
        for (int n; (n = in.read(chunk)) != -1; ) {
            buf.write(chunk, 0, n);
            if (buf.size() > max) throw new IOException("檔案太大");
        }
        return buf.toByteArray();
    }

    private static String hex(byte[] b) {
        StringBuilder s = new StringBuilder();
        for (byte x : b) s.append(String.format(java.util.Locale.ROOT, "%02x", x));
        return s.toString();
    }
}
