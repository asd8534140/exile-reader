package tw.poepocket.reader;

final class PlayerTerms {
    static final String ATLAS = "Atlas_of_Worlds";
    static final String UBER_EXARCH = "guide:uber-exarch";
    static final String UBER_AREA = "Absence_of_Patience_and_Wisdom";
    static final String EXARCH = "The_Searing_Exarch";
    static final String FIRE_CLUSTER = "guide:fire-cluster";

    static final Poedb.Entry[] TOPICS = {
        Poedb.Entry.topic(ATLAS,"輿圖地圖分佈","地圖位置、階級與連線",
            "輿圖 異界輿圖 地圖分布 地圖分佈 地圖位置 地圖在哪 Atlas Atlas map Atlas of Worlds"),
        Poedb.Entry.topic(FIRE_CLUSTER,"巨型星團珠寶 · 火焰傷害","火焰基底與核心天賦",
            "火焰星團,12天賦火焰大型星團,大型星團,12天火,fire cluster"),
    };

    private PlayerTerms() {}

    static Poedb.Entry resolve(String query) {
        java.util.List<Poedb.Entry> bosses=BossCatalog.matches(query);
        if (!bosses.isEmpty()) return bosses.get(0);
        String value = Poedb.norm(query).replace('红','紅').replace('图','圖').replace('终','終')
            .replace('团','團').replace('赋','賦').replace('舆','輿').replace('烁','爍');
        if (value.matches("輿圖|異界輿圖|atlas|atlasmap|atlasofworlds|輿圖地圖分佈")
            || value.matches(".*(?:地圖分[布佈]|地圖位置|地圖在哪|輿圖分[布佈]|輿圖位置|地圖座標).*")) return TOPICS[0];
        if (value.matches(".*(?:火焰.*星團|星團.*火焰|firecluster|12天(?:賦)?火).*")) return TOPICS[1];
        return null;
    }
}
