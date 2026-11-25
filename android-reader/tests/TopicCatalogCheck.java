package tw.poepocket.reader;
final class TopicCatalogCheck {
    private static void check(boolean ok) {if(!ok) throw new AssertionError();}
    public static void main(String[] args) {
        check(TopicCatalog.find("種子").id.equals("harvest"));
        check(TopicCatalog.find("兽园工艺").id.equals("bestiary"));
        check(TopicCatalog.find("Ｂｌｏｏｄｌｉｎｅ").id.equals("bloodline"));
        check(TopicCatalog.find("血翼").pages.contains("Bloodline_Ascendancy_class"));
        check(TopicCatalog.find("昇華").id.equals("ascendancy"));
        check(TopicCatalog.find("神聖之花")==null);
        check(TopicCatalog.find("種子 查價")==null);
        check(TopicCatalog.find(null)==null);
        System.out.println("TopicCatalogCheck OK");
    }
}
