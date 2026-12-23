package reflipped.shell.window;

import android.app.Activity;
import android.os.Build;
import android.util.Log;
import android.view.Display;
import android.view.Surface;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;

import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

import reflipped.shell.common.StubContext;

/**
 * Asks Android for the display mode {@link RefreshRate} picks, while the game is in front. AIR asks for none, so a phone
 * that saves power runs its display at 60 Hz, where every late frame halves the frame rate.
 *
 * Both are requests: the phone's own settings (a fixed 60 Hz, the battery saver) win.
 */
final class SmoothDisplay implements SurfaceHolder.Callback {
    private final Set<SurfaceView> seen = Collections.newSetFromMap(new WeakHashMap<>());
    private final float rate;

    private SmoothDisplay(float rate) {
        this.rate = rate;
    }

    /** Null if the display has no better mode to offer. */
    @SuppressWarnings("deprecation")  // Activity.getDisplay needs Android 11
    static SmoothDisplay request(Activity activity) {
        Display display = activity.getWindowManager().getDefaultDisplay();
        Display.Mode now = display.getMode();
        Display.Mode[] modes = display.getSupportedModes();
        float[] rates = new float[modes.length];
        for (int i = 0; i < modes.length; i++) {
            // never another resolution: that would resize the stage
            boolean sameSize = modes[i].getPhysicalWidth() == now.getPhysicalWidth()
                    && modes[i].getPhysicalHeight() == now.getPhysicalHeight();
            rates[i] = sameSize ? modes[i].getRefreshRate() : 0;
        }
        int best = RefreshRate.best(rates);
        Log.i(StubContext.TAG, "display: " + now.getRefreshRate() + " Hz, asking for " + (best < 0 ? "no other" : rates[best]));
        if (best < 0 || Math.round(rates[best]) <= RefreshRate.GAME_FPS) return null;
        WindowManager.LayoutParams params = activity.getWindow().getAttributes();
        params.preferredDisplayModeId = modes[best].getModeId();
        activity.getWindow().setAttributes(params);
        return new SmoothDisplay(rates[best]);
    }

    /**
     * Asks for every surface AIR draws on too: Android otherwise sees 60 new frames a second on them and may go back to
     * 60 Hz. AIR makes the game's surface long after its window, so this is called at each layout.
     */
    void watch(View view) {
        if (Build.VERSION.SDK_INT < 30) return;
        if (view instanceof SurfaceView && seen.add((SurfaceView) view)) {
            SurfaceHolder holder = ((SurfaceView) view).getHolder();
            holder.addCallback(this);
            ask(holder);
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) watch(group.getChildAt(i));
        }
    }

    private void ask(SurfaceHolder holder) {
        Surface surface = holder.getSurface();
        if (Build.VERSION.SDK_INT < 30 || surface == null || !surface.isValid()) return;
        try {
            surface.setFrameRate(rate, Surface.FRAME_RATE_COMPATIBILITY_DEFAULT);
        } catch (IllegalStateException | IllegalArgumentException e) {  // released meanwhile
            Log.w(StubContext.TAG, "display: a surface took no frame rate: " + e);
        }
    }

    @Override
    public void surfaceCreated(SurfaceHolder holder) {
        ask(holder);
    }

    @Override
    public void surfaceChanged(SurfaceHolder holder, int format, int width, int height) {
        ask(holder);
    }

    @Override
    public void surfaceDestroyed(SurfaceHolder holder) {
    }
}
