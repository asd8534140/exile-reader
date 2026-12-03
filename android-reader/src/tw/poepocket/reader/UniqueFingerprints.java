package tw.poepocket.reader;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 傳奇詞綴指紋（itemdb/unique-fingerprints.tsv：英文名、英文詞綴、繁中詞綴、min、max、類型）。
 * 截圖 AI 把名稱寫錯／截斷／漏掉、或把稀有誤標傳奇時，用「同一基底上的傳奇」和看到的詞綴比對：
 * 只有一個傳奇可靠地對上（≥2 條、至少一半指紋、且明顯勝過第二名）才當成它；對不上不亂猜，交給使用者確認。
 * 穢生（Foulborn）版會換掉部分詞綴，所以只要求一半指紋。
 */
final class UniqueFingerprints {
    private final Map<String,List<String>> prints=new HashMap<>();

    UniqueFingerprints(InputStream source) throws IOException {
        try (BufferedReader in=new BufferedReader(new InputStreamReader(source,StandardCharsets.UTF_8))) {
            for (String line;(line=in.readLine())!=null;) {
                String[] f=line.split("\t",-1);
                if (f.length<6 || f[0].isEmpty()) continue;
                Set<String> forms=new LinkedHashSet<>();
                if (!f[1].isEmpty()) forms.add(norm(f[1]));
                if (!f[2].isEmpty()) forms.add(norm(f[2]));
                prints.computeIfAbsent(f[0],k->new ArrayList<>()).add(String.join("\u0001",forms));
            }
        }
    }

    /** Mod text → comparable form: ranges「(10-20)」與標記去掉、數字換成 #、空白去掉、小寫。 */
    static String norm(String line) {
        return line.replaceAll("\\s*\\([^)]*\\)\\s*$","")
            .replaceAll("\\(\\s*[+−-]?[0-9.]+\\s*[-–]\\s*[0-9.]+\\s*\\)","")
            .replace('−','-').replaceAll("[0-9]+(?:\\.[0-9]+)?","#")
            .replaceAll("\\s+","").toLowerCase(Locale.ROOT);
    }

    /** The modifier lines of Ctrl+C-style text: below the first separator, not 「名稱: 值」 property lines. */
    static List<String> mods(String text) {
        List<String> out=new ArrayList<>();
        boolean past=false;
        for (String raw:text.split("\n")) {
            String line=raw.trim();
            if (line.startsWith("--")) {past=true;continue;}
            if (!past || line.isEmpty() || line.matches("[^:：]{1,24}[:：].*") || line.matches("(?i)(未鑑定|unidentified|已腐化|corrupted)")) continue;
            out.add(line);
        }
        return out;
    }

    static final class Match {
        final String unique;
        final int matched, size;
        Match(String unique,int matched,int size) {this.unique=unique;this.matched=matched;this.size=size;}
    }

    /** Candidates (English unique names) ranked by how many of their fingerprint lines appear in {@code mods}. */
    List<Match> rank(Collection<String> candidates,List<String> mods) {
        Set<String> seen=new LinkedHashSet<>();
        for (String mod:mods) seen.add(norm(mod));
        // lines every candidate has (the base's own implicit, e.g. 帝國戰爪「每擊中一個敵人，獲得 46 生命」) tell nothing apart
        Set<String> shared=null;
        if (candidates.size()>1) for (String unique:candidates) {
            Set<String> mine=new LinkedHashSet<>(prints.getOrDefault(unique,new ArrayList<>()));
            if (shared==null) shared=mine; else shared.retainAll(mine);
        }
        if (shared==null) shared=new LinkedHashSet<>();
        List<Match> out=new ArrayList<>();
        for (String unique:candidates) {
            List<String> lines=new ArrayList<>(prints.getOrDefault(unique,new ArrayList<>()));
            lines.removeAll(shared);
            if (lines.isEmpty()) {out.add(new Match(unique,0,0));continue;}
            int hit=0;
            for (String line:lines) for (String form:line.split("\u0001")) if (seen.contains(form)) {hit++;break;}
            out.add(new Match(unique,hit,lines.size()));
        }
        out.sort((a,b)->b.matched!=a.matched?b.matched-a.matched:a.unique.compareTo(b.unique));
        return out;
    }

    /** The one unique the mods reliably identify, else null. */
    static String reliable(List<Match> ranked) {
        if (ranked.isEmpty()) return null;
        Match best=ranked.get(0);
        int second=ranked.size()>1?ranked.get(1).matched:0;
        return best.size>0 && best.matched>=2 && best.matched*2>=best.size && best.matched>second?best.unique:null;
    }

    /** True when no candidate shares a single fingerprint line with the mods (and there were enough mods to tell). */
    static boolean noneMatch(List<Match> ranked,int mods) {
        if (mods<2) return false;
        for (Match m:ranked) if (m.matched>0 || m.size==0) return false;
        return true;
    }

    boolean has(String unique) {return prints.containsKey(unique);}
}
