package reflipped.shell.window;

public final class StageFitTest {
    public static void main(String[] args) {
        // a 1080x2400 phone's floating window: the whole stage, centred, no stretching
        StageFit small = StageFit.compute(1080, 1920, 0, 0, 1080, 2400);
        check(small.scale == 0.8f, "scale " + small);
        check(small.left == 108 && small.right == 972 && small.top == 0 && small.bottom == 1920, "place " + small);

        // every shape: inside the frame, one side filled, the same aspect ratio
        int[][] frames = {{1080, 2400}, {1080, 1200}, {540, 1200}, {700, 700}, {2400, 1080}, {333, 1999}, {1, 1}};
        for (int[] f : frames) {
            for (int inset : new int[]{0, 60}) {
                if (f[1] <= inset) continue;
                StageFit fit = StageFit.compute(f[0], f[1], inset, 0, 1080, 2400);
                String at = f[0] + "x" + f[1] + "-" + inset + ": " + fit;
                check(fit.left >= 0 && fit.top >= inset && fit.right <= f[0] + 1 && fit.bottom <= f[1] + 1, "outside " + at);
                check(Math.abs(fit.right - fit.left - f[0]) <= 1 || Math.abs(fit.bottom - fit.top - (f[1] - inset)) <= 1,
                        "too small " + at);
                check(Math.abs(fit.left - (f[0] - fit.right)) <= 2, "off centre " + at);
            }
        }
        check(StageFit.compute(1080, 2400, 0, 0, 1080, 2400).scale == 1f, "full size is left alone");
        check(StageFit.compute(0, 0, 0, 0, 1080, 2400).scale == 1f, "an empty window keeps an invertible matrix");
        check(StageFit.compute(500, 40, 60, 0, 1080, 2400).scale == 1f, "a window lower than its title bar");

        // a Poco F4's floating window: laid out at 1808, shown at 1728, title bar 118, swipe handle 44
        check(StageFit.hiddenBottom(1808, 1808, 1728, 80) == 80, "the window's own size");
        check(StageFit.hiddenBottom(1808, 1808, 1808, 80) == 80, "no size tells: the cutout");
        check(StageFit.hiddenBottom(1808, 1728, 0, 80) == 80, "the root's size");
        check(StageFit.hiddenBottom(1728, 1728, 1728, 0) == 0, "no cutout, nothing hidden");
        StageFit poco = StageFit.compute(1080, 1808, 118, 80 + 44, 1080, 2400);
        check(poco.top == 118 && poco.bottom <= 1728 - 44 + 1 && poco.bottom >= 1728 - 44 - 1, "above the handle " + poco);
        check(StageFit.compute(1080, 100, 60, 50, 1080, 2400).scale == 1f, "no room between the insets");

        check(!StageFit.isWindowed(false, 2400, 2400), "full screen");
        check(!StageFit.isWindowed(false, 2130, 2400), "full screen less the system bars");
        check(!StageFit.isWindowed(false, 0, 2400), "not measured yet");
        check(StageFit.isWindowed(false, 1920, 2400), "an unreported small window");
        check(StageFit.isWindowed(true, 2400, 2400), "Android's own answer");

        // the keyboard's 600 window pixels are 750 stage pixels at 0.8; the bar below the stage doesn't count
        check(small.keyboardOnStage(600) == 750, "keyboard " + small.keyboardOnStage(600));
        check(small.keyboardOnStage(0) == 0, "no keyboard");
        StageFit wide = StageFit.compute(540, 1600, 0, 0, 1080, 2400);  // scale 0.5, 200 px bars above and below
        check(wide.top == 200 && wide.keyboardOnStage(150) == 0 && wide.keyboardOnStage(300) == 200, "bar " + wide);
        System.out.println("The stage fits whole, centred and unstretched into every window");
    }

    private static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
    }
}
