package tw.poepocket.reader;

import java.text.Normalizer;
import java.util.Locale;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.List;
import java.util.Arrays;

/** Exact topic aliases only. Never use to replace an item in trade or OCR. */
final class TopicCatalog {
    static final class Topic {
        final String id, title;
        final List<String> pages;
        Topic(String id, String title, String... pages) {
            this.id=id; this.title=title;
            this.pages=Collections.unmodifiableList(Arrays.asList(pages.clone()));
        }
    }
    private static final Map<String,Topic> ALIASES;
    static {
        Map<String,Topic> m=new LinkedHashMap<>();
        add(m,new Topic("items","物品","Items"),"物品目錄","items");
        add(m,new Topic("harvest","花園","Harvest","Horticrafting"),"種子","种子","菜園","菜园","豐收","丰收","Harvest","花園工藝","花园工艺","聖殿密園");
        add(m,new Topic("bestiary","獸園","Bestiary","Bestiary_league"),"兽园","野獸","野兽","獸園工藝","兽园工艺","野獸工藝","野兽工艺","獸獵","兽猎","獵魔","猎魔","埃哈","Bestiary");
        add(m,new Topic("ascendancy","昇華","Ascendancy_class","Bloodline_Ascendancy_class"),"升華","升华","昇華職業","升华职业","Ascendancy");
        add(m,new Topic("bloodline","血裔昇華","Bloodline_Ascendancy_class"),"血裔","血翼","血裔升華","血裔升华","Bloodline");
        add(m,new Topic("ascendancy-scion","貴族昇華","Scion"),"貴族","贵族","Scion","贵族升华");
        add(m,new Topic("lab","帝王試煉迷宮","The_Lords_Labyrinth"),"迷宮","迷宫","今日迷宮","今日迷宫","昇華試煉","升华试炼","lab","labyrinth","uber lab");
        add(m,new Topic("betrayal","密教","Betrayal_league","Veiled_modifier"),"密教獎勵","軍團密教","不朽密教","Betrayal");
        add(m,new Topic("essence","精髓","Essence"),"精華","精华","Essence","精髓工藝");
        add(m,new Topic("abyss","深淵","Abyss","Abyssal_Bloodline"),"深渊","Abyss","深淵機制");
        add(m,new Topic("delirium","譫妄","Delirium","Simulacrum"),"谵妄","譫妄之鏡","Delirium");
        add(m,new Topic("heist","劫盜","Heist","Blueprint"),"劫盗","劫盜機制","Heist");
        add(m,new Topic("expedition","探險","Expedition","Expedition_Logbook"),"探险","遠征","Expedition");
        add(m,new Topic("delve","掘獄","Delve"),"掘狱","礦坑","矿坑","挖礦","Delve");
        add(m,new Topic("timeless","永恆珠寶查詢","Timeless_Jewel"),"永恆珠寶","永恒珠宝","永恆查編號","timeless","Timeless Jewel","戰亂珠寶","軍團珠寶");
        add(m,new Topic("map-regex","地圖 Regex","Maps"),"地圖正規式","地圖詞綴篩選","地图正则","地圖正則","map regex");
        add(m,new Topic("crafting","裝備製作","Crafting_Bench"),"裝備工藝","製作裝備","装备制作","crafting");
        add(m,new Topic("toolbox","手機工具箱","Items"),"工具箱","tools");
        ALIASES=Collections.unmodifiableMap(m);
    }
    private static String key(String value) {
        return Normalizer.normalize(value,Normalizer.Form.NFKC)
            .toLowerCase(Locale.ROOT).replaceAll("[\\s_-]+","");
    }
    private static void add(Map<String,Topic> m,Topic topic,String... aliases) {
        for (String value:aliases) put(m,value,topic);
        put(m,topic.title,topic);
    }
    private static void put(Map<String,Topic> m,String alias,Topic topic) {
        Topic previous=m.put(key(alias),topic);
        if(previous!=null && previous!=topic) throw new IllegalStateException("Ambiguous topic alias: "+alias);
    }
    static Topic find(String query) {
        return query==null ? null : ALIASES.get(key(query));
    }
    static Topic byId(String id) {
        for (Topic topic : ALIASES.values()) if (topic.id.equals(id)) return topic;
        return null;
    }
    static String directoryId(String slug) {
        if (slug==null) return null;
        switch (slug.toLowerCase(Locale.ROOT)) {
            case "items": return "items";
            case "ascendancy":
            case "ascendancy_class": return "ascendancy";
            case "bloodline_ascendancy_class": return "bloodline";
            case "the_lords_labyrinth": return "lab";
            case "timeless_jewel": return "timeless";
            default: return null;
        }
    }
    private TopicCatalog() {}
}
