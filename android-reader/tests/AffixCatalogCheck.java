package tw.poepocket.reader;

/** 編年史詞綴瀏覽: search words → PoEDB affix page + tab; ModsView JSON → 前綴/後綴 tables. */
final class AffixCatalogCheck {
    public static void main(String[] args) throws Exception {
        String[][] cases = {
            {"智慧胸甲", "affix:Body_Armours_int:"},
            {"int胸甲", "affix:Body_Armours_int:"},
            {"ES胸甲", "affix:Body_Armours_int:"},
            {"es 胸甲", "affix:Body_Armours_int:"},
            {"力智胸甲", "affix:Body_Armours_str_int:"},
            {"力敏智胸甲", "affix:Body_Armours_str_dex_int:"},
            {"敏捷鞋子", "affix:Boots_dex:"},
            {"閃避手套", "affix:Gloves_dex:"},
            {"ar/es 頭盔", "affix:Helmets_str_int:"},
            {"紅王詞 胸甲", "affix:Body_Armours:紅王 灼烙總督"},
            {"胸甲紅王", "affix:Body_Armours:紅王 灼烙總督"},
            {"藍王 智慧手套", "affix:Gloves_int:藍王 吞噬天地"},
            {"智慧胸甲 追憶", "affix:Body_Armours_int:追憶"},
            {"戒指詞綴", "affix:Rings:"},
            {"項鍊 工藝台", "affix:Amulets:工藝台"},
            {"es盾", "affix:Shields_int:"},
        };
        for (String[] c : cases) {
            Poedb.Entry found = AffixCatalog.resolve(c[0]);
            expect(found != null && found.slug.equals(c[1]), c[0] + " → " + (found == null ? "null" : found.slug));
            System.out.println("  ok  " + c[0] + " → " + found.slug + "（" + found.name + "）");
        }
        for (String other : new String[]{"aa盾", "胸甲", "獵首", "魔血", "智慧", "紅王", "烈炎之袍", "盾牌衝鋒"}) {
            expect(AffixCatalog.resolve(other) == null, "should not hijack: " + other);
        }
        System.out.println("  ok  aa盾／胸甲／獵首／紅王／盾牌衝鋒… 不會被當成詞綴頁");
        // local catalog puts the affix page first
        expect(Poedb.localCatalog("智慧胸甲").get(0).slug.equals("affix:Body_Armours_int:"), "localCatalog first");
        // every part × attribute builds a slug from the verified list
        java.util.Set<String> verified = new java.util.HashSet<>(java.util.Arrays.asList(VERIFIED.split(" ")));
        int pages = 0;
        for (AffixCatalog.Part part : AffixCatalog.PARTS) {
            if (!part.hasAttributes()) {expect(verified.contains(part.slug), "verified " + part.slug); pages++; continue;}
            for (String code : part.attributes) {
                String slug = AffixCatalog.pageSlug(part, AffixCatalog.attribute(code));
                expect(verified.contains(slug), "verified " + slug);
                expect(AffixCatalog.split(slug) != null, "split " + slug);
                pages++;
            }
        }
        for (Poedb.Entry shortcut : AffixCatalog.SHORTCUTS) expect(verified.contains(shortcut.slug), "verified " + shortcut.slug);
        System.out.println("  ok  " + pages + " 個部位／屬性頁與 " + AffixCatalog.SHORTCUTS.length + " 個捷徑都在 HTTP 200 驗證清單內");

        // real PoEDB page (trimmed): JSON prefix/suffix tables + renamed tabs in order
        String html = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(args[0])), "UTF-8");
        Poedb.Page page = Poedb.parsePage(org.jsoup.Jsoup.parse(html, "https://poedb.tw/tw/Body_Armours_int"));
        java.util.List<String> titles = new java.util.ArrayList<>();
        for (Poedb.Section s : page.sections) if (s.cards.isEmpty()) titles.add(s.title);   // item-card tabs come first
        expect(titles.subList(0, 7).equals(java.util.Arrays.asList("前綴", "後綴", "紅王 灼烙總督", "藍王 吞噬天地", "追憶", "工藝台", "精髓")),
            "tab order " + titles);
        expect(!titles.contains("Modifiers Calc"), "empty calculator tab dropped");
        java.util.List<Poedb.Section> affix = new java.util.ArrayList<>();
        for (Poedb.Section s : page.sections) if (s.cards.isEmpty()) affix.add(s);
        expect(page.sections.get(0).cards.size() > 0 && page.sections.get(0).title.contains("BaseItem"), "基底 cards first: " + page.sections.get(0).title);
        Poedb.Section prefix = affix.get(0);
        Poedb.Row header = prefix.rows.get(0), first = prefix.rows.get(1);
        expect(header.header && header.cells.get(1).equals("前綴"), "prefix header");
        expect(first.cells.get(0).equals("1") && first.cells.get(1).equals("+(3—9) 最大生命") && first.cells.get(2).equals("1000"), "first prefix " + first.cells);
        expect(first.tags.size() == 1 && first.tags.get(0)[0].equals("life") && first.tags.get(0)[1].equals("生命"), "tag chip");
        Poedb.Row suffix = affix.get(1).rows.get(1);
        expect(suffix.cells.get(1).equals("+(8—12) 智慧"), "first suffix " + suffix.cells);
        Poedb.Section essence = affix.get(6);
        expect(essence.rows.get(1).cells.get(2).endsWith("精髓"), "essence name column " + essence.rows.get(1).cells);
        expect(titles.contains("異界尊師") && titles.contains("隱匿"), "influence + veiled tabs " + titles);
        System.out.println("  ok  PoEDB 胸甲(智)：" + titles.subList(0, 9));
        System.out.println("PASS: affix search words, verified slugs, ModsView prefix/suffix tables, 紅王/藍王/追憶 tabs");
    }

    /** PoEDB slugs that answered HTTP 200 (curl -I, 2026-11-25). */
    static final String VERIFIED = "Modifiers Keywords Oil Crafting_Bench Horticrafting metamods Veiled_modifier Infamous_Modifiers "
        + "Quivers Amulets Rings Belts Jewels Claws Daggers Wands One_Hand_Swords One_Hand_Axes One_Hand_Maces Sceptres Rune_Daggers "
        + "Thrusting_One_Hand_Swords Bows Staves Two_Hand_Swords Two_Hand_Axes Two_Hand_Maces Warstaves Crimson_Jewel Viridian_Jewel "
        + "Cobalt_Jewel Prismatic_Jewel Murderous_Eye_Jewel Searching_Eye_Jewel Hypnotic_Eye_Jewel Ghastly_Eye_Jewel Life_Flasks "
        + "Mana_Flasks Utility_Flasks Tinctures Body_Armours_str_dex_int "
        + "Body_Armours_str Body_Armours_dex Body_Armours_int Body_Armours_str_dex Body_Armours_str_int Body_Armours_dex_int "
        + "Helmets_str Helmets_dex Helmets_int Helmets_str_dex Helmets_str_int Helmets_dex_int "
        + "Gloves_str Gloves_dex Gloves_int Gloves_str_dex Gloves_str_int Gloves_dex_int "
        + "Boots_str Boots_dex Boots_int Boots_str_dex Boots_str_int Boots_dex_int "
        + "Shields_str Shields_dex Shields_int Shields_str_dex Shields_str_int Shields_dex_int";

    private static void expect(boolean ok, String what) {if (!ok) throw new AssertionError(what);}
}
