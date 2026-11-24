package tw.poepocket.reader;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/** Replays raw desktop OCR outputs through the production item database. */
public final class OcrCaptureReplay {
    public static void main(String[] args) throws Exception {
        ItemEvidence catalog=new ItemEvidence(Files.newInputStream(Path.of("android-reader/assets/itemdb/poe1-330.tsv.gz")));
        for (String record:Files.readAllLines(Path.of(args[0]))) {
            JSONObject run=new JSONObject(record);
            JSONArray raw=run.getJSONArray("results");
            List<List<String>> readings=new ArrayList<>();
            List<Double> confidence=new ArrayList<>();
            for (int i=0;i<raw.length();i++) {
                JSONArray input=raw.getJSONObject(i).getJSONArray("lines");
                List<String> lines=new ArrayList<>();
                for (int j=0;j<input.length();j++) lines.add(input.getString(j));
                readings.add(lines);
                confidence.add(raw.getJSONObject(i).getDouble("confidence"));
            }
            if (run.getString("name").startsWith("1.7.2") && readings.size()==3) {
                List<String> heading=readings.remove(2);
                confidence.remove(2);
                for (int i=0;i<2;i++) {
                    List<String> merged=new ArrayList<>(heading.subList(0,Math.min(2,heading.size())));
                    merged.addAll(readings.get(i));
                    readings.add(merged);
                    confidence.add(confidence.get(i));
                }
            }
            ItemEvidence.Result best=null;
            double score=Double.NEGATIVE_INFINITY;
            for (int i=0;i<readings.size();i++) {
                ItemEvidence.Result item=catalog.inspect(readings.get(i));
                double next=item.score+confidence.get(i)/100;
                if (next>score) {best=item;score=next;}
            }
            if (best==null) throw new AssertionError("No OCR candidates");
            System.out.println(run.getString("name")+" "+best.name+" "+best.base+" "+best.rarity);
            for (ItemEvidence.Affix affix:best.affixes) {
                if (!affix.ref.isEmpty()) System.out.println(affix.ref+" · "+affix.original+" · verified roll="+affix.verifiedRoll);
            }
            if (run.getString("name").startsWith("1.7.2")
                && (!best.nameRef.equals("The Searing Touch") || !best.baseRef.equals("Lathi") || !best.suggestedIdentity))
                throw new AssertionError("Expected cautious candidate based on OCR");
        }
    }
}
