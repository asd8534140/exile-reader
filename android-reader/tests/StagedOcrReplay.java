package tw.poepocket.reader;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

public final class StagedOcrReplay {
    public static void main(String[] args) throws Exception {
        long started=System.nanoTime();
        Path root=Path.of("android-reader/assets/itemdb");
        EquipmentHints hints=new EquipmentHints(Files.newInputStream(root.resolve("base-categories.tsv")),
            Files.newInputStream(root.resolve("unique-fingerprints.tsv")))
            .loadRare(Files.newInputStream(root.resolve("rare-roll-bands.tsv")));
        ItemEvidence db=new ItemEvidence(Files.newInputStream(root.resolve("poe1-330.tsv.gz")),hints);
        long load=Math.round((System.nanoTime()-started)/1e6);
        for (String arg:args) {
            JSONObject input=new JSONObject(Files.readString(Path.of(arg)));
            JSONArray rows=input.getJSONArray("results");
            JSONObject raw=find(rows,"raw"), masked=find(rows,"masked"), heading=find(rows,"heading");
            List<String> rawLines=lines(raw);
            List<String> maskedLines=lines(masked);
            List<String> header=lines(heading);
            String color=input.getString("color");
            List<List<String>> reads=List.of(rawLines,combine(header,rawLines),maskedLines,combine(header,maskedLines));
            double[] confidence={raw.getDouble("confidence"),raw.getDouble("confidence"),masked.getDouble("confidence"),masked.getDouble("confidence")};
            long matching=System.nanoTime();
            ItemEvidence.Result best=null;
            double score=Double.NEGATIVE_INFINITY;
            boolean early=false;
            for (int i=0;i<reads.size();i++) {
                ItemEvidence.Result result=db.inspect(reads.get(i),i==0?"":color);
                double rank=result.score+confidence[i]/100;
                if (rank>score) {best=result;score=rank;}
                if (arg.endsWith("staged.json")&&i<2&&ItemEvidence.sufficientForFirstPass(best)) {early=true;break;}
            }
            if (best==null || !best.nameRef.equals("The Searing Touch") || !best.baseRef.equals("Lathi"))
                throw new AssertionError("Artifact identity changed: "+arg);
            long time=Math.round((System.nanoTime()-matching)/1e6);
            long candidates=best.affixes.stream().filter(a->!a.ref.isEmpty()).count();
            long verified=best.affixes.stream().filter(a->a.verifiedRoll).count();
            if (verified!=0 || candidates<2) throw new AssertionError("Do not verify damaged rolls or lose known candidates");
            System.out.println(arg+" · "+best.name+" / "+best.base+" · 詞綴候選 "+candidates
                +" · 數值確認 "+verified+" · 資料載入 "+load+" ms · 比對 "+time+" ms · 提前結束 "+early);
        }
    }

    private static JSONObject find(JSONArray rows,String label) throws Exception {
        for (int i=0;i<rows.length();i++) {
            JSONObject row=rows.getJSONObject(i);
            if (label.equals(row.getString("label"))) return row;
        }
        throw new IllegalArgumentException(label);
    }
    private static List<String> lines(JSONObject row) throws Exception {
        List<String> lines=new ArrayList<>();
        JSONArray json=row.getJSONArray("lines");
        for (int i=0;i<json.length();i++) lines.add(json.getString(i));
        return lines;
    }
    private static List<String> combine(List<String> heading,List<String> body) {
        List<String> result=new ArrayList<>(heading.subList(0,Math.min(2,heading.size())));
        result.addAll(body);
        return result;
    }
}
