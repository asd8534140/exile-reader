package tw.poepocket.reader;

import java.util.List;

/**
 * Builds minimal in-game Ctrl+C text for a PoEDB item page so the price checker can search the
 * market for it (unique: name + base + item class; gem; divination card; stackable currency).
 * The PoEDB item box gives: unique → [base, item class, …]; gem → [name, tags…]; currency → [name, 可堆疊通貨, …].
 */
final class PriceText {
    private PriceText() {}

    /** @param category the alias-table category of the slug (傳奇 / 技能寶石 / 命運卡 / 通貨 …), may be null */
    static String fromPage(String name,List<String> stats,String category) {
        if (name==null || name.isEmpty() || category==null) return null;
        switch (category) {
            case "傳奇":
                if (stats.size()<2 || stats.get(0).isEmpty() || stats.get(1).isEmpty() || stats.get(1).contains(":")) return null;
                return "物品種類: "+stats.get(1)+"\n稀有度: 傳奇\n"+name+"\n"+stats.get(0)+"\n--------\n物品等級: 84\n";
            case "技能寶石": case "變異寶石": case "輔助寶石": {
                boolean support="輔助寶石".equals(category) || name.endsWith("輔助");
                return "物品種類: "+(support?"輔助寶石":"技能寶石")+"\n稀有度: 寶石\n"+name+"\n--------\n等級: 20\n品質: +20%\n";
            }
            case "命運卡":
                return "物品種類: 命運卡\n稀有度: 命運卡\n"+name+"\n--------\n堆疊數量: 1/1\n";
            case "通貨": case "精髓": case "化石": case "油瓶": case "預兆":
                return "物品種類: 可堆疊通貨\n稀有度: 通貨\n"+name+"\n--------\n堆疊數量: 1/10\n";
            default:
                return null;
        }
    }
}
