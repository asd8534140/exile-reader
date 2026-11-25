package tw.poepocket.reader;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Divination cards that drop in each atlas map (itemdb/divination-drops.tsv, maps-of-exile MIT data). */
final class DivinationDrops {
    static final class Card {
        final String en, zh, art;
        final int stack;
        Card(String en,String zh,int stack,String art) {this.en=en;this.zh=zh;this.stack=stack;this.art=art;}
        String name() {return zh.isEmpty()?en:zh;}
    }

    private final Map<String,List<Card>> byMap=new HashMap<>();
    private static final String[] ART_HOSTS={"cdn.poedb.tw","www.poewiki.net","web.poecdn.com"};

    /** Art is fetched only over https from PoEDB images, poewiki and poecdn. */
    static boolean allowedArt(String address) {
        try {
            java.net.URL url=new java.net.URL(address);
            if (!"https".equals(url.getProtocol()) || url.getPort()!=-1) return false;
            for (String host:ART_HOSTS) if (host.equals(url.getHost())) return true;
        } catch (java.io.IOException ignored) {}
        return false;
    }

    DivinationDrops(InputStream in) throws IOException {
        try (BufferedReader reader=new BufferedReader(new InputStreamReader(in,StandardCharsets.UTF_8))) {
            for (String line;(line=reader.readLine())!=null;) {
                String[] f=line.split("\t",-1);
                if (f.length<5) continue;
                int stack;
                try {stack=Integer.parseInt(f[3]);} catch (NumberFormatException bad) {stack=1;}
                byMap.computeIfAbsent(key(f[0]),k->new ArrayList<>()).add(new Card(f[1],f[2],stack,f[4]));
            }
        }
    }

    private static String key(String english) {return english.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9]","");}

    /** Cards for an atlas node: Chinese map name → English via {@link MapBossNames}, else the PoEDB slug. */
    List<Card> forMap(String chineseName,String slug) {
        for (String[] row:MapBossNames.MAPS) {
            if (row.length>2 && row[1].equals(chineseName)) {
                List<Card> found=byMap.get(key(row[2]));
                if (found!=null) return found;
            }
        }
        if (slug!=null) {
            List<Card> found=byMap.get(key(slug.replaceFirst("(?i)_?map$","")));
            if (found!=null) return found;
        }
        return Collections.emptyList();
    }
}
