package tw.poepocket.reader;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.GZIPInputStream;

/** Natural prefix/suffix tier ladders per base (assets/itemdb/tier-ladders.tsv.gz, from PoB data). */
final class TierLadders {
    private final Map<String,String> tagSetByBase=new HashMap<>();
    private final Map<String,List<AffixFilter.Band>> ladders=new HashMap<>();

    TierLadders(InputStream gz) throws IOException {
        try (BufferedReader in=new BufferedReader(new InputStreamReader(new GZIPInputStream(gz),StandardCharsets.UTF_8))) {
            for (String line;(line=in.readLine())!=null;) {
                String[] f=line.split("\t",-1);
                if (f.length==3 && f[0].equals("B")) tagSetByBase.put(f[1],f[2]);
                else if (f.length==8 && f[0].equals("T")) {
                    ladders.computeIfAbsent(f[1]+"|"+f[2],k->new ArrayList<>()).add(new AffixFilter.Band(
                        Integer.parseInt(f[3]),Integer.parseInt(f[5]),Integer.parseInt(f[6]),Integer.parseInt(f[4])));
                }
            }
        }
    }

    /** Tier bands (T1 first) for a natural explicit stat on a base, or an empty list when unknown. */
    List<AffixFilter.Band> bands(String baseRef,Collection<String> tradeIds) {
        String tags=tagSetByBase.get(baseRef);
        if (tags==null) return Collections.emptyList();
        for (String id:tradeIds) {
            String explicit=id.replaceFirst("^[a-z]+\\.","explicit.");
            List<AffixFilter.Band> found=ladders.get(tags+"|"+explicit);
            if (found!=null) return found;
        }
        return Collections.emptyList();
    }
}
