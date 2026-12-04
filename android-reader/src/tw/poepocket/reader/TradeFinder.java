package tw.poepocket.reader;

import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 「幫我找」 (buying): one sentence → what to search on the official trade site.
 *   幫我查魔血國際服多少           → price check of 魔血 on the international server
 *   血量100以上 混抗30 總抗性80左右的混抗戒 → rare rings with pseudo life ≥ 100, chaos res ≥ 30, total res 72–88
 *   穢生魔血                        → price check of the Foulborn 魔血
 * Offline rules first (item names from the price core's items.ndjson, player aliases, pseudo stat
 * words); only when nothing is understood does the UI offer to ask Claude (see {@link #aiPrompt}).
 */
final class TradeFinder {
    private TradeFinder() {}

    /**
     * 一條詞綴的交易篩選。帶下拉選項的詞綴代碼是「詞綴代碼|選項」（逃脫不能的核心天賦、塗油天賦…；三段的取最後一段），
     * 送出時拆成 id＋value.option。
     */
    static JSONObject statFilter(Condition c) throws org.json.JSONException {
        String id=c.id;
        JSONObject value=new JSONObject();
        int bar=id.indexOf('|');
        if (bar>0) {
            String option=id.substring(id.lastIndexOf('|')+1);
            id=id.substring(0,bar);
            try {value.put("option",Integer.parseInt(option));} catch (NumberFormatException text) {value.put("option",option);}
        }
        if (c.min!=null) value.put("min",c.min);
        if (c.max!=null) value.put("max",c.max);
        return new JSONObject().put("id",id).put("value",value).put("disabled",false);
    }

    static final class Condition {
        final String id, label;
        Integer min, max;
        /** Decimal bounds for weapon panel values (pDPS, crit chance); when set they replace min/max in the request. */
        Double dmin, dmax;
        /** 「不要／沒有 X」: the listing must NOT have this stat (trade "not" group). */
        boolean not;
        /** &gt;0: 「火抗或冰抗30」 — conditions sharing a group id are alternatives (trade "count" group, at least one). */
        int orGroup;
        /** 買裝（Gemini）：玩家原文裡的寫法、詞綴類型（implicit＝瓦詞…）、近似比對、來自永久記憶。 */
        String source="", statType="explicit";
        boolean approximate, fromMemory;
        Condition(String id,String label) {this.id=id;this.label=label;}
        String describe() {
            String label=(orGroup>0?"其中之一：":"")+prettyLabel(this.label);
            if (not) return "排除 "+label;
            if (dmin!=null || dmax!=null) {
                if (dmin!=null && dmax!=null) return label+" "+dmin+"～"+dmax;
                return dmin!=null?label+" ≥ "+dmin:label+" ≤ "+dmax;
            }
            if (min!=null && max!=null) return label+" "+min+"～"+max;
            if (min!=null) return label+" ≥ "+min;
            if (max!=null) return label+" ≤ "+max;
            return label+"（有這個詞綴即可，不限數值）";
        }
    }

    /** An ambiguous phrase: each option is the sentence with the phrase rewritten unambiguously. */
    static final class Question {
        final String text;
        final List<String[]> options=new ArrayList<>();   // {button label, rewritten sentence}
        Question(String text) {this.text=text;}
    }

    static final class Plan {
        String realm;                 // "tw" / "intl", null = current
        Item unique;                  // a unique the sentence names
        Poedb.Entry other;            // currency / gem / card … from the alias table (price only)
        boolean foulborn;
        /** Linked sockets wanted (「6連」「6L」), or null. */
        Integer links;
        /** Words the parser could not use (typos, slang), shown so the player can ask the AI. */
        String leftover="";
        /** Trade rarity option ("unique", "rare", "magic", "normal") from 傳奇／暗金／橘裝…, or null. */
        String rarity, rarityLabel;
        /** 腐化 / 未腐化, or null (don't care). */
        Boolean corrupted;
        /** Set when the sentence asks for both 已瓦 and 未瓦 (or similar): the search is blocked, never guessed. */
        String contradiction;
        /** A condition that could mean two things (「三抗30」): the search waits until the player picks. */
        Question question;
        /** A 召喚物／圖騰／敵人／武器… qualifier sat in front of a stat the table does not know: that stat was NOT applied. */
        boolean unsupportedQualifier;
        /** A stat was chosen by similarity (or between near-twins), not by an exact word: worth a second look. */
        boolean uncertain;
        /** Stats the player picked in an earlier question ("[[id]]" in the sentence). */
        final List<String> pinned=new ArrayList<>();
        /** The folded, lower-cased sentence (with its [[id]] picks), for rewriting it after a question. */
        String source="";
        String category, categoryLabel;
        /** A named base type (「紫晶戒指」): the trade query uses it as `type`, not just the item class. */
        String baseName, baseRef;
        final List<Condition> conditions=new ArrayList<>();
        /** 買裝（Gemini）：這份條件由 Gemini 解析；對照到的官方物品與玩家原文；預算上限。 */
        /** 這次是哪一家 AI 讀的（接力時才顯示）。 */
        String answeredBy;
        boolean gemini, instant;   // instant：本地秒查（記憶／官方名稱整句命中，沒問 Gemini）
        OfficialTerms.Item official;
        String itemSource="";
        boolean itemApproximate, itemFromMemory;
        Double priceMax;
        String priceCurrency;
        boolean understood() {return unique!=null || baseName!=null || other!=null || category!=null || !conditions.isEmpty() || links!=null || rarity!=null || corrupted!=null || question!=null;}
        /** Only "how much is X": goes to the normal price screen. */
        boolean priceOnly() {return (unique!=null || other!=null) && category==null && conditions.isEmpty() && links==null && rarity==null && corrupted==null && question==null;}
    }

    /** Why the conditions cannot all hold (「生命70」＋「不要生命」, min above max), or null. Recomputed after every edit. */
    static String conflict(Plan plan) {
        if (plan.contradiction!=null) return plan.contradiction;
        for (Condition a:plan.conditions) {
            if (!a.not && a.min!=null && a.max!=null && a.min>a.max)
                return "「"+prettyLabel(a.label)+"」的下限（"+a.min+"）比上限（"+a.max+"）還大，不可能同時成立。請刪掉或改掉其中一個條件。";
            if (a.not) for (Condition b:plan.conditions)
                if (!b.not && (b.id.equals(a.id) || (NOT_TWIN.get(b.id)!=null && NOT_TWIN.get(b.id)[0].equals(a.id)))) return "「"+prettyLabel(a.label)+"」同時要有又不要，互相矛盾。請刪掉其中一個條件。";
        }
        return null;
    }

    static final class Item {
        final String name, ref, baseName, baseRef, itemClass;
        Item(String name,String ref,String baseName,String baseRef,String itemClass) {
            this.name=name;this.ref=ref;this.baseName=baseName;this.baseRef=baseRef;this.itemClass=itemClass;
        }
    }

    /** Uniques from the price core's data (台服 name, English name, base in both languages, item class). */
    static final class Items {
        final Map<String,Item> byName=new LinkedHashMap<>();
        final Map<String,Item> byRef=new LinkedHashMap<>();
        /** Base types: lower-case zh name and English name → {zh name, English name, item class zh}. */
        final Map<String,String[]> bases=new LinkedHashMap<>();

        static Items load(java.io.InputStream ndjson) throws java.io.IOException {
            Items out=new Items();
            Map<String,String[]> bases=new java.util.HashMap<>();
            List<JSONObject> uniques=new ArrayList<>();
            try (java.io.BufferedReader in=new java.io.BufferedReader(new java.io.InputStreamReader(ndjson,java.nio.charset.StandardCharsets.UTF_8))) {
                for (String line;(line=in.readLine())!=null;) {
                    if (!line.startsWith("{")) continue;
                    try {
                        JSONObject row=new JSONObject(line);
                        String ns=row.optString("namespace");
                        if ("UNIQUE".equals(ns)) uniques.add(row);
                        else if ("ITEM".equals(ns) && row.optJSONObject("craftable")!=null)
                        {
                            bases.put(row.optString("refName"),new String[]{row.optString("name"),row.getJSONObject("craftable").optString("category")});
                            String zh=CLASS_ZH.get(row.getJSONObject("craftable").optString("category"));
                            if (zh!=null && !row.getJSONObject("craftable").optBoolean("uniqueOnly",false)) {
                                String[] base={row.optString("name"),row.optString("refName"),zh};
                                // two-character base names (脊弓) only when the name ends with its own item-class word, so a common word is never taken for a base
                                if (base[0].length()>=3 || base[0].length()==2 && !zh.equals(base[0]) && !base[0].equals("戒指") && zh.indexOf(base[0].charAt(1))>=0 && base[0].charAt(0)!=zh.charAt(0)) out.bases.put(fold(base[0]).toLowerCase(Locale.ROOT),base);
                                if (base[1].length()>=5) out.bases.putIfAbsent(base[1].toLowerCase(Locale.ROOT),base);
                            }
                        }
                    } catch (org.json.JSONException ignored) {}
                }
            }
            for (JSONObject row:uniques) {
                JSONObject unique=row.optJSONObject("unique");
                String baseRef=unique==null?"":unique.optString("base");
                String[] base=bases.get(baseRef);
                Item item=new Item(row.optString("name"),row.optString("refName"),base==null?"":base[0],baseRef,
                    base==null?"":CLASS_ZH.getOrDefault(base[1],""));
                if (item.name.length()>=2 && !out.byName.containsKey(item.name)) out.byName.put(item.name,item);
                out.byRef.putIfAbsent(norm(item.ref),item);
            }
            return out;
        }
    }

    /** Item class (craftable.category) → 台服 Ctrl+C 物品種類. */
    static final Map<String,String> CLASS_ZH=new java.util.HashMap<>();
    static {
        String[][] pairs={{"Belt","腰帶"},{"Ring","戒指"},{"Amulet","項鍊"},{"Body Armour","胸甲"},{"Helmet","頭盔"},
            {"Gloves","手套"},{"Boots","鞋子"},{"Shield","盾"},{"Quiver","箭袋"},{"Jewel","珠寶"},{"Abyss Jewel","深淵珠寶"},
            {"Flask","藥劑"},{"Bow","弓"},{"Wand","法杖"},{"Staff","長杖"},{"Warstaff","征戰長杖"},{"Claw","爪"},{"Dagger","匕首"},
            {"Rune Dagger","符紋匕首"},{"Sceptre","權杖"},{"One-Handed Sword","單手劍"},{"One-Handed Axe","單手斧"},
            {"One-Handed Mace","單手錘"},{"Two-Handed Sword","雙手劍"},{"Two-Handed Axe","雙手斧"},{"Two-Handed Mace","雙手錘"},
            {"Tincture","萃取物"}};
        for (String[] pair:pairs) CLASS_ZH.put(pair[0],pair[1]);
    }

    /** Pseudo stats (both trade sites use these ids): words → id, label. Longer words first. */
    static final String[][] STATS={
        {"pseudo.pseudo_total_resistance","總抗性","總抗性|總抗|总抗性|总抗|total res|total resistance"},
        {"pseudo.pseudo_total_elemental_resistance","元素抗性","元素抗性|元素抗|三抗|元抗|全抗|全部抗性|全元素抗性|全部元素抗性|ele res|all res|all resistances|elemental resistance"},
        {"pseudo.pseudo_total_chaos_resistance","混沌抗性","混沌抗性|混沌抗|混抗|chaos res"},
        {"pseudo.pseudo_total_fire_resistance","火焰抗性","火焰抗性|火抗|fire res"},
        {"pseudo.pseudo_total_cold_resistance","冰冷抗性","冰冷抗性|冰抗|cold res"},
        {"pseudo.pseudo_total_lightning_resistance","閃電抗性","閃電抗性|閃電抗|電抗|闪电抗|电抗|lightning res"},
        {"pseudo.pseudo_total_life","最大生命","最大生命|生命值|生命|血量|血|life"},
        {"pseudo.pseudo_total_mana","最大魔力","最大魔力|魔力|藍量|mana"},
        {"pseudo.pseudo_total_energy_shield","能量護盾","能量護盾|能量护盾|能盾|護盾|es"},
        {"pseudo.pseudo_total_all_attributes","全能力","全能力|全屬性|全属性"},
        {"pseudo.pseudo_total_strength","力量","力量|str"},
        {"pseudo.pseudo_total_dexterity","敏捷","敏捷|dex"},
        {"pseudo.pseudo_total_intelligence","智慧","智慧|智力|int"},
        {"pseudo.pseudo_increased_movement_speed","移動速度","移動速度|移速|跑速|移动速度|ms"},
        {"pseudo.pseudo_total_attack_speed","攻擊速度","攻擊速度|攻速|攻击速度"},
        {"pseudo.pseudo_total_cast_speed","施放速度","施放速度|施法速度|施速|cast speed"},
        // Base defences (trade armour_filters, not stats): 「護甲500以上的鞋子」
        {"armour.ar","護甲值","護甲值|護甲|armour"},
        {"armour.ev","閃避值","閃避值|閃避|evasion"},
    };

    /** Item kinds → trade category option. */
    static final String[][] CATEGORIES={
        {"accessory.ring","戒指","戒指|戒子|戒|ring"},
        {"accessory.amulet","項鍊","項鍊|项链|護身符|护身符|護符|項鏈|amulet|ammy"},
        {"accessory.belt","腰帶","腰帶|腰带|belt"},
        {"armour.chest","胸甲","胸甲|衣服|body armour|chest"},
        {"armour.helmet","頭盔","頭盔|头盔|帽子|頭|helmet"},
        {"armour.gloves","手套","手套|gloves"},
        {"armour.boots","鞋子","鞋子|靴子|鞋|靴|boots"},
        {"armour.shield","盾","盾牌|盾|shield"},
        {"armour.quiver","箭袋","箭袋|quiver"},
        {"jewel","珠寶","珠寶|珠宝|jewel"},
        // trade category options checked against the price core's own list (upstream pathofexile-trade.ts)
        {"weapon.bow","弓","弓|bow"},
        {"weapon.wand","法杖","法杖|魔杖|wand"},
        {"weapon.staff","長杖","長杖|长杖|staff"},
        {"weapon.dagger","匕首","匕首|dagger"},
        {"weapon.claw","爪","爪|claw"},
        {"weapon.sceptre","權杖","權杖|权杖|sceptre"},
        {"weapon","武器","武器|weapon"},   // any weapon (trade category option "weapon"); checked by trade-verify
    };

    /** Rarity words → {trade option, label}. Longest words first within a row. */
    static final String[][] RARITIES={
        {"unique","傳奇","傳奇|传奇|暗金|橘裝|橘装|橘色|橘|unique"},
        {"rare","稀有","稀有|黃裝|黄装|黃色|黄色|rare"},
        {"magic","魔法","魔法|魔發|藍裝|蓝装|藍色|蓝色|magic"},
        {"normal","普通","普通|白裝|白装|白色|normal"},
    };

    /** 幫我買條件方框的「稀有度」下拉：{交易站選項（null＝不限）, 顯示文字}。 */
    static final String[][] RARITY_CHOICES={
        {null,"不限"},{"unique","傳奇"},{"rare","稀有"},{"magic","魔法"},{"normal","普通"},{"nonunique","非傳奇"},
    };

    /** 方框手動選稀有度（不重新問 AI）：null／不認得＝不限。 */
    static void setRarity(Plan plan,String option) {
        plan.rarity=null;
        plan.rarityLabel=null;
        for (String[] c:RARITY_CHOICES) if (c[0]!=null && c[0].equals(option)) {plan.rarity=c[0];plan.rarityLabel=c[1];}
    }

    /** 方框的汙染狀態：0＝不限、1＝未汙染、2＝已汙染。 */
    static int corruptedChoice(Plan plan) {return plan.corrupted==null?0:plan.corrupted?2:1;}

    static void setCorrupted(Plan plan,int choice) {plan.corrupted=choice==1?Boolean.FALSE:choice==2?Boolean.TRUE:null;}

    private static final Pattern EACH_ELE=Pattern.compile("(?<![\\p{IsHan}&&[^求收找要有想的到]])(三抗|三元素抗性|元素抗性|元素抗|元抗)\\s*(?:各|每個|每个|每種|每种|分別|分别|都|皆)\\s*(?:至少|最少|要|有|大於|大于|超過|超过|達到|达到|在)?\\s*(\\d{1,3})\\s*(?:%|％)?\\s*(以上|以下|以內|以内|起|\\+|up)?");
    private static final Pattern BARE_ELE=Pattern.compile("(?<![\\p{IsHan}&&[^求收找要有想的到]])(三抗|三元素抗性|元素抗性|元素抗|元抗)\\s*(?:至少|最少|要|有|大於|大于|超過|超过|達到|达到|在)?\\s*(\\d{1,3})\\s*(?:%|％)?\\s*(以上|以下|以內|以内|起|\\+|up)?");
    private static final String[][] ELE_EACH={
        {"pseudo.pseudo_total_fire_resistance","火焰抗性"},
        {"pseudo.pseudo_total_cold_resistance","冰冷抗性"},
        {"pseudo.pseudo_total_lightning_resistance","閃電抗性"},
    };

    /** 空前綴／空後綴／留一後／空兩個詞綴: the item still has N free prefix / suffix slots (trade pseudo stats). */
    private static final String E_KIND="(前綴|前缀|字首|後綴|后缀|字尾|詞綴|词缀|前|後|后|綴|缀|詞|词)";
    private static final String E_NUM="(?<![0-9])([一二兩两三零0-3])(?![0-9])";
    private static final String E_UNIT="(?:個|个|格|位|條|条|空位)?";
    private static final String E_VERB="(?:留空|空出|空著|空着|保留|留|空|剩下|剩)";
    private static final String E_SOFT="(?:最好|至少|最少|要|請|请|需要|希望|得|可以)?";
    /** Slot-first: 「後綴留空2格」「前缀留2空」「後綴0空」「前綴最好留空 2 格」. */
    private static final Pattern EMPTY_A=Pattern.compile(E_KIND+"\\s*"+E_SOFT+"\\s*"+E_VERB+"\\s*"+"(?:"+E_NUM+")?\\s*"+E_UNIT+"\\s*空?");
    /** Verb-first: 「留空後綴1」「空字尾1」「留2個空前綴」「空2个后缀」「空前綴」「留一後」. */
    private static final Pattern EMPTY_B=Pattern.compile(E_VERB+"\\s*"+"(?:"+E_NUM+")?\\s*"+E_UNIT+"\\s*空?\\s*"+E_KIND+"\\s*(?:"+E_NUM+"\\s*(?:個|个|格|位|條|条)?)?");
    /** Count-first: 「3空前」「2個空後綴」. */
    private static final Pattern EMPTY_C=Pattern.compile(E_NUM+"\\s*(?:個|个|格)?\\s*空\\s*"+E_KIND);
    /** Both slots: 「前後綴各留1空」「前後綴都空一格」「前後各空1」. */
    private static final Pattern EMPTY_BOTH=Pattern.compile("前\\s*[後后]\s*[綴缀]?\\s*(?:各|都|皆|要)?\\s*"+E_VERB+"\\s*"+"(?:"+E_NUM+")?\\s*"+E_UNIT+"\\s*空?");
    /** Two counts: 「空前2後1」「前綴2後綴1空」. */
    private static final Pattern EMPTY_PAIR=Pattern.compile(E_VERB+"?\\s*前[綴缀]?\\s*"+E_NUM+"\\s*[，,、 ]?\\s*[後后][綴缀]?\\s*"+E_NUM);
    /** Count before the slot: 「兩前綴留空」「2後綴空」. */
    private static final Pattern EMPTY_D=Pattern.compile(E_NUM+"\\s*"+E_UNIT+"\\s*"+E_KIND+"\\s*"+E_VERB);
    /** 「前綴空位至少兩格」「後綴空格 1」. */
    private static final Pattern EMPTY_E=Pattern.compile(E_KIND+"\\s*(?:空位|空格|空槽|空缺)\\s*(?:至少|最少|要)?\\s*"+"(?:"+E_NUM+")?\\s*"+E_UNIT);
    private static final Pattern[] EMPTIES={EMPTY_PAIR,EMPTY_BOTH,EMPTY_E,EMPTY_C,EMPTY_D,EMPTY_A,EMPTY_B};
    /** Words that turn the stat right after them into "must not have". */
    private static final Pattern NEGATOR=Pattern.compile("(?:不要有|不要|不含|不帶|不带|不能有|不想要|沒有|没有|排除|無|无)\\s*(?:任何|有)?\\s*$");
    /** Plain trade stats that stand for a "total …" pseudo stat (a "not" group needs the plain affix). */
    private static final java.util.Map<String,String[]> NOT_TWIN=new java.util.HashMap<>();
    static {
        NOT_TWIN.put("pseudo.pseudo_total_life",new String[]{"explicit.stat_3299347043","最大生命"});
        NOT_TWIN.put("pseudo.pseudo_total_mana",new String[]{"explicit.stat_1050105434","最大魔力"});
        NOT_TWIN.put("pseudo.pseudo_total_fire_resistance",new String[]{"explicit.stat_3372524247","火焰抗性"});
        NOT_TWIN.put("pseudo.pseudo_total_cold_resistance",new String[]{"explicit.stat_4220027924","冰冷抗性"});
        NOT_TWIN.put("pseudo.pseudo_total_lightning_resistance",new String[]{"explicit.stat_1671376347","閃電抗性"});
        NOT_TWIN.put("pseudo.pseudo_total_chaos_resistance",new String[]{"explicit.stat_2923486259","混沌抗性"});
        NOT_TWIN.put("pseudo.pseudo_increased_movement_speed",new String[]{"explicit.stat_2250533757","移動速度"});
    }

    /**
     * Qualified stats: 「召喚物最大生命」「小人血」「召喚物增加30%移動速度」 are the minion's stat, not the player's.
     * {qualifier words, stat words, trade id, label}. Everything here was checked against the trade stat list;
     * a qualifier + stat that is not in this table is NOT guessed (see readConditions: it stays unread and is asked).
     */
    private static final String MINION="召喚物|小人|隨從|魔侍|minions?";
    private static final String[][] QUALIFIED={
        {MINION,"最大生命|生命值|生命|血量|血","explicit.stat_770672621","召喚物最大生命"},
        {MINION,"移動速度|移速|跑速","explicit.stat_174664100","召喚物移動速度"},
        {MINION,"暴擊率|暴率|暴擊","explicit.stat_491450213","召喚物暴擊率"},
        {MINION,"暴擊加成|暴擊傷害|爆傷|暴傷","explicit.stat_1854213750","召喚物暴擊加成"},
        {MINION,"全部元素抗性|元素抗性|全抗|三抗|元抗","explicit.stat_1423639565","召喚物全部元素抗性"},
        {MINION,"全部最大元素抗性|最大元素抗性|最大抗性|最大元抗|大抗","explicit.stat_10224385","召喚物全部最大元素抗性"},
        {MINION,"攻擊和施放速度|攻擊施放速度|攻施速|攻速和施速|攻速施速|攻速|施速|施法速度|攻擊速度|施放速度","explicit.stat_3091578504","召喚物攻擊和施放速度"},
        {MINION,"額外物理傷害減免|物理傷害減免|額外物理減傷|物理減傷|物減|減傷","explicit.stat_3119612865","召喚物額外物理傷害減免"},
        {MINION,"所造成的傷害|造成的傷害|傷害|傷","explicit.stat_1589917703","召喚物所造成的傷害"},
        {MINION,"技能寶石等級|寶石等級|技能寶石|寶石|等級","pseudo.pseudo_total_additional_minion_gem_levels","召喚物寶石等級"},
    };
    /** Qualifier words that change whose stat it is; a stat word right after one is never applied as the player's own. */
    private static final Pattern QUAL_BEFORE=Pattern.compile("(召喚物|小人|隨從|魔侍|minions?|圖騰|陷阱|地雷|光環)(?:增加|提高|提升|獲得|有|的|[+＋\\s]|\\d{1,4}\\s*[%％]?)*$");
    private static final Pattern QUAL_ADJACENT=Pattern.compile("(敵人|武器)$");
    /** 「玩家自身」: says it is the wearer's own stat; carries no extra meaning. */
    private static final Pattern SELF_BEFORE=Pattern.compile("(玩家自身|玩家本身|玩家|自身|自己的|本人|我自己|我的)\\s*$");

    // ---- gem levels: 「冰寶+2」「弓lv2」「位移寶石等級」「全火法寶」 (generated; every id is in the trade stat list)
    private static final String[][] GEM_KINDS={   // {pseudo suffix, label, words}
        {"aura","光環","光環"},{"bow","弓","弓"},{"chaos","混沌","混沌|混"},{"cold","冰冷","冰冷|冰"},{"curse","詛咒","詛咒|咒"},
        {"dexterity","敏捷","敏捷|敏"},{"elemental","元素","元素|元"},{"fire","火焰","火焰|火"},{"golem","魔像","魔像"},
        {"intelligence","智慧","智慧|智力|智"},{"lightning","閃電","閃電|電"},{"melee","近戰","近戰"},{"minion","召喚物","召喚物|召喚|小人"},
        {"movement","位移","位移|移動"},{"projectile","投射物","投射物"},{"skill","技能","技能"},{"spell","法術","法術|法"},
        {"strength","力量","力量"},{"support","輔助","輔助|輔"},{"vaal","瓦爾","瓦爾"},{"warcry","戰吼","戰吼"}};
    private static final String[] GEM_TAILS={"寶石等級","寶石lv","寶石level","寶石","寶等級","寶lv","寶","等級","lv"};
    /** 「全火焰法術技能寶石等級」-style global stats: {kind word set, spell?, id}. */
    private static final String[][] GEM_GLOBAL={
        {"冰冷|冰","0","explicit.stat_1078455967","全部冰冷技能寶石等級"},{"冰冷|冰","1","explicit.stat_2254480358","全部冰冷法術技能寶石等級"},
        {"閃電|電","0","explicit.stat_1147690586","全部閃電技能寶石等級"},{"閃電|電","1","explicit.stat_1545858329","全部閃電法術技能寶石等級"},
        {"火焰|火","0","explicit.stat_599749213","全部火焰技能寶石等級"},{"火焰|火","1","explicit.stat_591105508","全部火焰法術技能寶石等級"},
        {"物理|物","0","explicit.stat_619213329","全部物理技能寶石等級"},{"物理|物","1","explicit.stat_1600707273","全部物理法術技能寶石等級"},
        {"混沌|混","0","explicit.stat_67169579","全部混沌技能寶石等級"},{"混沌|混","1","explicit.stat_4226189338","全部混沌法術技能寶石等級"},
        {"敏捷|敏","0","explicit.stat_146924886","全部敏捷技能寶石等級"},{"智慧|智力|智","0","explicit.stat_493812998","全部智慧技能寶石等級"},
        {"力量","0","explicit.stat_2339012908","全部力量技能寶石等級"},{"近戰","0","explicit.stat_9187492","全部近戰技能寶石等級"},
        {"法術|法","1","explicit.stat_124131830","全部法術技能寶石等級"},{"","0","explicit.stat_4283407333","全部技能寶石等級"},
    };
    private static final List<String[]> GEM_WORDS=new ArrayList<>();   // {word, id, label}
    static {
        for (String[] kind:GEM_KINDS) {
            String id="pseudo.pseudo_total_additional_"+kind[0]+"_gem_levels", label="插槽中"+kind[1]+"寶石等級";
            for (String w:kind[2].split("\\|")) for (String tail:GEM_TAILS) {
                GEM_WORDS.add(new String[]{w+tail,id,label});
                GEM_WORDS.add(new String[]{"插槽"+w+tail,id,label});
                GEM_WORDS.add(new String[]{"插槽中"+w+tail,id,label});
            }
        }
        for (String[] g:GEM_GLOBAL) {
            String[] kinds=g[0].isEmpty()?new String[]{""}:g[0].split("\\|");
            for (String w:kinds) for (String tail:GEM_TAILS) for (String all:new String[]{"全部","全"}) {
                String spell=g[1].equals("1")&&!(w.equals("法術")||w.equals("法"))?"法術":g[1].equals("1")?"":"";
                GEM_WORDS.add(new String[]{all+w+spell+tail,g[2],g[3]});
                if (!spell.isEmpty()) GEM_WORDS.add(new String[]{all+w+"法"+tail,g[2],g[3]});
                GEM_WORDS.add(new String[]{all+w+"技能"+tail,g[2],g[3]});
                if (!w.isEmpty() && (g[1].equals("1") || tail.length()>=2 && w.length()>=2)) {
                    GEM_WORDS.add(new String[]{w+(g[1].equals("1")?"法術":"")+"技能"+tail,g[2],g[3]});
                    if (g[1].equals("1")) GEM_WORDS.add(new String[]{w+"法術"+tail,g[2],g[3]});
                }
            }
        }
    }
    private static final Map<String,String[]> GEM_STAT=new java.util.HashMap<>();
    static {for (String[] w:GEM_WORDS) GEM_STAT.putIfAbsent(w[1],new String[]{w[1],w[2],""});}
    private static String[] gemStat(String id) {return GEM_STAT.get(id);}

    /** 「生命40%」「能量護盾60%」: with a % the player means the percentage affix, not the flat total. */
    private static final java.util.Map<String,String[]> PERCENT_TWIN=new java.util.HashMap<>();
    static {
        PERCENT_TWIN.put("pseudo.pseudo_total_energy_shield",new String[]{"explicit.stat_4015621042","增加能量護盾%"});
        PERCENT_TWIN.put("pseudo.pseudo_total_life",new String[]{"explicit.stat_983749596","增加最大生命%"});
        PERCENT_TWIN.put("pseudo.pseudo_total_mana",new String[]{"explicit.stat_2748665614","增加最大魔力%"});
    }

    private static final Pattern PINNED=Pattern.compile("\\[\\[((?:explicit|pseudo|implicit)\\.[a-z0-9_]+)\\]\\]");

    private static final Pattern LINKS=Pattern.compile("([3-6])\\s*(?:連|连|l(?![a-z])|link)|([三四五六])(?:連|连)");

    /** Glue words that mean nothing on their own; what is left after removing them is shown as 「沒看懂」. */
    private static final Pattern WEAPON_ALONE=Pattern.compile("(?<![a-z])(?<![\\p{IsHan}&&[^求收找要有想的到買买]])(?:武器|weapon)(?![時时的傷伤攻擊击命效果增減减類类裝装])");
    private static final Pattern VAGUE=Pattern.compile("好用|好的|不錯|不错|推薦|推荐|適合|适合|實用|实用|厲害|厉害|划算|划算|cp值|最強|最强");
    private static final String LEFTOVER_FILLER="(玩家自身|玩家本身|自身|自己的|本人|的話|詞綴|裝備|物品|東西|道具|私我|密我|有的|來交易|價格好談|價格好說|好談|好說|不要垃圾|收|求|的|要|有|以上|以下|以內|左右|超過|超过|至少|最少|大於|大于|達到|和|跟|與|与|及|且|還要|还要|而且|並且|还有|還有|一件|一個|一个|一條|一条|件|個|條|可以|最好|就好|給我|给我|一下|謝謝|谢谢|[/／+＋、，,。.!！~～:：=])";

    private static final Pattern LEFTOVER_FILLER_RE=Pattern.compile(LEFTOVER_FILLER+"|(?i)\\b(looking for|wtb|wts|need|want|please|thanks|thank you|thx|ty|anyone|have|any price|international server|gear|item|with|and|the|for|that|has|have|also)\\b|請問|有沒有|麻煩|謝謝|感謝|拜託|私我|密我|有的話|價格|好談|大佬|大神|新手|我想|想找|找一|要有|還要|而且|並且");
    private static final Pattern OR_JOIN=Pattern.compile("\\s*(?:或者|或是|或|還是|还是|or)\\s*");
    private static final Pattern CN_NUMBER=Pattern.compile("^\\s*(加|至少|最少|＋|\\+)?\\s*([零〇一二兩两三四五六七八九十百]{1,4})(?![零〇一二兩两三四五六七八九十百])");
    private static final Pattern CONJ=Pattern.compile("\\s*(又|而且|並且|并且|且|同時|同时|但|但是)?\\s*");
    /** 「七十」「二十三」「一百二十」「兩百」 → number, or -1. */
    static int chineseNumber(String t) {
        int total=0,current=0;
        for (char c:t.toCharArray()) {
            int d="零一二三四五六七八九".indexOf(c);
            if (c=='〇') d=0; else if (c=='兩' || c=='两') d=2;
            if (d>=0) {current=d;continue;}
            if (c=='十') {total+=(current==0?1:current)*10;current=0;}
            else if (c=='百') {total+=(current==0?1:current)*100;current=0;}
            else return -1;
        }
        return total+current;
    }
    private static final Pattern RANGE=Pattern.compile("(?<![\\d.])(\\d{1,5})\\s*(?:到|至|~|～|－|-|–|—)\\s*(\\d{1,5})(?![\\d.])");
    private static final Pattern NUMBER=Pattern.compile("(\\d{1,5})\\s*(%|％)?\\s*(以上|以下|以內|以内|左右|上下|起|\\+|up|多)?");

    private static final String SIMP="头颈脚爱护伤击暴减药剂时间双发态异灵敌兽动风灾毁冻结烧抗盾魔围导织环诅术续链缘损坏乐骑宝连传级个数过无没复钱买见价请谢给变层绿红蓝气师圣龙网铁马鸟鱼门开关对当万与么后缀属强显为从仓库让现则邮点异们这还这样条号转状预带获杀击总计质产专业观检测处标随带响应闪电项剑触唤范额却阶机终极贯残兑钻针镜种类颗战斗视觉误验经积压";
    private static final String TRAD="頭頸腳愛護傷擊暴減藥劑時間雙發態異靈敵獸動風災毀凍結燒抗盾魔圍導織環詛術續鏈緣損壞樂騎寶連傳級個數過無沒復錢買見價請謝給變層綠紅藍氣師聖龍網鐵馬鳥魚門開關對當萬與麼後綴屬強顯為從倉庫讓現則郵點異們這還這樣條號轉狀預帶獲殺擊總計質產專業觀檢測處標隨帶響應閃電項劍觸喚範額卻階機終極貫殘兌鑽針鏡種類顆戰鬥視覺誤驗經積壓";
    /** Simplified → traditional for the characters players type in item words (the app's data is traditional). */
    static String fold(String text) {
        StringBuilder out=null;
        for (int i=0;i<text.length();i++) {
            int at=SIMP.indexOf(text.charAt(i));
            if (at>=0 && at<TRAD.length() && TRAD.charAt(at)!=text.charAt(i)) {
                if (out==null) out=new StringBuilder(text);
                out.setCharAt(i,TRAD.charAt(at));
            }
        }
        return out==null?text:out.toString();
    }

    private static final Pattern B_MAX1=Pattern.compile("(?i)(?:at most|up to|no more than|not more than|maximum of|maximum|max\\.?|最多|不超過|不超过|不高於|不高于|小於|小于|低於|低于|少於|少于)\\s*([+\\-]?)\\s*(\\d{1,5})(?![\\d.])");
    private static final Pattern B_MAX2=Pattern.compile("(?i)(\\d{1,5})\\s*(%|％)?\\s*(?:or less|or lower|or below|or fewer|and below|and less|at most|max|或以下|或更少|以內|以内)");
    private static final Pattern B_MIN2=Pattern.compile("(?i)(\\d{1,5})\\s*(%|％)?\\s*(?:or more|or higher|or above|or greater|and above|and up|and more|or over|\\+\\s*or more|或以上|或更多|起跳)");
    private static final Pattern B_MIN1=Pattern.compile("(?i)(?:at least|no less than|not less than|minimum of|minimum|min\\.?|不低於|不低于|不少於|不少于|大於等於|大于等于|>=|≥)\\s*([+\\-]?)\\s*(\\d{1,5})(?![\\d.])");
    private static final Pattern B_ABOUT=Pattern.compile("(?i)(?:around|about|approximately|approx\\.?|roughly|~|≈|大約|大约|差不多|約|约)\\s*([+\\-]?)\\s*(\\d{1,5})(?![\\d.])");

    /** English / alternative bound wording → the three the parser knows (以上 / 以下 / 左右), number first. */
    static String boundWords(String t) {
        t=B_MAX2.matcher(t).replaceAll("$1$2 以下 ");
        t=B_MIN2.matcher(t).replaceAll("$1$2 以上 ");
        t=B_MAX1.matcher(t).replaceAll(" $2 以下 ");
        t=B_MIN1.matcher(t).replaceAll(" $2 以上 ");
        t=B_ABOUT.matcher(t).replaceAll(" $2 左右 ");
        return t;
    }

    private static int emptyCount(String n) {
        return n==null?1:"二".equals(n)||"兩".equals(n)||"两".equals(n)?2:"三".equals(n)?3:"一".equals(n)?1:"零".equals(n)?0:Integer.parseInt(n);
    }

    private static final Pattern RAW_ID=Pattern.compile("\\[\\[((?:explicit|pseudo|implicit|enchant|fractured|crafted|sanctum)\\.[A-Za-z0-9_|]+)\\]\\]|\\b((?:explicit|pseudo|implicit|enchant|fractured|crafted|sanctum)\\.[A-Za-z0-9_|]+)");

    /** What a player may see of a stat: its Chinese name (placeholders as N), never the internal id. */
    /** 這條詞綴有沒有數字可以填（官方寫法裡有 #，不是「排除」，也不是武器面板的小數條件）。 */
    static boolean numeric(Condition c) {
        return c!=null && !c.not && c.dmin==null && c.dmax==null && c.label!=null && c.label.contains("#");
    }

    /** 留空＝null（不限）；只收整數（可負數）。 */
    static Integer parseBound(String text) {
        String t=text==null?"":text.trim().replace("＋","").replace("+","").replace("－","-");
        if (t.isEmpty() || t.equals("-")) return null;
        try {return Integer.valueOf(t);} catch (NumberFormatException bad) {return null;}
    }


    static String prettyLabel(String label) {
        if (label==null) return "";
        return label.replace("#%","N%").replace("+#","+N").replace("#","N").replaceAll("\\s+"," ").trim();
    }

    /** Internal ids and 「[[id]]」 pins never reach the screen: they become the stat's name (or 「某個詞綴」 when unknown). */
    static String scrub(String text) {
        if (text==null || text.indexOf('.')<0) return text;
        Matcher m=RAW_ID.matcher(text);
        StringBuffer out=new StringBuffer();
        while (m.find()) {
            String id=m.group(1)!=null?m.group(1):m.group(2);
            String label=null;
            for (String[] st:STATS) if (st[0].equals(id)) label=st[1];
            if (label==null) label=SearchKnowledge.catalogZh().get(id);
            m.appendReplacement(out,Matcher.quoteReplacement(label==null?"某個詞綴":prettyLabel(label)));
        }
        m.appendTail(out);
        return out.toString();
    }

    static String norm(String text) {return text.toLowerCase(Locale.ROOT).replaceAll("[\\s　'’`´,，、。·．\\-_/／()（）\\[\\]「」『』\"“”:：;；!！?？~～%％+＋#]+","");}

    /** Search-box sentence that means "find me something to buy". */
    static boolean isFindRequest(String text) {
        String t=text.trim();
        return t.matches("^(找|買|买|幫我|帮我|我要買|我要买|想買|想买)[\\s\\S]*") && t.length()>=3;
    }

    static Plan parse(String sentence,Items items) {
        Plan plan=new Plan();
        String text=fold(sentence.trim());
        plan.source=text.toLowerCase(Locale.ROOT);
        // 「[[explicit.stat_123]]」: a stat the player already picked in a question (never re-guessed)
        Matcher pin=PINNED.matcher(text.toLowerCase(Locale.ROOT));
        StringBuilder pinned=new StringBuilder();
        int pinFrom=0;
        while (pin.find()) {
            pinned.append(text,pinFrom,pin.start()).append('\uE000').append((char)(0xE100+plan.pinned.size()));
            plan.pinned.add(pin.group(1));
            pinFrom=pin.end();
        }
        if (pinFrom>0) text=pinned.append(text.substring(pinFrom)).toString();
        text=boundWords(text).replaceAll("有沒有|有没有|有無|有无|有木有|是否有|有嗎|有吗"," ");
        String lower=text.toLowerCase(Locale.ROOT);
        if (lower.matches(".*(國際服|国际服|國際|国际|intl|global).*")) plan.realm="intl";
        else if (lower.matches(".*(台服|臺服|台版|tw服).*")) plan.realm="tw";
        if (lower.contains("穢生") || lower.contains("秽生") || lower.contains("foulborn")) plan.foulborn=true;
        // a named base type (「紫晶戒指」): longest name wins and is locked before any other step can split it
        {
            String[] bestBase=null;String bestKey="";
            for (Map.Entry<String,String[]> e:items.bases.entrySet()) {
                String key=e.getKey();
                if (key.length()>bestKey.length() && lower.contains(key)) {
                    boolean insideUnique=false;   // 「Berek's Respite」-style unique names that contain a base name stay uniques
                    for (Item u:items.byName.values()) if (u.name.contains(e.getValue()[0]) && lower.contains(u.name.toLowerCase(Locale.ROOT)) && u.name.length()>e.getValue()[0].length()) {insideUnique=true;break;}
                    if (!insideUnique) {bestBase=e.getValue();bestKey=key;}
                }
            }
            if (bestBase!=null) {
                plan.baseName=bestBase[0];plan.baseRef=bestBase[1];
                lower=lower.replace(bestKey," ");
                if (plan.category==null) for (String[] k:CATEGORIES) if (k[1].equals(bestBase[2])) {plan.category=k[0];plan.categoryLabel=k[1];break;}
            }
        }

        String rest=lower.replaceAll("(國際服|国际服|國際|国际|intl|global|台服|臺服|台版|tw服|穢生|秽生|foulborn)"," ")
            .replaceAll("^(幫我|帮我|我要|想要|請|请)?\\s*(找|查|買|买|搜)?(一下|一個|一个|一條|一条)?"," ")
            .replaceAll("(多少錢|多少钱|多少|價格|价格|價錢|价钱|行情|市價|市价|現在|现在|大概|的價|嗎|吗|呢|？|\\?)"," ");

        // linked sockets: 「6連」「6L」「六連」
        Matcher link=LINKS.matcher(rest);
        if (link.find()) {
            String n=link.group(1)!=null?link.group(1):link.group(2);
            plan.links="六".equals(n)?6:"五".equals(n)?5:"四".equals(n)?4:"三".equals(n)?3:Integer.parseInt(n);
            rest=rest.substring(0,link.start())+" "+rest.substring(link.end());
        }

        // words the player explained earlier (explicit choices only)
        String lowered=rest;
        for (LearnedTerms.Term t:LearnedTerms.all().values()) {
            String w=fold(t.text.toLowerCase(Locale.ROOT));
            if (!lowered.contains(w)) continue;
            if (t.kind.equals("rarity") && plan.rarity==null) {plan.rarity=t.value;plan.rarityLabel=t.label;}
            else if (t.kind.equals("category") && plan.category==null) {plan.category=t.value;plan.categoryLabel=t.label;}
            else if (!t.kind.equals("ignore") && !t.kind.equals("rarity") && !t.kind.equals("category")) continue;   // stat words are read with the numbers
            lowered=lowered.replace(w," ");
        }
        rest=lowered;

        rest=lockItemNames(rest,plan,items);

        // free affix slots: 「空前綴」「留一後」「空兩個詞綴」
        for (int form=0;form<EMPTIES.length;form++) {
            Pattern pattern=EMPTIES[form];
            Matcher empty=pattern.matcher(rest);
            StringBuilder cut=new StringBuilder(rest);
            while (empty.find()) {
                int[] counts=new int[2];   // prefix, suffix, (other)
                String kind="";
                if (pattern==EMPTY_PAIR) {counts[0]=emptyCount(empty.group(1));counts[1]=emptyCount(empty.group(2));}
                else if (pattern==EMPTY_BOTH) counts[0]=counts[1]=emptyCount(empty.group(1));
                else {
                    String n;
                    if (pattern==EMPTY_A || pattern==EMPTY_E) {kind=empty.group(1);n=empty.group(2);}
                    else if (pattern==EMPTY_B) {kind=empty.group(2);n=empty.group(1)!=null?empty.group(1):empty.group(3);}
                    else if (pattern==EMPTY_C) {kind=empty.group(2);n=empty.group(1);}
                    else {kind=empty.group(2);n=empty.group(1);}
                    if ((kind.equals("詞")||kind.equals("词")) && empty.group(0).length()<3) continue;
                    int count=emptyCount(n);
                    boolean prefix=kind.startsWith("前")||kind.equals("字首"), suffix=kind.startsWith("後")||kind.startsWith("后")||kind.equals("字尾");
                    if (prefix) counts[0]=count; else if (suffix) counts[1]=count; else counts=new int[]{-count,-count};
                }
                int from=Math.max(0,empty.start()-6);
                boolean negated=NEGATOR.matcher(cut.substring(from,empty.start())).find();
                for (int i=empty.start();i<empty.end();i++) cut.setCharAt(i,' ');
                if (negated) continue;   // 「沒有空後綴」: not a wish
                String[][] ids={{"pseudo.pseudo_number_of_empty_prefix_mods","空前綴"},{"pseudo.pseudo_number_of_empty_suffix_mods","空後綴"}};
                if (counts[0]<0) {   // slot unnamed: 「空2個詞綴」
                    String id="pseudo.pseudo_number_of_empty_affix_mods";
                    if (plan.conditions.stream().noneMatch(x->x.id.equals(id))) {Condition c=new Condition(id,"空詞綴");c.min=-counts[0];plan.conditions.add(c);}
                    continue;
                }
                for (int k=0;k<2;k++) {
                    if (counts[k]<=0) continue;   // 「後綴0空」: nothing to require
                    final String id=ids[k][0];
                    if (plan.conditions.stream().noneMatch(x->x.id.equals(id))) {Condition c=new Condition(id,ids[k][1]);c.min=counts[k];plan.conditions.add(c);}
                }
            }
            rest=cut.toString();
        }

        rest=readProps(rest,plan);

        // 「三抗各30」 = each of fire / cold / lightning; 「三抗30」 alone is ambiguous: ask instead of guessing.
        Matcher each=EACH_ELE.matcher(rest);
        while (each.find()) {
            for (String[] ele:ELE_EACH) {
                Condition c=condition(ele,Integer.parseInt(each.group(2)),each.group(3));
                if (plan.conditions.stream().noneMatch(x->x.id.equals(c.id))) plan.conditions.add(c);
            }
        }
        rest=each.replaceAll(" ");
        Matcher bare=BARE_ELE.matcher(rest);
        if (bare.find()) {
            String phrase=bare.group(1), n=bare.group(2), bound=bare.group(3)==null?"":bare.group(3);
            Question q=new Question("「"+phrase+n+bound+"」是哪一種？");
            String before=text.substring(0,Math.min(text.length(),text.toLowerCase(Locale.ROOT).indexOf(phrase.toLowerCase(Locale.ROOT)))), 
                after=text.substring(Math.min(text.length(),before.length()+bare.group(0).length()));
            q.options.add(new String[]{"火、冰、電抗各 "+n,before+phrase+"各"+n+bound+after});
            q.options.add(new String[]{"三種加起來 "+n,before+phrase+"總共"+n+bound+after});
            plan.question=q;
            rest=rest.substring(0,bare.start())+" "+rest.substring(bare.end());
        }

        rest=readCorrupted(rest,plan);

        // conditions: find every stat word and every number, then pair them (see pair())
        rest=readConditions(rest,plan);
        rest=fuzzyGuarded(rest,plan,false);

        // a unique by its 台服 name (longest match), then the player alias table
        String compact=norm(rest);
        Item best=null;
        for (Item item:items.byName.values()) {
            if (compact.contains(norm(item.name)) && (best==null || item.name.length()>best.name.length())) best=item;
        }
        if (best!=null) {plan.unique=best;compact=compact.replace(norm(best.name),"");}
        else {
            String stripped=compact;   // an item kind or rarity word is not an item name: 「傳奇項鍊」「靴子」
            for (String[][] table:new String[][][]{RARITIES,CATEGORIES}) for (String[] row:table) for (String word:row[2].split("\\|")) {
                String w=norm(fold(word));
                if (w.length()>=2 || !w.matches("[a-z]+")) stripped=stripped.replace(w,"");
            }
            String guess=stripped.replaceAll("(的|戒指|戒|項鍊|腰帶|胸甲|頭盔|手套|鞋子|鞋|盾牌|盾|箭袋|珠寶)$","");
            if (guess.length()>=2 && guess.length()<=12) {
                Poedb.Entry entry=AliasLearner.learned(guess);
                if (entry==null) {
                    List<Poedb.Entry> found=Poedb.localCatalog(guess);
                    if (!found.isEmpty() && ReaderTerms.exact(found.get(0),Poedb.norm(guess))) entry=found.get(0);
                }
                if (entry!=null) {
                    Item item=items.byRef.get(norm(entry.slug.replace('_',' ')));
                    if (item!=null) {plan.unique=item;compact=compact.replace(norm(guess),"");}
                    else if (!entry.slug.contains(":")) {plan.other=entry;compact=compact.replace(norm(guess),"");}
                }
            }
        }

        // rarity (傳奇／暗金／橘裝…) only when no item was named
        if (plan.unique==null && plan.other==null) compact=readRarity(compact,plan);

        // item kind (戒指…) only when no unique was named
        if (plan.unique==null) {
            for (String[] kind:CATEGORIES) {
                String hit=null;
                for (String word:kind[2].split("\\|")) {
                    String w=fold(word);
                    if (!compact.contains(w)) continue;
                    // 「近戰武器」「持單手武器時」 qualify a stat; only a stand-alone 「武器」 names the item kind
                    if (kind[0].equals("weapon") && !WEAPON_ALONE.matcher(plan.source).find()) continue;
                    hit=w;break;
                }
                if (hit!=null) {plan.category=kind[0];plan.categoryLabel=kind[1];compact=compact.replaceFirst(Pattern.quote(hit),"");break;}
            }
        }
        plan.leftover=compact.replaceAll(LEFTOVER_FILLER,"").replaceAll("^(又|而且|並且|并且)$","");
        // the same number twice (「生命70 70」): say so and offer the de-duplicated sentence, never guess
        if (plan.question==null && plan.leftover.matches("\\d{1,5}")) {
            int dup=Integer.parseInt(plan.leftover);
            for (Condition c:plan.conditions) if (!c.not && ((c.min!=null && c.min==dup) || (c.max!=null && c.max==dup))) {
                int at=plan.source.lastIndexOf(plan.leftover);
                if (at<0) break;
                Question q=new Question("「"+dup+"」重複出現了：");
                q.options.add(new String[]{"只要「"+c.describe()+"」（拿掉重複的 "+dup+"）",(plan.source.substring(0,at)+plan.source.substring(at+plan.leftover.length())).trim()});
                plan.question=q;
                break;
            }
        }
        // 「好用」「推薦」: a wish with no condition in it — ask what is wanted instead of searching blindly
        if (plan.question==null && plan.conditions.isEmpty() && plan.unique==null && plan.other==null) {
            Matcher vague=VAGUE.matcher(plan.leftover);
            if (vague.find()) plan.question=new Question("「"+vague.group()+"」太籠統，沒辦法直接搜尋。你想要哪些詞綴（生命？抗性？移速？），門檻大概多少，或預算多少？補充條件後再搜尋。");
        }
        return plan;
    }

    /**
     * An exact item name (a unique's name, or an exact alias/name from the item tables: 「魔血」「Mageblood」) is locked BEFORE any
     * stat word or similarity match can read its letters — otherwise 「魔血」 resembles some stat text and wins as a modifier
     * (field report: 魔血 → 奉獻女魔詞綴, Mageblood → 咒術災厄). Words the stat tables themselves know as exact words and
     * item-kind words are never locked here, so 「生命」「戒指」 keep their meaning. The locked span is blanked from the text.
     */
    /** Lower-case Latin text without accents or apostrophes (「Doppelgänger」→「doppelganger」, 「Fairgraves'」→「fairgraves」); other characters stay. */
    static String plainLatin(String text) {
        String d=java.text.Normalizer.normalize(text.toLowerCase(Locale.ROOT),java.text.Normalizer.Form.NFD);
        StringBuilder out=new StringBuilder(d.length());
        for (int i=0;i<d.length();i++) {
            char c=d.charAt(i);
            if (Character.getType(c)==Character.NON_SPACING_MARK || c=='\'' || c=='’' || c=='`' || c=='´') continue;
            out.append(c);
        }
        return out.toString();
    }

    static String lockItemNames(String rest,Plan plan,Items items) {
        if (plan.unique!=null || plan.other!=null) return rest;
        // 1) the full official names, Chinese or English (「Abberath's Hooves」「遙遠記憶：編造」): longest wins, even inside a longer sentence
        int[] zhAt=new int[rest.length()+1], enAt=new int[rest.length()+1];
        StringBuilder zh=new StringBuilder(), en=new StringBuilder(" ");
        rest=plainLatin(rest);   // ä→a, ö→o …; same length as before for letters we care about
        for (int i=0;i<rest.length();i++) {
            char c=rest.charAt(i);
            if (c=='\'' || c=='’' || c=='`' || c=='´') continue;
            if (Character.isLetterOrDigit(c)) {
                zhAt[zh.length()]=i;zh.append(c);
                enAt[en.length()]=i;en.append(c);
            } else if (en.charAt(en.length()-1)!=' ') {enAt[en.length()]=i;en.append(' ');}
        }
        if (en.charAt(en.length()-1)!=' ') en.append(' ');
        Item longest=null;int span=0,from=-1,to=-1;
        for (Item it:items.byRef.values()) {
            String nz=norm(fold(it.name));
            if ((nz.length()>=3 || (nz.length()==2 && zh.toString().equals(nz))) && nz.length()>span) {   // a 2-letter name only when it is the whole sentence (邪眼、虛弱)
                int at=zh.indexOf(nz);
                if (at>=0) {longest=it;span=nz.length();from=zhAt[at];to=zhAt[at+nz.length()-1]+1;}
            }
            String ne=" "+plainLatin(it.ref).replaceAll("[^a-z0-9]+"," ").trim()+" ";
            if (ne.length()>=7 && ne.indexOf(' ',1)<ne.length()-1 && ne.length()>span) {   // two words or more: a single word is judged as a whole token below
                int at=en.indexOf(ne);
                if (at>=0) {longest=it;span=ne.length();from=enAt[at+1];to=enAt[at+ne.length()-2]+1;}
            }
        }
        if (longest!=null) {
            plan.unique=longest;
            return rest.substring(0,from)+" "+rest.substring(to);
        }
        Matcher m=FRAG.matcher(rest);
        while (m.find()) {
            String token=m.group();
            String key=norm(token);
            if (key.length()<2 || key.matches("[\\d.+%\\-]+") || isBuiltIn(key) || kindWords().contains(key) || SearchKnowledge.lookup(key)!=null && !key.matches("[a-z]+")) continue;
            Item unique=items.byName.get(token.trim());
            if (unique==null) unique=items.byRef.get(key);
            if (unique==null) for (Item u:items.byName.values()) if (u.name.length()>=3 && Poedb.norm(u.name).equals(Poedb.norm(token))) {unique=u;break;}
            Poedb.Entry entry=null;
            if (unique==null) {
                String han=Poedb.norm(token);   // the item tables' own folding (simplified names: 战斗专注)
                entry=AliasLearner.learned(key);
                if (entry==null) {
                    List<Poedb.Entry> found=Poedb.localCatalog(han);
                    if (found.isEmpty()) found=Poedb.localCatalog(key);
                    if (!found.isEmpty() && ReaderTerms.exact(found.get(0),han)) entry=found.get(0);
                }
                if (entry==null) continue;
                unique=items.byRef.get(norm(entry.slug.replace('_',' ')));
                if (unique==null) continue;   // gems / currency / cards keep the normal order (a skill name inside a modifier sentence is not the item)
            }
            plan.unique=unique;
            return rest.substring(0,m.start())+" "+rest.substring(m.end());
        }
        return rest;
    }

    // ---- PROP-style filters (ilvl, weapon panel pDPS / crit, 三抗總和, 「各」): read before the fuzzy stat matcher can mis-assign them
    private static final String P_LEAD="\\s*(?:至少|最少|要|有|大於等於|大于等于|≥|>=|>|＞|達到|达到|在|=|:|：)?\\s*";
    private static final String P_BOUND="(以上|以下|以內|以内|起|\\+|up)?";
    private static final Pattern ILVL=Pattern.compile("(物等|物品等級|物品等级|ilvl|item level)"+P_LEAD+"(\\d{1,3})(?![\\d.])\\s*"+P_BOUND);
    private static final Pattern PDPS=Pattern.compile("(物理\\s*dps|物理傷害\\s*dps|物理伤害\\s*dps|pdps|每秒物理傷害|每秒物理伤害|physical dps)"+P_LEAD+"(\\d{1,5}(?:\\.\\d+)?)(?![\\d.])\\s*"+P_BOUND);
    private static final Pattern PANEL_CRIT=Pattern.compile("((?:武器)?面板(?:暴擊|暴击)(?:率|機率|机率)|武器(?:暴擊|暴击)(?:率|機率|机率))"+P_LEAD+"(\\d{1,2}(?:\\.\\d+)?)(?![\\d.])\\s*(?:%|％)?\\s*"+P_BOUND);
    private static final Pattern ELE_TOTAL=Pattern.compile("(三抗|三元素抗性|元素抗性|元素抗|元抗)\\s*(?:總和|总和|加總|加总|合計|合计|總共|总共|加起來|加起来)"+P_LEAD+"(\\d{1,3})(?![\\d.])\\s*(?:%|％)?\\s*"+P_BOUND);
    private static final Pattern BARE_CRIT_DEC=Pattern.compile("((?:暴擊|暴击)(?:率|機率|机率))"+P_LEAD+"(\\d{1,2}\\.\\d+)\\s*(?:%|％)?\\s*"+P_BOUND);
    private static final String RES_WORD="(?:火焰抗性|冰冷抗性|閃電抗性|闪电抗性|混沌抗性|閃電抗|闪电抗|火抗|冰抗|電抗|电抗|雷抗|混抗)";
    private static final Pattern EACH_RES=Pattern.compile("("+RES_WORD+"(?:\\s*(?:、|,|，|/|和|與|与|及|跟|＋|\\+)?\\s*"+RES_WORD+")+)\\s*(?:各|每個|每个|分別|分别)"+P_LEAD+"(\\d{1,3})(?![\\d.])\\s*(?:%|％)?\\s*"+P_BOUND);
    private static final String ATTR_WORD="(?:力量|敏捷|智慧|智力)";
    private static final Pattern EACH_ATTR=Pattern.compile("("+ATTR_WORD+"(?:\\s*(?:、|,|，|/|和|與|与|及|跟|＋|\\+)?\\s*"+ATTR_WORD+")+)\\s*(?:各|每個|每个|分別|分别)"+P_LEAD+"(\\d{1,3})(?![\\d.])\\s*(?:%|％)?\\s*"+P_BOUND);

    private static void addProp(Plan plan,String id,String label,String num,String bound,boolean decimal) {
        if (plan.conditions.stream().anyMatch(x->x.id.equals(id))) return;
        Condition c=new Condition(id,label);
        boolean upper=bound!=null && (bound.equals("以下") || bound.equals("以內") || bound.equals("以内"));
        if (decimal) {
            double v=Double.parseDouble(num);
            if (upper) c.dmax=v; else c.dmin=v;
        } else {
            int v=Integer.parseInt(num);
            if (upper) c.max=v; else c.min=v;
        }
        plan.conditions.add(c);
    }

    static String readProps(String rest,Plan plan) {
        String t=rest;
        Matcher m=ILVL.matcher(t);
        while (m.find()) addProp(plan,"misc.ilvl","物品等級",m.group(2),m.group(3),false);
        t=ILVL.matcher(t).replaceAll(" ");
        m=PDPS.matcher(t);
        while (m.find()) addProp(plan,"weapon.pdps","物理 DPS",m.group(2),m.group(3),true);
        t=PDPS.matcher(t).replaceAll(" ");
        m=PANEL_CRIT.matcher(t);
        while (m.find()) addProp(plan,"weapon.crit","武器暴擊率",m.group(2),m.group(3),true);
        t=PANEL_CRIT.matcher(t).replaceAll(" ");
        m=ELE_TOTAL.matcher(t);
        while (m.find()) addProp(plan,"pseudo.pseudo_total_elemental_resistance","元素抗性總和",m.group(2),m.group(3),false);
        t=ELE_TOTAL.matcher(t).replaceAll(" ");
        m=EACH_ATTR.matcher(t);
        while (m.find()) {
            String list=m.group(1);
            if (list.contains("力量")) addProp(plan,"pseudo.pseudo_total_strength","力量",m.group(2),m.group(3),false);
            if (list.contains("敏捷")) addProp(plan,"pseudo.pseudo_total_dexterity","敏捷",m.group(2),m.group(3),false);
            if (list.contains("智慧") || list.contains("智力")) addProp(plan,"pseudo.pseudo_total_intelligence","智慧",m.group(2),m.group(3),false);
        }
        t=EACH_ATTR.matcher(t).replaceAll(" ");
        m=EACH_RES.matcher(t);
        while (m.find()) {
            String list=m.group(1);
            if (list.contains("火")) addProp(plan,"pseudo.pseudo_total_fire_resistance","火焰抗性",m.group(2),m.group(3),false);
            if (list.contains("冰")) addProp(plan,"pseudo.pseudo_total_cold_resistance","冰冷抗性",m.group(2),m.group(3),false);
            if (list.contains("電") || list.contains("电") || list.contains("雷")) addProp(plan,"pseudo.pseudo_total_lightning_resistance","閃電抗性",m.group(2),m.group(3),false);
            if (list.contains("混")) addProp(plan,"pseudo.pseudo_total_chaos_resistance","混沌抗性",m.group(2),m.group(3),false);
        }
        t=EACH_RES.matcher(t).replaceAll(" ");
        // 暴擊率 with a decimal and no 「面板」: the stat list only knows whole numbers, so ask (never drop the decimal into leftover)
        Matcher bare=BARE_CRIT_DEC.matcher(t);
        if (plan.question==null && bare.find()) {
            String n=bare.group(2), bound=bare.group(3)==null?"":bare.group(3);
            Question q=new Question("「暴擊率"+n+bound+"」是指武器面板上的暴擊率嗎？");
            String src=plan.source;
            int at=src.indexOf(bare.group(0).trim());
            String before=at<0?"":src.substring(0,at), after=at<0?"":src.substring(at+bare.group(0).trim().length());
            q.options.add(new String[]{"是，武器面板暴擊率 "+n+bound,before+"武器面板暴擊率"+n+bound+after});
            plan.question=q;
            t=t.substring(0,bare.start())+" "+t.substring(bare.end());
        }
        return t;
    }

    /** 腐化／未腐化: set on the plan, blanked out of the text. */
    static String readCorrupted(String text,Plan plan) {
        String t=text;
        // 瓦／瓦爾 alone is never a state (Vaal orb, Vaal skills); only 已瓦／未瓦 as a whole word counts
        Matcher not=Pattern.compile("(未腐化|沒腐化|没腐化|不要腐化|不腐化|非腐化|未瓦(?!爾|尔)|沒瓦(?!爾|尔)|没瓦(?!爾|尔)|不要瓦(?!爾|尔)|非瓦(?!爾|尔))").matcher(t);
        boolean negated=not.find();
        if (negated) {plan.corrupted=Boolean.FALSE;t=not.replaceAll(" ");}
        Matcher pos=Pattern.compile("(已腐化|已瓦(?!爾|尔)|腐化)").matcher(t);
        if (pos.find()) {
            if (negated) {plan.contradiction="同時要「已腐化」又要「未腐化」，互相矛盾。請只留下其中一個。";plan.corrupted=null;}
            else plan.corrupted=Boolean.TRUE;
            t=pos.replaceAll(" ");
        }
        return t;
    }

    /** 傳奇／稀有／魔法／普通 words (only when no item was named): set on the plan, blanked out of the text. */
    static String readRarity(String text,Plan plan) {
        String t=text;
        for (String[] r:RARITIES) {
            if (plan.rarity!=null) break;
            for (String word0:r[2].split("\\|")) {
                String word=fold(word0);
                boolean latin=word.matches("[a-z]+");
                Matcher m=(latin?Pattern.compile("(?<![a-z])"+word+"(?![a-z])"):Pattern.compile(Pattern.quote(word))).matcher(t);
                if (m.find()) {plan.rarity=r[0];plan.rarityLabel=r[1];t=m.replaceFirst("");break;}
            }
        }
        return t;
    }

    /** Every word the parser already understands (normalised), for "is this a typo of …" and "already known". */
    static java.util.Set<String> knownWords() {
        java.util.Set<String> out=new java.util.LinkedHashSet<>();
        for (String[] row:STATS) for (String w:row[2].split("\\|")) out.add(norm(w));
        for (String[] row:CATEGORIES) for (String w:row[2].split("\\|")) out.add(norm(w));
        for (String[] row:RARITIES) for (String w:row[2].split("\\|")) out.add(norm(w));
        for (String w:new String[]{"國際服","国际服","台服","臺服","穢生","腐化","未腐化","三抗","連","6l"}) out.add(norm(w));
        return out;
    }

    private static volatile java.util.Set<String> builtInCache;
    static boolean isBuiltIn(String normalizedWord) {
        java.util.Set<String> set=builtInCache;
        if (set==null) builtInCache=set=knownWords();
        return set.contains(normalizedWord);
    }

    /** Edit distance (small strings). */
    static int distance(String a,String b) {return ClaudeVision.distance(a,b);}

    /**
     * 「你是指…嗎？」 candidates for what the parser could not use: a known word within one edit of a
     * piece of the left-over text (two characters: the first must match). Returns {label, rewritten sentence}.
     * Never applied silently; the player picks.
     */
    static List<String[]> suggestions(String leftover,String sentence) {
        List<String[]> out=new ArrayList<>();
        if (leftover==null || leftover.isEmpty()) return out;
        java.util.Set<String> seen=new java.util.HashSet<>();
        for (String known:knownWords()) {
            int n=known.length();
            if (n<2 || known.matches("[a-z0-9]+")) continue;
            for (int i=0;i+n<=leftover.length() && out.size()<3;i++) {
                String piece=leftover.substring(i,i+n);
                if (piece.equals(known)) continue;
                int d=distance(piece,known);
                if (d!=1 || (n==2 && piece.charAt(0)!=known.charAt(0))) continue;
                if (!seen.add(piece) || !sentence.contains(piece)) continue;
                out.add(new String[]{"「"+piece+"」是「"+known+"」嗎？",sentence.replace(piece,known)});
            }
        }
        return out;
    }

    /** The words of the sentence that make up the left-over text (for 「這個詞是…」). */
    static List<String> leftoverWords(String sentence,String leftover) {
        List<String> out=new ArrayList<>();
        if (leftover==null || leftover.isEmpty()) return out;
        for (String token:sentence.split("[\\s,，、。/／+＋]+")) {
            String k=norm(token);
            if (k.length()>=2 && k.length()<=12 && leftover.contains(k) && !out.contains(token)) out.add(token);
        }
        if (out.isEmpty() && leftover.length()>=2 && leftover.length()<=12) out.add(leftover);
        return out;
    }

    private static final class Hit {
        final int start,end;final String[] stat;
        List<SearchKnowledge.Cand> cands;   // several stats share this word (null = one)
        boolean fromLexicon;                // not a built-in word: may stand without a number
        int weight;                         // lexicon weight of the best meaning (100 curated, N votes, 3 official name)
        int group;                          // 「火抗或冰抗30」: hits sharing a group are alternatives
        Hit(int start,int end,String[] stat) {this.start=start;this.end=end;this.stat=stat;}
    }

    private static final class Num {
        final int start,end,value;final String bound;boolean used,pct;Integer rangeMax;
        Num(int start,int end,int value,String bound) {this.start=start;this.end=end;this.value=value;this.bound=bound;}
    }

    /** Words allowed between a stat word and its number: 「全抗加起來30」「生命至少 90」「混抗要30」. */
    private static final Pattern FILLER=Pattern.compile("[\\s]*(加起來|\\+|＋|>=|≥|＞=|>|＞|大概|約|约|差不多|加起来|總共|总共|合計|合计|增加|提高|提升|獲得|額外|至少|最少|要|有|大於|大于|超過|超过|達到|达到|在|=|:|：|\\s)*[\\s]*");

    /**
     * Pairs stat words with numbers. First every word takes the number right after it (fillers allowed);
     * only a word still without a number may take an unused number written just before it ("100血").
     * Returns the text with the used words and numbers blanked out.
     */
    static String readConditions(String text,Plan plan) {
        text=fuzzyGuarded(text,plan,true);
        // stat words, longest first, no overlaps
        List<Hit> hits=new ArrayList<>();
        boolean[] taken=new boolean[text.length()];
        // qualifier + stat word (召喚物…): resolve to the qualified stat, keep the number where it is
        StringBuilder pre=new StringBuilder(text);
        for (String[] q:QUALIFIED) {
            Matcher qm=Pattern.compile("("+q[0]+")((?:增加|提高|提升|獲得|有|的|[+＋\\s]|\\d{1,4}\\s*[%％]?)*)("+q[1]+")").matcher(text);
            while (qm.find()) {
                boolean free=true;
                for (int i=qm.start(3);i<qm.end(3);i++) if (taken[i]) free=false;
                if (!free) continue;
                for (int i=qm.start(3);i<qm.end(3);i++) taken[i]=true;
                for (int i=qm.start(1);i<qm.start(3);i++) if (!Character.isDigit(text.charAt(i)) && text.charAt(i)!='%' && text.charAt(i)!='％') pre.setCharAt(i,' ');
                hits.add(new Hit(qm.start(3),qm.end(3),new String[]{q[2],q[3],""}));
            }
        }
        text=pre.toString();
        List<String[]> words=new ArrayList<>();
        for (String[] stat:STATS) for (String word:stat[2].split("\\|")) words.add(new String[]{fold(word.toLowerCase(Locale.ROOT)),stat[0]});
        for (LearnedTerms.Term t:LearnedTerms.all().values()) if (t.kind.equals("stat")) words.add(new String[]{fold(t.text.toLowerCase(Locale.ROOT)),t.value});
        for (String[] g:GEM_WORDS) words.add(new String[]{fold(g[0]),g[1]});
        words.sort((a,b)->b[0].length()-a[0].length());
        // pinned picks (「[[id]]」): fixed, never re-guessed
        for (int i=0;i<text.length();i++) {
            if (text.charAt(i)!='\uE000' || i+1>=text.length()) continue;
            int pi=text.charAt(i+1)-0xE100;
            if (pi<0 || pi>=plan.pinned.size()) continue;
            String id=plan.pinned.get(pi);
            String[] stat=null;
            for (String[] st:STATS) if (st[0].equals(id)) stat=st;
            if (stat==null) stat=SearchKnowledge.stat(id);
            if (stat==null) stat=gemStat(id);
            if (stat==null) stat=new String[]{id,id,""};
            taken[i]=taken[i+1]=true;
            Hit h=new Hit(i,i+2,stat);
            h.fromLexicon=true;
            hits.add(h);
        }
        // lexicon words (every catalog stat's aliases): all positions, longest first, merged with the built-ins by length
        List<Object[]> lex=new ArrayList<>();
        if (SearchKnowledge.hasWords()) {
            // scan a compacted copy (spaces removed, hard punctuation kept as a wall) so 「max life」「最大 生命」 match; map back to text positions
            StringBuilder comp=new StringBuilder();
            int[] back=new int[text.length()+1];
            for (int i=0;i<text.length();i++) {
                char ch=text.charAt(i);
                if (ch==' ' || ch=='\u3000') continue;
                back[comp.length()]=i;
                comp.append(",，。;；、\n!！?？()（）[]「」".indexOf(ch)>=0?'|':ch);
            }
            back[comp.length()]=text.length();
            String ctext=comp.toString();
            int top=SearchKnowledge.maxAliasLength();
            for (int i=0;i<ctext.length();i++) {
                for (int len=Math.min(top,ctext.length()-i);len>=2;len--) {
                    String sub=ctext.substring(i,i+len);
                    if (sub.indexOf('|')>=0) continue;
                    List<SearchKnowledge.Cand> cs=SearchKnowledge.lookup(sub);
                    if (cs==null) continue;
                    if (sub.matches("[a-z0-9]+") && !((i==0 || !Character.isLetter(ctext.charAt(i-1))) && (i+len>=ctext.length() || !Character.isLetter(ctext.charAt(i+len))))) continue;
                    int os=back[i],oe=back[i+len-1]+1;
                    if (crossesKindWord(text,os,oe) || negatedPlainWord(sub) || kindWords().contains(sub)) continue;
                    lex.add(new Object[]{os,oe,cs,len});
                }
            }
            lex.sort((a,b)->(int)b[3]-(int)a[3]);
        }
        int lexAt=0;
        for (String[] w:words) {
            while (lexAt<lex.size() && (int)lex.get(lexAt)[3]>w[0].length()) takeLexicon(lex.get(lexAt++),taken,hits);
            String[] stat=null;
            for (String[] st:STATS) if (st[0].equals(w[1])) stat=st;
            if (stat==null) stat=SearchKnowledge.stat(w[1]);
            if (stat==null) stat=gemStat(w[1]);
            if (stat==null) continue;
            for (int at=indexOfWord(text,w[0]);at>=0;at=indexOfWord(text,w[0],at+1)) {
                boolean free=true;
                for (int i=at;i<at+w[0].length();i++) if (taken[i]) free=false;
                if (!free) continue;
                for (int i=at;i<at+w[0].length();i++) taken[i]=true;
                hits.add(new Hit(at,at+w[0].length(),stat));
            }
        }
        while (lexAt<lex.size()) takeLexicon(lex.get(lexAt++),taken,hits);
        hits.sort((a,b)->a.start-b.start);
        // 「召喚物…」「敵人…」「武器…」 in front of a stat word that is not in the qualified table: never apply the
        // wearer's own stat. The words stay in the text, so the player is told they were not understood.
        for (java.util.Iterator<Hit> it=hits.iterator();it.hasNext();) {
            Hit hit=it.next();
            if (isQualified(hit.stat[0])) continue;
            String before=text.substring(Math.max(0,hit.start-16),hit.start);
            if (SELF_BEFORE.matcher(before).find()) continue;
            boolean builtin=!hit.stat[2].isEmpty();
            if (QUAL_BEFORE.matcher(before).find() || (builtin && QUAL_ADJACENT.matcher(before).find())) {
                plan.unsupportedQualifier=true;
                it.remove();
            }
        }
        // 「不要生命」「沒有混抗」: the stat right after a negator is excluded, not wanted
        StringBuilder blank=new StringBuilder(text);
        for (java.util.Iterator<Hit> it=hits.iterator();it.hasNext();) {
            Hit hit=it.next();
            Matcher neg=NEGATOR.matcher(text.substring(Math.max(0,hit.start-8),hit.start));
            if (!neg.find()) continue;
            String[] twin=NOT_TWIN.get(hit.stat[0]);
            String id=twin!=null?twin[0]:hit.stat[0], label=twin!=null?twin[1]:hit.stat[1];
            final String fid=id;
            if (plan.conditions.stream().noneMatch(c->c.id.equals(fid))) {
                Condition c=new Condition(id,label);
                c.not=true;
                plan.conditions.add(c);
            }
            int from=Math.max(0,hit.start-8)+neg.start();
            for (int i=from;i<hit.end;i++) blank.setCharAt(i,' ');
            it.remove();
        }
        text=blank.toString();
        List<Num> numbers=new ArrayList<>();
        // 「60到90」「60~90」: one number with an upper end (both ends kept; reversed pairs are not a range)
        StringBuilder noRange=new StringBuilder(text);
        Matcher rng=RANGE.matcher(text);
        while (rng.find()) {
            int lo=Integer.parseInt(rng.group(1)),hi=Integer.parseInt(rng.group(2));
            if (lo>=hi) continue;
            Num num=new Num(rng.start(),rng.end(),lo,null);num.rangeMax=hi;numbers.add(num);
            for (int i=rng.start();i<rng.end();i++) noRange.setCharAt(i,' ');
        }
        Matcher m=NUMBER.matcher(noRange.toString());
        while (m.find()) {
            int e=m.end();
            while (e>m.start() && Character.isWhitespace(text.charAt(e-1))) e--;   // 「100 冰抗」 is not glued
            {Num num=new Num(m.start(),e,Integer.parseInt(m.group(1)),m.group(3));num.pct=m.group(2)!=null;numbers.add(num);}
        }
        numbers.sort((x,y)->x.start-y.start);
        // 「火抗或冰抗30」: neighbouring stat words joined by 或 are alternatives sharing the number after the last one
        int groups=0;
        for (int i=0;i+1<hits.size();i++) {
            Hit a=hits.get(i),b=hits.get(i+1);
            if (a.end>b.start || !OR_JOIN.matcher(text.substring(a.end,b.start)).matches()) continue;
            if (a.group==0) a.group=++groups;
            b.group=a.group;
        }
        java.util.Map<Hit,Num> paired=new java.util.LinkedHashMap<>();
        // 1) numbers glued to a word win: 「80血」「混抗20」「總抗性40以上」. A number glued on both sides
        //    (「生命90混抗30」) belongs to the word before it.
        for (Hit hit:hits) for (Num n:numbers) if (!n.used && n.start==hit.end) {n.used=true;paired.put(hit,n);break;}
        for (Hit hit:hits) {
            if (paired.containsKey(hit)) continue;
            for (Num n:numbers) if (!n.used && n.end==hit.start) {n.used=true;paired.put(hit,n);break;}
        }
        // 2) word, fillers, number: 「全抗加起來30」「生命至少 100」
        for (Hit hit:hits) {
            if (paired.containsKey(hit)) continue;
            for (Num n:numbers) {
                if (n.start<hit.end) continue;
                if (!n.used && FILLER.matcher(text.substring(hit.end,n.start)).matches()) {n.used=true;paired.put(hit,n);}
                break;
            }
        }
        // 3) number, spaces, word: 「100 血」
        for (Hit hit:hits) {
            if (paired.containsKey(hit)) continue;
            Num best=null;
            for (Num n:numbers) if (!n.used && n.end<=hit.start && text.substring(n.end,hit.start).trim().isEmpty()) best=n;
            if (best!=null) {best.used=true;paired.put(hit,best);}
        }
        // 4) a Chinese numeral right after a word still without a number: 「血七十」「紅球下限加一」 (a lone digit needs 加／至少)
        for (Hit hit:hits) {
            if (paired.containsKey(hit) || hit.group>0) continue;
            Matcher cn=CN_NUMBER.matcher(text.substring(hit.end));
            if (!cn.find()) continue;
            String digits=cn.group(2);
            boolean multi=digits.length()>1 || digits.contains("十") || digits.contains("百");
            if (!multi && cn.group(1)==null) continue;
            int value=chineseNumber(digits);
            if (value<=0 || value>99999) continue;
            Num num=new Num(hit.end+cn.start(2),hit.end+cn.end(2),value,null);
            num.used=true;paired.put(hit,num);
        }
        // alternatives share the number of the last word of the group
        for (Hit hit:hits) {
            if (hit.group==0 || paired.containsKey(hit)) continue;
            for (Hit other:hits) if (other.group==hit.group && paired.containsKey(other)) {paired.put(hit,paired.get(other));break;}
        }
        // 「生命70以上又低於50」: a second bound on the same stat (a bare 「50以下」 right after the first number)
        java.util.Map<Hit,Num> second=new java.util.HashMap<>();
        for (Hit hit:hits) {
            Num first=paired.get(hit);
            if (first==null || hit.group>0) continue;
            for (Num n:numbers) {
                if (n.used || n.start<first.end || n.bound==null || !(n.bound.equals("以上") || n.bound.equals("以下") || n.bound.equals("以內") || n.bound.equals("以内"))) continue;
                if (CONJ.matcher(text.substring(first.end,n.start)).matches()) {n.used=true;second.put(hit,n);}
                break;
            }
        }
        StringBuilder out=new StringBuilder(text);
        for (Hit hit:hits) {
            Num n=paired.get(hit);
            // a built-in word without a number is not a wish (「血」「生命」 in chatter); a lexicon stat can be (「避免元素異常」)
            if (n==null && !(hit.fromLexicon && hit.end-hit.start>=3 && (takesNoNumber(hit.stat[0]) || hit.end-hit.start>=4 && hit.weight>=3))) continue;
            List<SearchKnowledge.Cand> pool=hit.cands;
            if (pool!=null && n!=null) {   // 「…%」 means the percent wording, a bare number the flat one
                List<SearchKnowledge.Cand> fit=new ArrayList<>();
                for (SearchKnowledge.Cand c:pool) if (c.label.contains("%")==n.pct) fit.add(c);
                if (!fit.isEmpty()) pool=fit;
            }
            String[] stat=hit.stat;
            if (pool!=null) {
                SearchKnowledge.Cand top=pool.get(0);
                boolean clear=pool.size()==1 || top.weight>=2*pool.get(1).weight;
                if (!clear) {
                    if (plan.question==null) plan.question=stateQuestion(plan.source,text.substring(hit.start,hit.end),pool);
                    for (int i=hit.start;i<hit.end;i++) out.setCharAt(i,' ');
                    if (n!=null) for (int i=n.start;i<n.end;i++) out.setCharAt(i,' ');
                    continue;
                }
                stat=new String[]{top.id,top.label,""};
            }
            final String sid=stat[0];
            if (plan.conditions.stream().anyMatch(c->c.id.equals(sid))) continue;
            if (n!=null && takesNoNumber(stat[0])) {   // 「裂痕異域室（階級 2）」: the number is part of the name, not a roll
                plan.conditions.add(new Condition(stat[0],stat[1]));
                for (int i=Math.min(hit.start,n.start);i<Math.max(hit.end,n.end);i++) out.setCharAt(i,' ');
                continue;
            }
            if (n==null) {
                Condition c=new Condition(stat[0],stat[1]);   // no number: the stat just has to be there
                plan.conditions.add(c);
                for (int i=hit.start;i<hit.end;i++) out.setCharAt(i,' ');
                continue;
            }
            String[] percent=n.pct?PERCENT_TWIN.get(stat[0]):null;   // 「能量護盾60%」 is the % increase, not the flat total
            if (percent!=null) stat=new String[]{percent[0],percent[1],""};
            Condition made=condition(stat,n.value,n.bound);
            if (n.rangeMax!=null) {made.min=n.value;made.max=n.rangeMax;}
            Num more=second.get(hit);
            if (more!=null) {
                if (more.bound.equals("以上")) made.min=more.value; else made.max=more.value;
                for (int i=more.start;i<more.end;i++) out.setCharAt(i,' ');
            }
            made.orGroup=hit.group;
            plan.conditions.add(made);
            for (int i=Math.min(hit.start,n.start);i<Math.max(hit.end,n.end);i++) out.setCharAt(i,' ');
        }
        // a group left with one member is no alternative at all
        java.util.Map<Integer,Integer> size=new java.util.HashMap<>();
        for (Condition c:plan.conditions) if (c.orGroup>0) size.merge(c.orGroup,1,Integer::sum);
        for (Condition c:plan.conditions) if (c.orGroup>0 && size.get(c.orGroup)<2) c.orGroup=0;
        return out.toString();
    }

    /** 「X」 could be several stats: let the player pick; each button re-sends the sentence with the pick pinned. */
    private static Question stateQuestion(String source,String word,List<SearchKnowledge.Cand> pool) {
        Question q=new Question("「"+word+"」是哪一個詞綴？");
        int shown=0;
        for (SearchKnowledge.Cand c:pool) {
            if (shown>=5) break;
            int at=source.indexOf(word);
            if (at<0) return null;
            q.options.add(new String[]{c.label,source.substring(0,at)+"[["+c.id+"]]"+source.substring(at+word.length())});
            shown++;
        }
        return q;
    }

    // ---------------------------------------------------------------- fuzzy pass (StatSearch)

    private static final Pattern FRAG=Pattern.compile("[^\\s，,、。;；:：()（）「」\\[\\]!！?？\\uE001]+");
    private static final Pattern NEG_HEAD=Pattern.compile("^(?:不要有|不要|不含|不帶|不带|不能有|不想要|沒有|没有|排除|無|无|不|no|not|without|exclude|excluding)\\s*");

    /**
     * What the exact words did not explain: try consecutive pieces of the leftover text as free descriptions of a stat.
     * A piece is accepted only when it clearly resembles ONE stat (idf-weighted coverage, a margin over the runner-up);
     * a close call becomes a question for the player; anything weaker stays as 「沒看懂」. Never a silent guess.
     */
    /** Runs the weak fuzzy pass but never over item-kind / rarity words (they are read after this). */
    /**
     * Candidate stat ids for a sentence (for the AI second opinion): every stat an exact word could mean, plus the best
     * fuzzy matches of the whole sentence and of every short run of its pieces. Best first, at most {@code max}.
     */
    static List<String> candidateIds(String sentence,int max) {
        String text=boundWords(fold(sentence.trim()).toLowerCase(Locale.ROOT));
        java.util.LinkedHashMap<String,Double> score=new java.util.LinkedHashMap<>();
        StatSearch index=StatSearch.get();
        if (index!=null) {
            List<int[]> frags=new ArrayList<>();
            Matcher m=FRAG.matcher(text);
            while (m.find()) frags.add(new int[]{m.start(),m.end()});
            for (int a=0;a<frags.size();a++) for (int b=a;b<Math.min(frags.size(),a+4);b++) {
                String piece=text.substring(frags.get(a)[0],frags.get(b)[1]);
                String query=NUMBER.matcher(LEFTOVER_FILLER_RE.matcher(piece).replaceAll(" ")).replaceAll(" ");
                if (query.replaceAll("[^\\p{IsHan}a-z]","").length()<2) continue;
                for (StatSearch.Hit h:index.search(query,3)) if (h.recall>=0.5 && h.queryMass>=3.5) score.merge(h.id,h.score*h.recall,Math::max);
            }
            for (StatSearch.Hit h:index.search(NUMBER.matcher(LEFTOVER_FILLER_RE.matcher(text).replaceAll(" ")).replaceAll(" "),8)) score.merge(h.id,h.score*0.8,Math::max);
        }
        // every alias word found in the sentence (built-in words are in STATS)
        String compact=text.replaceAll("[\\s，,、。;；!！?？()（）\\[\\]「」]+","");
        int top=SearchKnowledge.maxAliasLength();
        for (int i=0;i<compact.length();i++) for (int len=Math.min(top,compact.length()-i);len>=2;len--) {
            List<SearchKnowledge.Cand> cs=SearchKnowledge.lookup(compact.substring(i,i+len));
            if (cs!=null) for (SearchKnowledge.Cand c:cs) score.merge(c.id,1.0+Math.min(c.weight,10)/10.0,Math::max);
        }
        for (String[] st:STATS) for (String w:st[2].split("\\|")) {
            String fw=fold(w.toLowerCase(Locale.ROOT));
            if (fw.length()>=2 && compact.contains(fw)) score.merge(st[0],3.0,Math::max);
        }
        List<Map.Entry<String,Double>> list=new ArrayList<>(score.entrySet());
        list.sort((a,b)->Double.compare(b.getValue(),a.getValue()));
        List<String> out=new ArrayList<>();
        for (Map.Entry<String,Double> e:list) {if (out.size()>=max) break;out.add(e.getKey());}
        return out;
    }

    private static String fuzzyGuarded(String rest,Plan plan,boolean strong) {
        char[] guarded=rest.toCharArray();
        for (String[][] table:new String[][][]{RARITIES,CATEGORIES}) for (String[] row:table) for (String word:row[2].split("\\|")) {
            String w=fold(word.toLowerCase(Locale.ROOT));
            if (w.length()<2 && !w.matches("[\\p{IsHan}]")) continue;
            for (int at=rest.indexOf(w);at>=0;at=rest.indexOf(w,at+1)) {
                if (w.matches("[a-z]+") && !isWordAt(rest,at,at+w.length())) continue;
                for (int i=at;i<at+w.length();i++) guarded[i]='\uE001';
            }
        }
        String g=new String(guarded);
        String after=fuzzyPass(g,plan,strong);
        char[] out=new char[rest.length()];
        for (int i=0;i<out.length;i++) out[i]=after.charAt(i)==g.charAt(i)?rest.charAt(i):' ';
        return new String(out);
    }

    private static String fuzzyPass(String text,Plan plan,boolean strong) {
        StatSearch index=StatSearch.get();
        if (index==null) return text;
        List<int[]> frags=new ArrayList<>();
        Matcher m=FRAG.matcher(text);
        while (m.find()) frags.add(new int[]{m.start(),m.end()});
        if (frags.isEmpty()) return text;
        final class Span {int a,b,start,end;StatSearch.Hit hit;double gain;List<StatSearch.Hit> close;boolean neg;}
        List<Span> spans=new ArrayList<>();
        for (int a=0;a<frags.size();a++) {
            for (int b=a;b<Math.min(frags.size(),a+5);b++) {
                int start=frags.get(a)[0],end=frags.get(b)[1];
                if (b>a && end-start>60) break;
                String piece=text.substring(start,end);
                String query=NUMBER.matcher(LEFTOVER_FILLER_RE.matcher(piece).replaceAll(" ")).replaceAll(" ");
                boolean neg=false;
                Matcher ng=NEG_HEAD.matcher(query.trim());
                if (ng.find()) {neg=true;query=query.trim().substring(ng.end());}
                else if (a>0 && frags.get(a-1)[1]==start-1 || a>0 && text.substring(frags.get(a-1)[0],frags.get(a-1)[1]).matches("(不要有|不要|不含|不帶|不带|沒有|没有|排除|無|无|不|no|not|without)")) {
                    neg=a>0 && text.substring(frags.get(a-1)[0],frags.get(a-1)[1]).matches("(不要有|不要|不含|不帶|不带|沒有|没有|排除|無|无|不|no|not|without)");
                }
                if (query.replaceAll("[^\\p{IsHan}a-z]","").length()<2) continue;
                List<StatSearch.Hit> hits=index.search(query,4);
                if (hits.isEmpty()) continue;
                StatSearch.Hit top=hits.get(0);
                if (strong) {   // before the exact words: only a long phrase that is clearly ONE stat
                    if (top.recall<0.85 || hits.size()>1 && hits.get(1).score>top.score*0.8 || top.score<1.6 || top.queryMass<30) continue;
                } else if (top.recall<0.62 || top.queryMass<9 && !(top.queryMass>=3.5 && top.recall>=0.95)) continue;
                Span sp=new Span();
                sp.a=a;sp.b=b;sp.start=start;sp.end=end;sp.hit=top;sp.neg=neg;sp.gain=top.score*top.recall;
                if (hits.size()>1 && hits.get(1).score>=top.score*0.92) {
                    // equally good coverage: the shorter, more specific stat wins when it is clearly shorter; otherwise ask
                    List<StatSearch.Hit> tie=new ArrayList<>();
                    for (StatSearch.Hit h:hits) if (h.score>=top.score*0.92 && h.recall>=top.recall-0.02) tie.add(h);
                    StatSearch.Hit specific=null;
                    for (StatSearch.Hit h:tie) if (specific==null || h.score>specific.score) specific=h;
                    String zhA=SearchKnowledge.catalogZh().get(top.id),zhB=SearchKnowledge.catalogZh().get(tie.get(tie.size()-1).id);
                    boolean oneIsInside=false;
                    // clearly the shortest (most specific) wording among equally covering stats wins
                    StatSearch.Hit shortest=null;
                    for (StatSearch.Hit h:tie) if (shortest==null || h.docMass<shortest.docMass) shortest=h;
                    boolean clearlyShortest=tie.size()>1;
                    for (StatSearch.Hit h:tie) if (h!=shortest && h.docMass<shortest.docMass*1.2) clearlyShortest=false;
                    if (clearlyShortest) {sp.hit=shortest;oneIsInside=true;}
                    int commons=0;StatSearch.Hit theCommon=null;
                    for (StatSearch.Hit h:tie) if (SearchKnowledge.isCommon(h.id)) {commons++;theCommon=h;}
                    if (!oneIsInside && commons==1) {sp.hit=theCommon;oneIsInside=true;}   // the natural affix / pseudo stat is what buyers mean
                    for (StatSearch.Hit h:tie) {
                        String z=SearchKnowledge.catalogZh().get(h.id);
                        int inside=0;
                        for (StatSearch.Hit o:tie) if (o!=h) {String y=SearchKnowledge.catalogZh().get(o.id);if (z!=null && y!=null && y.replaceAll("[#%+ ]","").contains(z.replaceAll("[#%+ ]",""))) inside++;}
                        if (inside==tie.size()-1 && tie.size()>1) {sp.hit=h;oneIsInside=true;}   // its wording is contained in all the others
                    }
                    if (!oneIsInside) {
                        sp.close=new ArrayList<>();
                        for (StatSearch.Hit h:hits) if (h.score>=top.score*0.92) sp.close.add(h);
                    }
                }
                spans.add(sp);
            }
        }
        spans.sort((x,y)->Double.compare(y.gain,x.gain));
        boolean[] usedFrag=new boolean[frags.size()];
        StringBuilder out=new StringBuilder(text);
        for (Span sp:spans) {
            boolean free=true;
            for (int i=sp.a;i<=sp.b;i++) if (usedFrag[i]) free=false;
            if (!free) continue;
            for (int i=sp.a;i<=sp.b;i++) usedFrag[i]=true;
            // the number: inside the piece, else a bare number right next to it
            String piece=text.substring(sp.start,sp.end);
            Matcher nm=NUMBER.matcher(piece);
            Integer value=null;String bound=null;int ns=-1,ne=-1;boolean pct=false;
            if (nm.find()) {value=Integer.parseInt(nm.group(1));bound=nm.group(3);ns=sp.start+nm.start();ne=sp.start+nm.end();pct=nm.group(2)!=null;}
            else {
                for (int[] side:new int[][]{sp.b+1<frags.size()?frags.get(sp.b+1):null,sp.a>0?frags.get(sp.a-1):null}) {
                    if (side==null) continue;
                    Matcher bare=Pattern.compile("^[+＋]?(\\d{1,5})\\s*(%|％)?\\s*(以上|以下|以內|以内|左右|上下|起|\\+|up|多)?$").matcher(text.substring(side[0],side[1]));
                    if (bare.find() && !usedNumberFrag(side,usedFrag,frags)) {value=Integer.parseInt(bare.group(1));bound=bare.group(3);pct=bare.group(2)!=null;ns=side[0];ne=side[1];break;}
                }
            }
            if (sp.close!=null) {   // a close call: ask (once), never pick
                if (plan.question==null) {
                    Question q=new Question("「"+piece.trim()+"」比較像哪一個詞綴？");
                    String src=plan.source;int at=src.indexOf(piece.trim().toLowerCase(Locale.ROOT));
                    for (StatSearch.Hit h:sp.close) {
                        if (at<0) break;
                        String label=SearchKnowledge.catalogZh().get(h.id);
                        if (label!=null) q.options.add(new String[]{label,src.substring(0,at)+"[["+h.id+"]]"+src.substring(at+piece.trim().length())});
                    }
                    if (!q.options.isEmpty()) plan.question=q;
                }
                for (int i=sp.start;i<sp.end;i++) if (out.charAt(i)!='\uE001') out.setCharAt(i,' ');
                continue;
            }
            String id=sp.hit.id;
            if (!strong && (sp.hit.recall<0.92 || sp.hit.score<2.0)) plan.uncertain=true;
            String zh=SearchKnowledge.catalogZh().get(id);
            if (zh==null) zh=id;
            final String fid=id;
            if (plan.conditions.stream().anyMatch(c->c.id.equals(fid))) continue;
            if (sp.neg) {
                Condition c=new Condition(id,zh);c.not=true;plan.conditions.add(c);
            } else if (value==null) {
                if (!takesNoNumber(id)) continue;   // a stat with a roll needs the player's number: do not invent a bare condition
                plan.conditions.add(new Condition(id,zh));
            } else if (takesNoNumber(id)) {
                plan.conditions.add(new Condition(id,zh));
            } else plan.conditions.add(condition(new String[]{id,zh,""},value,bound));
            for (int i=sp.start;i<sp.end;i++) if (out.charAt(i)!='\uE001') out.setCharAt(i,' ');
            if (ns>=0) for (int i=ns;i<ne;i++) out.setCharAt(i,' ');
        }
        return out.toString();
    }

    private static boolean usedNumberFrag(int[] side,boolean[] used,List<int[]> frags) {
        for (int i=0;i<frags.size();i++) if (frags.get(i)==side) return used[i];
        return false;
    }

    private static java.util.Set<String> kindWords;
    private static synchronized java.util.Set<String> kindWords() {
        if (kindWords==null) {
            java.util.Set<String> out=new java.util.HashSet<>();
            for (String[][] table:new String[][][]{RARITIES,CATEGORIES}) for (String[] row:table) if (!row[0].equals("weapon")) for (String w:row[2].split("\\|")) out.add(fold(w.toLowerCase(Locale.ROOT)));
            kindWords=out;
        }
        return kindWords;
    }

    /** An alias that spans a space is read as two words when one of them is an item kind or rarity (「胸甲 能量護盾300」). */
    private static boolean crossesKindWord(String text,int start,int end) {
        String piece=text.substring(start,end);
        if (piece.indexOf(' ')<0) return false;
        for (String token:piece.split(" +")) if (!token.isEmpty() && kindWords().contains(token)) return true;
        return false;
    }

    private static final Pattern NEG_PREFIX=Pattern.compile("^(不要有|不要|不含|不帶|不带|沒有|没有|排除|無|无|不)(.+)$");

    /** 「不要生命」 is "not" + 「生命」, not a stat of its own, when the rest is a word we already know. */
    private static boolean negatedPlainWord(String alias) {
        Matcher n=NEG_PREFIX.matcher(alias);
        if (!n.find()) return false;
        String rest=n.group(2);
        return isBuiltIn(rest) || SearchKnowledge.lookup(rest)!=null;
    }

    /** Stats whose official text has no # (a keyword affix) or several # (a range): the player gives no single number for them. */
    private static boolean takesNoNumber(String id) {
        String zh=SearchKnowledge.catalogZh().get(id);
        if (zh==null) return false;
        int hashes=0;
        for (int i=0;i<zh.length();i++) if (zh.charAt(i)=='#') hashes++;
        return hashes!=1;
    }

    private static boolean isWordAt(String text,int start,int end) {
        return (start==0 || !Character.isLetter(text.charAt(start-1))) && (end>=text.length() || !Character.isLetter(text.charAt(end)));
    }

    @SuppressWarnings("unchecked")
    private static void takeLexicon(Object[] m,boolean[] taken,List<Hit> hits) {
        int start=(int)m[0],end=(int)m[1];
        for (int i=start;i<end;i++) if (taken[i]) return;
        for (int i=start;i<end;i++) taken[i]=true;
        List<SearchKnowledge.Cand> cs=(List<SearchKnowledge.Cand>)m[2];
        SearchKnowledge.Cand best=cs.get(0);
        Hit h=new Hit(start,end,new String[]{best.id,best.label,""});
        h.fromLexicon=true;
        h.weight=best.weight;
        if (cs.size()>1) h.cands=cs;
        hits.add(h);
    }

    private static boolean isQualified(String id) {
        for (String[] q:QUALIFIED) if (q[2].equals(id)) return true;
        return false;
    }

    private static int indexOfWord(String text,String word) {return indexOfWord(text,word,0);}

    /** Latin words (es, int, ms…) must stand alone; CJK words match anywhere. */
    private static int indexOfWord(String text,String word,int from) {
        int at=text.indexOf(word,from);
        if (at<0 || !word.matches("[a-z ]+")) return at;
        while (at>=0) {
            boolean left=at==0 || !Character.isLetter(text.charAt(at-1));
            int end=at+word.length();
            boolean right=end>=text.length() || !Character.isLetter(text.charAt(end));
            if (left && right) return at;
            at=text.indexOf(word,at+1);
        }
        return -1;
    }

    private static Condition condition(String[] stat,int value,String bound) {
        Condition c=new Condition(stat[0],stat[1]);
        if (bound!=null && (bound.equals("以下") || bound.equals("以內") || bound.equals("以内"))) c.max=value;
        else if (bound!=null && (bound.equals("左右") || bound.equals("上下"))) {
            c.min=(int)Math.floor(value*0.9);
            c.max=(int)Math.ceil(value*1.1);
        } else c.min=value;
        return c;
    }


    /** Official trade search body (same shape the upstream core sends). */
    static JSONObject request(Plan plan,String realm) {
        try {
            JSONObject query=new JSONObject().put("status",new JSONObject().put("option",TradeStatus.option()));
            boolean intl="intl".equals(realm);
            if (plan.unique!=null) {
                query.put("name",intl?plan.unique.ref:plan.unique.name);
                String type=intl?plan.unique.baseRef:plan.unique.baseName;
                if (!type.isEmpty()) query.put("type",type);
            }
            JSONArray filters=new JSONArray();
            JSONObject armour=new JSONObject();
            JSONObject miscF=new JSONObject(), weaponF=new JSONObject();
            JSONArray notFilters=new JSONArray();
            for (Condition c:plan.conditions) {
                if (!c.not && (c.id.startsWith("misc.") || c.id.startsWith("weapon."))) {
                    JSONObject range=new JSONObject();
                    if (c.dmin!=null) range.put("min",c.dmin); else if (c.min!=null) range.put("min",c.min);
                    if (c.dmax!=null) range.put("max",c.dmax); else if (c.max!=null) range.put("max",c.max);
                    (c.id.startsWith("misc.")?miscF:weaponF).put(c.id.substring(c.id.indexOf('.')+1),range);
                    continue;
                }
                if (c.not) {JSONObject no=statFilter(c);if (!no.getJSONObject("value").has("option")) no.remove("value");notFilters.put(no);continue;}
                if (c.orGroup>0 && !c.id.startsWith("armour.")) continue;   // sent in its own "count" group below
                if (c.id.startsWith("armour.")) {
                    JSONObject range=new JSONObject();
                    if (c.min!=null) range.put("min",c.min);
                    if (c.max!=null) range.put("max",c.max);
                    armour.put(c.id.substring(7),range);
                    continue;
                }
                filters.put(statFilter(c));
            }
            JSONArray groups=new JSONArray().put(new JSONObject().put("type","and").put("filters",filters));
            java.util.Map<Integer,JSONArray> anyOf=new java.util.TreeMap<>();
            for (Condition c:plan.conditions) {
                if (c.not || c.orGroup==0 || c.id.startsWith("armour.")) continue;
                anyOf.computeIfAbsent(c.orGroup,k->new JSONArray()).put(statFilter(c));
            }
            for (JSONArray alternatives:anyOf.values()) groups.put(new JSONObject().put("type","count").put("filters",alternatives).put("value",new JSONObject().put("min",1)));
            if (notFilters.length()>0) groups.put(new JSONObject().put("type","not").put("filters",notFilters));
            query.put("stats",groups);
            if (plan.baseName!=null && plan.unique==null) query.put("type",intl?plan.baseRef:plan.baseName);
            JSONObject type=new JSONObject();
            if (plan.category!=null) type.put("category",new JSONObject().put("option",plan.category));
            if (plan.rarity!=null && plan.unique==null) type.put("rarity",new JSONObject().put("option",plan.rarity));
            else if (plan.unique==null && plan.category!=null) type.put("rarity",new JSONObject().put("option","nonunique"));
            JSONObject all=new JSONObject();
            if (type.length()>0) all.put("type_filters",new JSONObject().put("filters",type));
            if (plan.corrupted!=null) miscF.put("corrupted",new JSONObject().put("option",String.valueOf(plan.corrupted)));
            // 穢生：交易站欄位是 mutated（見 TradeStatus.foulborn）。指定傳奇時兩個方向都送，普通版不混穢生、穢生版不混普通版。
            if (plan.unique!=null) miscF.put("mutated",new JSONObject().put("option",String.valueOf(plan.foulborn)));
            if (miscF.length()>0) all.put("misc_filters",new JSONObject().put("filters",miscF));
            if (weaponF.length()>0) all.put("weapon_filters",new JSONObject().put("filters",weaponF));
            if (armour.length()>0) all.put("armour_filters",new JSONObject().put("filters",armour));
            if (plan.priceMax!=null) all.put("trade_filters",new JSONObject().put("filters",new JSONObject().put("price",
                new JSONObject().put("max",plan.priceMax).put("option",plan.priceCurrency==null?"chaos":plan.priceCurrency))));
            if (plan.links!=null) all.put("socket_filters",new JSONObject().put("filters",
                new JSONObject().put("links",new JSONObject().put("min",plan.links))));
            query.put("filters",all);
            return new JSONObject().put("query",query).put("sort",new JSONObject().put("price","asc"));
        } catch (org.json.JSONException impossible) {throw new IllegalStateException(impossible);}
    }

    /** Ctrl+C-style text for the normal price screen (uniques; currency / gems / cards via PriceText). */
    static String priceText(Plan plan) {
        if (plan.unique!=null) {
            Item item=plan.unique;
            if (item.baseName.isEmpty()) return null;
            return "物品種類: "+(item.itemClass.isEmpty()?"腰帶":item.itemClass)+"\n稀有度: 傳奇\n"
                +(plan.foulborn?"穢生 ":"")+item.name+"\n"+item.baseName+"\n--------\n物品等級: 84\n";
        }
        if (plan.other!=null) return PriceText.fromPage(plan.other.name,new ArrayList<>(),Poedb.aliasCategory(plan.other.slug));
        return null;
    }

    /** Human-readable summary lines for the confirmation screen. */
    static List<String> describe(Plan plan,String realm) {
        List<String> out=new ArrayList<>();
        out.add("伺服器："+("intl".equals(realm)?"國際服":"台服"));
        if (plan.unique!=null) out.add("物品："+(plan.foulborn?"穢生 ":"")+plan.unique.name+"（"+plan.unique.ref+"）");
        if (plan.other!=null) out.add("物品："+plan.other.name);
        if (plan.baseName!=null) out.add("基底："+plan.baseName+"（"+plan.baseRef+"）");
        if (plan.categoryLabel!=null) out.add("種類："+plan.categoryLabel+"（非傳奇）");
        for (Condition c:plan.conditions) out.add("條件："+c.describe());
        if (plan.links!=null) out.add("連線："+plan.links+" 連以上");
        if (plan.rarity!=null && plan.unique==null) out.add("稀有度："+plan.rarityLabel);
        if (plan.corrupted!=null) out.add(plan.corrupted?"腐化：是":"腐化：否");
        if (plan.priceMax!=null) out.add("預算：最多 "+GeminiSearch.number(plan.priceMax)+" "+GeminiSearch.currencyLabel(plan.priceCurrency));
        if (plan.question!=null) out.add("待確認："+plan.question.text);
        return out;
    }

    // ---------------------------------------------------------------- AI fallback

    /** Prompt for Claude: the sentence plus the only ids it may use. */
    static String aiPrompt(String sentence,List<Poedb.Entry> items) {
        StringBuilder stats=new StringBuilder(), kinds=new StringBuilder(), names=new StringBuilder();
        java.util.Set<String> shown=new java.util.LinkedHashSet<>();
        for (String[] s:STATS) {stats.append(s[0]).append(" = ").append(s[1]).append('\n');shown.add(s[0]);}
        // the stats the local search thinks the sentence may mean (every searchable gear stat is in the catalog)
        for (String id:candidateIds(sentence,40)) {
            if (!shown.add(id)) continue;
            String zh=SearchKnowledge.catalogZh().get(id),en=SearchKnowledge.catalogEn().get(id);
            stats.append(id).append(" = ").append(zh==null?id:zh);
            if (en!=null && !en.isEmpty()) stats.append(" | ").append(en);
            stats.append('\n');
        }
        for (String[] k:CATEGORIES) kinds.append(k[0]).append(" = ").append(k[1]).append('\n');
        for (Poedb.Entry e:items) names.append(e.slug).append(" = ").append(e.name).append('\n');
        return "你是 Path of Exile 1（流亡黯道）交易站搜尋助手。把玩家的一句話轉成搜尋條件。\n"
            +"玩家：「"+sentence+"」\n"
            +"可用的詞綴（只能用這些 id；一個 id 對應清單裡那一行的意思，請選意思最貼近的）：\n"+stats
            +"可用的物品種類：\n"+kinds
            +(items.isEmpty()?"":"可能的物品（slug = 名稱，只能用這些 slug）：\n"+names)
            +"規則：\n"
            +"- 玩家常打錯字、用口語、簡體或簡稱（例：血＝生命、混抗＝混沌抗性、6L／6連＝6 連線、穢生＝Foulborn），請照意思推測。\n"
            +"- 限定詞要分清楚：「召喚物／小人／隨從」「圖騰」「陷阱／地雷」「光環」「敵人」「武器」「技能」是限定對象的詞綴，不能換成玩家自己的同名詞綴；清單裡沒有對應的就不要硬選，寫在 note。\n"
            +"- 數值：op 用 min（以上、至少、+N 起）、max（以下、最多）、about（左右、大約）、none（沒講數字）；value 是句子裡講的數字。\n"
            +"- 「不要／不含／沒有／排除」的詞綴放 exclude（只放 id），不要放進 stats。「空前綴／空後綴／留空」填 empty_prefix／empty_suffix 的個數。\n"
            +"- 沒講的欄位留空字串或 null，不要編造；真的看不懂的部分寫在 note。\n"
            +"只輸出一行 JSON：{\"item\":\"slug 或空字串\",\"category\":\"種類 id 或空字串\",\"rarity\":\"unique、rare、magic、normal 或空字串\",\"realm\":\"tw、intl 或空字串\","
            +"\"links\":連線數或null,\"corrupted\":true、false或null,\"foulborn\":true或false,\"empty_prefix\":個數或null,\"empty_suffix\":個數或null,"
            +"\"stats\":[{\"id\":\"…\",\"op\":\"min|max|about|none\",\"value\":數字或null}],\"exclude\":[\"id\"],\"note\":\"看不懂的部分，一句話\"}";
    }

    /** Applies Claude's JSON onto a plan, keeping only ids from the lists above. */
    static Plan fromAi(String reply,List<Poedb.Entry> items,Items index) {
        String text=ClaudeVision.clean(reply==null?"":reply);
        int open=text.indexOf('{'), close=text.lastIndexOf('}');
        if (open<0 || close<=open) return null;
        try {
            JSONObject json=new JSONObject(text.substring(open,close+1));
            Plan plan=new Plan();
            String realm=json.optString("realm");
            if (realm.equals("tw") || realm.equals("intl")) plan.realm=realm;
            if (json.has("links") && !json.isNull("links")) {
                int n=(int)Math.round(json.optDouble("links",0));
                if (n>=2 && n<=6) plan.links=n;
            }
            plan.foulborn=json.optBoolean("foulborn",false);
            String slug=json.optString("item");
            for (Poedb.Entry e:items) if (e.slug.equals(slug) && !slug.isEmpty()) {
                Item unique=index.byRef.get(norm(slug.replace('_',' ')));
                if (unique!=null) plan.unique=unique; else plan.other=e;
            }
            String category=json.optString("category");
            for (String[] k:CATEGORIES) if (k[0].equals(category) && plan.unique==null) {plan.category=k[0];plan.categoryLabel=k[1];}
            String rarity=json.optString("rarity");
            if (plan.unique==null) for (String[] r:RARITIES) if (r[0].equals(rarity)) {plan.rarity=r[0];plan.rarityLabel=r[1];}
            if (json.has("corrupted") && !json.isNull("corrupted")) plan.corrupted=json.optBoolean("corrupted");
            int[] empty={0,0};
            if (json.has("empty_prefix") && !json.isNull("empty_prefix")) empty[0]=json.optInt("empty_prefix",0);
            if (json.has("empty_suffix") && !json.isNull("empty_suffix")) empty[1]=json.optInt("empty_suffix",0);
            if (empty[0]>0) {Condition c=new Condition("pseudo.pseudo_number_of_empty_prefix_mods","空前綴");c.min=empty[0];plan.conditions.add(c);}
            if (empty[1]>0) {Condition c=new Condition("pseudo.pseudo_number_of_empty_suffix_mods","空後綴");c.min=empty[1];plan.conditions.add(c);}
            JSONArray stats=json.optJSONArray("stats");
            if (stats!=null) for (int i=0;i<stats.length();i++) {
                JSONObject s=stats.optJSONObject(i);
                if (s==null) continue;
                String id=s.optString("id");
                String label=null;
                for (String[] known:STATS) if (known[0].equals(id)) label=known[1];
                if (label==null && SearchKnowledge.knows(id)) label=SearchKnowledge.catalogZh().get(id);
                if (label==null) continue;   // an id the lists did not offer: dropped, never trusted
                final String fid=id;
                if (plan.conditions.stream().anyMatch(c->c.id.equals(fid))) continue;
                Condition c;
                if (s.has("op")) {
                    String op=s.optString("op");
                    Integer v=s.has("value") && !s.isNull("value")?(int)Math.round(s.optDouble("value")):null;
                    if (op.equals("none") || v==null) c=new Condition(id,label);
                    else c=condition(new String[]{id,label,""},v,op.equals("max")?"以下":op.equals("about")?"左右":"以上");
                } else {   // older replies: min / max
                    c=new Condition(id,label);
                    if (s.has("min") && !s.isNull("min")) c.min=(int)Math.round(s.optDouble("min"));
                    if (s.has("max") && !s.isNull("max")) c.max=(int)Math.round(s.optDouble("max"));
                    if (c.min==null && c.max==null) continue;
                }
                plan.conditions.add(c);
            }
            JSONArray exclude=json.optJSONArray("exclude");
            if (exclude!=null) for (int i=0;i<exclude.length();i++) {
                String id=exclude.optString(i);
                String label=null;
                for (String[] known:STATS) if (known[0].equals(id)) label=known[1];
                if (label==null && SearchKnowledge.knows(id)) label=SearchKnowledge.catalogZh().get(id);
                if (label==null) continue;
                String[] twin=NOT_TWIN.get(id);
                final String fid=twin!=null?twin[0]:id;
                if (plan.conditions.stream().anyMatch(c->c.id.equals(fid))) continue;
                Condition c=new Condition(fid,twin!=null?twin[1]:label);
                c.not=true;
                plan.conditions.add(c);
            }
            return plan.understood()?plan:null;
        } catch (org.json.JSONException bad) {return null;}
    }
}
