package tw.poepocket.reader;

final class OverlayBoundsCheck {
    public static void main(String[] args) {
        expect(OverlayService.boundedSize(100,260,600)==260);
        expect(OverlayService.boundedSize(700,260,600)==600);
        expect(OverlayService.boundedSize(380,260,600)==380);
        expect(OverlayService.boundedSize(300,260,200)==200);
        expect(OverlayService.boundedSize(-50,120,0)==1);
        System.out.println("PASS: overlay minimum, maximum, screen edge and constrained display");
    }

    private static void expect(boolean valid) {if (!valid) throw new AssertionError("Invalid overlay bounds");}
}
