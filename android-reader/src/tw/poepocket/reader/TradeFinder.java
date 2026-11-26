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

    static final class Condition {
        final String id, label;
        Integer min, max;
        /** 「不要／沒有 X」: the listing must NOT have this stat (trade "not" group). */
        boolean not;
        Condition(String id,String label) {this.id=id;this.label=label;}
        String describe() {
            if (not) return "排除 "+label;
            if (min!=null && max!=null) return label+" "+min+"～"+max;
            if (min!=null) return label+" ≥ "+min;
            if (max!=null) return label+" ≤ "+max;
            return label;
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
        /** A condition that could mean two things (「三抗30」): the search waits until the player picks. */
        Question question;
        String category, categoryLabel;
        final List<Condition> conditions=new ArrayList<>();
        boolean understood() {return unique!=null || other!=null || category!=null || !conditions.isEmpty() || links!=null || rarity!=null || corrupted!=null || question!=null;}
        /** Only "how much is X": goes to the normal price screen. */
        boolean priceOnly() {return (unique!=null || other!=null) && category==null && conditions.isEmpty() && links==null && rarity==null && corrupted==null && question==null;}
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
                            bases.put(row.optString("refName"),new String[]{row.optString("name"),row.getJSONObject("craftable").optString("category")});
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
        {"pseudo.pseudo_total_resistance","總抗性","總抗性|總抗|全部抗性|全抗|总抗性|总抗|total res"},
        {"pseudo.pseudo_total_elemental_resistance","元素抗性","元素抗性|元素抗|三抗|元抗|ele res"},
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
        {"accessory.amulet","項鍊","項鍊|项链|護身符|护身符|項鏈|amulet|ammy"},
        {"accessory.belt","腰帶","腰帶|腰带|belt"},
        {"armour.chest","胸甲","胸甲|衣服|body armour|chest"},
        {"armour.helmet","頭盔","頭盔|头盔|帽子|helmet"},
        {"armour.gloves","手套","手套|gloves"},
        {"armour.boots","鞋子","鞋子|靴子|鞋|boots"},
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
    };

    /** Rarity words → {trade option, label}. Longest words first within a row. */
    static final String[][] RARITIES={
        {"unique","傳奇","傳奇|传奇|暗金|橘裝|橘装|橘色|橘|unique"},
        {"rare","稀有","稀有|黃裝|黄装|黃色|黄色|rare"},
        {"magic","魔法","魔法|藍裝|蓝装|藍色|蓝色|magic"},
        {"normal","普通","普通|白裝|白装|白色|normal"},
    };

    private static final Pattern EACH_ELE=Pattern.compile("(三抗|三元素抗性|元素抗性|元素抗|元抗)\\s*(?:各|每個|每个|每種|每种|分別|分别|都|皆)\\s*(?:至少|最少|要|有|大於|大于|超過|超过|達到|达到|在)?\\s*(\\d{1,3})\\s*(?:%|％)?\\s*(以上|以下|以內|以内|起|\\+|up)?");
    private static final Pattern BARE_ELE=Pattern.compile("(三抗|三元素抗性|元素抗性|元素抗|元抗)\\s*(?:至少|最少|要|有|大於|大于|超過|超过|達到|达到|在)?\\s*(\\d{1,3})\\s*(?:%|％)?\\s*(以上|以下|以內|以内|起|\\+|up)?");
    private static final String[][] ELE_EACH={
        {"pseudo.pseudo_total_fire_resistance","火焰抗性"},
        {"pseudo.pseudo_total_cold_resistance","冰冷抗性"},
        {"pseudo.pseudo_total_lightning_resistance","閃電抗性"},
    };

    /** 空前綴／空後綴／留一後／空兩個詞綴: the item still has N free prefix / suffix slots (trade pseudo stats). */
    private static final Pattern EMPTY=Pattern.compile("(?:(?:留空|空出|空|留|剩|保留)\\s*([一二兩两三1-3])?|([一二兩两三1-3])\\s*個?\\s*空)\\s*個?\\s*(前綴|前缀|後綴|后缀|詞綴|词缀|前|後|后|綴|缀)");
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

    private static final Pattern LINKS=Pattern.compile("([3-6])\\s*(?:連|连|l(?![a-z])|link)|([三四五六])(?:連|连)");

    /** Glue words that mean nothing on their own; what is left after removing them is shown as 「沒看懂」. */
    private static final String LEFTOVER_FILLER="(的話|詞綴|裝備|物品|東西|道具|私我|密我|有的|來交易|價格好談|價格好說|好談|好說|不要垃圾|收|求|的|要|有|以上|以下|以內|左右|超過|超过|至少|最少|大於|大于|達到|和|跟|與|与|及|且|還要|还要|而且|並且|还有|還有|一件|一個|一个|一條|一条|件|個|條|可以|最好|就好|給我|给我|一下|謝謝|谢谢|[/／+＋、，,。.!！~～:：=])";

    private static final Pattern NUMBER=Pattern.compile("(\\d{1,5})\\s*(%|％)?\\s*(以上|以下|以內|以内|左右|上下|起|\\+|up|多)?");

    static String norm(String text) {return text.toLowerCase(Locale.ROOT).replaceAll("[\\s　'’,，、。·．\\-]+","");}

    /** Search-box sentence that means "find me something to buy". */
    static boolean isFindRequest(String text) {
        String t=text.trim();
        return t.matches("^(找|買|买|幫我|帮我|我要買|我要买|想買|想买)[\\s\\S]*") && t.length()>=3;
    }

    static Plan parse(String sentence,Items items) {
        Plan plan=new Plan();
        String text=sentence.trim();
        String lower=text.toLowerCase(Locale.ROOT);
        if (lower.matches(".*(國際服|国际服|國際|国际|intl|global).*")) plan.realm="intl";
        else if (lower.matches(".*(台服|臺服|台版|tw服).*")) plan.realm="tw";
        if (lower.contains("穢生") || lower.contains("秽生") || lower.contains("foulborn")) plan.foulborn=true;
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
            String w=t.text.toLowerCase(Locale.ROOT);
            if (!lowered.contains(w)) continue;
            if (t.kind.equals("rarity") && plan.rarity==null) {plan.rarity=t.value;plan.rarityLabel=t.label;}
            else if (t.kind.equals("category") && plan.category==null) {plan.category=t.value;plan.categoryLabel=t.label;}
            else if (!t.kind.equals("ignore") && !t.kind.equals("rarity") && !t.kind.equals("category")) continue;   // stat words are read with the numbers
            lowered=lowered.replace(w," ");
        }
        rest=lowered;

        // free affix slots: 「空前綴」「留一後」「空兩個詞綴」
        Matcher empty=EMPTY.matcher(rest);
        while (empty.find()) {
            String n=empty.group(1)!=null?empty.group(1):empty.group(2);
            int count=n==null?1:"二".equals(n)||"兩".equals(n)||"两".equals(n)?2:"三".equals(n)?3:"一".equals(n)?1:Integer.parseInt(n);
            String kind=empty.group(3);
            boolean prefix=kind.startsWith("前"), suffix=kind.startsWith("後")||kind.startsWith("后");
            String id=prefix?"pseudo.pseudo_number_of_empty_prefix_mods":suffix?"pseudo.pseudo_number_of_empty_suffix_mods":"pseudo.pseudo_number_of_empty_affix_mods";
            if (plan.conditions.stream().noneMatch(x->x.id.equals(id))) {
                Condition c=new Condition(id,prefix?"空前綴":suffix?"空後綴":"空詞綴");
                c.min=count;
                plan.conditions.add(c);
            }
        }
        rest=empty.replaceAll(" ");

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

        // a unique by its 台服 name (longest match), then the player alias table
        String compact=norm(rest);
        Item best=null;
        for (Item item:items.byName.values()) {
            if (compact.contains(norm(item.name)) && (best==null || item.name.length()>best.name.length())) best=item;
        }
        if (best!=null) {plan.unique=best;compact=compact.replace(norm(best.name),"");}
        else {
            String guess=compact.replaceAll("(的|戒指|戒|項鍊|腰帶|胸甲|頭盔|手套|鞋子|鞋|盾牌|盾|箭袋|珠寶)$","");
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
                for (String word:kind[2].split("\\|")) if (compact.contains(word)) {hit=word;break;}
                if (hit!=null) {plan.category=kind[0];plan.categoryLabel=kind[1];compact=compact.replaceFirst(Pattern.quote(hit),"");break;}
            }
        }
        plan.leftover=compact.replaceAll(LEFTOVER_FILLER,"");
        return plan;
    }

    /** 腐化／未腐化: set on the plan, blanked out of the text. */
    static String readCorrupted(String text,Plan plan) {
        String t=text;
        Matcher not=Pattern.compile("(未腐化|沒腐化|没腐化|不要腐化|不腐化|非腐化)").matcher(t);
        if (not.find()) {plan.corrupted=Boolean.FALSE;t=not.replaceAll(" ");}
        else if (t.contains("腐化")) {plan.corrupted=Boolean.TRUE;t=t.replace("腐化"," ");}
        return t;
    }

    /** 傳奇／稀有／魔法／普通 words (only when no item was named): set on the plan, blanked out of the text. */
    static String readRarity(String text,Plan plan) {
        String t=text;
        for (String[] r:RARITIES) {
            if (plan.rarity!=null) break;
            for (String word:r[2].split("\\|")) {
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

    static boolean isBuiltIn(String normalizedWord) {return knownWords().contains(normalizedWord);}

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
        Hit(int start,int end,String[] stat) {this.start=start;this.end=end;this.stat=stat;}
    }

    private static final class Num {
        final int start,end,value;final String bound;boolean used;
        Num(int start,int end,int value,String bound) {this.start=start;this.end=end;this.value=value;this.bound=bound;}
    }

    /** Words allowed between a stat word and its number: 「全抗加起來30」「生命至少 90」「混抗要30」. */
    private static final Pattern FILLER=Pattern.compile("[\\s]*(加起來|加起来|總共|总共|合計|合计|至少|最少|要|有|大於|大于|超過|超过|達到|达到|在|=|:|：|\\s)*[\\s]*");

    /**
     * Pairs stat words with numbers. First every word takes the number right after it (fillers allowed);
     * only a word still without a number may take an unused number written just before it ("100血").
     * Returns the text with the used words and numbers blanked out.
     */
    static String readConditions(String text,Plan plan) {
        // stat words, longest first, no overlaps
        List<Hit> hits=new ArrayList<>();
        boolean[] taken=new boolean[text.length()];
        List<String[]> words=new ArrayList<>();
        for (String[] stat:STATS) for (String word:stat[2].split("\\|")) words.add(new String[]{word.toLowerCase(Locale.ROOT),stat[0]});
        for (LearnedTerms.Term t:LearnedTerms.all().values()) if (t.kind.equals("stat")) words.add(new String[]{t.text.toLowerCase(Locale.ROOT),t.value});
        for (Map.Entry<String,String[]> k:SearchKnowledge.all().entrySet()) words.add(new String[]{k.getKey(),k.getValue()[0]});
        words.sort((a,b)->b[0].length()-a[0].length());
        for (String[] w:words) {
            String[] stat=null;
            for (String[] st:STATS) if (st[0].equals(w[1])) stat=st;
            if (stat==null) stat=SearchKnowledge.stat(w[1]);
            if (stat==null) continue;
            for (int at=indexOfWord(text,w[0]);at>=0;at=indexOfWord(text,w[0],at+1)) {
                boolean free=true;
                for (int i=at;i<at+w[0].length();i++) if (taken[i]) free=false;
                if (!free) continue;
                for (int i=at;i<at+w[0].length();i++) taken[i]=true;
                hits.add(new Hit(at,at+w[0].length(),stat));
            }
        }
        hits.sort((a,b)->a.start-b.start);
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
        Matcher m=NUMBER.matcher(text);
        while (m.find()) {
            int e=m.end();
            while (e>m.start() && Character.isWhitespace(text.charAt(e-1))) e--;   // 「100 冰抗」 is not glued
            numbers.add(new Num(m.start(),e,Integer.parseInt(m.group(1)),m.group(3)));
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
        StringBuilder out=new StringBuilder(text);
        for (Hit hit:hits) {
            Num n=paired.get(hit);
            if (n==null) continue;
            if (plan.conditions.stream().anyMatch(c->c.id.equals(hit.stat[0]))) continue;
            plan.conditions.add(condition(hit.stat,n.value,n.bound));
            for (int i=Math.min(hit.start,n.start);i<Math.max(hit.end,n.end);i++) out.setCharAt(i,' ');
        }
        return out.toString();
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
            JSONObject query=new JSONObject().put("status",new JSONObject().put("option","online"));
            boolean intl="intl".equals(realm);
            if (plan.unique!=null) {
                query.put("name",intl?plan.unique.ref:plan.unique.name);
                String type=intl?plan.unique.baseRef:plan.unique.baseName;
                if (!type.isEmpty()) query.put("type",type);
            }
            JSONArray filters=new JSONArray();
            JSONObject armour=new JSONObject();
            JSONArray notFilters=new JSONArray();
            for (Condition c:plan.conditions) {
                if (c.not) {notFilters.put(new JSONObject().put("id",c.id).put("disabled",false));continue;}
                if (c.id.startsWith("armour.")) {
                    JSONObject range=new JSONObject();
                    if (c.min!=null) range.put("min",c.min);
                    if (c.max!=null) range.put("max",c.max);
                    armour.put(c.id.substring(7),range);
                    continue;
                }
                JSONObject value=new JSONObject();
                if (c.min!=null) value.put("min",c.min);
                if (c.max!=null) value.put("max",c.max);
                filters.put(new JSONObject().put("id",c.id).put("value",value).put("disabled",false));
            }
            JSONArray groups=new JSONArray().put(new JSONObject().put("type","and").put("filters",filters));
            if (notFilters.length()>0) groups.put(new JSONObject().put("type","not").put("filters",notFilters));
            query.put("stats",groups);
            JSONObject type=new JSONObject();
            if (plan.category!=null) type.put("category",new JSONObject().put("option",plan.category));
            if (plan.rarity!=null && plan.unique==null) type.put("rarity",new JSONObject().put("option",plan.rarity));
            else if (plan.unique==null && plan.category!=null) type.put("rarity",new JSONObject().put("option","nonunique"));
            JSONObject all=new JSONObject();
            if (type.length()>0) all.put("type_filters",new JSONObject().put("filters",type));
            if (plan.corrupted!=null) all.put("misc_filters",new JSONObject().put("filters",
                new JSONObject().put("corrupted",new JSONObject().put("option",String.valueOf(plan.corrupted)))));
            if (armour.length()>0) all.put("armour_filters",new JSONObject().put("filters",armour));
            if (plan.links!=null) all.put("socket_filters",new JSONObject().put("filters",
                new JSONObject().put("links",new JSONObject().put("min",plan.links))));
            // 穢生: the trade sites no longer have a foulborn filter (upstream note, 2026-11), so the
            // search lists both; the price screen (Ctrl+C text with 「穢生」) handles it properly.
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
        if (plan.foulborn && !plan.priceOnly()) out.add("注意：交易站沒有「穢生」篩選，結果會混一般版本");
        else if (plan.other!=null) out.add("物品："+plan.other.name);
        if (plan.categoryLabel!=null) out.add("種類："+plan.categoryLabel+"（非傳奇）");
        for (Condition c:plan.conditions) out.add("條件："+c.describe());
        if (plan.links!=null) out.add("連線："+plan.links+" 連以上");
        if (plan.rarity!=null && plan.unique==null) out.add("稀有度："+plan.rarityLabel);
        if (plan.corrupted!=null) out.add(plan.corrupted?"腐化：是":"腐化：否");
        if (plan.question!=null) out.add("待確認："+plan.question.text);
        return out;
    }

    // ---------------------------------------------------------------- AI fallback

    /** Prompt for Claude: the sentence plus the only ids it may use. */
    static String aiPrompt(String sentence,List<Poedb.Entry> items) {
        StringBuilder stats=new StringBuilder(), kinds=new StringBuilder(), names=new StringBuilder();
        for (String[] s:STATS) stats.append(s[0]).append(" = ").append(s[1]).append('\n');
        for (String[] k:CATEGORIES) kinds.append(k[0]).append(" = ").append(k[1]).append('\n');
        for (Poedb.Entry e:items) names.append(e.slug).append(" = ").append(e.name).append('\n');
        return "你是 Path of Exile 1（流亡黯道）交易站搜尋助手。把玩家的一句話轉成搜尋條件。\n"
            +"玩家：「"+sentence+"」\n"
            +"可用的詞綴（只能用這些 id）：\n"+stats
            +"可用的物品種類：\n"+kinds
            +"可能的物品（slug = 名稱，只能用這些 slug）：\n"+names
            +"玩家常打錯字、用口語或簡稱（例：血＝生命、混抗＝混沌抗性、6L／6連＝6 連線、穢生＝Foulborn），請照意思推測；真的猜不到的寫在 note。\n"
            +"只輸出一行 JSON：{\"item\":\"slug 或空字串\",\"category\":\"種類 id 或空字串\",\"realm\":\"tw、intl 或空字串\","
            +"\"links\":連線數或null,\"foulborn\":true或false,"
            +"\"stats\":[{\"id\":\"…\",\"min\":數字或null,\"max\":數字或null}],\"note\":\"看不懂的部分，一句話\"}";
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
            JSONArray stats=json.optJSONArray("stats");
            if (stats!=null) for (int i=0;i<stats.length();i++) {
                JSONObject s=stats.optJSONObject(i);
                if (s==null) continue;
                for (String[] known:STATS) if (known[0].equals(s.optString("id"))) {
                    Condition c=new Condition(known[0],known[1]);
                    if (s.has("min") && !s.isNull("min")) c.min=(int)Math.round(s.optDouble("min"));
                    if (s.has("max") && !s.isNull("max")) c.max=(int)Math.round(s.optDouble("max"));
                    if (c.min!=null || c.max!=null) plan.conditions.add(c);
                }
            }
            return plan.understood()?plan:null;
        } catch (org.json.JSONException bad) {return null;}
    }
}
