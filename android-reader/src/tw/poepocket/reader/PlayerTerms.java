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

    /** Cluster jewel type: words the player types → words to look for on the PoEDB page. */
    private static final String[][] CLUSTER_TYPES = {
        {"召喚","召喚物|召喚生物|召喚|召唤|minion"},
        {"冰冷","冰冷|冰|cold"},
        {"閃電","閃電|闪电|電|电|lightning"},
        {"混沌","混沌|chaos"},
        {"物理","物理|physical"},
        {"元素","元素|elemental"},
        {"法術","法術|法术|spell"},
        {"攻擊","攻擊|攻击|attack"},
        {"持續傷害","持續傷害|持续伤害|dot"},
        {"暴擊","暴擊|暴击|crit"},
        {"生命","生命|life"},
        {"能量護盾","能量護盾|護盾|护盾"},
        {"光環","光環|光环|aura"},
        {"詛咒","詛咒|诅咒|curse"},
        {"圖騰","圖騰|圖腾|图腾|totem"},
        {"陷阱","陷阱|trap"},
        {"地雷","地雷|mine"},
        {"烙印","烙印|brand"},
        {"弓","弓|bow"},
    };
    private static final String[][] CLUSTER_SIZES = {
        {"Large_Cluster_Jewel","巨型星團珠寶","巨型|大型|大星團|large"},
        {"Medium_Cluster_Jewel","中型星團珠寶","中型|中星團|medium"},
        {"Small_Cluster_Jewel","小型星團珠寶","小型|小星團|small"},
    };

    /** "cluster:<PoEDB page>:<type>" → open the page focused on that type's lines. */
    static final String CLUSTER_PREFIX = "cluster:";

    private static Poedb.Entry cluster(String value) {
        if (!value.matches(".*(?:星團|cluster).*")) return null;
        String[] size=null;
        for (String[] candidate:CLUSTER_SIZES) if (value.matches(".*(?:"+candidate[2]+").*")) {size=candidate;break;}
        String rest=value.replaceAll("星團珠寶|星團珠宝|星團|cluster|jewel|珠寶|珠宝","");
        if (size!=null) rest=rest.replaceAll(size[2],"");
        for (String[] type:CLUSTER_TYPES) {
            String first=type[1].split("\\|")[0];
            if (!rest.matches(".*(?:"+type[1]+").*")) continue;
            String page=size==null?"Cluster_Jewel":size[0];
            String title=(size==null?"星團珠寶":size[1])+" · "+type[0];
            return Poedb.Entry.topic(CLUSTER_PREFIX+page+":"+type[0],title,"直接看"+type[0]+"相關詞綴",value);
        }
        return null;
    }

    /** Words to highlight for a cluster type name (from {@link #cluster}). */
    static String[] clusterWords(String type) {
        for (String[] candidate:CLUSTER_TYPES) if (candidate[0].equals(type)) {
            java.util.List<String> words=new java.util.ArrayList<>();
            for (String word:candidate[1].split("\\|")) if (word.matches(".*[\\u3400-\\u9fff].*")) words.add(word);
            return words.toArray(new String[0]);
        }
        return new String[]{type};
    }

    static Poedb.Entry resolve(String query) {
        java.util.List<Poedb.Entry> bosses=BossCatalog.matches(query);
        if (!bosses.isEmpty()) return bosses.get(0);
        String value = Poedb.norm(query).replace('红','紅').replace('图','圖').replace('终','終')
            .replace('团','團').replace('赋','賦').replace('舆','輿').replace('烁','爍');
        if (value.matches("輿圖|異界輿圖|atlas|atlasmap|atlasofworlds|輿圖地圖分佈")
            || value.matches(".*(?:地圖分[布佈]|地圖位置|地圖在哪|輿圖分[布佈]|輿圖位置|地圖座標).*")) return TOPICS[0];
        java.util.List<Poedb.Entry> enchants=enchants(query);
        if (!enchants.isEmpty()) return enchants.get(0);
        if (value.matches(".*(?:火焰.*星團|星團.*火焰|firecluster|12天(?:賦)?火).*")) return TOPICS[1];
        return cluster(value);
    }

    /** Every cluster enchant the query can mean ("中型 召喚" → 召喚物生命, 召喚物傷害（捷）). */
    static java.util.List<Poedb.Entry> enchants(String query) {
        ClusterEnchants table=ClusterEnchants.get();
        java.util.List<Poedb.Entry> out=new java.util.ArrayList<>();
        if (table==null) return out;
        // Query and enchant text are folded the same way (simplified on the phone), so no re-mapping here.
        for (ClusterEnchants.Enchant e:table.find(Poedb.norm(query))) out.add(e.entry(query));
        return out;
    }
}
