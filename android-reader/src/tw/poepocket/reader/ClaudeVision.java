package tw.poepocket.reader;

import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/**
 * Reads the hovered item tooltip from a whole game screenshot with Claude (Messages API, REST)
 * and returns it rewritten in the in-game Ctrl+C text format, so the normal ExileAppraiser
 * text path parses and prices it.  Uses the user's own key; nothing else is sent.
 */
final class ClaudeVision {
    static final String NO_ITEM="NO_ITEM";
    static final String PROMPT=
        "這是 Path of Exile 1（繁體中文客戶端，透過 GeForce NOW 串流）的遊戲畫面截圖。\n"
        +"找出畫面上目前顯示的那一個物品說明框（游標或手把選取的物品，通常是有彩色標題列的黑底框）。"
        +"畫面上的虛擬手把按鈕、浮窗按鈕、背包格子都不是說明框，請忽略。\n"
        +"如果同時出現兩個以上的物品說明框（例如按 Alt 或對比時，旁邊會多出身上已裝備物品的說明框，常標示「目前裝備」「已裝備」或在另一側），"
        +"只抄寫目前選取的那一個：不是標示已裝備的、靠近游標或選取框的那一個。絕對不要把兩個說明框的內容混在一起。\n"
        +"把說明框內容改寫成遊戲內按 Ctrl+C 複製出來的文字格式，只輸出這段文字，不要任何說明或 Markdown：\n"
        +"物品種類: <依基底推斷的物品種類，例如 戒指、護身符、腰帶、胸甲、頭盔、手套、鞋子、盾、地圖、輔助寶石、技能寶石、可堆疊通貨>\n"
        +"稀有度: <依標題顏色：橘/棕=傳奇、黃=稀有、藍=魔法、白=普通、青綠=寶石、通貨=通貨>\n"
        +"<名稱>\n<基底（傳奇、稀有才有第二行）>\n--------\n"
        +"之後每個區塊照說明框由上而下的順序，區塊之間用一行 -------- 分隔：屬性（如 格擋率、護甲、等級、品質）、"
        +"物品等級（有顯示才寫）、固定詞綴（說明框裡第一條分隔線後的隱性詞綴）、詞綴、腐化等。\n"
        +"為了速度，不要寫需求、插槽、斜體故事文字、使用說明，只寫查價需要的內容。\n"
        +"畫面是繁體中文就照上面的繁中格式；畫面是英文（英文客戶端或網站）就整段改用英文 Ctrl+C 格式（Item Class: / Rarity: / Item Level: 與英文詞綴）。\n"
        +"【嚴格保留原文，禁止翻譯】名稱、基底、每一條詞綴都照畫面上的原文逐字照抄：畫面是英文就抄英文"
        +"（例如 Recover 5% of Energy Shield when you Block 就原封不動寫 Recover 5% of Energy Shield when you Block），"
        +"畫面是中文就抄中文。絕對不可以把任何一行翻譯成另一種語言，也不要改寫、潤飾、補字或換成同義詞；"
        +"看不清楚的字照看到的寫，App 會自己拿官方字庫比對。字形相近的字（例如 獸/獄）要特別小心。\n"
        +"稀有度看不出來（標題被遮住、顏色不明）就把稀有度那一行留空白，不要猜；說明框有「未鑑定／Unidentified」就在詞綴區塊最後加一行 未鑑定；"
        +"不是裝備的特殊物品（例如屍體）照圖上的類型與等級抄，不要改寫成別的種類。\n"
        +"規則：數字、正負號、百分比、小數點完全照圖上；看不到的值不要寫、不要猜（例如沒顯示物品等級就不寫）；"
        +"詞綴每條一行。如果說明框有顯示詳細詞綴（像 { 前綴 \"…\"（階級：1）— 生命 } 這種標題行，或數值後面有 (10-20) 這種範圍），"
        +"要逐字保留這些標題行與範圍；全形（）括號內的提示說明和斜體故事文字可省略。\n"
        +"如果畫面上沒有任何物品說明框，只輸出 "+NO_ITEM;

    static final class Result {
        final String text, model;
        final int inputTokens, outputTokens;
        final long millis;
        Result(String text,String model,int in,int out,long ms) {this.text=text;this.model=model;inputTokens=in;outputTokens=out;millis=ms;}
    }

    static Result read(String apiKey,String model,byte[] jpeg) throws IOException {return readWith(apiKey,model,jpeg,PROMPT,2048);}

    /** Same screenshot call with another instruction (倉庫估價 uses its own prompt). */
    static Result readWith(String apiKey,String model,byte[] jpeg,String prompt,int maxTokens) throws IOException {
        try {return read(apiKey,model,jpeg,true,prompt,maxTokens);}
        catch (IOException error) {
            // If this API version ever rejects the thinking-off setting, fall back to the default once.
            if (error.getMessage()!=null && error.getMessage().contains("HTTP 400") && error.getMessage().toLowerCase(java.util.Locale.ROOT).contains("thinking"))
                return read(apiKey,model,jpeg,false,prompt,maxTokens);
            throw error;
        }
    }

    private static Result read(String apiKey,String model,byte[] jpeg,boolean thinkingOff,String prompt,int maxTokens) throws IOException {
        long start=android.os.SystemClock.elapsedRealtime();
        JSONObject body;
        try {
            body=new JSONObject()
                .put("model",model)
                .put("max_tokens",maxTokens)
                .put("output_config",new JSONObject().put("effort","low"))
                // Transcription needs no reasoning: thinking off is the biggest latency saving.
                // Haiku 5.5 accepts "disabled" at low effort; Sonnet 5.5 turns it off with "between_tools".
                .put("thinking",thinkingOff?new JSONObject().put("type",model.equals(ClaudeKey.SONNET)?"between_tools":"disabled"):null)
                .put("messages",new JSONArray().put(new JSONObject().put("role","user").put("content",new JSONArray()
                    .put(new JSONObject().put("type","image").put("source",new JSONObject()
                        .put("type","base64").put("media_type","image/jpeg")
                        .put("data",android.util.Base64.encodeToString(jpeg,android.util.Base64.NO_WRAP))))
                    .put(new JSONObject().put("type","text").put("text",prompt)))));
        } catch (org.json.JSONException impossible) {throw new IOException(impossible);}
        return send(apiKey,model,body,start);
    }

    /**
     * Text-only question (no image): used to guess what a player's slang means and to turn a
     * sentence into a trade search. Same endpoint, key and model choice as the screenshot reader.
     */
    static Result ask(String apiKey,String model,String prompt,int maxTokens) throws IOException {
        long start=android.os.SystemClock.elapsedRealtime();
        JSONObject body;
        try {
            body=new JSONObject()
                .put("model",model)
                .put("max_tokens",maxTokens)
                .put("output_config",new JSONObject().put("effort","low"))
                .put("thinking",new JSONObject().put("type",model.equals(ClaudeKey.SONNET)?"between_tools":"disabled"))
                .put("messages",new JSONArray().put(new JSONObject().put("role","user").put("content",prompt)));
        } catch (org.json.JSONException impossible) {throw new IOException(impossible);}
        return send(apiKey,model,body,start);
    }

    /** Multi-turn chat: {@code messages} is [{role, content}], {@code system} the persona card. */
    static Result chat(String apiKey,String model,String system,JSONArray messages,int maxTokens) throws IOException {
        long start=android.os.SystemClock.elapsedRealtime();
        JSONObject body;
        try {
            body=new JSONObject()
                .put("model",model)
                .put("max_tokens",maxTokens)
                .put("output_config",new JSONObject().put("effort","low"))
                .put("thinking",new JSONObject().put("type",model.equals(ClaudeKey.SONNET)?"between_tools":"disabled"))
                .put("system",system)
                .put("messages",messages);
        } catch (org.json.JSONException impossible) {throw new IOException(impossible);}
        return send(apiKey,model,body,start);
    }

    private static Result send(String apiKey,String model,JSONObject body,long start) throws IOException {
        HttpURLConnection c=(HttpURLConnection)new URL("https://api.anthropic.com/v1/messages").openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(90000);
        c.setRequestMethod("POST");
        c.setDoOutput(true);
        c.setRequestProperty("content-type","application/json");
        c.setRequestProperty("x-api-key",apiKey);
        c.setRequestProperty("anthropic-version","2026-10-21");
        byte[] payload=body.toString().getBytes(StandardCharsets.UTF_8);
        c.setFixedLengthStreamingMode(payload.length);
        try (OutputStream out=c.getOutputStream()) {out.write(payload);}
        int status=c.getResponseCode();
        String text;
        try (InputStream in=status>=400?c.getErrorStream():c.getInputStream()) {text=in==null?"":read(in);}
        finally {c.disconnect();}
        if (status!=200) throw new IOException(describe(status,text));
        try {
            JSONObject reply=new JSONObject(text);
            if ("refusal".equals(reply.optString("stop_reason"))) throw new IOException("AI 拒絕處理這個請求");
            StringBuilder out=new StringBuilder();
            JSONArray content=reply.optJSONArray("content");
            if (content!=null) for (int i=0;i<content.length();i++) {
                JSONObject block=content.getJSONObject(i);
                if ("text".equals(block.optString("type"))) out.append(block.optString("text"));
            }
            JSONObject usage=reply.optJSONObject("usage");
            return new Result(clean(out.toString()),model,usage==null?0:usage.optInt("input_tokens"),
                usage==null?0:usage.optInt("output_tokens"),android.os.SystemClock.elapsedRealtime()-start);
        } catch (org.json.JSONException bad) {throw new IOException("AI 回應格式錯誤");}
    }

    /**
     * 截圖 AI 文字的完整校正順序（App 與離線重播 tests/ScreenshotPriceReplay 共用同一個函式）：
     * 寶石 → 英文畫面整段轉英文（有轉就不再走繁中校正）／繁中：英文名轉繁中、通貨誤標傳奇、名稱基底校正 → 裝備基底不是通貨。
     */
    static String correctAll(String text,java.util.Collection<String> gemNames,ItemEvidence catalog,UniqueFingerprints prints,StringBuilder notes) {
        String corrected=correctGem(text,gemNames,notes);
        String unified=unifyLanguage(corrected,catalog,prints,notes);
        if (!unified.equals(corrected)) corrected=unified;
        else {
            corrected=correctEnglishName(corrected,catalog,notes);   // Chinese text with an English name / blank rarity
            corrected=correctRarity(corrected,catalog,notes);   // a unique the AI called 通貨
            corrected=correctHeadings(corrected,catalog,prints,notes);
        }
        return correctEquipmentCurrency(corrected,catalog,notes);   // an equipment base is never 通貨
    }

    /** {@link #identify} result: the unique (English name) the mods identify, or whether to price it as a rare (and ask). */
    static final class Identity {
        final String unique;
        final boolean rare, confirm;
        Identity(String unique,boolean rare,boolean confirm) {this.unique=unique;this.rare=rare;this.confirm=confirm;}
    }

    /**
     * 名稱不是這個基底上的傳奇（被截斷、寫錯、或其實是稀有被誤標傳奇）：用詞綴指紋決定，不只看名稱。
     * 只有一個候選傳奇可靠地對上 → 是它；基底上根本沒有傳奇 → 稀有；其他 → 先當稀有查並「稀有度待確認」（查價頁有改稀有度的按鈕）。
     * {@code pool}：候選傳奇英文名（null＝這個基底上全部）。
     */
    static Identity identify(String text,String name,String base,java.util.List<String> pool,ItemEvidence catalog,UniqueFingerprints prints,StringBuilder notes) {
        java.util.List<String> candidates=pool!=null?pool:catalog.enUniquesOnBase(base);
        if (candidates.isEmpty()) {
            if (!catalog.knownBase(base)) return new Identity(null,false,false);
            notes.append("「").append(name).append("」不在傳奇清單、這個基底也沒有傳奇，改當稀有查 ");
            return new Identity(null,true,false);
        }
        java.util.List<String> mods=UniqueFingerprints.mods(text);
        java.util.List<UniqueFingerprints.Match> ranked=prints==null?new java.util.ArrayList<>():prints.rank(candidates,mods);
        String found=UniqueFingerprints.reliable(ranked);
        if (found!=null) {
            UniqueFingerprints.Match m=ranked.get(0);
            notes.append("依詞綴認出傳奇 ").append(catalog.zhName(found)).append("（指紋 ").append(m.matched).append("/").append(m.size).append(" 條相符） ");
            return new Identity(found,false,false);
        }
        StringBuilder maybe=new StringBuilder();
        for (UniqueFingerprints.Match m:ranked) if (m.matched>0 && maybe.length()<40) maybe.append(maybe.length()==0?"":"、").append(catalog.zhName(m.unique));
        notes.append("「").append(name).append("」不在傳奇清單")
            .append(prints!=null && UniqueFingerprints.noneMatch(ranked,mods.size())?"、詞綴也不像這個基底的傳奇":"")
            .append("，先改當稀有查；稀有度待確認").append(maybe.length()>0?"（也可能是 "+maybe+"）":"").append(" ");
        return new Identity(null,true,true);
    }

    /**
     * Correct the name/base lines of AI output with the item database. Returns the corrected text;
     * notes (e.g. 「名稱校正 A→B」) are appended to {@code notes}. Package-private for tests.
     */
    /**
     * The AI sometimes writes 稀有度: 通貨 for a unique that is not currency (user report: 意涵之光 / 三相珠寶 became 通貨, lost its
     * modifier and priced the wrong thing). When the name is exactly a unique's name (and fits the base line), the rarity becomes 傳奇.
     * Real currency never has a base line plus a unique's name, so nothing else is touched.
     */
    static String correctRarity(String text,ItemEvidence catalog,StringBuilder notes) {
        String[] lines=text.split("\n",-1);
        int rarity=-1;
        for (int i=0;i<lines.length;i++) if (lines[i].matches("\\s*(稀有度|Rarity)\\s*[:：].*")) {rarity=i;break;}
        if (rarity<0 || rarity+1>=lines.length) return text;
        String kind=lines[rarity].replaceFirst("^.*?[:：]\\s*","").trim();
        if (!kind.equals("通貨") && !kind.equalsIgnoreCase("Currency")) return text;
        String name=lines[rarity+1].trim();
        String base=rarity+2<lines.length && !lines[rarity+2].trim().startsWith("--")?lines[rarity+2].trim():"";
        if (base.isEmpty() || !catalog.knownUnique(name,base)) return text;
        notes.append("稀有度校正 通貨→傳奇 ");
        lines[rarity]="稀有度: 傳奇";
        return String.join("\n",lines);
    }

    private static final String[][] CLASS_EN={
        {"護身符","Amulets"},{"項鍊","Amulets"},{"戒指","Rings"},{"腰帶","Belts"},{"胸甲","Body Armours"},{"頭盔","Helmets"},{"手套","Gloves"},
        {"鞋子","Boots"},{"靴子","Boots"},{"盾","Shields"},{"盾牌","Shields"},{"箭袋","Quivers"},{"爪","Claws"},{"匕首","Daggers"},{"符文匕首","Rune Daggers"},
        {"法杖","Wands"},{"短杖","Wands"},{"單手劍","One Hand Swords"},{"細劍","Thrusting One Hand Swords"},{"雙手劍","Two Hand Swords"},
        {"單手斧","One Hand Axes"},{"雙手斧","Two Hand Axes"},{"單手錘","One Hand Maces"},{"雙手錘","Two Hand Maces"},{"權杖","Sceptres"},
        {"長杖","Staves"},{"戰杖","Warstaves"},{"弓","Bows"},{"珠寶","Jewels"},{"深淵珠寶","Abyss Jewels"},{"生命藥劑","Life Flasks"},
        {"魔力藥劑","Mana Flasks"},{"複合藥劑","Hybrid Flasks"},{"功能藥劑","Utility Flasks"},{"地圖","Maps"},{"可堆疊通貨","Stackable Currency"},
        {"技能寶石","Skill Gems"},{"輔助寶石","Support Gems"},{"命運卡","Divination Cards"},{"地圖碎片","Map Fragments"},{"酊劑","Tinctures"}};
    private static final String[][] RARITY_EN={{"傳奇","Unique"},{"稀有","Rare"},{"魔法","Magic"},{"普通","Normal"},{"通貨","Currency"},{"寶石","Gem"},{"命運卡","Divination Card"}};
    private static final String[][] PROPERTY_EN={
        {"物品等級","Item Level"},{"品質","Quality"},{"護甲","Armour"},{"閃避值","Evasion Rating"},{"能量護盾","Energy Shield"},{"格擋率","Chance to Block"},
        {"物理傷害","Physical Damage"},{"元素傷害","Elemental Damage"},{"暴擊機率","Critical Strike Chance"},{"每秒攻擊次數","Attacks per Second"},
        {"武器範圍","Weapon Range"},{"等級","Level"},{"堆疊數量","Stack Size"},{"地圖階級","Map Tier"},{"插槽","Sockets"}};

    /**
     * 英文畫面（網站上的 Maxroll／pobb.in 或英文客戶端）：AI 常寫成「繁中標題＋英文名稱／詞綴」的混合文字。
     * App 依「有沒有中文字」決定核心語言，混合文字一律被當繁中解析，英文詞綴與名稱全部變 item.unknown。
     * 詞綴主要是英文時，把整段轉成核心認得的英文 Ctrl+C 格式：標題列、稀有度、屬性名換英文，名稱／基底用雙語目錄換成官方英文名。
     * 傳奇名稱被截斷時，只在該基底上唯一一個英文名以它開頭的傳奇才補完；名稱和基底順序顛倒會換回來；
     * 名稱不在任何傳奇清單、基底認得時改當稀有查（來源註記寫明）。不認得的中文行省略並註記。中文詞綴為主就原樣交回。
     */
    static String unifyLanguage(String text,ItemEvidence catalog,StringBuilder notes) {return unifyLanguage(text,catalog,null,notes);}

    static String unifyLanguage(String text,ItemEvidence catalog,UniqueFingerprints prints,StringBuilder notes) {
        String[] lines=text.split("\n",-1);
        int english=0, chinese=0;
        boolean pastHeader=false;
        for (String raw:lines) {
            String line=raw.trim();
            if (line.startsWith("--")) {pastHeader=true;continue;}
            if (!pastHeader || line.isEmpty() || line.matches("[^:：]{1,8}[:：].*")) continue;   // headings and 屬性: 值 lines do not decide
            if (line.matches(".*[\\u3400-\\u9fff].*")) chinese++; else if (line.matches(".*[A-Za-z]{3,}.*")) english++;
        }
        if (english==0 || english<=chinese) return text;
        StringBuilder dropped=new StringBuilder();
        int rarity=-1, nameAt=-1;
        java.util.List<String> out=new java.util.ArrayList<>();
        boolean sawClass=false;
        for (int i=0;i<lines.length;i++) {
            String line=lines[i].trim();
            java.util.regex.Matcher kv=java.util.regex.Pattern.compile("^([^:：]{1,10})\\s*[:：]\\s*(.*)$").matcher(line);
            if (kv.matches() && kv.group(1).matches(".*[\\u3400-\\u9fff].*")) {
                String key=kv.group(1).trim(), value=kv.group(2).trim();
                if (key.equals("物品種類")) {
                    String en="Unknown";
                    for (String[] c:CLASS_EN) if (c[0].equals(value)) en=c[1];
                    out.add("Item Class: "+en);sawClass=true;continue;
                }
                if (key.equals("稀有度")) {
                    String en="";
                    for (String[] r:RARITY_EN) if (r[0].equals(value)) en=r[1];
                    if (en.isEmpty() && value.matches("[A-Za-z ]+")) en=value;
                    rarity=out.size();
                    out.add("Rarity: "+en);continue;
                }
                String en=null;
                for (String[] p:PROPERTY_EN) if (p[0].equals(key)) en=p[1];
                if (en!=null && !value.matches(".*[\\u3400-\\u9fff].*")) {out.add(en+": "+value);continue;}
                dropped.append(line).append("；");continue;
            }
            if (line.equals("未鑑定")) {out.add("Unidentified");continue;}
            if (line.matches(".*[\\u3400-\\u9fff].*") && !(rarity>=0 && out.size()<=rarity+2)) {dropped.append(line).append("；");continue;}
            out.add(lines[i]);
        }
        if (!sawClass) out.add(0,"Item Class: Unknown");
        if (rarity<0) {
            for (int i=0;i<out.size();i++) if (out.get(i).startsWith("Rarity:")) rarity=i;
        }
        if (rarity>=0 && rarity+1<out.size()) {
            String kind=out.get(rarity).substring("Rarity:".length()).trim();
            nameAt=rarity+1;
            int baseAt=nameAt+1<out.size() && !out.get(nameAt+1).trim().startsWith("--")?nameAt+1:-1;
            String name=out.get(nameAt).trim(), base=baseAt>0?out.get(baseAt).trim():"";
            boolean foulborn=false;
            java.util.regex.Matcher fb=java.util.regex.Pattern.compile("^(?i:foulborn|穢生)\\s*(.+)$").matcher(name);
            if (fb.matches()) {foulborn=true;name=fb.group(1).trim();}
            // name and base written the other way round (base first)
            if (baseAt>0 && catalog.enItemName(name)!=null && catalog.enItemName(base)==null && catalog.enUnique(name)==null) {
                notes.append("名稱／基底順序對調 ");
                String t=name;name=base;base=t;
            }
            String baseEn=base.isEmpty()?null:catalog.enItemName(base);
            if (baseEn!=null && !baseEn.equals(base)) {notes.append("基底改英文 ").append(base).append("→").append(baseEn).append(" ");base=baseEn;}
            if (kind.equals("Unique") || kind.isEmpty() && baseAt>0) {
                String[] u=catalog.enUnique(name);
                if (u==null && !base.isEmpty()) {
                    java.util.List<String> starts=catalog.uniquesStartingWith(base,name);
                    if (starts.size()==1) {notes.append("名稱補完 ").append(name).append("→").append(starts.get(0)).append(" ");name=starts.get(0);u=new String[]{name,base};}
                    else if (catalog.enItemName(base)!=null) {
                        Identity id=identify(String.join("\n",out),name,base,starts.size()>1?starts:null,catalog,prints,notes);
                        if (id.unique!=null) {name=id.unique;u=new String[]{name,base};}
                        else if (foulborn) notes.append("穢生傳奇名稱待確認 ");   // 穢生一定是傳奇：不改稀有
                        else if (id.rare) {out.set(rarity,"Rarity: Rare");kind="Rare";}
                    }
                }
                if (u!=null) {
                    if (!u[0].equals(name)) notes.append("名稱改英文 ").append(name).append("→").append(u[0]).append(" ");
                    name=u[0];
                    if (base.isEmpty() && !u[1].isEmpty()) base=u[1];
                    if (kind.isEmpty()) {out.set(rarity,"Rarity: Unique");kind="Unique";}
                }
            } else if (kind.isEmpty() || kind.equals("Currency") || kind.equals("Normal")) {
                String item=catalog.enItemName(name);
                if (item!=null) {
                    if (!item.equals(name)) notes.append("名稱改英文 ").append(name).append("→").append(item).append(" ");
                    name=item;
                    if (kind.isEmpty()) {out.set(rarity,"Rarity: Currency");notes.append("缺稀有度，當通貨查 ");}
                }
            }
            out.set(nameAt,(foulborn?"Foulborn ":"")+name);
            if (baseAt>0) out.set(baseAt,base);
        }
        if (dropped.length()>0) notes.append("省略看不懂的中文行：").append(dropped).append(" ");
        notes.append("英文畫面，改用英文格式查 ");
        return String.join("\n",out);
    }

    /**
     * 裝備基底被標成「通貨」（實機：未鑑定的亡命之戒被寫成 可堆疊通貨／通貨，查到別的東西）：裝備絕不是通貨。
     * 稀有度從文字看不出來（未鑑定時傳奇與稀有都只顯示基底名），先當稀有查，並在來源註記「稀有度待確認」，查價頁會給「改當傳奇／普通查」按鈕。
     */
    static String correctEquipmentCurrency(String text,ItemEvidence catalog,StringBuilder notes) {
        String[] lines=text.split("\n",-1);
        int rarity=-1;
        for (int i=0;i<lines.length;i++) if (lines[i].matches("\\s*(稀有度|Rarity)\\s*[:：].*")) {rarity=i;break;}
        if (rarity<0 || rarity+1>=lines.length) return text;
        String kind=lines[rarity].replaceFirst("^.*?[:：]\\s*","").trim();
        if (!kind.isEmpty() && !kind.equals("通貨") && !kind.equalsIgnoreCase("Currency")) return text;
        String name=lines[rarity+1].trim();
        if (!catalog.isEquipmentBase(name)) return text;
        boolean english=lines[rarity].trim().startsWith("Rarity");
        lines[rarity]=english?"Rarity: Rare":"稀有度: 稀有";
        for (int i=0;i<lines.length;i++) if (lines[i].matches("\\s*(物品種類|Item Class)\\s*[:：].*(通貨|Currency).*")) lines[i]=english?"Item Class: Unknown":"物品種類: 裝備";
        notes.append("稀有度待確認（").append(name).append(" 是裝備基底，不是通貨；先當稀有查） ");
        return String.join("\n",lines);
    }

    /**
     * 英文畫面／缺稀有度的物品（幽魂屍體、通貨、碎片…）：核心只認官方繁中名。名稱在雙語清單裡剛好是一個非傳奇物品時，
     * 改成繁中名；稀有度行缺少或空白時補成核心認得的通貨格式，物品等級照圖（不猜）。不認得就原樣。
     */
    static String correctEnglishName(String text,ItemEvidence catalog,StringBuilder notes) {
        String[] lines=text.split("\n",-1);
        int rarity=-1;
        for (int i=0;i<lines.length;i++) if (lines[i].matches("\\s*(稀有度|Rarity)\\s*[:：].*")) {rarity=i;break;}
        boolean hasRarity=rarity>=0 && !lines[rarity].replaceFirst("^.*?[:：]\\s*","").trim().isEmpty();
        if (hasRarity) {
            if (rarity+1>=lines.length) return text;
            String kind=lines[rarity].replaceFirst("^.*?[:：]\\s*","").trim();
            if (kind.equals("寶石")) return text;
            boolean unique=kind.equals("傳奇")||kind.equalsIgnoreCase("Unique");
            boolean named=unique || kind.equals("稀有")||kind.equalsIgnoreCase("Rare")||kind.equals("魔法")||kind.equalsIgnoreCase("Magic");
            if (named) {   // English screenshot: unique name and base → official Chinese; rare/magic: only the base line
                if (unique) {
                    String zhName=catalog.zhUniqueName(lines[rarity+1].trim());
                    if (zhName!=null && !zhName.equals(lines[rarity+1].trim())) {notes.append("名稱改繁中 ").append(lines[rarity+1].trim()).append("→").append(zhName).append(" ");lines[rarity+1]=zhName;}
                }
                int baseAt=rarity+2;
                if (baseAt<lines.length && !lines[baseAt].trim().startsWith("--")) {
                    String zhBase=catalog.zhItemName(lines[baseAt].trim());
                    if (zhBase!=null && !zhBase.equals(lines[baseAt].trim())) {notes.append("基底改繁中 ").append(lines[baseAt].trim()).append("→").append(zhBase).append(" ");lines[baseAt]=zhBase;}
                }
                return String.join("\n",lines);
            }
            String zh=catalog.zhItemName(lines[rarity+1].trim());
            if (zh!=null && !zh.equals(lines[rarity+1].trim())) {notes.append("名稱改繁中 ").append(lines[rarity+1].trim()).append("→").append(zh).append(" ");lines[rarity+1]=zh;}
            return String.join("\n",lines);
        }
        // no usable 稀有度 line: the item name is the first line the catalog knows
        for (int i=0;i<lines.length && i<6;i++) {
            String line=lines[i].trim();
            if (line.isEmpty() || line.startsWith("--") || line.matches("\\s*(物品種類|Item Class|稀有度|Rarity)\\s*[:：].*")) continue;
            String zh=catalog.zhItemName(line);
            if (zh==null) return text;
            String level="";
            java.util.regex.Matcher m=java.util.regex.Pattern.compile("(?:物品等級|Item Level)\\s*[:：]\\s*(\\d+)").matcher(text);
            if (m.find()) level="\n--------\n物品等級: "+m.group(1);
            notes.append("缺稀有度，補成通貨格式：").append(line).append("→").append(zh).append(" ");
            return "物品種類: 可堆疊通貨\n稀有度: 通貨\n"+zh+level;
        }
        return text;
    }

    static String correctHeadings(String text,ItemEvidence catalog,StringBuilder notes) {return correctHeadings(text,catalog,null,notes);}

    static String correctHeadings(String text,ItemEvidence catalog,UniqueFingerprints prints,StringBuilder notes) {
        String[] lines=text.split("\n",-1);
        int rarity=-1;
        for (int i=0;i<lines.length;i++) if (lines[i].matches("\\s*(稀有度|Rarity)\\s*[:：].*")) {rarity=i;break;}
        if (rarity<0 || rarity+1>=lines.length) return text;
        String kind=lines[rarity].replaceFirst("^.*?[:：]\\s*","").trim();
        boolean unique=kind.equals("傳奇")||kind.equalsIgnoreCase("Unique");
        boolean rare=kind.equals("稀有")||kind.equalsIgnoreCase("Rare");
        if (!unique && !rare) return text;
        int nameAt=rarity+1, baseAt=rarity+2;
        if (baseAt>=lines.length || lines[baseAt].trim().startsWith("--")) return text;
        if (unique) {
            // 異化（Foulborn）傳奇：AI 常寫成「Foulborn 名稱 基底」同一行、中英混合。核心只認「穢生 名稱」，所以先拆開再校正。
            String nameLine=lines[nameAt].trim(), baseLine=lines[baseAt].trim();
            java.util.regex.Matcher foul=java.util.regex.Pattern.compile("^(?i:foulborn|穢生)\\s*(.+)$").matcher(nameLine);
            if (foul.matches()) {
                String rest=foul.group(1).trim();
                if (!baseLine.isEmpty() && rest.endsWith(baseLine) && rest.length()>baseLine.length()) rest=rest.substring(0,rest.length()-baseLine.length()).trim();
                else {
                    int cut=rest.lastIndexOf(' ');
                    if (cut>0) {
                        String tail=rest.substring(cut+1);
                        int diff=0;
                        if (tail.length()==baseLine.length()) for (int i=0;i<tail.length();i++) if (tail.charAt(i)!=baseLine.charAt(i)) diff++;
                        if (tail.length()==baseLine.length() && diff<=1 || catalog.fixBase(tail).equals(catalog.fixBase(baseLine))) rest=rest.substring(0,cut).trim();
                    }
                }
                String[] fixedFoul=catalog.correctHeading(rest,baseLine,true);
                String name=fixedFoul[0];
                java.util.List<String> onBase=catalog.uniquesOnBase(fixedFoul[1]);
                if (!onBase.contains(name)) {
                    if (onBase.size()==1) name=onBase.get(0);
                    else if (!onBase.isEmpty()) {
                        StringBuilder quiet=new StringBuilder();
                        Identity id=prints==null?null:identify(text,rest,fixedFoul[1],null,catalog,prints,quiet);
                        if (id!=null && id.unique!=null) {name=catalog.zhName(id.unique);notes.append(quiet);}
                        else notes.append("名稱待確認（").append(rest).append("；可能是 ").append(String.join("、",onBase)).append("） ");
                    }
                }
                lines[nameAt]="穢生 "+name;
                if (!fixedFoul[1].equals(baseLine)) lines[baseAt]=fixedFoul[1];
                notes.append("異化傳奇 ").append(rest).append("→").append(name).append(" ");
                return String.join("\n",lines);
            }
        }
        String[] fixed=catalog.correctHeading(lines[nameAt].trim(),lines[baseAt].trim(),unique);
        if (unique && !fixed[0].equals(lines[nameAt].trim())) {notes.append("名稱校正 ").append(lines[nameAt].trim()).append("→").append(fixed[0]).append(" ");lines[nameAt]=fixed[0];}
        if (!fixed[1].equals(lines[baseAt].trim())) {notes.append("基底校正 ").append(lines[baseAt].trim()).append("→").append(fixed[1]).append(" ");lines[baseAt]=fixed[1];}
        if (unique) {
            // AI 常把稀有裝備標成傳奇（原標題被遮住時）：名稱不是這個基底上的任何傳奇，核心必回 item.unknown。
            // 基底認得、名稱不在傳奇清單 → 改當稀有查（來源註記寫明；若其實是新傳奇，可在買裝頁自己改）。
            String finalName=lines[nameAt].trim(), finalBase=lines[baseAt].trim();
            java.util.List<String> onBase=catalog.uniquesOnBase(finalBase);
            if (catalog.knownBase(finalBase) && !onBase.contains(finalName) && !catalog.isUniqueName(finalName)) {
                Identity id=identify(text,finalName,finalBase,null,catalog,prints,notes);
                if (id.unique!=null) lines[nameAt]=catalog.zhName(id.unique);
                else if (id.rare) lines[rarity]=lines[rarity].replaceFirst("(傳奇|Unique)","稀有");
            }
        }
        return String.join("\n",lines);
    }

    /**
     * Gems: the AI sometimes writes 稀有度: 通貨 and adds a 的 to the name (「貝達特的誓約」 for
     * 貝達特誓約). When 物品種類 says 寶石, the rarity becomes 寶石 and the name is matched to the gem
     * list (exact after removing 的／spaces, else the closest name within 2 edits).
     */
    static String correctGem(String text,java.util.Collection<String> gemNames,StringBuilder notes) {
        String[] lines=text.split("\n",-1);
        int kind=-1, rarity=-1;
        for (int i=0;i<lines.length;i++) {
            if (kind<0 && lines[i].matches("\\s*(物品種類|Item Class)\\s*[:：].*")) kind=i;
            if (rarity<0 && lines[i].matches("\\s*(稀有度|Rarity)\\s*[:：].*")) rarity=i;
        }
        if (kind<0 || rarity<0 || !lines[kind].contains("寶石") || rarity+1>=lines.length) return text;
        if (!lines[rarity].replaceFirst("^.*?[:：]\\s*","").trim().equals("寶石")) {
            notes.append("稀有度校正→寶石 ");
            lines[rarity]="稀有度: 寶石";
        }
        String name=lines[rarity+1].trim();
        if (gemNames!=null && !gemNames.contains(name)) {
            String best=null;
            int bestScore=3;
            String plain=name.replace("的","").replaceAll("\\s+","");
            for (String g:gemNames) {
                String gp=g.replaceAll("\\s+","");
                int d=gp.equals(plain)?0:Math.abs(gp.length()-plain.length())>2?9:distance(gp,plain);
                if (d<bestScore) {bestScore=d;best=g;}
            }
            if (best!=null) {
                notes.append("名稱校正 ").append(name).append("→").append(best).append(" ");
                lines[rarity+1]=best;
            }
        }
        return String.join("\n",lines);
    }

    static int distance(String a,String b) {
        int[] prev=new int[b.length()+1], cur=new int[b.length()+1];
        for (int j=0;j<=b.length();j++) prev[j]=j;
        for (int i=1;i<=a.length();i++) {
            cur[0]=i;
            for (int j=1;j<=b.length();j++) cur[j]=Math.min(Math.min(cur[j-1]+1,prev[j]+1),prev[j-1]+(a.charAt(i-1)==b.charAt(j-1)?0:1));
            int[] t=prev;prev=cur;cur=t;
        }
        return prev[b.length()];
    }

    /** Strip code fences the model might add anyway. Package-private for tests. */
    static String clean(String text) {
        String t=text.trim();
        if (t.startsWith("```")) {
            int nl=t.indexOf('\n');
            t=nl<0?"":t.substring(nl+1);
            int end=t.lastIndexOf("```");
            if (end>=0) t=t.substring(0,end);
        }
        return t.trim();
    }

    static String describe(int status,String body) {
        switch (status) {
            case 401: return "API 金鑰無效（HTTP 401），請重新貼上金鑰";
            case 402: case 403: return "帳戶額度不足或沒有權限（HTTP "+status+"），請到 Console 儲值或檢查上限";
            case 429: return "請求太頻繁或達到花費上限（HTTP 429），稍後再試";
            case 529: return "Anthropic 伺服器忙碌（HTTP 529），稍後再試";
            default:
                String detail="";
                try {detail=new JSONObject(body).getJSONObject("error").optString("message");} catch (Exception ignored) {}
                return "AI 請求失敗（HTTP "+status+"）"+(detail.isEmpty()?"":"："+detail);
        }
    }

    /** Rough cost in NT$ (US$1 ≈ NT$32) from the published per-token prices. */
    static double costTwd(Result r) {
        double in=r.model.equals(ClaudeKey.SONNET)?2.0:0.10, out=r.model.equals(ClaudeKey.SONNET)?10.0:0.50;
        return (r.inputTokens*in+r.outputTokens*out)/1_000_000.0*32.0;
    }

    private static String read(InputStream in) throws IOException {
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        byte[] buf=new byte[8192];
        for (int n;(n=in.read(buf))!=-1;) out.write(buf,0,n);
        return out.toString("UTF-8");
    }
}
