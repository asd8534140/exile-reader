package tw.poepocket.reader;

/** 浮窗大小（直屏／橫屏、沒拉過／拉過、鍵盤、扁條防呆）；離線。 */
public final class OverlayGeometryCheck {
    private static int failed;

    private static void check(boolean ok, String name) {
        if (!ok) { failed++; System.out.println("FAIL " + name); }
    }

    public static void main(String[] args) {
        for (float d : new float[]{2.0f, 2.625f, 3.0f, 3.5f}) {
            // 常見手機：直屏 1080×2340，橫屏 2340×1080（扣掉系統列）
            int lw = 2200, lh = 1000, pw = 1080, ph = 2200;
            int dp55 = Math.round(79 * d);
            int[] land = OverlayGeometry.expanded(lw, lh, lw, lh, 0, 0, dp55, d);
            check(land[1] >= lh * 75 / 100 && land[1] <= lh * 85 / 100, d + " 橫屏沒拉過：高 " + land[1] + " 約 80%（以前只剩 " + dp55 + "）");
            check(land[0] >= lw * 40 / 100 && land[0] <= lw * 50 / 100, d + " 橫屏沒拉過：寬 " + land[0] + " 不到一半（比以前窄），不擋死遊戲");
            int[] tiny = OverlayGeometry.expanded(lw, lh, lw, lh, Math.round(100 * d), Math.round(60 * d), dp55, d);
            check(tiny[0] >= Math.round(280 * d) && tiny[1] >= Math.round(220 * d), d + " 拉得太小也有最小寬高：" + tiny[0] + "×" + tiny[1]);
            int[] huge = OverlayGeometry.expanded(lw, lh, lw, lh, 99999, 99999, dp55, d);
            check(huge[0] <= lw && huge[1] <= lh, d + " 不會跑出螢幕");
            int[] kept = OverlayGeometry.expanded(lw, lh, lw, lh, 1500, 800, dp55, d);
            check(kept[0] == 1500 && kept[1] == 800, d + " 拉過的大小照用");
            int[] port = OverlayGeometry.expanded(pw, ph, pw, ph, 0, 0, dp55, d);
            check(port[1] >= Math.round(340 * d) && port[0] == Math.min(pw, Math.round(325 * d)), d + " 直屏沒拉過：交易網頁／打字時也不是扁條（" + port[1] + "）");
            int reserve = OverlayGeometry.keyboardReserve(lw, lh, d);
            int[] typing = OverlayGeometry.expanded(lw, lh, lw, lh - reserve, 0, 0, dp55, d);
            check(lh - reserve >= Math.round(140 * d) || lh < Math.round(280 * d), d + " 橫屏鍵盤開著還留至少 140dp");
            check(typing[1] == lh - reserve || typing[1] >= Math.round(220 * d), d + " 鍵盤開著時高度用剩下的範圍：" + typing[1]);
            int[] small = OverlayGeometry.expanded(500, 300, 500, 300, 0, 0, dp55, d);
            check(small[0] <= 500 && small[1] <= 300 && small[1] > 0, d + " 小螢幕：最小值也不超出螢幕");
        }
        // 截圖查價的框選框（截圖 2340×1080）
        ShotFrame f = new ShotFrame(2340, 1080);
        check(f.region() == null, "一開始沒有框，確認鈕不能按");
        f.down(1500, 200, 40); f.drag(1900, 700); f.up();
        int[] r = f.region();
        check(r != null && r[0] == 1500 && r[1] == 200 && r[2] == 1900 && r[3] == 700, "拉出一個框");
        check(f.down(1905, 695, 40) == ShotFrame.BOTTOM_RIGHT, "按在右下角附近 → 抓到右下角");
        f.drag(2000, 800); f.up();
        r = f.region();
        check(r[2] == 2000 && r[3] == 800 && r[0] == 1500 && r[1] == 200, "拖右下角只改右下，其他邊不動");
        check(f.down(1498, 203, 40) == ShotFrame.TOP_LEFT, "左上角也抓得到");
        f.drag(1950, 790); f.up();
        r = f.region();
        check(r[0] < r[2] && r[1] < r[3] && r[2] - r[0] >= ShotFrame.MIN && r[3] - r[1] >= ShotFrame.MIN, "把左上角拖過頭也不會翻面，至少留最小寬高");
        ShotFrame g = new ShotFrame(2340, 1080);
        g.down(100, 100, 40); g.drag(500, 400); g.up();
        check(g.down(300, 250, 40) == ShotFrame.MOVE, "按在框中間 → 移動");
        g.drag(5000, 5000); g.up();
        r = g.region();
        check(r[2] == 2340 && r[3] == 1080 && r[2] - r[0] == 400 && r[3] - r[1] == 300, "整個框移動、不超出截圖、大小不變");
        g.down(50, 50, 40); g.drag(52, 53); g.up();
        r = g.region();
        check(r != null && r[2] - r[0] == 400, "框外手滑點一下：不會把原本的框弄掉");
        g.down(60, 60, 40); g.drag(80, 80); g.cancel();
        check(g.region() != null && g.region()[2] - g.region()[0] == 400, "兩指打斷 → 回到原本的框");
        g.clear();
        check(g.region() == null, "「重拉」清掉框");
        System.out.println(failed == 0 ? "OverlayGeometryCheck OK" : failed + " FAILED");
        if (failed > 0) System.exit(1);
    }
}
