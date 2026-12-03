package tw.poepocket.reader;

import android.content.Context;
import android.content.SharedPreferences;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/**
 * 買裝規則與詞庫「免重裝自動同步」：App 啟動時在背景讀公開倉庫的 android-reader/assets/remote/buy-rules.json，
 * 版本比手上的新、而且格式正確才換上（存在 App 私人資料夾）；失敗或格式不對就照舊用手上的，不影響買裝。
 * 只讀資料（寫法、將領名、口語字、給 Gemini 的額外規則），不下載任何程式碼。每次 App 啟動最多查一次。
 */
final class RemoteRules {
    /** 先找施工分支（測試版都從這裡打包），再找 main。 */
    static final String[] URLS = {
        "https://raw.githubusercontent.com/" + UpdateCheck.REPO + "/ccr-91b85b83-2czs2d/android-reader/assets/remote/buy-rules.json",
        "https://raw.githubusercontent.com/" + UpdateCheck.REPO + "/main/android-reader/assets/remote/buy-rules.json",
    };
    private static final String ASSET = "remote/buy-rules.json", FILE = "buy-rules.json";
    private static volatile boolean loaded, refreshed;

    private RemoteRules() {}

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("remote_rules", Context.MODE_PRIVATE);
    }

    /** 先用手上最新的一份（下載過的或 App 內附的），再在背景檢查倉庫有沒有更新。 */
    static void start(Context context) {
        Context app = context.getApplicationContext();
        loadLocal(app);
        if (refreshed) return;
        refreshed = true;
        new Thread(() -> refresh(app), "buy-rules-sync").start();
    }

    /** 內附 vs 下載過的，用版本新的那一份。 */
    static synchronized void loadLocal(Context context) {
        if (loaded) return;
        loaded = true;
        BuyRules bundled = null, stored = null;
        try (InputStream in = context.getAssets().open(ASSET)) { bundled = BuyRules.parse(read(in)); } catch (Exception ignored) { }
        File file = new File(context.getFilesDir(), FILE);
        if (file.isFile()) try (InputStream in = new java.io.FileInputStream(file)) { stored = BuyRules.parse(read(in)); } catch (Exception ignored) { }
        BuyRules use = stored != null && (bundled == null || BuyRules.compareVersion(stored.version, bundled.version) >= 0) ? stored : bundled;
        BuyRules.use(use);
    }

    static void refresh(Context context) {
        SharedPreferences p = prefs(context);
        String result = "沒有連上";
        for (String url : URLS) {
            try {
                HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
                c.setConnectTimeout(8000);
                c.setReadTimeout(15000);
                c.setRequestProperty("User-Agent", "PoeReader-rules/1.0");
                String etag = p.getString("etag_" + url, "");
                if (!etag.isEmpty()) c.setRequestProperty("If-None-Match", etag);
                int code = c.getResponseCode();
                if (code == 304) { result = "已是最新"; c.disconnect(); break; }
                if (code != 200) { c.disconnect(); result = "倉庫回應 " + code; continue; }
                String body;
                try (InputStream in = c.getInputStream()) { body = read(in); }
                String newEtag = c.getHeaderField("ETag");
                c.disconnect();
                BuyRules fresh = BuyRules.parse(body);   // 格式不對會丟例外：照舊用手上的
                if (BuyRules.compareVersion(fresh.version, BuyRules.current().version) > 0 || "內建".equals(BuyRules.current().version)) {
                    File tmp = new File(context.getFilesDir(), FILE + ".tmp");
                    try (FileOutputStream out = new FileOutputStream(tmp)) { out.write(body.getBytes(StandardCharsets.UTF_8)); }
                    if (!tmp.renameTo(new File(context.getFilesDir(), FILE))) throw new java.io.IOException("存檔失敗");
                    BuyRules.use(fresh);
                    result = "已更新到 " + fresh.version;
                } else result = "已是最新";
                if (newEtag != null) p.edit().putString("etag_" + url, newEtag).apply();
                break;
            } catch (Exception error) {
                result = "同步失敗：" + (error.getMessage() == null ? error.getClass().getSimpleName() : error.getMessage());
            }
        }
        p.edit().putString("last_result", result).putLong("last_time", System.currentTimeMillis()).apply();
    }

    /** 給「版本與更新」頁看的一行狀態。 */
    static String status(Context context) {
        loadLocal(context.getApplicationContext());
        SharedPreferences p = prefs(context);
        long when = p.getLong("last_time", 0);
        String time = when == 0 ? "還沒同步過" : android.text.format.DateFormat.format("MM/dd HH:mm", when) + " " + p.getString("last_result", "");
        return "買裝規則與詞庫版本：" + BuyRules.current().version + "（上次同步：" + time + "）";
    }

    private static String read(InputStream in) throws java.io.IOException {
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        byte[] chunk = new byte[16384];
        for (int n; (n = in.read(chunk)) != -1; ) {
            buf.write(chunk, 0, n);
            if (buf.size() > BuyRules.MAX_BYTES) throw new java.io.IOException("檔案太大");
        }
        return buf.toString("UTF-8");
    }
}
