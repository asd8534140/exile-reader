package tw.poepocket.reader;

/** Timeless Jewel detection: only a jewel socketed in the active spec counts. */
public final class PobTimelessCheck {
    private static void expect(boolean ok,String what) {if (!ok) throw new AssertionError(what);System.out.println("  ok  "+what);}

    private static String xml(int active,String sockets1,String sockets2) {
        return "<PathOfBuilding><Tree activeSpec=\""+active+"\"><Spec title=\"a\"><Sockets>"+sockets1+"</Sockets></Spec>"
            +"<Spec title=\"b\"><Sockets>"+sockets2+"</Sockets></Spec></Tree>"
            +"<Items><Item id=\"1\">Rarity: UNIQUE\nLethal Pride\nTimeless Jewel\nSeed: 123</Item>"
            +"<Item id=\"2\">Rarity: RARE\nSome Ring\nIron Ring</Item></Items></PathOfBuilding>";
    }

    public static void main(String[] args) {
        expect("Lethal Pride".equals(PobTimeless.socketed(xml(1,"<Socket nodeId=\"26725\" itemId=\"1\"/>",""))),"socketed in active spec 1");
        expect(PobTimeless.socketed(xml(2,"<Socket nodeId=\"26725\" itemId=\"1\"/>","<Socket nodeId=\"26725\" itemId=\"0\"/>"))==null,"only in the inactive spec → fine");
        expect("Lethal Pride".equals(PobTimeless.socketed(xml(2,"","<Socket nodeId=\"1\" itemId=\"1\"/>"))),"socketed in active spec 2");
        expect(PobTimeless.socketed(xml(1,"<Socket nodeId=\"1\" itemId=\"2\"/>",""))==null,"other jewel in socket → fine");
        expect(PobTimeless.socketed("<PathOfBuilding><Items/></PathOfBuilding>")==null,"no items");
        expect(PobTimeless.socketed("not xml Timeless Jewel")==null,"unreadable → left to PoB");
        expect(PobTimeless.message("Lethal Pride").contains("170 MB"),"message");
        System.out.println("PASS: Timeless Jewel detection");
    }
}
