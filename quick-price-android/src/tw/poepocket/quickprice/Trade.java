package tw.poepocket.quickprice;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** 官方交易市集：取得賽季、送出查詢、讀最低的幾筆直購價。 */
final class Trade {

    static String site(boolean taiwan) {
        return taiwan ? "https://pathofexile.tw" : "https://www.pathofexile.com";
    }

    /** 查詢結果：市集網址、總筆數、最便宜的幾筆價格。 */
    static final class Result {
        String url;
        int total;
        final List<String> prices = new ArrayList<>();
    }

    private final boolean taiwan;
    private final String userAgent;

    Trade(boolean taiwan, String userAgent) {
        this.taiwan = taiwan;
        this.userAgent = userAgent;
    }

    /** 自動挑目前的挑戰賽季（排除標準、專家、獨立、無情）；拿不到就用 Standard。 */
    String currentLeague() {
        try {
            JSONArray list = new JSONObject(get(site(taiwan) + "/api/trade/data/leagues")).optJSONArray("result");
            for (int i = 0; list != null && i < list.length(); i++) {
                JSONObject l = list.getJSONObject(i);
                String id = l.optString("id");
                String realm = l.optString("realm", "pc");
                if (!realm.equals("pc") || id.isEmpty()) continue;
                if (!id.toLowerCase(Locale.ROOT).matches(".*(standard|hardcore|ssf|ruthless|\\bhc\\b).*")) return id;
            }
        } catch (Exception ignored) { }
        return "Standard";
    }

    /** 不經過 API、直接把條件放在網址裡開啟市集（API 失敗時的備援）。 */
    static String directUrl(boolean taiwan, String league, JSONObject body) {
        return site(taiwan) + "/trade/search/" + encode(league) + "?q=" + encode(body.toString());
    }

    /** 送出查詢並讀出最便宜的 10 筆價格。 */
    Result search(String league, JSONObject body) throws IOException, JSONException {
        String base = site(taiwan) + "/api/trade/search/" + encode(league);
        JSONObject found = new JSONObject(post(base, body.toString()));
        Result r = new Result();
        r.total = found.optInt("total");
        String id = found.optString("id");
        r.url = site(taiwan) + "/trade/search/" + encode(league) + "/" + id;
        JSONArray ids = found.optJSONArray("result");
        if (ids == null || ids.length() == 0) return r;
        StringBuilder first = new StringBuilder();
        for (int i = 0; i < ids.length() && i < 10; i++) first.append(i == 0 ? "" : ",").append(ids.getString(i));
        JSONArray rows = new JSONObject(get(site(taiwan) + "/api/trade/fetch/" + first + "?query=" + encode(id))).optJSONArray("result");
        for (int i = 0; rows != null && i < rows.length(); i++) {
            JSONObject row = rows.optJSONObject(i);
            JSONObject price = row == null ? null : row.optJSONObject("listing") == null ? null : row.getJSONObject("listing").optJSONObject("price");
            if (price == null) continue;
            r.prices.add(Plan.number(price.optDouble("amount")) + " " + Plan.currencyLabel(price.optString("currency")));
        }
        return r;
    }

    private String get(String address) throws IOException { return send(address, null); }
    private String post(String address, String body) throws IOException { return send(address, body); }

    private String send(String address, String body) throws IOException {
        HttpURLConnection http = (HttpURLConnection) new URL(address).openConnection();
        try {
            http.setConnectTimeout(10000);
            http.setReadTimeout(20000);
            http.setInstanceFollowRedirects(false);
            http.setRequestProperty("User-Agent", userAgent);
            http.setRequestProperty("Accept", "application/json");
            if (body != null) {
                byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
                http.setRequestMethod("POST");
                http.setRequestProperty("Content-Type", "application/json");
                http.setDoOutput(true);
                http.setFixedLengthStreamingMode(bytes.length);
                try (OutputStream out = http.getOutputStream()) { out.write(bytes); }
            }
            int status = http.getResponseCode();
            if (status == 429) throw new IOException("市集限制查詢頻率，請稍等一下再試。");
            if (status != 200) throw new IOException("市集回應錯誤（" + status + "）。");
            try (InputStream in = http.getInputStream()) { return Gemini.read(in); }
        } finally { http.disconnect(); }
    }

    static String encode(String value) {
        try { return URLEncoder.encode(value, "UTF-8").replace("+", "%20"); }
        catch (java.io.UnsupportedEncodingException impossible) { throw new AssertionError(impossible); }
    }
}
