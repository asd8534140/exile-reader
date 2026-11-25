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
        System.out.println("PASS: PoEDB table rows with tag chips, player aliases");
    }
}
