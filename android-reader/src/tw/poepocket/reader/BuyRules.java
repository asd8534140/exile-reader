package tw.poepocket.reader;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * 買裝規則與詞庫（assets/remote/buy-rules.json；公開倉庫裡同一個檔案會在 App 啟動時自動同步，見 {@link RemoteRules}）。
 * 只是資料：共用寫法、全抗用字、永恆珠寶將領、口語字、給 Gemini 的額外規則。讀不懂的檔案一律不用，保留原本的規則。純 Java。
 */
final class BuyRules {
    static final int SCHEMA = 1;
    /** 單一檔案上限（防止拿到奇怪的大檔案）。 */
    static final int MAX_BYTES = 512 * 1024;

    final String version;
    final List<SearchMemory.Rule> rules;
    final List<String> allElementalWords, fillers, prompt;
    final String[][] timeless;

    private BuyRules(String version, List<SearchMemory.Rule> rules, List<String> allElementalWords, List<String> fillers,
                     List<String> prompt, String[][] timeless) {
        this.version = version; this.rules = rules; this.allElementalWords = allElementalWords;
        this.fillers = fillers; this.prompt = prompt; this.timeless = timeless;
    }

    private static volatile BuyRules current;

    static BuyRules current() {
        BuyRules c = current;
        if (c == null) current = c = defaults();
        return c;
    }

    static void use(BuyRules rules) { if (rules != null) current = rules; }

    /** 解析；格式不對丟 JSONException（呼叫端保留原本的規則）。 */
    static BuyRules parse(String json) throws JSONException {
        if (json == null || json.length() > MAX_BYTES) throw new JSONException("檔案太大或是空的");
        JSONObject o = new JSONObject(json);
        if (o.optInt("schema") != SCHEMA) throw new JSONException("不認得的格式版本 " + o.optInt("schema"));
        String version = o.optString("version").trim();
        if (version.isEmpty()) throw new JSONException("沒有 version");
        List<SearchMemory.Rule> rules = new ArrayList<>();
        JSONArray list = o.optJSONArray("rules");
        for (int i = 0; list != null && i < list.length() && i < 5000; i++) {
            JSONObject r = list.getJSONObject(i);
            String kind = r.optString("kind", SearchMemory.Rule.STAT);
            if (!kind.equals(SearchMemory.Rule.STAT) && !kind.equals(SearchMemory.Rule.ITEM)) continue;
            String source = r.optString("source").trim(), target = r.optString("target").trim();
            if (source.isEmpty() || target.isEmpty() || target.startsWith("@")) continue;
            rules.add(new SearchMemory.Rule(source, target, kind, r.optString("type", "")));
        }
        List<String[]> leaders = new ArrayList<>();
        JSONArray tl = o.optJSONArray("timeless");
        for (int i = 0; tl != null && i < tl.length() && i < 200; i++) {
            JSONArray row = tl.getJSONArray(i);
            if (row.length() < 3 || !row.getString(0).matches("[a-z]{2,20}")) continue;
            String[] r = new String[row.length()];
            for (int k = 0; k < r.length; k++) r[k] = row.getString(k);
            leaders.add(r);
        }
        return new BuyRules(version, Collections.unmodifiableList(rules), words(o, "allElementalWords"), words(o, "fillers"),
            words(o, "prompt"), leaders.isEmpty() ? DEFAULT_TIMELESS : leaders.toArray(new String[0][]));
    }

    private static List<String> words(JSONObject o, String key) throws JSONException {
        List<String> out = new ArrayList<>();
        JSONArray a = o.optJSONArray(key);
        for (int i = 0; a != null && i < a.length() && i < 500; i++) {
            String w = a.getString(i).trim();
            if (!w.isEmpty() && w.length() <= 400) out.add(w);
        }
        return Collections.unmodifiableList(out);
    }

    /** 版本比較（「2026-12-03.2」這種字串，逐段比數字）。 */
    static int compareVersion(String a, String b) {
        String[] x = a.split("[^0-9]+"), y = b.split("[^0-9]+");
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            long p = i < x.length && !x[i].isEmpty() ? Long.parseLong(x[i]) : 0, q = i < y.length && !y[i].isEmpty() ? Long.parseLong(y[i]) : 0;
            if (p != q) return Long.compare(p, q);
        }
        return 0;
    }

    /** 個人記憶優先：同一個寫法個人有記，就不用共用的。回傳 個人＋共用。 */
    List<SearchMemory.Rule> withShared(List<SearchMemory.Rule> personal) {
        List<SearchMemory.Rule> out = new ArrayList<>(personal);
        Set<String> mine = new HashSet<>();
        for (SearchMemory.Rule r : personal) mine.add(r.key());
        for (SearchMemory.Rule r : rules) if (!r.key().isEmpty() && mine.add(r.key())) out.add(r);
        return out;
    }

    // 內建的預設值（App 內附的 buy-rules.json 也讀不到時才用）
    static final String[][] DEFAULT_TIMELESS = {
        {"ahuana", "Glorious Vanity", "阿呼阿娜", "Ahuana"}, {"doryani", "Glorious Vanity", "多里亞尼", "Doryani"},
        {"xibaqua", "Glorious Vanity", "賽巴昆", "Xibaqua"},
        {"avarius", "Militant Faith", "伊爾莉斯", "Avarius"}, {"dominus", "Militant Faith", "神主", "Dominus"},
        {"maxarius", "Militant Faith", "瑪薩里歐斯", "Maxarius"},
        {"akoya", "Lethal Pride", "艾古亞", "Akoya"}, {"kaom", "Lethal Pride", "岡姆", "Kaom"}, {"rakiata", "Lethal Pride", "萊基亞塔", "Rakiata"},
        {"cadiro", "Elegant Hubris", "卡迪羅", "Cadiro"}, {"caspiro", "Elegant Hubris", "卡斯皮羅", "Caspiro"},
        {"victario", "Elegant Hubris", "維多里奧", "Victario"},
        {"asenath", "Brutal Restraint", "安賽娜絲", "Asenath"}, {"balbala", "Brutal Restraint", "貝爾巴拉", "巴拉巴", "巴爾巴拉", "Balbala"},
        {"nasima", "Brutal Restraint", "納西瑪", "Nasima"},
        {"medved", "Heroic Tragedy", "梅德偉", "Medved"}, {"uhtred", "Heroic Tragedy", "烏特雷", "Uhtred"}, {"vorana", "Heroic Tragedy", "沃拉娜", "Vorana"},
        {"zorath", "", "澤洛斯", "Zorath"}, {"amanamu", "", "阿姆那姆", "Amanamu"}, {"kurgal", "", "柯戈", "Kurgal"},
        {"tecrod", "", "特克羅德", "Tecrod"}, {"ulaman", "", "烏拉曼", "Ulaman"},
    };
    static final String[] DEFAULT_FILLERS = {"幫我找", "幫我買", "幫我查", "我要買", "我要找", "我想買", "我要", "想買", "要買",
        "要找", "找", "買", "查", "要", "一件", "一個", "一把", "一頂", "一雙", "一條", "一只", "一隻", "一面", "的", "和", "跟", "與", "及", "加", "還有", "有", "帶"};

    static BuyRules defaults() {
        return new BuyRules("內建", Collections.emptyList(), Collections.unmodifiableList(java.util.Arrays.asList("全抗", "三抗")),
            Collections.unmodifiableList(java.util.Arrays.asList(DEFAULT_FILLERS)), Collections.emptyList(), DEFAULT_TIMELESS);
    }
}
