package tw.poepocket.reader;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

public final class EquipmentHintsCheck {
    public static void main(String[] args) throws Exception {
        Path data=Path.of("android-reader/assets/itemdb");
        EquipmentHints hints=new EquipmentHints(Files.newInputStream(data.resolve("base-categories.tsv")),
            Files.newInputStream(data.resolve("unique-fingerprints.tsv")))
            .loadRare(Files.newInputStream(data.resolve("rare-roll-bands.tsv")));
        ItemEvidence db=new ItemEvidence(Files.newInputStream(data.resolve("poe1-330.tsv.gz")),hints);
        String saved=Files.readAllLines(Path.of("android-reader/tests/3472-ocr-v1.7.3-regression.jsonl")).get(1);
        JSONArray passes=new JSONObject(saved).getJSONArray("results");
        JSONArray body=passes.getJSONObject(0).getJSONArray("lines");
        JSONArray heading=passes.getJSONObject(2).getJSONArray("lines");
        java.util.ArrayList<String> read=new java.util.ArrayList<>();
        read.add(heading.getString(1)); // Drop the name: keep the actual misread base.
        for (int i=0;i<body.length();i++) read.add(body.getString(i));
        ItemEvidence.Result result=db.inspect(read,"unique");
        expect(result.suggestedIdentity && result.nameRef.equals("The Searing Touch"),"actual OCR without name");
        expect(result.candidates.get(0).matchedMods>=2 && result.knownMods.isEmpty(),"fingerprint is a proposal");
        ItemEvidence.choose(result,result.candidates.get(0));
        expect(result.knownMods.size()==6,"database modifiers after selection");
        expect(result.affixes.stream().anyMatch(a->a.outsideDocumentedRoll && !a.verifiedRoll),"OCR roll rejected");
        ItemEvidence.Result staff=db.inspect(List.of("長杖","87% increased Fire Damage"),"unique");
        expect(staff.candidates.size()>1 && staff.candidates.stream().allMatch(c->"Staff".equals(hints.categories.get(c.baseRef))),
            "type context limits candidate pool");
        ItemEvidence.Result rings=db.inspect(List.of("Gold Ring","Rarity: Unique"),"unique");
        expect(rings.candidates.size()>1 && rings.nameRef.isEmpty(),"same-base ambiguity");
        ItemEvidence.Result rare=db.inspect(List.of("Rarity: Rare","Lathi","Item Level: 83"),"unique");
        expect(rare.candidates.isEmpty() && "83".equals(rare.level),"explicit rarity beats color");
        ItemEvidence.Result lowLevel=db.inspect(List.of("Rarity: Rare","Lathi","Item Level: 12",
            "87% increased Fire Damage (explicit)","87% increased Fire Damage (crafted)"));
        expect(lowLevel.affixes.get(0).rangeNote.startsWith("超出") && lowLevel.affixes.get(1).rangeNote.isEmpty(),
            "item level check excludes non-natural modifier sources");
        ItemEvidence.Result highLevel=db.inspect(List.of("Rarity: Rare","Lathi","Item Level: 40",
            "87% increased Fire Damage (explicit)"));
        expect(highLevel.affixes.get(0).rangeNote.startsWith("符合") && !highLevel.affixes.get(0).verifiedRoll,
            "legal value is still unverified");
        System.out.println("PASS: actual nameless OCR replay, roll rejection, fixed modifiers, gear category, same-base ambiguity, and explicit rarity");
    }
    private static void expect(boolean ok,String stage) {
        if (!ok) throw new AssertionError(stage);
    }
}
