package tw.poepocket.reader;

/**
 * 截圖查價的框選框（純計算，座標都是截圖上的像素，離線可測）：
 * 空白處拉出新框；框好後拖四個角微調、拖框中間整個移動；太小的框（手滑點一下）自動取消。
 */
final class ShotFrame {
    static final int NONE = 0, DRAW = 1, MOVE = 2, TOP_LEFT = 3, TOP_RIGHT = 4, BOTTOM_LEFT = 5, BOTTOM_RIGHT = 6;
    /** 框至少要這麼大（截圖像素）才算數，也是拖角時的最小寬高。 */
    static final float MIN = 24;

    final int width, height;
    float left, top, right, bottom;
    boolean set;
    private int mode = NONE;
    private boolean fromSet;
    private float startX, startY, fromLeft, fromTop, fromRight, fromBottom;

    ShotFrame(int width, int height) { this.width = width; this.height = height; }

    /**
     * 手指按下。handle＝角落可以抓的半徑（截圖像素）。回傳這次在做什麼（DRAW／MOVE／角落）。
     */
    int down(float x, float y, float handle) {
        x = clampX(x); y = clampY(y);
        startX = x; startY = y;
        fromLeft = left; fromTop = top; fromRight = right; fromBottom = bottom; fromSet = set;
        mode = DRAW;
        if (set) {
            float best = handle * handle;
            float[][] corners = {{left, top, TOP_LEFT}, {right, top, TOP_RIGHT}, {left, bottom, BOTTOM_LEFT}, {right, bottom, BOTTOM_RIGHT}};
            for (float[] c : corners) {
                float d = (c[0] - x) * (c[0] - x) + (c[1] - y) * (c[1] - y);
                if (d <= best) { best = d; mode = (int) c[2]; }
            }
            if (mode == DRAW && x >= left && x <= right && y >= top && y <= bottom) mode = MOVE;
        }
        if (mode == DRAW) { left = right = x; top = bottom = y; set = true; }
        return mode;
    }

    void drag(float x, float y) {
        x = clampX(x); y = clampY(y);
        switch (mode) {
            case DRAW:
                left = Math.min(startX, x); right = Math.max(startX, x);
                top = Math.min(startY, y); bottom = Math.max(startY, y);
                break;
            case MOVE: {
                float dx = Math.max(-fromLeft, Math.min(width - fromRight, x - startX));
                float dy = Math.max(-fromTop, Math.min(height - fromBottom, y - startY));
                left = fromLeft + dx; right = fromRight + dx; top = fromTop + dy; bottom = fromBottom + dy;
                break;
            }
            case TOP_LEFT: left = Math.min(x, right - MIN); top = Math.min(y, bottom - MIN); break;
            case TOP_RIGHT: right = Math.max(x, left + MIN); top = Math.min(y, bottom - MIN); break;
            case BOTTOM_LEFT: left = Math.min(x, right - MIN); bottom = Math.max(y, top + MIN); break;
            case BOTTOM_RIGHT: right = Math.max(x, left + MIN); bottom = Math.max(y, top + MIN); break;
            default: break;
        }
        left = clampX(left); right = clampX(right); top = clampY(top); bottom = clampY(bottom);
    }

    /** 手指放開：新拉的框太小（只是點一下、手滑）就當沒拉，原本的框（有的話）留著。 */
    void up() {
        if (mode == DRAW && !valid()) restore();
        mode = NONE;
    }

    /** 手勢被打斷（例如兩指）：回到按下前的框。 */
    void cancel() {
        restore();
        mode = NONE;
    }

    private void restore() { left = fromLeft; top = fromTop; right = fromRight; bottom = fromBottom; set = fromSet; }

    boolean valid() { return set && right - left >= MIN && bottom - top >= MIN; }

    void clear() { set = false; left = top = right = bottom = 0; mode = NONE; }

    /** {左, 上, 右, 下}（整數像素，不超出截圖）；沒有有效的框是 null。 */
    int[] region() {
        if (!valid()) return null;
        return new int[]{(int) Math.floor(left), (int) Math.floor(top), Math.min(width, (int) Math.ceil(right)), Math.min(height, (int) Math.ceil(bottom))};
    }

    private float clampX(float x) { return Math.max(0, Math.min(width, x)); }
    private float clampY(float y) { return Math.max(0, Math.min(height, y)); }
}
