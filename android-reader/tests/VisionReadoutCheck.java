package tw.poepocket.reader;
import java.nio.file.Files;
import java.nio.file.Path;
import org.json.JSONArray;
import org.json.JSONObject;

public final class VisionReadoutCheck {
    public static void main(String[] args) throws Exception {
        ItemEvidence database=new ItemEvidence(Files.newInputStream(Path.of("android-reader/assets/itemdb/poe1-330.tsv.gz")));
        JSONObject input=new JSONObject().put("name","Cloak of Flame").put("base","Scholar's Robe").put("rarity","unique")
            .put("affixes",new JSONArray().put(new JSONObject().put("text","+58% to Fire Resistance (explicit)")
                .put("values",new JSONArray().put(58))).put(new JSONObject()
                .put("text","# Fire Damage invented by model").put("values",new JSONArray().put(1000))));
        ItemEvidence.Result result=VisionReadout.verify(database,input);
        if (!result.nameRef.equals("Cloak of Flame")||!result.baseRef.equals("Scholar's Robe"))
            throw new AssertionError("Expected validated name and base");
        if (!result.affixes.get(0).verifiedIdentity||!result.affixes.get(0).modelValuesAgree
            ||result.affixes.get(0).verifiedRoll||result.affixes.get(1).verifiedIdentity)
            throw new AssertionError("Expected model values to remain unverified");
        input.getJSONArray("affixes").getJSONObject(0).put("values",new JSONArray().put(25));
        if (VisionReadout.verify(database,input).affixes.get(0).modelValuesAgree)
            throw new AssertionError("Conflicting numbers should not agree");
        System.out.println("PASS: structured name/base and affixes validated through the POE1 database. Uncertain and fabricated input remain unverified.");
    }
}
