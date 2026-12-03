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
        // 實機回報：異化爪被 AI 寫成「Foulborn 女王之手 帝國之爪」同一行、中英混合 → 拆成「穢生 名稱」＋基底，名稱多個候選時不亂猜
        notes.setLength(0);
        String foul="物品種類: 爪\n稀有度: 傳奇\nFoulborn 思動之手 帝國戰爪\n帝國戰爪\n--------\nx";
        String foulFixed=ClaudeVision.correctHeadings(foul,db,notes);
        expect(foulFixed.contains("\n穢生 思動之手\n帝國戰爪\n"),"foulborn: prefix → 穢生, base split off ("+notes+")");
        notes.setLength(0);
        String foulMixed="物品種類: 爪\n稀有度: 傳奇\nFoulborn 女王之手 帝國之爪\n帝國戰爪\n--------\nx";
        String foulMixedFixed=ClaudeVision.correctHeadings(foulMixed,db,notes);
        expect(foulMixedFixed.contains("\n穢生 女王之手\n") && notes.toString().contains("名稱待確認") && notes.toString().contains("思動之手"),"foulborn: unknown name with several uniques on the base is not guessed ("+notes+")");
        // 實機回報：稀有長杖被 AI 標成傳奇（勁風 聖棒／堅木長杖）→ 核心 item.unknown；名稱不在傳奇清單時改當稀有
        notes.setLength(0);
        String staff="物品種類: 長杖\n稀有度: 傳奇\n勁風 聖棒\n堅木長杖\n--------\nx";
        String staffFixed=ClaudeVision.correctHeadings(staff,db,notes);
        expect(staffFixed.contains("稀有度: 稀有\n勁風 聖棒\n堅木長杖") && notes.toString().contains("改當稀有"),"unique-labelled rare staff → 稀有 ("+notes+")");
        notes.setLength(0);
        String realUnique="物品種類: 爪\n稀有度: 傳奇\n思動之手\n帝國戰爪\n--------\nx";
        expect(ClaudeVision.correctHeadings(realUnique,db,notes).equals(realUnique),"a real unique stays unique");
        // 實機回報：英文畫面的幽魂屍體（稀有度空白、名稱英文）→ 核心 item.parse_error／unknown；改成繁中名＋核心認得的格式，物等照圖
        notes.setLength(0);
        String corpse="物品種類: \n稀有度: \nPerfect Conjuror of Rot\n--------\nItem Level: 83\nCreates Blood Pustules";
        String corpseFixed=ClaudeVision.correctEnglishName(corpse,db,notes);
        expect(corpseFixed.equals("物品種類: 可堆疊通貨\n稀有度: 通貨\n完美腐化魔者\n--------\n物品等級: 83"),"corpse: English name, blank rarity → zh name, 通貨 format ("+corpseFixed.replace("\n","|")+")");
        notes.setLength(0);
        String enScarab="物品種類: 可堆疊通貨\n稀有度: 通貨\nAbyss Scarab\n--------\n堆疊數量: 1/1";
        expect(ClaudeVision.correctEnglishName(enScarab,db,notes).contains("\n聖甲蟲：深淵\n"),"English currency name → zh");
        notes.setLength(0);
        String keep="物品種類: 戒指\n稀有度: 稀有\nDread Loop\nAmethyst Ring\n--------\nx";
        expect(ClaudeVision.correctEnglishName(keep,db,notes).equals("物品種類: 戒指\n稀有度: 稀有\nDread Loop\n紫晶戒指\n--------\nx"),"rare: random name kept, English base → 繁中");
        notes.setLength(0);
        String enUnique="物品種類: 爪\n稀有度: Unique\nHand of Thought and Motion\nImperial Claw\n--------\nx";
        expect(ClaudeVision.correctEnglishName(enUnique,db,notes).contains("\n思動之手\n帝國戰爪\n"),"English unique name and base → 繁中 ("+notes+")");
        // 實機原文（GPT #7241903018 fixture A／B）：英文網站畫面被 AI 寫成「繁中標題＋英文名稱／詞綴」，核心當繁中解析 → item.unknown
        notes.setLength(0);
        String fa="物品種類: 靴子\n稀有度: 傳奇\nLeviathan Greaves\nRune Hoof\n--------\n護甲: 548\n--------\n46% increased Armour\n+106 to maximum Life";
        String ua=ClaudeVision.unifyLanguage(fa,db,notes);
        expect(ua.startsWith("Item Class: Boots\nRarity: Rare\nRune Hoof\nLeviathan Greaves\n--------\nArmour: 548") && !ua.matches("(?s).*[\u3400-\u9fff].*"),"fixture A → English, name/base swapped back, not-a-unique → Rare ("+notes+")");
        notes.setLength(0);
        String fbx="物品種類: 爪\n稀有度: 傳奇\n穢生 Hand of Thought\n帝國戰爪\n--------\n物品等級: 71\n--------\n12% increased Strength\n12% increased Dexterity";
        String ub=ClaudeVision.unifyLanguage(fbx,db,notes);
        expect(ub.startsWith("Item Class: Claws\nRarity: Unique\nFoulborn Hand of Thought and Motion\nImperial Claw\n") && ub.contains("Item Level: 71"),"fixture B → Foulborn name completed (only one unique on the base starts with it) ("+notes+")");
        notes.setLength(0);
        String fc="物品種類: \n稀有度: \nPerfect Conjuror of Rot\n--------\nItem Level: 83\n--------\nCreates Blood Pustules";
        expect(ClaudeVision.unifyLanguage(fc,db,notes).startsWith("Item Class: Unknown\nRarity: Currency\nPerfect Conjuror of Rot\n"),"English corpse, blank rarity → Currency ("+notes+")");
        notes.setLength(0);
        String zhItem="物品種類: 頭盔\n稀有度: 傳奇\n吞噬之冠\n操靈者之冠\n--------\n+80 最大生命";
        expect(ClaudeVision.unifyLanguage(zhItem,db,notes).equals(zhItem),"Chinese item untouched by the English converter");
        // 實機：英文客戶端未鑑定的亡命之戒被寫成「可堆疊通貨／通貨」→ 查到別的東西。裝備基底不是通貨，先當稀有並標「稀有度待確認」
        notes.setLength(0);
        String fugitive="物品種類: 可堆疊通貨\n稀有度: 通貨\n亡命之戒\n--------\n物品等級: 85";
        String ringFixed=ClaudeVision.correctEquipmentCurrency(fugitive,db,notes);
        expect(ringFixed.contains("稀有度: 稀有\n亡命之戒") && !ringFixed.contains("可堆疊通貨") && notes.toString().contains("稀有度待確認"),"equipment base called 通貨 → 稀有, flagged ("+notes+")");
        notes.setLength(0);
        String realCurrency="物品種類: 可堆疊通貨\n稀有度: 通貨\n崇高石\n--------\n堆疊數量: 1/20";
        expect(ClaudeVision.correctEquipmentCurrency(realCurrency,db,notes).equals(realCurrency),"real currency untouched by the equipment check");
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
        // user report: a unique jewel the AI called 通貨 (意涵之光 / 三相珠寶) — generic: any exact unique name with its base
        notes.setLength(0);
        String jewel="物品種類: 珠寶\n稀有度: 通貨\n意涵之光\n三相珠寶\n--------\n範圍: 大\n--------\n範圍內的天賦同時增加 6% 混沌傷害";
        String jewelFixed=ClaudeVision.correctRarity(jewel,db,notes);
        expect(jewelFixed.contains("稀有度: 傳奇\n意涵之光\n三相珠寶") && jewelFixed.contains("增加 6% 混沌傷害"),"unique jewel called 通貨 → 傳奇, modifier kept ("+notes+")");
        notes.setLength(0);
        String boots="物品種類: 鞋子\n稀有度: 通貨\n暗影闖蕩\n鐵靴\n--------\nx";   // fabricated pairing: unique name must exist with that base
        String real="稀有度: 通貨\n混沌石\n--------\n堆疊數量: 3/10";
        expect(ClaudeVision.correctRarity(real,db,notes).equals(real) && notes.length()==0,"real currency untouched");
        expect(ClaudeVision.correctRarity("稀有度: 通貨\n完全不存在的名字\n三相珠寶\n--------",db,notes).contains("通貨"),"unknown name stays as written (no guess)");
        System.out.println("PASS: AI heading correction");
    }
    private static void expect(boolean ok,String what) {if (!ok) throw new AssertionError(what);System.out.println("  ok  "+what);}
}
