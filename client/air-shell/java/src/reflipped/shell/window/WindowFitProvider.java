package reflipped.shell.window;

import android.app.Activity;
import android.app.Application;
import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;

import reflipped.shell.common.StubContext;

/**
 * Puts a {@link StageFrame} around AIR's layout. It provides no content: a provider is the one component Android creates
 * before the activity, and this has to be in place before AIR's first layout. The extensions come much later, when the
 * SWF is already running at whatever size the window had.
 */
public final class WindowFitProvider extends ContentProvider implements Application.ActivityLifecycleCallbacks {
    /** AIR's activity, which adt generates in the app's own package. */
    private static final String AIR_ACTIVITY = "AppEntry";

    @Override
    public boolean onCreate() {
        Context app = getContext() == null ? null : getContext().getApplicationContext();
        if (app instanceof Application) ((Application) app).registerActivityLifecycleCallbacks(this);
        else Log.w(StubContext.TAG, "window fit: no application, floating windows will be cropped");
        return true;
    }

    /** Runs inside AppEntry's super.onCreate(), before AIR sets its content view. */
    @Override
    public void onActivityCreated(Activity activity, Bundle state) {
        if (!isAir(activity)) return;
        // adt turns hardware acceleration off for the app; without it a SurfaceView ignores its parents' scale
        activity.getWindow().setFlags(WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED);
    }

    /** The first resume comes before the window's first layout, so AIR's surfaces don't exist yet. */
    @Override
    public void onActivityResumed(Activity activity) {
        if (!isAir(activity)) return;
        ViewGroup content = activity.findViewById(android.R.id.content);
        View stage = content == null ? null : content.getChildAt(0);
        if (stage == null || stage instanceof StageFrame) return;
        View focused = stage.findFocus();  // AIR's view gets the keys, Back included
        ViewGroup.LayoutParams params = stage.getLayoutParams();
        content.removeView(stage);
        StageFrame frame = new StageFrame(activity, stage);
        content.addView(frame, 0, params);
        SmoothDisplay smooth = SmoothDisplay.request(activity);
        if (smooth != null) frame.getViewTreeObserver().addOnGlobalLayoutListener(() -> smooth.watch(frame));
        if (focused != null) focused.requestFocus();
        Log.i(StubContext.TAG, "window fit: installed");
    }

    private static boolean isAir(Activity activity) {
        return AIR_ACTIVITY.equals(activity.getClass().getSimpleName());
    }

    @Override
    public void onActivityStarted(Activity activity) {
    }

    @Override
    public void onActivityPaused(Activity activity) {
    }

    @Override
    public void onActivityStopped(Activity activity) {
    }

    @Override
    public void onActivitySaveInstanceState(Activity activity, Bundle state) {
    }

    @Override
    public void onActivityDestroyed(Activity activity) {
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] args, String order) {
        return null;
    }

    @Override
    public String getType(Uri uri) {
        return null;
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        return null;
    }

    @Override
    public int delete(Uri uri, String selection, String[] args) {
        return 0;
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] args) {
        return 0;
    }
}
