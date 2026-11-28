package tw.poepocket.reader;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 查價核心認不出物品（item.unknown／parse_error）時，不要停在錯誤：依文字裡的基底列出「這個基底上的傳奇」與稀有度，
 * 讓玩家點一個改好的版本重查。只改名稱／稀有度兩行，其餘原文（詞綴、穢生、未鑑定、物品等級）照留；不猜、不自動選。
 */
final class PriceFix {
    static final class Choice {
        final String label, text, note;
        Choice(String label,String text,String note) {this.label=label;this.text=text;this.note=note;}
    }

    private PriceFix() {}

    static List<Choice> choices(String text,TradeFinder.Items items) {
        List<Choice> out=new ArrayList<>();
        String[] lines=text.split("\n",-1);
        int rarity=-1;
        for (int i=0;i<lines.length;i++) if (lines[i].matches("\\s*(稀有度|Rarity)\\s*[:：].*")) {rarity=i;break;}
        if (rarity<0 || rarity+1>=lines.length) return out;
        boolean english=lines[rarity].trim().startsWith("Rarity");
        String kind=lines[rarity].replaceFirst("^.*?[:：]\\s*","").trim();
        int nameAt=rarity+1;
        int baseAt=nameAt+1<lines.length && !lines[nameAt+1].trim().startsWith("--")?nameAt+1:-1;
        String name=lines[nameAt].trim();
        String base=baseAt>0?lines[baseAt].trim():name;   // unidentified: the only heading line is the base
        String prefix="";
        java.util.regex.Matcher foul=java.util.regex.Pattern.compile("^((?i:foulborn)|穢生)\\s+(.+)$").matcher(name);
        if (foul.matches()) {prefix=english?"Foulborn ":"穢生 ";name=foul.group(2).trim();}
        if (items!=null && !base.isEmpty()) {
            String want=base.toLowerCase(Locale.ROOT);
            List<TradeFinder.Item> onBase=new ArrayList<>();
            for (TradeFinder.Item item:items.byRef.values())
                if (want.equals(item.baseName.toLowerCase(Locale.ROOT)) || want.equals(item.baseRef.toLowerCase(Locale.ROOT))) onBase.add(item);
            for (TradeFinder.Item item:onBase) {
                if (out.size()>=12) break;
                String shown=english?item.ref:item.name;
                if (shown.equals(name) && (kind.equals("傳奇") || kind.equalsIgnoreCase("Unique"))) continue;
                List<String> fixed=new ArrayList<>(java.util.Arrays.asList(lines));
                fixed.set(rarity,english?"Rarity: Unique":"稀有度: 傳奇");
                if (baseAt>0) fixed.set(nameAt,prefix+shown);
                else fixed.add(nameAt,prefix+shown);
                out.add(new Choice("當「"+(prefix.isEmpty()?"":"穢生 ")+item.name+"」查",String.join("\n",fixed),"名稱手動選「"+item.name+"」"));
            }
        }
        if (prefix.isEmpty()) {   // 穢生一定是傳奇：不給改稀有度
            String[][] rarities={{"稀有","Rare"},{"魔法","Magic"},{"普通","Normal"}};
            for (String[] r:rarities) {
                if (kind.equals(r[0]) || kind.equalsIgnoreCase(r[1])) continue;
                String[] fixed=lines.clone();
                fixed[rarity]=english?"Rarity: "+r[1]:"稀有度: "+r[0];
                out.add(new Choice("當"+r[0]+"查",String.join("\n",fixed),"稀有度已手動選「"+r[0]+"」"));
            }
        }
        return out;
    }
}
