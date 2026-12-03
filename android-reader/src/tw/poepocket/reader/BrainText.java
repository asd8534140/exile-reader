package tw.poepocket.reader;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.Reader;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Optional data adapter. Only unambiguous typed terms are rewritten before the shared parser. */
final class BrainText {
    private static final String PREFIX="(^|[\\s，、,；;]|^(?:幫我|請|想要|我要)?(?:找|買|查)\\s*)";
    private static final String SUFFIX="(?=$|[\\s，、,；;])";
    private static final String N="[0-9零一二兩三四五六七八九十百]{1,5}";
    private static final String AMOUNT="(?:至少|最多|不低於|不超過|at least\\s+|at most\\s+)?\\s*"+N
        +"(?:\\s*(?:到|至|–|—|~|～|-)\\s*"+N+")?(?:\\s*[%％])?(?:\\s*(?:以上|以下|左右))?";
    private static final class Entry {
        final Pattern pattern;
        final String kind,ref,canonical;
        final String[] parts;
        final int length;
        Entry(Pattern pattern,String kind,String ref,String canonical,String[] parts,int length) {
            this.pattern=pattern;this.kind=kind;this.ref=ref;this.canonical=canonical;this.parts=parts;this.length=length;
        }
    }
    private static final Pattern UNSAFE_BEFORE=Pattern.compile(
        "(?:不要|排除|不含|不想要|不是|別找|沒有|不帶|無|不必|或|或者|\\bnot|\\bwithout|\\bor)\\s*$",Pattern.CASE_INSENSITIVE);
    private static final Pattern UNSAFE_AFTER=Pattern.compile(
        "^\\s*(?:或|或者|\\bor\\b)",Pattern.CASE_INSENSITIVE);
    private static final Pattern NAMED_BASE=Pattern.compile("^(?:基底|底材|base)\\s+(.+)$",Pattern.CASE_INSENSITIVE);
    private final List<Entry> terms;
    private final Map<String,String> bases;

    private BrainText(List<Entry> terms,Map<String,String> bases) {
        this.terms=terms;
        this.bases=bases;
    }

    static BrainText load(Reader reader,TradeFinder.Items items) throws IOException {
        List<Entry> terms=new ArrayList<>();
        try (BufferedReader input=new BufferedReader(reader)) {
            for (String line;(line=input.readLine())!=null;) {
                if (line.trim().isEmpty() || line.startsWith("#")) continue;
                String[] row=line.split("\t",-1);
                if (row.length!=5 || row[1].trim().isEmpty()) throw new IOException("invalid term row");
                String quoted=Pattern.quote(TradeFinder.fold(row[1]));
                if ("compound".equals(row[0]) && "and_each".equals(row[3])) {
                    Pattern pattern=Pattern.compile(PREFIX+quoted+"\\s*(?:各自|分別|各|each\\s+)\\s*("+AMOUNT+")"+SUFFIX,
                        Pattern.CASE_INSENSITIVE|Pattern.UNICODE_CASE);
                    terms.add(new Entry(pattern,"compound","","",row[2].split("\\|"),row[1].length()));
                } else if ("base".equals(row[0]) || "unique".equals(row[0]) || "item".equals(row[0])) {
                    if (row[3].trim().isEmpty()) throw new IOException("missing trade entity name");
                    terms.add(new Entry(Pattern.compile(PREFIX+quoted+SUFFIX,Pattern.CASE_INSENSITIVE|Pattern.UNICODE_CASE),
                        row[0],row[2],row[3],null,row[1].length()));
                }
            }
        }
        terms.sort(Comparator.comparingInt((Entry e)->e.length).reversed());
        Map<String,String> bases=new LinkedHashMap<>();
        for (String[] row:items.bases.values()) for (String name:new String[]{row[0],row[1]}) {
            bases.merge(TradeFinder.fold(name).toLowerCase(Locale.ROOT),row[1],(a,b)->a.equals(b)?a:"");
        }
        return new BrainText(terms,bases);
    }

    /** Locks a verified item before the core can consume a stat-shaped substring inside its name. */
    TradeFinder.Plan parse(String sentence,TradeFinder.Items items) {
        String expanded=apply(sentence);
        String folded=TradeFinder.fold(expanded);
        Entry named=null;
        String remainder=folded;
        for (Entry entry:terms) {
            if (!entry.kind.equals("unique") && !entry.kind.equals("item")) continue;
            Matcher match=entry.pattern.matcher(folded);
            if (!match.find()) continue;
            if (guarded(folded,match)) return TradeFinder.parse(expanded,items);
            if (named!=null) return TradeFinder.parse(expanded,items);
            named=entry;
            remainder=folded.substring(0,match.start())+" "+folded.substring(match.end());
            if (match.find()) return TradeFinder.parse(expanded,items);
        }
        if (named==null) return TradeFinder.parse(expanded,items);
        TradeFinder.Plan plan=TradeFinder.parse(remainder,items);
        if (plan.baseName!=null || plan.unique!=null || plan.other!=null) return TradeFinder.parse(expanded,items);
        if (named.kind.equals("unique")) {
            TradeFinder.Item unique=items.byRef.get(TradeFinder.norm(named.ref));
            if (unique==null) return TradeFinder.parse(expanded,items);
            plan.unique=unique;
        } else {
            if (plan.category!=null || plan.rarity!=null || plan.corrupted!=null || plan.links!=null || !plan.conditions.isEmpty()) {
                return TradeFinder.parse(expanded,items);
            }
            plan.other=new Poedb.Entry(named.ref.replace(' ','_'),named.canonical,"通貨");
        }
        return plan;
    }

    private static boolean guarded(String text,Matcher matched) {
        int wordStart=matched.start()+matched.group(1).length();
        return UNSAFE_BEFORE.matcher(text.substring(0,wordStart)).find()
            || UNSAFE_AFTER.matcher(text.substring(matched.end())).lookingAt();
    }

    String apply(String sentence) {
        String text=TradeFinder.fold(sentence);
        for (Entry entry:terms) {
            if (entry.kind.equals("unique") || entry.kind.equals("item")) continue;
            Matcher m=entry.pattern.matcher(text);
            if (m.find()) {
                StringBuffer out=new StringBuffer();
                do {
                    if (guarded(text,m)) continue;
                    String replacement=entry.ref;
                    if (entry.parts!=null) {
                        String amount=m.group(2);
                        List<String> components=new ArrayList<>(entry.parts.length);
                        for (String part:entry.parts) components.add(part+" "+amount);
                        replacement=String.join(" ",components);
                    }
                    m.appendReplacement(out,Matcher.quoteReplacement(m.group(1)+replacement));
                } while (m.find());
                text=m.appendTail(out).toString();
            }
        }
        // An explicit base lookup can disambiguate short official names such as 長弓 and 胸甲.
        Matcher named=NAMED_BASE.matcher(text.trim());
        if (named.matches()) {
            String ref=bases.get(named.group(1).trim().toLowerCase(Locale.ROOT));
            if (ref!=null && !ref.isEmpty()) return ref;
        }
        return text.equals(TradeFinder.fold(sentence))?sentence:text;
    }
}
