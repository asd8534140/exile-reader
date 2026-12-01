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

    /** One passive tree version (PoB 「Spec」, e.g. 「Lv 20」「最終」). */
    static final class Spec {
        final String title, treeVersion;
        final int classId, ascendClassId;
        final List<Integer> nodes=new ArrayList<>();
        /** Jewel sockets with a jewel: node id → jewel name (Spec/Sockets × Items). */
        final java.util.Map<Integer,String> jewels=new java.util.LinkedHashMap<>();
        /** Same sockets → the jewel's whole PoB item text (radius, Thread of Hope ring, Impossible Escape keystone…). */
        final java.util.Map<Integer,String> jewelText=new java.util.LinkedHashMap<>();
        final List<int[]> socketRaw=new ArrayList<>();   // {nodeId, itemId}
        /** Chosen mastery effects: mastery node id → effect id (PoB masteryEffects="{node,effect},…"). */
        final java.util.Map<Integer,Integer> masteries=new java.util.LinkedHashMap<>();
        /** Tattoos and runegrafts on nodes (PoB &lt;Overrides&gt;): their English name and mod lines, as PoB saved them. */
        final List<NodeOverride> overrides=new ArrayList<>();
        Spec(String title,String treeVersion,int classId,int ascendClassId) {
            this.title=title;this.treeVersion=treeVersion;this.classId=classId;this.ascendClassId=ascendClassId;
        }
    }

    /** A tattoo or runegraft that replaces a node (PoB PassiveSpec &lt;Override dn nodeId&gt; with its mod lines). */
    static final class NodeOverride {
        final int nodeId;
        final String name;
        final List<String> lines;
        NodeOverride(int nodeId,String name,List<String> lines) {this.nodeId=nodeId;this.name=name;this.lines=lines;}
        /** Runegrafts sit on mastery nodes and are named 「Runegraft of …」; every other override is a tattoo. */
        boolean runegraft() {return name.startsWith("Runegraft of");}
    }

    /** A named list (skill set / item set) of things. */
    static final class Named<T> {
        final String title;
        final List<T> list=new ArrayList<>();
        Named(String title) {this.title=title;}
    }

    static final class Build {
        String className="", ascendancy="", mainSkill="", notes="";
        int level, activeSpec, activeSkillSet, activeItemSet;
        final List<SkillGroup> skills=new ArrayList<>();   // active skill set
        final List<Item> items=new ArrayList<>();          // active item set
        final List<Spec> specs=new ArrayList<>();
        final List<Named<SkillGroup>> skillSets=new ArrayList<>();
        final List<Named<Item>> itemSets=new ArrayList<>();

        /** Prefer a unique matching title; numbered stage markers and parallel sets cover other author layouts. */
        int stageSet(int spec,List<? extends Named<?>> sets,int marked,int current) {
            String title=stageKey(specs.get(spec).title);
            int found=-1;
            for (int i=0;i<sets.size();i++) {
                if (!title.equals(stageKey(sets.get(i).title))) continue;
                if (found>=0) return current;
                found=i;
            }
            if (found>=0) return found;
            if (marked>=0) return marked;
            if (sets.size()==specs.size()) return spec;
            return current;
        }
    }

    private static String stageKey(String title) {
        return plainNotes(title).trim().replaceAll("\\s+"," ").toLowerCase(java.util.Locale.ROOT);
    }

    private static String setTitle(Element set,String fallback) {
        String title=plainNotes(set.attr("title")).trim();
        return title.isEmpty()?fallback:title;
    }

    /** PoB class ids (Tree Spec classId). */
    static final String[] CLASSES={"Scion","Marauder","Ranger","Witch","Duelist","Templar","Shadow"};

    /** Looks like a share code: long, only base64url characters. */
    static boolean looksLikeCode(String text) {
        String t=text.trim();
        return t.length()>=120 && t.matches("[A-Za-z0-9_\\-+/=]+");
    }

    /** The build XML with the tree / skill / item sets the player picked (0-based) made the active ones, so the calculator uses them. */
    static String withActive(String xml,int spec,int skillSet,int itemSet) {
        xml=setAttr(xml,"<Tree ","activeSpec",spec+1);
        xml=setAttr(xml,"<Skills ","activeSkillSet",skillSet+1);
        return setAttr(xml,"<Items ","activeItemSet",itemSet+1);
    }

    private static String setAttr(String xml,String tag,String attr,int value) {
        int t=xml.indexOf(tag);
        if (t<0) return xml;
        int end=xml.indexOf('>',t);
        if (end<0) return xml;
        String head=xml.substring(t,end);
        java.util.regex.Matcher m=java.util.regex.Pattern.compile("\\b"+attr+"=\"[^\"]*\"").matcher(head);
        String changed=m.find()?m.replaceFirst(attr+"=\""+value+"\""):head+" "+attr+"=\""+value+"\"";
        return xml.substring(0,t)+changed+xml.substring(end);
    }

    static String xml(String code) throws java.io.IOException {
        String t=code.trim().replace('+','-').replace('/','_').replace("=","");
        byte[] packed;
        try {packed=java.util.Base64.getUrlDecoder().decode(t);}
        catch (IllegalArgumentException bad) {throw new java.io.IOException("不是有效的 PoB 分享碼（請確認有完整複製）");}
        // PoB itself writes zlib; some sites hand out raw deflate or gzip. Try all three.
        for (int kind=0;kind<3;kind++) {
            try {
                String xml=kind==2?gunzip(packed):inflate(packed,kind==1);
                if (xml.contains("<PathOfBuilding") || xml.contains("<Build")) return xml;
            } catch (java.io.IOException | java.util.zip.DataFormatException ignored) {}
        }
        throw new java.io.IOException("讀不出這段分享碼：PoB 分享碼通常以 eN 開頭，請確認有完整複製，或改貼分享連結（pobb.in、poe.ninja…）");
    }

    private static String inflate(byte[] packed,boolean raw) throws java.io.IOException,java.util.zip.DataFormatException {
        java.util.zip.Inflater inflater=new java.util.zip.Inflater(raw);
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
        } finally {inflater.end();}
        return out.toString("UTF-8");
    }

    private static String gunzip(byte[] packed) throws java.io.IOException {
        try (java.util.zip.GZIPInputStream in=new java.util.zip.GZIPInputStream(new java.io.ByteArrayInputStream(packed))) {
            java.io.ByteArrayOutputStream out=new java.io.ByteArrayOutputStream();
            byte[] buf=new byte[8192];
            for (int n;(n=in.read(buf))!=-1;) {out.write(buf,0,n);if (out.size()>8*1024*1024) throw new java.io.IOException("分享碼內容太大");}
            return out.toString("UTF-8");
        }
    }

    static Build parse(String code) throws java.io.IOException {return parseXml(xml(code));}

    static Build parseXml(String xml) throws java.io.IOException {
        Document doc=Jsoup.parse(xml,"",Parser.xmlParser());
        Build build=new Build();
        Element b=doc.selectFirst("Build");
        if (b==null) throw new java.io.IOException("分享碼裡沒有 Build 資料");
        build.className=b.attr("className");
        build.ascendancy=b.attr("ascendClassName");
        build.level=toInt(b.attr("level"));
        int main=toInt(b.attr("mainSocketGroup"))-1;
        // passive tree versions
        Element tree=doc.selectFirst("Tree");
        if (tree!=null) {
            int i=0;
            for (Element spec:tree.select("Spec")) {
                i++;
                Spec parsed=new Spec(setTitle(spec,"天賦樹 "+i),spec.attr("treeVersion"),toInt(spec.attr("classId")),toInt(spec.attr("ascendClassId")));
                for (String id:spec.attr("nodes").split(",")) if (!id.trim().isEmpty()) parsed.nodes.add(toInt(id));
                for (Element socket:spec.select("Sockets > Socket")) {int item=toInt(socket.attr("itemId")); if (item>0) parsed.socketRaw.add(new int[]{toInt(socket.attr("nodeId")),item});}
                java.util.regex.Matcher pick=java.util.regex.Pattern.compile("\\{(\\d+),(\\d+)\\}").matcher(spec.attr("masteryEffects"));
                while (pick.find()) parsed.masteries.put(toInt(pick.group(1)),toInt(pick.group(2)));
                for (Element override:spec.select("Overrides > Override")) {
                    String name=override.attr("dn").trim();
                    if (name.isEmpty() || override.attr("nodeId").isEmpty()) continue;   // PoB drops these too
                    List<String> lines=new ArrayList<>();
                    for (String line:override.wholeText().split("\\r?\\n")) if (!line.trim().isEmpty()) lines.add(line.trim());
                    parsed.overrides.add(new NodeOverride(toInt(override.attr("nodeId")),name,lines));
                }
                build.specs.add(parsed);
            }
            build.activeSpec=Math.max(0,Math.min(build.specs.size()-1,toInt(tree.attr("activeSpec"))-1));
        }
        // skill sets (new format) or skills directly under <Skills> (old format)
        Element skills=doc.selectFirst("Skills");
        if (skills!=null) {
            List<Element> sets=skills.select("SkillSet");
            if (sets.isEmpty()) {
                Named<SkillGroup> only=new Named<>("技能");
                for (Element skill:skills.select("Skill")) addGroup(only.list,skill);
                build.skillSets.add(only);
            } else {
                int i=0;
                for (Element set:sets) {
                    i++;
                    Named<SkillGroup> named=new Named<>(setTitle(set,"技能組 "+i));
                    for (Element skill:set.select("Skill")) addGroup(named.list,skill);
                    build.skillSets.add(named);
                }
            }
            build.activeSkillSet=Math.max(0,Math.min(build.skillSets.size()-1,toInt(skills.attr("activeSkillSet"))-1));
        }
        if (!build.skillSets.isEmpty()) {
            List<SkillGroup> active=build.skillSets.get(build.activeSkillSet).list;
            build.skills.addAll(active);
            if (main>=0 && main<active.size()) {
                for (Gem gem:active.get(main).gems) if (!gem.support) {build.mainSkill=gem.name;break;}
            }
        }
        // item sets: <Slot name itemId> → <Item id>
        java.util.Map<String,Element> byId=new java.util.HashMap<>();
        for (Element item:doc.select("Items Item")) byId.put(item.attr("id"),item);
        for (Spec spec:build.specs) for (int[] socket:spec.socketRaw) {
            Element jewel=byId.get(String.valueOf(socket[1]));
            if (jewel==null) continue;
            try {
                Item parsed=item("",jewel.wholeText());
                if (parsed!=null && parsed.name!=null && !parsed.name.isEmpty()) {spec.jewels.put(socket[0],parsed.name);spec.jewelText.put(socket[0],jewel.wholeText());}
            } catch (RuntimeException ignored) {}
        }
        Element items=doc.selectFirst("Items");
        if (items!=null) {
            List<Element> sets=items.select("ItemSet");
            if (sets.isEmpty()) {
                Named<Item> only=new Named<>("裝備");
                addItems(only.list,items.select("Items > Slot"),byId);
                build.itemSets.add(only);
            } else {
                int i=0;
                for (Element set:sets) {
                    i++;
                    Named<Item> named=new Named<>(setTitle(set,"裝備組 "+i));
                    addItems(named.list,set.select("Slot"),byId);
                    build.itemSets.add(named);
                }
            }
            build.activeItemSet=Math.max(0,Math.min(build.itemSets.size()-1,toInt(items.attr("activeItemSet"))-1));
            if (!build.itemSets.isEmpty()) build.items.addAll(build.itemSets.get(build.activeItemSet).list);
        }
        Element notes=doc.selectFirst("Notes");
        if (notes!=null) build.notes=notes.wholeText().trim();
        return build;
    }

    private static void addGroup(List<SkillGroup> out,Element skill) {
        SkillGroup group=new SkillGroup(skill.attr("slot").isEmpty()?skill.attr("label"):skill.attr("slot"),!"false".equals(skill.attr("enabled")));
        for (Element gem:skill.select("Gem")) {
            String name=gem.attr("nameSpec").isEmpty()?gem.attr("skillId"):gem.attr("nameSpec");
            if (name.isEmpty()) continue;
            boolean support=gem.attr("gemId").contains("Support") || gem.attr("skillId").startsWith("Support");
            group.gems.add(new Gem(name,toInt(gem.attr("level")),toInt(gem.attr("quality")),support));
        }
        if (!group.gems.isEmpty()) out.add(group);
    }

    private static void addItems(List<Item> out,List<Element> slots,java.util.Map<String,Element> byId) {
        java.util.Set<String> seen=new java.util.HashSet<>();
        for (Element slot:slots) {
            String id=slot.attr("itemId");
            Element item=byId.get(id);
            if (item==null || id.equals("0") || !seen.add(id) || slot.attr("name").contains("Swap")) continue;
            Item parsed=item(slot.attr("name"),item.wholeText());
            if (parsed!=null) out.add(parsed);
        }
    }

    // ---------------------------------------------------------------- notes colour codes

    /** One run of note text in one colour (ARGB; 0 = default colour). */
    static final class Run {
        final int color;
        final String text;
        Run(int color,String text) {this.color=color;this.text=text;}
    }

    /** PoB ^0–^9 colours (Lua's colorCodes table). */
    static final int[] DIGIT_COLORS={0xFF000000,0xFFFF0000,0xFF00FF00,0xFF0000FF,0xFFFFFF00,0xFFFF00FF,0xFF00FFFF,0xFFFFFFFF,0xFFB3B3B3,0xFF808080};

    /** Splits PoB notes into coloured runs: ^xRRGGBB and ^0–^9 change colour; codes are removed. */
    static List<Run> noteRuns(String notes) {
        List<Run> out=new ArrayList<>();
        java.util.regex.Matcher m=java.util.regex.Pattern.compile("\\^(x[0-9A-Fa-f]{6}|[0-9])").matcher(notes);
        int color=0, at=0;
        while (m.find()) {
            if (m.start()>at) out.add(new Run(color,notes.substring(at,m.start())));
            String code=m.group(1);
            color=code.startsWith("x")?0xFF000000|Integer.parseInt(code.substring(1),16):DIGIT_COLORS[code.charAt(0)-'0'];
            at=m.end();
        }
        if (at<notes.length()) out.add(new Run(color,notes.substring(at)));
        return out;
    }

    /** Plain note text without colour codes. */
    static String plainNotes(String notes) {return notes.replaceAll("\\^(x[0-9A-Fa-f]{6}|[0-9])","");}

    /** base64url(zlib(xml)) — the inverse of {@link #xml}, used by the tests. */
    static String encode(String xml) {
        java.util.zip.Deflater deflater=new java.util.zip.Deflater(9);
        deflater.setInput(xml.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        deflater.finish();
        java.io.ByteArrayOutputStream out=new java.io.ByteArrayOutputStream();
        byte[] buf=new byte[8192];
        while (!deflater.finished()) out.write(buf,0,deflater.deflate(buf));
        deflater.end();
        return java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(out.toByteArray());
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
