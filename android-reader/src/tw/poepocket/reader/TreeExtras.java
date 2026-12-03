package tw.poepocket.reader;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * 天賦樹下方的專精／紋身／符文嫁接清單（GPT #7246914655、#7248708811-4）：
 * 專精用機體的 masteryEffects（節點→效果 id），效果文字來自 pinned PoB 3_30 的 tree.lua（assets/itemdb/mastery-effects.tsv）；
 * 紋身與符文嫁接用機體 &lt;Overrides&gt; 裡 PoB 自己存的名稱與詞綴行。
 * 一律先列英文原文；繁中只從匯入、可追溯的語言包逐字對照（{@link PobZhPack}），對不到就標「繁中未收錄」，不翻譯、不按順序硬配。純函式。
 */
final class TreeExtras {
    /** One mastery effect from the pinned tree. */
    static final class Effect {
        final String mastery;
        final List<String> lines;
        Effect(String mastery,List<String> lines) {this.mastery=mastery;this.lines=lines;}
    }

    static final class Row {
        final String kind;            // 專精 / 紋身 / 符文嫁接
        final int nodeId, effectId;   // effectId 0 for tattoos / runegrafts
        final String title, titleZh;  // English title; Chinese or null
        final List<String> lines, linesZh;   // English lines; Chinese per line or null
        Row(String kind,int nodeId,int effectId,String title,String titleZh,List<String> lines,List<String> linesZh) {
            this.kind=kind;this.nodeId=nodeId;this.effectId=effectId;this.title=title;this.titleZh=titleZh;this.lines=lines;this.linesZh=linesZh;
        }
        /** Every line (and the title) has a Chinese form from the pack. */
        boolean translated() {
            if (titleZh==null) return false;
            for (String z:linesZh) if (z==null) return false;
            return true;
        }
    }

    private TreeExtras() {}

    /** assets/itemdb/mastery-effects.tsv: effect id, mastery name, stat lines… ('#' lines are comments). */
    static Map<Integer,Effect> loadEffects(InputStream in) throws IOException {
        Map<Integer,Effect> out=new HashMap<>();
        try (BufferedReader r=new BufferedReader(new InputStreamReader(in,StandardCharsets.UTF_8))) {
            for (String line;(line=r.readLine())!=null;) {
                if (line.isEmpty() || line.startsWith("#")) continue;
                String[] c=line.split("\t");
                if (c.length<2) continue;
                try {out.put(Integer.parseInt(c[0]),new Effect(c[1],new ArrayList<>(Arrays.asList(c).subList(2,c.length))));}
                catch (NumberFormatException bad) {/* skip */}
            }
        }
        return out;
    }

    /**
     * Masteries first (in the build's order), then tattoos, then runegrafts.
     * @param zh exact English → Chinese from an imported pack, null for none
     */
    static List<Row> rows(PobCode.Spec spec,Map<Integer,Effect> effects,Function<String,String> zh) {
        List<Row> out=new ArrayList<>();
        for (Map.Entry<Integer,Integer> m:spec.masteries.entrySet()) {
            Effect e=effects.get(m.getValue());
            if (e==null) {   // an effect the pinned tree does not have (another tree version): say so, do not guess
                out.add(new Row("專精",m.getKey(),m.getValue(),"未知的專精效果 #"+m.getValue(),null,new ArrayList<>(),new ArrayList<>()));
                continue;
            }
            out.add(new Row("專精",m.getKey(),m.getValue(),e.mastery,look(zh,e.mastery),e.lines,translate(zh,e.lines)));
        }
        for (boolean runegraft:new boolean[]{false,true}) for (PobCode.NodeOverride o:spec.overrides) {
            if (o.runegraft()!=runegraft) continue;
            out.add(new Row(runegraft?"符文嫁接":"紋身",o.nodeId,0,o.name,look(zh,o.name),o.lines,translate(zh,o.lines)));
        }
        return out;
    }

    private static List<String> translate(Function<String,String> zh,List<String> lines) {
        List<String> out=new ArrayList<>();
        for (String l:lines) out.add(look(zh,l));
        return out;
    }

    private static String look(Function<String,String> zh,String english) {
        if (zh==null || english==null) return null;
        String z=zh.apply(english);
        return z==null || z.trim().isEmpty()?null:z;
    }

    /** assets/itemdb/mastery-zh.tsv：英文\t繁中（'#' 開頭是註解）。 */
    static Map<String,String> loadZh(InputStream in) throws IOException {
        Map<String,String> out=new HashMap<>();
        try (BufferedReader r=new BufferedReader(new InputStreamReader(in,StandardCharsets.UTF_8))) {
            for (String line;(line=r.readLine())!=null;) {
                if (line.isEmpty() || line.startsWith("#")) continue;
                int tab=line.indexOf('\t');
                if (tab>0 && tab<line.length()-1) out.put(line.substring(0,tab).trim(),line.substring(tab+1).trim());
            }
        }
        return out;
    }

    /** 「專精 3 · 紋身 1 · 符文嫁接 1」, empty when there is none. */
    static String summary(List<Row> rows) {
        int[] n=new int[3];
        for (Row r:rows) n[r.kind.equals("專精")?0:r.kind.equals("紋身")?1:2]++;
        StringBuilder b=new StringBuilder();
        String[] names={"專精","紋身","符文嫁接"};
        for (int i=0;i<3;i++) if (n[i]>0) b.append(b.length()==0?"":" · ").append(names[i]).append(' ').append(n[i]);
        return b.toString();
    }
}
