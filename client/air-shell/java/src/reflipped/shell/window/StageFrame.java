package reflipped.shell.window;

import android.app.Activity;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.Point;
import android.os.Build;
import android.util.Log;
import android.view.DisplayCutout;
import android.view.View;
import android.view.WindowInsets;
import android.widget.FrameLayout;

import reflipped.shell.common.StubContext;

/**
 * Sits between the activity and AIR's own layout, and shows the game whole in a floating or split window.
 *
 * AIR can't take a window that gets lower. AIRWindowSurfaceView.surfaceChanged reads "same orientation, less height" as
 * a soft keyboard opening: it slides the stage up by the difference (top cut off, black strip below, touches off by as
 * much) and never tells the SWF about a new size. Its layout also slides the stage by the navigation bar's inset, which
 * an app can't always hide in such a window.
 *
 * So AIR never sees the window shrink. While windowed, its layout keeps the full-screen size and is scaled down as a
 * whole; its SurfaceViews follow the view's matrix (Android 7+, hardware-accelerated windows only: {@link
 * WindowFitProvider}) and Android maps touches back through it. In full screen this is an ordinary FrameLayout.
 */
final class StageFrame extends FrameLayout {
    /** The strip at the bottom of a floating window that its swipe handle takes, in dp. */
    private static final int HANDLE_DP = 16;

    private final Activity activity;
    private final View stage;
    /**
     * Black strips above, below, left and right of the scaled stage. Views, not something this frame draws: AIR reports
     * its unscaled size as transparent, so whatever is behind the app would show there, and Android takes only views
     * that come after AIR's back out of that region.
     */
    private final View[] bars = new View[4];
    private int fullWidth;
    private int fullHeight;
    private int captionTop;
    private boolean windowed;
    /** The current placement; null in full screen. */
    private StageFit fit;

    StageFrame(Activity activity, View stage) {
        super(activity);
        this.activity = activity;
        this.stage = stage;
        addView(stage, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        for (int i = 0; i < bars.length; i++) {
            bars[i] = new View(activity);
            bars[i].setBackgroundColor(Color.BLACK);
            addView(bars[i], new LayoutParams(0, 0));
        }
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int width = MeasureSpec.getSize(widthSpec);
        int height = MeasureSpec.getSize(heightSpec);
        // Decided here, not after the layout: AIR's surface must not be laid out at the small size even once.
        windowed = isWindowed(height);
        if (!windowed) {
            // the largest height seen at this width: a keyboard may be open now
            fullHeight = width == fullWidth ? Math.max(fullHeight, height) : height;
            fullWidth = width;
            super.onMeasure(widthSpec, heightSpec);
            return;
        }
        if (fullWidth <= 0 || fullHeight <= 0) {  // started in a small window; the game is portrait only
            Point display = displaySize();
            fullWidth = Math.min(display.x, display.y);
            fullHeight = Math.max(display.x, display.y);
        }
        stage.measure(MeasureSpec.makeMeasureSpec(fullWidth, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(fullHeight, MeasureSpec.EXACTLY));
        setMeasuredDimension(width, height);
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        StageFit next = null;
        if (windowed) {
            next = StageFit.compute(right - left, bottom - top, captionTop, bottomInset(bottom - top), fullWidth, fullHeight);
            stage.layout(0, 0, fullWidth, fullHeight);
            int width = right - left;
            bars[0].layout(0, 0, width, next.top);
            bars[1].layout(0, next.bottom, width, Math.max(next.bottom, bottom - top));
            bars[2].layout(0, next.top, next.left, next.bottom);
            bars[3].layout(next.right, next.top, Math.max(next.right, width), next.bottom);
        } else {
            super.onLayout(changed, left, top, right, bottom);
        }
        if (next == null ? fit == null : next.sameAs(fit)) return;
        fit = next;
        stage.setPivotX(0);
        stage.setPivotY(0);
        stage.setScaleX(next == null ? 1 : next.scale);
        stage.setScaleY(next == null ? 1 : next.scale);
        stage.setTranslationX(next == null ? 0 : next.left);
        stage.setTranslationY(next == null ? 0 : next.top);
        post(this::requestApplyInsets);  // the insets AIR gets depend on the placement
        Log.i(StubContext.TAG, "window " + (right - left) + "x" + (bottom - top) + ": "
                + (next == null ? "full screen" : next + ", accelerated=" + isHardwareAccelerated()));
    }

    /** What a floating window hides at the bottom, and its swipe handle, which would lie over the game's own buttons. */
    @SuppressWarnings("deprecation")  // WindowMetrics needs Android 11
    private int bottomInset(int height) {
        int[] at = new int[2];
        getLocationInWindow(at);
        if (captionTop <= 0 && at[1] <= 0) return 0;  // no title bar: a split window
        int root = getRootView().getHeight();
        int window = Build.VERSION.SDK_INT < 30 ? 0
                : activity.getWindowManager().getCurrentWindowMetrics().getBounds().height();
        int cutout = 0;
        if (Build.VERSION.SDK_INT >= 29) {
            DisplayCutout camera = activity.getWindowManager().getDefaultDisplay().getCutout();
            if (camera != null) cutout = camera.getSafeInsetTop();
        }
        int hidden = StageFit.hiddenBottom(at[1] + height, root, window, cutout);
        Log.i(StubContext.TAG, "floating window: frame " + height + " at " + at[1] + ", title " + captionTop + ", root "
                + root + ", window " + window + ", cutout " + cutout + ": hidden " + hidden);
        return hidden + Math.round(HANDLE_DP * getResources().getDisplayMetrics().density);
    }

    /** AIR slides the stage up by the larger of the keyboard's and the navigation bar's inset. */
    @Override
    public WindowInsets dispatchApplyWindowInsets(WindowInsets insets) {
        if (Build.VERSION.SDK_INT < 30) return super.dispatchApplyWindowInsets(insets);
        int caption = insets.getInsets(WindowInsets.Type.captionBar()).top;
        if (caption != captionTop) {
            captionTop = caption;
            requestLayout();
        }
        if (fit == null) return super.dispatchApplyWindowInsets(insets);
        int keyboard = fit.keyboardOnStage(insets.getInsets(WindowInsets.Type.ime()).bottom);
        super.dispatchApplyWindowInsets(new WindowInsets.Builder(insets)
                .setInsets(WindowInsets.Type.navigationBars(), Insets.NONE)
                .setInsets(WindowInsets.Type.ime(), Insets.of(0, 0, 0, keyboard))
                .build());
        return insets;
    }

    /**
     * Android's own answer, or a height well below the display's: not every skin reports its small windows. This runs
     * while measuring, when the window's views still have their old sizes, so it asks the configuration (a keyboard
     * doesn't change it) and the height offered now (it may arrive first, but a keyboard can be the reason for it).
     */
    private boolean isWindowed(int offeredHeight) {
        int display = displaySize().y;
        Configuration config = activity.getResources().getConfiguration();
        int configured = Math.round(config.screenHeightDp * config.densityDpi / 160f);
        return StageFit.isWindowed(activity.isInMultiWindowMode() || activity.isInPictureInPictureMode(), configured, display)
                || StageFit.isWindowed(false, offeredHeight, display) && !keyboardOpen(display);
    }

    @SuppressWarnings("deprecation")  // WindowInsets.Type needs Android 11
    private boolean keyboardOpen(int displayHeight) {
        WindowInsets insets = getRootWindowInsets();
        if (insets == null) return false;
        if (Build.VERSION.SDK_INT >= 30) return insets.isVisible(WindowInsets.Type.ime());
        return insets.getSystemWindowInsetBottom() > displayHeight * 15 / 100;  // more than a navigation bar
    }

    @SuppressWarnings("deprecation")  // WindowMetrics needs Android 11
    private Point displaySize() {
        Point size = new Point();
        activity.getWindowManager().getDefaultDisplay().getRealSize(size);
        return size;
    }
}
