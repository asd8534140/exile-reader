package tw.poepocket.reader;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/** PoEDB tables → rows with tag chips (nested enchant tables and plain mod tables), from real PoEDB markup. */
public final class PoedbTableCheck {
    public static void main(String[] args) throws Exception {
        String html=Files.readString(Path.of("android-reader/tests/fixtures/poedb-tables.html"),StandardCharsets.UTF_8);
        Poedb.Page page=Poedb.parsePage(org.jsoup.Jsoup.parse(html,Poedb.ROOT+"Medium_Cluster_Jewel"));
        Poedb.Section enchant=page.sections.get(0), mods=page.sections.get(1);
        int title=enchant.lines.indexOf("增加 12% 持續性冰冷傷害 核心天賦");
        if (title<0 || enchant.rows.get(title)!=null) throw new AssertionError("nested table title: "+enchant.lines);
        Poedb.Row header=enchant.rows.get(title+1), killer=enchant.rows.get(title+2), dot=enchant.rows.get(title+3);
        if (!header.header || !header.cells.toString().equals("[天賦, 比重, 等級, Pre/Suf]")) throw new AssertionError("header "+header.cells);
        if (!killer.cells.toString().equals("[冷血殺手, 390, 50, 前綴]") || killer.main!=0 || !"Cold-Blooded_Killer".equals(killer.link))
            throw new AssertionError("row "+killer.cells+" "+killer.link);
        StringBuilder tags=new StringBuilder();
        for (String[] t:killer.tags) tags.append(t[1]).append(' ');
        if (!tags.toString().trim().equals("生命 傷害 元素 冰冷")) throw new AssertionError("tags "+tags);
        if (!dot.cells.get(0).equals("附加的小天賦給予：增加 1% 持續傷害") || dot.tags.size()!=1) throw new AssertionError("mod row "+dot.cells);
        Poedb.Row life=mods.rows.get(mods.lines.size()-1);
        if (life.main!=1 || !life.cells.toString().equals("[1, 增加 4% 最大生命, 1000]") || !life.tags.get(0)[1].equals("生命"))
            throw new AssertionError("mod table "+life.cells+" main="+life.main);
        if (enchant.lines.size()!=enchant.rows.size() || mods.lines.size()!=mods.rows.size()) throw new AssertionError("rows/lines size");
        System.out.println("  ok  冷血殺手 · 390 · 50 · 前綴 ["+tags.toString().trim()+"] → "+killer.link);
        System.out.println("  ok  一般詞綴表：等級 1 | 增加 4% 最大生命 [生命] | 1000");
        for (String query:new String[]{"戰亂珠寶","軍團珠寶","timeless jewel","永恆珠寶"}) {
            java.util.List<Poedb.Entry> found=Poedb.localCatalog(query);
            if (found.isEmpty() || !found.get(0).slug.equals("Timeless_Jewel")) throw new AssertionError(query+" → "+(found.isEmpty()?"none":found.get(0).slug));
        }
        System.out.println("  ok  戰亂珠寶／軍團珠寶／timeless jewel → 永恆珠寶 (Timeless_Jewel)");
        Poedb.installAliases(Files.newInputStream(Path.of("android-reader/assets/itemdb/aliases.tsv")));
        String[][] cases={{"hh","Headhunter"},{"獵頭","Headhunter"},{"猎首","Headhunter"},{"mb","Mageblood"},{"法师之血","Mageblood"},
            {"rf","Righteous_Fire"},{"正火","Righteous_Fire"},{"ex","Exalted_Orb"},{"大D","Divine_Orb"},{"白板","Tabula_Rasa"},
            {"coc","Cast_On_Critical_Strike_Support"},{"aa盾","Aegis_Aurora"},{"aa","Aegis_Aurora"},{"ci","Chaos_Inoculation"},{"疯医","The_Doctor"},{"岡姆的壯志","Kaoms_Heart"},{"冈姆的壮志","Kaoms_Heart"}};
        for (String[] c:cases) {
            java.util.List<Poedb.Entry> found=Poedb.localCatalog(c[0]);
            if (found.isEmpty() || !found.get(0).slug.equals(c[1])) throw new AssertionError(c[0]+" → "+(found.isEmpty()?"none":found.get(0).slug+" "+found.get(0).name));
        }
        System.out.println("  ok  別名表 "+Poedb.aliasCount()+" 條：hh/獵頭/猎首→獵首、mb/法师之血→魔血、正火、大D、白板、coc、ci、疯医…");
        // 「查市場價」 item text from real PoEDB item boxes (each text checked with the appraiser core).
        java.util.List<String> hh=java.util.Arrays.asList("皮革腰帶","腰帶","品質: +20%","需要 等級 40");
        expectText(PriceText.fromPage("獵首",hh,"傳奇"),"物品種類: 腰帶\n稀有度: 傳奇\n獵首\n皮革腰帶\n--------\n物品等級: 84\n");
        expectText(PriceText.fromPage("暴擊時施放輔助",java.util.Arrays.asList("暴擊時施放輔助","暴擊"),"輔助寶石"),
            "物品種類: 輔助寶石\n稀有度: 寶石\n暴擊時施放輔助\n--------\n等級: 20\n品質: +20%\n");
        expectText(PriceText.fromPage("力量爆破",java.util.Arrays.asList("力量爆破","攻擊"),"技能寶石"),
            "物品種類: 技能寶石\n稀有度: 寶石\n力量爆破\n--------\n等級: 20\n品質: +20%\n");
        if (PriceText.fromPage("輿圖",java.util.Arrays.asList("x"),"輿圖天賦")!=null) throw new AssertionError("non-item page");
        if (!"傳奇".equals(Poedb.aliasCategory("Headhunter")) || !"命運卡".equals(Poedb.aliasCategory("The_Doctor"))) throw new AssertionError("categories");
        System.out.println("  ok  查市場價文字：獵首（傳奇）、暴擊時施放輔助、力量爆破；非物品頁沒有按鈕");
        System.out.println("PASS: PoEDB table rows with tag chips, player aliases, market price text");
    }

    private static void expectText(String got,String wanted) {
        if (!wanted.equals(got)) throw new AssertionError("price text:\n"+got);
    }
}
