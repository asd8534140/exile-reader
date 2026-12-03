package tw.poepocket.reader;

/**
 * Does the build's active tree have a Timeless Jewel in a socket? PoB then needs its 170 MB lookup
 * tables (src/Data/TimelessJewelData), which the app does not bundle: the calculator would stop
 * with 「Error occurred loading Timeless Jewel data」 or, worse, miscompute. So the damage tab says
 * so instead of showing a number that cannot be right. Pure Java (JVM-testable).
 */
final class PobTimeless {
    private PobTimeless() {}

    static final String[] JEWELS={"Glorious Vanity","Lethal Pride","Brutal Restraint","Militant Faith","Elegant Hubris","Heroic Tragedy"};

    /** Name of the first Timeless Jewel socketed in the active spec, or null. */
    static String socketed(String xml) {
        if (xml==null || !xml.contains("Timeless Jewel")) return null;
        try {
            javax.xml.parsers.DocumentBuilderFactory factory=javax.xml.parsers.DocumentBuilderFactory.newInstance();
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl",true);
            org.w3c.dom.Document doc=factory.newDocumentBuilder().parse(new org.xml.sax.InputSource(new java.io.StringReader(xml)));
            java.util.Map<String,String> timeless=new java.util.HashMap<>();
            org.w3c.dom.NodeList items=doc.getElementsByTagName("Item");
            for (int i=0;i<items.getLength();i++) {
                org.w3c.dom.Element item=(org.w3c.dom.Element)items.item(i);
                String text=item.getTextContent();
                if (text==null || !text.contains("Timeless Jewel")) continue;
                String name="Timeless Jewel";
                for (String jewel:JEWELS) if (text.contains(jewel)) name=jewel;
                timeless.put(item.getAttribute("id"),name);
            }
            if (timeless.isEmpty()) return null;
            int active=1;
            org.w3c.dom.NodeList trees=doc.getElementsByTagName("Tree");
            if (trees.getLength()>0) try {active=Integer.parseInt(((org.w3c.dom.Element)trees.item(0)).getAttribute("activeSpec"));} catch (NumberFormatException keep) {}
            org.w3c.dom.NodeList specs=doc.getElementsByTagName("Spec");
            if (specs.getLength()==0) return null;
            org.w3c.dom.Element spec=(org.w3c.dom.Element)specs.item(Math.max(0,Math.min(specs.getLength(),active)-1));
            org.w3c.dom.NodeList sockets=spec.getElementsByTagName("Socket");
            for (int i=0;i<sockets.getLength();i++) {
                String id=((org.w3c.dom.Element)sockets.item(i)).getAttribute("itemId");
                if (timeless.containsKey(id)) return timeless.get(id);
            }
        } catch (Exception unreadable) {
            return null;   // not our job to reject a build: PoB itself reports what it cannot read
        }
        return null;
    }

    static String message(String jewel) {
        return "這個角色的天賦樹裝了永恆珠寶（"+jewel+"）。計算它需要約 170 MB 的永恆珠寶資料，App 沒有內建，"
            +"所以不顯示 DPS（顯示出來也不會準）。天賦、技能、裝備、筆記不受影響。";
    }
}
