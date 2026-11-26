package tw.poepocket.reader;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.json.JSONArray;
import org.json.JSONObject;

public final class BrainPetIntegrationCheck {
    private static void check(boolean pass,String context) {
        if (!pass) throw new AssertionError(context);
    }

    public static void main(String[] args) throws Exception {
        Path root=Path.of(args[0]);
        byte[] baseline=read(Path.of(args[1]));
        Path catalog=Path.of(args[2]), official=Path.of(args[3]), maidDir=Path.of(args[4]);
        String base=BrainPack.sha(baseline);
        Path pet=root.resolve("pet");
        byte[] zip=Files.readAllBytes(root.resolve("knowledge/gpt-brain.zip"));
        BrainPack pack=BrainPack.read(new ByteArrayInputStream(zip),BrainPack.GPT,base);
        check(pack.version.equals("gpt-2026.11.26.1"),"right built-in pack");
        Set<String> existing=new HashSet<>();
        terms(new String(baseline,java.nio.charset.StandardCharsets.UTF_8),existing,false);
        terms(Files.readString(Path.of(args[5])),existing,true);
        Map<String,String> currency=new HashMap<>(), labels=new HashMap<>();
        for (String s:Files.readAllLines(official.resolve("cmn-Hant/items.ndjson"))) {
            JSONObject row=new JSONObject(s);
            existing.add(BrainPack.key(row.getString("name")));
            existing.add(BrainPack.key(row.getString("refName")));
            if (row.optBoolean("exchangeable") && row.optString("namespace").equals("ITEM")) {
                currency.put(row.getString("refName"),row.getString("name"));
            }
        }
        for (String s:new String(read(catalog),java.nio.charset.StandardCharsets.UTF_8).split("\n")) {
            String[] f=s.split("\t",-1);
            if (f.length>=3) labels.put(f[0],f[2]);
        }
        for (String realm:Arrays.asList("cmn-Hant","en")) {
            Set<String> ids=new HashSet<>();
            for (String line:Files.readAllLines(official.resolve(realm+"/stats.ndjson"))) {
                JSONObject trade=new JSONObject(line).optJSONObject("trade");
                JSONObject groups=trade==null?null:trade.optJSONObject("ids");
                if (groups!=null) for (String key:groups.keySet()) {
                    JSONArray group=groups.optJSONArray(key);
                    if (group!=null) for (int i=0;i<group.length();i++) ids.add(group.getString(i));
                }
            }
            labels.keySet().retainAll(ids);
        }
        TradeFinder.Items items=TradeFinder.Items.load(Files.newInputStream(official.resolve("cmn-Hant/items.ndjson")));
        pack.validate(existing,labels,items,currency);
        JSONObject fixture=new JSONObject(Files.readString(Path.of(args[6])));
        JSONObject verified=fixture.getJSONObject("verified_reference");
        TradeFinder.Item jewel=items.byRef.get(TradeFinder.norm(verified.getString("name_en")));
        check(jewel!=null && jewel.name.equals(fixture.getJSONObject("input_observation").getString("name_tw"))
            && jewel.baseRef.equals(verified.getString("base_en"))
            && labels.containsKey(verified.getString("trade_stat_id")),"reported item identity and stat exist in both trade snapshots");
        check(BrainPack.lines(pack.stats).size()==349 && BrainPack.lines(pack.terms).size()==608,"957 extensions");
        rejected(()->BrainPack.read(new ByteArrayInputStream(zip),BrainPack.CLAUDE,base));
        rejected(()->BrainPack.read(new ByteArrayInputStream(zip),BrainPack.GPT,"wrong-parent"));
        byte[] valid=build(BrainPack.CLAUDE,base,pack.stats,pack.terms,false,false);
        BrainPack.read(new ByteArrayInputStream(valid),BrainPack.CLAUDE,base).validate(existing,labels,items,currency);
        rejected(()->BrainPack.read(new ByteArrayInputStream(build(BrainPack.CLAUDE,base,pack.stats,pack.terms,true,false)),BrainPack.CLAUDE,base));
        rejected(()->BrainPack.read(new ByteArrayInputStream(build(BrainPack.GPT,base,pack.stats,pack.terms,false,true)),BrainPack.GPT,base));
        byte[] forged="無效新測試\texplicit.stat_999999999999\t錯誤\t100\n".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        rejected(()->BrainPack.read(new ByteArrayInputStream(build(BrainPack.GPT,base,forged,pack.terms,false,false)),BrainPack.GPT,base)
            .validate(existing,labels,items,currency));

        SpriteManifest maid=SpriteManifest.parse(Files.readString(maidDir.resolve("manifest.json")));
        Map<String,ClaudePetPack.Entry> index=ClaudePetPack.index(Files.newInputStream(pet.resolve("claude-index.tsv")));
        SpriteManifest claude=ClaudePetPack.manifest(Files.readString(pet.resolve("claude-actions.json")),index);
        check(maid.actions.size()==29 && claude.actions.size()==166,"original action count");
        check(index.size()==174,"166 sheets and 8 audio sources");
        check(ClaudePetPack.files(index,ClaudePetPack.BASE_IDS).stream().mapToLong(x->x.bytes).sum()==39850638,"base pack bytes");
        testTap(maid.actions.get("jelly_bounce"),SpriteManifest.tapExcerpt(maid.actions.get("jelly_bounce"),12),12,4000);
        testTap(claude.actions.get(ClaudePetPack.TAP),ClaudePetPack.tapExcerpt(claude.actions.get(ClaudePetPack.TAP)),42,10000);
        int policies=0;
        for (int mask=0;mask<16;mask++) {
            boolean expanded=(mask&1)!=0, typing=(mask&2)!=0, hidden=(mask&4)!=0, visible=(mask&8)!=0;
            check(OverlayInputPolicy.focus(expanded,typing,hidden,visible)==(mask==11),"focus mask "+mask);
            policies++;
        }
        System.out.println("PASS 957 extensions; 6 valid/invalid pack paths; 29/166 actions; 2 original 500 ms excerpts; "+policies+" focus combinations");
    }

    private static void terms(String text,Set<String> out,boolean names) {
        for (String row:text.split("\n")) {
            if (row.startsWith("#")) continue;
            String[] f=row.split("\t",-1);
            if (f.length<2) continue;
            out.add(BrainPack.key(f[0]));
            if (names) {
                out.add(BrainPack.key(f[1]));
                if (f.length>=4) for (String term:f[3].split("\\|")) out.add(BrainPack.key(term));
            }
        }
    }

    private static void testTap(SpriteManifest.Action source,SpriteManifest.Action shortClip,int start,long originalMs) {
        check(source.totalMs==originalMs && shortClip.frames.size()==6 && shortClip.totalMs==500
            && SpriteManifest.prefixDuration(shortClip,6)==500 && SpriteManifest.frameAt(shortClip,500)==-1,"tap duration");
        for (int i=0;i<6;i++) check(source.frames.get(start+i)==shortClip.frames.get(i),"original frame order");
    }

    private static byte[] read(Path path) throws IOException {
        try (var in=AssetStreams.text(Files.newInputStream(path))) {return in.readAllBytes();}
    }

    private static byte[] build(String brain,String base,byte[] stats,byte[] terms,boolean wrongDigest,boolean extra) throws Exception {
        JSONObject json=new JSONObject().put("format",1).put("brain",brain).put("version","local-test")
            .put("base_content_sha256",base).put("stat_sha256",wrongDigest?"wrong":BrainPack.sha(stats)).put("term_sha256",BrainPack.sha(terms));
        ByteArrayOutputStream buffer=new ByteArrayOutputStream();
        try (ZipOutputStream out=new ZipOutputStream(buffer)) {
            write(out,"manifest.json",json.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
            write(out,"stat-delta.tsv",stats);
            write(out,"term-delta.tsv",terms);
            if (extra) write(out,"../escape",new byte[]{1});
        }
        return buffer.toByteArray();
    }

    private static void write(ZipOutputStream out,String name,byte[] bytes) throws Exception {
        out.putNextEntry(new ZipEntry(name));
        out.write(bytes);
        out.closeEntry();
    }

    private interface Checked {void run() throws Exception;}
    private static void rejected(Checked bad) throws Exception {
        try {bad.run();throw new AssertionError("invalid pack accepted");}
        catch (IOException expected) {}
    }
}
