package tw.poepocket.reader;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

public final class ItemEvidenceCheck {
    private static final Path DATA=Path.of("android-reader/assets/itemdb/poe1-330.tsv.gz");

    public static void main(String[] args) throws Exception {
        ItemEvidence db=new ItemEvidence(Files.newInputStream(DATA));
        ItemEvidence.Result zh=db.inspect(List.of("烈炎之袍","學者之袍","+58% 火焰抗性","物品等級：83"));
        expect(zh.nameRef.equals("Cloak of Flame") && zh.level.equals("83") && zh.rarity.equals("傳奇"),"Chinese unique");
        ItemEvidence.Result en=db.inspect(List.of("Rarity: Unique","Cloak of Flame","Scholar's Robe","+58% to Fire Resistance","Corrupted"));
        expect(en.name.equals("烈炎之袍") && en.base.equals("學者之袍") && en.corruption.equals("已腐化"),"English unique / zh display");
        expect(en.affixes.stream().anyMatch(m->m.verifiedIdentity&&!m.ids.isEmpty()),"canonical stat IDs");
        ItemEvidence.Result sameBase=db.inspect(List.of("Rarity: Unique","Gold Ring"));
        expect(sameBase.name.isEmpty(),"base does not identify unique");
        expect(db.inspect(List.of("Andvarius","Gold Ring")).nameRef.equals("Andvarius"),"same base first unique");
        expect(db.inspect(List.of("Ventor's Gamble","Gold Ring")).nameRef.equals("Ventor's Gamble"),"same base second unique");
        ItemEvidence.Result confirmed=db.inspect(List.of("Cloak of Flame","Scholar's Robe","+58% to Fire Resistance (explicit)"));
        expect(confirmed.affixes.get(0).verifiedRoll,"documented ordinary unique roll");
        for (String[] rare:new String[][]{
            {"稀有度：稀有","暮色之面","金光戒指"},
            {"Rarity: Rare","Doom Eye","Gold Ring"}}) {
            ItemEvidence.Result item=db.inspect(List.of(rare));
            expect(item.rarity.equals("稀有") && item.name.contains("原文待確認") && item.baseRef.equals("Gold Ring"),"rare");
        }
        ItemEvidence.Result special=db.inspect(List.of("+58% to Fire Resistance (fractured)"));
        expect(special.affixes.get(0).category.equals("fractured"),"special stat type");
        ItemEvidence.Result bad=db.inspect(List.of("inna peau","+5396","925% SEE","+5396% to Fire Resistance"));
        expect(bad.name.isEmpty() && bad.affixes.stream().noneMatch(m->m.verifiedRoll),"unverified numeric values");
        expect(bad.affixes.stream().filter(m->m.verifiedIdentity).count()==1,"reject garbage labels");
        ItemEvidence.Result impossible=db.inspect(List.of("Cloak of Flame","Scholar's Robe","+5396% to Fire Resistance"));
        expect(impossible.affixes.get(0).outsideDocumentedRoll,"reject impossible ordinary unique roll");
        expect(en.affixes.get(0).category.equals("待確認")&&!en.affixes.get(0).verifiedRoll,"ambiguous affix type");
        System.out.println("PASS: bilingual, unique, rare, special, ambiguous and invalid-roll checks");
    }

    private static void expect(boolean valid,String message) {
        if (!valid) throw new AssertionError(message);
    }
}
