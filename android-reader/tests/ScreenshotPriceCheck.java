package tw.poepocket.reader;

import java.io.FileInputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import org.json.JSONObject;

/** 截圖查價（全新獨立流程）：AI 看圖結果 → 依種類分流 → 交易站查詢內容。離線、不連網、不花 API。 */
public final class ScreenshotPriceCheck {
    private static int failed;

    private static void check(boolean ok, String name) {
        System.out.println((ok ? "PASS " : "FAIL ") + name);
        if (!ok) failed++;
    }

    private static ScreenshotVision.Reading read(String json) throws Exception {
        return ScreenshotVision.parse(json);
    }

    public static void main(String[] args) throws Exception {
        String data = args.length > 0 ? args[0] : "assets/appraiser/data/poe1/";
        OfficialTerms zh = OfficialTerms.load(new FileInputStream(data + "cmn-Hant/items.ndjson"), new FileInputStream(data + "cmn-Hant/stats.ndjson"));
        OfficialTerms en = OfficialTerms.load(new FileInputStream(data + "en/items.ndjson"), new FileInputStream(data + "en/stats.ndjson"));

        // 讀 AI 回覆：容許 ``` 包起來；沒有說明框 → found=false
        check(!read("{\"found\":false}").found, "AI 說沒有說明框 → 不查");
        ScreenshotVision.Reading fenced = read("```json\n{\"found\":true,\"kind\":\"rare\",\"name\":\"Doom Grip\",\"base\":\"Imperial Claw\",\"itemLevel\":\"84\","
            + "\"mods\":{\"explicit\":[\"Adds 10 to 20 Physical Damage\",\"+20 to Strength\"],\"crafted\":[\"+30 to maximum Life\"]}}\n```");
        check(fenced.found && fenced.itemLevel == 84 && fenced.mods.size() == 3 && fenced.mods.get(2)[0].equals("crafted"), "讀得懂 ``` 包起來的 JSON、數字字串、詞綴顏色分類");
        boolean bad = false;
        try { read("我看不到"); } catch (org.json.JSONException e) { bad = true; }
        check(bad, "AI 回一般文字 → 丟出錯誤（畫面顯示白話原因，不閃退）");

        // 稀有裝：武器上的「附加 # 至 # 物理傷害」要用武器本地詞（不是飾品上的全域詞）
        ScreenshotPrice.Result rare = ScreenshotPrice.build(fenced, zh, en, new ArrayList<>());
        check(rare.kind.equals(ScreenshotPrice.RARE) && rare.category != null && rare.category.startsWith("weapon."), "稀有爪 → 種類 " + rare.category);
        ScreenshotPrice.Row phys = null, craft = null;
        for (ScreenshotPrice.Row r : rare.rows) {
            if (r.condition.source != null && r.condition.source.contains("Physical")) phys = r;
            if ("crafted".equals(r.group)) craft = r;
        }
        check(phys != null && phys.condition.id.contains("local") || phys != null && !phys.condition.id.equals("explicit.stat_960081730"),
            "武器的物理傷害 → 武器本地詞代碼（" + (phys == null ? "沒對到" : phys.condition.id) + "）");
        check(phys != null && phys.condition.min != null && phys.condition.min == 13, "10 至 20 取平均 15 再降一成 → 13");
        check(craft != null && !craft.on, "工藝詞預設不勾");
        JSONObject rb = ScreenshotPrice.body(rare, "tw", "online");
        JSONObject tf = rb.getJSONObject("query").getJSONObject("filters").getJSONObject("type_filters").getJSONObject("filters");
        check(tf.getJSONObject("rarity").getString("option").equals("nonunique") && tf.has("category"), "稀有裝查詢：非傳奇＋部位");

        // 傳奇：名稱＋基底；6 連要勾；一般詞綴預設不篩
        ScreenshotPrice.Result tabula = ScreenshotPrice.build(read("{\"found\":true,\"kind\":\"rare\",\"name\":\"Tabula Rasa\",\"base\":\"Simple Robe\",\"links\":6,"
            + "\"corrupted\":false,\"mods\":{\"explicit\":[\"Item has no level requirement and Energy Shield\"]}}"), zh, en, new ArrayList<>());
        check(tabula.kind.equals(ScreenshotPrice.UNIQUE), "字庫比 AI 準：AI 說稀有、名稱對到傳奇 → 傳奇");
        check(tabula.nameZh != null && tabula.nameZh.matches(".*[\\u3400-\\u9fff].*") && "Tabula Rasa".equals(tabula.nameEn), "英文原文 → 台服名稱 " + tabula.nameZh);
        JSONObject tb = ScreenshotPrice.body(tabula, "tw", "online").getJSONObject("query");
        check(tb.getString("name").equals(tabula.nameZh) && tb.getJSONObject("filters").getJSONObject("socket_filters").getJSONObject("filters")
            .getJSONObject("links").getInt("min") == 6, "台服用中文名稱查、6 連");
        check(ScreenshotPrice.body(tabula, "intl", "online").getJSONObject("query").getString("name").equals("Tabula Rasa"), "國際服用英文名稱");
        check(tb.getJSONObject("filters").getJSONObject("misc_filters").getJSONObject("filters").getJSONObject("corrupted").getString("option").equals("false"), "未汙染要篩");

        // 戰亂之碑：特殊詞（編號）要勾，最小＝最大
        ScreenshotPrice.Result lethal = ScreenshotPrice.build(read("{\"found\":true,\"kind\":\"unique\",\"name\":\"Lethal Pride\",\"base\":\"Timeless Jewel\","
            + "\"mods\":{\"explicit\":[\"Commanded leadership over 10500 warriors under Kaom\",\"Passives in radius are Conquered by the Karui\"]}}"), zh, en, new ArrayList<>());
        ScreenshotPrice.Row seed = null;
        for (ScreenshotPrice.Row r : lethal.rows) if (r.on && r.condition.id.contains("timeless")) seed = r;
        check(seed != null && seed.condition.min != null && seed.condition.min == 10500 && seed.condition.max != null && seed.condition.max == 10500,
            "戰亂珠寶編號 10500 → 最小＝最大＝10500，預設勾");

        // 寶石：變異寶石用「原版名＋discriminator」
        ScreenshotPrice.Result gem = ScreenshotPrice.build(read("{\"found\":true,\"kind\":\"gem\",\"name\":\"Arc of Oscillating\",\"gemLevel\":20,\"quality\":20,\"corrupted\":true}"),
            zh, en, new ArrayList<>());
        JSONObject gq = ScreenshotPrice.body(gem, "intl", "online").getJSONObject("query");
        check(gem.kind.equals(ScreenshotPrice.GEM) && gq.get("type") instanceof JSONObject
            && gq.getJSONObject("type").getString("option").equals("Arc") && gq.getJSONObject("type").getString("discriminator").equals("alt_y"),
            "變異寶石 Arc of Oscillating → type Arc + alt_y");
        JSONObject gm = gq.getJSONObject("filters").getJSONObject("misc_filters").getJSONObject("filters");
        check(gm.getJSONObject("gem_level").getInt("min") == 20 && gm.getJSONObject("quality").getInt("min") == 20
            && gm.getJSONObject("corrupted").getString("option").equals("true"), "寶石：等級、品質、汙染");
        check(gq.getJSONArray("stats").getJSONObject(0).getJSONArray("filters").length() == 0, "寶石不帶詞綴");
        ScreenshotPrice.Result plainGem = ScreenshotPrice.build(read("{\"found\":true,\"kind\":\"gem\",\"name\":\"Arc\",\"gemLevel\":21}"), zh, en, new ArrayList<>());
        check(plainGem.typeDisc == null && ScreenshotPrice.body(plainGem, "tw", "online").getJSONObject("query").get("type") instanceof String, "一般寶石 → 一般 type");

        // 地圖：階級、凋落；怪物詞綴不篩
        ScreenshotPrice.Result map = ScreenshotPrice.build(read("{\"found\":true,\"kind\":\"rare\",\"name\":\"Strand Map\",\"mapTier\":16,\"blighted\":true,\"mapModCount\":8,\"corrupted\":true,"
            + "\"mods\":{\"explicit\":[\"Monsters deal 100% extra Physical Damage as Fire\"]}}"), zh, en, new ArrayList<>());
        JSONObject mq = ScreenshotPrice.body(map, "intl", "online").getJSONObject("query");
        JSONObject mf = mq.getJSONObject("filters").getJSONObject("map_filters").getJSONObject("filters");
        check(map.kind.equals(ScreenshotPrice.MAP) && mf.getJSONObject("map_tier").getInt("min") == 16 && mf.has("map_blighted"), "地圖：T16、凋落");
        check(mq.getJSONArray("stats").getJSONObject(0).getJSONArray("filters").length() == 0 && map.rows.isEmpty(), "地圖怪物詞綴不篩");

        // 通貨：只用名稱
        ScreenshotPrice.Result chaos = ScreenshotPrice.build(read("{\"found\":true,\"kind\":\"currency\",\"name\":\"Chaos Orb\"}"), zh, en, new ArrayList<>());
        JSONObject cq = ScreenshotPrice.body(chaos, "tw", "online").getJSONObject("query");
        check(chaos.kind.equals(ScreenshotPrice.CURRENCY) && cq.getString("type").matches(".*[\\u3400-\\u9fff].*") && !cq.has("name"), "通貨：只用台服名稱 " + cq.optString("type"));

        // 中文客戶端：中文原文照樣秒對
        ScreenshotPrice.Result zhRare = ScreenshotPrice.build(read("{\"found\":true,\"kind\":\"rare\",\"name\":\"末日 之握\",\"base\":\"\",\"itemClass\":\"戒指\","
            + "\"mods\":{\"explicit\":[\"+101 最大生命\",\"這行是亂碼 xyz\"]}}"), zh, en, new ArrayList<>());
        ScreenshotPrice.settle(zhRare);   // 沒有基底＝沒有 T 階：一條都沒勾時 settle 會勾最好的那一條，不會整張空白
        boolean life = false;
        for (ScreenshotPrice.Row r : zhRare.rows) if (r.on && r.condition.min != null && r.condition.min == 90) life = true;
        check(life, "中文詞綴 +101 最大生命 → 下限 90（沒有 T 階、只有這一條 → 還是會勾）");
        check(zhRare.missing.isEmpty() && zhRare.unmatched.size() == 1, "對不到的放到最下面「對不到」清單，不硬對");
        check(!ScreenshotPrice.body(zhRare, "tw", "online").toString().contains("亂碼"), "對不到的不送出");

        // 異常狀況：不連網就能測的部分（太大、空圖、斷線、逾時都要變成白話原因，不丟出去讓 App 關掉）
        String big = null, empty = null;
        try { ScreenshotVision.read(null, new byte[ScreenshotVision.MAX_IMAGE_BYTES + 1], null); } catch (java.io.IOException tooBig) { big = tooBig.getMessage(); }
        check(big != null && big.contains("太大") && big.contains("框選"), "圖片太大 → 先擋下、建議框選：" + big);
        try { ScreenshotVision.read(null, new byte[0], null); } catch (java.io.IOException none) { empty = none.getMessage(); }
        check(empty != null && empty.contains("空"), "空截圖 → 請再截一次");
        check(ScreenshotVision.describe(new java.net.UnknownHostException("x")).contains("網路"), "斷線 → 網路斷線或連不上");
        check(ScreenshotVision.describe(new java.net.SocketException("reset")).contains("網路"), "連線中斷 → 網路斷線");
        check(ScreenshotVision.describe(new AiHttp.Timeout(25000)).contains("25 秒"), "逾時 → 說幾秒、已重試一次");
        check(ScreenshotVision.describe(new org.json.JSONException("bad")).contains("看不懂"), "AI 回的不是 JSON → 白話");
        // AI 可以回「全部不符合」
        ScreenshotPrice.Result none = ScreenshotPrice.build(read("{\"found\":true,\"kind\":\"rare\",\"name\":\"X\",\"base\":\"Two-Stone Ring\",\"mods\":{\"explicit\":[\"Zzqx 5% of Wbbl\"]}}"), zh, en, new ArrayList<>());
        int filledNone = ScreenshotMods.applyPicks(none.missing, "{\"picks\":[]}", zh) + ScreenshotMods.applyPicks(none.missing, "{\"picks\":[{\"line\":0,\"choice\":-1}]}", zh);
        ScreenshotPrice.settle(none);
        check(filledNone == 0 && none.unmatched.size() == 1 && none.rows.isEmpty(), "AI 回「都不像」→ 不硬對、列在對不到");
        // 卡片按鈕：還原原值、下限降一成
        ScreenshotPrice.Row lifeRow = null;
        ScreenshotPrice.Result shield = ScreenshotPrice.build(read("{\"found\":true,\"kind\":\"rare\",\"name\":\"X\",\"base\":\"Transfer-attuned Spirit Shield\",\"mods\":{\"explicit\":[\"101% increased Spell Damage\",\"10% reduced Mana Cost of Skills\",\"Your Maps contain a Mirror of Delirium\"]}}"), zh, en, new ArrayList<>());
        for (ScreenshotPrice.Row r : shield.rows) if (r.condition.id.equals("explicit.stat_2974417149")) lifeRow = r;
        check(lifeRow != null && lifeRow.original == 101 && lifeRow.searchValue() == 90, "原值 101、搜尋下限 90");
        if (lifeRow != null) { lifeRow.restore(); check(lifeRow.condition.min == 101, "還原原值 → 101"); lifeRow.lower(); check(lifeRow.condition.min == 90, "下限降一成 → 90"); }
        boolean fixedOk = false;
        for (ScreenshotPrice.Row r : shield.rows) if (r.condition.id.endsWith("stat_2398157267")) fixedOk = r.condition.min == null || r.condition.min >= 0;
        check(fixedOk, "句子裡沒數字的官方固定寫法也對得到（Your Maps contain a Mirror of Delirium）");

        // Gradle 打包會把 assets 的 .gz 解開、去掉副檔名：官方清單不管有沒有壓縮都要讀得到
        try {
            byte[] gzBytes = java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(data, "../../../remote/trade-stats.tsv.gz"));
            java.io.ByteArrayOutputStream plain = new java.io.ByteArrayOutputStream();
            try (java.io.InputStream g = new java.util.zip.GZIPInputStream(new java.io.ByteArrayInputStream(gzBytes))) { g.transferTo(plain); }
            OfficialTerms zh2 = OfficialTerms.load(new FileInputStream(data + "cmn-Hant/items.ndjson"), new FileInputStream(data + "cmn-Hant/stats.ndjson"));
            OfficialTerms en2 = OfficialTerms.load(new FileInputStream(data + "en/items.ndjson"), new FileInputStream(data + "en/stats.ndjson"));
            OfficialTerms.addOfficial(zh2, en2, new java.io.ByteArrayInputStream(plain.toByteArray()), "plain");
            check(zh2.officialCount() > 10000, "官方清單沒壓縮（Gradle 打包後的樣子）也讀得到：" + zh2.officialCount());
        } catch (Exception e) { check(false, "官方清單沒壓縮也要讀得到：" + e); }

        // 基底詞修正不能誤傷一般詞：琥珀項鍊的基底詞是「+# to Strength」，一般詞也有力量
        try (FileInputStream tin = new FileInputStream(data + "../../../itemdb/shot-tiers.tsv.gz")) {
            ShotTiers tiers = new ShotTiers(tin);
            ScreenshotPrice.Result one = ScreenshotPrice.build(read("{\"found\":true,\"kind\":\"rare\",\"name\":\"X\",\"base\":\"Amber Amulet\",\"mods\":{\"explicit\":[\"+25 to Strength\",\"+30 to maximum Life\"]}}"), zh, en, new ArrayList<>(), tiers);
            boolean stayed = false;
            for (ScreenshotPrice.Row row : one.rows) if (row.condition.id.equals("explicit.stat_4080418644")) stayed = row.group.equals("explicit");
            check(stayed, "只有一條力量、基底詞沒列：照 AI 說的當一般詞（不亂改）");
            ScreenshotPrice.Result two = ScreenshotPrice.build(read("{\"found\":true,\"kind\":\"rare\",\"name\":\"X\",\"base\":\"Amber Amulet\",\"mods\":{\"explicit\":[\"+25 to Strength\",\"+40 to Strength\"]}}"), zh, en, new ArrayList<>(), tiers);
            int imp = 0, exp = 0;
            for (ScreenshotPrice.Row row : two.rows) { if (row.condition.id.equals("implicit.stat_4080418644")) imp++; if (row.condition.id.equals("explicit.stat_4080418644")) exp++; }
            check(imp == 1 && exp == 1, "同一句兩條：第一條改成基底詞（" + imp + "/" + exp + "）");
            ScreenshotPrice.Result noTier = ScreenshotPrice.build(read("{\"found\":true,\"kind\":\"rare\",\"name\":\"X\",\"base\":\"Amber Amulet\",\"mods\":{\"crafted\":[\"+25 to maximum Life\"],\"explicit\":[\"Adds 5 to 10 Physical Damage to Attacks\"]}}"), zh, en, new ArrayList<>(), tiers);
            for (ScreenshotPrice.Row row : noTier.rows) check(row.choiceLabel() != null && !row.choiceLabel().isEmpty(), "沒有 T 階的詞（工藝／混合）下拉鈕也有字：" + row.choiceLabel());
            check(tiers.ladder("No Such Base", java.util.Collections.singletonList("shaper"), "explicit.stat_1", 5.0).isEmpty(), "查不到的基底 → 沒有 T 階，不閃退");

            // 1.29.13：中英並列＋括號的基底名（半形、全形）拆開分別對字庫
            for (String base : new String[]{"調和魔盾 (Transfer-attuned Spirit Shield)", "Transfer-attuned Spirit Shield（調和魔盾）", "調和 魔盾（Transfer-attuned Spirit Shield）"}) {
                ScreenshotPrice.Result b = ScreenshotPrice.build(read("{\"found\":true,\"kind\":\"rare\",\"name\":\"勝利 靈光 (Victory Pith)\",\"base\":\"" + base + "\",\"itemClass\":\"\","
                    + "\"mods\":{\"explicit\":[\"+101 最大生命\"]}}"), zh, en, new ArrayList<>(), tiers);
                boolean tiered = false;
                for (ScreenshotPrice.Row row : b.rows) tiered |= !row.tiers.isEmpty();
                check("Transfer-attuned Spirit Shield".equals(b.typeEn) && "調和魔盾".equals(b.typeZh) && "armour.shield".equals(b.category) && tiered
                    && !String.join("", b.notes).contains("看不出部位"), "中英並列基底「" + base + "」→ 認出調和魔盾、部位盾、有 T 階：" + b.typeEn + " " + b.category + " " + b.notes);
            }
            check(ScreenshotPrice.bilingualParts("勝利 靈光 (Victory Pith)").containsAll(java.util.Arrays.asList("勝利 靈光", "勝利靈光", "Victory Pith"))
                && ScreenshotPrice.bilingualParts("Spirit Shield").isEmpty(), "拆括號：中文（含去空白）、英文兩邊都試；沒有括號不拆");
            // 字庫沒收錄的新基底：看物品種類／固定屬性推部位
            ScreenshotPrice.Result block = ScreenshotPrice.build(read("{\"found\":true,\"kind\":\"rare\",\"name\":\"X\",\"base\":\"Brand New Aegis\",\"itemClass\":\"\","
                + "\"props\":[\"Chance to Block: 25%\",\"Energy Shield: 120\"],\"mods\":{\"explicit\":[\"+101 to maximum Life\"]}}"), zh, en, new ArrayList<>(), tiers);
            check("armour.shield".equals(block.category) && !String.join("", block.notes).contains("看不出部位") && String.join("", block.notes).contains("格擋"),
                "新基底有格擋率 → 推算為盾，不跳「看不出部位」：" + block.notes);
            ScreenshotPrice.Result cls = ScreenshotPrice.build(read("{\"found\":true,\"kind\":\"rare\",\"name\":\"X\",\"base\":\"Brand New Thing\",\"itemClass\":\"Shields\",\"mods\":{\"explicit\":[\"+101 to maximum Life\"]}}"), zh, en, new ArrayList<>(), tiers);
            check("armour.shield".equals(cls.category), "新基底、物品種類寫 Shields → 盾");
            check(ScreenshotPrice.guessCategory("深淵珠寶", null)[0].equals("jewel.abyss") && ScreenshotPrice.guessCategory("", java.util.Arrays.asList("每秒攻擊次數: 1.50"))[0].equals("weapon")
                && ScreenshotPrice.guessCategory("", java.util.Arrays.asList("護甲: 300"))[0].equals("armour") && ScreenshotPrice.guessCategory("", null) == null,
                "部位推算：深淵珠寶、武器（攻擊速度）、防具；什麼都沒有 → null");
            // 基底詞底下的灰色括號說明字：接在同一行、或被拆成好幾行都要略過
            for (String sapLines : new String[]{"[\"Sap Enemies when you Block their Damage (Sapped enemies deal 20% less Damage)\"]",
                                           "[\"Sap Enemies when you Block their Damage\",\"(Sapped enemies deal 20% less\",\"Damage)\"]",
                                           "[\"Sap Enemies when you Block their Damage\",\"(Sapped enemies deal 20% less Damage)\"]"}) {
                ScreenshotPrice.Result sap = ScreenshotPrice.build(read("{\"found\":true,\"kind\":\"rare\",\"name\":\"X\",\"base\":\"Transfer-attuned Spirit Shield\",\"mods\":{\"implicit\":" + sapLines + "}}"), zh, en, new ArrayList<>(), tiers);
                ScreenshotPrice.settle(sap);
                check(sap.rows.size() == 1 && sap.rows.get(0).condition.id.equals("implicit.stat_2113677718") && sap.rows.get(0).group.equals("implicit") && sap.unmatched.isEmpty(),
                    "基底詞略過灰色說明字、標為基底詞：" + sapLines);
            }
            check(ScreenshotVision.stripReminder("+25 to maximum Life (crafted)").equals("+25 to maximum Life (crafted)") && ScreenshotVision.stripReminder("+10% (10-20)").equals("+10% (10-20)")
                && ScreenshotVision.stripReminder("（被削弱的敵人造成的傷害降低 20%）").isEmpty(), "說明字只拿掉文字括號；(crafted) 類型標記與數值範圍留著");
            // 預設勾選：破裂一律、勢力詞一律、一般詞 T1～T2、工藝詞最高檔；其餘不勾
            ScreenshotPrice.Result tick = ScreenshotPrice.build(read("{\"found\":true,\"kind\":\"rare\",\"name\":\"X\",\"base\":\"Transfer-attuned Spirit Shield\",\"influences\":[\"shaper\"],"
                + "\"mods\":{\"fractured\":[\"+20 to Strength\"],\"explicit\":[\"Recover 5% of Energy Shield when you Block\",\"101% increased Spell Damage\",\"+38 to Intelligence\"],"
                + "\"crafted\":[\"+60 to maximum Life\"]}}"), zh, en, new ArrayList<>(), tiers);
            ScreenshotPrice.settle(tick);
            Map<String, Boolean> on = new HashMap<>();
            for (ScreenshotPrice.Row row : tick.rows) on.put(row.condition.id, row.on);
            check(Boolean.TRUE.equals(on.get("fractured.stat_4080418644")), "破裂詞（低數值也）預設勾：" + on);
            check(Boolean.TRUE.equals(on.get("explicit.stat_1606263610")), "塑界者專屬詞預設勾");
            check(Boolean.TRUE.equals(on.get("explicit.stat_2974417149")), "T1 一般詞預設勾");
            check(Boolean.FALSE.equals(on.get("explicit.stat_328541901")), "T3 一般詞預設不勾");
            check(Boolean.TRUE.equals(on.get("crafted.stat_3299347043")), "工藝台最高檔（盾 +56～70 生命）預設勾");
            check(tick.influencesOn, "勢力條件預設勾");
            ScreenshotPrice.Result low = ScreenshotPrice.build(read("{\"found\":true,\"kind\":\"rare\",\"name\":\"X\",\"base\":\"Transfer-attuned Spirit Shield\",\"mods\":{\"explicit\":[\"+20 to Intelligence\"],\"crafted\":[\"+20 to maximum Life\"]}}"), zh, en, new ArrayList<>(), tiers);
            ScreenshotPrice.settle(low);
            int lowOn = 0;
            for (ScreenshotPrice.Row row : low.rows) if (row.on) lowOn++;
            check(lowOn == 1, "全是中低 T：至少勾一條（不會整張空白），也不全勾：" + lowOn + "/" + low.rows.size());
        } catch (java.io.IOException e) { check(false, "讀不到 shot-tiers：" + e); }

        System.out.println(failed == 0 ? "ScreenshotPriceCheck OK" : failed + " FAILED");
        if (failed > 0) System.exit(1);
    }
}
