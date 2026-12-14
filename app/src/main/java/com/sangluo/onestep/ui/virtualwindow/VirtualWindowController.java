package com.sangluo.onestep.ui.virtualwindow;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.text.TextUtils;
import android.util.Log;
import android.view.Gravity;
import android.view.PixelCopy;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;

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
    /** Per-window positional offset applied to the default geometry (cascade). */
    private static final float CASCADE_OFFSET_RATIO = 0.035f;

    public interface Host {
        Context context();

        WindowManager windowManager();

        /** Token of the activity window, used when an overlay window is not allowed. */
        IBinder windowToken();

        /** Usable area of the activity display, in pixels. */
        int areaWidth();

        int areaHeight();

        int displayId();

        OneStepSettingsStore settingsStore();

        LauncherAppRepository launcherAppRepository();

        int dp(float value);

        /** The window appeared or disappeared; used to suspend side input routing. */
        void onWindowVisibilityChanged(boolean visible);

        /** The user interacted with this window; it becomes the Back-key target. */
        default void onWindowFocused() {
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

        /** The content backend could not be created; the caller may fall back. */
        void onOpenFailed(String packageName, String reason);

        /** Title-bar action: move this app into an empty side slot. */
        void onMoveToSideSlot(String packageName);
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
    private VirtualWindowContent content;
    private LauncherApp app;
    private String packageName = "";
    private VirtualWindowState state;
    private int boundsRetryCount;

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
     * Opens the app in the floating window.
     *
     * @param restartApp force-stop the app before launching so a running task is replaced;
     *                   pass false when the caller already removed the app's task and the
     *                   process should keep running.
     */
    public boolean showApp(String packageName, boolean restartApp) {
        if (TextUtils.isEmpty(packageName)) {
            return false;
        }
        if (windowView != null) {
            if (packageName.equals(this.packageName)) {
                raise();
                restoreFromMinimizedIfNeeded();
                return true;
            }
            closeWindow(true);
        }
        LauncherAppRepository repository = host.launcherAppRepository();
        LauncherApp target = repository == null ? null : repository.loadLauncherApp(packageName);
        if (target == null) {
            host.onOpenFailed(packageName, "应用未安装");
            return false;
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
        view.setAppIcon(target.icon);
        view.setAppTitle(TextUtils.isEmpty(target.label) ? packageName : target.label);

        this.windowView = view;
        this.content = backend;
        this.app = target;
        this.packageName = packageName;
        this.state = loadState(packageName);
        this.boundsRetryCount = 0;
        if (state.densityDpi > 0) {
            backend.setDensityDpi(state.densityDpi);
        }

        view.setAspectLabel(state.aspectLabel());
        view.setMinimized(false);
        view.setMaximized(state.maximized);
        view.attachContent(backend.getView());
        applyBounds();

        host.onWindowVisibilityChanged(true);
        raise();

        if (!backend.start(target)) {
            String reason = backend.getUnavailableReason();
            String failedPackage = packageName;
            closeWindow(false);
            host.onOpenFailed(failedPackage, reason);
            return false;
        }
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
        if (persist) {
            saveState();
        }
        VirtualWindowView view = windowView;
        VirtualWindowContent backend = content;
        LauncherApp closingApp = app;
        windowView = null;
        content = null;
        windowParams = null;
        app = null;
        packageName = "";
        state = null;
        if (view != null) {
            view.dismissAspectMenu();
            detachWindow(view);
            host.onWindowVisibilityChanged(false);
        }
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
        saveState();
        VirtualWindowView view = windowView;
        VirtualWindowContent backend = content;
        LauncherApp movedApp = app;
        windowView = null;
        content = null;
        windowParams = null;
        app = null;
        packageName = "";
        state = null;
        if (view != null) {
            view.dismissAspectMenu();
            detachWindow(view);
            host.onWindowVisibilityChanged(false);
        }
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

    /** Re-attaches a window detached by {@link #hideForHostedPage()}. */
    public void showAfterHostedPage() {
        if (windowView == null || windowAttached) {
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
        host.onWindowFocused();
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
            host.onWindowRaised();
        } catch (RuntimeException e) {
            Log.w(TAG, "Raise virtual window failed: " + e.getClass().getSimpleName());
            if (!windowAttached) {
                try {
                    manager.addView(windowView, windowParams);
                    windowAttached = true;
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
        params.x = bounds.left;
        params.y = bounds.top;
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
        try {
            host.windowManager().removeView(view);
        } catch (RuntimeException e) {
            Log.w(TAG, "Remove virtual window failed: " + e.getClass().getSimpleName());
        }
    }

    // ------------------------------------------------------------- geometry

    private int areaWidth() {
        return host.areaWidth();
    }

    private int areaHeight() {
        return host.areaHeight();
    }

    private int minWidthPx() {
        return host.dp(OneStepSettings.VIRTUAL_WINDOW_MIN_WIDTH_DP);
    }

    private int minHeightPx() {
        return host.dp(OneStepSettings.VIRTUAL_WINDOW_MIN_HEIGHT_DP);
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
            return VirtualWindowGeometryPolicy.maximize(areaW, areaH, 0,
                    VirtualWindowGeometryPolicy.aspectRatio(
                            state.aspectIndex, state.landscape));
        }
        int left = Math.round(state.xRatio * areaW);
        int top = Math.round(state.yRatio * areaH);
        int width = Math.round(state.widthRatio * areaW);
        int height = Math.round(state.heightRatio * areaH);
        return VirtualWindowGeometryPolicy.clampToArea(
                new VirtualWindowBounds(left, top, left + width, top + height),
                areaW, areaH, minWidthPx(), minHeightPx());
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
        if (view == null || state == null) {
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
        if (state.minimized) {
            view.setChipDockEdge(state.dockedEdge);
        }
        if (!windowAttached) {
            attachWindow(view, bounds);
        } else {
            WindowManager.LayoutParams params = windowParams;
            if (params != null && (params.x != bounds.left || params.y != bounds.top
                    || params.width != bounds.width()
                    || params.height != bounds.height())) {
                params.x = bounds.left;
                params.y = bounds.top;
                params.width = bounds.width();
                params.height = bounds.height();
                try {
                    host.windowManager().updateViewLayout(view, params);
                } catch (RuntimeException e) {
                    Log.w(TAG, "Update virtual window failed: " + e.getClass().getSimpleName());
                }
            }
        }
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

    /** Restores the window from the edge chip to its previous geometry. */
    public void restoreFromMinimized() {
        if (state == null || windowView == null) {
            return;
        }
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
        saveState();
    }

    private VirtualWindowState loadState(String packageName) {
        OneStepSettingsStore store = host.settingsStore();
        VirtualWindowState loaded = store == null ? null
                : store.loadVirtualWindowState(host.displayId(), packageName);
        if (loaded == null) {
            loaded = new VirtualWindowState();
            loaded.widthRatio = OneStepSettings.VIRTUAL_WINDOW_DEFAULT_WIDTH_RATIO;
            loaded.heightRatio = OneStepSettings.VIRTUAL_WINDOW_DEFAULT_HEIGHT_RATIO;
            // Cascade by window index so several windows opened one after another stay
            // individually reachable instead of landing on the exact same rect.
            float shift = CASCADE_OFFSET_RATIO * Math.max(0, host.floatingWindowIndex());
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
        return loaded;
    }

    private void saveState() {
        OneStepSettingsStore store = host.settingsStore();
        if (store == null || state == null || TextUtils.isEmpty(packageName)) {
            return;
        }
        store.saveVirtualWindowState(host.displayId(), packageName, state);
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
                    float aspect = VirtualWindowGeometryPolicy.aspectRatio(
                            state.aspectIndex, state.landscape);
                    VirtualWindowBounds resized = VirtualWindowGeometryPolicy.resizeBy(
                            handle, currentBounds(), Math.round(dx), Math.round(dy), aspect,
                            areaW, areaH, minWidthPx(), minHeightPx());
                    state.maximized = false;
                    windowView.setMaximized(false);
                    writeRatios(resized, areaW, areaH);
                    beginContentBoundsChange();
                    applyBounds(false);
                }

                @Override
                public void onResizeEnd() {
                    applyBounds(false);
                    finishContentBoundsChange();
                    saveState();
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
                    if (state.aspectIndex != VirtualWindowState.ASPECT_FREE) {
                        applyAspectSelection(state.aspectIndex, false);
                    } else if (windowView != null) {
                        windowView.setAspectLabel(state.aspectLabel());
                        saveState();
                    }
                }

                @Override
                public void onChipDragBy(float dx, float dy) {
                    onChipDrag(dx, dy);
                }

                @Override
                public void onChipDragEnd() {
                    if (state != null && state.minimized) {
                        int areaW = areaWidth();
                        if (areaW > 0) {
                            float centerX = state.dockedXRatio * areaW;
                            state.dockedEdge = centerX <= areaW / 2f
                                    ? VirtualWindowState.EDGE_LEFT
                                    : VirtualWindowState.EDGE_RIGHT;
                        }
                        state.dockedXRatio = -1f;
                        applyBounds();
                    }
                    saveState();
                }

                @Override
                public void onChipClicked() {
                    restoreFromMinimized();
                }

                @Override
                public void onMoveToSlotClicked() {
                    if (!TextUtils.isEmpty(packageName)) {
                        host.onMoveToSideSlot(packageName);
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
            };

    /** Minimises the window to the small edge chip. */
    public void minimize() {
        if (state == null || windowView == null) {
            return;
        }
        if (!state.minimized) {
            int areaW = areaWidth();
            int areaH = areaHeight();
            if (areaW > 0 && areaH > 0) {
                VirtualWindowBounds current = currentBounds();
                if (!state.maximized) {
                    writeRatios(current, areaW, areaH);
                }
                state.captureRestore(state);
                state.dockedEdge = VirtualWindowGeometryPolicy.nearestEdge(current, areaW);
                state.dockedYRatio = current.centerY() / (float) areaH;
                state.dockedXRatio = -1f;
            }
        }
        state.minimized = true;
        windowView.setMinimized(true);
        applyBounds();
        saveState();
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

    private void onChipDrag(float dx, float dy) {
        if (state == null || !state.minimized) {
            return;
        }
        int areaW = areaWidth();
        int areaH = areaHeight();
        if (areaW <= 0 || areaH <= 0) {
            return;
        }
        VirtualWindowBounds current = currentBounds();
        int centerX = Math.round(current.centerX() + dx);
        int centerY = Math.round(current.centerY() + dy);
        state.dockedEdge = centerX <= areaW / 2
                ? VirtualWindowState.EDGE_LEFT : VirtualWindowState.EDGE_RIGHT;
        state.dockedXRatio = Math.max(0f, Math.min(1f, centerX / (float) areaW));
        state.dockedYRatio = Math.max(0f, Math.min(1f, centerY / (float) areaH));
        applyBounds();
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
