package tw.poepocket.reader;

import org.json.JSONObject;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * JVM check of the v1.8.0 text path on real ExileAppraiser output (appraiser/test/dump.cjs).
 * Usage: java ... AppraisalCheck <dump dir>   (run from the directory containing android-reader)
 */
public final class AppraisalCheck {
    public static void main(String[] args) throws Exception {
        Path dir=Path.of(args[0]);
        TierLadders ladders=new TierLadders(Files.newInputStream(Path.of("android-reader/assets/itemdb/tier-ladders.tsv.gz")));

        // Item text detection, including notification-style truncation.
        String armour=Files.readString(dir.resolve("body-armour-q20-rare.txt"),StandardCharsets.UTF_8);
        expect(ItemText.looksLikeItem(armour) && ItemText.looksComplete(armour),"complete item text");
        expect(ItemText.looksLikeItem("[12:00] 小號: "+armour),"chat prefix removed");
        expect(ItemText.clean("[12:00] 小號: "+armour).startsWith("物品種類"),"clean starts at header");
        String cut=armour.substring(0,armour.indexOf("--------")+9);
        expect(!ItemText.looksComplete(cut),"truncated after first separator");
        expect(!ItemText.looksComplete(armour.substring(0,armour.length()/2)+"…"),"ellipsis truncation");
        expect(!ItemText.looksLikeItem("你好，今晚打王嗎？"),"chat message ignored");

        // Rare rule: natural single-stat T1/T2 rows checked, min = T2 lower bound, no max.
        Appraisal rare=new Appraisal(new JSONObject(Files.readString(dir.resolve("body-armour-q20-rare.json"))),ladders);
        expect(rare.rarity.equals("Rare") && rare.baseRef.equals("Necrotic Armour"),"rare identity");
        Appraisal.Row cold=row(rare,"explicit","冰冷抗性"), mana=row(rare,"explicit","最大魔力"),
            suppress=row(rare,"explicit","壓抑"), hybrid=row(rare,"explicit","暈眩恢復");
        expect(cold.enabled && cold.tier==2 && cold.range.min.equals("42") && cold.range.max.isEmpty(),"T2 cold res -> >=42 ("+cold.range.min+")");
        expect(cold.bands.size()>2 && cold.band(1)!=null,"cold res ladder loaded ("+cold.bands.size()+" tiers)");
        expect(mana.enabled && mana.tier==1 && mana.range.max.isEmpty() && mana.band(2)!=null
            && mana.range.min.equals(Integer.toString(mana.band(2).min)),"T1 mana -> T2 min "+mana.range.min);
        expect(suppress.enabled && suppress.range.min.equals("17"),"T2 suppression -> >=17 ("+suppress.range.min+")");
        expect(!hybrid.enabled && hybrid.bands.size()==1,"hybrid mod keeps upstream default and own range only");
        Appraisal.Row eldritch=row(rare,"eldritch","暴擊加成");
        expect(!eldritch.enabled,"non-natural eldritch implicit untouched");
        org.json.JSONArray edits=rare.statEdits();
        expect(edits.length()==rare.rows.size(),"one edit per row");
        JSONObject coldEdit=edits.getJSONObject(rare.rows.indexOf(cold));
        expect(!coldEdit.getBoolean("disabled") && coldEdit.getDouble("min")==42 && coldEdit.isNull("max"),"edit JSON");
        // Hand a round-trip edit to the Node harness: cold res exact 44.
        cold.range.min="44";cold.range.max="44";
        Files.writeString(dir.resolve("edits.json"),new JSONObject().put("fixture","body-armour-q20-rare")
            .put("preset",rare.presetId).put("stats",rare.statEdits()).put("filters",rare.filterEdits()).toString());

        // Plain Ctrl+C rare (no tiers in the text): tier inferred from the base ladder by value.
        Appraisal plain=new Appraisal(new JSONObject(Files.readString(dir.resolve("body-armour-plain.json"))),ladders);
        Appraisal.Row pCold=row(plain,"explicit","冰冷抗性"), pMana=row(plain,"explicit","最大魔力");
        expect(pCold.inferred && pCold.tier==2 && pCold.enabled && pCold.range.min.equals("42") && pCold.range.max.isEmpty(),
            "plain text: cold res inferred T2 -> >=42 ("+pCold.tier+", "+pCold.range.min+")");
        expect(pMana.inferred && pMana.tier==1 && pMana.enabled && pMana.range.min.equals("65"),"plain text: mana inferred T1 -> T2 floor 65");
        expect(plain.rows.stream().noneMatch(r->r.fixed),"plain rare text: no stat marked fixed");

        // Unique: fixed values are flagged; identity kept.
        Appraisal unique=new Appraisal(new JSONObject(Files.readString(dir.resolve("boots-unique-vestigial-01.json"))),ladders);
        expect(unique.rarity.equals("Unique") && !unique.item.optString("name").isEmpty(),"unique identity");
        long fixed=unique.rows.stream().filter(r->r.fixed).count(), variable=unique.rows.stream().filter(r->r.hasRoll&&!r.fixed&&!r.bands.isEmpty()).count();
        expect(variable>0,"unique variable rolls carry their legal range ("+variable+" variable, "+fixed+" fixed)");
        expect(unique.rows.stream().noneMatch(r->r.tier>0 && r.enabled && r.note.startsWith("T")),"rare rule not applied to uniques");

        // Misread numbers: impossible values are flagged; real values are not.
        UniqueRanges uniques=new UniqueRanges(Files.newInputStream(Path.of("android-reader/assets/itemdb/unique-fingerprints.tsv")),Files.newInputStream(Path.of("android-reader/assets/itemdb/unique-ranges.tsv")));
        expect(plain.rows.stream().noneMatch(r->!r.suspect.isEmpty() && r.impossible),"plain rare: no impossible values");
        Appraisal misread=new Appraisal(new JSONObject(Files.readString(dir.resolve("body-armour-misread.json"))),ladders,uniques);
        Appraisal.Row badCold=row(misread,"explicit","冰冷抗性");
        expect(badCold.impossible && badCold.suspect.contains("低於"),"rare +4% cold res flagged: "+badCold.suspect);
        Appraisal goodUnique=new Appraisal(new JSONObject(Files.readString(dir.resolve("boots-unique-vestigial-01.json"))),ladders,uniques);
        expect(goodUnique.rows.stream().allMatch(r->r.suspect.isEmpty()),"advanced unique text: nothing flagged");
        Appraisal badUnique=new Appraisal(new JSONObject(Files.readString(dir.resolve("boots-unique-misread.json"))),ladders,uniques);
        Appraisal.Row badEvasion=row(badUnique,"explicit","閃避值");
        expect(badEvasion.impossible && badEvasion.suspect.contains("80~120"),"plain unique 8% evasion flagged: "+badEvasion.suspect);
        expect(row(badUnique,"explicit","火焰抗性").suspect.isEmpty(),"plain unique 36% fire res ok");

        // Price summary line: dominant currency, median of the cheapest five.
        org.json.JSONArray listings=new org.json.JSONArray("[{amount:1,currency:'chaos'},{amount:18,currency:'divine'},{amount:20,currency:'divine'},"
            +"{amount:21,currency:'divine'},{amount:25,currency:'divine'},{amount:30,currency:'divine'},{amount:90,currency:'divine'}]");
        String summary=Appraisal.suggestion(listings);
        expect(summary.equals("建議 21 神聖石 · 最低 18"),"price summary: "+summary);

        // Gem: level/quality come from item JSON, no stat rows required.
        Appraisal gem=new Appraisal(new JSONObject(Files.readString(dir.resolve("gem-support-01.json"))),ladders);
        expect(gem.item.has("gemLevel"),"gem level parsed ("+gem.item.optInt("gemLevel")+", q"+gem.item.optInt("quality")+")");
        expect(gem.filters.has("gemLevel"),"gem level filter present");

        expect(Appraisal.friendlyTradeError("Retry after 5 seconds").contains("5 秒"),"rate-limit message");
        System.out.println("PASS: item text detection/truncation, rare T1/T2 defaults with T2 floor, hybrid/eldritch untouched, unique ranges, gem fields, edit JSON");
    }

    private static Appraisal.Row row(Appraisal item,String tag,String text) {
        for (Appraisal.Row row:item.rows) if (row.tag.equals(tag) && row.text.contains(text)) return row;
        throw new AssertionError("row not found: "+tag+" "+text);
    }

    private static void expect(boolean ok,String stage) {
        if (!ok) throw new AssertionError(stage);
        System.out.println("  ok  "+stage);
    }
}
