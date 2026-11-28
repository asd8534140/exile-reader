package tw.poepocket.reader;

/** 機體裝備→買裝條件：java ... PobPricingCheck items.ndjson aliases.tsv search-knowledge.tsv.gz */
public final class PobPricingCheck {
    public static void main(String[] a) throws Exception {
        Poedb.installAliases(new java.io.FileInputStream(a[1]));
        TradeFinder.Items items = TradeFinder.Items.load(new java.io.FileInputStream(a[0]));
        SearchKnowledge.install(new java.io.FileInputStream(a[2]));
        SearchKnowledge.installCatalog(new java.io.FileInputStream(new java.io.File(new java.io.File(a[2]).getParentFile(), "stat-catalog.tsv.gz")));
        ModTranslator t = new ModTranslator(SearchKnowledge.catalogZh(), SearchKnowledge.catalogEn());
        PobCode.Item rare = new PobCode.Item("Boots", "RARE", "Dread Stride", "Two-Toned Boots");
        for (String l : new String[]{"+106 to maximum Life", "+40% to Fire Resistance", "+38% to Cold Resistance", "20% increased Movement Speed",
            "46% increased Armour", "+27 to Dexterity", "Minions have 26% increased maximum Life", "{crafted}+30 to Strength", "Quality: +20%"}) rare.lines.add(l);
        PobPricing.Result r = PobPricing.plan(rare, items, t);
        System.out.println(r.sentence + " | " + r.note);
        for (TradeFinder.Condition c : r.plan.conditions) System.out.println("  條件 " + c.describe() + "  [" + c.id + "]");
        for (String u : r.unmapped) System.out.println("  未對應 " + u);
        PobCode.Item fb = new PobCode.Item("Weapon 1", "UNIQUE", "Foulborn Hand of Thought and Motion", "Imperial Claw");
        PobPricing.Result f = PobPricing.plan(fb, items, t);
        System.out.println(f.sentence + " | unique=" + (f.plan.unique == null ? null : f.plan.unique.name) + " foulborn=" + f.plan.foulborn);
        PobCode.Item plain = new PobCode.Item("Weapon 1", "UNIQUE", "Hand of Thought and Motion", "Imperial Claw");
        PobPricing.Result p = PobPricing.plan(plain, items, t);
        System.out.println(p.sentence + " | unique=" + (p.plan.unique == null ? null : p.plan.unique.name));
    }
}
