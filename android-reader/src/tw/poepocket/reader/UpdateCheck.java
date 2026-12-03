package tw.poepocket.reader;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * 「設定 → 版本與更新 → 檢查更新」：讀 GitHub 倉庫 asd8534140/exile-reader 的發布版（含測試版），
 * 找出比目前新的查閱器 APK（POE-Reader-Float-*.apk；PobBench 的不算）。
 * 倉庫是私人的：沒有權杖時 GitHub 回 404，畫面改成「用瀏覽器開發布頁」。權杖只送到 api.github.com。
 */
final class UpdateCheck {
    static final String REPO = "asd8534140/exile-reader";
    static final String RELEASES_PAGE = "https://github.com/" + REPO + "/releases";
    private static final String API = "https://api.github.com/repos/" + REPO;

    /** 找到的新版。 */
    static final class Release {
        String tag, name, notes, assetName, browserUrl;
        long assetId, size;
        boolean prerelease;
        int[] version;
        String versionText() { return join(version); }
    }

    /** 沒有權限（私人倉庫、權杖不對）。 */
    static final class NoAccess extends IOException {
        NoAccess(String message) { super(message); }
    }

    private UpdateCheck() {}

    /** 「v1.29.3-test.abc」「1.29.2」→ {1,29,3}；讀不到回 null。 */
    static int[] version(String text) {
        Matcher m = Pattern.compile("(\\d+)\\.(\\d+)(?:\\.(\\d+))?").matcher(text == null ? "" : text);
        if (!m.find()) return null;
        return new int[]{Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)), m.group(3) == null ? 0 : Integer.parseInt(m.group(3))};
    }

    static int compare(int[] a, int[] b) {
        for (int i = 0; i < 3; i++) if (a[i] != b[i]) return Integer.compare(a[i], b[i]);
        return 0;
    }

    static String join(int[] v) { return v == null ? "?" : v[0] + "." + v[1] + "." + v[2]; }

    /** 發布清單裡最新的查閱器 APK（含測試版）；比 current 新才回傳，否則 null。 */
    static Release newest(JSONArray releases, String current) {
        int[] mine = version(current);
        Release best = null;
        for (int i = 0; i < releases.length(); i++) {
            JSONObject r = releases.optJSONObject(i);
            if (r == null || r.optBoolean("draft")) continue;
            String tag = r.optString("tag_name");
            if (!tag.startsWith("v")) continue;   // pobbench-*、quickprice-* 不是查閱器
            int[] v = version(tag);
            if (v == null) continue;
            JSONArray assets = r.optJSONArray("assets");
            JSONObject apk = null;
            for (int k = 0; assets != null && k < assets.length(); k++) {
                JSONObject a = assets.optJSONObject(k);
                String n = a == null ? "" : a.optString("name");
                if (n.startsWith("POE-Reader-Float") && n.endsWith(".apk")) { apk = a; break; }
            }
            if (apk == null) continue;
            if (best != null && compare(v, best.version) <= 0) continue;
            Release found = new Release();
            found.tag = tag; found.version = v; found.name = r.optString("name", tag);
            found.notes = r.optString("body"); found.prerelease = r.optBoolean("prerelease");
            found.assetName = apk.optString("name"); found.assetId = apk.optLong("id"); found.size = apk.optLong("size");
            found.browserUrl = apk.optString("browser_download_url");
            best = found;
        }
        if (best == null || mine == null || compare(best.version, mine) <= 0) return null;
        return best;
    }

    /** 讀發布清單（最近 30 筆）。 */
    static JSONArray releases(String token) throws IOException, JSONException {
        HttpURLConnection c = open(API + "/releases?per_page=30", token, "application/vnd.github+json");
        try {
            int code = c.getResponseCode();
            if (code == 404 || code == 401 || code == 403) throw new NoAccess(token == null || token.isEmpty()
                ? "倉庫是私人的，App 沒有讀取權限。" : "GitHub 權杖沒有權限或已失效（" + code + "）。");
            if (code != 200) throw new IOException("GitHub 回應 " + code);
            return new JSONArray(read(c.getInputStream(), 3_000_000));
        } finally { c.disconnect(); }
    }

    /** 下載 APK 到 dest（有權杖走 API；GitHub 會轉到一次性的下載網址，那一段不帶權杖）。 */
    static void download(Release release, String token, File dest, java.util.function.LongConsumer progress) throws IOException {
        HttpURLConnection c = open(API + "/releases/assets/" + release.assetId, token, "application/octet-stream");
        c.setInstanceFollowRedirects(false);
        int code = c.getResponseCode();
        if (code == 301 || code == 302 || code == 307) {
            String next = c.getHeaderField("Location");
            c.disconnect();
            if (next == null || !next.startsWith("https://")) throw new IOException("下載網址不對");
            c = (HttpURLConnection) new URL(next).openConnection();
            c.setConnectTimeout(15000); c.setReadTimeout(60000);
            code = c.getResponseCode();
        }
        if (code == 404 || code == 401 || code == 403) { c.disconnect(); throw new NoAccess("沒有下載權限（" + code + "）。"); }
        if (code != 200) { c.disconnect(); throw new IOException("下載失敗（" + code + "）"); }
        try (InputStream in = c.getInputStream(); OutputStream out = new FileOutputStream(dest)) {
            byte[] buf = new byte[65536];
            long total = 0;
            for (int n; (n = in.read(buf)) != -1; ) {
                out.write(buf, 0, n);
                total += n;
                if (total > 300_000_000L) throw new IOException("檔案太大");
                if (progress != null) progress.accept(total);
            }
        } finally { c.disconnect(); }
        if (release.size > 0 && dest.length() != release.size) throw new IOException("下載不完整，請再試一次");
    }

    private static HttpURLConnection open(String url, String token, String accept) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(10000);
        c.setReadTimeout(30000);
        c.setRequestProperty("Accept", accept);
        c.setRequestProperty("User-Agent", "PoeReader-update/2.0");
        c.setRequestProperty("X-GitHub-Api-Version", "2022-11-28");
        if (token != null && !token.isEmpty()) c.setRequestProperty("Authorization", "Bearer " + token.trim());
        return c;
    }

    private static String read(InputStream in, int limit) throws IOException {
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        byte[] chunk = new byte[16384];
        for (int n; (n = in.read(chunk)) != -1; ) {
            buf.write(chunk, 0, n);
            if (buf.size() > limit) throw new IOException("回應過大");
        }
        return buf.toString("UTF-8");
    }
}
