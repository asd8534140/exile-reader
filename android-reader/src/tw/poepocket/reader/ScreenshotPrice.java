package tw.poepocket.reader;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * 截圖查價第二步：依物品種類分流，組出官方交易網的查詢。和「幫我買」完全分開（不共用狀態、不改它的程式）。
 *   傳奇：名稱＋（6 連）＋汙染＋瓦爾基底詞；一般浮動詞綴列出但預設不勾；逃脫不能、戰亂珠寶這類選單／編號詞綴預設勾選。
 *   技能寶石：名稱＋等級＋品質＋汙染，不看詞綴。
 *   地圖：名稱＋階級＋凋落／凋落蔓延＋汙染（其他特殊屬性列在摘要）。
 *   通貨／碎片／聖甲蟲／命運卡：只用名稱。
 *   稀有（及魔法、普通）裝：部位＋每條詞綴（字庫秒對，對不到的請 AI 從 3～5 個候選裡挑）。
 * 純 Java。
 */
final class ScreenshotPrice {
    static final String UNIQUE = "unique", GEM = "gem", MAP = "map", CURRENCY = "currency", RARE = "rare";

    /** 一條可勾選、可調整的詞綴條件。 */
    static final class Row {
        final TradeFinder.Condition condition;
        final String group;
        boolean on;
        /** 截圖上的原始數值（兩個數字取平均；句子裡沒數字的固定寫法＝官方固定值）；沒有數值是 null。 */
        final Integer original;
        /** 反向寫法（交易站上是負數上限）。 */
        final boolean negative;
        /** 一開始就有上下限（戰亂珠寶編號：最小＝最大），不套用「降一成」。 */
        final boolean exact;
        /** 原文裡沒有數字的固定效果（例如「Sap Enemies when you Block their Damage」）：只查有沒有這條，不填數值。 */
        final boolean fixedText;
        /** 這個基底＋勢力下的 T 階（T1 在前；沒有分階就是空的）。 */
        List<ShotTiers.Tier> tiers = Collections.emptyList();
        /** 截圖數值所在的那一階；不在任何一階是 null。 */
        ShotTiers.Tier currentTier;
        Row(TradeFinder.Condition condition, String group, boolean on) { this(condition, group, on, null); }
        Row(TradeFinder.Condition condition, String group, boolean on, ScreenshotMods.Line line) {
            this.condition = condition; this.group = group; this.on = on;
            negative = condition.min == null && condition.max != null;
            exact = condition.min != null && condition.max != null;
            Double v = line == null ? null : ScreenshotMods.value(line);
            fixedText = line != null && line.numbers.isEmpty() && condition.min == null && condition.max == null && condition.id.indexOf('|') < 0;
            original = condition.min == null && condition.max == null ? null : v != null ? Integer.valueOf((int) Math.round(v)) : condition.min != null ? condition.min : condition.max != null ? Integer.valueOf(-condition.max) : null;
        }
        /** 搜尋值設回截圖上的原值。 */
        void restore() {
            if (original == null) return;
            if (negative) condition.max = -original; else { condition.min = original; if (exact) condition.max = original; }
        }
        /** 搜尋下限＝原值降一成（預設值）。 */
        void lower() {
            if (original == null) return;
            if (exact) { restore(); return; }
            int v = (int) Math.floor(original * 0.9);
            if (negative) condition.max = -v; else condition.min = v;
        }
        /** 不限數值：只查有沒有這條詞。 */
        void any() { condition.min = null; condition.max = null; }
        /** 選某一階：搜尋下限＝那一階的最低值。 */
        void pick(ShotTiers.Tier t) { if (negative) condition.max = -t.min; else { condition.min = t.min; condition.max = null; } }
        /** 下拉鈕上顯示的字：目前的搜尋條件（T 幾、≥ 幾、不限數值、固定詞）。 */
        String choiceLabel() {
            if (fixedText) return "固定詞";
            Integer now = searchValue();
            if (now == null && (condition.min == null && condition.max == null)) return original == null ? "固定詞" : "不限數值";
            if (exact && condition.min != null && condition.max != null) return condition.min.equals(condition.max) ? "＝ " + condition.min : condition.min + "～" + condition.max;
            if (!negative) for (ShotTiers.Tier t : tiers) if (now != null && t.min == now) return "T" + t.tier + " " + t.range();
            return "≥ " + now;
        }
        /** 目前的搜尋值（顯示用；負數上限換回正的）。 */
        Integer searchValue() { return negative ? (condition.max == null ? null : -condition.max) : condition.min; }
    }

    /** 分流後的結果（畫面與交易查詢都從這裡來）。 */
    static final class Result {
        String kind = RARE, title = "";
        String nameZh, nameEn, typeZh, typeEn, category, categoryLabel;
        /** 變異寶石：交易站用「原版寶石名＋discriminator」查。 */
        String typeDisc;
        boolean typeOn;
        Integer links, gemLevel, quality, mapTier, itemLevel;
        boolean linksOn, gemLevelOn, qualityOn, mapTierOn, itemLevelOn, influencesOn, corruptedOn, blighted, blightRavaged;
        boolean corrupted;
        final List<String> influences = new ArrayList<>();
        final List<Row> rows = new ArrayList<>();
        /** 部位＋勢力 T 階表（null＝沒有）。 */
        ShotTiers tiers;
        final List<ScreenshotMods.Line> unmatched = new ArrayList<>();
        final List<String> notes = new ArrayList<>();
        /** 這次需要 AI 從候選補救的行（稀有裝才有）。 */
        final List<ScreenshotMods.Line> missing = new ArrayList<>();
        ScreenshotVision.Reading reading;
        /** AI 從候選補救時的回覆（重建時照用，不再問 AI）；沒問過是 null。 */
        String aiAnswer;

        /** 結果頁上方的一行摘要。 */
        String summary() {
            StringBuilder b = new StringBuilder();
            switch (kind) {
                case UNIQUE: b.append("傳奇 ").append(or(nameZh, nameEn)); break;
                case GEM: b.append("寶石 ").append(typeDisc != null && !title.isEmpty() ? title : or(typeZh, typeEn)); break;
                case MAP: b.append("地圖 ").append(or(nameZh, nameEn) != null ? or(nameZh, nameEn) + " " : "").append(or(typeZh, typeEn)); break;
                case CURRENCY: b.append(or(typeZh, typeEn)); break;
                default: b.append(categoryLabel == null ? "裝備" : categoryLabel).append(typeOn && or(typeZh, typeEn) != null ? " " + or(typeZh, typeEn) : "");
            }
            if (linksOn && links != null) b.append("・").append(links).append(" 連");
            if (gemLevelOn && gemLevel != null) b.append("・等級 ").append(gemLevel);
            if (qualityOn && quality != null) b.append("・品質 ").append(quality).append("%");
            if (mapTierOn && mapTier != null) b.append("・T").append(mapTier);
            if (blighted) b.append("・凋落");
            if (blightRavaged) b.append("・凋落蔓延");
            if (itemLevelOn && itemLevel != null) b.append("・物等 ≥").append(itemLevel);
            if (influencesOn && !influences.isEmpty()) b.append("・勢力 ").append(String.join("/", influenceLabels(influences)));
            if (corruptedOn) b.append(corrupted ? "・已汙染" : "・未汙染");
            int on = 0;
            for (Row r : rows) if (r.on) on++;
            if (on > 0) b.append("・").append(on).append(" 條詞綴");
            return b.toString();
        }
    }

    static String or(String a, String b) { return a != null && !a.isEmpty() ? a : b != null && !b.isEmpty() ? b : null; }

    private static final Map<String, String> CATEGORY = new HashMap<>();
    static {
        String[][] pairs = {{"腰帶", "accessory.belt"}, {"戒指", "accessory.ring"}, {"項鍊", "accessory.amulet"}, {"胸甲", "armour.chest"},
            {"頭盔", "armour.helmet"}, {"手套", "armour.gloves"}, {"鞋子", "armour.boots"}, {"盾", "armour.shield"}, {"箭袋", "armour.quiver"},
            {"珠寶", "jewel.base"}, {"深淵珠寶", "jewel.abyss"}, {"藥劑", "flask"}, {"弓", "weapon.bow"}, {"法杖", "weapon.wand"},
            {"長杖", "weapon.staff"}, {"征戰長杖", "weapon.warstaff"}, {"爪", "weapon.claw"}, {"匕首", "weapon.dagger"},
            {"符紋匕首", "weapon.runedagger"}, {"權杖", "weapon.sceptre"}, {"單手劍", "weapon.onesword"}, {"單手斧", "weapon.oneaxe"},
            {"單手錘", "weapon.onemace"}, {"雙手劍", "weapon.twosword"}, {"雙手斧", "weapon.twoaxe"}, {"雙手錘", "weapon.twomace"}};
        for (String[] p : pairs) CATEGORY.put(p[0], p[1]);
    }

    static List<String> influenceLabels(List<String> list) {
        List<String> out = new ArrayList<>();
        for (String i : list) {
            switch (i) {
                case "shaper": out.add("塑者"); break;
                case "elder": out.add("尊師"); break;
                case "crusader": out.add("聖戰"); break;
                case "redeemer": out.add("救贖"); break;
                case "hunter": out.add("狩獵"); break;
                case "warlord": out.add("督軍"); break;
                case "searing": out.add("灼燒熔爐"); break;
                case "tangled": out.add("糾纏"); break;
                default: out.add(i);
            }
        }
        return out;
    }

    private ScreenshotPrice() {}

    /** 依種類分流（本地，不連網）。稀有裝對不到的詞綴放在 missing，等 AI 從候選補救。 */
    static Result build(ScreenshotVision.Reading r, OfficialTerms zh, OfficialTerms en, List<SearchMemory.Rule> memory) {
        return build(r, zh, en, memory, null);
    }

    /** tiers＝部位＋勢力 T 階表與基底詞清單（可以是 null：沒有 T 階、不修正基底詞）。 */
    static Result build(ScreenshotVision.Reading r, OfficialTerms zh, OfficialTerms en, List<SearchMemory.Rule> memory, ShotTiers tiers) {
        Result out = new Result();
        out.tiers = tiers;
        out.reading = r;
        OfficialTerms.Item named = item(r.name, zh, en), based = item(r.base, zh, en);
        String kind = r.kind;
        // 字庫比 AI 的判斷可靠：名稱對到傳奇就是傳奇、對到寶石就是寶石
        if (named != null && named.kind.equals("unique")) kind = UNIQUE;
        else if (named != null && named.kind.equals("gem")) kind = GEM;
        else if (named != null && named.kind.equals("card")) kind = CURRENCY;
        boolean mapLike = (r.name + " " + r.base + " " + r.itemClass).matches("(?is).*(\\bmaps?\\b|地圖).*") || r.mapTier != null;
        if (!kind.equals(UNIQUE) && !kind.equals(GEM) && mapLike) kind = MAP;
        else if (kind.equals("magic") || kind.equals("normal") || kind.isEmpty()) kind = named != null && named.kind.equals("other") && r.mods.isEmpty() ? CURRENCY : RARE;
        out.kind = kind.equals(UNIQUE) || kind.equals(GEM) || kind.equals(MAP) || kind.equals(CURRENCY) ? kind : RARE;
        out.corrupted = r.corrupted;
        out.title = r.name;
        switch (out.kind) {
            case UNIQUE: unique(out, r, named, based, zh, en, memory); break;
            case GEM: gem(out, r, named, zh); break;
            case MAP: map(out, r, named, based); break;
            case CURRENCY: currency(out, r, named); break;
            default: rare(out, r, named, based, zh, en, memory);
        }
        return out;
    }

    /** 名稱查字庫（中文或英文都可以；英文靠官方英文名對應）。 */
    static OfficialTerms.Item item(String name, OfficialTerms zh, OfficialTerms en) {
        if (name == null || name.trim().isEmpty()) return null;
        String bare = name.trim().replaceFirst("^(?i)(foulborn|穢生)\\s*", "");
        OfficialTerms.Item it = zh.exactItem(bare);
        if (it == null && en != null) {
            OfficialTerms.Item e = en.exactItem(bare);
            if (e != null) it = zh.exactItem(e.ref);
            if (it == null) it = e;
        }
        return it;
    }

    private static void names(Result out, OfficialTerms.Item it, boolean asType) {
        if (it == null) return;
        boolean chinese = it.name.matches("(?s).*[\\u3400-\\u9fff].*");
        String zhName = chinese ? it.name : null, enName = it.ref.isEmpty() ? (chinese ? null : it.name) : it.ref;
        if (asType) { out.typeZh = zhName; out.typeEn = enName; } else { out.nameZh = zhName; out.nameEn = enName; }
    }

    private static void raw(Result out, String text, boolean asType) {
        if (text == null || text.isEmpty()) return;
        boolean chinese = text.matches("(?s).*[\\u3400-\\u9fff].*");
        if (asType) { if (chinese) out.typeZh = text; else out.typeEn = text; }
        else { if (chinese) out.nameZh = text; else out.nameEn = text; }
        out.notes.add("「" + text + "」字庫裡找不到，照畫面原文查（看錯字時可能查不到）");
    }

    private static void unique(Result out, ScreenshotVision.Reading r, OfficialTerms.Item named, OfficialTerms.Item based,
                               OfficialTerms zh, OfficialTerms en, List<SearchMemory.Rule> memory) {
        if (named != null && named.kind.equals("unique")) {
            names(out, named, false);
            out.typeZh = named.baseName.isEmpty() ? null : named.baseName;
            out.typeEn = named.baseRef.isEmpty() ? null : named.baseRef;
        } else {
            raw(out, r.name, false);
            if (based != null) names(out, based, true);
        }
        out.typeOn = true;
        if (r.links != null && r.links >= 5) { out.links = r.links; out.linksOn = r.links >= 6; }
        out.corruptedOn = true;
        List<ScreenshotMods.Line> lines = ScreenshotMods.match(r.mods, zh, en, memory, null);
        for (ScreenshotMods.Line l : lines) {
            if (l.condition == null) continue;
            OfficialTerms.Stat stat = zh.statById(l.condition.id);
            boolean special = l.condition.id.indexOf('|') > 0 || l.condition.id.contains("timeless") || (stat != null && stat.hasOption());
            if (l.condition.id.contains("timeless") && l.condition.min != null && !l.numbers.isEmpty())   // 戰亂珠寶：編號最小＝最大
                l.condition.min = l.condition.max = (int) Math.round(l.numbers.get(0));
            boolean vaal = r.corrupted && "implicit".equals(l.type);
            out.rows.add(new Row(l.condition, special ? "特殊" : vaal ? "瓦爾基底" : l.type, special || vaal, l));
        }
    }

    private static void gem(Result out, ScreenshotVision.Reading r, OfficialTerms.Item named, OfficialTerms zh) {
        if (named != null && named.kind.equals("gem")) {
            OfficialTerms.Item plain = named.disc.isEmpty() || named.normalVariant.isEmpty() ? null : zh.exactItem(named.normalVariant);
            if (plain != null) {
                names(out, plain, true);
                out.typeDisc = named.disc;
                out.title = named.name;
            } else names(out, named, true);
        } else raw(out, r.name, true);
        out.gemLevel = r.gemLevel; out.gemLevelOn = r.gemLevel != null;
        out.quality = r.quality; out.qualityOn = r.quality != null && r.quality > 0;
        out.corruptedOn = true;
    }

    private static void map(Result out, ScreenshotVision.Reading r, OfficialTerms.Item named, OfficialTerms.Item based) {
        if (named != null && named.kind.equals("unique")) { names(out, named, false); out.typeZh = named.baseName; out.typeEn = named.baseRef; }
        else {
            OfficialTerms.Item base = based != null ? based : named;
            if (base != null) names(out, base, true); else raw(out, r.base.isEmpty() ? r.name : r.base, true);
        }
        out.typeOn = true;
        out.category = "map";
        out.mapTier = r.mapTier; out.mapTierOn = r.mapTier != null;
        out.blighted = r.blighted; out.blightRavaged = r.blightRavaged;
        out.corruptedOn = true;
        if (r.mapModCount != null) out.notes.add("地圖詞綴 " + r.mapModCount + " 條（不篩選）");
        if (!r.mapExtra.isEmpty()) out.notes.add("其他屬性（不篩選）：" + r.mapExtra);
        if (!r.influences.isEmpty()) out.notes.add("守衛／勢力（不篩選）：" + String.join("/", influenceLabels(r.influences)));
    }

    private static void currency(Result out, ScreenshotVision.Reading r, OfficialTerms.Item named) {
        if (named != null) names(out, named, true); else raw(out, r.name, true);
        out.typeOn = true;
    }

    private static void rare(Result out, ScreenshotVision.Reading r, OfficialTerms.Item named, OfficialTerms.Item based,
                             OfficialTerms zh, OfficialTerms en, List<SearchMemory.Rule> memory) {
        OfficialTerms.Item base = based != null ? based : named != null && named.kind.equals("base") ? named : null;
        if (base != null) {
            names(out, base, true);
            out.category = CATEGORY.get(base.itemClass);
            out.categoryLabel = base.itemClass.isEmpty() ? null : base.itemClass;
        }
        if (out.category == null) out.notes.add("看不出部位：只用詞綴查（可勾「指定基底」）");
        out.typeOn = out.category == null && base != null;
        out.itemLevel = r.itemLevel;
        out.influences.addAll(r.influences);
        out.influencesOn = !r.influences.isEmpty();
        if (r.links != null && r.links >= 5) { out.links = r.links; out.linksOn = r.links >= 6; }
        out.corruptedOn = r.corrupted;
        String scope = out.category == null ? null : out.category.startsWith("weapon.") ? "WEAPON" : out.category.startsWith("armour.") ? "ARMOUR" : null;
        List<String[]> typed = out.tiers == null ? r.mods : implicitsFirst(r.mods, out.tiers.implicits(out.typeEn), zh, en, scope);
        for (ScreenshotMods.Line l : ScreenshotMods.match(typed, zh, en, memory, scope)) {
            if (l.condition != null) { out.rows.add(tiered(out, new Row(l.condition, l.type, !"crafted".equals(l.type) && !"enchant".equals(l.type), l))); continue; }
            ScreenshotMods.fillCandidates(l, zh, en, 5);
            if (!l.candidates.isEmpty() && out.missing.size() < 8) out.missing.add(l); else out.unmatched.add(l);
        }
    }

    /**
     * 基底詞：截圖上分隔線上方的固定詞（例如調和魔盾的「Sap Enemies when you Block their Damage」）。AI 有時會把它
     * 放進一般詞；只要它和這個基底的基底詞是同一條官方詞，就改標成基底詞、用基底詞的交易代碼。中英文都適用。
     */
    static List<String[]> implicitsFirst(List<String[]> mods, List<String> baseImplicits, OfficialTerms zh, OfficialTerms en, String scope) {
        if (baseImplicits.isEmpty()) return mods;
        List<String[]> out = new ArrayList<>(mods);
        for (String text : baseImplicits) {
            OfficialTerms.Stat base = ScreenshotMods.exact(text, "implicit", zh, en, scope);
            String id = base == null ? null : zh.tradeId(base, "implicit");
            String key = OfficialTerms.statKey(text);
            List<Integer> explicit = new ArrayList<>();
            boolean already = false;
            for (int i = 0; i < out.size(); i++) {
                String[] m = out.get(i);
                String[] c = ScreenshotMods.clean(m[1]);
                String type = m[0] == null ? c[1] : m[0];
                OfficialTerms.Stat s = ScreenshotMods.exact(c[0], "implicit", zh, en, scope);
                boolean same = OfficialTerms.statKey(c[0]).equals(key) || s != null && id != null && id.equals(zh.tradeId(s, "implicit"));
                if (!same) continue;
                if ("implicit".equals(type)) already = true;
                else if ("explicit".equals(type)) explicit.add(i);
            }
            if (already || explicit.isEmpty()) continue;
            // 一般詞也可能是同一句（例如項鍊的力量）：只有官方沒有這條一般詞，或同一句出現兩次（第一條是基底詞）時才改
            boolean noExplicitVersion = id == null || zh.statByIdAny(id.replaceFirst("^implicit\\.", "explicit.")) == null;
            if (noExplicitVersion || explicit.size() >= 2) {
                int at = explicit.get(0);
                out.set(at, new String[]{"implicit", out.get(at)[1]});
            }
        }
        return out;
    }

    /** 掛上這個基底＋勢力的 T 階，標出目前數值在哪一階。 */
    static Row tiered(Result out, Row row) {
        if (out.tiers == null || row.negative || row.exact || row.original == null) return row;
        Double v = row.original.doubleValue();
        row.tiers = out.tiers.ladder(out.typeEn, out.influences, row.condition.id, v);
        row.currentTier = ShotTiers.current(row.tiers, v);
        return row;
    }

    /** 套用 AI 的挑選結果：挑到的加進勾選清單（標示請確認），沒挑到的放「對不到」。 */
    static void settle(Result out) {
        for (ScreenshotMods.Line l : out.missing) {
            if (l.condition != null) out.rows.add(tiered(out, new Row(l.condition, l.type, !"crafted".equals(l.type), l)));
            else out.unmatched.add(l);
        }
        out.missing.clear();
    }

    /** 官方交易網的查詢內容（台服用中文名稱、國際服用英文名稱）。 */
    static JSONObject body(Result r, String realm, String status) throws JSONException {
        boolean intl = "intl".equals(realm);
        JSONObject query = new JSONObject().put("status", new JSONObject().put("option", status));
        String name = intl ? or(r.nameEn, r.nameZh) : or(r.nameZh, r.nameEn);
        String type = intl ? or(r.typeEn, r.typeZh) : or(r.typeZh, r.typeEn);
        if (name != null && (r.kind.equals(UNIQUE) || r.kind.equals(MAP))) query.put("name", name);
        if (type != null && (r.typeOn || r.kind.equals(GEM) || r.kind.equals(CURRENCY)))
            query.put("type", r.typeDisc == null ? type : new JSONObject().put("option", type).put("discriminator", r.typeDisc));
        JSONArray filters = new JSONArray();
        for (Row row : r.rows) if (row.on) filters.put(TradeFinder.statFilter(row.condition));
        query.put("stats", new JSONArray().put(new JSONObject().put("type", "and").put("filters", filters)));
        JSONObject all = new JSONObject(), misc = new JSONObject(), typeF = new JSONObject();
        if (r.kind.equals(RARE)) {
            if (r.category != null) typeF.put("category", new JSONObject().put("option", r.category));
            typeF.put("rarity", new JSONObject().put("option", "nonunique"));
        } else if (r.kind.equals(MAP)) typeF.put("category", new JSONObject().put("option", "map"));
        if (typeF.length() > 0) all.put("type_filters", new JSONObject().put("filters", typeF));
        if (r.corruptedOn) misc.put("corrupted", new JSONObject().put("option", String.valueOf(r.corrupted)));
        if (r.gemLevelOn && r.gemLevel != null) misc.put("gem_level", new JSONObject().put("min", r.gemLevel));
        if (r.qualityOn && r.quality != null) misc.put("quality", new JSONObject().put("min", r.quality));
        if (r.itemLevelOn && r.itemLevel != null) misc.put("ilvl", new JSONObject().put("min", r.itemLevel));
        if (r.influencesOn) for (String i : r.influences) misc.put(i + "_item", new JSONObject().put("option", "true"));
        if (misc.length() > 0) all.put("misc_filters", new JSONObject().put("filters", misc));
        if (r.linksOn && r.links != null) all.put("socket_filters", new JSONObject().put("filters",
            new JSONObject().put("links", new JSONObject().put("min", r.links))));
        if (r.kind.equals(MAP)) {
            JSONObject mapF = new JSONObject();
            if (r.mapTierOn && r.mapTier != null) mapF.put("map_tier", new JSONObject().put("min", r.mapTier).put("max", r.mapTier));
            if (r.blighted) mapF.put("map_blighted", new JSONObject().put("option", "true"));
            if (r.blightRavaged) mapF.put("map_uberblighted", new JSONObject().put("option", "true"));
            if (mapF.length() > 0) all.put("map_filters", new JSONObject().put("filters", mapF));
        }
        query.put("filters", all);
        return new JSONObject().put("query", query).put("sort", new JSONObject().put("price", "asc"));
    }

    static String kindLabel(String kind) {
        switch (kind) {
            case UNIQUE: return "傳奇裝";
            case GEM: return "技能寶石";
            case MAP: return "地圖";
            case CURRENCY: return "通貨／碎片／卡片";
            default: return "稀有裝";
        }
    }

    static String typeLabel(String type) {
        switch (type == null ? "" : type) {
            case "implicit": return "基底詞";
            case "fractured": return "破裂詞";
            case "crafted": return "工藝詞";
            case "enchant": return "附魔";
            case "explicit": return "一般詞";
            default: return type == null ? "" : type;
        }
    }

    /** 給 AI 補救的題目（只有候選，不給整本字庫）。 */
    static String locale(String text) { return text == null ? "" : text.toLowerCase(Locale.ROOT); }
}
