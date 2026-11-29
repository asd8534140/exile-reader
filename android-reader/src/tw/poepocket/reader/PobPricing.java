package tw.poepocket.reader;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 機體裝備 → 買裝條件（TradeFinder.Plan）：不再拼假 Ctrl+C 文字。
 * 傳奇（含「Foulborn」異化）直接對到傳奇資料；稀有／魔法用基底＋每條詞綴（先翻成台服詞綴，再交給同一個解析核心），
 * 解析不出的詞綴列在「未對應」，不亂猜。數值下限預設降一成（可在條件頁調整）。
 */
final class PobPricing {
    static final class Result {
        TradeFinder.Plan plan;
        String sentence="";
        final List<String> unmapped=new ArrayList<>();
        String note="";
    }

    private static final Pattern NUMBER=Pattern.compile("\\(?(-?\\d+(?:\\.\\d+)?)(?:-(\\d+(?:\\.\\d+)?))?\\)?");

    private PobPricing() {}

    static Result plan(PobCode.Item item,TradeFinder.Items items,ModTranslator translator) {
        Result result=new Result();
        String name=item.name==null?"":item.name.trim();
        boolean foulborn=name.regionMatches(true,0,"Foulborn ",0,9);
        String bare=foulborn?name.substring(9).trim():name;
        if (item.rarity.equalsIgnoreCase("UNIQUE")) {
            TradeFinder.Item unique=items.byRef.get(TradeFinder.norm(bare));
            if (unique!=null) {
                TradeFinder.Plan plan=new TradeFinder.Plan();
                plan.unique=unique;
                plan.foulborn=foulborn;
                result.plan=plan;
                result.sentence=unique.name+(foulborn?"（異化）":"");
                result.note="機體裝備："+unique.name+(foulborn?"．保留異化版本":"");
                return result;
            }
        }
        String[] base=items.bases.get(item.base==null?"":item.base.toLowerCase(Locale.ROOT));
        String rarityWord=item.rarity.equalsIgnoreCase("MAGIC")?"魔法":item.rarity.equalsIgnoreCase("NORMAL")?"普通":"稀有";
        TradeFinder.Plan plan=TradeFinder.parse(rarityWord+" "+(base!=null?base[0]:""),items);
        result.sentence=rarityWord+" "+(base!=null?base[0]:item.base);
        int taken=0;
        for (String raw:item.lines) {
            String zh=raw.matches("(?s).*[\\u3400-\\u9fff].*")?raw.trim():translator==null?null:translator.translate(raw);
            if (zh==null) {
                if (looksLikeMod(raw)) result.unmapped.add(raw.replaceAll("\\{[^}]*\\}",""));
                continue;
            }
            TradeFinder.Condition c=conditionFor(zh,items);
            if (c==null) {result.unmapped.add(zh);continue;}
            boolean dup=false;
            for (TradeFinder.Condition old:plan.conditions) if (old.id.equals(c.id) && old.not==c.not) dup=true;
            if (dup) continue;
            if (c.min!=null && c.min>=10) c.min=(int)Math.floor(c.min*0.9);
            plan.conditions.add(c);
            taken++;
        }
        result.plan=plan;
        result.note="機體裝備："+(base!=null?base[0]:item.base)+"．"+taken+" 條詞綴對應"
            +(result.unmapped.isEmpty()?"":"，"+result.unmapped.size()+" 條未對應")+"．下限已降一成，可自行調整";
        return result;
    }

    /**
     * 截圖查價的結構化備援（GPT #7248227732-1）：查價核心解析失敗，或有它認不出的詞綴時，用「機體裝備」同一套詞綴比對
     * （TradeFinder 的官方詞綴目錄＋SearchKnowledge＋已驗證／自己教的詞）把 Ctrl+C 文字逐行轉成買裝條件。
     * 只讀標題（稀有度／名稱／基底）與詞綴行，每行要剛好對到一個條件才收，不把整段當句子解析；對不上的列在「未對應」。
     */
    static Result fromText(String text,TradeFinder.Items items,ModTranslator translator) {
        String[] lines=text.split("\n",-1);
        int rarityAt=-1;
        for (int i=0;i<lines.length;i++) if (lines[i].matches("\\s*(稀有度|Rarity)\\s*[:：].*")) {rarityAt=i;break;}
        String kind=rarityAt<0?"":lines[rarityAt].replaceFirst("^.*?[:：]\\s*","").trim();
        String rarity=kind.equals("傳奇")||kind.equalsIgnoreCase("Unique")?"UNIQUE":kind.equals("魔法")||kind.equalsIgnoreCase("Magic")?"MAGIC"
            :kind.equals("普通")||kind.equalsIgnoreCase("Normal")?"NORMAL":"RARE";
        String name="", base="";
        if (rarityAt>=0 && rarityAt+1<lines.length && !lines[rarityAt+1].trim().startsWith("--")) {
            name=lines[rarityAt+1].trim();
            base=rarityAt+2<lines.length && !lines[rarityAt+2].trim().startsWith("--")?lines[rarityAt+2].trim():name;
        }
        name=name.replaceFirst("^穢生\\s+","Foulborn ");
        if (rarity.equals("UNIQUE")) {   // the unique by its Chinese or English name
            String bare=name.replaceFirst("^(?i)Foulborn\\s+","");
            TradeFinder.Item unique=items.byName.get(bare);
            if (unique==null) unique=items.byRef.get(TradeFinder.norm(bare));
            if (unique!=null) name=(name.regionMatches(true,0,"Foulborn ",0,9)?"Foulborn ":"")+unique.ref;
        }
        String[] known=items.bases.get(base.toLowerCase(Locale.ROOT));
        if (known==null) known=items.bases.get(TradeFinder.fold(base).toLowerCase(Locale.ROOT));
        PobCode.Item item=new PobCode.Item("",rarity,name,known!=null?known[1]:base);
        for (String mod:UniqueFingerprints.mods(text)) item.lines.add(mod);
        Result result=plan(item,items,translator);
        result.note=result.note.replaceFirst("^機體裝備","截圖文字");
        return result;
    }

    private static boolean looksLikeMod(String raw) {
        String s=raw.replaceAll("\\{[^}]*\\}","").trim();
        return !s.isEmpty() && s.matches(".*\\d.*") && !s.matches("(?i)^(quality|sockets|item level|requires|level|league|unique id|implicits|variant|selected variant|catalyst|radius|limited to|crafted|prefix|suffix|tincture).*");
    }

    /** One translated line (「+119 最大生命」「增加 73% 護甲與閃避」) → exactly one condition, or null. */
    static TradeFinder.Condition conditionFor(String zh,TradeFinder.Items items) {
        Matcher m=NUMBER.matcher(zh);
        if (!m.find()) return null;
        String number=m.group(2)!=null?m.group(1):m.group(1);
        boolean percent=zh.contains(number+"%") || zh.contains(m.group(0)+"%") || zh.contains(m.group(0).replace("(","").replace(")","")+"%");
        String words=zh.replace(m.group(0),"").replaceAll("[+%＋]","").trim().replaceAll("\\s+"," ");
        String stripped=words.replaceFirst("^(增加|減少|提高|降低)\\s*","").trim();
        String lead=words.startsWith("減少")||words.startsWith("降低")?"減少":"增加";
        List<String> candidates=new ArrayList<>();
        if (percent) {
            candidates.add(stripped+"提高 "+number+"%");
            candidates.add(lead+stripped+" "+number+"%");
            candidates.add(stripped+" "+number+"%");
        }
        candidates.add(stripped+" "+number);
        candidates.add(words+" "+number);
        for (String candidate:candidates) {
            TradeFinder.Plan p;
            try {p=TradeFinder.parse(candidate,items);} catch (RuntimeException bad) {continue;}
            if (p.conditions.size()==1 && p.leftover.isEmpty() && p.question==null && !p.uncertain && !p.unsupportedQualifier && p.contradiction==null)
                return p.conditions.get(0);
        }
        return null;
    }
}
