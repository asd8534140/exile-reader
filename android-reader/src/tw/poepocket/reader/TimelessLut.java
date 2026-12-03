package tw.poepocket.reader;

import java.io.Closeable;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;

/** On-device reader for the pinned PoB 3.30 node-by-seed data. Work on a background thread. */
final class TimelessLut implements Closeable {
    static final String REVISION="5606cc64fa9f15694e69001a52b90aa968d01a86";
    enum Jewel {
        GLORIOUS_VANITY("GloriousVanity",100,8000,1),
        LETHAL_PRIDE("LethalPride",10_000,18_000,1),
        BRUTAL_RESTRAINT("BrutalRestraint",500,8000,1),
        MILITANT_FAITH("MilitantFaith",2000,10_000,1),
        ELEGANT_HUBRIS("ElegantHubris",2000,160_000,20),
        HEROIC_TRAGEDY("HeroicTragedy",100,8000,1);

        final String stem;
        final int low,high,step;
        Jewel(String stem,int low,int high,int step) {this.stem=stem;this.low=low;this.high=high;this.step=step;}
        int seeds() {return (high-low)/step+1;}
        int index(int seed) {
            if (seed<low || seed>high || (seed-low)%step!=0) throw new IllegalArgumentException("Invalid seed");
            return (seed-low)/step;
        }
    }

    static final class Index {
        private final Map<Integer,Integer> rows=new HashMap<>();
        private final long[] offsets;
        private final int[] lengths;
        private final int notables;
        private final int[][] mapping;

        Index(JSONObject json) throws IOException, org.json.JSONException {
            if (!REVISION.equals(json.getString("revision"))) throw new IOException("Different PoB data revision");
            JSONArray nodes=json.getJSONArray("nodes");
            if (nodes.length()!=1937 || json.getInt("notables")!=454) throw new IOException("Invalid node index");
            notables=json.getInt("notables");
            offsets=new long[nodes.length()+1];
            lengths=new int[nodes.length()];
            for (int row=0;row<nodes.length();row++) {
                JSONArray node=nodes.getJSONArray(row);
                int id=node.getInt(0), bytes=node.getInt(1);
                if (rows.put(id,row)!=null || id<0 || bytes<0 || bytes>Jewel.GLORIOUS_VANITY.seeds()*8) {
                    throw new IOException("Invalid node record");
                }
                lengths[row]=bytes;
                offsets[row+1]=offsets[row]+bytes;
            }
            mapping=new int[Jewel.values().length][256];
            JSONArray tables=json.getJSONArray("codes");
            for (int i=0;i<mapping.length;i++) {
                for (int j=0;j<256;j++) mapping[i][j]=j;
                JSONArray table=tables.optJSONArray(i);
                if (table==null) continue;
                for (int j=0;j<table.length();j++) {
                    JSONArray item=table.getJSONArray(j);
                    int from=item.getInt(0), to=item.getInt(1);
                    if (from<0||from>=256||to<0||to>65535) throw new IOException("Invalid passive code");
                    mapping[i][from]=to;
                }
            }
        }
        long size(Jewel jewel) {
            return jewel==Jewel.GLORIOUS_VANITY?(long)jewel.seeds()*lengths.length+offsets[lengths.length]:
                (long)jewel.seeds()*notables;
        }
        int dataCode(Jewel jewel,int local) {return mapping[jewel.ordinal()][local];}
    }

    static final class Hit {
        final int seed, matchedNodes;
        Hit(int seed,int matchedNodes) {this.seed=seed;this.matchedNodes=matchedNodes;}
    }

    private static final class Row {
        final byte[] values;
        final int[] offsets;
        Row(byte[] values,int[] offsets) {this.values=values;this.offsets=offsets;}
    }

    private final RandomAccessFile data;
    private final Index index;
    private final Jewel jewel;

    TimelessLut(Path verifiedRaw,Index index,Jewel jewel) throws IOException {
        this.index=index;
        this.jewel=jewel;
        data=new RandomAccessFile(verifiedRaw.toFile(),"r");
        if (data.length()!=index.size(jewel)) {data.close();throw new IOException("Wrong lookup table length");}
    }

    /** Stable effect IDs as returned by the official PoB reading layer, plus variable record data for GV. */
    synchronized Map<Integer,int[]> inspect(int seed,int[] socketNodeIds) throws IOException {
        int column=jewel.index(seed);
        Map<Integer,Row> rows=loadRows(socketNodeIds);
        Map<Integer,int[]> result=new java.util.LinkedHashMap<>();
        for (Map.Entry<Integer,Row> entry:rows.entrySet()) {
            Row row=entry.getValue();
            if (row.offsets==null) {
                result.put(entry.getKey(),new int[]{index.dataCode(jewel,row.values[column]&255)});
            } else {
                int from=row.offsets[column], len=row.offsets[column+1]-from;
                int[] code=new int[len];
                for (int i=0;i<len;i++) code[i]=row.values[from+i]&255;
                for (int i=0;i<effectCount(len);i++) code[i]=index.dataCode(jewel,code[i]);
                if (len>0) result.put(entry.getKey(),code);
            }
        }
        return result;
    }

    /** Rank seeds by coverage of the requested effect codes in the same socket. */
    synchronized List<Hit> find(int[] socketNodeIds,int[] effects,int minimum,int limit) throws IOException {
        if (minimum<1 || limit<1 || limit>250 || effects.length<1 || effects.length>16) {
            throw new IllegalArgumentException("Invalid reverse query");
        }
        int[] targets=effects.clone();
        Arrays.sort(targets);
        Map<Integer,Row> rows=loadRows(socketNodeIds);
        List<Hit> hits=new ArrayList<>();
        for (int column=0;column<jewel.seeds();column++) {
            if (Thread.currentThread().isInterrupted()) throw new java.io.InterruptedIOException();
            int matched=0;
            for (Row row:rows.values()) {
                int from=row.offsets==null?column:row.offsets[column];
                int count=row.offsets==null?1:effectCount(row.offsets[column+1]-from);
                for (int i=0;i<count;i++) {
                    if (Arrays.binarySearch(targets,index.dataCode(jewel,row.values[from+i]&255))>=0) {matched++;break;}
                }
            }
            if (matched>=minimum) hits.add(new Hit(jewel.low+column*jewel.step,matched));
        }
        hits.sort((a,b)->a.matchedNodes==b.matchedNodes?Integer.compare(a.seed,b.seed):Integer.compare(b.matchedNodes,a.matchedNodes));
        return new ArrayList<>(hits.subList(0,Math.min(limit,hits.size())));
    }

    private Map<Integer,Row> loadRows(int[] socketNodeIds) throws IOException {
        if (socketNodeIds.length>128) throw new IllegalArgumentException("Socket radius too broad");
        Map<Integer,Row> rows=new java.util.LinkedHashMap<>();
        for (int id:socketNodeIds) {
            if (rows.containsKey(id)) continue;
            Integer position=index.rows.get(id);
            if (position==null) continue;
            int count=jewel.seeds();
            if (jewel!=Jewel.GLORIOUS_VANITY) {
                if (position>=index.notables) continue;
                byte[] bytes=new byte[count];
                data.seek((long)position*count);
                data.readFully(bytes);
                rows.put(id,new Row(bytes,null));
                continue;
            }
            int[] offsets=new int[count+1];
            data.seek((long)position*count);
            for (int col=0;col<count;col++) offsets[col+1]=offsets[col]+data.readUnsignedByte();
            if (offsets[count]!=index.lengths[position]) throw new IOException("Invalid variable row");
            byte[] bytes=new byte[offsets[count]];
            data.seek((long)index.lengths.length*count+index.offsets[position]);
            data.readFully(bytes);
            rows.put(id,new Row(bytes,offsets));
        }
        return rows;
    }

    private static int effectCount(int length) {
        if (length==2||length==3) return 1;
        if (length==6||length==8) return length/2;
        return 0;
    }

    @Override public synchronized void close() throws IOException {data.close();}
}
