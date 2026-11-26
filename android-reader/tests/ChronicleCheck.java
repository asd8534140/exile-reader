package tw.poepocket.reader;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import org.jsoup.Jsoup;

final class ChronicleCheck {
    private static void check(boolean ok,String detail) {
        if (!ok) throw new AssertionError(detail);
    }

    public static void main(String[] args) throws Exception {
        check(TopicCatalog.find("昇華").id.equals("ascendancy"),"ascendancy overview");
        check(TopicCatalog.find("獵魔").id.equals("bestiary"),"Einhar alias");
        check(TopicCatalog.find("獸園工藝").id.equals("bestiary"),"craft aliases");
        check(TopicCatalog.find("礦坑").id.equals("delve"),"Delve alias");
        check(TopicCatalog.find("地圖詞綴篩選").id.equals("map-regex"),"toolbox search");
        for (String exact : Arrays.asList("神聖之花","地圖查價","魔血","卡塔莉娜血裔")) {
            check(TopicCatalog.find(exact)==null,"item or individual result unaffected: "+exact);
        }
        List<ChronicleDirectory.Group> ascendancy=ChronicleDirectory.groups("ascendancy");
        check(ascendancy.subList(0,6).stream().allMatch(group->group.links.size()==3),"ordinary six classes first");
        check(ascendancy.get(6).name.equals("貴族昇華"),"separate Scion entry");
        List<ChronicleDirectory.Link> bloodline=ChronicleDirectory.groups("bloodline").get(0).links;
        check(bloodline.size()==13 && bloodline.stream().anyMatch(node->node.slug.equals("Catarina_Bloodline")),
            "13 bloodline entries");
        check(bloodline.stream().allMatch(node->ChronicleDirectory.bloodline(node.slug)&&!node.note.isEmpty()),
            "documented unlock metadata");
        check(ChronicleDirectory.translatedLabel("Reliquarian","Reliquarian").equals("遺守使徒"),"known localized label");
        check(ChronicleDirectory.translatedLabel("Unknown","English").equals("English"),"preserve unknown source title");
        check(Poedb.publicSlug("https://poedb.tw/us/Claws#Modifiers").equals("Claws"),"localize deep link safely");
        check(Poedb.publicSlug("Claws").equals("Claws"),"relative slug");
        for (String bad : Arrays.asList(null,""," ","#Items","../Items","https://poedb.tw.evil.example/tw/Items",
                "https://poedb.tw/tw/Items?spoof=1","https://poedb.tw/tw/%2e%2e","//poedb.tw/tw/Items","http://poedb.tw/tw/Items")) {
            check(Poedb.publicSlug(bad)==null,"invalid slug: "+bad);
        }
        Poedb.Page items=Poedb.parsePage(Jsoup.parse(
            "<title>Items - PoEDB</title><main class='page-content'><div class='itemList'>"
            +"<span class='disabled'>單手武器</span><a href='Items'>物品</a><a href='Claws'>爪</a></div></main>",
            Poedb.ROOT+"Items"));
        check(items.groups.get(0).links.size()==1 && items.groups.get(0).links.get(0).slug.equals("Claws"),"exclude current-page link only");
        check(items.entry.name.equals("物品"),"local directory title");
        Poedb.Page recipes=Poedb.parsePage(Jsoup.parse(
            "<title>獸獵聯盟 - PoEDB</title><main class='page-content'><ul class='nav-tabs'><li><a href='#獻祭獵譜'>獻祭獵譜 / 1</a></li></ul>"
            +"<div class='tab-pane' id='Legendary獸獵'><a href='Farric_Tiger_Alpha'>費爾羅猛虎幻獸</a></div>"
            +"<div class='tab-pane' id='獻祭獵譜'><table><tr><th>名字</th><th>Recipe</th></tr>"
            +"<tr><td>開啟巢窟</td><td><a href='Farric_Tiger_Alpha'><img src='tiger.webp'></a></td></tr></table></div></main>",
            Poedb.ROOT+"Bestiary_league"));
        check(recipes.sections.stream().filter(section->section.title.startsWith("獻祭獵譜"))
            .anyMatch(section->section.lines.stream().anyMatch(text->text.contains("費爾羅猛虎幻獸"))),"recover image-only recipe names");
        check(ChronicleSources.labyrinthDate(Instant.parse("2026-11-26T00:00:00Z")).equals(LocalDate.of(2026,11,26)),
            "lab exactly at reset");
        check(ChronicleSources.labyrinthDate(Instant.parse("2026-11-25T23:59:59Z")).equals(LocalDate.of(2026,11,25)),
            "lab one second before reset");
        check(ChronicleSources.labyrinthDate(Instant.parse("2026-12-31T20:00:00Z")).equals(LocalDate.of(2026,12,31)),
            "lab local New Year before reset");
        regex();
        System.out.println("PASS: Chronicle directory, recipe names, safe navigation, Lab reset and bilingual regex");
    }

    private static void regex() {
        Set<String> ids=new HashSet<>();
        for (MapRegex.Mod mod : MapRegex.MODS) check(ids.add(mod.id) && !mod.zh.isEmpty() && !mod.en.isEmpty(),"mod locale parity");
        check(MapRegex.build(Arrays.asList("物理棘刺"),Arrays.asList("無法被偷取","不能回復生命"))
            .equals("\"物理棘刺\" !\"無法被偷取|不能回復生命\""),"Chinese regex");
        String escaped=MapRegex.build(Arrays.asList("Damage (12-15)%"),Arrays.asList("Physical Thorns"));
        String positive=escaped.substring(1,escaped.indexOf('"',1));
        check(Pattern.compile(positive).matcher("Damage (12-15)%").matches(),"literal punctuation");
        check(!Pattern.compile(positive).matcher("Damage 12-15%").matches(),"no unintended metacharacter");
        check(MapRegex.build(Collections.emptyList(),Collections.emptyList()).isEmpty(),"empty selection");
        expectReject(Arrays.asList("Bad\"Quote"),Collections.emptyList());
        expectReject(Arrays.asList("a".repeat(249)),Collections.emptyList());
        expectReject(Arrays.asList("no recovery"),Arrays.asList("no recovery"));
    }

    private static void expectReject(List<String> include,List<String> exclude) {
        try {MapRegex.build(include,exclude);}
        catch (IllegalArgumentException expected) {return;}
        throw new AssertionError("invalid regex was accepted");
    }
}
