package tw.poepocket.quickprice;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * 一次查詢的全部條件。每次按「查詢」都重新建立一個全新的 Plan，
 * 不會留下上一筆的任何條件。
 *
 * 流程：Gemini 回傳 JSON → fromGemini() → applyRules()（套用永久記憶）
 *       → resolve()（對照台服官方字庫表取得代碼）→ tradeQuery()（交易市集查詢）。
 */
final class Plan {

    /** 交易市集的物品類別（只在沒有指定裝備名稱時使用）。 */
    static final Map<String, String> CATEGORIES = new LinkedHashMap<>();
    static {
        String[][] list = {
            {"accessory.ring", "戒指"}, {"accessory.amulet", "項鍊"}, {"accessory.belt", "腰帶"},
            {"armour.chest", "胸甲"}, {"armour.helmet", "頭盔"}, {"armour.gloves", "手套"},
            {"armour.boots", "鞋子"}, {"armour.shield", "盾"}, {"armour.quiver", "箭袋"},
            {"jewel", "珠寶"}, {"jewel.abyss", "深淵珠寶"}, {"jewel.cluster", "星團珠寶"},
            {"flask", "藥劑"}, {"weapon.bow", "弓"}, {"weapon.wand", "法杖"}, {"weapon.staff", "長杖"},
            {"weapon.warstaff", "戰杖"}, {"weapon.claw", "爪"}, {"weapon.dagger", "匕首"},
            {"weapon.runedagger", "符文匕首"}, {"weapon.sceptre", "權杖"},
            {"weapon.onesword", "單手劍"}, {"weapon.twosword", "雙手劍"},
            {"weapon.oneaxe", "單手斧"}, {"weapon.twoaxe", "雙手斧"},
            {"weapon.onemace", "單手錘"}, {"weapon.twomace", "雙手錘"}};
        for (String[] c : list) CATEGORIES.put(c[0], c[1]);
    }

    static final String[] TYPES = {"explicit", "implicit", "pseudo", "enchant", "fractured", "crafted"};

    static String typeLabel(String type) {
        switch (type == null ? "" : type) {
            case "implicit": return "瓦詞／隱性";
            case "pseudo": return "總計";
            case "enchant": return "附魔";
            case "fractured": return "破裂";
            case "crafted": return "工藝";
            default: return "一般詞綴";
        }
    }

    static String currencyLabel(String currency) {
        switch (currency == null ? "" : currency) {
            case "divine": return "神聖石";
            case "chaos": return "混沌石";
            case "exalted": return "崇高石";
            default: return currency == null ? "" : currency;
        }
    }

    /** 裝備名稱。 */
    static final class ItemPick {
        String asked;           // Gemini 或記憶給的名稱
        String source;          // 玩家原文中的寫法
        Dictionary.Item found;  // 字庫表裡的那一筆
        boolean exact;          // 一字不差（否則是近似，需要使用者確認）
        boolean fromMemory;
    }

    /** 一條詞綴條件。 */
    static final class Condition {
        String type = "explicit";
        String asked;
        String source;
        Double min, max;
        Dictionary.Stat found;
        boolean exact;
        boolean fromMemory;

        String id() { return found == null ? null : found.idFor(type); }
        /** 實際送出的類型（字庫表沒有該類型代碼時會退回一般詞綴）。 */
        String usedType() {
            String id = id();
            return id == null ? type : id.substring(0, id.indexOf('.'));
        }
    }

    final String input;
    ItemPick item;
    String category;
    final List<Condition> conditions = new ArrayList<>();
    Boolean corrupted;
    Integer links;
    Double maxPrice;
    String currency;

    Plan(String input) { this.input = input; }

    // ---------- 1. 讀 Gemini 的回覆 ----------

    static Plan fromGemini(String input, String reply) throws JSONException {
        String text = reply.trim();
        int start = text.indexOf('{'), end = text.lastIndexOf('}');
        if (start < 0 || end < start) throw new JSONException("Gemini 沒有回傳 JSON");
        JSONObject o = new JSONObject(text.substring(start, end + 1));
        Plan plan = new Plan(input);
        JSONObject item = o.optJSONObject("item");
        if (item != null && !item.optString("name").trim().isEmpty()) {
            plan.item = new ItemPick();
            plan.item.asked = item.optString("name").trim();
            plan.item.source = item.optString("source").trim();
        }
        String cat = o.optString("category", "");
        if (CATEGORIES.containsKey(cat)) plan.category = cat;
        JSONArray list = o.optJSONArray("conditions");
        for (int i = 0; list != null && i < list.length() && i < 12; i++) {
            JSONObject c = list.optJSONObject(i);
            if (c == null || c.optString("text").trim().isEmpty()) continue;
            Condition cond = new Condition();
            cond.asked = c.optString("text").trim();
            cond.source = c.optString("source").trim();
            String type = c.optString("type", "explicit");
            cond.type = java.util.Arrays.asList(TYPES).contains(type) ? type : "explicit";
            cond.min = number(c, "min");
            cond.max = number(c, "max");
            plan.conditions.add(cond);
        }
        if (o.has("corrupted") && !o.isNull("corrupted")) plan.corrupted = o.optBoolean("corrupted");
        Double links = number(o, "links");
        if (links != null && links >= 1 && links <= 6) plan.links = links.intValue();
        plan.maxPrice = number(o, "maxPrice");
        if (plan.maxPrice != null && plan.maxPrice <= 0) plan.maxPrice = null;
        String cur = o.optString("currency", "").toLowerCase(Locale.ROOT);
        plan.currency = cur.matches("divine|chaos|exalted") ? cur : (plan.maxPrice == null ? null : "chaos");
        return plan;
    }

    private static Double number(JSONObject o, String key) {
        if (!o.has(key) || o.isNull(key)) return null;
        double v = o.optDouble(key, Double.NaN);
        return Double.isNaN(v) ? null : v;
    }

    // ---------- 2. 套用永久記憶（優先於 Gemini） ----------

    void applyRules(List<Rule> rules) {
        String said = Dictionary.nameKey(input);
        for (Rule rule : rules) {
            String key = rule.key();
            if (key.isEmpty() || !said.contains(key)) continue;
            if (Rule.ITEM.equals(rule.kind)) {
                if (item == null) { item = new ItemPick(); }
                item.asked = rule.target;
                item.source = rule.source;
                item.fromMemory = true;
                continue;
            }
            Condition hit = null;
            for (Condition c : conditions) {
                String src = Dictionary.nameKey(c.source);
                if (!src.isEmpty() && (src.contains(key) || key.contains(src))) { hit = c; break; }
            }
            if (hit == null) {
                for (Condition c : conditions)
                    if (Dictionary.statKey(c.asked).equals(Dictionary.statKey(rule.target))) { hit = c; break; }
            }
            if (hit == null) { hit = new Condition(); conditions.add(hit); }
            hit.asked = rule.target;
            hit.source = rule.source;
            if (!rule.type.isEmpty()) hit.type = rule.type;
            hit.fromMemory = true;
        }
    }

    // ---------- 3. 對照台服官方字庫表 ----------

    void resolve(Dictionary dict) {
        if (item != null) resolveItem(item, dict);
        for (Condition c : conditions) resolveCondition(c, dict);
    }

    static void resolveItem(ItemPick pick, Dictionary dict) {
        pick.found = dict.exactItem(pick.asked);
        pick.exact = pick.found != null;
        if (pick.found == null) {
            List<Dictionary.Item> near = dict.searchItems(pick.asked, 1);
            pick.found = near.isEmpty() ? null : near.get(0);
        }
    }

    static void resolveCondition(Condition c, Dictionary dict) {
        c.found = dict.exactStat(c.asked, c.type);
        c.exact = c.found != null;
        if (c.found == null) {
            List<Dictionary.Stat> near = dict.searchStats(c.asked, 1);
            c.found = near.isEmpty() ? null : near.get(0);
        }
    }

    boolean isEmpty() {
        return (item == null || item.found == null) && category == null && conditions.isEmpty();
    }

    // ---------- 4. 組成官方交易市集的查詢 ----------

    /**
     * @param taiwan  true＝台服（用中文名稱），false＝國際服（用英文名稱）
     * @param status  securable＝直購、available＝全部可交易、online＝線上
     */
    JSONObject tradeQuery(boolean taiwan, String status) throws JSONException {
        JSONObject query = new JSONObject().put("status", new JSONObject().put("option", status));
        if (item != null && item.found != null) {
            Dictionary.Item it = item.found;
            if ("unique".equals(it.kind)) {
                query.put("name", taiwan ? it.name : it.english);
                String base = taiwan ? it.baseName : it.baseEnglish;
                if (!base.isEmpty()) query.put("type", base);
            } else {
                query.put("type", taiwan ? it.name : it.english);
            }
        }
        JSONArray filters = new JSONArray();
        for (Condition c : conditions) {
            if (c.id() == null) continue;
            JSONObject f = new JSONObject().put("id", c.id()).put("disabled", false);
            JSONObject value = new JSONObject();
            if (c.min != null) value.put("min", c.min);
            if (c.max != null) value.put("max", c.max);
            if (value.length() > 0) f.put("value", value);
            filters.put(f);
        }
        query.put("stats", new JSONArray().put(new JSONObject().put("type", "and").put("filters", filters)));

        JSONObject groups = new JSONObject();
        if (category != null && (item == null || item.found == null))
            groups.put("type_filters", wrap("category", new JSONObject().put("option", category)));
        if (links != null)
            groups.put("socket_filters", wrap("links", new JSONObject().put("min", links)));
        if (corrupted != null)
            groups.put("misc_filters", wrap("corrupted", new JSONObject().put("option", corrupted.toString())));
        if (maxPrice != null)
            groups.put("trade_filters", wrap("price", new JSONObject().put("max", maxPrice).put("option", currency)));
        if (groups.length() > 0) query.put("filters", groups);
        return new JSONObject().put("query", query).put("sort", new JSONObject().put("price", "asc"));
    }

    private static JSONObject wrap(String name, JSONObject value) throws JSONException {
        return new JSONObject().put("filters", new JSONObject().put(name, value));
    }

    static String number(Double v) {
        if (v == null) return "";
        return v == Math.rint(v) ? String.valueOf(v.longValue()) : String.valueOf(v);
    }

    /** 條件的白話說明，例如「腐化之血對你沒有影響」或「# 最大生命（至少 80）」。 */
    static String describe(Condition c) {
        String text = c.found != null ? c.found.text : c.asked;
        String range = "";
        if (c.min != null && c.max != null) range = number(c.min) + "～" + number(c.max);
        else if (c.min != null) range = "至少 " + number(c.min);
        else if (c.max != null) range = "最多 " + number(c.max);
        return text + (range.isEmpty() ? "" : "（" + range + "）");
    }
}
