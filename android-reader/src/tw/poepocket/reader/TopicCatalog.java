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
        add(m,new Topic("harvest","花園","Harvest"),"種子","种子","菜園","菜园","豐收","丰收","Harvest","花園工藝","花园工艺","聖殿密園");
        add(m,new Topic("bestiary","獸園","Bestiary","Bestiary_league"),"兽园","野獸","野兽","獸園工藝","兽园工艺","野獸工藝","野兽工艺","獸獵","兽猎","埃哈","Bestiary");
        add(m,new Topic("ascendancy","昇華","Ascendancy","Bloodline_Ascendancy_class"),"升華","升华","昇華職業","升华职业","Ascendancy");
        add(m,new Topic("bloodline","血裔昇華","Bloodline_Ascendancy_class"),"血裔","血翼","血裔升華","血裔升华","Bloodline");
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
    private TopicCatalog() {}
}
