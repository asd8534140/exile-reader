package tw.poepocket.reader;

/**
 * Optional (needs the PoB package unpacked: tools/pack_pob.sh): Path of Building's calculator on LuaJ.
 * Loads a PoB XML, reads DPS/defences, compares with the stats PoB saved in the XML, toggles Config.
 * usage: PobLuaCheck <pob package dir> <build.xml>
 */
final class PobLuaCheck {
    public static void main(String[] args) throws Exception {
        long t0 = System.currentTimeMillis();
        PobLua pob = new PobLua(new java.io.File(args[0]));
        pob.start();
        long t1 = System.currentTimeMillis();
        String xml = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(args[1])), "UTF-8");
        pob.load(xml);
        java.util.Map<String, Double> base = pob.outputs();
        long t2 = System.currentTimeMillis();
        System.out.println("  ok  啟動 " + (t1 - t0) + " ms，載入 " + (t2 - t1) + " ms；主技能 " + pob.mainSkill() + "：" + base);
        // compare with the numbers PoB itself saved into the build
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("<PlayerStat value=\"([-0-9.]+)\" stat=\"(\\w+)\"").matcher(xml);
        java.util.Map<String, Double> saved = new java.util.HashMap<>();
        while (m.find()) saved.put(m.group(2), Double.parseDouble(m.group(1)));
        for (String key : new String[]{"Life", "EnergyShield", "FireResist", "ChaosResist", "CritChance"}) {
            if (saved.containsKey(key)) expect(Math.abs(saved.get(key) - base.get(key)) < 0.5, key + " " + saved.get(key) + " vs " + base.get(key));
        }
        if (saved.containsKey("CombinedDPS")) {
            double diff = Math.abs(base.get("CombinedDPS") / saved.get("CombinedDPS") - 1);
            expect(diff < 0.05, "DPS within 5% of PoB's saved value: " + base.get("CombinedDPS") + " vs " + saved.get("CombinedDPS"));
            System.out.println(String.format("  ok  與 PoB 存檔數值比對：DPS 差 %.1f%%，生命／護盾／抗性／暴擊相同", diff * 100));
        }
        pob.set("conditionEnemyShocked", true);
        pob.set("conditionShockEffect", 30);
        double shocked = pob.outputs().get("CombinedDPS");
        expect(shocked > base.get("CombinedDPS") * 1.2, "shock raises DPS: " + shocked);
        pob.set("enemyIsBoss", "Pinnacle");
        System.out.println(String.format("  ok  勾「敵人感電 30%%」DPS %.0f → %.0f；巔峰頭目 %.0f", base.get("CombinedDPS"), shocked, pob.outputs().get("CombinedDPS")));
        System.out.println("PASS: PoB calculator on LuaJ (load, outputs vs PoB's saved stats, config toggles)");
    }

    private static void expect(boolean ok, String what) {if (!ok) throw new AssertionError(what);}
}
