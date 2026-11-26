package tw.poepocket.reader;

import java.nio.file.Files;
import java.nio.file.Path;
import org.jsoup.Jsoup;

final class GuideAutoReaderCheck {
    private static final String WIDGET="ws-f7d82102-7e77-4a44-ad24-33b67e8ae7bf";
    private static final String BLOCK="e5b01b0b-a9b6-489f-ac93-b1f249a39686";
    private static final String MID="82bb88f6-91ba-48d5-a93c-5c8ae94e29bf";
    private static final String POHX="https://mobalytics.gg/poe/builds/pohx-righteous-fire-chieftain";
    private static void check(boolean ok,String detail) {if(!ok) throw new AssertionError(detail);}
    public static void main(String[] args) throws Exception {
        GuideDocument.Source source=GuideDocument.source(POHX+"?"+WIDGET+"=activeVariantId%2C"+BLOCK+"&test=retain");
        GuideDocument.Source switched=GuideAutoReader.variantLink(source,WIDGET,MID);
        check(switched.variant.equals(MID) && switched.url.contains("test=retain") && !switched.url.contains(BLOCK),"switch exactly one public variant");
        check(GuideAutoReader.variantLink(source,"x=evil",MID)==null,"reject invalid query key");
        if (args.length>0) {
            GuideAutoReader.Read read=GuideAutoReader.parse(source,Jsoup.parse(Files.readString(Path.of(args[0])),source.url));
            check(read.variants.size()==9 && read.variants.stream().filter(v->v.selected).count()==1,"public variant list");
            check(read.document.author.equals("Pohx") && read.document.updated!=null,"public metadata");
            check(read.document.stages.get(0).original.contains("Build Overview"),"public sections");
            check("https://pobb.in/Ba_RuRYb0Y_f".equals(read.document.confirmedPob(0)),"exact public PoB URL, numeral zero");
            if (args.length>1) {
                PobCode.Build build=PobCode.parse(PobSources.extractCode(Files.readString(Path.of(args[1]))));
                check(build.level==30 && build.specs.size()==10 && build.className.equals("Marauder"),"real public multi-stage PoB");
                GuideAutoReader.PobSelection path=GuideAutoReader.matchingLoadout(read.document.stages.get(0).heading,build);
                check(path.tree==6 && "3_29".equals(build.specs.get(path.tree).treeVersion),"match author marker and preserve actual tree version");
                check(GuideAutoReader.matchingLoadout("Unknown build",build).tree==-1,"do not guess a missing stage");
            }
            if (args.length>2) {
                GuideAutoReader.Read next=GuideAutoReader.parse(switched,Jsoup.parse(Files.readString(Path.of(args[2])),switched.url));
                check(next.variants.stream().anyMatch(v->v.selected&&v.target.variant.equals(MID)),"selected variant returned");
                check(!read.document.stages.get(0).heading.equals(next.document.stages.get(0).heading),"real stage change");
                check(read.document.confirmedPob(0).equals(next.document.confirmedPob(0)),"author uses one code for both stages");
                if (args.length>1) {
                    PobCode.Build build=PobCode.parse(PobSources.extractCode(Files.readString(Path.of(args[1]))));
                    check(GuideAutoReader.matchingLoadout(next.document.stages.get(0).heading,build).tree==5,"correct different tree in shared build");
                }
            }
            try {
                GuideAutoReader.parse(switched,Jsoup.parse(Files.readString(Path.of(args[0])),source.url));
                throw new AssertionError("Wrong variant was accepted");
            } catch (java.io.IOException rejected) {}
        }
        System.out.println("PASS: verified public guide metadata, stage switching and exact PoB link");
    }
}
