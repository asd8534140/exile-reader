package tw.poepocket.reader;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.parser.Parser;
import java.util.ArrayList;
import java.util.List;

/**
 * Path of Building share code (base64url of zlib-compressed build XML) → class, level, skill
 * groups and equipped items. Offline only: no DPS (that needs PoB's own calculator, see POB-PLAN.md).
 */
final class PobCode {
    private PobCode() {}

    static final class Gem {
        final String name;
        final int level, quality;
        final boolean support;
        Gem(String name,int level,int quality,boolean support) {this.name=name;this.level=level;this.quality=quality;this.support=support;}
    }

    static final class SkillGroup {
        final String slot;
        final boolean enabled;
        final List<Gem> gems=new ArrayList<>();
        SkillGroup(String slot,boolean enabled) {this.slot=slot;this.enabled=enabled;}
    }

    static final class Item {
        final String slot, rarity, name, base;
        final List<String> lines=new ArrayList<>();
        Item(String slot,String rarity,String name,String base) {this.slot=slot;this.rarity=rarity;this.name=name;this.base=base;}
    }

    static final class Build {
        String className="", ascendancy="", mainSkill="";
        int level;
        final List<SkillGroup> skills=new ArrayList<>();
        final List<Item> items=new ArrayList<>();
    }

    /** Looks like a share code: long, only base64url characters. */
    static boolean looksLikeCode(String text) {
        String t=text.trim();
        return t.length()>=120 && t.matches("[A-Za-z0-9_\\-+/=]+");
    }

    static String xml(String code) throws java.io.IOException {
        String t=code.trim().replace('+','-').replace('/','_').replace("=","");
        byte[] packed;
        try {packed=java.util.Base64.getUrlDecoder().decode(t);}
        catch (IllegalArgumentException bad) {throw new java.io.IOException("不是有效的 PoB 分享碼");}
        java.util.zip.Inflater inflater=new java.util.zip.Inflater();
        inflater.setInput(packed);
        java.io.ByteArrayOutputStream out=new java.io.ByteArrayOutputStream();
        byte[] buf=new byte[8192];
        try {
            while (!inflater.finished()) {
                int n=inflater.inflate(buf);
                if (n==0 && (inflater.needsInput() || inflater.needsDictionary())) break;
                out.write(buf,0,n);
                if (out.size()>8*1024*1024) throw new java.io.IOException("分享碼內容太大");
            }
        } catch (java.util.zip.DataFormatException bad) {throw new java.io.IOException("不是有效的 PoB 分享碼");}
        finally {inflater.end();}
        return out.toString("UTF-8");
    }

    static Build parse(String code) throws java.io.IOException {
        Document doc=Jsoup.parse(xml(code),"",Parser.xmlParser());
        Build build=new Build();
        Element b=doc.selectFirst("Build");
        if (b==null) throw new java.io.IOException("分享碼裡沒有 Build 資料");
        build.className=b.attr("className");
        build.ascendancy=b.attr("ascendClassName");
        try {build.level=Integer.parseInt(b.attr("level"));} catch (NumberFormatException ignored) {}
        int main=-1;
        try {main=Integer.parseInt(b.attr("mainSocketGroup"))-1;} catch (NumberFormatException ignored) {}
        List<Element> groups=doc.select("Skills Skill");
        for (Element skill:groups) {
            SkillGroup group=new SkillGroup(skill.attr("slot"),!"false".equals(skill.attr("enabled")));
            for (Element gem:skill.select("Gem")) {
                String name=gem.attr("nameSpec").isEmpty()?gem.attr("skillId"):gem.attr("nameSpec");
                if (name.isEmpty()) continue;
                boolean support=gem.attr("gemId").contains("Support") || gem.attr("skillId").startsWith("Support");
                group.gems.add(new Gem(name,toInt(gem.attr("level")),toInt(gem.attr("quality")),support));
            }
            if (!group.gems.isEmpty()) build.skills.add(group);
        }
        if (main>=0 && main<groups.size()) {
            for (Element gem:groups.get(main).select("Gem")) {
                String name=gem.attr("nameSpec");
                if (!name.isEmpty() && !gem.attr("skillId").startsWith("Support") && !gem.attr("gemId").contains("Support")) {build.mainSkill=name;break;}
            }
        }
        // equipped items: <Slot name="Helmet" itemId="3"/> → <Item id="3">text</Item>
        java.util.Map<String,Element> byId=new java.util.HashMap<>();
        for (Element item:doc.select("Items Item")) byId.put(item.attr("id"),item);
        java.util.Set<String> seen=new java.util.HashSet<>();
        Element set=doc.selectFirst("Items ItemSet");
        List<Element> slots=set!=null?set.select("Slot"):doc.select("Items > Slot");
        for (Element slot:slots) {
            String id=slot.attr("itemId");
            Element item=byId.get(id);
            if (item==null || id.equals("0") || !seen.add(id) || slot.attr("name").contains("Swap")) continue;
            Item parsed=item(slot.attr("name"),item.wholeText());
            if (parsed!=null) build.items.add(parsed);
        }
        return build;
    }

    /** PoB item text: "Rarity: UNIQUE\nName\nBase\n…". */
    static Item item(String slot,String text) {
        List<String> lines=new ArrayList<>();
        for (String line:text.split("\n")) if (!line.trim().isEmpty()) lines.add(line.trim());
        if (lines.isEmpty() || !lines.get(0).startsWith("Rarity:")) return null;
        String rarity=lines.get(0).substring(7).trim();
        boolean two=rarity.equalsIgnoreCase("UNIQUE") || rarity.equalsIgnoreCase("RARE") || rarity.equalsIgnoreCase("RELIC");
        String name=lines.size()>1?lines.get(1):"";
        String base=two && lines.size()>2?lines.get(2):name;
        Item item=new Item(slot,rarity,name,base);
        for (int i=two?3:2;i<lines.size();i++) {
            String line=lines.get(i).replaceAll("\\{[^}]*\\}","").trim();
            if (line.isEmpty() || line.matches("^(Unique ID|Item Level|LevelReq|Implicits|Quality|Sockets|Selected Variant|Has Variant|Variant|Prefix|Suffix|League|Shaper Item|Elder Item|Crafted|Radius|Limited to|Requires|Catalyst|CatalystQuality|Talisman Tier|Evasion|Armour|Energy Shield|Ward|ArmourBasePercentile|EvasionBasePercentile|EnergyShieldBasePercentile|WardBasePercentile)\\b.*")) continue;
            item.lines.add(line);
        }
        return item;
    }

    private static int toInt(String text) {try {return Integer.parseInt(text.trim());} catch (Exception bad) {return 0;}}
}
