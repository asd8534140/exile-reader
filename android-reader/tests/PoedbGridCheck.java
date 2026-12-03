package tw.poepocket.reader;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** 密教獎勵 grid: table runs, header corner padding, and gz assets read as plain or gzip text. */
public final class PoedbGridCheck {
    private static int failures;

    private static void check(boolean ok,String what) {
        System.out.println((ok?"ok   ":"FAIL ")+what);
        if (!ok) failures++;
    }

    public static void main(String[] args) throws Exception {
        String html=new String(Files.readAllBytes(Path.of(args[0])),java.nio.charset.StandardCharsets.UTF_8);
        Poedb.Page page=Poedb.parsePage(org.jsoup.Jsoup.parse(html,"https://poedb.tw/tw/Betrayal_league"));
        Poedb.Section rewards=null;
        for (Poedb.Section s:page.sections) for (Poedb.Row r:s.rows) if (r!=null && r.header && r.cells.contains("傳送使") && rewards==null) rewards=s;
        check(rewards!=null,"rewards section found");
        int header=-1;
        for (int i=0;i<rewards.lines.size();i++) if (Poedb.rowAt(rewards,i)!=null && Poedb.rowAt(rewards,i).header) {header=i;break;}
        check(header>=0,"header row found");
        int end=Poedb.tableBlockEnd(rewards,header);
        check(end-header-1==17,"first table has 17 members: "+(end-header-1));
        check(Poedb.headerOf(rewards,header+5)==header,"a body row finds its header");
        int rewardHeaders=0;
        for (Poedb.Section section:page.sections) {
            check(section.lines.size()==section.rows.size(),"line/row alignment preserved");
            for (Poedb.Row row:section.rows)
                if (row!=null && row.header && row.cells.equals(Poedb.rowAt(rewards,header).cells)) rewardHeaders++;
        }
        check(rewardHeaders==1,"only the concise reward table remains: "+rewardHeaders);
        check(page.sections.stream().flatMap(section->section.lines.stream()).noneMatch(line->line.contains("有蛙味")),"detailed encounter reward removed");
        check(Poedb.tableBlockEnd(rewards,0)==0 || Poedb.rowAt(rewards,0)!=null,"title line is not a table");
        check(Poedb.matrix(rewards,header,end),"short rewards table drawn as a grid");
        check(!Poedb.repeatsHeader(rewards,header),"first reward table retained");
        List<String> head=Poedb.gridCells(Poedb.rowAt(rewards,header),5,true);
        check(head.get(0).isEmpty() && head.get(1).equals("禦防使") && head.get(4).equals("修研使"),"header gets an empty corner: "+head);
        List<String> haku=Poedb.gridCells(Poedb.rowAt(rewards,header+1),5,false);
        check(haku.get(0).equals("哈庫") && haku.get(2).equals("傳奇保險箱"),"哈庫 傳送使 = 傳奇保險箱: "+haku);

        byte[] text="I\tcmn-Hant\tUNIQUE\tx\ty\tz\n".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        java.io.ByteArrayOutputStream gz=new java.io.ByteArrayOutputStream();
        try (java.util.zip.GZIPOutputStream out=new java.util.zip.GZIPOutputStream(gz)) {out.write(text);}
        check(java.util.Arrays.equals(AssetStreams.text(new java.io.ByteArrayInputStream(gz.toByteArray())).readAllBytes(),text),"gzip asset read");
        check(java.util.Arrays.equals(AssetStreams.text(new java.io.ByteArrayInputStream(text)).readAllBytes(),text),"un-gzipped asset (Gradle) read");
        byte[] raw=Files.readAllBytes(Path.of(args[1]));
        java.io.ByteArrayOutputStream plain=new java.io.ByteArrayOutputStream();
        try (java.io.InputStream in=new java.util.zip.GZIPInputStream(new java.io.ByteArrayInputStream(raw))) {in.transferTo(plain);}
        ItemEvidence fromPlain=new ItemEvidence(new java.io.ByteArrayInputStream(plain.toByteArray()));
        check(fromPlain!=null,"item database loads from the un-gzipped file");
        if (failures>0) {System.out.println(failures+" failure(s)");System.exit(1);}
        System.out.println("PoedbGridCheck OK");
    }
}
