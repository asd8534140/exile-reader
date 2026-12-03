package tw.poepocket.reader;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * 掛單錯誤分列與「沒套用的條件」（#7241484951、GPT #7248708811-5）：
 * 用 APK 內同一份核心（appraiser/test/trade-search.cjs 以假網路跑 tradeSearch）實際送出的台服查詢，
 * 比對 App 要求的條件 → 找出被核心拿掉的 id（台服不認得）→ 提示玩家，不靜默放寬。
 * 參數：trade-search.cjs 的輸出目錄（asked.json、sent-tw.json）
 */
public final class TradeErrorCheck {
    static int fail=0;
    static void check(boolean ok,String what) {System.out.println((ok?"  ok   ":"  FAIL ")+what); if (!ok) fail++;}

    public static void main(String[] a) throws Exception {
        String asked=Files.readString(Path.of(a[0],"asked.json"),StandardCharsets.UTF_8);
        String sent=Files.readString(Path.of(a[0],"sent-tw.json"),StandardCharsets.UTF_8);

        // 1. dropped ids from the real core's tw request
        List<String> dropped=TradeStatus.droppedStatIds(asked,sent);
        check(dropped.equals(List.of("pseudo.not_on_tw_list")),"核心拿掉的台服未知 id 被找出來："+dropped);
        String note=Appraisal.droppedNote(dropped);
        check(note.contains("1 個條件") && note.contains("pseudo.not_on_tw_list") && note.contains("比你要求的寬"),"提示玩家結果比要求的寬："+note);
        check(TradeStatus.droppedStatIds(asked,asked).isEmpty() && Appraisal.droppedNote(List.of()).isEmpty(),"國際服全送出 → 不提示");
        check(TradeStatus.droppedStatIds(asked,null).isEmpty(),"快取命中沒有送出（不知道）→ 不亂猜");
        check(TradeStatus.droppedStatIds("not json",sent).isEmpty() && TradeStatus.droppedStatIds(asked,"<html>").isEmpty(),"壞資料 → 不提示、不當機");
        String disabled=asked.replace("{\"id\":\"pseudo.not_on_tw_list\"","{\"disabled\":true,\"id\":\"pseudo.not_on_tw_list\"");
        check(!disabled.equals(asked) && TradeStatus.droppedStatIds(disabled,sent).isEmpty(),"玩家自己取消勾選的條件不算被拿掉");
        // the app's own rewrite (交易方式、穢生) must not look like a dropped condition
        check(TradeStatus.droppedStatIds(sent,TradeStatus.rewrite(sent,true)).isEmpty(),"App 改寫（穢生）不會被當成沒套用");

        // 2. error categories: each stage says which stage failed
        String[][] cases={
            {"無法連線交易站（請確認網路）","【連線】"},
            {"交易站連線失敗：ConnectException","【連線】"},
            {"交易站連線逾時","【連線】"},
            {"Rate limit exceeded. Retry after 12 seconds","【限流】"},
            {"HTTP 429","【限流】"},
            {"HTTP 403 Forbidden","【被拒】"},
            {"Query is too complex","【查詢】"},
            {"Unknown league","【查詢】"},
            {"HTTP 400 Invalid query","【查詢】"},
            {"查價核心逾時（60 秒）。請稍後再試。","【核心】"},
            {"尚未解析物品","【解析】"},
            {"something odd","【其他】"},
        };
        for (String[] c:cases) {
            String shown=Appraisal.friendlyTradeError(c[0]);
            check(shown.startsWith(c[1]),c[0]+" → "+shown);
        }
        check(Appraisal.friendlyTradeError("Retry after 12 seconds").contains("12 秒"),"限流秒數照實顯示");
        // the same stages go to the diagnostics log as codes (never the message)
        check(Appraisal.tradeErrorCode("交易站連線逾時")==DiagnosticLog.Code.TIMEOUT && Appraisal.tradeErrorCode("無法連線交易站（請確認網路）")==DiagnosticLog.Code.NETWORK
            && Appraisal.tradeErrorCode("HTTP 429")==DiagnosticLog.Code.RATE_LIMITED && Appraisal.tradeErrorCode("HTTP 403")==DiagnosticLog.Code.REFUSED
            && Appraisal.tradeErrorCode("Query is too complex")==DiagnosticLog.Code.QUERY_REJECTED && Appraisal.tradeErrorCode("odd")==DiagnosticLog.Code.UNKNOWN,
            "診斷碼照關卡分（逾時／連線／限流／被拒／查詢／其他）");
        check(Appraisal.friendlyTradeError(null).contains("沒有錯誤訊息"),"沒有訊息也不當機");
        System.out.println(fail==0?"PASS: trade errors by stage + conditions the realm left out (real core tw request)":"FAILED: "+fail);
        if (fail>0) System.exit(1);
    }
}
