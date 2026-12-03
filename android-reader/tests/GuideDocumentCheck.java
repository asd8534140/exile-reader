package tw.poepocket.reader;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

final class GuideDocumentCheck {
    private static final String ID="e5b01b0b-a9b6-489f-ac93-b1f249a39686";
    private static final String BASE="https://mobalytics.gg/poe/builds/pohx-righteous-fire-chieftain";
    private static final String LINK=BASE+"?ws-ngf5-f7d82102-7e77-4a44-ad24-33b67e8ae7bf=activeVariantId%2C"+ID;

    private static void check(boolean ok,String detail) {
        if (!ok) throw new AssertionError(detail);
    }

    public static void main(String[] args) {
        GuideDocument.Source source=GuideDocument.source(LINK);
        check(source!=null && LINK.equals(source.url) && ID.equals(source.variant),"preserve exact user variant");
        check(GuideDocument.source(BASE).variant==null,"absence of variant");
        check(GuideDocument.source(LINK+"&ws-other=activeVariantId%2C00000000-0000-0000-0000-000000000000").variant==null,
            "conflicting variant explicitly unavailable");
        check(GuideDocument.source("https://maxroll.gg/poe/build-guides/example").provider==GuideDocument.Provider.MAXROLL,"Maxroll guide");
        check(GuideDocument.source("https://www.pohx.net/").provider==GuideDocument.Provider.POHX,"Pohx source");
        check(GuideDocument.source("https://pobb.in/fixture_1").provider==GuideDocument.Provider.POBBIN,"pobb source");
        check(GuideDocument.source("http://mobalytics.gg/poe/builds/x")==null,"require HTTPS");
        check(GuideDocument.source("https://mobalytics.gg@bad.example/poe/builds/x")==null,"reject credentials");
        check(GuideDocument.source("https://mobalytics.gg.preview.example/poe/builds/x")==null,"exact domain");
        check(GuideDocument.source("https://mobalytics.gg/poe/builds/../other")==null,"reject path traversal");
        String raw="## 77–90\r\nReplace at level 82, keep 85% Fire Resistance.\r\n### Skills\r\nTrap 20/20\r\n"
            +"## 90+\r\nUpgrade only if armour stays above 12,000.\r\n";
        GuideDocument guide=GuideDocument.fromPaste(source,"測試攻略","作者","3.30",LocalDate.of(2026,11,26),raw);
        check(guide.stages.size()==2 && guide.stages.get(0).heading.equals("77–90"),"explicit stages");
        check(guide.stages.get(0).original.contains("85%") && guide.stages.get(1).original.contains("12,000"),"numbers untouched");
        check(guide.confirmedPob(0)==null,"never infer import from guide link");
        GuideDocument translated=guide.withStageDetails(0,"82 等更換並維持 85% 火抗","https://pobb.in/fixture_1");
        check(translated.stages.get(0).original.equals(guide.stages.get(0).original),"separate translation");
        check(translated.confirmedPob(0).equals("https://pobb.in/fixture_1") && translated.confirmedPob(1)==null,"stage-specific PoB");
        try {
            guide.withStageDetails(1,"","https://mobalytics.gg/poe/builds/another");
            throw new AssertionError("unverified guide URL entered as PoB");
        } catch (IllegalArgumentException expected) {}
        GuideDocument single=GuideDocument.fromPaste(null,null,null,null,null,"無階段的一段原文");
        check(single.stages.size()==1 && single.stages.get(0).original.equals("無階段的一段原文"),"no invented stage");
        GuideDocument empty=GuideDocument.fromPaste(source,null,null,null,null,"");
        check(empty.stages.isEmpty(),"source-only fallback");
        List<GuideProgress.Saved> stored=GuideProgress.update(Collections.emptyList(),new GuideProgress.Saved(source,1,true));
        stored=GuideProgress.update(stored,new GuideProgress.Saved(GuideDocument.source(BASE),0,false));
        List<GuideProgress.Saved> decoded=GuideProgress.decode(GuideProgress.encode(stored));
        check(decoded.size()==2 && decoded.get(1).stage==1 && decoded.get(1).favorite && LINK.equals(decoded.get(1).source.url),
            "keep variant reading position and favorite independent");
        check(GuideProgress.decode("[{\"url\":\"https://evil.example\",\"stage\":2}]").isEmpty(),"sanitize storage");
        List<GuideProgress.Saved> filled=new ArrayList<>(stored);
        for (int i=0;i<GuideProgress.LIMIT;i++) {
            filled=GuideProgress.update(filled,new GuideProgress.Saved(GuideDocument.source("https://pohx.net/?item="+i),0,false));
        }
        check(filled.size()==GuideProgress.LIMIT && filled.stream().anyMatch(e->LINK.equals(e.source.url)), "bound recent links and preserve favorites");
        System.out.println("PASS: guide variants, pasted stages, separate translations, confirmed PoB and persisted progress");
    }
}
