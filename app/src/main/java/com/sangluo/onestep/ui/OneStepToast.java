package com.sangluo.onestep.ui;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.provider.Settings;
import android.util.Log;
import android.util.TypedValue;
import android.view.Display;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.TextView;
import android.widget.Toast;

import java.util.HashMap;
import java.util.Map;

/**
 * Display-aware replacement for {@link Toast#makeText}.
 *
 * <p>The platform renders text toasts through the default display's toast presenter on
 * some devices, so a toast raised by OneStep running on an HDMI / external display still
 * appears on the phone's screen. When the target display is the default display this
 * helper behaves exactly like {@link Toast}; otherwise it renders its own toast window
 * through the activity's {@link WindowManager}, which is bound to the display OneStep is
 * shown on - the same window path used by the floating ball.</p>
 */
public final class OneStepToast {
    private static final String TAG = "OneStep40_Toast";
    private static final long SHORT_DURATION_MS = 2000L;
    private static final long LONG_DURATION_MS = 3500L;
    private static final long FADE_IN_MS = 120L;
    private static final long FADE_OUT_MS = 150L;
    private static final int TOAST_BACKGROUND = 0xffffffff;
    private static final int TOAST_BORDER = 0x334f8cff;
    private static final int TOAST_TEXT = 0xff1b1f24;
    /** Minimum distance between the toast and the bottom edge, in dp. */
    private static final float BOTTOM_MARGIN_DP = 96f;

    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());
    /** Overlay toasts currently on screen, keyed by display id. Main thread only. */
    private static final Map<Integer, OneStepToast> ACTIVE = new HashMap<>();

    private final Context context;
    private final CharSequence text;
    private final int duration;
    private final Runnable dismissRunnable = this::dismiss;

    private View view;
    private WindowManager windowManager;
    private int displayId = Display.DEFAULT_DISPLAY;

    private OneStepToast(Context context, CharSequence text, int duration) {
        this.context = context;
        this.text = text;
        this.duration = duration;
    }

    public static OneStepToast makeText(Context context, CharSequence text, int duration) {
        return new OneStepToast(context, text, duration);
    }

    public static OneStepToast makeText(Context context, int resId, int duration) {
        return new OneStepToast(context, context.getResources().getText(resId), duration);
    }

    public void show() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            MAIN_HANDLER.post(this::show);
            return;
        }
        Activity activity = findActivity(context);
        Display display = resolveDisplay(activity);
        int targetDisplayId = display == null
                ? Display.DEFAULT_DISPLAY : display.getDisplayId();
        if (targetDisplayId == Display.DEFAULT_DISPLAY
                || !showOnDisplay(activity, display, targetDisplayId)) {
            // The phone screen keeps the platform toast so its look and rate limiting stay
            // unchanged; only secondary displays need the self-rendered window.
            Toast.makeText(context, text, duration).show();
        }
    }

    public void cancel() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            MAIN_HANDLER.post(this::cancel);
            return;
        }
        dismiss();
    }

    private boolean showOnDisplay(Activity activity, Display display, int targetDisplayId) {
        final Context displayContext;
        try {
            displayContext = context.createDisplayContext(display);
        } catch (RuntimeException e) {
            Log.w(TAG, "Unable to create display context for " + targetDisplayId, e);
            return false;
        }
        final WindowManager manager;
        final int windowType;
        IBinder windowToken = null;
        if (activity != null) {
            manager = activity.getWindowManager();
        } else {
            manager = (WindowManager) displayContext.getSystemService(Context.WINDOW_SERVICE);
        }
        if (manager == null) {
            return false;
        }
        if (canDrawOverlays()) {
            windowType = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY;
        } else if (activity != null) {
            View decor = activity.getWindow() == null
                    ? null : activity.getWindow().getDecorView();
            windowToken = decor == null ? null : decor.getWindowToken();
            if (windowToken == null) {
                return false;
            }
            windowType = WindowManager.LayoutParams.TYPE_APPLICATION_PANEL;
        } else {
            return false;
        }

        TextView toastView = buildView(displayContext);
        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                windowType,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        params.y = dp(displayContext, BOTTOM_MARGIN_DP);
        params.token = windowToken;
        params.setTitle("OneStep toast");

        OneStepToast previous = ACTIVE.remove(targetDisplayId);
        if (previous != null) {
            previous.removeImmediately();
        }
        try {
            manager.addView(toastView, params);
        } catch (RuntimeException e) {
            Log.w(TAG, "Unable to show toast on display " + targetDisplayId + ": "
                    + e.getClass().getSimpleName());
            return false;
        }

        this.view = toastView;
        this.windowManager = manager;
        this.displayId = targetDisplayId;
        ACTIVE.put(targetDisplayId, this);
        toastView.setAlpha(0f);
        toastView.animate().alpha(1f).setDuration(FADE_IN_MS).start();
        MAIN_HANDLER.postDelayed(dismissRunnable,
                duration == Toast.LENGTH_LONG ? LONG_DURATION_MS : SHORT_DURATION_MS);
        return true;
    }

    private TextView buildView(Context displayContext) {
        TextView toastView = new TextView(displayContext);
        toastView.setText(text);
        toastView.setTextColor(TOAST_TEXT);
        toastView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f);
        toastView.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        toastView.setGravity(Gravity.CENTER);
        int padHorizontal = dp(displayContext, 22f);
        int padVertical = dp(displayContext, 9f);
        toastView.setPadding(padHorizontal, padVertical, padHorizontal, padVertical);
        GradientDrawable background = new GradientDrawable();
        background.setColor(TOAST_BACKGROUND);
        background.setCornerRadius(dp(displayContext, 24f));
        background.setStroke(dp(displayContext, 1f), TOAST_BORDER);
        toastView.setBackground(background);
        toastView.setMaxWidth(Math.max(1,
                (int) (displayContext.getResources().getDisplayMetrics().widthPixels * 0.72f)));
        toastView.setFocusable(false);
        toastView.setClickable(false);
        return toastView;
    }

    private void dismiss() {
        MAIN_HANDLER.removeCallbacks(dismissRunnable);
        if (ACTIVE.get(displayId) == this) {
            ACTIVE.remove(displayId);
        }
        View toastView = view;
        if (toastView == null) {
            return;
        }
        view = null;
        toastView.animate().cancel();
        toastView.animate().alpha(0f).setDuration(FADE_OUT_MS)
                .withEndAction(() -> removeView(toastView)).start();
    }

    private void removeImmediately() {
        MAIN_HANDLER.removeCallbacks(dismissRunnable);
        View toastView = view;
        view = null;
        if (toastView != null) {
            removeView(toastView);
        }
    }

    private void removeView(View toastView) {
        WindowManager manager = windowManager;
        windowManager = null;
        if (manager == null) {
            return;
        }
        try {
            manager.removeViewImmediate(toastView);
        } catch (RuntimeException ignored) {
            // The window or its activity may already be gone.
        }
    }

    private boolean canDrawOverlays() {
        try {
            return Settings.canDrawOverlays(context);
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** Unwraps theme/dialog wrappers so an activity's own (display-bound) window manager is used. */
    private static Activity findActivity(Context context) {
        Context current = context;
        for (int depth = 0; depth < 8 && current instanceof ContextWrapper; depth++) {
            if (current instanceof Activity) {
                return (Activity) current;
            }
            Context base = ((ContextWrapper) current).getBaseContext();
            if (base == current) {
                break;
            }
            current = base;
        }
        return null;
    }

    private Display resolveDisplay(Activity activity) {
        if (activity != null) {
            WindowManager manager = activity.getWindowManager();
            Display display = manager == null ? null : manager.getDefaultDisplay();
            if (display != null) {
                return display;
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                Display display = context.getDisplay();
                if (display != null) {
                    return display;
                }
            } catch (RuntimeException ignored) {
                // Some contexts cannot resolve a display; fall through to the manager.
            }
        }
        WindowManager manager =
                (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);
        return manager == null ? null : manager.getDefaultDisplay();
    }

    private static int dp(Context context, float value) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value,
                context.getResources().getDisplayMetrics()));
    }
}
