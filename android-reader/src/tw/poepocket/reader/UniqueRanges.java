package tw.poepocket.reader;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/**
 * Legal roll ranges of unique stats. Reads itemdb/unique-fingerprints.tsv (name, English stat, 中文,
 * min, max, type) and itemdb/unique-ranges.tsv (name, English stat, min, max; from PoB Data/Uniques).
 */
final class UniqueRanges {
    private final Map<String,double[]> ranges=new HashMap<>();

    UniqueRanges(InputStream... sources) throws IOException {
        for (InputStream in:sources) load(in);
    }

    private void load(InputStream in) throws IOException {
        try (BufferedReader reader=new BufferedReader(new InputStreamReader(in,StandardCharsets.UTF_8))) {
            for (String line;(line=reader.readLine())!=null;) {
                String[] f=line.split("\t",-1);
                int at=f.length==4?2:3;
                if (f.length<4 || f[at].equals("-") || f[at+1].equals("-")) continue;
                try {
                    double a=Double.parseDouble(f[at]),b=Double.parseDouble(f[at+1]);
                    ranges.merge(f[0]+"\t"+f[1],new double[]{Math.min(a,b),Math.max(a,b)},
                        (x,y)->new double[]{Math.min(x[0],y[0]),Math.max(x[1],y[1])});
                } catch (NumberFormatException ignored) {}
            }
        }
    }

    /** {min,max} for the unique's stat (English name + English stat text with #), or null. */
    double[] range(String unique,String statRef) {return ranges.get(unique+"\t"+statRef);}
}
