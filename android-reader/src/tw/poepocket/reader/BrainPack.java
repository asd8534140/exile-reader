package tw.poepocket.reader;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import org.json.JSONException;
import org.json.JSONObject;

/** Format for offline versioned packs. All entries are flat, bounded, and validated before installation. */
final class BrainPack {
    static final String CLAUDE="claude", GPT="gpt", PURE="gptpure";   // PURE: the GPT pack on the official lexicon only (no 小克 / AI aliases, no learned words)
    static final Set<String> ENTRIES=new HashSet<>(java.util.Arrays.asList("manifest.json","stat-delta.tsv","term-delta.tsv"));
    static final int MAX_ZIP=1024*1024;
    final String version, brain;
    final byte[] stats, terms;

    private BrainPack(String version,String brain,byte[] stats,byte[] terms) {
        this.version=version;
        this.brain=brain;
        this.stats=stats;
        this.terms=terms;
    }

    static BrainPack read(InputStream stream,String expectedBrain,String baseSha) throws IOException,JSONException {
        Map<String,byte[]> files=new HashMap<>();
        try (ZipInputStream zip=new ZipInputStream(stream,StandardCharsets.UTF_8)) {
            for (ZipEntry entry;(entry=zip.getNextEntry())!=null;) {
                String name=entry.getName();
                if (entry.isDirectory() || !ENTRIES.contains(name) || files.containsKey(name)) throw new IOException("pack entry");
                files.put(name,readBytes(zip,name.equals("manifest.json")?4096:MAX_ZIP));
                zip.closeEntry();
            }
        }
        if (files.size()!=ENTRIES.size()) throw new IOException("pack incomplete");
        JSONObject meta=new JSONObject(utf8(files.get("manifest.json")));
        String brain=meta.getString("brain"), version=meta.getString("version");
        if (meta.getInt("format")!=1 || !expectedBrain.equals(brain) || !(CLAUDE.equals(brain) || GPT.equals(brain))
            || !version.matches("[a-zA-Z0-9][a-zA-Z0-9._-]{0,39}") || !baseSha.equals(meta.getString("base_content_sha256"))) {
            throw new IOException("pack compatibility");
        }
        byte[] stats=files.get("stat-delta.tsv"), terms=files.get("term-delta.tsv");
        if (!sha(stats).equals(meta.getString("stat_sha256")) || !sha(terms).equals(meta.getString("term_sha256"))) {
            throw new IOException("pack checksum");
        }
        return new BrainPack(version,brain,stats,terms);
    }

    void validate(Set<String> existing,Map<String,String> verifiedIds,TradeFinder.Items items,Map<String,String> officialCurrencyRefs)
        throws IOException {
        Set<String> seen=new HashSet<>();
        for (String line:lines(stats)) {
            String[] f=line.split("\t",-1);
            if (f.length!=4 || !f[0].matches("[^\\p{Cntrl}]{2,80}") || !f[1].matches("(explicit|pseudo|implicit)\\.[A-Za-z0-9_]+")
                || !f[2].equals(verifiedIds.get(f[1])) || f[2].length()>350 || !f[3].matches("[0-9]{1,3}")) {
                throw new IOException("stat record");
            }
            String key=key(f[0]);
            if (key.length()<2 || TradeFinder.isBuiltIn(key) || existing.contains(key) || !seen.add(key)) {
                throw new IOException("stat collision");
            }
        }

        Set<String> baseRefs=new HashSet<>();
        for (String[] base:items.bases.values()) baseRefs.add(base[1]);
        Set<String> termKeys=new HashSet<>();
        for (String line:lines(terms)) {
            String[] f=line.split("\t",-1);
            if (f.length!=5 || !f[1].matches("[^\\p{Cntrl}]{2,100}") || key(f[1]).length()<2) throw new IOException("term record");
            boolean entity="base".equals(f[0]) || "unique".equals(f[0]) || "item".equals(f[0]);
            if (entity) {
                String key=key(f[1]);
                if (existing.contains(key) || TradeFinder.isBuiltIn(key) || seen.contains(key) || !termKeys.add(key)
                    || f[3].trim().isEmpty()) throw new IOException("term collision");
            }
            switch (f[0]) {
                case "base":
                    if (!baseRefs.contains(f[2])) throw new IOException("unknown base");
                    break;
                case "unique":
                    if (!items.byRef.containsKey(TradeFinder.norm(f[2]))) throw new IOException("unknown unique");
                    break;
                case "item":
                    if (!f[3].equals(officialCurrencyRefs.get(f[2]))) throw new IOException("unknown currency");
                    break;
                case "compound":
                    if (!"and_each".equals(f[3]) || TradeFinder.isBuiltIn(key(f[1])) || !termKeys.add(key(f[1]))) {
                        throw new IOException("compound collision");
                    }
                    String[] parts=f[2].split("\\|",-1);
                    if (parts.length<2 || parts.length>4) throw new IOException("compound size");
                    Set<String> allowed=new HashSet<>(java.util.Arrays.asList("火抗","冰抗","電抗","混抗","生命","魔力","力量","敏捷","智慧"));
                    for (String part:parts) if (!allowed.remove(part)) throw new IOException("unknown compound component");
                    break;
                case "build": case "craft-context":
                    break;
                default: throw new IOException("unknown term kind");
            }
        }
    }

    static String key(String value) {return TradeFinder.fold(TradeFinder.norm(value));}

    static java.util.List<String> lines(byte[] bytes) throws IOException {
        java.util.List<String> rows=new java.util.ArrayList<>();
        for (String line:utf8(bytes).split("\\R")) {
            if (!line.trim().isEmpty() && !line.startsWith("#")) rows.add(line);
            if (rows.size()>5000) throw new IOException("too many rows");
        }
        return rows;
    }

    private static String utf8(byte[] bytes) throws IOException {
        return StandardCharsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes)).toString();
    }

    static byte[] readBytes(InputStream stream,int max) throws IOException {
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        byte[] buf=new byte[16384];
        for (int n;(n=stream.read(buf))!=-1;) {
            if (n>max-out.size()) throw new IOException("pack size");
            out.write(buf,0,n);
        }
        return out.toByteArray();
    }

    static String sha(byte[] bytes) {
        try {
            MessageDigest digest=MessageDigest.getInstance("SHA-256");
            StringBuilder out=new StringBuilder(64);
            for (byte b:digest.digest(bytes)) out.append(Character.forDigit((b>>>4)&15,16)).append(Character.forDigit(b&15,16));
            return out.toString();
        } catch (NoSuchAlgorithmException impossible) {throw new IllegalStateException(impossible);}
    }
}
