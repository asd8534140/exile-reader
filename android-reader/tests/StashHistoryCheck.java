package tw.poepocket.reader;

import java.util.ArrayList;
import java.util.List;

/** 倉庫快照紀錄的純邏輯檢查（不需 Android）。 */
public final class StashHistoryCheck {
    static int fail = 0;
    static void check(boolean ok, String what) {System.out.println((ok ? "  ok   " : "  FAIL ") + what); if (!ok) fail++;}

    public static void main(String[] a) {
        List<StashHistory.Snap> l = new ArrayList<>();
        check(Double.isNaN(StashHistory.perHour(l)) && Double.isNaN(StashHistory.lastDelta(l)), "空紀錄：沒有速率也沒有差");
        l = StashHistory.add(l, 1_000_000L, 100, 200);
        check(Double.isNaN(StashHistory.perHour(l)), "只有一筆：不算每小時");
        l = StashHistory.add(l, 1_000_000L + 30_000, 105, 200);
        check(l.size() == 1 && l.get(0).chaos == 105, "60 秒內的兩筆視為同一次（以新的為準）");
        l = StashHistory.add(l, 1_000_000L + 3_600_000L, 205, 200);
        check(l.size() == 2 && Math.abs(StashHistory.lastDelta(l) - 100) < 1e-9, "相鄰差 = +100 C");
        check(Math.abs(StashHistory.perHour(l) - 100 * 3_600_000.0 / 3_600_000L) < 1.0 || Math.abs(StashHistory.perHour(l) - 100) < 1.0, "一小時 +100 C → 約 100 C/h：" + StashHistory.perHour(l));
        List<StashHistory.Snap> shortSpan = StashHistory.add(StashHistory.add(new ArrayList<>(), 0, 10, 0), 120_000, 20, 0);
        check(Double.isNaN(StashHistory.perHour(shortSpan)), "相隔不到 5 分鐘：不亂算每小時");
        String json = StashHistory.toJson(l);
        List<StashHistory.Snap> back = StashHistory.parse(json);
        check(back.size() == 2 && back.get(1).chaos == 205 && back.get(1).chaosPerDivine == 200, "存檔再讀回一致");
        check(StashHistory.parse("not json").isEmpty() && StashHistory.parse("[{\"t\":-1,\"c\":5},{\"t\":5,\"c\":-3},{\"t\":9}]").isEmpty(), "壞資料被丟掉");
        List<StashHistory.Snap> big = new ArrayList<>();
        for (int i = 0; i < StashHistory.MAX + 50; i++) big = StashHistory.add(big, i * 120_000L, i, 0);
        check(big.size() == StashHistory.MAX && big.get(0).chaos == 50, "超過上限丟最舊的");
        check(StashHistory.add(l, -1, 5, 0).size() == l.size() && StashHistory.add(l, 9, Double.NaN, 0).size() == l.size(), "不合法的新紀錄被拒絕，不改原資料");
        System.out.println(fail == 0 ? "PASS: stash history check" : "FAILED: " + fail);
        if (fail > 0) System.exit(1);
    }
}
