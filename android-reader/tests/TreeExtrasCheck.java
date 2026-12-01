package tw.poepocket.reader;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 天賦專精／紋身／符文嫁接清單（GPT #7248708811-4）：PoB 存檔的 masteryEffects 與 &lt;Overrides&gt; → 英文原文（pinned PoB）＋
 * 專精先查正式詞綴，再用匯入的語言包逐字對照或完整英文；語言包整包檢查（版本、語系、格式）。
 * 參數：tests/fixtures/pob-tattoo.xml assets/itemdb/mastery-effects.tsv
 */
public final class TreeExtrasCheck {
    static int fail=0;
    static void check(boolean ok,String what) {System.out.println((ok?"  ok   ":"  FAIL ")+what); if (!ok) fail++;}

    public static void main(String[] a) throws Exception {
        PobCode.Build build=PobCode.parseXml(Files.readString(Path.of(a[0]),StandardCharsets.UTF_8));
        Map<Integer,TreeExtras.Effect> effects=TreeExtras.loadEffects(new java.io.FileInputStream(a[1]));
        check(effects.size()==353 && effects.values().stream().allMatch(e->!e.lines.isEmpty() && e.lines.stream().noneMatch(String::isBlank)),
            "pinned PoB 3_30 的 353 條專精效果均有完整原文");
        PobCode.Spec spec=build.specs.get(0);
        check(spec.masteries.size()==2 && spec.masteries.get(10141)==19002,"讀到機體選的專精 "+spec.masteries);
        check(spec.overrides.size()==2,"讀到紋身＋符文嫁接（沒有名稱的 Override 照 PoB 略過）："+spec.overrides.size());

        // no language pack: English originals, marked
        List<TreeExtras.Row> rows=TreeExtras.rows(spec,effects,null,null);
        check(rows.size()==4 && TreeExtras.summary(rows).equals("專精 2 · 紋身 1 · 符文嫁接 1"),"清單："+TreeExtras.summary(rows));
        TreeExtras.Row recovery=rows.get(0);
        check(recovery.title.equals("Recovery Mastery") && recovery.lines.get(0).equals("3% chance to Recover all Life when you Kill an Enemy") && !recovery.translated(),
            "專精：英文原文來自 pinned tree，沒有語言包 → 未收錄");
        check(rows.get(1).title.startsWith("未知的專精效果 #99999") && rows.get(1).lines.isEmpty(),"別版本的效果 id 不猜");
        check(rows.get(2).kind.equals("紋身") && rows.get(2).title.equals("Tattoo of the Hinekora Warrior") && rows.get(2).lines.equals(List.of("3% increased maximum Energy Shield")),"紋身：名稱與詞綴照 PoB 存的");
        check(rows.get(3).kind.equals("符文嫁接") && rows.get(3).lines.size()==2,"符文嫁接：在最後、兩行");

        // a language pack translates only what it has, exactly
        String pack="{\"meta\":{\"game\":\"poe1\",\"locale\":\"zh-Hant-TW\",\"packVersion\":9,\"pobCommit\":\"5606cc64fa9f15694e69001a52b90aa968d01a86\",\"treeVersion\":\"3.30\"},"
            +"\"exact\":{\"Recovery Mastery\":\"恢復專精\",\"3% chance to Recover all Life when you Kill an Enemy\":\"擊殺敵人時有 3% 機率恢復全部生命\",\"Tattoo of the Hinekora\":\"不該配到\"}}";
        PobZhPack.Result ok=PobZhPack.read(pack,"tree.json");
        check(ok.problem==null && ok.exact.size()==3 && ok.packVersion==9,"語言包格式通過（"+ok.exact.size()+" 條）");
        List<TreeExtras.Row> zh=TreeExtras.rows(spec,effects,ok.exact::get,null);
        check(zh.get(0).translated() && zh.get(0).titleZh.equals("恢復專精"),"有逐字對照的專精顯示繁中");
        check(zh.get(2).titleZh==null && !zh.get(2).translated(),"只有前半段相同的英文不會被配上（逐字，不猜）");

        try (java.io.InputStream catalog=Files.newInputStream(Path.of(a[1]).resolveSibling("stat-catalog.tsv.gz"))) {
            SearchKnowledge.installCatalog(catalog);
        }
        ModTranslator official=new ModTranslator(SearchKnowledge.catalogZh(),SearchKnowledge.catalogEn());
        List<TreeExtras.Row> localized=TreeExtras.rows(spec,effects,ok.exact::get,official::translate);
        check(localized.get(0).linesZh.get(0).equals("當你擊殺敵人時，有 3% 機率恢復全部生命")
            && localized.get(0).lines.equals(recovery.lines),"優先使用本地正式詞綴，保留原始數值與英文");
        PobCode.Spec all=new PobCode.Spec("全部專精","3_30",0,0);
        for (int id:effects.keySet()) all.masteries.put(id,id);
        List<TreeExtras.Row> options=TreeExtras.rows(all,effects,null,official::translate);
        check(options.size()==353 && options.stream().anyMatch(r->r.linesZh.contains(null) && !r.lines.isEmpty()),
            "353 條都能產出效果列，未收錄的譯文保留完整英文");

        // whole-pack checks
        check(PobZhPack.read(pack.replace("5606cc64fa9f","1234567890ab"),"tree.json").problem.contains("PoB 版本不同"),"別的 PoB 版本整包拒絕");
        check(PobZhPack.read(pack.replace("zh-Hant-TW","zh-Hans"),"tree.json").problem.contains("語系"),"別的語系整包拒絕");
        check(PobZhPack.read("{\"exact\":{}}","tree.json").problem!=null && PobZhPack.read("not json","x").problem!=null,"沒有 meta／壞 JSON 拒絕");
        check(PobZhPack.read(pack.replace("\"恢復專精\"","3"),"tree.json").problem!=null,"譯文不是文字 → 整包拒絕");
        // a ZIP language pack: tree.json is taken from inside it
        java.io.ByteArrayOutputStream zipped=new java.io.ByteArrayOutputStream();
        try (java.util.zip.ZipOutputStream z=new java.util.zip.ZipOutputStream(zipped)) {
            z.putNextEntry(new java.util.zip.ZipEntry("pob-zh/ui.json"));z.write("{}".getBytes(StandardCharsets.UTF_8));z.closeEntry();
            z.putNextEntry(new java.util.zip.ZipEntry("pob-zh/tree.json"));z.write(pack.getBytes(StandardCharsets.UTF_8));z.closeEntry();
        }
        PobZhPack.Result fromZip=PobZhPack.readFile(zipped.toByteArray());
        check(fromZip.problem==null && fromZip.source.endsWith("tree.json") && fromZip.exact.size()==3,"ZIP 語言包取裡面的 tree.json");
        java.io.ByteArrayOutputStream noTree=new java.io.ByteArrayOutputStream();
        try (java.util.zip.ZipOutputStream z=new java.util.zip.ZipOutputStream(noTree)) {z.putNextEntry(new java.util.zip.ZipEntry("gems.json"));z.write("{}".getBytes(StandardCharsets.UTF_8));z.closeEntry();}
        check(PobZhPack.readFile(noTree.toByteArray()).problem.contains("沒有 tree.json"),"ZIP 裡沒有 tree.json → 說清楚，不亂用別的檔");
        // the PobBench private pack shape: flat files + MANIFEST.json (sizes, SHA-256); tree.json may carry only "exact"
        String bare="{\"exact\":{\"Recovery Mastery\":\"恢復專精\"}}";
        byte[] bareBytes=bare.getBytes(StandardCharsets.UTF_8);
        String manifest="{\"schemaVersion\":1,\"locale\":\"zh-Hant-TW\",\"pobCommit\":\"5606cc64fa9f15694e69001a52b90aa968d01a86\",\"version\":\"0.9\","
            +"\"files\":{\"tree.json\":{\"bytes\":"+bareBytes.length+",\"sha256\":\""+PobZhPack.sha256(bareBytes)+"\"}}}";
        PobZhPack.Result flat=PobZhPack.readFile(zip("MANIFEST.json",manifest.getBytes(StandardCharsets.UTF_8),"tree.json",bareBytes));
        check(flat.problem==null && flat.exact.size()==1 && flat.label.equals("0.9"),"私人包格式（MANIFEST＋平放 tree.json）可匯入："+(flat.problem==null?"v"+flat.label:flat.problem));
        PobZhPack.Result tampered=PobZhPack.readFile(zip("MANIFEST.json",manifest.getBytes(StandardCharsets.UTF_8),"tree.json",bare.replace("恢復","回復").getBytes(StandardCharsets.UTF_8)));
        check(tampered.problem!=null && (tampered.problem.contains("SHA-256") || tampered.problem.contains("大小")),"tree.json 和 MANIFEST 對不上 → 整包拒絕（"+tampered.problem+"）");
        PobZhPack.Result otherCommit=PobZhPack.readFile(zip("MANIFEST.json",manifest.replace("5606cc64fa9f","1234567890ab").getBytes(StandardCharsets.UTF_8),"tree.json",bareBytes));
        check(otherCommit.problem!=null && otherCommit.problem.contains("PoB 版本不同"),"MANIFEST 的 PoB commit 不同 → 拒絕");
        System.out.println(fail==0?"PASS: tree extras (masteries / tattoos / runegrafts from the build, English originals, exact-only language pack)":"FAILED: "+fail);
        if (fail>0) System.exit(1);
    }

    private static byte[] zip(String n1,byte[] d1,String n2,byte[] d2) throws java.io.IOException {
        java.io.ByteArrayOutputStream out=new java.io.ByteArrayOutputStream();
        try (java.util.zip.ZipOutputStream z=new java.util.zip.ZipOutputStream(out)) {
            z.putNextEntry(new java.util.zip.ZipEntry(n1));z.write(d1);z.closeEntry();
            z.putNextEntry(new java.util.zip.ZipEntry(n2));z.write(d2);z.closeEntry();
        }
        return out.toByteArray();
    }
}
