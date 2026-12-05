package tw.poepocket.reader;

/**
 * 練等看 PoB: base64url+zlib round trip; several tree versions (Spec) with 台服 names and 「新增了哪些」;
 * skill sets and item sets; notes colour codes; saved list; Mageblood → 魔血.
 */
final class PobCodeCheck {
    public static void main(String[] args) throws Exception {
        String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?><PathOfBuilding>"
            + "<Build level=\"92\" className=\"Witch\" ascendClassName=\"Necromancer\" mainSocketGroup=\"2\"/>"
            + "<Tree activeSpec=\"2\">"
            + "<Spec title=\"Lv 20\" treeVersion=\"3_30\" classId=\"3\" ascendClassId=\"1\" nodes=\"10017,10016\"/>"
            + "<Spec title=\"最終\" treeVersion=\"3_30\" classId=\"3\" ascendClassId=\"1\" nodes=\"10017,10016,10808,60791,5415,3554,23572,99999\"/>"
            + "</Tree>"
            + "<Skills activeSkillSet=\"2\">"
            + "<SkillSet id=\"1\" title=\"練等\"><Skill slot=\"Gloves\" enabled=\"true\"><Gem nameSpec=\"Summon Raging Spirit\" level=\"10\" quality=\"0\" skillId=\"SummonRagingSpirit\" gemId=\"a\"/></Skill></SkillSet>"
            + "<SkillSet id=\"2\" title=\"畢業\"><Skill slot=\"Helmet\" enabled=\"true\"><Gem nameSpec=\"Clarity\" level=\"20\" quality=\"0\" skillId=\"Clarity\" gemId=\"x\"/></Skill>"
            + "<Skill slot=\"Body Armour\" enabled=\"true\"><Gem nameSpec=\"Raise Spectre\" level=\"21\" quality=\"20\" skillId=\"RaiseSpectre\" gemId=\"y\"/>"
            + "<Gem nameSpec=\"Minion Damage\" level=\"20\" quality=\"20\" skillId=\"SupportMinionDamage\" gemId=\"Metadata/Items/Gems/SupportGemMinionDamage\"/></Skill>"
            + "<Skill slot=\"Boots\" enabled=\"false\"><Gem nameSpec=\"Flame Dash\" level=\"1\" quality=\"0\" skillId=\"FlameDash\" gemId=\"z\"/></Skill></SkillSet></Skills>"
            + "<Items activeItemSet=\"1\"><Item id=\"1\">\nRarity: UNIQUE\nMageblood\nHeavy Belt\nUnique ID: abc\nItem Level: 86\nImplicits: 1\n{crafted}+25 to Strength\n{range:0.5}Magic Utility Flasks cannot be Used\n</Item>"
            + "<Item id=\"2\">\nRarity: RARE\nDoom Visor\nHubris Circlet\nItem Level: 85\n+90 to maximum Life\n</Item>"
            + "<Item id=\"3\">\nRarity: UNIQUE\nTabula Rasa\nSimple Robe\n</Item>"
            + "<ItemSet id=\"1\" title=\"練等\"><Slot name=\"Body Armour\" itemId=\"3\"/></ItemSet>"
            + "<ItemSet id=\"2\" title=\"畢業\"><Slot name=\"Belt\" itemId=\"1\"/><Slot name=\"Helmet\" itemId=\"2\"/><Slot name=\"Weapon 1 Swap\" itemId=\"2\"/><Slot name=\"Ring 1\" itemId=\"0\"/></ItemSet></Items>"
            + "<Notes>^7Leveling: ^xFF8000use SRS^7 until 38\n^1Do not^7 skip Clarity</Notes></PathOfBuilding>";
        String code = PobCode.encode(xml);
        expect(PobCode.xml(code).equals(xml), "base64url+zlib round trip");
        expect(PobCode.looksLikeCode(code) && !PobCode.looksLikeCode("魔血 國際服"), "code detection");
        PobCode.Build build = PobCode.parse(code);
        expect(build.className.equals("Witch") && build.ascendancy.equals("Necromancer") && build.level == 92, "class");

        // tree versions
        expect(build.specs.size() == 2 && build.activeSpec == 1 && build.specs.get(0).title.equals("Lv 20"), "specs");
        PobCode.Build stages=PobCode.parseXml(xml.replace("title=\"Lv 20\"","title=\"^1 Lv 20 ^x00FF88\"")
            .replace("title=\"最終\"","title=\"^xCE82BF畢業^9\"")
            .replace("<ItemSet id=\"1\" title=\"練等\"","<ItemSet id=\"1\" title=\"^7畢業\"")
            .replace("<ItemSet id=\"2\" title=\"畢業\"","<ItemSet id=\"2\" title=\"^4練等\""));
        expect(stages.specs.get(0).title.equals("Lv 20") && stages.specs.get(1).title.equals("畢業"),"stage colours stripped");
        expect(stages.stageSet(1,stages.skillSets,-1,0)==1 && stages.stageSet(1,stages.itemSets,-1,1)==0,"both tabs follow the stage, including reordered sets");
        expect(stages.stageSet(0,stages.skillSets,-1,1)==0,"parallel sets follow an unlabeled stage");
        expect(stages.stageSet(1,stages.itemSets.subList(1,2),-1,0)==0,"standalone sets keep the current choice");
        PassiveTable tree = PassiveTable.load(new java.io.FileInputStream(args[1]));
        PassiveTable.View first = tree.view(build.specs.get(0), null);
        PassiveTable.View last = tree.view(build.specs.get(1), build.specs.get(0));
        expect(first.notables.size() == 1 && first.notables.get(0).shown().equals("處決者"), "Lv 20 notable in 台服");
        expect(last.keystones.get(0).shown().equals("瓦爾冥約") && last.ascendancy.equals("Necromancer"), "keystone + ascendancy");
        expect(last.ascendancyNotables.size() == 2 && last.ascendancyNotables.get(1).shown().equals("屍骨盟約"), "ascendancy notables");
        expect(last.ascendancyPassives.size()>last.ascendancyNotables.size(),"small ascendancy passives are shown too");
        expect(last.points == 4, "points: small + notable + keystone + unknown id (ascendancy nodes and start not counted): " + last.points);
        build.specs.get(1).masteries.put(99999,1);
        build.specs.get(1).masteries.put(90001,2);
        expect(tree.view(build.specs.get(1),null).points==5,"a mastery counts exactly once even when missing from nodes");
        java.util.List<String> added = new java.util.ArrayList<>();
        for (PassiveTable.Node n : last.added) added.add(n.shown());
        expect(added.equals(java.util.Arrays.asList("瓦爾冥約", "吞噬精華", "屍骨盟約")) && last.addedSmall == 1, "added since Lv 20: " + added + " +" + last.addedSmall);
        System.out.println("  ok  天賦「最終」比「Lv 20」新增：" + added + "，另 " + last.addedSmall + " 個小天賦");

        // skill sets (active = 畢業), main skill from mainSocketGroup in the active set
        expect(build.skillSets.size() == 2 && build.activeSkillSet == 1 && build.skillSets.get(0).title.equals("練等"), "skill sets");
        expect(build.mainSkill.equals("Raise Spectre"), "main skill " + build.mainSkill);
        expect(!build.skillSets.get(1).list.get(2).enabled && build.skillSets.get(1).list.get(1).gems.get(1).support, "disabled group, support flag");

        // item sets (active = 練等 via activeItemSet=1)
        expect(build.itemSets.size() == 2 && build.itemSets.get(0).list.get(0).name.equals("Tabula Rasa"), "item set 1");
        java.util.List<PobCode.Item> endgame = build.itemSets.get(1).list;
        expect(endgame.size() == 2 && endgame.get(0).lines.equals(java.util.Arrays.asList("+25 to Strength", "Magic Utility Flasks cannot be Used")), "item set 2, swap/empty skipped, mod lines");
        TradeFinder.Items uniques = TradeFinder.Items.load(new java.io.FileInputStream(args[0]));
        expect(uniques.byRef.get(TradeFinder.norm("Mageblood")).name.equals("魔血"), "unique → 台服名稱");

        // notes
        java.util.List<PobCode.Run> runs = PobCode.noteRuns(build.notes);
        expect(PobCode.plainNotes(build.notes).equals("Leveling: use SRS until 38\nDo not skip Clarity"), "plain notes");
        expect(runs.get(1).text.equals("use SRS") && runs.get(1).color == 0xFFFF8000 && runs.get(3).color == 0xFFFF0000, "colour runs");
        System.out.println("  ok  筆記顏色碼：^xFF8000 → 橘色「use SRS」，^1 → 紅色「Do not」");

        // saved list: newest first, no duplicates, at most 12
        java.util.List<PobLibrary.Saved> list = new java.util.ArrayList<>();
        for (int i = 0; i < 14; i++) list = PobLibrary.add(list, "B" + i, "code" + i, i);
        list = PobLibrary.add(list, "B5 again", "code5", 99);
        expect(list.size() == PobLibrary.MAX && list.get(0).title.equals("B5 again") && list.stream().filter(s -> s.code.equals("code5")).count() == 1, "saved list");
        expect(PobLibrary.parse(PobLibrary.format(list)).get(0).code.equals("code5"), "saved list json");

        boolean failed = false;
        try {PobCode.parse("AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA");}
        catch (java.io.IOException expected) {failed = true;}
        expect(failed, "garbage rejected");
        String sample = "<PathOfBuilding><Build/><Tree activeSpec=\"1\"><Spec/><Spec/></Tree><Skills activeSkillSet=\"1\"/><Items><Item/></Items><Items activeItemSet=\"2\"/></PathOfBuilding>";
        String patched = PobCode.withActive(sample, 1, 2, 0);
        expect(patched.contains("<Tree activeSpec=\"2\">") && patched.contains("<Skills activeSkillSet=\"3\"/") || patched.contains("<Skills activeSkillSet=\"3\""), "withActive: tree + skill set patched: " + patched);
        expect(PobCode.withActive("<x/>", 0, 0, 0).equals("<x/>"), "withActive leaves other XML alone");
        System.out.println("PASS: PoB code round trip; tree versions with 台服 names and additions; skill sets; item sets; notes colours; saved list");
    }

    private static void expect(boolean ok, String what) {if (!ok) throw new AssertionError(what);}
}
