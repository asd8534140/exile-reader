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
        Condition(String id,String label) {this.id=id;this.label=label;}
        String describe() {
            if (min!=null && max!=null) return label+" "+min+"～"+max;
            if (min!=null) return label+" ≥ "+min;
            if (max!=null) return label+" ≤ "+max;
            return label;
        }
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
        String category, categoryLabel;
        final List<Condition> conditions=new ArrayList<>();
        boolean understood() {return unique!=null || other!=null || category!=null || !conditions.isEmpty() || links!=null;}
        /** Only "how much is X": goes to the normal price screen. */
        boolean priceOnly() {return (unique!=null || other!=null) && category==null && conditions.isEmpty() && links==null;}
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
    };

    private static final Pattern LINKS=Pattern.compile("([3-6])\\s*(?:連|连|l(?![a-z])|link)|([三四五六])(?:連|连)");

    /** Glue words that mean nothing on their own; what is left after removing them is shown as 「沒看懂」. */
    private static final String LEFTOVER_FILLER="(的話|的|要|有|以上|以下|以內|左右|超過|超过|至少|最少|大於|大于|達到|和|跟|與|与|及|且|還要|还要|而且|並且|还有|還有|一件|一個|一个|一條|一条|件|個|條|可以|最好|就好|給我|给我|一下|謝謝|谢谢|[/／+＋、，,。.!！~～:：=])";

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
        words.sort((a,b)->b[0].length()-a[0].length());
        for (String[] w:words) {
            String[] stat=null;
            for (String[] st:STATS) if (st[0].equals(w[1])) stat=st;
            for (int at=indexOfWord(text,w[0]);at>=0;at=indexOfWord(text,w[0],at+1)) {
                boolean free=true;
                for (int i=at;i<at+w[0].length();i++) if (taken[i]) free=false;
                if (!free) continue;
                for (int i=at;i<at+w[0].length();i++) taken[i]=true;
                hits.add(new Hit(at,at+w[0].length(),stat));
            }
        }
        hits.sort((a,b)->a.start-b.start);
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
            for (Condition c:plan.conditions) {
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
            query.put("stats",new JSONArray().put(new JSONObject().put("type","and").put("filters",filters)));
            JSONObject type=new JSONObject();
            if (plan.category!=null) type.put("category",new JSONObject().put("option",plan.category));
            if (plan.unique==null && plan.category!=null) type.put("rarity",new JSONObject().put("option","nonunique"));
            JSONObject all=new JSONObject();
            if (type.length()>0) all.put("type_filters",new JSONObject().put("filters",type));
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
