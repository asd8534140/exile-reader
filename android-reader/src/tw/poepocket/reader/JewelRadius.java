package tw.poepocket.reader;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 珠寶作用範圍，照 Path of Building（pinned 5606cc64）的規則：Modules/Data.lua jewelRadii（樹版本 3.16 起用 3_16 表，座標是 PoB 樹座標，
 * 不是遊戲內數字）；Classes/Item.lua 讀「Radius: X」那一行，Variable（希望之線）從「Only affects Passives in X Ring」決定是哪一圈；
 * PassiveTreeView.lua：不可能的逃脫以指定的關鍵天賦為中心。沒有 Radius 行（一般珠寶、深淵珠寶、星團珠寶）＝沒有範圍，不畫圈。
 */
final class JewelRadius {
    final String label;          // Small / Medium / Large / Very Large / Massive, or "X Ring" for a variable radius
    final int inner, outer;      // PoB tree units
    final String keystone;       // Impossible Escape: the ring is centred on this keystone (English name), else null

    private JewelRadius(String label,int inner,int outer,String keystone) {this.label=label;this.inner=inner;this.outer=outer;this.keystone=keystone;}

    private static final String[] LABELS={"Small","Medium","Large","Very Large","Massive"};
    private static final int[] OUTER_316={960,1440,1800,2400,2880}, OUTER_315={800,1200,1500,1500,1500};
    private static final int[][] RING_316={{960,1320},{1320,1680},{1680,2040},{2040,2400},{2400,2880}};
    private static final int[][] RING_315={{850,1100},{1150,1400},{1450,1700},{1750,2000},{1750,2000}};
    private static final Pattern RADIUS=Pattern.compile("(?m)^\\s*Radius:\\s*([A-Za-z ]+?)\\s*$");
    private static final Pattern RING=Pattern.compile("(?i)Only affects Passives in (Small|Medium|Large|Very Large|Massive) Ring");
    private static final Pattern ESCAPE=Pattern.compile("(?i)Passives in Radius of (.+?) can be Allocated");

    /** The jewel's radius from its PoB item text, or null when it has none. {@code treeVersion} like "3_30" (empty = current). */
    static JewelRadius of(String itemText,String treeVersion) {
        if (itemText==null) return null;
        Matcher m=RADIUS.matcher(itemText);
        if (!m.find()) return null;
        String label=m.group(1).trim();
        boolean old=old(treeVersion);
        if (label.equalsIgnoreCase("Variable")) {
            Matcher ring=RING.matcher(itemText);
            if (!ring.find()) return null;   // the ring is chosen by a mod; without it PoB has no radius either
            int i=index(ring.group(1));
            int[] r=(old?RING_315:RING_316)[i];
            return new JewelRadius(LABELS[i]+" Ring",r[0],r[1],null);
        }
        int i=index(label);
        if (i<0 || old && i>=3) return null;   // 3.15 and older trees had only small / medium / large
        Matcher escape=ESCAPE.matcher(itemText);
        return new JewelRadius(LABELS[i],0,(old?OUTER_315:OUTER_316)[i],escape.find()?escape.group(1).trim():null);
    }

    private static int index(String label) {
        for (int i=0;i<LABELS.length;i++) if (LABELS[i].equalsIgnoreCase(label.trim())) return i;
        return -1;
    }

    private static boolean old(String version) {
        Matcher m=Pattern.compile("(\\d+)_(\\d+)").matcher(version==null?"":version);
        return m.find() && Integer.parseInt(m.group(1))<=3 && Integer.parseInt(m.group(2))<=15;
    }

    /** 「範圍：大（半徑 1800）」／「範圍：中環（1320–1680）」／「…以「Keystone」為中心」. */
    String describe() {
        String zh=label.replace(" Ring","").replace("Very Large","特大").replace("Massive","巨大").replace("Large","大").replace("Medium","中").replace("Small","小");
        String text=inner>0?"範圍："+zh+"環（"+inner+"–"+outer+"）":"範圍："+zh+"（半徑 "+outer+"）";
        return keystone==null?text:text+"，以「"+keystone+"」為中心";
    }
}
