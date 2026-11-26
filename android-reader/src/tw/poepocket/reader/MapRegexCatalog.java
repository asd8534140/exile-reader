package tw.poepocket.reader;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;

/** 3.30 bilingual map modifier inputs, with collision-checked patterns prepared at build time. */
final class MapRegexCatalog {
    static final int LIMIT=250;
    private static final String[] TRAILING={"","[0-9]","[0-9][0-9]"};
    enum Mode {OMIT, KEEP, EXCLUDE}
    enum MapType {ALL, ORDINARY, NIGHTMARE}
    enum Stat {
        QUANTITY("物品數量","Item Quantity"), RARITY("物品稀有度","Item Rarity"), PACK("怪物群大小","Monster Pack Size");
        final String zh,en;
        Stat(String zh,String en) {this.zh=zh;this.en=en;}
    }
    static final class Mod {
        final int id;
        final boolean prefix,nightmare;
        final String en,zh,enPattern,zhPattern;
        Mod(JSONArray row) throws org.json.JSONException {
            id=row.getInt(0);
            prefix=row.getBoolean(1);
            nightmare=row.getBoolean(2);
            en=row.getString(3);
            zh=row.getString(4);
            enPattern=row.getString(5);
            zhPattern=row.getString(6);
        }
        String pattern(boolean english) {return english?enPattern:zhPattern;}
    }

    final List<Mod> mods;
    private final Map<Integer,Mod> byId=new HashMap<>();

    MapRegexCatalog(InputStream bytes) throws IOException,org.json.JSONException {
        StringBuilder json=new StringBuilder();
        try (BufferedReader input=new BufferedReader(new InputStreamReader(bytes,StandardCharsets.UTF_8))) {
            for (String line; (line=input.readLine())!=null;) {
                json.append(line);
                if (json.length()>256_000) throw new IOException("Map catalog too large");
            }
        }
        JSONObject catalog=new JSONObject(json.toString());
        if (catalog.getInt("schema")!=1) throw new IOException("Unknown map catalog version");
        JSONArray rows=catalog.getJSONArray("rows");
        List<Mod> list=new ArrayList<>();
        for (int i=0;i<rows.length();i++) {
            Mod mod=new Mod(rows.getJSONArray(i));
            if (byId.put(mod.id,mod)!=null) throw new IOException("Duplicate map modifier ID");
            list.add(mod);
        }
        mods=Collections.unmodifiableList(list);
    }

    List<Mod> find(String query,MapType mapType) {
        List<Mod> result=new ArrayList<>();
        String term=query.trim().toLowerCase(Locale.ROOT);
        for (Mod mod:mods) {
            if (mapType==MapType.ORDINARY&&mod.nightmare || mapType==MapType.NIGHTMARE&&!mod.nightmare) continue;
            if (mod.zh.contains(term) || mod.en.toLowerCase(Locale.ROOT).contains(term)) result.add(mod);
        }
        return result;
    }

    String compile(Map<Integer,Mode> selected,Map<Stat,Integer> minimum,boolean english) {
        LinkedHashSet<String> include=new LinkedHashSet<>(),exclude=new LinkedHashSet<>();
        for (Map.Entry<Integer,Mode> choice:selected.entrySet()) {
            if (choice.getValue()==Mode.OMIT) continue;
            Mod mod=byId.get(choice.getKey());
            if (mod==null) throw new IllegalArgumentException("有一項詞綴已離開目前詞庫，請重新勾選。");
            String pattern=mod.pattern(english);
            if (pattern.isEmpty()) {
                throw new IllegalArgumentException("這個詞綴與其他項目的遊戲文字重疊，無法安全篩選。\n"+mod.zh);
            }
            if (choice.getValue()==Mode.KEEP) include.add(pattern); else exclude.add(pattern);
        }
        if (!Collections.disjoint(include,exclude)) throw new IllegalArgumentException("有相同的保留及排除條件。");
        List<String> clauses=new ArrayList<>();
        for (String part:include) clauses.add("\""+part+"\"");
        if (!exclude.isEmpty()) clauses.add("!\""+String.join("|",exclude)+"\"");
        for (Stat stat : Stat.values()) {
            Integer min=minimum.get(stat);
            if (min==null) continue;
            if (min<0 || min>999) throw new IllegalArgumentException(stat.zh+"請輸入 0–999。");
            // Item header only. A regular suffix mentioning the same reward must not match.
            clauses.add("\"^"+(english?stat.en.toLowerCase(Locale.ROOT):stat.zh)+": \\+(?:"+from(min)+")%$\"");
        }
        String result=String.join(" ",clauses);
        if (result.length()>LIMIT) throw new IllegalArgumentException("產生 "+result.length()+" / "+LIMIT+" 字元，請減少條件。");
        return result;
    }

    /** A non-padded decimal value >= minimum, with one to three digits. */
    static String from(int minimum) {
        if (minimum<0||minimum>999) throw new IllegalArgumentException("Range out of bounds");
        String lower=Integer.toString(minimum);
        List<String> choices=new ArrayList<>();
        choices.add(lower);
        for (int i=lower.length()-1;i>=0;i--) {
            int digit=lower.charAt(i)-'0';
            if (digit<9) choices.add(lower.substring(0,i)+range(digit+1,9)+TRAILING[lower.length()-1-i]);
        }
        for (int width=lower.length()+1;width<=3;width++) choices.add("[1-9]"+TRAILING[width-1]);
        return String.join("|",choices);
    }

    private static String range(int start,int end) {return start==end?Integer.toString(start):"["+start+"-"+end+"]";}
}
