package tw.poepocket.reader;

/** Cluster jewel search: size + type → PoEDB page focused on that type (traditional and simplified input). */
public final class ClusterTermsCheck {
    public static void main(String[] args) {
        expect("巨型星團珠寶 召喚","cluster:Large_Cluster_Jewel:召喚");
        expect("巨型星团珠宝 召唤","cluster:Large_Cluster_Jewel:召喚");
        expect("大星團召喚","cluster:Large_Cluster_Jewel:召喚");
        expect("中型星團 閃電","cluster:Medium_Cluster_Jewel:閃電");
        expect("小型星团 光环","cluster:Small_Cluster_Jewel:光環");
        expect("星團 混沌","cluster:Cluster_Jewel:混沌");
        expect("巨型星團珠寶 火焰",PlayerTerms.FIRE_CLUSTER);
        String plain=slug("巨型星團珠寶");
        if (plain!=null) throw new AssertionError("plain size should list pages, got "+plain);
        String[] words=PlayerTerms.clusterWords("召喚");
        if (!java.util.Arrays.asList(words).contains("召喚物")) throw new AssertionError("words");
        System.out.println("PASS: cluster size/type search");
    }

    private static String slug(String query) {
        Poedb.Entry entry=PlayerTerms.resolve(query);
        return entry==null?null:entry.slug;
    }

    private static void expect(String query,String wanted) {
        String got=slug(query);
        if (!wanted.equals(got)) throw new AssertionError(query+" → "+got+" (wanted "+wanted+")");
        System.out.println("  ok  "+query+" → "+got);
    }
}
