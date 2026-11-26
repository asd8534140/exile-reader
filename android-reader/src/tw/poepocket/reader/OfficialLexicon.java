package tw.poepocket.reader;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * The official-only slice of the search lexicon (GPT 純淨腦 / 官方原始資料): only a stat's own wording, in Chinese and English
 * (the trade site's stat text), with nothing from the 小克 hand-curated aliases or the AI-generated aliases. Same wording rule as
 * tools/train/export_lexicon.py (name_of / name_of_en), so the slice is exactly the "official names" rows of the shipped lexicon.
 */
final class OfficialLexicon {
    private OfficialLexicon() {}

    private static final Pattern ZH_DROP=Pattern.compile("[#%％+＋\\s]");
    private static final Pattern ZH_LEAD=Pattern.compile("^(?:增加|減少|獲得|有)");
    private static final Set<String> EN_LEAD=new HashSet<>(java.util.Arrays.asList(
        "to","of","increased","reduced","more","less","additional","you","your","have","has","gain","gains","grants","a","the","an","when","while"));

    static String zhName(String zh) {return ZH_LEAD.matcher(ZH_DROP.matcher(zh).replaceAll("")).replaceFirst("");}

    static String enName(String en) {
        String[] words=en.toLowerCase(java.util.Locale.ROOT).replaceAll("[#%+]"," ").replaceAll("[^a-z' ]+"," ").trim().split("\\s+");
        int from=0;
        while (from<words.length && EN_LEAD.contains(words[from])) from++;
        StringBuilder out=new StringBuilder();
        for (int i=from;i<words.length;i++) {if (out.length()>0) out.append(' ');out.append(words[i]);}
        return out.toString();
    }

    private static String norm(String text) {
        return text.toLowerCase(java.util.Locale.ROOT).replaceAll("[\\s\\u3000'’`´,，、。·．\\-_/／()（）\\[\\]「」『』\"“”:：;；!！?？~～%％+＋#]+","");
    }

    /** {@code baseline}: the shipped lexicon (alias, id, label, weight); {@code catalog}: stat-catalog.tsv.gz text stream (id, kind, zh, common, en). */
    static byte[] filter(byte[] baseline,InputStream catalog) throws IOException {
        Set<String> official=new HashSet<>();
        try (BufferedReader rows=new BufferedReader(new InputStreamReader(catalog,StandardCharsets.UTF_8))) {
            for (String line;(line=rows.readLine())!=null;) {
                String[] f=line.split("\t",-1);
                if (f.length<5) continue;
                official.add(norm(zhName(f[2]))+"\t"+f[0]);
                official.add(norm(enName(f[4]))+"\t"+f[0]);
            }
        }
        StringBuilder out=new StringBuilder("# official names only\n");
        try (BufferedReader rows=new BufferedReader(new InputStreamReader(new ByteArrayInputStream(baseline),StandardCharsets.UTF_8))) {
            for (String line;(line=rows.readLine())!=null;) {
                if (line.startsWith("#")) continue;
                String[] f=line.split("\t",-1);
                if (f.length>=4 && official.contains(f[0]+"\t"+f[1])) out.append(line).append('\n');
            }
        }
        return out.toString().getBytes(StandardCharsets.UTF_8);
    }
}
