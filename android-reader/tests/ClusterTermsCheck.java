package tw.poepocket.reader;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** Cluster jewel search: size + any part of the enchant → that enchant (traditional and simplified input). */
public final class ClusterTermsCheck {
    public static void main(String[] args) throws Exception {
        ClusterEnchants.install(new ClusterEnchants(Files.newInputStream(Path.of("android-reader/assets/itemdb/cluster-enchants.tsv")),
            Files.newInputStream(Path.of("android-reader/assets/itemdb/cluster-notables.tsv")),
            Files.newInputStream(Path.of("android-reader/assets/itemdb/cluster-mods.tsv"))));
        first("中型 /召喚","Medium:affliction_minion_life");
        first("中型/召唤","Medium:affliction_minion_life");
        first("中型星團召喚物生命","Medium:affliction_minion_life");
        expectAll("中型 召喚",2);
        first("巨型星團珠寶 召喚","Large:affliction_minion_damage");
        first("大星團 冰冷","Large:affliction_cold_damage");
        first("小型 火抗","Small:affliction_fire_resistance");
        first("中型 圖騰","Medium:affliction_totem_damage");
        first("巨型 火焰","Large:affliction_fire_damage");
        none("中型");
        none("大 火");
        ClusterEnchants.Enchant life=ClusterEnchants.get().bySlug(ClusterEnchants.PREFIX+"Medium:affliction_minion_life");
        if (life==null || life.notables.isEmpty() || !life.bonus().contains("召喚物")) throw new AssertionError("enchant data");
        System.out.println("  ok  中型召喚物生命: "+life.bonus()+" · 大天賦 "+life.notables.get(0).zh+"…（"+life.notables.size()+"）");
        if (!PlayerTerms.resolve("中型 召喚").slug.equals(life.slug())) throw new AssertionError("resolve");
        ClusterEnchants.Enchant large=ClusterEnchants.get().bySlug(ClusterEnchants.PREFIX+"Large:affliction_minion_damage");
        ClusterEnchants.Notable slaughter=null;
        for (ClusterEnchants.Notable n:large.notables) if (n.en.equals("Call to the Slaughter")) slaughter=n;
        String effect=ClusterEnchants.get().effect(slaughter);
        if (effect==null || !effect.contains("召喚物")) throw new AssertionError("Call to the Slaughter effect: "+effect);
        System.out.println("  ok  "+ClusterEnchants.get().passiveName(slaughter)+"（詞綴寫作 "+slaughter.zh+"）: "+effect);
        ClusterEnchants.Mod slaughterMod=large.mod(slaughter);
        float share=large.share(slaughterMod);
        if (slaughterMod==null || slaughterMod.prefix || slaughterMod.weight!=1000 || Math.abs(share-1000f*100/large.suffixTotal)>0.01 || share<6 || share>7)
            throw new AssertionError("weight share "+share);
        System.out.println("  ok  屠殺惡夢 後綴 權重 1000 → "+String.format("%.1f%%",share)+"（後綴池 "+large.suffixTotal+"，前綴池 "+large.prefixTotal+"，共 "+large.mods.size()+" 條）");
        for (ClusterEnchants.Enchant e:ClusterEnchants.get().all) {
            if (e.mods.isEmpty()) throw new AssertionError("no mods for "+e.slug());
            for (ClusterEnchants.Notable n:e.notables) if (e.mod(n)==null) throw new AssertionError("notable without weight "+n.en+" on "+e.slug());
        }
        System.out.println("  ok  45 種附魔都有完整詞綴權重，所有大天賦都對得到");
        // Point planner (PoB BuildSubgraph port): 8-passive large, 2 sockets, 屠戮召喚 + 宴請邪魔.
        List<ClusterEnchants.Notable> pair=new java.util.ArrayList<>();
        for (ClusterEnchants.Notable n:large.notables) if (n.en.equals("Call to the Slaughter")||n.en.equals("Feasting Fiends")) pair.add(n);
        ClusterLayout eight=new ClusterLayout("Large",8,2,pair);
        StringBuilder ring=new StringBuilder();
        for (ClusterLayout.Node n:eight.ring) ring.append(n.index).append(n.kind.name().charAt(0)).append(n.cost).append(' ');
        if (!ring.toString().trim().equals("0S1 2S2 4S3 5S4 6N5 7S4 8S3 10N2")) throw new AssertionError("ring "+ring);
        if (eight.ring.get(4).notable.en.equals("Call to the Slaughter")==false) throw new AssertionError("sort order slot");
        if (eight.costNotablesAndOneSocket()!=5 || eight.costFor(eight.of(ClusterLayout.Kind.NOTABLE))!=5) throw new AssertionError("costs");
        ClusterLayout twelve=new ClusterLayout("Large",12,2,pair);
        if (twelve.ring.size()!=12 || twelve.costNotablesAndOneSocket()!=7) throw new AssertionError("12 passives "+twelve.costNotablesAndOneSocket());
        ClusterLayout medium=new ClusterLayout("Medium",4,1,pair.subList(0,1));
        if (medium.ring.size()!=4 || ClusterLayout.maxNotables("Medium",4,1)!=2 || ClusterLayout.maxNotables("Small",3,0)!=1)
            throw new AssertionError("medium/small limits");
        ClusterLayout small=new ClusterLayout("Small",3,0,pair.subList(0,1));
        if (small.closed || small.ring.size()!=3) throw new AssertionError("small is a line");
        for (String size:new String[]{"Small","Medium","Large"})
            for (int p=ClusterLayout.minPassives(size);p<=ClusterLayout.maxPassives(size);p++)
                for (int k=0;k<=ClusterLayout.defaultSockets(size);k++) {
                    int max=ClusterLayout.maxNotables(size,p,k);
                    ClusterLayout l=new ClusterLayout(size,p,k,large.notables.subList(0,Math.min(max,large.notables.size())));
                    if (l.ring.size()!=p || l.ring.get(0).index!=0) throw new AssertionError(size+" "+p+"/"+k+" → "+l.ring.size()+" nodes");
                }
        System.out.println("  ok  省點配置：巨型 8 天賦 "+ring.toString().trim()+" → 兩大天賦＋1 洞 5 點；12 天賦 7 點；各尺寸節點數都正確");
        // Tag chips like PoEDB (Medium 持續性冰冷傷害 table, user screenshot): 冷血殺手 390/50 生命 傷害 元素 冰冷.
        ClusterEnchants.Enchant coldDot=ClusterEnchants.get().bySlug(ClusterEnchants.PREFIX+"Medium:affliction_cold_damage_over_time_multiplier");
        ClusterEnchants.Mod killer=coldDot.mods.get(0);
        StringBuilder chips=new StringBuilder();
        for (String t:killer.tags) chips.append(TagChips.name(t)).append(' ');
        if (!killer.zh.equals("冷血殺手") || killer.weight!=390 || killer.level!=50 || !chips.toString().trim().equals("生命 傷害 元素 冰冷"))
            throw new AssertionError("chips "+killer.zh+" "+killer.weight+" "+chips);
        for (ClusterEnchants.Enchant e:ClusterEnchants.get().all) for (ClusterEnchants.Mod m:e.mods) for (String t:m.tags)
            if (TagChips.name(t)==null) throw new AssertionError("tag without 中文: "+t);
        System.out.println("  ok  詞綴表：冷血殺手 390 · 50 · "+chips.toString().trim()+"（與 PoEDB 相同）");
        int with=0,all=0;
        for (ClusterEnchants.Enchant e:ClusterEnchants.get().all) for (ClusterEnchants.Notable n:e.notables) {all++;if (ClusterEnchants.get().effect(n)!=null) with++;}
        if (with*100<all*95) throw new AssertionError("notable effects "+with+"/"+all);
        System.out.println("  ok  大天賦效果 "+with+"/"+all);
        DivinationDrops drops=new DivinationDrops(Files.newInputStream(Path.of("android-reader/assets/itemdb/divination-drops.tsv")));
        List<DivinationDrops.Card> grave=drops.forMap("墮影墓場","Graveyard_Map");
        StringBuilder names=new StringBuilder();
        for (DivinationDrops.Card c:grave) names.append(c.name()).append(' ');
        if (grave.size()!=4 || !names.toString().contains("智慧啟蒙")) throw new AssertionError("Graveyard cards: "+names);
        if (drops.forMap("破碎堡礁",null).isEmpty()) throw new AssertionError("Coral Ruins cards");
        for (DivinationDrops.Card c:grave) if (!DivinationDrops.allowedArt(c.art)) throw new AssertionError("art host "+c.art);
        System.out.println("  ok  墮影墓場 → "+names.toString().trim());
        System.out.println("PASS: cluster size/enchant search, map divination cards");
    }

    private static void first(String query,String wanted) {
        List<Poedb.Entry> found=PlayerTerms.enchants(query);
        String got=found.isEmpty()?null:found.get(0).slug;
        if (!(ClusterEnchants.PREFIX+wanted).equals(got)) throw new AssertionError(query+" → "+got+" (wanted "+wanted+")");
        System.out.println("  ok  "+query+" → "+found.get(0).name);
    }

    private static void expectAll(String query,int count) {
        List<Poedb.Entry> found=PlayerTerms.enchants(query);
        if (found.size()!=count) throw new AssertionError(query+" → "+found.size()+" results");
        System.out.println("  ok  "+query+" → "+found.size()+" 種");
    }

    private static void none(String query) {
        List<Poedb.Entry> found=PlayerTerms.enchants(query);
        if (!found.isEmpty()) throw new AssertionError(query+" should not match, got "+found.get(0).name);
        System.out.println("  ok  "+query+" → 不當成星團搜尋");
    }
}
