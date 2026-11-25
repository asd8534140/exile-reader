package tw.poepocket.reader;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Builds assets/itemdb/cluster-notables.tsv (English, PoEDB 中文名, effect lines joined by " / ")
 * from each notable's PoEDB page, using the app's own PoEDB parser. One request every ~0.6 s.
 * Usage (JVM with the app classes + jsoup): NotableEffects <cluster-enchants.tsv> <out.tsv>
 */
public final class NotableEffects {
    public static void main(String[] args) throws Exception {
        Set<String> names=new LinkedHashSet<>();
        for (String line:Files.readAllLines(Path.of(args[0]),StandardCharsets.UTF_8)) {
            String[] f=line.split("\t",-1);
            if (f.length<6 || f[5].isEmpty()) continue;
            for (String part:f[5].split(";")) names.add(part.split("\\|")[1]);
        }
        StringBuilder out=new StringBuilder();
        int ok=0;
        for (String en:names) {
            String effect=null, zh=null;
            for (String slug:new String[]{en.replace(' ','_'),en.replace("'","").replace(' ','_')}) {
                try {
                    Poedb.Page page=Poedb.page(slug);
                    if (page.stats.size()>=2) {
                        zh=page.stats.get(0);
                        effect=String.join(" / ",page.stats.subList(1,page.stats.size()));
                        break;
                    }
                } catch (Exception ignored) {}
                Thread.sleep(600);
            }
            Thread.sleep(600);
            if (effect==null) {System.out.println("miss "+en);continue;}
            ok++;
            out.append(en).append('\t').append(zh).append('\t').append(effect.replace('\t',' ').replace('\n',' ')).append('\n');
        }
        Files.writeString(Path.of(args[1]),out.toString(),StandardCharsets.UTF_8);
        System.out.println(ok+" of "+names.size()+" notables");
    }
}
