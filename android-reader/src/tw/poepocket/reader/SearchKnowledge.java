package tw.poepocket.reader;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * assets/itemdb/search-knowledge.tsv: player words → trade stat ids, produced by tools/train
 * (AI-proposed, then checked against the real stat index and voted on by independent requests; see
 * tools/train/README.md). Format: alias TAB stat id TAB label [TAB votes]; lines starting with # are comments.
 * Built-in words and words the player taught always win; knowledge only adds. Free and offline at run time.
 */
final class SearchKnowledge {
    private static volatile Map<String,String[]> words=new LinkedHashMap<>();   // normalised alias → {stat id, label}

    private SearchKnowledge() {}

    static Map<String,String[]> all() {return words;}

    static String[] stat(String id) {
        for (String[] row:words.values()) if (row[0].equals(id)) return new String[]{row[0],row[1],""};
        return null;
    }

    static void install(InputStream tsv) throws IOException {
        Map<String,String[]> out=new LinkedHashMap<>();
        try (BufferedReader in=new BufferedReader(new InputStreamReader(tsv,StandardCharsets.UTF_8))) {
            for (String line;(line=in.readLine())!=null;) {
                if (line.isEmpty() || line.startsWith("#")) continue;
                String[] f=line.split("\t",-1);
                if (f.length<3 || f[0].trim().length()<2 || !f[1].matches("(explicit|pseudo|implicit)\\.[A-Za-z0-9_]+")) continue;
                String key=TradeFinder.norm(f[0]);
                if (TradeFinder.isBuiltIn(key)) continue;   // never override what the parser already knows
                out.putIfAbsent(key,new String[]{f[1].trim(),f[2].trim()});
            }
        }
        words=out;
    }
}
