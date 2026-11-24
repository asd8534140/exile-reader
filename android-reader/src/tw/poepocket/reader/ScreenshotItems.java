package tw.poepocket.reader;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.Reader;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

final class ScreenshotItems {
    private static final class Item {
        final String name, english, type, zhKey, enKey;

        Item(String name,String english,String type) {
            this.name=name;this.english=english;this.type=type;
            zhKey=key(name);enKey=key(english);
        }
    }

    private static final class Candidate {
        final Item item;
        final int score,line;

        Candidate(Item item,int score,int line) {this.item=item;this.score=score;this.line=line;}
    }

    private final List<Item> items=new ArrayList<>();
    private final Map<String,List<Item>> exact=new LinkedHashMap<>();

    ScreenshotItems(Reader source) throws IOException {
        try (BufferedReader in=new BufferedReader(source)) {
            String line;
            while ((line=in.readLine())!=null) {
                String[] row=line.split("\t",3);
                if (row.length==3) {
                    Item item=new Item(row[0],row[1],row[2]);
                    items.add(item);
                    index(item.zhKey,item);
                    if (!item.zhKey.equals(item.enKey)) index(item.enKey,item);
                }
            }
        }
    }

    private void index(String key,Item item) {exact.computeIfAbsent(key,unused->new ArrayList<>()).add(item);}

    List<PriceLookup> match(List<String> detected) {
        Map<String,Candidate> hits=new LinkedHashMap<>();
        int max=Math.min(120,detected.size());
        String[] lines=new String[max];
        for (int i=0;i<max;i++) lines[i]=key(detected.get(i));
        for (int i=0;i<max;i++) {
            addExact(hits,lines[i],i,100);
            if (i+1<max && !lines[i].isEmpty() && !lines[i+1].isEmpty()) {
                addExact(hits,lines[i]+lines[i+1],i,90);
            }
        }
        if (hits.isEmpty()) {
            for (int line=0;line<max;line++) {
                String text=lines[line];
                if (text.length()<4 || text.length()>40) continue;
                boolean han=text.matches(".*\\p{IsHan}.*");
                if (!han && text.length()<6) continue;
                for (Item item : items) {
                    if (ReaderTerms.close(han?item.zhKey:item.enKey,text)) add(hits,new Candidate(item,60,line));
                }
            }
        }
        List<Candidate> ranked=new ArrayList<>(hits.values());
        ranked.sort(Comparator.<Candidate>comparingInt(c->-c.score).thenComparingInt(c->c.line));
        List<PriceLookup> results=new ArrayList<>();
        for (Candidate choice : ranked) {
            if (results.size()>=6) break;
            int last=Math.min(max,choice.line+13);
            boolean corrupt=false;
            int links=0;
            if (ranked.size()==1) for (int i=choice.line+1;i<last;i++) {
                String row=detected.get(i).trim();
                if (row.matches("(?i)已腐化|已汙染|已污染|corrupted")) corrupt=true;
                String value=row.replaceFirst("(?i)^\\s*(?:Sockets|插槽|洞)\\s*[:：]\\s*","");
                if (!value.equals(row)) {
                    for (String group : value.split("\\s+")) {
                        if (group.matches("(?i)[RGBW](?:-[RGBW]){4,5}")) links=Math.max(links,group.split("-").length);
                    }
                }
            }
            results.add(PriceLookup.detected(choice.item.name,choice.item.english,choice.item.type,links,corrupt));
        }
        return results;
    }

    private void addExact(Map<String,Candidate> hits,String text,int line,int score) {
        if (text.length()<2) return;
        List<Item> matches=exact.get(text);
        if (matches==null) return;
        for (Item item : matches) add(hits,new Candidate(item,score,line));
    }

    private void add(Map<String,Candidate> hits,Candidate choice) {
        String id=choice.item.english+"\t"+choice.item.type;
        Candidate existing=hits.get(id);
        if (existing==null || existing.score<choice.score) hits.put(id,choice);
    }

    private static String key(String text) {
        return Poedb.norm(text).replaceAll("[^\\p{L}\\p{N}]+","");
    }
}
