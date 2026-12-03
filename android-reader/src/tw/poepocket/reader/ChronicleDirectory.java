package tw.poepocket.reader;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Curated PoE1 navigation. Sources and localized names follow the Taiwan PoEDB 3.30 pages. */
final class ChronicleDirectory {
    static final String PREFIX = "chronicle:";
    static final String CRAFTS = "bestiary-crafts";
    static final String BEASTS = "bestiary-beasts";
    static final String FULL_ITEMS = "items-source";
    static final String LAB = "lab";
    static final String TIMELESS = "timeless";
    static final String REGEX = "map-regex";
    static final String CRAFTING = "crafting";

    static final class Group {
        final String name;
        final List<Link> links;
        Group(String name, Link... links) {
            this.name = name;
            this.links = Collections.unmodifiableList(Arrays.asList(links));
        }
    }

    static final class Link {
        final String slug, title, note;
        Link(String slug, String title, String note) {
            this.slug = slug;
            this.title = title;
            this.note = note;
        }
    }

    private static Link link(String slug, String title) {
        return new Link(slug, title, "");
    }

    private static Link local(String id, String title) {
        return link(PREFIX + id, title);
    }

    private static final List<Group> ASCENDANCIES = Arrays.asList(
        new Group("一般昇華 · 野蠻人", link("Juggernaut","勇士"), link("Berserker","暴徒"), link("Chieftain","酋長")),
        new Group("一般昇華 · 遊俠", link("Deadeye","銳眼"), link("Pathfinder","追獵者"), link("Warden","守林人")),
        new Group("一般昇華 · 女巫", link("Necromancer","死靈師"), link("Elementalist","元素使"), link("Occultist","秘術家")),
        new Group("一般昇華 · 決鬥者", link("Slayer","處刑者"), link("Gladiator","衛士"), link("Champion","冠軍")),
        new Group("一般昇華 · 聖堂武僧", link("Inquisitor","判官"), link("Hierophant","聖宗"), link("Guardian","守護者")),
        new Group("一般昇華 · 暗影刺客", link("Assassin","刺客"), link("Saboteur","破壞者"), link("Trickster","詐欺師")),
        new Group("貴族昇華", local("ascendancy-scion","昇華使徒、遺守使徒與輝耀使徒")),
        new Group("血裔與活動", local("bloodline","血裔昇華（3.30）"),
            link("Phrecia_league","費西亞的遺產（活動昇華，首見 3.25）")),
        new Group("試煉與路線", local(LAB,"迷宮與當日路線"))
    );

    private static final List<Group> SCION = Arrays.asList(
        new Group("貴族", link("Ascendant","昇華使徒"), link("Reliquarian","遺守使徒"), link("Luminary","輝耀使徒")),
        new Group("參考", link("Scion","貴族職業 · PoEDB"), local("ascendancy","昇華總覽"))
    );

    private static final List<Group> BLOODLINES = Arrays.asList(
        new Group("血裔 · 台服 3.30",
            new Link("Chaos_Bloodline","混沌血裔","試煉大師"),
            new Link("Oshabi_Bloodline","奧莎比血裔","密園之相．奧莎比"),
            new Link("Nameless_Bloodline","無名血裔","迷霧之王"),
            new Link("Catarina_Bloodline","卡塔莉娜血裔","永生大師卡塔莉娜"),
            new Link("Aul_Bloodline","奧爾血裔","晶之帝奧爾"),
            new Link("Lycia_Bloodline","利希亞血裔","災魘先鋒．利希亞"),
            new Link("Olroth_Bloodline","奧爾羅斯血裔","失落起源．奧爾羅斯"),
            new Link("Farrul_Bloodline","費爾羅血裔","初始之地費爾羅"),
            new Link("Delirious_Bloodline","譫妄血裔","完成幻像異界"),
            new Link("Breachlord_Bloodline","裂痕君王血裔","昔之托沃與昔之艾許"),
            new Link("Saresh_Bloodline","薩雷許血裔","潸然之黯．薩雷許"),
            new Link("Velka_Bloodline","維爾卡血裔","潮汐女巫．維爾卡"),
            new Link("Abyssal_Bloodline","深淵血裔","汙孽再造．澤洛斯")),
        new Group("參考", local("ascendancy","昇華總覽"))
    );

    private static final List<Group> ITEMS = Arrays.asList(
        new Group("裝備", local("one-hand","單手武器"), local("two-hand","雙手武器"),
            local("armour","防具"), local("accessory","飾品與珠寶"), link("Unique_item","傳奇裝備"),
            link("Modifiers","詞綴")),
        new Group("技能與物品", link("Skill_Gems","技能寶石"), link("Support_Gems","輔助寶石"),
            link("Divination_Cards","命運卡"), link("Currency","通貨"), link("Maps","異界地圖")),
        new Group("機制與工具", local("ascendancy","昇華"), local("mechanics","聯盟機制"),
            local("toolbox","手機工具箱"), local(FULL_ITEMS,"完整物品目錄 · PoEDB"))
    );

    private static final String[] MECHANICS = {
        "bestiary","betrayal","essence","harvest","abyss","delirium","heist","expedition","delve"
    };

    /** 昇華名稱（英文，例 Warden）→ 官方繁中（守林人），沒有收錄回 null。機體標題與天賦頁共用，兩邊才會一致。 */
    static String ascendancyZh(String english) {
        if (english==null || english.isEmpty()) return null;
        for (List<Group> list:Arrays.asList(ASCENDANCIES,SCION)) for (Group g:list) for (Link l:g.links)
            if (l.slug.equalsIgnoreCase(english.trim()) && !l.title.contains("·")) return l.title;
        return null;
    }

    static List<Group> groups(String id) {
        switch (id) {
            case "items": return ITEMS;
            case "ascendancy": return ASCENDANCIES;
            case "ascendancy-scion": return SCION;
            case "bloodline": return BLOODLINES;
            case "bestiary": return Arrays.asList(
                new Group("獸園資料", local(BEASTS,"野獸種類與稀有野獸"), local(CRAFTS,"野獸工藝 · 獻祭獵譜"),
                    link("Bestiary","機制與輿圖天賦"), link("Bestiary_league","版本改動及原始資料")),
                new Group("頭目與掉落", link("Farruls_Den","費爾羅的巢窟"), link("Saqawals_Roost","斯卡沃的棲地"),
                    link("Craiceanns_Cove","奎爾珊的澳口"), link("Fenumus_Lair","菲恩絲的獸穴")));
            case "harvest": return one(link("Harvest","花園機制與輿圖天賦"), link("Horticrafting","園藝工藝"));
            case "betrayal": return one(link("Betrayal_league","密教與藏匿處獎勵"), link("Veiled_modifier","隱匿詞綴"));
            case "essence": return one(link("Essence","精髓種類及工藝詞綴"));
            case "abyss": return one(link("Abyss","深淵機制、頭目與掉落"), link("Abyssal_Bloodline","深淵血裔"));
            case "delirium": return one(link("Delirium","譫妄與輿圖天賦"), link("Simulacrum","幻像異界"));
            case "heist": return one(link("Heist","劫盜與盜賊"), link("Blueprint","藍圖及專屬獎勵"));
            case "expedition": return one(link("Expedition","探險機制與獎勵"), link("Expedition_Logbook","探險日誌"));
            case "delve": return one(link("Delve","掘獄機制與地區"), link("Fossil","化石與共振器工藝"));
            case "toolbox": return one(local(REGEX,"地圖 Regex"), local(CRAFTING,"裝備製作"),
                local(TIMELESS,"永恆珠寶查詢"), local(LAB,"帝王試煉迷宮"));
            case "mechanics":
                Link[] links = Arrays.stream(MECHANICS).map(TopicCatalog::byId)
                    .map(topic -> local(topic.id,topic.title)).toArray(Link[]::new);
                return one(links);
            default: return Collections.emptyList();
        }
    }

    private static List<Group> one(Link... links) {
        return Collections.singletonList(new Group("",links));
    }

    static boolean bloodline(String slug) {
        if (slug == null) return false;
        for (Link link : BLOODLINES.get(0).links) if (link.slug.equalsIgnoreCase(slug)) return true;
        return false;
    }

    static String translatedLabel(String slug, String original) {
        if (slug.equals("Items")) return "物品";
        for (List<Group> groups : Arrays.asList(ASCENDANCIES, SCION, BLOODLINES)) {
            for (Group group : groups) for (Link link : group.links) {
                if (link.slug.equalsIgnoreCase(slug)) return link.title;
            }
        }
        return original;
    }

    static String tabLabel(String original) {
        if (original.startsWith("Legendary 獸獵")) return original.replace("Legendary 獸獵","傳奇野獸");
        if (original.startsWith("Bloodline")) return original.replaceFirst("^Bloodline","血裔");
        return original;
    }

    private ChronicleDirectory() {}
}
