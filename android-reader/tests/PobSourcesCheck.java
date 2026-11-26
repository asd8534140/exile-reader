package tw.poepocket.reader;

/** PoB share links → raw-code URLs (PoB's own BuildSiteTools list); codes in zlib, raw deflate or gzip. */
final class PobSourcesCheck {
    public static void main(String[] args) throws Exception {
        String[][] cases = {
            {"https://pobb.in/AbC_12-x", "https://pobb.in/pob/AbC_12-x"},
            {"https://pobb.in/u/someone/AbC_12-x", "https://pobb.in/pob/AbC_12-x"},
            {"https://poe.ninja/poe1/pob/1a2b3", "https://poe.ninja/poe1/pob/raw/1a2b3"},
            {"https://poe.ninja/pob/1a2b3", "https://poe.ninja/poe1/pob/raw/1a2b3"},
            {"https://pastebin.com/Xy12Ab", "https://pastebin.com/raw/Xy12Ab"},
            {"https://maxroll.gg/poe/pob/abc123", "https://maxroll.gg/poe/api/pob/abc123"},
            {"https://pob.codes/b/zz99?x=1", "https://api.pob.codes/zz99/raw"},
            {"https://rentry.co/mybuild", "https://rentry.co/paste/mybuild/raw"},
            {"https://poedb.tw/pob/abcd", "https://poedb.tw/pob/abcd/raw"},
            {"https://poedb.tw/pob/abcd/raw", "https://poedb.tw/pob/abcd/raw"},
            {"https://poedb.tw/tw/PathOfBuilding?id=k2YdTUaG", "https://poedb.tw/pob/k2YdTUaG/raw"},
        };
        for (String[] c : cases) expect(c[1].equals(PobSources.rawUrl(c[0])), c[0] + " → " + PobSources.rawUrl(c[0]));
        expect(PobSources.rawUrl("https://evil.example/pobb.in/abc") == null && PobSources.rawUrl("魔血") == null, "only known sites");
        expect(PobSources.rawUrl("https://poedb.tw/tw/PathOfBuilding?id=../login")==null
            && PobSources.rawUrl("https://poedb.tw/tw/PathOfBuilding?id=valid&id=other")==null,"unambiguous PoEDB IDs");
        expect(PobSources.pageHost("https://mobalytics.gg/poe/builds/pohx-righteous-fire-chieftain") && !PobSources.pageHost("http://mobalytics.gg/x")
            && !PobSources.pageHost("https://example.com/"), "build pages");
        expect(PobSources.extractCode("  eNqrVkr\n  ").equals("eNqrVkr") && PobSources.extractCode("{\"code\":\"eNqrVkr\"}").equals("eNqrVkr"), "extract code");
        System.out.println("  ok  分享連結 → 原始碼網址（含 PoEDB 分享頁與 raw）；Mobalytics 在浮窗開");

        String xml = "<?xml version=\"1.0\"?><PathOfBuilding><Build level=\"70\" className=\"Marauder\" ascendClassName=\"Chieftain\"/></PathOfBuilding>";
        byte[] bytes = xml.getBytes("UTF-8");
        java.util.zip.Deflater raw = new java.util.zip.Deflater(9, true);
        raw.setInput(bytes); raw.finish();
        byte[] buf = new byte[4096]; int n = raw.deflate(buf); raw.end();
        String rawCode = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(java.util.Arrays.copyOf(buf, n));
        java.io.ByteArrayOutputStream gz = new java.io.ByteArrayOutputStream();
        try (java.util.zip.GZIPOutputStream out = new java.util.zip.GZIPOutputStream(gz)) {out.write(bytes);}
        String gzCode = java.util.Base64.getEncoder().encodeToString(gz.toByteArray());
        expect(PobCode.parseXml(PobCode.xml(PobCode.encode(xml))).ascendancy.equals("Chieftain"), "zlib");
        expect(PobCode.parse(rawCode).ascendancy.equals("Chieftain"), "raw deflate (" + rawCode.substring(0, 4) + "…)");
        expect(PobCode.parse(gzCode).ascendancy.equals("Chieftain"), "gzip + standard base64");
        boolean failed = false;
        try {PobCode.xml("FK5CkqdH-trnWxNy-wkCwEp");} catch (java.io.IOException expected) {failed = expected.getMessage().contains("完整複製");}
        expect(failed, "unreadable code explains what to do");
        System.out.println("PASS: share links (pobb.in, poe.ninja, pastebin, maxroll, pob.codes, rentry, poedb), zlib / raw deflate / gzip codes");
    }

    private static void expect(boolean ok, String what) {if (!ok) throw new AssertionError(what);}
}
