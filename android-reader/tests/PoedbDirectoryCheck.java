package tw.poepocket.reader;

/** 編年史目錄: PoEDB menu + 物品 page groups; 爪 page item cards (傳奇／基底) before the affix tabs. */
final class PoedbDirectoryCheck {
    public static void main(String[] args) throws Exception {
        Poedb.Page items = parse(args[0], "https://poedb.tw/tw/Items");
        expect(items.menu.size() >= 3 && items.menu.get(0).title.equals("物品") && items.menu.get(1).title.equals("詞綴"), "menu " + titles(items.menu));
        Poedb.LinkGroup oneHand = null;
        for (Poedb.LinkGroup g : items.groups) if (g.title.equals("單手武器")) oneHand = g;
        expect(oneHand != null && oneHand.links.get(0).name.equals("爪") && oneHand.links.get(0).slug.equals("Claws"), "單手武器 → 爪 = Claws");
        System.out.println("  ok  目錄：選單 " + titles(items.menu) + "；分類 " + items.groups.size() + " 組（單手武器：爪、匕首、法杖…）");

        Poedb.Page claws = parse(args[1], "https://poedb.tw/tw/Claws");
        Poedb.Section uniques = claws.sections.get(0), bases = claws.sections.get(1);
        expect(uniques.title.startsWith("爪 傳奇") && bases.title.startsWith("爪 物品"), "card tabs first: " + uniques.title + " / " + bases.title);
        Poedb.Card last = uniques.cards.get(0);
        expect(last.name.equals("終息") && last.base.equals("拳釘") && last.slug.equals("Last_Resort")
            && last.image.startsWith("https://cdn.poedb.tw/") && DivinationDrops.allowedArt(last.image), "unique card " + last.name + " " + last.image);
        expect(last.lines.get(0)[0].equals("requirements") && last.lines.get(1)[0].equals("implicitMod")
            && last.lines.stream().anyMatch(l -> l[1].equals("增加 (80—100)% 物理傷害")), "unique lines");
        Poedb.Card fist = bases.cards.get(0);
        expect(fist.name.equals("拳釘") && fist.base.isEmpty() && fist.slug.equals("Nailed_Fist")
            && fist.lines.get(0)[1].equals("物理傷害: 4-11") && fist.lines.get(0)[0].equals("property"), "base card " + fist.lines.get(0)[1]);
        java.util.List<String> tabs = new java.util.ArrayList<>();
        for (Poedb.Section s : claws.sections) tabs.add(s.title);
        expect(tabs.indexOf("前綴") == 2 && tabs.contains("後綴") && tabs.stream().anyMatch(t -> t.contains("劫盜同盟")), "tabs " + tabs);
        System.out.println("  ok  爪：" + tabs.subList(0, 5) + "…；終息（拳釘）卡片含圖、需求、固定與詞綴；拳釘基底含物理傷害 4-11");
        System.out.println("PASS: PoEDB directory (menu, item groups), item cards (unique and base) ahead of affix tabs");
    }

    static Poedb.Page parse(String file, String url) throws Exception {
        return Poedb.parsePage(org.jsoup.Jsoup.parse(new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(file)), "UTF-8"), url));
    }

    static java.util.List<String> titles(java.util.List<Poedb.LinkGroup> groups) {
        java.util.List<String> out = new java.util.ArrayList<>();
        for (Poedb.LinkGroup g : groups) out.add(g.title);
        return out;
    }

    private static void expect(boolean ok, String what) {if (!ok) throw new AssertionError(what);}
}
