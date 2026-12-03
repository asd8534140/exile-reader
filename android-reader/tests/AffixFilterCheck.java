package tw.poepocket.reader;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

final class AffixFilterCheck {
    public static void main(String[] args) {
        String id="explicit.stat_3962278098";
        List<int[]> rows=Arrays.asList(new int[]{2,18,34},new int[]{11,35,52},new int[]{23,53,69},
            new int[]{35,70,95},new int[]{46,96,120},new int[]{58,121,149},new int[]{79,150,174},new int[]{84,175,200});
        List<AffixFilter.Band> bands=AffixFilter.naturalBands("Staff",id,rows);
        var filter=new AffixFilter("fire","火焰傷害","explicit",Collections.singleton(id),
            Collections.singletonList("178"),bands);
        filter.defaults("178%",84);
        expect(filter.enabled&&filter.values.get(0).min.equals("150")&&filter.values.get(0).max.isEmpty(),"T1 uses T2 minimum");
        expect(filter.values.get(0).observed.equals("178"),"search range leaves observation untouched");
        filter.select(bands.get(2));
        expect(filter.values.get(0).min.equals("121")&&filter.values.get(0).max.equals("149"),"selected interval");
        var ambiguous=new AffixFilter("fire","火焰傷害","待確認",new java.util.LinkedHashSet<>(List.of(id,"fractured.stat_3962278098")),
            List.of("178"),bands);
        ambiguous.defaults("178%",85);
        expect(!ambiguous.enabled,"ambiguous source remains manual");
        ambiguous.selectSource("fractured.stat_3962278098",Collections.emptyList());
        expect(ambiguous.bands.isEmpty(),"separate special source");
        var composite=new AffixFilter("dual","複合詞綴","explicit",Collections.singleton(id),List.of("20","45"),bands);
        composite.select(bands.get(0));
        composite.values.get(1).min="40";
        expect(composite.values.size()==2&&composite.values.get(0).min.isEmpty()&&composite.values.get(1).observed.equals("45"),
            "compound numeric components remain independent");
        expect(AffixFilter.naturalBands("Ring",id,rows).get(0).tier==0,"unreviewed group never invents a rank");
        expect(filter.matching("178%",83).isEmpty(),"item level gates recognized tier");
        System.out.println("PASS: fixed search policy support, tier options, observed values, T2 defaults, source and compound handling");
    }

    private static void expect(boolean ok,String label) {if (!ok) throw new AssertionError(label);}
}
