package com.sangluo.onestep.ui.virtualwindow;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.graphics.Rect;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.text.TextUtils;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.PixelCopy;
import android.view.SurfaceControl;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.TextView;

import com.sangluo.onestep.data.apps.LauncherAppRepository;
import com.sangluo.onestep.VirtualDisplayDensityPolicy;
import com.sangluo.onestep.data.settings.OneStepSettings;
import com.sangluo.onestep.data.settings.OneStepSettingsStore;
import com.sangluo.onestep.model.LauncherApp;

/**
 * Owns one Windows-style floating window: creates the content backend, keeps the
 * geometry state (drag, aspect-locked resize, minimise/maximise) and persists it per
 * display and package.
 *
 * <p>The window lives in its own {@link WindowManager} window rather than inside the
 * activity view tree: the activity hosts live app surfaces (SurfaceViews) whose
 * punch-through compositing hides views drawn above them in the same window, and a
 * view inside the activity would also disappear behind other apps. An overlay window
 * places the window above everything on the display it was opened on, like the
 * floating ball.
 */
public final class VirtualWindowController {
    private static final String TAG = "OneStep40";
    private static final long REAPPLY_RETRY_DELAY_MS = 32L;
    /** Gap between the window's rounded corner and the resize arc, and its stroke. */
    private static final float RESIZE_ARC_GAP_DP = 3f;
    private static final float RESIZE_ARC_STROKE_DP = 3.5f;
    private static final int RESIZE_ARC_PAD_DP = 2;
    /** Veil behind the rounded app surface corners: white, 90% transparent. */
    private static final float SURFACE_CORNER_VEIL_ALPHA = 0.1f;
    /** Per-window positional offset applied to the default geometry (cascade). */
    private static final float CASCADE_OFFSET_RATIO = 0.035f;
    /** Delays after launch at which the content under the handle dots is sampled. */
    private static final long[] HANDLE_DOT_SAMPLE_DELAYS_MS = {600L, 1600L, 3200L};
    /** Height of the content strip sampled under the handle bar. */
    private static final float HANDLE_DOT_SAMPLE_HEIGHT_DP = 10f;
    /** Delay after a width change before the bar backdrop is re-sampled. */
    private static final long HANDLE_DOT_RESAMPLE_DELAY_MS = 200L;
    /** Backdrop luminance (0..1) below which the dots turn white. */
    private static final float HANDLE_DOT_LUMINANCE_THRESHOLD = 0.5f;

    public interface Host {
        Context context();

        WindowManager windowManager();

        /** Token of the activity window, used when an overlay window is not allowed. */
        IBinder windowToken();

        /** Usable area of the activity display, in pixels. */
        int areaWidth();

        int areaHeight();

        /**
         * Stable identity of the display the window lives on. Persisted geometry is
         * kept per display, so phone, HDMI and virtual screens never share a layout.
         */
        String displayKey();

        OneStepSettingsStore settingsStore();

        LauncherAppRepository launcherAppRepository();

        int dp(float value);

        /** The window appeared or disappeared; used to suspend side input routing. */
        void onWindowVisibilityChanged(boolean visible);

        /** The user interacted with this window; it becomes the Back-key target. */
        default void onWindowFocused() {
        }

        /** The window was minimised, restored or closed: the host refreshes its icon dock. */
        default void onWindowStateChanged() {
        }

        /** True while this window is already the topmost floating window. */
        default boolean isTopFloatingWindow() {
            return false;
        }

        /** This window was re-attached so it now stacks above the other floating ones. */
        default void onWindowRaised() {
        }

        /**
         * Zero-based index of this window among the floating windows. Used to cascade
         * the default position so freshly opened windows do not stack exactly.
         */
        default int floatingWindowIndex() {
            return 0;
        }

        /** Screen origin of {@link #areaWidth()}/{@link #areaHeight()}. */
        default int areaLeft() {
            return 0;
        }

        default int areaTop() {
            return 0;
        }

        /** Persisted window state for one app; the 高效布局 editor redirects this. */
        default VirtualWindowState loadWindowState(String packageKey) {
            OneStepSettingsStore store = settingsStore();
            return store == null ? null
                    : store.loadVirtualWindowState(displayKey(), packageKey);
        }

        default void saveWindowState(String packageKey, VirtualWindowState state) {
            OneStepSettingsStore store = settingsStore();
            if (store != null) {
                store.saveVirtualWindowState(displayKey(), packageKey, state);
            }
        }

        /** The content backend could not be created; the caller may fall back. */
        void onOpenFailed(String packageName, String reason);

        /** Title-bar action: move this app into an empty side slot. */
        void onMoveToSideSlot(LauncherApp app);

        /**
         * A transient app-driven landscape fullscreen ended because the window was closed
         * or minimised without the hosted app requesting portrait again.
         */
        default void onHostedLandscapeFullscreenEnded() {
        }
    }

    public interface ContentFactory {
        /**
         * @param restartApp force a clean relaunch (needed when the app still owns a task
         *                   elsewhere); false keeps the running process and only creates a
         *                   new task on the window's display.
         */
        VirtualWindowContent create(Context context, LauncherApp app, boolean restartApp);
    }

    private final Host host;
    private final ContentFactory contentFactory;

    private VirtualWindowView windowView;
    private WindowManager.LayoutParams windowParams;
    private boolean windowAttached;
    /**
     * Handle + toolbar live in their own overlay window: the hosted app surface punches
     * through the main window, so views drawn above it inside that window never show.
     */
    private FrameLayout chromeView;
    private WindowManager.LayoutParams chromeParams;
    private boolean chromeAttached;
    /** Small always-visible 「横竖屏」 pill used by the 高效布局 editor windows. */
    private boolean handleSamplePending;
    /** Arc shown outside the corner being dragged, in its own non-touchable window. */
    private VirtualWindowCornerArcView cornerArcView;
    private WindowManager.LayoutParams cornerArcParams;
    private boolean cornerArcAttached;
    private int cornerArcHandle = -1;
    /** Last corner radius applied to the hosted surface, to avoid repeated transactions. */
    private SurfaceControl roundedContentSurface;
    private float roundedContentRadius = -1f;
    private VirtualWindowContent content;
    private LauncherApp app;
    private String packageName = "";
    private String instanceKey = "";
    private VirtualWindowState state;
    private int boundsRetryCount;
    /** True while the window belongs to the 高效布局 editor canvas. */
    private boolean layoutMode;
    private int layoutDesignAreaWidth;
    private int layoutDesignAreaHeight;
    private VirtualWindowState layoutWindowState;
    /** Scoped configuration used when a slot layout opens this floating window. */
    private VirtualWindowState sessionInitialState;
    private java.util.function.Consumer<VirtualWindowState> sessionSaveSink;
    private Runnable layoutSaveCallback;
    /** Transient landscape fullscreen requested by the hosted app's own orientation request. */
    private boolean hostedLandscapeFullscreen;
    private VirtualWindowState hostedLandscapeRestoreState;

    public VirtualWindowController(Host host, ContentFactory contentFactory) {
        this.host = host;
        this.contentFactory = contentFactory;
    }

    public boolean isShowing() {
        return windowView != null;
    }

    public String currentPackage() {
        return packageName;
    }

    /** Identifies the exact app instance (package + Android user) hosted here. */
    public String currentInstanceKey() {
        return instanceKey;
    }

    /** Marks this window as part of the 高效布局 editor: app content only, no chrome. */
    public void setLayoutMode(boolean layoutMode) {
        this.layoutMode = layoutMode;
    }

    /**
     * Design-pixel resolution of the layout canvas. In layout mode geometry remains
     * stored in design pixels while the on-screen editor canvas can be scaled to fit.
     */
    public void setLayoutDesignArea(int width, int height) {
        layoutDesignAreaWidth = Math.max(0, width);
        layoutDesignAreaHeight = Math.max(0, height);
    }

    /**
     * The persisted configuration loaded for the layout being edited. It wins over the
     * independent floating-window state so layouts stay isolated from it.
     */
    public void setLayoutWindowState(VirtualWindowState state) {
        layoutWindowState = state;
    }

    /**
     * Scopes this floating window to one slot layout: it opens with the given state
     * and every later state save goes to the sink instead of the app's normal
     * floating-window configuration.
     */
    public void setWindowStateScope(VirtualWindowState initialState,
                                    java.util.function.Consumer<VirtualWindowState> saveSink) {
        sessionInitialState = initialState == null ? null : initialState.copy();
        sessionSaveSink = saveSink;
    }

    public void clearWindowStateScope() {
        sessionInitialState = null;
        sessionSaveSink = null;
    }

    public VirtualWindowState currentState() {
        return state;
    }

    /** Called after a geometry/DPI change so the editor can persist the configuration. */
    public void setLayoutSaveCallback(Runnable callback) {
        layoutSaveCallback = callback;
    }

    /**
     * Positions and sizes the window from layout design pixels. Used when the layout is
     * opened in a slot, where the layout rectangle (not the floating-window geometry)
     * decides the frame.
     */
    public void applyLayoutBounds(int left, int top, int width, int height,
                                  int areaWidth, int areaHeight) {
        if (state == null || windowView == null || areaWidth <= 0 || areaHeight <= 0) {
            return;
        }
        state.maximized = false;
        state.minimized = false;
        state.aspectIndex = VirtualWindowState.ASPECT_FREE;
        state.landscape = width >= height;
        state.setBoundsRatios(left / (float) areaWidth, top / (float) areaHeight,
                width / (float) areaWidth, height / (float) areaHeight);
        applyBounds();
    }

    /** Updates the backend's fixed design resolution for a layout editor window. */
    public void setLayoutContentSize(int width, int height) {
        if (content == null) {
            return;
        }
        content.setFixedContentSize(Math.max(1, width), Math.max(1, height));
        content.onBoundsChanged();
    }

    /** Replaces the live state (rebuilt for another resolution) and re-fits the window. */
    public void replaceState(VirtualWindowState newState) {
        if (newState == null || windowView == null) {
            return;
        }
        state = newState;
        windowView.setAspectLabel(state.aspectLabel());
        windowView.setMinimized(false);
        windowView.setMaximized(state.maximized);
        VirtualWindowContent backend = content;
        if (backend != null) {
            backend.setDensityDpi(state.densityDpi);
            backend.setContentRotation(VirtualWindowState.normalizeRotation(
                    state.contentRotation));
        }
        applyBounds();
        if (layoutSaveCallback != null) {
            layoutSaveCallback.run();
        }
    }

    public boolean isMinimized() {
        return state != null && state.minimized;
    }

    /** The app hosted in this window, or null while it is closed. */
    public LauncherApp currentApp() {
        return app;
    }

    /** Density shown by the title-bar slider: the saved override or the live display. */
    public int currentDensityDpi() {
        if (state != null && state.densityDpi > 0) {
            return state.densityDpi;
        }
        VirtualWindowContent backend = content;
        return backend == null ? 0 : backend.getDensityDpi();
    }

    /** Applies and persists a title-bar DPI value, clamped to 100..600. */
    public void setDensityDpi(int densityDpi) {
        if (state == null) {
            return;
        }
        int clamped = VirtualDisplayDensityPolicy.clampWindowDensityDpi(densityDpi);
        if (state.densityDpi == clamped) {
            return;
        }
        state.densityDpi = clamped;
        VirtualWindowContent backend = content;
        if (backend != null) {
            backend.setDensityDpi(clamped);
        }
        saveState();
        Log.i(TAG, "Floating window density set: package=" + packageName
                + ", dpi=" + clamped);
    }

    /** Brings the window to the front, restoring it first when it is minimized. */
    public void activate() {
        if (windowView == null) {
            return;
        }
        restoreFromMinimizedIfNeeded();
        raise();
    }

    /** Receives a preview bitmap, or null when the hosted surface cannot be captured. */
    public interface PreviewCallback {
        void onPreview(Bitmap bitmap);
    }

    /**
     * Copies the hosted surface into a bitmap for the Alt-Tab switcher. The callback runs
     * on the given handler; a null bitmap means the window is hidden or not ready.
     */
    public void capturePreview(Handler handler, PreviewCallback callback) {
        VirtualWindowContent backend = content;
        SurfaceView surfaceView = findSurfaceView(backend == null ? null : backend.getView());
        if (!windowAttached || surfaceView == null) {
            callback.onPreview(null);
            return;
        }
        SurfaceHolder holder = surfaceView.getHolder();
        if (holder.getSurface() == null || !holder.getSurface().isValid()) {
            callback.onPreview(null);
            return;
        }
        Rect frame = holder.getSurfaceFrame();
        int width = frame.width() > 0 ? frame.width() : surfaceView.getWidth();
        int height = frame.height() > 0 ? frame.height() : surfaceView.getHeight();
        if (width <= 0 || height <= 0) {
            callback.onPreview(null);
            return;
        }
        Bitmap bitmap = null;
        try {
            bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
            final Bitmap target = bitmap;
            PixelCopy.request(surfaceView, target, result -> {
                if (result == PixelCopy.SUCCESS) {
                    Log.d(TAG, "Preview captured for " + packageName + " "
                            + width + "x" + height);
                    callback.onPreview(target);
                } else {
                    Log.d(TAG, "Preview capture failed for " + packageName
                            + " result=" + result);
                    target.recycle();
                    callback.onPreview(null);
                }
            }, handler);
        } catch (RuntimeException | OutOfMemoryError e) {
            Log.w(TAG, "Capture preview failed: " + e.getClass().getSimpleName());
            if (bitmap != null && !bitmap.isRecycled()) {
                bitmap.recycle();
            }
            callback.onPreview(null);
        }
    }

    /**
     * Samples the app content under the handle dots shortly after launch and tints
     * the dots for contrast: white over dark content, black over light content.
     */
    private void scheduleHandleDotSampling(VirtualWindowView view) {
        for (long delay : HANDLE_DOT_SAMPLE_DELAYS_MS) {
            view.postDelayed(() -> sampleHandleDotColor(view), delay);
        }
    }

    private void sampleHandleDotColor(VirtualWindowView view) {
        VirtualWindowContent backend = content;
        if (view != windowView || backend == null || !windowAttached) {
            return;
        }
        SurfaceView surfaceView = findSurfaceView(backend.getView());
        if (surfaceView == null || surfaceView.getWidth() <= 0
                || surfaceView.getHeight() <= 0) {
            return;
        }
        SurfaceHolder holder = surfaceView.getHolder();
        if (holder.getSurface() == null || !holder.getSurface().isValid()) {
            return;
        }
        Rect frame = holder.getSurfaceFrame();
        int surfaceWidth = frame.width() > 0 ? frame.width() : surfaceView.getWidth();
        int surfaceHeight = frame.height() > 0 ? frame.height() : surfaceView.getHeight();
        if (surfaceWidth <= 0 || surfaceHeight <= 0) {
            return;
        }
        int[] surfaceLoc = new int[2];
        surfaceView.getLocationInWindow(surfaceLoc);
        int[] windowLoc = new int[2];
        view.getLocationInWindow(windowLoc);
        float scaleX = surfaceWidth / (float) surfaceView.getWidth();
        float scaleY = surfaceHeight / (float) surfaceView.getHeight();
        int barWidth = Math.max(1,
                Math.round(view.getWidth() * VirtualWindowView.HANDLE_BAR_WIDTH_RATIO));
        int bandHeight = host.dp(HANDLE_DOT_SAMPLE_HEIGHT_DP);
        // The handle bar is centred on the window's top edge; translate that band
        // into the hosted surface's pixel space.
        int left = (view.getWidth() - barWidth) / 2
                - (surfaceLoc[0] - windowLoc[0]);
        int top = host.dp(VirtualWindowView.HANDLE_DOT_TOP_DP)
                - (surfaceLoc[1] - windowLoc[1]);
        Rect src = new Rect(
                Math.round(left * scaleX),
                Math.round(top * scaleY),
                Math.round((left + barWidth) * scaleX),
                Math.round((top + bandHeight) * scaleY));
        src.intersect(0, 0, surfaceWidth, surfaceHeight);
        if (src.isEmpty()) {
            return;
        }
        Handler handler = view.getHandler();
        if (handler == null) {
            return;
        }
        Bitmap target;
        try {
            target = Bitmap.createBitmap(src.width(), src.height(),
                    Bitmap.Config.ARGB_8888);
        } catch (RuntimeException | OutOfMemoryError e) {
            Log.w(TAG, "Handle dot sample bitmap failed: "
                    + e.getClass().getSimpleName());
            return;
        }
        try {
            PixelCopy.request(surfaceView, src, target, result -> {
                if (result == PixelCopy.SUCCESS) {
                    applyHandleDotColor(view, target);
                }
                target.recycle();
            }, handler);
        } catch (RuntimeException e) {
            target.recycle();
            Log.w(TAG, "Handle dot sampling failed: "
                    + e.getClass().getSimpleName());
        }
    }

    private void applyHandleDotColor(VirtualWindowView view, Bitmap bitmap) {
        int width = bitmap.getWidth();
        int height = bitmap.getHeight();
        if (width <= 0 || height <= 0) {
            return;
        }
        int[] pixels = new int[width * height];
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height);
        double sum = 0;
        for (int pixel : pixels) {
            int red = (pixel >> 16) & 0xff;
            int green = (pixel >> 8) & 0xff;
            int blue = pixel & 0xff;
            sum += 0.299 * red + 0.587 * green + 0.114 * blue;
        }
        float luminance = (float) (sum / pixels.length / 255.0);
        view.setHandleDotColor(luminance < HANDLE_DOT_LUMINANCE_THRESHOLD
                ? VirtualWindowView.HANDLE_DOT_COLOR_DARK_BACKDROP
                : VirtualWindowView.HANDLE_DOT_COLOR_LIGHT_BACKDROP);
        Log.d(TAG, "Handle bar tinted, backdrop luminance=" + luminance);
    }

    /** The hosted app surface is nested inside the host frame; find it for previews. */
    private static SurfaceView findSurfaceView(View view) {
        if (view instanceof SurfaceView) {
            return (SurfaceView) view;
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                SurfaceView found = findSurfaceView(group.getChildAt(i));
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    /** Opens the app in the floating window, reusing an existing window for it. */
    public boolean showApp(String packageName) {
        return showApp(packageName, true);
    }

    /**
     * Opens the app in the floating window from a package name (current-user instance).
     *
     * @param restartApp force-stop the app before launching so a running task is replaced;
     *                   pass false when the caller already removed the app's task and the
     *                   process should keep running.
     */
    public boolean showApp(String packageName, boolean restartApp) {
        if (TextUtils.isEmpty(packageName)) {
            return false;
        }
        LauncherAppRepository repository = host.launcherAppRepository();
        LauncherApp target = repository == null ? null : repository.loadLauncherApp(packageName);
        if (target == null) {
            host.onOpenFailed(packageName, "应用未安装");
            return false;
        }
        return showApp(target, restartApp);
    }

    /**
     * Opens an exact launcher instance in the floating window, preserving its Android
     * user so a clone/app-twin entry never opens the primary-user app.
     */
    public boolean showApp(LauncherApp target, boolean restartApp) {
        return showApp(target, restartApp, 0, -1f);
    }

    /**
     * Opens the app in the floating window. When forcedWidthPx is positive the window is
     * centered with that pixel width and a height of forcedHeightRatio of the host area.
     */
    public boolean showApp(LauncherApp target, boolean restartApp,
                           int forcedWidthPx, float forcedHeightRatio) {
        if (target == null || TextUtils.isEmpty(target.packageName)) {
            return false;
        }
        String packageName = target.packageName;
        boolean forceBounds = forcedWidthPx > 0 && forcedHeightRatio > 0f;
        if (windowView != null) {
            if (TextUtils.equals(target.instanceKey(), instanceKey)) {
                raise();
                restoreFromMinimizedIfNeeded();
                if (forceBounds && applyForcedBoundsState(forcedWidthPx, forcedHeightRatio)) {
                    applyBounds();
                    saveState();
                    host.onWindowStateChanged();
                }
                return true;
            }
            closeWindow(true);
        }
        VirtualWindowContent backend = contentFactory.create(host.context(), target, restartApp);
        if (backend == null || !backend.isAvailable()) {
            String reason = backend == null ? "没有可用的内容后端" : backend.getUnavailableReason();
            if (backend != null) {
                backend.release();
            }
            host.onOpenFailed(packageName, reason);
            return false;
        }
        if (host.windowManager() == null) {
            backend.release();
            host.onOpenFailed(packageName, "窗口管理器未就绪");
            return false;
        }

        VirtualWindowView view = new VirtualWindowView(host.context(), viewCallbacks);
        view.setMinimalChrome(layoutMode);
        view.setAppIcon(target.icon);
        view.setAppTitle(TextUtils.isEmpty(target.label) ? packageName : target.label);

        this.windowView = view;
        this.content = backend;
        this.app = target;
        this.packageName = packageName;
        this.instanceKey = target.instanceKey();
        this.state = sessionInitialState != null ? sessionInitialState.copy()
                : layoutWindowState != null ? layoutWindowState.copy()
                : loadState(packageName);
        this.boundsRetryCount = 0;
        if (forceBounds && applyForcedBoundsState(forcedWidthPx, forcedHeightRatio)) {
            view.setAspectLabel(state.aspectLabel());
        }
        if (state.densityDpi > 0) {
            backend.setDensityDpi(state.densityDpi);
        }
        backend.setContentRotation(VirtualWindowState.normalizeRotation(
                state.contentRotation));

        view.setAspectLabel(state.aspectLabel());
        view.setMinimized(false);
        view.setMaximized(state.maximized);
        view.attachContent(backend.getView());
        applyBounds();

        host.onWindowVisibilityChanged(true);
        raise();

        view.post(this::applyContentCornerRadius);
        if (!backend.start(target)) {
            String reason = backend.getUnavailableReason();
            String failedPackage = packageName;
            closeWindow(false);
            host.onOpenFailed(failedPackage, reason);
            return false;
        }
        scheduleHandleDotSampling(view);
        return true;
    }

    private boolean applyForcedBoundsState(int widthPx, float heightRatio) {
        if (state == null) {
            return false;
        }
        int areaW = areaWidth();
        if (areaW <= 0) {
            return false;
        }
        float width = Math.min(1f, Math.max(0.05f, widthPx / (float) areaW));
        float height = Math.min(1f, Math.max(0.05f, heightRatio));
        state.maximized = false;
        state.minimized = false;
        state.aspectIndex = VirtualWindowState.ASPECT_FREE;
        state.setBoundsRatios((1f - width) / 2f, (1f - height) / 2f, width, height);
        return true;
    }

    /** Releases the window and its content backend, persisting geometry when asked. */
    public void closeWindow(boolean persist) {
        closeWindow(persist, false);
    }

    /**
     * @param killApp when true (the title-bar X) the hosted task is removed and the app
     *                is force-stopped instead of just releasing the virtual display.
     */
    public void closeWindow(boolean persist, boolean killApp) {
        if (persist && !hostedLandscapeFullscreen) {
            saveState();
        }
        discardHostedLandscapeFullscreen();
        VirtualWindowView view = windowView;
        VirtualWindowContent backend = content;
        LauncherApp closingApp = app;
        windowView = null;
        content = null;
        windowParams = null;
        app = null;
        packageName = "";
        instanceKey = "";
        state = null;
        clearWindowStateScope();
        if (view != null) {
            boolean wasAttached = windowAttached;
            view.dismissAspectMenu();
            detachWindow(view);
            if (wasAttached) {
                host.onWindowVisibilityChanged(false);
            }
            host.onWindowStateChanged();
        }
        releaseChrome();
        hideCornerArc();
        roundedContentSurface = null;
        roundedContentRadius = -1f;
        if (killApp && backend instanceof VirtualDisplayContent) {
            ((VirtualDisplayContent) backend).closeTaskAndKill(closingApp, null);
        } else if (backend != null) {
            backend.release();
        }
    }

    /**
     * Closes the window and removes its hosted task (without force-stopping the process),
     * then runs {@code onClosed} so the caller can re-host the same app elsewhere.
     */
    public boolean closeWindowForMove(Runnable onClosed) {
        if (windowView == null) {
            if (onClosed != null) {
                onClosed.run();
            }
            return false;
        }
        if (!hostedLandscapeFullscreen) {
            saveState();
        }
        discardHostedLandscapeFullscreen();
        VirtualWindowView view = windowView;
        VirtualWindowContent backend = content;
        LauncherApp movedApp = app;
        windowView = null;
        content = null;
        windowParams = null;
        app = null;
        packageName = "";
        instanceKey = "";
        state = null;
        clearWindowStateScope();
        if (view != null) {
            boolean wasAttached = windowAttached;
            view.dismissAspectMenu();
            detachWindow(view);
            if (wasAttached) {
                host.onWindowVisibilityChanged(false);
            }
            host.onWindowStateChanged();
        }
        releaseChrome();
        hideCornerArc();
        roundedContentSurface = null;
        roundedContentRadius = -1f;
        if (backend instanceof VirtualDisplayContent) {
            ((VirtualDisplayContent) backend).closeTaskAndRelease(movedApp, onClosed);
        } else {
            if (backend != null) {
                backend.release();
            }
            if (onClosed != null) {
                onClosed.run();
            }
        }
        return true;
    }

    /** Full teardown used when the activity is destroyed. */
    public void release() {
        closeWindow(false);
    }

    /**
     * Temporarily detaches the window while a full-screen OneStep page (screenshot
     * editor, screen OCR) is on top: an application overlay would otherwise cover the
     * page. The hosted app and its virtual display stay alive.
     */
    public void hideForHostedPage() {
        VirtualWindowView view = windowView;
        if (view == null || !windowAttached) {
            return;
        }
        detachWindow(view);
        host.onWindowVisibilityChanged(false);
    }

    /**
     * The host display was rotated or resized: re-fit the window to the new area.
     * A maximised window re-maximises, so it keeps filling the new orientation.
     */
    public void onHostAreaChanged() {
        if (windowView == null || state == null || state.minimized) {
            return;
        }
        boundsRetryCount = 0;
        applyBounds();
    }

    /** Re-attaches a window detached by {@link #hideForHostedPage()}. */
    public void showAfterHostedPage() {
        if (windowView == null || windowAttached
                || (state != null && state.minimized)) {
            return;
        }
        applyBounds();
        if (windowAttached) {
            host.onWindowVisibilityChanged(true);
        }
    }

    /** Sends Back into the hosted app; returns false when no window is open. */
    public boolean sendBackToHostedApp() {
        if (content == null) {
            return false;
        }
        content.sendBack();
        return true;
    }

    /**
     * Brings this overlay window above the other floating windows. Same-uid overlay
     * windows are stacked by insertion order, so the view is detached and re-added.
     * This runs when a touch gesture ends, never mid-gesture (re-adding the window
     * would cancel it).
     */
    private void raise() {
        raise(true);
    }

    /** Re-stacks the window above the other layout/editor windows without focus change. */
    public void bringToFront() {
        raise(false);
    }

    private void raise(boolean notifyFocus) {
        if (notifyFocus) {
            host.onWindowFocused();
        }
        if (windowView == null || windowParams == null || !windowAttached
                || host.isTopFloatingWindow()) {
            return;
        }
        WindowManager manager = host.windowManager();
        if (manager == null) {
            return;
        }
        try {
            manager.removeViewImmediate(windowView);
            windowAttached = false;
            manager.addView(windowView, windowParams);
            windowAttached = true;
            raiseChrome(manager);
            host.onWindowRaised();
        } catch (RuntimeException e) {
            Log.w(TAG, "Raise virtual window failed: " + e.getClass().getSimpleName());
            if (!windowAttached) {
                try {
                    manager.addView(windowView, windowParams);
                    windowAttached = true;
                    raiseChrome(manager);
                    host.onWindowRaised();
                } catch (RuntimeException ignored) {
                }
            }
        }
    }

    // -------------------------------------------------------------- windows

    private WindowManager.LayoutParams createWindowParams() {
        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                Math.max(1, areaWidth()), Math.max(1, areaHeight()),
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                        | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.START;
        params.setTitle("OneStep virtual window");
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            params.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            params.setFitInsetsTypes(0);
        }
        return params;
    }

    private void attachWindow(VirtualWindowView view, VirtualWindowBounds bounds) {
        WindowManager manager = host.windowManager();
        WindowManager.LayoutParams params = createWindowParams();
        params.x = host.areaLeft() + bounds.left;
        params.y = host.areaTop() + bounds.top;
        params.width = bounds.width();
        params.height = bounds.height();
        try {
            manager.addView(view, params);
            windowParams = params;
            windowAttached = true;
            return;
        } catch (RuntimeException e) {
            Log.w(TAG, "Virtual window overlay rejected (" + e.getClass().getSimpleName()
                    + "), falling back to an activity sub-window");
        }
        params.type = WindowManager.LayoutParams.TYPE_APPLICATION_ATTACHED_DIALOG;
        params.token = host.windowToken();
        try {
            manager.addView(view, params);
        } catch (RuntimeException e) {
            params.type = WindowManager.LayoutParams.TYPE_APPLICATION_PANEL;
            manager.addView(view, params);
        }
        windowParams = params;
        windowAttached = true;
    }

    private void detachWindow(VirtualWindowView view) {
        if (!windowAttached) {
            return;
        }
        windowAttached = false;
        detachChrome();
        try {
            host.windowManager().removeView(view);
        } catch (RuntimeException e) {
            Log.w(TAG, "Remove virtual window failed: " + e.getClass().getSimpleName());
        }
    }

    // ---------------------------------------------------------------- chrome

    /**
     * Positions the chrome overlay above the window's app area: a small handle window
     * while the toolbar is hidden, the full window width once it is shown.
     */
    private void applyChromeBounds(VirtualWindowBounds bounds) {
        VirtualWindowView view = windowView;
        VirtualWindowState current = state;
        if (view == null || current == null || current.minimized) {
            detachChrome();
            return;
        }
        WindowManager manager = host.windowManager();
        if (manager == null) {
            return;
        }
        if (bounds == null) {
            bounds = currentBounds();
        }
        boolean toolbar = view.isToolbarVisible();
        int handleWidth = Math.max(1,
                Math.round(bounds.width() * VirtualWindowView.HANDLE_BAR_WIDTH_RATIO));
        int width = toolbar ? bounds.width() : handleWidth;
        int height = host.dp(VirtualWindowView.HANDLE_TOP_DP
                + VirtualWindowView.HANDLE_HEIGHT_DP);
        if (toolbar) {
            // Narrow windows wrap the toolbar onto extra rows; the chrome window has
            // to grow with it so every button stays visible.
            int barWidth = Math.max(0, width - 2 * host.dp(8));
            height += host.dp(VirtualWindowView.TOOLBAR_GAP_DP)
                    + view.toolbarHeightPx(barWidth);
        }
        int x = (toolbar ? bounds.left : bounds.left + (bounds.width() - handleWidth) / 2)
                + host.areaLeft();
        int y = bounds.top + host.areaTop();
        applyHandleWidth(view, handleWidth);
        if (chromeView == null) {
            chromeView = buildChromeView(view, handleWidth);
            chromeParams = createChromeParams(width, height);
            chromeParams.x = x;
            chromeParams.y = y;
            try {
                manager.addView(chromeView, chromeParams);
                chromeAttached = true;
            } catch (RuntimeException e) {
                Log.w(TAG, "Chrome overlay rejected: " + e.getClass().getSimpleName());
                releaseChrome();
            }
            return;
        }
        WindowManager.LayoutParams params = chromeParams;
        if (params == null) {
            return;
        }
        if (params.x == x && params.y == y && params.width == width
                && params.height == height && chromeAttached) {
            return;
        }
        params.x = x;
        params.y = y;
        params.width = width;
        params.height = height;
        try {
            if (chromeAttached) {
                manager.updateViewLayout(chromeView, params);
            } else {
                manager.addView(chromeView, params);
                chromeAttached = true;
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "Update chrome overlay failed: " + e.getClass().getSimpleName());
        }
    }

    /** Keeps the handle bar at 3/5 of the window width while the window resizes. */
    private void applyHandleWidth(VirtualWindowView view, int handleWidth) {
        View handle = view.getHandleBar();
        ViewGroup.LayoutParams lp = handle.getLayoutParams();
        if (lp == null || lp.width == handleWidth) {
            return;
        }
        lp.width = handleWidth;
        handle.requestLayout();
        scheduleHandleDotResample(view);
    }

    /** Debounces one backdrop sample per resize burst so the bar keeps contrast. */
    private void scheduleHandleDotResample(VirtualWindowView view) {
        if (handleSamplePending) {
            return;
        }
        handleSamplePending = true;
        view.postDelayed(() -> {
            handleSamplePending = false;
            sampleHandleDotColor(view);
        }, HANDLE_DOT_RESAMPLE_DELAY_MS);
    }

    private FrameLayout buildChromeView(VirtualWindowView view, int handleWidth) {
        FrameLayout chrome = new FrameLayout(host.context()) {
            @Override
            public boolean dispatchHoverEvent(MotionEvent event) {
                // Watching hover here sees the whole chrome window (handle + toolbar),
                // including the parts covered by the clickable bar buttons.
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_HOVER_ENTER:
                    case MotionEvent.ACTION_HOVER_MOVE:
                        view.onChromeHoverChanged(true);
                        break;
                    case MotionEvent.ACTION_HOVER_EXIT:
                        view.onChromeHoverChanged(false);
                        break;
                    default:
                        break;
                }
                return super.dispatchHoverEvent(event);
            }
        };
        View handle = view.getHandleBar();
        detachFromParent(handle);
        FrameLayout.LayoutParams handleLp = new FrameLayout.LayoutParams(
                handleWidth,
                host.dp(VirtualWindowView.HANDLE_HEIGHT_DP),
                Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        handleLp.topMargin = host.dp(VirtualWindowView.HANDLE_TOP_DP);
        chrome.addView(handle, handleLp);
        View toolbar = view.getTitleBar();
        detachFromParent(toolbar);
        FrameLayout.LayoutParams barLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT, Gravity.TOP);
        barLp.topMargin = host.dp(VirtualWindowView.HANDLE_TOP_DP
                + VirtualWindowView.HANDLE_HEIGHT_DP + VirtualWindowView.TOOLBAR_GAP_DP);
        barLp.leftMargin = host.dp(8);
        barLp.rightMargin = host.dp(8);
        chrome.addView(toolbar, barLp);
        return chrome;
    }

    private static void detachFromParent(View child) {
        ViewParent parent = child.getParent();
        if (parent instanceof ViewGroup) {
            ((ViewGroup) parent).removeView(child);
        }
    }

    private void detachChrome() {
        VirtualWindowView view = windowView;
        if (view != null) {
            view.resetChromeHover();
        }
        WindowManager manager = host.windowManager();
        if (chromeView != null && chromeAttached && manager != null) {
            try {
                manager.removeView(chromeView);
            } catch (RuntimeException e) {
                Log.w(TAG, "Remove chrome overlay failed: " + e.getClass().getSimpleName());
            }
        }
        chromeAttached = false;
    }

    /** Re-adds the chrome above the just-raised main window. */
    private void raiseChrome(WindowManager manager) {
        if (chromeView == null || chromeParams == null || !chromeAttached) {
            return;
        }
        try {
            manager.removeViewImmediate(chromeView);
            manager.addView(chromeView, chromeParams);
        } catch (RuntimeException e) {
            Log.w(TAG, "Raise chrome overlay failed: " + e.getClass().getSimpleName());
        }
    }

    private void releaseChrome() {
        detachChrome();
        chromeView = null;
        chromeParams = null;
    }

    /**
     * Rounds the hosted app surface itself: the SurfaceView is composited as its own
     * layer, so the window's rounded background cannot clip it. Uses the hidden
     * {@code SurfaceControl.Transaction#setCornerRadius} the window manager uses.
     */
    private void applyContentCornerRadius() {
        VirtualWindowContent backend = content;
        VirtualWindowState current = state;
        if (backend == null || current == null) {
            return;
        }
        SurfaceView surfaceView = findSurfaceView(backend.getView());
        if (surfaceView == null) {
            return;
        }
        // The visible app buffer is the SurfaceView's BLAST layer; rounding any parent
        // layer does not clip it. Reach that layer directly.
        SurfaceControl surfaceControl = blastSurfaceControl(surfaceView);
        if (surfaceControl == null) {
            surfaceControl = surfaceView.getSurfaceControl();
        }
        if (surfaceControl == null || !surfaceControl.isValid()) {
            return;
        }
        float radius = current.maximized || layoutMode ? 0f
                : host.dp(VirtualWindowView.CARD_RADIUS_DP);
        if (surfaceControl == roundedContentSurface && radius == roundedContentRadius) {
            return;
        }
        try {
            Class<?> transactionClass = Class.forName("android.view.SurfaceControl$Transaction");
            Object transaction = transactionClass.getConstructor().newInstance();
            transactionClass.getMethod("setCornerRadius", SurfaceControl.class, float.class)
                    .invoke(transaction, surfaceControl, radius);
            // The SurfaceView's opaque black background layer fills the wedge the rounded
            // corners cut away; turn it into a 90%-transparent white veil.
            setSurfaceBackgroundBaseColor(surfaceView);
            SurfaceControl background = surfaceBackgroundControl(surfaceView);
            if (background != null) {
                transactionClass.getMethod("setColor", SurfaceControl.class, float[].class)
                        .invoke(transaction, background, new float[]{1f, 1f, 1f});
                transactionClass.getMethod("setAlpha", SurfaceControl.class, float.class)
                        .invoke(transaction, background, SURFACE_CORNER_VEIL_ALPHA);
            }
            transactionClass.getMethod("apply").invoke(transaction);
            if (transaction instanceof AutoCloseable) {
                ((AutoCloseable) transaction).close();
            }
            roundedContentSurface = surfaceControl;
            roundedContentRadius = radius;
            Log.i(TAG, "Floating window corner radius applied: " + radius);
        } catch (Exception e) {
            Log.w(TAG, "Rounded content corners unavailable: "
                    + e.getClass().getSimpleName());
        }
    }

    /** Makes the SurfaceView's own background colour updates use white, not black. */
    private static void setSurfaceBackgroundBaseColor(SurfaceView surfaceView) {
        try {
            java.lang.reflect.Field field = SurfaceView.class.getDeclaredField(
                    "mBackgroundColor");
            field.setAccessible(true);
            field.setInt(surfaceView, 0xffffffff);
        } catch (Exception e) {
            Log.w(TAG, "Surface background colour unavailable: "
                    + e.getClass().getSimpleName());
        }
    }

    /** The surface layer SurfaceView draws behind its buffer (black by default). */
    private static SurfaceControl surfaceBackgroundControl(SurfaceView surfaceView) {
        try {
            java.lang.reflect.Field field = SurfaceView.class.getDeclaredField(
                    "mBackgroundControl");
            field.setAccessible(true);
            Object value = field.get(surfaceView);
            if (value instanceof SurfaceControl && ((SurfaceControl) value).isValid()) {
                return (SurfaceControl) value;
            }
        } catch (Exception e) {
            Log.w(TAG, "Surface background control unavailable: "
                    + e.getClass().getSimpleName());
        }
        return null;
    }

    /** The BLAST buffer layer of a SurfaceView, where the hosted app pixels live. */
    private static SurfaceControl blastSurfaceControl(SurfaceView surfaceView) {
        try {
            java.lang.reflect.Field field = SurfaceView.class.getDeclaredField(
                    "mBlastSurfaceControl");
            field.setAccessible(true);
            Object value = field.get(surfaceView);
            if (value instanceof SurfaceControl && ((SurfaceControl) value).isValid()) {
                return (SurfaceControl) value;
            }
        } catch (Exception e) {
            Log.w(TAG, "BLAST surface unavailable: " + e.getClass().getSimpleName());
        }
        return null;
    }

    // -------------------------------------------------------- resize corner arc

    /** Shows the arc around the corner the user just pressed. */
    private void showCornerArc(int handle) {
        cornerArcHandle = handle;
        updateCornerArc(currentBounds());
    }

    private void updateCornerArc(VirtualWindowBounds bounds) {
        VirtualWindowView view = windowView;
        VirtualWindowState current = state;
        if (cornerArcHandle < 0 || view == null || current == null || current.minimized) {
            hideCornerArc();
            return;
        }
        WindowManager manager = host.windowManager();
        if (manager == null) {
            return;
        }
        float windowRadius = current.maximized ? 0f
                : host.dp(VirtualWindowView.CARD_RADIUS_DP);
        float arcRadius = windowRadius + host.dp(RESIZE_ARC_GAP_DP);
        float stroke = host.dp(RESIZE_ARC_STROKE_DP);
        int pad = Math.max(1, host.dp(RESIZE_ARC_PAD_DP));
        float size = arcRadius + stroke + pad * 2f;
        float halfStroke = stroke / 2f;
        float cx;
        float cy;
        boolean leftCorner = cornerArcHandle == VirtualWindowGeometryPolicy.HANDLE_TOP_LEFT
                || cornerArcHandle == VirtualWindowGeometryPolicy.HANDLE_BOTTOM_LEFT;
        boolean topCorner = cornerArcHandle == VirtualWindowGeometryPolicy.HANDLE_TOP_LEFT
                || cornerArcHandle == VirtualWindowGeometryPolicy.HANDLE_TOP_RIGHT;
        cx = leftCorner ? bounds.left + windowRadius : bounds.right - windowRadius;
        cy = topCorner ? bounds.top + windowRadius : bounds.bottom - windowRadius;
        float localX = leftCorner ? size - pad - halfStroke : pad + halfStroke;
        float localY = topCorner ? size - pad - halfStroke : pad + halfStroke;
        int x = Math.round(cx - localX) + host.areaLeft();
        int y = Math.round(cy - localY) + host.areaTop();
        int dimension = Math.round(size);
        if (cornerArcView == null) {
            cornerArcView = new VirtualWindowCornerArcView(host.context());
            cornerArcView.setPadding(pad, pad, pad, pad);
            cornerArcParams = createCornerArcParams(dimension);
            cornerArcParams.x = x;
            cornerArcParams.y = y;
            try {
                manager.addView(cornerArcView, cornerArcParams);
                cornerArcAttached = true;
            } catch (RuntimeException e) {
                Log.w(TAG, "Resize arc rejected: " + e.getClass().getSimpleName());
                hideCornerArc();
                return;
            }
        } else {
            WindowManager.LayoutParams params = cornerArcParams;
            if (params != null && (params.x != x || params.y != y
                    || params.width != dimension || params.height != dimension)) {
                params.x = x;
                params.y = y;
                params.width = dimension;
                params.height = dimension;
                try {
                    if (cornerArcAttached) {
                        manager.updateViewLayout(cornerArcView, params);
                    } else {
                        manager.addView(cornerArcView, params);
                        cornerArcAttached = true;
                    }
                } catch (RuntimeException e) {
                    Log.w(TAG, "Update resize arc failed: " + e.getClass().getSimpleName());
                }
            }
        }
        cornerArcView.update(cornerArcHandle, arcRadius, stroke);
    }

    private void hideCornerArc() {
        cornerArcHandle = -1;
        WindowManager manager = host.windowManager();
        if (cornerArcView != null && cornerArcAttached && manager != null) {
            try {
                manager.removeView(cornerArcView);
            } catch (RuntimeException e) {
                Log.w(TAG, "Remove resize arc failed: " + e.getClass().getSimpleName());
            }
        }
        cornerArcAttached = false;
        cornerArcView = null;
        cornerArcParams = null;
    }

    private WindowManager.LayoutParams createCornerArcParams(int dimension) {
        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                Math.max(1, dimension), Math.max(1, dimension),
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                        | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.START;
        params.setTitle("OneStep resize arc");
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            params.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            params.setFitInsetsTypes(0);
        }
        return params;
    }

    private WindowManager.LayoutParams createChromeParams(int width, int height) {
        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                Math.max(1, width), Math.max(1, height),
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                        | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.START;
        params.setTitle("OneStep window chrome");
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            params.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            params.setFitInsetsTypes(0);
        }
        return params;
    }

    // ------------------------------------------------------------- geometry

    private int areaWidth() {
        return host.areaWidth();
    }

    private int areaHeight() {
        return host.areaHeight();
    }

    /** True while the window orientation is landscape (or not yet known). */
    private boolean isLandscapeWindow() {
        return state == null || state.landscape;
    }

    private int minWidthPx() {
        // Short side 400, long side 711: a landscape window is held by its height,
        // a portrait one by its width.
        return isLandscapeWindow()
                ? OneStepSettings.VIRTUAL_WINDOW_MIN_LONG_SIDE_PX
                : OneStepSettings.VIRTUAL_WINDOW_MIN_SIDE_PX;
    }

    private int minHeightPx() {
        return isLandscapeWindow()
                ? OneStepSettings.VIRTUAL_WINDOW_MIN_SIDE_PX
                : OneStepSettings.VIRTUAL_WINDOW_MIN_LONG_SIDE_PX;
    }

    private int chipSizePx() {
        return host.dp(OneStepSettings.VIRTUAL_WINDOW_CHIP_SIZE_DP);
    }

    private VirtualWindowBounds currentBounds() {
        return computeBounds(areaWidth(), areaHeight());
    }

    private VirtualWindowBounds computeBounds(int areaW, int areaH) {
        if (areaW <= 0 || areaH <= 0 || state == null) {
            return new VirtualWindowBounds(0, 0, 1, 1);
        }
        if (state.minimized) {
            // No inset: the bare icon must sit flush against the screen edge.
            return VirtualWindowGeometryPolicy.minimizedUnitBounds(state.dockedEdge,
                    state.dockedXRatio, Math.round(state.dockedYRatio * areaH),
                    chipSizePx(), chipSizePx(), areaW, areaH, 0);
        }
        if (state.maximized) {
            // Maximised keeps the locked aspect: the window grows until at least one pair
            // of edges is flush with the screen and centres itself in the leftover space.
            float maximizeAspect = layoutMode ? 0f
                    : VirtualWindowGeometryPolicy.aspectRatio(
                            state.aspectIndex, state.landscape);
            return VirtualWindowGeometryPolicy.maximize(areaW, areaH, 0,
                    maximizeAspect);
        }
        int left = Math.round(state.xRatio * areaW);
        int top = Math.round(state.yRatio * areaH);
        int width = Math.round(state.widthRatio * areaW);
        int height = Math.round(state.heightRatio * areaH);
        // Minimum sizes are enforced when the user resizes or types a size; a saved
        // rectangle (and an orientation swap) is rendered exactly as it is.
        return VirtualWindowGeometryPolicy.clampToArea(
                new VirtualWindowBounds(left, top, left + width, top + height),
                areaW, areaH, 1, 1);
    }

    private void writeRatios(VirtualWindowBounds bounds, int areaW, int areaH) {
        if (areaW <= 0 || areaH <= 0) {
            return;
        }
        state.setBoundsRatios(bounds.left / (float) areaW, bounds.top / (float) areaH,
                bounds.width() / (float) areaW, bounds.height() / (float) areaH);
    }

    private void applyBounds() {
        applyBounds(true);
    }

    /**
     * @param notifyContent when false the window frame moves but the content backend is not
     *                      notified; the caller reports the final frame when the gesture
     *                      ends, so the virtual display is rebuilt once instead of per move.
     */
    private void applyBounds(boolean notifyContent) {
        VirtualWindowView view = windowView;
        if (view == null || state == null || state.minimized) {
            return;
        }
        int areaW = areaWidth();
        int areaH = areaHeight();
        if (areaW <= 0 || areaH <= 0) {
            if (boundsRetryCount++ > 30) {
                return;
            }
            view.postDelayed(() -> {
                if (windowView == view) {
                    applyBounds();
                }
            }, REAPPLY_RETRY_DELAY_MS);
            return;
        }
        boundsRetryCount = 0;
        VirtualWindowBounds bounds = computeBounds(areaW, areaH);
        if (!windowAttached) {
            attachWindow(view, bounds);
        } else {
            WindowManager.LayoutParams params = windowParams;
            int targetX = host.areaLeft() + bounds.left;
            int targetY = host.areaTop() + bounds.top;
            if (params != null && (params.x != targetX || params.y != targetY
                    || params.width != bounds.width()
                    || params.height != bounds.height())) {
                params.x = targetX;
                params.y = targetY;
                params.width = bounds.width();
                params.height = bounds.height();
                try {
                    host.windowManager().updateViewLayout(view, params);
                } catch (RuntimeException e) {
                    Log.w(TAG, "Update virtual window failed: " + e.getClass().getSimpleName());
                }
            }
        }
        applyChromeBounds(bounds);
        updateCornerArc(bounds);
        applyContentCornerRadius();
        if (!notifyContent) {
            return;
        }
        VirtualWindowContent backend = content;
        view.post(() -> {
            if (windowView == view && content == backend && backend != null) {
                backend.onBoundsChanged();
            }
        });
    }

    private void beginContentBoundsChange() {
        VirtualWindowContent backend = content;
        if (backend != null) {
            backend.onBoundsChangeStarted();
        }
    }

    private void finishContentBoundsChange() {
        VirtualWindowContent backend = content;
        VirtualWindowView view = windowView;
        if (backend == null) {
            return;
        }
        if (view == null) {
            backend.onBoundsChangeFinished();
            return;
        }
        view.post(() -> {
            if (windowView == view && content == backend) {
                backend.onBoundsChangeFinished();
            }
        });
    }

    private void restoreFromMinimizedIfNeeded() {
        if (state != null && state.minimized) {
            restoreFromMinimized();
        }
    }

    /** Restores a minimised window from the dock to its previous geometry. */
    public void restoreFromMinimized() {
        if (state == null || windowView == null || !state.minimized) {
            return;
        }
        boolean wasAttached = windowAttached;
        state.minimized = false;
        if (state.restoreMaximized) {
            state.maximized = true;
        } else {
            state.maximized = false;
            if (state.restoreWidthRatio > 0.05f && state.restoreHeightRatio > 0.05f) {
                state.setBoundsRatios(state.restoreXRatio, state.restoreYRatio,
                        state.restoreWidthRatio, state.restoreHeightRatio);
            }
        }
        windowView.setMinimized(false);
        windowView.setMaximized(state.maximized);
        applyBounds();
        if (!wasAttached && windowAttached) {
            host.onWindowVisibilityChanged(true);
        }
        saveState();
        host.onWindowStateChanged();
    }

    private VirtualWindowState loadState(String packageName) {
        VirtualWindowState loaded = host.loadWindowState(packageName);
        return prepareLoadedState(loaded, areaWidth(), areaHeight(),
                host.floatingWindowIndex());
    }

    /**
     * Fills a raw persisted state for this display: defaults for new windows, cascade
     * position, and minimised windows reopened restored. Static so the 高效布局 editor
     * can rebuild a configuration for another resolution from the same rules.
     */
    public static VirtualWindowState prepareLoadedState(VirtualWindowState rawState,
                                                        int areaW, int areaH, int index) {
        VirtualWindowState loaded = rawState == null ? null : rawState.copy();
        if (loaded == null) {
            loaded = new VirtualWindowState();
            // New windows open locked to 16:9 in portrait, 625 wide: 625 x 1111.
            loaded.landscape = false;
            loaded.aspectIndex = VirtualWindowState.ASPECT_16_9;
            if (areaW > 0 && areaH > 0) {
                int width = OneStepSettings.VIRTUAL_WINDOW_DEFAULT_WIDTH_PX;
                int height = Math.max(1, Math.round(width * 16f / 9f));
                loaded.widthRatio = Math.min(1f, width / (float) areaW);
                loaded.heightRatio = Math.min(1f, height / (float) areaH);
            } else {
                loaded.widthRatio = OneStepSettings.VIRTUAL_WINDOW_DEFAULT_WIDTH_RATIO;
                loaded.heightRatio = OneStepSettings.VIRTUAL_WINDOW_DEFAULT_HEIGHT_RATIO;
            }
            // Cascade by window index so several windows opened one after another stay
            // individually reachable instead of landing on the exact same rect.
            float shift = CASCADE_OFFSET_RATIO * Math.max(0, index);
            loaded.xRatio = Math.min(
                    OneStepSettings.VIRTUAL_WINDOW_DEFAULT_X_RATIO + shift,
                    1f - loaded.widthRatio);
            loaded.yRatio = Math.min(
                    OneStepSettings.VIRTUAL_WINDOW_DEFAULT_Y_RATIO + shift,
                    1f - loaded.heightRatio);
            return loaded;
        }
        if (loaded.minimized) {
            // Reopen restored rather than as a chip; the restore geometry is kept.
            loaded.minimized = false;
            if (loaded.restoreWidthRatio > 0.05f && loaded.restoreHeightRatio > 0.05f) {
                loaded.setBoundsRatios(loaded.restoreXRatio, loaded.restoreYRatio,
                        loaded.restoreWidthRatio, loaded.restoreHeightRatio);
                loaded.maximized = loaded.restoreMaximized;
            }
        }
        if (loaded.widthRatio <= 0.05f || loaded.heightRatio <= 0.05f) {
            loaded.widthRatio = OneStepSettings.VIRTUAL_WINDOW_DEFAULT_WIDTH_RATIO;
            loaded.heightRatio = OneStepSettings.VIRTUAL_WINDOW_DEFAULT_HEIGHT_RATIO;
        }
        // A free window follows its actual shape, so the side minimums (and the
        // orientation toggle) match what is on screen.
        if (loaded.aspectIndex == VirtualWindowState.ASPECT_FREE && areaW > 0 && areaH > 0) {
            loaded.landscape = Math.round(loaded.widthRatio * areaW)
                    >= Math.round(loaded.heightRatio * areaH);
        }
        return loaded;
    }

    private void saveState() {
        if (hostedLandscapeFullscreen) {
            // Keep the transient fullscreen shape out of the persisted window layout.
            return;
        }
        if (state == null || TextUtils.isEmpty(packageName)) {
            return;
        }
        if (sessionSaveSink != null) {
            sessionSaveSink.accept(state.copy());
            if (layoutSaveCallback != null) {
                layoutSaveCallback.run();
            }
            return;
        }
        host.saveWindowState(packageName, state);
        if (layoutSaveCallback != null) {
            layoutSaveCallback.run();
        }
    }

    // ------------------------------------------------------------ callbacks

    private final VirtualWindowView.Callbacks viewCallbacks =
            new VirtualWindowView.Callbacks() {
                @Override
                public void onWindowTouched() {
                    host.onWindowFocused();
                }

                @Override
                public void onWindowTouchFinished() {
                    raise();
                }

                @Override
                public void onDragBy(float dx, float dy) {
                    if (state == null || state.maximized) {
                        return;
                    }
                    int areaW = areaWidth();
                    int areaH = areaHeight();
                    if (areaW <= 0 || areaH <= 0) {
                        return;
                    }
                    VirtualWindowBounds moved = VirtualWindowGeometryPolicy.constrainPosition(
                            currentBounds().offsetBy(Math.round(dx), Math.round(dy)),
                            areaW, areaH);
                    writeRatios(moved, areaW, areaH);
                    beginContentBoundsChange();
                    applyBounds(false);
                }

                @Override
                public void onDragEnd() {
                    applyBounds(false);
                    finishContentBoundsChange();
                    saveState();
                }

                @Override
                public void onResizeBy(int handle, float dx, float dy) {
                    if (state == null) {
                        return;
                    }
                    int areaW = areaWidth();
                    int areaH = areaHeight();
                    if (areaW <= 0 || areaH <= 0) {
                        return;
                    }
                    float aspect = layoutMode ? 0f
                            : VirtualWindowGeometryPolicy.aspectRatio(
                                    state.aspectIndex, state.landscape);
                    int minWidth = layoutMode ? 1 : minWidthPx();
                    int minHeight = layoutMode ? 1 : minHeightPx();
                    VirtualWindowBounds resized = VirtualWindowGeometryPolicy.resizeBy(
                            handle, currentBounds(), Math.round(dx), Math.round(dy), aspect,
                            areaW, areaH, minWidth, minHeight);
                    state.maximized = false;
                    windowView.setMaximized(false);
                    writeRatios(resized, areaW, areaH);
                    beginContentBoundsChange();
                    applyBounds(false);
                }

                @Override
                public void onResizeStarted(int handle) {
                    showCornerArc(handle);
                }

                @Override
                public void onResizeEnd() {
                    applyBounds(false);
                    finishContentBoundsChange();
                    saveState();
                    hideCornerArc();
                }

                @Override
                public void onMinimizeClicked() {
                    minimize();
                }

                @Override
                public void onMaximizeClicked() {
                    toggleMaximize();
                }

                @Override
                public void onCloseClicked() {
                    // X closes the app for good: remove its task and force-stop it.
                    closeWindow(true, true);
                }

                @Override
                public void onAspectSelected(int aspectIndex) {
                    applyAspectSelection(aspectIndex, true);
                }

                @Override
                public void onOrientationToggled() {
                    if (state == null) {
                        return;
                    }
                    state.landscape = !state.landscape;
                    if (windowView != null) {
                        windowView.setAspectLabel(state.aspectLabel());
                    }
                    if (state.maximized) {
                        // A maximised window stays maximised while rotating: only the
                        // full-screen fit for the new orientation is recomputed.
                        applyBounds();
                        saveState();
                        return;
                    }
                    // Every rotation swaps width and height around the window centre,
                    // free aspect included; an oversized result is scaled down evenly.
                    int areaW = areaWidth();
                    int areaH = areaHeight();
                    if (areaW > 0 && areaH > 0) {
                        VirtualWindowBounds rotated = VirtualWindowGeometryPolicy.rotate(
                                currentBounds(), areaW, areaH);
                        writeRatios(rotated, areaW, areaH);
                        applyBounds();
                    }
                    saveState();
                }

                @Override
                public void onContentRotateClicked() {
                    if (state == null) {
                        return;
                    }
                    state.contentRotation = (VirtualWindowState.normalizeRotation(
                            state.contentRotation) + 1) & 3;
                    VirtualWindowContent backend = content;
                    if (backend != null) {
                        backend.setContentRotation(state.contentRotation);
                    }
                    saveState();
                    host.onWindowStateChanged();
                }

                @Override
                public void onRestartClicked() {
                    VirtualWindowContent backend = content;
                    if (backend != null && backend.restart()) {
                        scheduleHandleDotSampling(windowView);
                    }
                }

                @Override
                public void onMoveToSlotClicked() {
                    if (app != null) {
                        host.onMoveToSideSlot(app);
                    }
                }

                @Override
                public void onDensitySelected(int densityDpi) {
                    setDensityDpi(densityDpi);
                }

                @Override
                public int currentDensityDpi() {
                    return VirtualWindowController.this.currentDensityDpi();
                }

                @Override
                public int windowWidthPx() {
                    if (state == null) {
                        return 0;
                    }
                    if (layoutMode && layoutDesignAreaWidth > 0) {
                        return Math.max(1,
                                Math.round(state.widthRatio * layoutDesignAreaWidth));
                    }
                    return currentBounds().width();
                }

                @Override
                public int windowHeightPx() {
                    if (state == null) {
                        return 0;
                    }
                    if (layoutMode && layoutDesignAreaHeight > 0) {
                        return Math.max(1,
                                Math.round(state.heightRatio * layoutDesignAreaHeight));
                    }
                    return currentBounds().height();
                }

                @Override
                public int windowMinWidthPx() {
                    return layoutMode ? 1 : minWidthPx();
                }

                @Override
                public int windowMinHeightPx() {
                    return layoutMode ? 1 : minHeightPx();
                }

                @Override
                public int windowMaxWidthPx() {
                    if (layoutMode && layoutDesignAreaWidth > 0) {
                        return layoutDesignAreaWidth;
                    }
                    return areaWidth();
                }

                @Override
                public int windowMaxHeightPx() {
                    if (layoutMode && layoutDesignAreaHeight > 0) {
                        return layoutDesignAreaHeight;
                    }
                    return areaHeight();
                }

                @Override
                public float lockedAspectRatio() {
                    return state == null ? 0f : VirtualWindowGeometryPolicy.aspectRatio(
                            state.aspectIndex, state.landscape);
                }

                @Override
                public void onSizeSelected(int widthPx, int heightPx) {
                    applyCustomSize(widthPx, heightPx);
                }

                @Override
                public void onToolbarToggled(boolean visible) {
                    VirtualWindowView view = windowView;
                    if (view != null) {
                        view.post(() -> applyChromeBounds(null));
                    }
                }
            };

    /**
     * Minimises the window: its own overlay is detached and the shared
     * {@link MinimizedWindowDock} shows the app icon on the screen edge instead.
     */
    public void minimize() {
        if (state == null || windowView == null || state.minimized) {
            return;
        }
        if (hostedLandscapeFullscreen) {
            exitHostedLandscapeFullscreen();
            host.onHostedLandscapeFullscreenEnded();
        }
        int areaW = areaWidth();
        int areaH = areaHeight();
        if (areaW > 0 && areaH > 0) {
            VirtualWindowBounds current = currentBounds();
            if (!state.maximized) {
                writeRatios(current, areaW, areaH);
            }
            state.captureRestore(state);
        }
        state.minimized = true;
        VirtualWindowView view = windowView;
        view.setMinimized(true);
        boolean wasAttached = windowAttached;
        detachWindow(view);
        if (wasAttached) {
            host.onWindowVisibilityChanged(false);
        }
        saveState();
        host.onWindowStateChanged();
    }

    /**
     * Rotates this floating window to landscape because its hosted app asked for a
     * landscape orientation (an in-app fullscreen / rotate button). Only the window and
     * its virtual display change shape; the host screen stays as it is. The window state
     * before rotating is restored when the app exits fullscreen.
     */
    public boolean enterHostedLandscapeFullscreen() {
        if (state == null || windowView == null || state.minimized) {
            return false;
        }
        if (hostedLandscapeFullscreen) {
            return true;
        }
        hostedLandscapeRestoreState = state.copy();
        hostedLandscapeFullscreen = true;
        if (state.landscape) {
            return true;
        }
        if (state.maximized && state.aspectIndex == VirtualWindowState.ASPECT_FREE) {
            // A free-aspect maximised window fills the whole portrait area; drop the
            // maximise temporarily so the rotation below turns it into landscape.
            state.maximized = false;
            windowView.setMaximized(false);
        }
        state.landscape = true;
        windowView.setAspectLabel(state.aspectLabel());
        if (!state.maximized) {
            int areaW = areaWidth();
            int areaH = areaHeight();
            if (areaW > 0 && areaH > 0) {
                VirtualWindowBounds rotated = VirtualWindowGeometryPolicy.rotate(
                        currentBounds(), areaW, areaH);
                writeRatios(rotated, areaW, areaH);
            }
        }
        applyBounds();
        return true;
    }

    /** Leaves app-driven landscape rotation and restores the previous window shape. */
    public boolean exitHostedLandscapeFullscreen() {
        if (!hostedLandscapeFullscreen) {
            return false;
        }
        hostedLandscapeFullscreen = false;
        VirtualWindowState restore = hostedLandscapeRestoreState;
        hostedLandscapeRestoreState = null;
        if (state == null || windowView == null || restore == null) {
            return true;
        }
        state.copyFrom(restore);
        windowView.setAspectLabel(state.aspectLabel());
        windowView.setMaximized(state.maximized);
        applyBounds();
        host.onWindowStateChanged();
        return true;
    }

    public boolean isHostedLandscapeFullscreen() {
        return hostedLandscapeFullscreen;
    }

    /** Drops transient fullscreen state when the window closes or is rebuilt. */
    private void discardHostedLandscapeFullscreen() {
        if (!hostedLandscapeFullscreen) {
            return;
        }
        hostedLandscapeFullscreen = false;
        hostedLandscapeRestoreState = null;
        host.onHostedLandscapeFullscreenEnded();
    }

    private void toggleMaximize() {
        if (state == null || windowView == null) {
            return;
        }
        if (state.minimized) {
            restoreFromMinimized();
            return;
        }
        int areaW = areaWidth();
        int areaH = areaHeight();
        if (state.maximized) {
            state.maximized = false;
        } else {
            if (areaW > 0 && areaH > 0) {
                writeRatios(currentBounds(), areaW, areaH);
            }
            state.maximized = true;
        }
        windowView.setMaximized(state.maximized);
        applyBounds();
        saveState();
    }

    /**
     * Applies a size typed into the aspect menu's width/height fields. The size was
     * already clamped and aspect-matched by the view; the top-left corner is kept so
     * the toolbar (and its open popup) stays put, shifting only when it would leave
     * the screen. A maximised window is restored before taking the custom size.
     */
    private void applyCustomSize(int widthPx, int heightPx) {
        if (state == null || windowView == null) {
            return;
        }
        int areaW = areaWidth();
        int areaH = areaHeight();
        if (areaW <= 0 || areaH <= 0) {
            return;
        }
        if (layoutMode && layoutDesignAreaWidth > 0 && layoutDesignAreaHeight > 0) {
            int designAreaW = layoutDesignAreaWidth;
            int designAreaH = layoutDesignAreaHeight;
            int designW = Math.max(1, Math.min(designAreaW, widthPx));
            int designH = Math.max(1, Math.min(designAreaH, heightPx));
            int designLeft = Math.round(state.xRatio * designAreaW);
            int designTop = Math.round(state.yRatio * designAreaH);
            VirtualWindowBounds designBounds = VirtualWindowGeometryPolicy.clampToArea(
                    new VirtualWindowBounds(designLeft, designTop,
                            designLeft + designW, designTop + designH),
                    designAreaW, designAreaH, 1, 1);
            state.maximized = false;
            windowView.setMaximized(false);
            state.setBoundsRatios(
                    designBounds.left / (float) designAreaW,
                    designBounds.top / (float) designAreaH,
                    designBounds.width() / (float) designAreaW,
                    designBounds.height() / (float) designAreaH);
            applyBounds();
            saveState();
            Log.d(TAG, "virtual window custom design size=" + designBounds.width()
                    + "x" + designBounds.height() + " bounds=" + designBounds);
            return;
        }
        int minW = Math.min(layoutMode ? 1 : minWidthPx(), areaW);
        int minH = Math.min(layoutMode ? 1 : minHeightPx(), areaH);
        int width = Math.max(minW, Math.min(areaW, widthPx));
        int height = Math.max(minH, Math.min(areaH, heightPx));
        VirtualWindowBounds current = currentBounds();
        VirtualWindowBounds bounds = VirtualWindowGeometryPolicy.clampToArea(
                new VirtualWindowBounds(current.left, current.top,
                        current.left + width, current.top + height),
                areaW, areaH, minW, minH);
        state.maximized = false;
        windowView.setMaximized(false);
        writeRatios(bounds, areaW, areaH);
        applyBounds();
        saveState();
        Log.d(TAG, "virtual window custom size=" + width + "x" + height
                + " bounds=" + bounds);
    }

    private void applyAspectSelection(int aspectIndex, boolean keepWidth) {
        if (state == null || windowView == null) {
            return;
        }
        int areaW = areaWidth();
        int areaH = areaHeight();
        if (areaW <= 0 || areaH <= 0) {
            return;
        }
        state.aspectIndex = aspectIndex;
        if (state.maximized) {
            state.maximized = false;
            windowView.setMaximized(false);
        }
        float aspect = VirtualWindowGeometryPolicy.aspectRatio(aspectIndex, state.landscape);
        writeRatios(currentBounds(), areaW, areaH);
        VirtualWindowBounds adjusted = VirtualWindowGeometryPolicy.applyAspect(
                currentBounds(), aspect, keepWidth, areaW, areaH,
                minWidthPx(), minHeightPx());
        writeRatios(adjusted, areaW, areaH);
        windowView.setAspectLabel(state.aspectLabel());
        windowView.setMaximized(false);
        applyBounds();
        saveState();
        Log.d(TAG, "virtual window aspect=" + state.aspectLabel() + " bounds=" + adjusted);
    }
}
