package tw.poepocket.reader;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Cluster jewel enchants (itemdb/cluster-enchants.tsv, from PoB + ExileAppraiser Chinese text) and the
 * "smart" search: size words + any part of the enchant ("中型 召喚", "大星團 冰冷", "小 火抗").
 */
final class ClusterEnchants {
    static final String PREFIX = "clusterenchant:";
    private static volatile ClusterEnchants loaded;

    static final class Notable {
        final String zh, en;
        final int weight, level, sortOrder;
        Notable(String zh,String en,int weight,int level,int sortOrder) {
            this.zh=zh;this.en=en;this.weight=weight;this.level=level;this.sortOrder=sortOrder;
        }
    }

    /** One rollable mod on this enchant (notables included) with its weight on the jewel. */
    static final class Mod {
        final boolean prefix;
        final String group, en, zh;
        final int weight, level;
        final String[] tags;
        Mod(String[] f) {
            prefix=f[2].equals("Prefix");group=f[3];en=f[4];zh=f[5];
            weight=Integer.parseInt(f[6]);level=Integer.parseInt(f[7]);
            tags=f.length>8 && !f[8].isEmpty()?f[8].split(","):new String[0];
        }
        boolean notable() {return en.startsWith("1 Added Passive Skill is ");}
        /** Without "附加的小天賦給予：" etc. */
        String shortZh() {return zh.replaceFirst("^附加的小(?:型)?天賦(?:也)?給予：","");}
    }

    static final class Enchant {
        final String size, tag, en, zh, passives;
        final List<Notable> notables=new ArrayList<>();
        final List<Mod> mods=new ArrayList<>();
        int prefixTotal, suffixTotal;

        /** Share of the prefix (or suffix) pool, in percent. */
        float share(Mod m) {
            int pool=m.prefix?prefixTotal:suffixTotal;
            return pool<=0?0:m.weight*100f/pool;
        }

        Mod mod(Notable n) {
            for (Mod m:mods) if (m.en.equals("1 Added Passive Skill is "+n.en)) return m;
            return null;
        }
        private String folded;
        Enchant(String[] f) {
            size=f[0];tag=f[1];en=f[2];zh=f[3];passives=f[4];
            if (f.length>5 && !f[5].isEmpty()) for (String part:f[5].split(";")) {
                String[] n=part.split("\\|");
                if (n.length>=4) notables.add(new Notable(n[0],n[1],Integer.parseInt(n[2]),Integer.parseInt(n[3]),
                    n.length>4?Integer.parseInt(n[4]):0));
            }
        }
        String sizeName() {return size.equals("Large")?"巨型星團":size.equals("Medium")?"中型星團":"小型星團";}
        /** The bonus without "附加的小型天賦給予：", e.g. "召喚物增加 12% 最大生命". */
        String bonus() {return zh.replaceFirst("^附加的小型天賦給予：","");}
        String slug() {return PREFIX+size+":"+tag;}
        String text() {
            if (folded==null) folded=trad(Poedb.norm(bonus()+en));
            return folded;
        }
        Poedb.Entry entry(String keywords) {
            return Poedb.Entry.topic(slug(),sizeName()+" · "+bonus(),"星團附魔 · "+notables.size()+" 種大天賦",keywords);
        }
    }

    final List<Enchant> all=new ArrayList<>();
    /** English notable → {PoEDB 中文名 (passive name in game), effect lines joined by " / "}. */
    private final java.util.Map<String,String[]> effects=new java.util.HashMap<>();

    ClusterEnchants(InputStream in) throws IOException {this(in,null);}

    ClusterEnchants(InputStream in,InputStream notables) throws IOException {this(in,notables,null);}

    /**
     * @param notables itemdb/cluster-notables.tsv (may be null)
     * @param mods itemdb/cluster-mods.tsv (may be null)
     */
    ClusterEnchants(InputStream in,InputStream notables,InputStream mods) throws IOException {
        try (BufferedReader reader=new BufferedReader(new InputStreamReader(in,StandardCharsets.UTF_8))) {
            for (String line;(line=reader.readLine())!=null;) {
                String[] f=line.split("\t",-1);
                if (f.length>=5) all.add(new Enchant(f));
            }
        }
        if (notables!=null) try (BufferedReader reader=new BufferedReader(new InputStreamReader(notables,StandardCharsets.UTF_8))) {
            for (String line;(line=reader.readLine())!=null;) {
                String[] f=line.split("\t",-1);
                if (f.length>=3) effects.put(f[0],new String[]{f[1],f[2]});
            }
        }
        if (mods!=null) try (BufferedReader reader=new BufferedReader(new InputStreamReader(mods,StandardCharsets.UTF_8))) {
            java.util.Map<String,Enchant> byKey=new java.util.HashMap<>();
            for (Enchant e:all) byKey.put(e.size+"\t"+e.tag,e);
            for (String line;(line=reader.readLine())!=null;) {
                String[] f=line.split("\t",-1);
                if (f.length<8) continue;
                Enchant e=byKey.get(f[0]+"\t"+f[1]);
                if (e==null) continue;
                try {
                    Mod m=new Mod(f);
                    e.mods.add(m);
                    if (m.prefix) e.prefixTotal+=m.weight; else e.suffixTotal+=m.weight;
                } catch (NumberFormatException ignored) {}
            }
        }
    }

    /** PoEDB passive name (may differ from the mod text name), or null. */
    String passiveName(Notable n) {String[] e=effects.get(n.en);return e==null?null:e[0];}

    /** Effect lines ("增加 15% 召喚物所造成的傷害 / …"), or null. */
    String effect(Notable n) {String[] e=effects.get(n.en);return e==null?null:e[1];}

    static void install(ClusterEnchants table) {loaded=table;}
    static ClusterEnchants get() {return loaded;}

    Enchant bySlug(String slug) {
        for (Enchant e:all) if (e.slug().equals(slug)) return e;
        return null;
    }

    private static final String[][] SIZES={
        {"Large","巨型|大型|大星團|大星团|大星|large|巨"},
        {"Medium","中型|中星團|中星团|中星|medium"},
        {"Small","小型|小星團|小星团|小星|small"},
    };

    /** value = Poedb.norm(query). Empty when the query is not about cluster jewels. */
    List<Enchant> find(String value) {
        value=trad(value);
        String size=null, rest=value;
        for (String[] s:SIZES) if (value.matches(".*(?:"+s[1]+").*")) {size=s[0];rest=rest.replaceAll(s[1],"");break;}
        boolean cluster=value.matches(".*(?:星團|星团|cluster).*");
        rest=rest.replaceAll("星團珠寶|星团珠宝|星團|星团|珠寶|珠宝|cluster|jewel|附魔|[/／、,，]","");
        if ((size==null && !cluster) || rest.isEmpty()) return Collections.emptyList();
        // Size word alone ("大") is too common: without 星團 the rest must be at least two characters.
        if (!cluster && rest.codePointCount(0,rest.length())<2) return Collections.emptyList();
        List<Enchant> found=new ArrayList<>();
        List<Integer> scores=new ArrayList<>();
        for (Enchant e:all) {
            if (size!=null && !e.size.equals(size)) continue;
            String text=e.text();
            int score;
            if (text.contains(rest)) score=3;
            else if (allChars(rest,text)) score=2;
            else continue;
            if (e.en.contains("while")||e.en.contains("Herald")) score--; // conditional variants after the plain one
            int at=0;
            while (at<found.size() && scores.get(at)>=score) at++;
            found.add(at,e);scores.add(at,score);
        }
        return found;
    }

    private static final String SIMPLE="唤团图腾闪电击护环诅术伤续围导药剂时间双发态异灵敌兽动风减灾击毁冻结烧火焰抗暴击率护盾魔力范围投射物烙链缘损坏乐骑宝";
    private static final String TRAD  ="喚團圖騰閃電擊護環詛術傷續圍導藥劑時間雙發態異靈敵獸動風減災擊毀凍結燒火焰抗暴擊率護盾魔力範圍投射物烙鏈緣損壞樂騎寶";

    /** Simplified → traditional for the characters used in enchant text (both sides of a comparison). */
    static String trad(String text) {
        StringBuilder out=new StringBuilder(text.length());
        for (int i=0;i<text.length();i++) {
            char c=text.charAt(i);
            int at=SIMPLE.indexOf(c);
            out.append(at>=0?TRAD.charAt(at):c);
        }
        return out.toString();
    }

    private static boolean allChars(String wanted,String text) {
        for (int i=0;i<wanted.length();) {
            int c=wanted.codePointAt(i);
            i+=Character.charCount(c);
            if (Character.isDigit(c) || c=='%' || c=='+') continue;
            if (text.indexOf(c)<0) return false;
        }
        return true;
    }
}
