package tw.poepocket.reader;

import java.nio.file.Files;
import java.nio.file.Path;

/** AI vision name/base correction against the item database (real misread from a GFN screenshot). */
public final class AiHeadingCheck {
    public static void main(String[] args) throws Exception {
        ItemEvidence db=new ItemEvidence(Files.newInputStream(Path.of("android-reader/assets/itemdb/poe1-330.tsv.gz")));
        String misread="物品種類: 頭盔\n稀有度: 傳奇\n頑皮裂齒獄\n喚骨頭盔\n--------\n護甲: 198\n能量護盾: 40\n--------\n需求:\n等級: 73\n力量: 76\n敏捷: 44\n智慧: 76\n--------\n增加 29% 召喚物所造成的傷害\n+50 最大生命";
        StringBuilder notes=new StringBuilder();
        String fixed=ClaudeVision.correctHeadings(misread,db,notes);
        expect(fixed.contains("\n頑皮裂齒獸\n喚骨頭盔\n"),"獄→獸 corrected ("+notes+")");
        notes.setLength(0);
        String same=ClaudeVision.correctHeadings(fixed,db,notes);
        expect(same.equals(fixed) && notes.length()==0,"correct text untouched");
        notes.setLength(0);
        String rare="物品種類: 戒指\n稀有度: 稀有\n暮色 風環\n紫晶戒措\n--------\n+92 點閃避值";
        String r=ClaudeVision.correctHeadings(rare,db,notes);
        expect(r.contains("\n紫晶戒指\n") && r.contains("暮色 風環"),"rare: base fixed, random name kept ("+notes+")");
        notes.setLength(0);
        String unknown="物品種類: 頭盔\n稀有度: 傳奇\n完全不存在的名字\n喚骨頭盔\n--------\nx";
        expect(ClaudeVision.correctHeadings(unknown,db,notes).contains("完全不存在的名字"),"no guess when far off");
        expect(ClaudeVision.clean("```\n稀有度: 稀有\n```").equals("稀有度: 稀有"),"code fence stripped");
        java.util.Set<String> gems=new java.util.HashSet<>(java.util.List.of("貝達特誓約","戈沃誓約","火球","雷鳴湍流輔助"));
        notes.setLength(0);
        String gem=ClaudeVision.correctGem("物品種類: 技能寶石\n稀有度: 通貨\n貝達特的誓約\n--------\n等級: 1",gems,notes);
        expect(gem.contains("稀有度: 寶石\n貝達特誓約\n"),"gem: rarity 寶石, 的 removed ("+notes+")");
        notes.setLength(0);
        String ok="物品種類: 技能寶石\n稀有度: 寶石\n火球\n--------";
        expect(ClaudeVision.correctGem(ok,gems,notes).equals(ok) && notes.length()==0,"correct gem untouched");
        String ring="物品種類: 戒指\n稀有度: 稀有\n暮色 風環\n紫晶戒指";
        expect(ClaudeVision.correctGem(ring,gems,notes).equals(ring),"non-gem untouched");
        System.out.println("PASS: AI heading correction");
    }
    private static void expect(boolean ok,String what) {if (!ok) throw new AssertionError(what);System.out.println("  ok  "+what);}
}
