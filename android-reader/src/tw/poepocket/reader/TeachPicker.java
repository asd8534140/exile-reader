package tw.poepocket.reader;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 教學時挑詞綴（GPT #7248227732-2）：從完整的官方詞綴目錄（stat-catalog，正式 stat id）挑，不只常用的 TradeFinder.STATS。
 * 沒打字時，用玩家不認得的那個詞與整句話各找一次；打了字就照打的字找。只列官方目錄裡有的 id，挑哪個由玩家決定，不自動猜。
 * 純函式（離線可測：TeachPickerCheck）。
 */
final class TeachPicker {
    static final class Choice {
        final String id, label, kind;
        Choice(String id,String label,String kind) {this.id=id;this.label=label;this.kind=kind;}
    }

    private TeachPicker() {}

    /**
     * @param word     the word the parser did not understand
     * @param sentence the whole sentence (context when nothing is typed)
     * @param typed    what the player typed in the stat search box, or empty
     */
    static List<Choice> candidates(String word,String sentence,String typed,int max) {
        Map<String,Choice> out=new LinkedHashMap<>();
        StatSearch index=StatSearch.get();
        String filter=typed==null?"":typed.trim();
        String asked=filter.isEmpty()?(word==null?"":word.trim()):filter;
        // 1. an exact common word (「血量」 → 合計生命), then the lexicon's words for exactly what was asked
        for (String[] st:TradeFinder.STATS)
            for (String alias:st[2].split("\\|")) if (alias.equalsIgnoreCase(asked)) out.putIfAbsent(st[0],new Choice(st[0],st[1],kind(st[0])));
        List<SearchKnowledge.Cand> exact=asked.isEmpty()?null:SearchKnowledge.lookup(TradeFinder.norm(asked));
        if (exact!=null) for (SearchKnowledge.Cand c:exact) {
            if (out.size()>=max) break;
            if (SearchKnowledge.stat(c.id)!=null) out.putIfAbsent(c.id,new Choice(c.id,SearchKnowledge.stat(c.id)[1],kind(c.id)));
        }
        // 2. the whole official catalog by resemblance
        if (index!=null) {
            if (!filter.isEmpty()) add(out,index.search(filter,max),max);
            else {
                add(out,index.search(asked,max/2),max);
                String context=sentence==null?"":sentence.replaceAll("[0-9０-９.%+\\-]+"," ");
                add(out,index.search(context,max),max);
            }
        }
        // 3. nothing typed: the common ones stay reachable
        if (filter.isEmpty()) for (String[] st:TradeFinder.STATS) {
            if (out.size()>=max) break;
            out.putIfAbsent(st[0],new Choice(st[0],st[1],kind(st[0])));
        }
        List<Choice> list=new ArrayList<>(out.values());
        return list.size()>max?list.subList(0,max):list;
    }

    private static void add(Map<String,Choice> out,List<StatSearch.Hit> hits,int max) {
        for (StatSearch.Hit h:hits) {
            if (out.size()>=max) return;
            if (out.containsKey(h.id)) continue;
            String[] known=SearchKnowledge.stat(h.id);
            if (known==null) continue;   // only ids the official catalog carries
            out.put(h.id,new Choice(h.id,known[1],kind(h.id)));
        }
    }

    /** The trade group of a stat id, in the words the trade site uses. */
    static String kind(String id) {
        int dot=id.indexOf('.');
        switch (dot<0?"":id.substring(0,dot)) {
            case "pseudo": return "偽屬性（合計）";
            case "explicit": return "外加";
            case "implicit": return "固定";
            case "enchant": return "附魔";
            case "fractured": return "破裂";
            case "crafted": return "工藝";
            case "crucible": return "熔爐";
            case "scourge": return "災魘";
            case "veiled": return "隱匿";
            case "monster": return "怪物";
            case "delve": return "掘獄";
            case "ultimatum": return "最後通牒";
            case "sanctum": return "聖所";
            case "rune": return "符文";
            default: return dot<0?"":id.substring(0,dot);
        }
    }
}
