package tw.poepocket.reader;

/** The small pet, hidden capture surfaces and the collapsed panel cannot take window focus. */
final class OverlayInputPolicy {
    private OverlayInputPolicy() {}
    static boolean focus(boolean expanded,boolean typing,boolean hiddenForCapture,boolean visible) {
        return expanded && typing && !hiddenForCapture && visible;
    }
}
