package tw.poepocket.reader;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 把 PoB 裝備的英文詞綴句翻成台服中文：用 App 內建的官方詞綴目錄（每條有英文與繁中樣板，數字處是 #）。
 * 英文句與樣板都把數字換成 # 當索引；數字照原句帶回中文樣板（含 + / - 與 (6-7) 範圍）。找不到的原樣保留，不猜。
 */
final class ModTranslator {
    private static final Pattern TAG=Pattern.compile("^(\\{[^}]*\\})+\\s*");
    private static final Pattern TOKEN=Pattern.compile("([+-]?)(#|\\(\\d+(?:\\.\\d+)?-\\d+(?:\\.\\d+)?\\)|\\d+(?:\\.\\d+)?)");

    private static final class Entry {
        final String zh;
        final boolean[] placeholder;
        Entry(String zh,boolean[] placeholder) {this.zh=zh;this.placeholder=placeholder;}
    }

    private final Map<String,Entry> bySkeleton=new HashMap<>();

    ModTranslator(Map<String,String> zh,Map<String,String> en) {
        for (Map.Entry<String,String> e:en.entrySet()) {
            String zhText=zh.get(e.getKey());
            if (zhText==null || zhText.isEmpty() || e.getValue().isEmpty()) continue;
            List<Boolean> flags=new ArrayList<>();
            String skeleton=skeleton(e.getValue(),flags,true);
            boolean[] f=new boolean[flags.size()];
            for (int i=0;i<f.length;i++) f[i]=flags.get(i);
            bySkeleton.putIfAbsent(skeleton,new Entry(zhText,f));
        }
    }

    boolean isEmpty() {return bySkeleton.isEmpty();}

    /** skeleton of a string with every number (or #) replaced by #; flags (templates only) mark which slots were # placeholders. */
    private static String skeleton(String s,List<Boolean> flags,boolean template) {
        Matcher m=TOKEN.matcher(s);
        StringBuffer out=new StringBuffer();
        while (m.find()) {
            if (flags!=null) flags.add("#".equals(m.group(2)));
            m.appendReplacement(out,"#");
        }
        m.appendTail(out);
        return out.toString().replaceAll("\\s+"," ").trim().toLowerCase(java.util.Locale.ROOT);
    }

    /** The Chinese line, or null when the catalog has no matching statement. */
    String translate(String line) {
        if (line==null) return null;
        String text=TAG.matcher(line.trim()).replaceFirst("").trim();
        if (text.isEmpty()) return null;
        Entry entry=bySkeleton.get(skeleton(text,null,false));
        if (entry==null) return null;
        List<String> tokens=new ArrayList<>();
        Matcher m=TOKEN.matcher(text);
        while (m.find()) tokens.add(m.group(1)+m.group(2));
        if (tokens.size()!=entry.placeholder.length) return null;
        List<String> values=new ArrayList<>();
        for (int i=0;i<tokens.size();i++) if (entry.placeholder[i]) values.add(tokens.get(i));
        StringBuilder out=new StringBuilder();
        int next=0;
        for (int i=0;i<entry.zh.length();i++) {
            char c=entry.zh.charAt(i);
            if (c=='#' && next<values.size()) out.append(values.get(next++)); else out.append(c);
        }
        return out.toString();
    }
}
