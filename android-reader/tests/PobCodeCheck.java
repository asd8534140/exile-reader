package tw.poepocket.reader;

/** PoB share code: base64url + zlib XML → class, skills, equipped items; unique names map to 台服. */
final class PobCodeCheck {
    public static void main(String[] args) throws Exception {
        String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?><PathOfBuilding><Build level=\"92\" className=\"Witch\" ascendClassName=\"Necromancer\" mainSocketGroup=\"2\"/>"
            + "<Skills><Skill slot=\"Helmet\" enabled=\"true\"><Gem nameSpec=\"Clarity\" level=\"20\" quality=\"0\" skillId=\"Clarity\" gemId=\"x\"/></Skill>"
            + "<Skill slot=\"Body Armour\" enabled=\"true\"><Gem nameSpec=\"Raise Spectre\" level=\"21\" quality=\"20\" skillId=\"RaiseSpectre\" gemId=\"y\"/>"
            + "<Gem nameSpec=\"Minion Damage\" level=\"20\" quality=\"20\" skillId=\"SupportMinionDamage\" gemId=\"Metadata/Items/Gems/SupportGemMinionDamage\"/></Skill></Skills>"
            + "<Items><Item id=\"1\">\nRarity: UNIQUE\nMageblood\nHeavy Belt\nUnique ID: abc\nItem Level: 86\nLevelReq: 44\nImplicits: 1\n{crafted}+25 to Strength\n{range:0.5}Magic Utility Flasks cannot be Used\n</Item>"
            + "<Item id=\"2\">\nRarity: RARE\nDoom Visor\nHubris Circlet\nItem Level: 85\n+90 to maximum Life\n</Item>"
            + "<ItemSet id=\"1\"><Slot name=\"Belt\" itemId=\"1\"/><Slot name=\"Helmet\" itemId=\"2\"/><Slot name=\"Weapon 1 Swap\" itemId=\"2\"/><Slot name=\"Ring 1\" itemId=\"0\"/></ItemSet></Items></PathOfBuilding>";
        java.util.zip.Deflater deflater = new java.util.zip.Deflater();
        deflater.setInput(xml.getBytes("UTF-8"));
        deflater.finish();
        byte[] buf = new byte[65536];
        int n = deflater.deflate(buf);
        String code = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(java.util.Arrays.copyOf(buf, n));
        expect(PobCode.looksLikeCode(code) && !PobCode.looksLikeCode("魔血 國際服"), "code detection");
        PobCode.Build build = PobCode.parse(code);
        expect(build.className.equals("Witch") && build.ascendancy.equals("Necromancer") && build.level == 92, "class");
        expect(build.mainSkill.equals("Raise Spectre"), "main skill " + build.mainSkill);
        expect(build.skills.size() == 2 && build.skills.get(1).gems.get(1).support, "support gem flag");
        expect(build.items.size() == 2, "items (swap and empty skipped): " + build.items.size());
        PobCode.Item belt = build.items.get(0);
        expect(belt.slot.equals("Belt") && belt.name.equals("Mageblood") && belt.base.equals("Heavy Belt"), "belt");
        expect(belt.lines.equals(java.util.Arrays.asList("+25 to Strength", "Magic Utility Flasks cannot be Used")), "mod lines " + belt.lines);
        TradeFinder.Items uniques = TradeFinder.Items.load(new java.io.FileInputStream(args[0]));
        expect(uniques.byRef.get(TradeFinder.norm(belt.name)).name.equals("魔血"), "unique → 台服名稱");
        boolean failed = false;
        try {PobCode.parse("AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA");}
        catch (java.io.IOException expected) {failed = true;}
        expect(failed, "garbage rejected");
        System.out.println("PASS: PoB code → Necromancer 92, main skill, gem groups, equipped items (swap skipped), Mageblood → 魔血");
    }

    private static void expect(boolean ok, String what) {if (!ok) throw new AssertionError(what);}
}
