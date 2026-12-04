package tw.poepocket.reader;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * 截圖查價專用：依「基底＋勢力」的詞綴 T 階表與基底詞清單（assets/itemdb/shot-tiers.tsv.gz，
 * 由 tools/build_shot_tiers.py 從 Path of Building 公開資料整理）。幫我買不用這份。
 */
final class ShotTiers {
    /** 一階：T 幾、數值範圍、需求等級；influence 是 null＝一般詞，否則是勢力（shaper、elder…）。 */
    static final class Tier {
        final int tier, min, max, level;
        final String influence;
        Tier(int tier, int min, int max, int level, String influence) {
            this.tier = tier; this.min = min; this.max = max; this.level = level; this.influence = influence;
        }
        boolean contains(double v) { return v >= min && v <= max; }
        String range() { return min == max ? String.valueOf(min) : min + "-" + max; }
    }

    private final Map<String, String> tagSetByBase = new HashMap<>();
    private final Map<String, List<String>> implicitsByBase = new HashMap<>();
    private final Map<String, List<Tier>> ladders = new HashMap<>();
    String source = "";

    ShotTiers(InputStream gzOrPlain) throws IOException {
        try (BufferedReader in = new BufferedReader(new InputStreamReader(AssetStreams.text(gzOrPlain), StandardCharsets.UTF_8))) {
            for (String line; (line = in.readLine()) != null; ) {
                String[] f = line.split("\t", -1);
                if (f[0].equals("V") && f.length > 1) source = f[1];
                else if (f[0].equals("B") && f.length >= 3) {
                    tagSetByBase.put(f[1], f[2]);
                    if (f.length > 3) implicitsByBase.put(f[1], Arrays.asList(Arrays.copyOfRange(f, 3, f.length)));
                } else if (f[0].equals("T") && f.length == 9) {
                    String influence = f[2].equals("-") ? null : f[2];
                    ladders.computeIfAbsent(f[1] + "|" + f[2] + "|" + f[3], k -> new ArrayList<>()).add(new Tier(
                        Integer.parseInt(f[4]), Integer.parseInt(f[6]), Integer.parseInt(f[7]), Integer.parseInt(f[5]), influence));
                }
            }
        }
    }

    boolean knows(String baseEn) { return baseEn != null && tagSetByBase.containsKey(baseEn); }

    /** 這個基底的基底詞（英文，數字是範圍下限）；不知道就是空的。 */
    List<String> implicits(String baseEn) {
        List<String> found = baseEn == null ? null : implicitsByBase.get(baseEn);
        return found == null ? Collections.emptyList() : found;
    }

    /**
     * 這條詞（一般詞或破裂詞）在這個基底、這些勢力下的 T 階（T1 在前）。有勢力時，數值落在勢力詞範圍內就用
     * 勢力那一套，否則用一般詞那一套；都沒有就回空的（例如混合詞、工藝詞、查不到的詞）。
     */
    List<Tier> ladder(String baseEn, Collection<String> influences, String tradeId, Double value) {
        String tags = baseEn == null ? null : tagSetByBase.get(baseEn);
        if (tags == null || tradeId == null || !tradeId.matches("(explicit|fractured)\\.stat_\\d+")) return Collections.emptyList();
        String explicit = tradeId.replaceFirst("^[a-z]+\\.", "explicit.");
        List<Tier> natural = ladders.get(tags + "|-|" + explicit);
        List<Tier> firstInfluence = null;
        for (String influence : influences == null ? Collections.<String>emptyList() : influences) {
            List<Tier> own = ladders.get(tags + "|" + influence + "|" + explicit);
            if (own == null) continue;
            if (value != null && fits(own, value)) return own;
            if (firstInfluence == null) firstInfluence = own;
        }
        if (natural != null) return natural;
        return firstInfluence != null ? firstInfluence : Collections.emptyList();
    }

    private static boolean fits(List<Tier> tiers, double value) {
        for (Tier t : tiers) if (t.contains(value)) return true;
        return false;
    }

    /** 數值落在哪一階（四捨五入後比）；都不在就是 null。 */
    static Tier current(List<Tier> tiers, Double value) {
        if (value == null) return null;
        double v = Math.round(value);
        for (Tier t : tiers) if (t.contains(v)) return t;
        return null;
    }
}
