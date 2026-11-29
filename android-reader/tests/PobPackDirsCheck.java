package tw.poepocket.pobbench;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * PobBench 私人語言包資料夾（Work #7241484951 P2）：換新、移除、回復上一版，以及「在兩次 rename 之間被殺掉」後重開能復原。
 * 只用暫存資料夾，不碰手機資料。
 */
public final class PobPackDirsCheck {
    static int fail=0;
    static void check(boolean ok,String what) {System.out.println((ok?"  ok   ":"  FAIL ")+what); if (!ok) fail++;}

    public static void main(String[] a) throws Exception {
        // 1. import v1, then v2: v2 in use, v1 kept as previous
        File f=fresh();
        stage(f,"1");Diag.PackDirs.activate(f);
        check(version(f,Diag.PackDirs.CUR).equals("1"),"匯入 v1");
        stage(f,"2");Diag.PackDirs.activate(f);
        check(version(f,Diag.PackDirs.CUR).equals("2") && version(f,Diag.PackDirs.PREV).equals("1"),"匯入 v2，v1 留成上一版");
        // 2. restore both ways
        check(Diag.PackDirs.swapWithPrevious(f)==null && version(f,Diag.PackDirs.CUR).equals("1") && version(f,Diag.PackDirs.PREV).equals("2"),"回復上一版 → v1（v2 變成上一版）");
        check(Diag.PackDirs.swapWithPrevious(f)==null && version(f,Diag.PackDirs.CUR).equals("2"),"再按一次 → 回到 v2");
        // 3. remove → previous, restorable
        Diag.PackDirs.removeCurrent(f);
        check(!new File(f,Diag.PackDirs.CUR).exists() && version(f,Diag.PackDirs.PREV).equals("2"),"移除：不再生效，留成上一版");
        check(Diag.PackDirs.swapWithPrevious(f)==null && version(f,Diag.PackDirs.CUR).equals("2"),"移除後也能找回來");
        check(Diag.PackDirs.swapWithPrevious(fresh())!=null,"沒有上一版 → 說清楚、不動");
        // 4. an incomplete staged pack is never activated
        f=fresh();stage(f,"1");Diag.PackDirs.activate(f);
        new File(f,Diag.PackDirs.NEW).mkdirs();Files.writeString(new File(f,Diag.PackDirs.NEW+"/tree.json").toPath(),"{}");
        boolean refused=false;
        try {Diag.PackDirs.activate(f);} catch (Exception e) {refused=true;}
        check(refused && version(f,Diag.PackDirs.CUR).equals("1"),"暫存不完整（沒有 MANIFEST）→ 不啟用，v1 照用");

        // 5. killed between the two renames of an import: lang-user → .old done, .new → lang-user not yet
        f=fresh();stage(f,"1");Diag.PackDirs.activate(f);stage(f,"2");
        new File(f,Diag.PackDirs.CUR).renameTo(new File(f,Diag.PackDirs.OLD));
        Diag.PackDirs.recover(f,m->{});
        check(version(f,Diag.PackDirs.CUR).equals("2") && version(f,Diag.PackDirs.PREV).equals("1") && !new File(f,Diag.PackDirs.NEW).exists() && !new File(f,Diag.PackDirs.OLD).exists(),
            "匯入中斷（已移走舊包、新包還沒換上）→ 重開用已檢查完的 v2，v1 留成上一版");
        // … and the staged copy was not complete: the old one comes back
        f=fresh();stage(f,"1");Diag.PackDirs.activate(f);
        new File(f,Diag.PackDirs.NEW).mkdirs();
        new File(f,Diag.PackDirs.CUR).renameTo(new File(f,Diag.PackDirs.OLD));
        Diag.PackDirs.recover(f,m->{});
        check(version(f,Diag.PackDirs.CUR).equals("1") && !new File(f,Diag.PackDirs.NEW).exists(),"匯入中斷且暫存不完整 → 舊的 v1 回來");
        // 6. killed between the two renames of a restore: lang-user → .swap done, .prev → lang-user not yet
        f=fresh();stage(f,"1");Diag.PackDirs.activate(f);stage(f,"2");Diag.PackDirs.activate(f);
        new File(f,Diag.PackDirs.CUR).renameTo(new File(f,Diag.PackDirs.SWAP));
        Diag.PackDirs.recover(f,m->{});
        check(version(f,Diag.PackDirs.CUR).equals("2") && version(f,Diag.PackDirs.PREV).equals("1") && !new File(f,Diag.PackDirs.SWAP).exists(),"回復中斷 → 復原成中斷前（v2 生效、v1 上一版）");
        // 7. nothing to recover: no change
        f=fresh();stage(f,"1");Diag.PackDirs.activate(f);
        Diag.PackDirs.recover(f,m->{});
        check(version(f,Diag.PackDirs.CUR).equals("1"),"正常狀態重開 → 不動");
        System.out.println(fail==0?"PASS: PobBench language pack folders (switch, remove, restore, recover after a kill between renames)":"FAILED: "+fail);
        if (fail>0) System.exit(1);
    }

    private static File fresh() throws Exception {return Files.createTempDirectory("packdirs").toFile();}

    private static void stage(File f,String v) throws Exception {
        File nw=new File(f,Diag.PackDirs.NEW);
        Diag.PackDirs.deleteDir(nw);
        nw.mkdirs();
        Files.writeString(new File(nw,"tree.json").toPath(),"{\"exact\":{\"a\":\"甲"+v+"\"}}",StandardCharsets.UTF_8);
        Files.writeString(new File(nw,"MANIFEST.json").toPath(),"{\"version\":\""+v+"\"}",StandardCharsets.UTF_8);
    }

    private static String version(File f,String dir) throws Exception {
        File m=new File(new File(f,dir),"MANIFEST.json");
        if (!m.isFile()) return "";
        String s=Files.readString(m.toPath(),StandardCharsets.UTF_8);
        return s.replaceAll(".*\"version\":\"([^\"]*)\".*","$1");
    }
}
