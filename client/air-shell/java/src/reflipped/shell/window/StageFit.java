package reflipped.shell.window;

/**
 * Where the full-screen stage goes inside a smaller window: scaled by one factor so all of it fits, and centred.
 * Plain arithmetic, no Android, so that test/window-fit-test.sh can check it on a computer.
 */
final class StageFit {
    /** A window lower than this share of the display is a floating or split window even if Android doesn't say so. */
    private static final int FULL_HEIGHT_PERCENT = 85;

    final int stageWidth;
    final int stageHeight;
    final float scale;
    /** The scaled stage's rectangle in the frame. */
    final int left;
    final int top;
    final int right;
    final int bottom;

    private final int frameHeight;

    private StageFit(int stageWidth, int stageHeight, int frameHeight, float scale, int left, int top) {
        this.stageWidth = stageWidth;
        this.stageHeight = stageHeight;
        this.frameHeight = frameHeight;
        this.scale = scale;
        this.left = left;
        this.top = top;
        this.right = left + Math.round(stageWidth * scale);
        this.bottom = top + Math.round(stageHeight * scale);
    }

    /**
     * `insetTop` is the height of the window's own title bar, when it is drawn over the app; `insetBottom` is what can't
     * be seen or touched at the bottom.
     */
    static StageFit compute(int frameWidth, int frameHeight, int insetTop, int insetBottom, int stageWidth, int stageHeight) {
        int room = frameHeight - insetTop - insetBottom;
        // an empty window (while it opens or closes) must not give a scale of 0: the view's matrix has to be invertible
        if (frameWidth <= 0 || room <= 0 || stageWidth <= 0 || stageHeight <= 0)
            return new StageFit(stageWidth, stageHeight, frameHeight, 1f, 0, 0);
        float scale = Math.min(frameWidth / (float) stageWidth, room / (float) stageHeight);
        int left = Math.round((frameWidth - stageWidth * scale) / 2);
        int top = insetTop + Math.round((room - stageHeight * scale) / 2);
        return new StageFit(stageWidth, stageHeight, frameHeight, scale, left, top);
    }

    /**
     * How much of the frame's bottom a floating window doesn't show. HyperOS lays the app out taller than the window it
     * shows, by the height of the camera cutout (80 px on a Poco F4). `rootHeight` and `windowHeight` are the two sizes
     * Android gives for the window (0: unknown); if neither is lower than the frame, the cutout's height is assumed.
     */
    static int hiddenBottom(int frameBottom, int rootHeight, int windowHeight, int cutout) {
        int shown = frameBottom;
        if (rootHeight > 0) shown = Math.min(shown, rootHeight);
        if (windowHeight > 0) shown = Math.min(shown, windowHeight);
        return shown < frameBottom ? frameBottom - shown : Math.max(0, cutout);
    }

    static boolean isWindowed(boolean reported, int windowHeight, int displayHeight) {
        return reported || windowHeight > 0 && windowHeight * 100L < displayHeight * (long) FULL_HEIGHT_PERCENT;
    }

    /** How much of the stage, in its own pixels, a keyboard covers that takes `keyboard` pixels of the window. */
    int keyboardOnStage(int keyboard) {
        int covered = keyboard - (frameHeight - bottom);
        return covered <= 0 ? 0 : Math.round(covered / scale);
    }

    boolean sameAs(StageFit other) {
        return other != null && stageWidth == other.stageWidth && stageHeight == other.stageHeight
                && frameHeight == other.frameHeight && scale == other.scale && left == other.left && top == other.top;
    }

    @Override
    public String toString() {
        return "stage " + stageWidth + "x" + stageHeight + " x" + scale + " at " + left + "," + top;
    }
}
