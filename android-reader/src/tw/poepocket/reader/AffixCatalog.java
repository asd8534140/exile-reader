package tw.poepocket.reader;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 編年史詞綴瀏覽: equipment part → attribute (力量／敏捷／智慧／力敏／力智／敏智) → the PoEDB affix
 * page for exactly that kind of item, opened on a tab (前綴, 後綴, 紅王, 藍王, 追憶, 工藝台).
 *
 * Every slug below was taken from the PoEDB 詞綴 page (poedb.tw/tw/Modifiers) and checked to answer
 * HTTP 200 on 2026-11-25 (Helmets_str_dex_int does not exist there, so 頭部 has no 力敏智).
 */
final class AffixCatalog {
    private AffixCatalog() {}

    /** Slug form: "affix:<PoEDB slug or part slug>:<tab>" (tab may be empty). */
    static final String PREFIX = "affix:";

    static final class Attribute {
        final String code, name;
        final String[] words;
        Attribute(String code, String name, String... words) {this.code = code; this.name = name; this.words = words;}
    }

    static final class Part {
        final String slug, name, group;
        final String[] attributes;   // attribute codes; empty = one page for the whole part
        final String[] words;
        Part(String group, String slug, String name, String[] attributes, String... words) {
            this.group = group; this.slug = slug; this.name = name; this.attributes = attributes; this.words = words;
        }
        boolean hasAttributes() {return attributes.length > 0;}
    }

    private static final String[] SIX = {"str", "dex", "int", "str_dex", "str_int", "dex_int"};
    private static final String[] SEVEN = {"str", "dex", "int", "str_dex", "str_int", "dex_int", "str_dex_int"};
    private static final String[] NONE = {};

    /** Longer words first inside each list so 力智 wins over 力. */
    static final Attribute[] ATTRIBUTES = {
        new Attribute("str_dex_int", "力敏智", "力敏智", "三屬", "全屬", "str/dex/int", "strdexint"),
        new Attribute("str_dex", "力敏", "力敏", "ar/ev", "arev", "str/dex", "strdex", "護甲閃避", "护甲闪避"),
        new Attribute("str_int", "力智", "力智", "ar/es", "ares", "str/int", "strint", "護甲能盾", "護甲護盾", "护甲护盾"),
        new Attribute("dex_int", "敏智", "敏智", "ev/es", "eves", "dex/int", "dexint", "閃避能盾", "閃避護盾", "闪避护盾"),
        new Attribute("str", "力量", "力量", "純力", "str", "ar", "護甲", "护甲", "armour", "armor", "力"),
        new Attribute("dex", "敏捷", "敏捷", "純敏", "dex", "ev", "閃避", "闪避", "evasion", "敏"),
        new Attribute("int", "智慧", "智慧", "純智", "int", "es", "能量護盾", "能量护盾", "能盾", "護盾", "护盾", "energy shield", "智"),
    };

    static final Part[] PARTS = {
        new Part("防具", "Body_Armours", "胸甲", SEVEN, "胸甲", "衣服", "胸部", "身體", "body armour", "body armor", "body", "chest"),
        new Part("防具", "Helmets", "頭部", SIX, "頭盔", "头盔", "頭部", "头部", "帽子", "helmet", "helm"),
        new Part("防具", "Gloves", "手套", SIX, "手套", "gloves", "glove"),
        new Part("防具", "Boots", "鞋子", SIX, "鞋子", "靴子", "鞋", "boots", "boot"),
        new Part("防具", "Shields", "盾", SIX, "盾牌", "盾", "shield"),
        new Part("飾品", "Amulets", "項鍊", NONE, "項鍊", "项链", "護身符", "护身符", "amulet"),
        new Part("飾品", "Rings", "戒指", NONE, "戒指", "ring"),
        new Part("飾品", "Belts", "腰帶", NONE, "腰帶", "腰带", "belt"),
        new Part("飾品", "Quivers", "箭袋", NONE, "箭袋", "quiver"),
        new Part("單手武器", "Claws", "爪", NONE, "爪子", "爪", "claw"),
        new Part("單手武器", "Daggers", "匕首", NONE, "匕首", "dagger"),
        new Part("單手武器", "Rune_Daggers", "符紋匕首", NONE, "符紋匕首", "符文匕首", "rune dagger"),
        new Part("單手武器", "Wands", "法杖", NONE, "法杖", "魔杖", "wand"),
        new Part("單手武器", "One_Hand_Swords", "單手劍", NONE, "單手劍", "单手剑", "one hand sword"),
        new Part("單手武器", "Thrusting_One_Hand_Swords", "細劍", NONE, "細劍", "细剑", "rapier"),
        new Part("單手武器", "One_Hand_Axes", "單手斧", NONE, "單手斧", "单手斧", "one hand axe"),
        new Part("單手武器", "One_Hand_Maces", "單手錘", NONE, "單手錘", "单手锤", "one hand mace"),
        new Part("單手武器", "Sceptres", "權杖", NONE, "權杖", "权杖", "sceptre", "scepter"),
        new Part("雙手武器", "Bows", "弓", NONE, "弓", "bow"),
        new Part("雙手武器", "Staves", "長杖", NONE, "長杖", "长杖", "staff"),
        new Part("雙手武器", "Warstaves", "征戰長杖", NONE, "征戰長杖", "战杖", "warstaff"),
        new Part("雙手武器", "Two_Hand_Swords", "雙手劍", NONE, "雙手劍", "双手剑", "two hand sword"),
        new Part("雙手武器", "Two_Hand_Axes", "雙手斧", NONE, "雙手斧", "双手斧", "two hand axe"),
        new Part("雙手武器", "Two_Hand_Maces", "雙手錘", NONE, "雙手錘", "双手锤", "two hand mace"),
        new Part("珠寶", "Crimson_Jewel", "赤紅珠寶", NONE, "赤紅珠寶", "紅珠寶", "crimson jewel"),
        new Part("珠寶", "Viridian_Jewel", "翠綠珠寶", NONE, "翠綠珠寶", "綠珠寶", "viridian jewel"),
        new Part("珠寶", "Cobalt_Jewel", "鈷藍珠寶", NONE, "鈷藍珠寶", "藍珠寶", "cobalt jewel"),
        new Part("珠寶", "Prismatic_Jewel", "三相珠寶", NONE, "三相珠寶", "prismatic jewel"),
        new Part("珠寶", "Murderous_Eye_Jewel", "殺戮之眼珠寶", NONE, "殺戮之眼", "murderous eye"),
        new Part("珠寶", "Searching_Eye_Jewel", "勘查之眼珠寶", NONE, "勘查之眼", "searching eye"),
        new Part("珠寶", "Hypnotic_Eye_Jewel", "催眠之眼珠寶", NONE, "催眠之眼", "hypnotic eye"),
        new Part("珠寶", "Ghastly_Eye_Jewel", "極懼之眼珠寶", NONE, "極懼之眼", "ghastly eye"),
        new Part("藥劑", "Life_Flasks", "生命藥劑", NONE, "生命藥劑", "血瓶", "life flask"),
        new Part("藥劑", "Mana_Flasks", "魔力藥劑", NONE, "魔力藥劑", "藍瓶", "mana flask"),
        new Part("藥劑", "Utility_Flasks", "功能藥劑", NONE, "功能藥劑", "功能瓶", "utility flask"),
        new Part("藥劑", "Tinctures", "萃取物", NONE, "萃取物", "tincture"),
    };

    /** Tabs (titles from Poedb.AFFIX_TABS) and the words that ask for them. */
    static final String[][] TABS = {
        {"紅王 灼烙總督", "紅王", "红王", "灼烙總督", "灼烙总督", "灼烙", "exarch", "searing"},
        {"藍王 吞噬天地", "藍王", "蓝王", "吞噬天地", "吞噬", "eater"},
        {"追憶", "追憶", "追忆", "尋夢", "寻梦", "synthesis", "合成"},
        {"工藝台", "工藝台", "工艺台", "工作台", "bench", "craft"},
        {"精髓", "精髓", "essence"},
        {"前綴", "前綴", "前缀", "prefix"},
        {"後綴", "後綴", "后缀", "suffix"},
    };

    /** Other PoEDB affix-related pages (slugs from the PoEDB 詞綴 menu, HTTP 200 checked). */
    static final Poedb.Entry[] SHORTCUTS = {
        Poedb.Entry.topic("Modifiers", "詞綴總覽", "PoEDB 詞綴頁", "詞綴總覽"),
        Poedb.Entry.topic("Keywords", "提示字", "關鍵字說明", "提示字,關鍵字,keywords"),
        Poedb.Entry.topic("Oil", "油瓶", "塗油（項鍊、輿圖）", "油瓶,塗油,oil,anoint"),
        Poedb.Entry.topic("Crafting_Bench", "工藝台", "工藝台詞綴與配方", "工藝台,工艺台,crafting bench"),
        Poedb.Entry.topic("Horticrafting", "園藝", "園藝工藝", "園藝,园艺,horticrafting,harvest"),
        Poedb.Entry.topic("metamods", "工藝互動", "鎖前綴／鎖後綴等元詞綴", "工藝互動,元詞綴,meta mod,metamods"),
        Poedb.Entry.topic("Veiled_modifier", "隱匿詞綴", "揭露詞綴", "隱匿,隐匿,veiled"),
    };

    static Attribute attribute(String code) {
        for (Attribute attribute : ATTRIBUTES) if (attribute.code.equals(code)) return attribute;
        return null;
    }

    static Part part(String slug) {
        for (Part part : PARTS) if (part.slug.equals(slug)) return part;
        return null;
    }

    /** "Body_Armours_int" → its part and attribute; null when not an affix page of this catalog. */
    static Object[] split(String pageSlug) {
        for (Part part : PARTS) {
            if (pageSlug.equals(part.slug)) return new Object[]{part, null};
            if (pageSlug.startsWith(part.slug + "_")) {
                Attribute attribute = attribute(pageSlug.substring(part.slug.length() + 1));
                if (attribute != null && java.util.Arrays.asList(part.attributes).contains(attribute.code)) return new Object[]{part, attribute};
            }
        }
        return null;
    }

    static String pageSlug(Part part, Attribute attribute) {
        return attribute == null ? part.slug : part.slug + "_" + attribute.code;
    }

    /** Display name: 智慧胸甲, 力智頭部, 戒指. */
    static String title(Part part, Attribute attribute) {
        return attribute == null ? part.name : attribute.name + part.name;
    }

    static Poedb.Entry entry(Part part, Attribute attribute, String tab) {
        String slug = PREFIX + pageSlug(part, attribute) + ":" + (tab == null ? "" : tab);
        String name = title(part, attribute) + " 詞綴" + (tab == null || tab.isEmpty() ? "" : " · " + shortTab(tab));
        String category = part.hasAttributes() && attribute == null ? "先選屬性（力量／敏捷／智慧…）"
            : "前後綴、紅王、藍王、追憶、工藝台 · PoEDB";
        return Poedb.Entry.topic(slug, name, category, name);
    }

    static String shortTab(String tab) {return tab.split(" ")[0];}

    private static String clean(String query) {
        return query.toLowerCase(Locale.ROOT).replaceAll("[\\s　·．。,，、]+", "");
    }

    private static String findWord(String text, String[] words) {
        String best = null;
        for (String word : words) {
            String w = clean(word);
            if (!w.isEmpty() && text.contains(w) && (best == null || w.length() > best.length())) best = w;
        }
        return best;
    }

    /**
     * Search box → affix page. Needs a part plus an attribute, a tab (紅王…) or the word 詞綴;
     * e.g. 智慧胸甲, int胸甲, ES胸甲, 力智胸甲, 紅王詞 胸甲, 藍王 智慧手套, 戒指詞綴. Null otherwise.
     */
    static Poedb.Entry resolve(String query) {
        if (query == null) return null;
        String text = clean(query);
        if (text.length() < 2) return null;
        Part part = null;
        String partWord = null;
        for (Part candidate : PARTS) {
            String word = findWord(text, candidate.words);
            if (word != null && (partWord == null || word.length() > partWord.length())) {part = candidate; partWord = word;}
        }
        if (part == null) return null;
        String rest = text.replace(partWord, " ");
        String tab = null;
        for (String[] row : TABS) {
            if (findWord(rest, java.util.Arrays.copyOfRange(row, 1, row.length)) != null) {tab = row[0]; break;}
        }
        boolean affixWord = rest.matches(".*(詞綴|词缀|詞墜|詞|词|affix|mods?|modifiers?).*");
        Attribute attribute = null;
        if (part.hasAttributes()) {
            String best = null;
            for (Attribute candidate : ATTRIBUTES) {
                if (!java.util.Arrays.asList(part.attributes).contains(candidate.code)) continue;
                String word = findWord(rest, candidate.words);
                if (word != null && (best == null || word.length() > best.length())) {attribute = candidate; best = word;}
            }
        }
        if (attribute == null && tab == null && !affixWord) return null;
        // A single-letter weapon word (弓, 爪) alone with 詞 is fine, but avoid hijacking item names: the
        // rest of the query must be only affix words.
        String leftover = rest.replaceAll("(詞綴|词缀|詞墜|詞|词|affix|mods?|modifiers?|的|裝|装|有哪些|列表|表)", "");
        if (attribute != null) for (String word : attribute.words) leftover = leftover.replace(clean(word), "");
        if (tab != null) for (String[] row : TABS) if (row[0].equals(tab)) for (int i = 1; i < row.length; i++) leftover = leftover.replace(clean(row[i]), "");
        if (leftover.replaceAll("[\\s/]+", "").length() > 2) return null;
        return entry(part, attribute, tab);
    }

    static List<Poedb.Entry> matches(String query) {
        List<Poedb.Entry> out = new ArrayList<>();
        Poedb.Entry found = resolve(query);
        if (found != null) out.add(found);
        return out;
    }
}
