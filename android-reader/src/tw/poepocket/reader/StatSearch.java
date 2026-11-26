package tw.poepocket.reader;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Fuzzy lookup of a stat from a free phrase (what is left after the exact alias words were taken out of a sentence).
 * Every searchable stat is a small bag of features built from its official Chinese text, its official English text
 * and all of its aliases: Chinese character bigrams (Traditional-folded) and lower-case Latin word stems (first 5 letters).
 * A phrase is scored against each stat by how much of the phrase's informative (idf-weighted) feature mass the stat
 * covers, divided by the square root of the stat's own mass (so the short, specific stat beats a long one that merely
 * contains the words).  The caller accepts only a clear winner and otherwise asks the player — never guesses.
 */
final class StatSearch {
    static final class Hit {
        final String id;
        double docMass;
        final double score, recall, queryMass;   // queryMass: informative (idf) weight of the phrase
        Hit(String id, double score, double recall, double queryMass) {this.id = id; this.score = score; this.recall = recall; this.queryMass = queryMass;}
    }

    private static volatile StatSearch instance;

    private final String[] ids;
    private final int[][] docs;               // per stat: sorted feature ids
    private final double[] docMass;           // per stat: sum of idf over its features
    private final Map<String, Integer> vocab = new HashMap<>();
    private final double[] idf;
    private final int[][] postings;           // feature → stats containing it
    private final boolean[] common;

    private StatSearch(Map<String, String> zh, Map<String, String> en, Map<String, List<String>> aliases) {
        List<String> idList = new ArrayList<>(zh.keySet());
        java.util.Collections.sort(idList);
        ids = idList.toArray(new String[0]);
        int n = ids.length;
        List<List<String>> featureLists = new ArrayList<>(n);
        Map<String, Integer> df = new HashMap<>();
        for (String id : ids) {
            java.util.Set<String> f = new java.util.HashSet<>();
            addFeatures(f, zh.get(id));
            if (en.get(id) != null) addFeatures(f, en.get(id));
            List<String> al = aliases.get(id);
            if (al != null) for (String a : al) addFeatures(f, a);
            featureLists.add(new ArrayList<>(f));
            for (String x : f) df.merge(x, 1, Integer::sum);
        }
        idf = new double[df.size()];
        int next = 0;
        for (Map.Entry<String, Integer> e : df.entrySet()) {
            vocab.put(e.getKey(), next);
            idf[next++] = Math.log(1.0 + (double) n / e.getValue());
        }
        docs = new int[n][];
        docMass = new double[n];
        common = new boolean[n];
        int[] counts = new int[idf.length];
        for (int i = 0; i < n; i++) {
            List<String> fl = featureLists.get(i);
            int[] d = new int[fl.size()];
            double mass = 0;
            for (int k = 0; k < d.length; k++) {d[k] = vocab.get(fl.get(k)); mass += idf[d[k]]; counts[d[k]]++;}
            java.util.Arrays.sort(d);
            docs[i] = d;
            docMass[i] = mass;
            common[i] = SearchKnowledge.isCommon(ids[i]);
        }
        postings = new int[idf.length][];
        for (int f = 0; f < idf.length; f++) postings[f] = new int[counts[f]];
        int[] fill = new int[idf.length];
        for (int i = 0; i < n; i++) for (int f : docs[i]) postings[f][fill[f]++] = i;
    }

    static StatSearch get() {
        StatSearch s = instance;
        if (s == null && !SearchKnowledge.catalogZh().isEmpty()) {
            synchronized (StatSearch.class) {
                if (instance == null) instance = new StatSearch(SearchKnowledge.catalogZh(), SearchKnowledge.catalogEn(), SearchKnowledge.aliasesById());
                s = instance;
            }
        }
        return s;
    }

    /** Drop the index (the lexicon was reloaded). */
    static void reset() {instance = null;}

    /** CJK bigrams over the Traditional-folded text, Latin stems; digits and symbols carry no meaning here. */
    static void addFeatures(java.util.Collection<String> out, String text) {
        String t = TradeFinder.fold(text.toLowerCase(Locale.ROOT));
        StringBuilder cjk = new StringBuilder();
        StringBuilder word = new StringBuilder();
        for (int i = 0; i <= t.length(); i++) {
            char c = i < t.length() ? t.charAt(i) : ' ';
            if (c >= 'a' && c <= 'z') {flushCjk(out, cjk); word.append(c); continue;}
            if (word.length() > 0) {
                if (word.length() >= 2) out.add("w:" + (word.length() > 5 ? word.substring(0, 5) : word.toString()));
                word.setLength(0);
            }
            if (Character.UnicodeScript.of(c) == Character.UnicodeScript.HAN) cjk.append(c);
            else flushCjk(out, cjk);
        }
    }

    private static void flushCjk(java.util.Collection<String> out, StringBuilder cjk) {
        if (cjk.length() == 1) out.add("c:" + cjk);
        for (int i = 0; i + 1 < cjk.length(); i++) out.add("c:" + cjk.substring(i, i + 2));
        cjk.setLength(0);
    }

    private final ThreadLocal<float[]> scratch = new ThreadLocal<>();
    private static final int HOT = 900;   // a feature in more stats than this is chatter-weight: counted in the phrase mass, not scanned

    /** Best stats for a phrase, best first (at most {@code max}); empty when nothing resembles it. */
    List<Hit> search(String phrase, int max) {
        java.util.Set<String> qs = new java.util.LinkedHashSet<>();
        addFeatures(qs, phrase);
        double qMass = 0;
        int[] q = new int[qs.size()];
        int nq = 0;
        for (String f : qs) {
            Integer id = vocab.get(f);
            if (id != null) {q[nq++] = id; qMass += idf[id];}   // features no stat knows are chatter: ignored
        }
        if (nq == 0 || qMass <= 0) return new ArrayList<>();
        float[] acc = scratch.get();
        if (acc == null) {acc = new float[ids.length]; scratch.set(acc);}
        int[] touched = new int[Math.min(ids.length, 20000)];
        int nt = 0;
        for (int k = 0; k < nq; k++) {
            int f = q[k];
            int[] post = postings[f];
            if (post.length > HOT) continue;
            for (int d : post) {
                if (acc[d] == 0f && nt < touched.length) touched[nt++] = d;
                acc[d] += (float) idf[f];
            }
        }
        // top candidates by raw coverage first (cheap), then the exact score
        List<Hit> hits = new ArrayList<>();
        for (int t = 0; t < nt; t++) {
            int d = touched[t];
            double m = acc[d];
            acc[d] = 0f;
            // hot features the stat also has still count as matched (binary search in its sorted feature list)
            for (int k = 0; k < nq; k++) {
                int f = q[k];
                if (postings[f].length > HOT && java.util.Arrays.binarySearch(docs[d], f) >= 0) m += idf[f];
            }
            double recall = m / qMass;
            if (recall < 0.34) continue;
            double score = m / Math.sqrt(docMass[d]) * (common[d] ? 1.12 : 1.0);
            {Hit h = new Hit(ids[d], score, recall, qMass); h.docMass = docMass[d]; hits.add(h);}
        }
        hits.sort((a, b) -> Double.compare(b.score, a.score));
        return hits.size() > max ? new ArrayList<>(hits.subList(0, max)) : hits;
    }
}
