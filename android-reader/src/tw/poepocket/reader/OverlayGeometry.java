package tw.poepocket.reader;

/**
 * 浮窗展開時的大小（直屏、橫屏分開；純計算，離線可測）。
 * 以前沒有自己拉過大小時，高度跟著「內容區的高度」走：交易網頁（不在內容區裡）或正在打字時內容區是空的，
 * 浮窗就只剩一條 55dp 的扁條（橫屏沒拉過大小時最容易遇到）。現在：
 * <ul>
 * <li>沒拉過大小：橫屏寬約 44%（300～560dp，最多 60%；1.29.12 起比以前窄，機體不再又寬又胖）、高約 80%；直屏寬 325dp、高至少 340dp（內容比較高就跟著內容）。</li>
 * <li>拉過的大小照用，但一定有最小寬高（280×220dp，螢幕放不下就用整個可用範圍），不會再被壓成扁條。</li>
 * <li>永遠不超過可用範圍（不會跑出螢幕）。</li>
 * </ul>
 */
final class OverlayGeometry {
    static final int MIN_WIDTH_DP = 280, MIN_HEIGHT_DP = 220;

    private OverlayGeometry() {}

    /**
     * @param screenW,screenH 可用螢幕（不含系統列）
     * @param availW,availH 這次可以用的範圍（鍵盤開著時高度較小）
     * @param prefW,prefH 這個方向拉過的大小（0＝沒拉過）
     * @param contentH 內容區想要的高度（含標題列）
     * @return {寬, 高}（像素）
     */
    static int[] expanded(int screenW, int screenH, int availW, int availH, int prefW, int prefH, int contentH, float density) {
        boolean landscape = screenW > screenH;
        int minW = Math.min(availW, dp(MIN_WIDTH_DP, density)), minH = Math.min(availH, dp(MIN_HEIGHT_DP, density));
        int w, h;
        if (prefW > 0) w = prefW;
        else if (landscape) w = Math.min(Math.max(dp(300, density), Math.min(dp(560, density), screenW * 44 / 100)), screenW * 60 / 100);
        else w = dp(325, density);
        if (prefH > 0) h = prefH;
        else if (landscape) h = screenH * 80 / 100;
        else h = Math.max(contentH, dp(340, density));
        w = Math.max(1, Math.min(availW, Math.max(minW, w)));
        h = Math.max(1, Math.min(availH, Math.max(minH, h)));
        return new int[]{w, h};
    }

    /** 鍵盤開著時保留給鍵盤的高度：橫屏鍵盤大約佔半個螢幕，直屏約 196dp。剩下的至少留 140dp 給浮窗。 */
    static int keyboardReserve(int screenW, int screenH, float density) {
        int reserve = screenW > screenH ? screenH / 2 : dp(196, density);
        return Math.max(0, Math.min(reserve, screenH - dp(140, density)));
    }

    private static int dp(int v, float density) { return Math.round(v * density); }
}
