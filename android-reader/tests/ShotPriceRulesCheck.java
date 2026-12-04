package tw.poepocket.reader;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * 截圖查價的鎖定規則（使用者 1.29.15 明確要求，之後改別的功能也不能改回去）：
 * 看完圖一律留在浮窗、直接在下面列出市集價格；0 筆或被擋就在原地說明＋放寬鈕；
 * 只有卡片最下面「開啟官方交易網」那一顆會開網頁。這裡直接讀 ReaderView 的原始碼檢查。
 */
final class ShotPriceRulesCheck {
    private static void check(boolean ok,String detail) {if(!ok) throw new AssertionError(detail);}

    private static String method(String src,String signature) {
        int at=src.indexOf(signature);
        check(at>=0,"找不到 "+signature);
        int brace=src.indexOf('{',at),depth=0;
        for (int i=brace;i<src.length();i++) {
            char c=src.charAt(i);
            if (c=='{') depth++;
            else if (c=='}' && --depth==0) return src.substring(at,i+1);
        }
        throw new AssertionError("括號不成對："+signature);
    }

    private static int count(String s,String part) {
        int n=0;
        for (int i=s.indexOf(part);i>=0;i=s.indexOf(part,i+1)) n++;
        return n;
    }

    public static void main(String[] args) throws Exception {
        Path file=Paths.get("android-reader/src/tw/poepocket/reader/ReaderView.java");
        if (!Files.exists(file)) file=Paths.get("src/tw/poepocket/reader/ReaderView.java");
        String src=new String(Files.readAllBytes(file),StandardCharsets.UTF_8);

        // 1. 開網頁的方法只在一個地方被呼叫：卡片最下面的「開啟官方交易網」按鈕
        check(count(src,"openShotTradeWeb(")==2,"openShotTradeWeb 只能有定義＋一個呼叫，現在 "+count(src,"openShotTradeWeb("));
        int call=src.indexOf("openShotTradeWeb(r))");
        String line=src.substring(src.lastIndexOf('\n',call),src.indexOf('\n',call));
        check(line.contains("開啟官方交易網"),"openShotTradeWeb 只能掛在「開啟官方交易網」按鈕上："+line.trim());
        check(!src.contains("shotSearch(") && !src.contains("shotEmpty("),"舊的「直接跳市集」流程不能回來");

        // 2. 看圖完成 → 一律進浮窗卡片，不開網頁
        String priceShot=method(src,"private void runShot(");
        check(priceShot.contains("showShot(shown)"),"看完圖要進 showShot");
        check(!priceShot.contains("openTradeWeb") && !priceShot.contains("openShotTradeWeb"),"看完圖不能直接開交易網");
        check(!method(src,"private void backToShot(").contains("Web"),"回到結果不能開網頁");

        // 3. 卡片：第一次顯示就在浮窗裡抓價格；查價／放寬／顯示都不開網頁
        String card=method(src,"private void showShot(");
        check(card.contains("beginShotFetch(r)") && card.contains("sendShotFetch(") && card.contains("renderShotPrices("),"卡片要直接抓價格並列在下面");
        check(count(card,"openTradeWeb")==0,"卡片本身不能呼叫 openTradeWeb");
        for (String m:new String[]{"private void renderShotPrices(","private void fetchShotPrices(","private org.json.JSONObject beginShotFetch(",
                "private void sendShotFetch(","private void shotRelaxButtons("}) {
            String body=method(src,m);
            check(!body.contains("openTradeWeb") && !body.contains("openShotTradeWeb"),m+" 不能開網頁");
        }
        check(method(src,"private void sendShotFetch(").contains("tradeListings("),"價格清單要用 tradeListings 在浮窗裡抓");
        // 查價時收合條件區；0 筆與失敗都在原地顯示放寬鈕
        check(method(src,"private org.json.JSONObject beginShotFetch(").contains("putBoolean(\"shot_box_open\",false)"),"查價時要收合條件區");
        String render=method(src,"private void renderShotPrices(");
        check(count(render,"shotRelaxButtons(")>=2,"0 筆與查不到都要在原地給放寬鈕");
        check(method(src,"private void shotRelaxButtons(").contains("fetchShotPrices("),"放寬後在浮窗裡重新查價");
        System.out.println("PASS: shot price rules (stays in overlay, inline listings, only the bottom button opens the web)");
    }
}
