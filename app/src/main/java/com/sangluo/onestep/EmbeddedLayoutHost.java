package com.sangluo.onestep;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Rect;
import android.os.IBinder;
import android.text.TextUtils;
import android.util.Log;
import android.view.Display;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.WindowManager;
import android.widget.FrameLayout;

import com.sangluo.onestep.data.apps.LauncherAppRepository;
import com.sangluo.onestep.feature.embedding.EmbeddedAppHost;
import com.sangluo.onestep.feature.layout.EfficientLayout;
import com.sangluo.onestep.feature.layout.EfficientLayoutGeometry;
import com.sangluo.onestep.feature.layout.EfficientLayoutDisplayPolicy;
import com.sangluo.onestep.model.LauncherApp;
import com.sangluo.onestep.ui.virtualwindow.MinimizedWindowDock;
import com.sangluo.onestep.ui.virtualwindow.VirtualWindowState;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Hosts one 高效布局 whole region inside a OneStep slot: every layout app keeps its own
 * virtual display ({@link RootVirtualDisplayHost}) and its own small-window rectangle,
 * all rendered into one container view. The slot therefore behaves as a single region,
 * while Back, kill and side swipes are routed to the focused app or to all apps.
 *
 * <p>Each child host runs in floating mode so it never takes part in main-pane launch
 * routing or sensor isolation, exactly like a Windows-style floating window.</p>
 *
 * <p>Every opened small window gets the same chrome as a floating window: a handle
 * line over the app top centre, shown in its own overlay window because child
 * SurfaceViews punch through the activity window. Hovering or tapping the handle
 * shows a vertical Chinese list with only 最小化 and 最大化/还原; minimize docks the
 * app icon in the shared collapsed edge tab of the current slot (same hover/tap
 * expansion logic as floating windows). The rotate control cycles app content through
 * four directions inside the unchanged small-window frame. Runtime changes are
 * temporary and never written back to the saved layout configuration.</p>
 */
public final class EmbeddedLayoutHost implements EmbeddedAppHost {
    private static final String TAG = "OneStep40";
    /** Reused across every layout app; only array bounds and callbacks matter. */
    private static final int MAX_LAYOUT_APPS = 16;

    public interface Callbacks {
        Context context();

        RootVirtualDisplayHost.Callbacks rootCallbacks();

        int dp(float value);

        /** The user touched an app window inside the layout. */
        void onLayoutAppFocused(String instanceKey);

        /** Every layout app has been closed (used after a kill-all). */
        void onLayoutAllClosed();

        /** Reserves a pseudo slot for one app; returns -1 when the range is exhausted. */
        int allocateLayoutSlot(LauncherApp app);

        void releaseLayoutSlot(int slot);

        /**
         * Screen-edge side of the slot hosting this layout: -1 when it meets the left
         * screen edge, +1 when it meets the right screen edge. Minimised icons dock there.
         */
        int layoutSlotScreenEdge();

        /**
         * True while the slot hosting this layout is minimised into the side rail:
         * its chrome and minimised-app dock must be hidden and non-interactive.
         */
        boolean isSlotMinimized();

        /** A layout chrome or dock window attached; keep them below the ball. */
        void onLayoutOverlayLayerChanged();
    }

    private final MainActivity owner;
    private final Callbacks callbacks;
    private final FrameLayout container;
    private final List<Entry> entries = new ArrayList<>();
    /** Newly created entries waiting to launch; same-package entries launch in order. */
    private final List<Entry> pendingStarts = new ArrayList<>();
    /** Package/user keys whose shortcut launch is still advancing to its real activity. */
    private final List<String> activeLaunchOwners = new ArrayList<>();
    private final ViewTreeObserver.OnPreDrawListener overlayPreDrawListener;
    private final List<String> minimizedDockKeys = new ArrayList<>();
    private EfficientLayout layout;
    private int targetWidth = 1;
    private int targetHeight = 1;
    private Entry focused;
    private boolean closing;
    private boolean overlaysSuspended;
    /** Chrome/dock are hidden because this layout's slot sits in the side rail. */
    private boolean slotMinimizedHidden;
    private boolean minimizedDockAttached;
    private MinimizedWindowDock minimizedDock;
    /** Small white rotate bar above the slot hosting this layout. */
    private LayoutSlotChromeOverlay slotChrome;
    private boolean slotChromeAttached;
    /** Display-only whole-layout rotation: 0..3 quarter turns clockwise. */
    private int displayRotation;

    private static final class Entry {
        EfficientLayout.AppWindow window;
        LauncherApp app;
        RootVirtualDisplayHost host;
        /** Wrapper holding the hosted SurfaceView (and nothing else). */
        View view;
        FrameLayout wrapper;
        LayoutWindowChromeOverlay chrome;
        /** Temporary runtime bounds in target-resolution pixels. */
        EfficientLayoutGeometry.Rect bounds;
        /** Saved layout rectangle mapped to the target resolution (never mutated). */
        EfficientLayoutGeometry.Rect layoutBounds;
        /** Temporary non-maximised rectangle. */
        EfficientLayoutGeometry.Rect runtimeBounds;
        /** Temporary runtime content rotation (0..3), initialized from the layout. */
        int contentRotation;
        int pseudoSlot = -1;
        /** Temporary maximize flag; initialized from the layout but never saved back. */
        boolean runtimeMaximized;
        /** Temporary minimize state; the app keeps running behind its dock icon. */
        boolean minimized;
        /** Tracks attachment transitions so new chrome windows re-stack the ball. */
        boolean chromeAttached;
    }

    public EmbeddedLayoutHost(MainActivity owner, Callbacks callbacks) {
        this.owner = owner;
        this.callbacks = callbacks;
        this.container = new FrameLayout(callbacks.context()) {
            @Override
            public boolean dispatchTouchEvent(MotionEvent event) {
                if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                    Entry target = entryAt(event.getX(), event.getY());
                    if (target != null) {
                        setFocused(target);
                    }
                }
                return super.dispatchTouchEvent(event);
            }

            @Override
            protected void onSizeChanged(int w, int h, int oldw, int oldh) {
                super.onSizeChanged(w, h, oldw, oldh);
                refreshContainerSize(false);
                updateOverlays();
            }
        };
        container.setBackgroundColor(Color.BLACK);
        container.setClipChildren(true);
        overlayPreDrawListener = new ViewTreeObserver.OnPreDrawListener() {
            @Override
            public boolean onPreDraw() {
                updateDisplayTransforms();
                updateOverlays();
                return true;
            }
        };
        container.getViewTreeObserver().addOnPreDrawListener(overlayPreDrawListener);
    }

    @Override
    public boolean isAvailable() {
        return true;
    }

    @Override
    public View getView() {
        return container;
    }

    @Override
    public boolean canStartBeforeLayout() {
        return true;
    }

    @Override
    public boolean start(LauncherApp app) {
        return true;
    }

    public boolean startLayout(EfficientLayout layout,
                               List<EfficientLayoutGeometry.Rect> targetRects,
                               int targetWidth, int targetHeight) {
        if (layout == null || layout.isEmpty()) {
            return false;
        }
        closing = false;
        this.layout = layout;
        this.targetWidth = Math.max(1, targetWidth);
        this.targetHeight = Math.max(1, targetHeight);
        syncEntries(targetRects);
        refreshContainerSize(true);
        updateOverlays();
        Log.i(TAG, "Layout host start: id=" + layout.id + " apps=" + layout.apps.size()
                + " target=" + this.targetWidth + "x" + this.targetHeight);
        return !entries.isEmpty();
    }

    /** Replaces the arrangement while the layout is open (not used after start today). */
    public void updateLayout(EfficientLayout layout,
                             List<EfficientLayoutGeometry.Rect> targetRects,
                             int targetWidth, int targetHeight) {
        if (layout == null || layout.isEmpty()) {
            return;
        }
        this.layout = layout;
        this.targetWidth = Math.max(1, targetWidth);
        this.targetHeight = Math.max(1, targetHeight);
        syncEntries(targetRects);
        refreshContainerSize(true);
        updateOverlays();
    }

    public EfficientLayout currentLayout() {
        return layout;
    }

    /** Every app host currently running inside this open layout. */
    public List<HostedAppDisplay> activeAppDisplays() {
        List<HostedAppDisplay> result = new ArrayList<>();
        if (closing) {
            return result;
        }
        for (Entry entry : entries) {
            if (entry == null || entry.host == null || entry.app == null) {
                continue;
            }
            int displayId = entry.host.getDisplayId();
            if (displayId <= Display.DEFAULT_DISPLAY) {
                continue;
            }
            result.add(new HostedAppDisplay(displayId, entry.app));
        }
        return result;
    }

    public static final class HostedAppDisplay {
        public final int displayId;
        public final LauncherApp app;

        HostedAppDisplay(int displayId, LauncherApp app) {
            this.displayId = displayId;
            this.app = app;
        }
    }

    public String id() {
        return layout == null ? "" : layout.id;
    }

    public String focusedInstanceKey() {
        return focused == null || focused.window == null ? "" : focused.window.instanceKey;
    }

    public int appCount() {
        return entries.size();
    }

    /** True while this layout hosts an app with the given package name. */
    public boolean containsPackage(String packageName) {
        if (TextUtils.isEmpty(packageName)) {
            return false;
        }
        for (Entry entry : entries) {
            if (entry.app != null && packageName.equals(entry.app.packageName)) {
                return true;
            }
        }
        return false;
    }

    /** True while this layout hosts exactly the given app instance (including shortcuts). */
    public boolean containsInstance(LauncherApp app) {
        if (app == null) {
            return false;
        }
        for (Entry entry : entries) {
            if (entry.app != null && entry.app.isSameInstance(app)) {
                return true;
            }
        }
        return false;
    }

    /** Hides toolbar and dock overlays while a full-screen OneStep page is on top. */
    public void hideOverlaysForHostedPage() {
        if (closing) {
            return;
        }
        overlaysSuspended = true;
        hideAllOverlays();
    }

    /** Re-attaches the overlay windows after the full-screen page closes. */
    public void showOverlaysAfterHostedPage() {
        if (closing) {
            return;
        }
        overlaysSuspended = false;
        if (!callbacks.isSlotMinimized() && minimizedDock != null) {
            slotMinimizedHidden = false;
            minimizedDock.resume();
        }
        updateOverlays();
    }

    /** Detaches every chrome window and the minimised dock from the screen. */
    private void hideAllOverlays() {
        for (Entry entry : entries) {
            if (entry.chrome != null) {
                entry.chrome.update(false, null, entry.runtimeMaximized);
                entry.chromeAttached = false;
            }
        }
        if (slotChrome != null) {
            slotChrome.update(false, null);
        }
        slotChromeAttached = false;
        minimizedDockAttached = false;
        if (minimizedDock != null) {
            minimizedDock.suspend();
        }
    }

    private void syncEntries(List<EfficientLayoutGeometry.Rect> targetRects) {
        if (layout == null) {
            return;
        }
        List<Entry> reordered = new ArrayList<>();
        for (int index = 0; index < layout.apps.size() && index < MAX_LAYOUT_APPS; index++) {
            EfficientLayout.AppWindow window = layout.apps.get(index);
            if (window == null || !window.isValid()) {
                continue;
            }
            LauncherApp app = resolveApp(window);
            if (app == null) {
                Log.w(TAG, "Layout app unavailable: " + window.packageName);
                continue;
            }
            EfficientLayoutGeometry.Rect layoutBounds =
                    EfficientLayoutGeometry.restoreRect(layout, window,
                            targetWidth, targetHeight);
            EfficientLayoutGeometry.Rect canvas =
                    EfficientLayoutGeometry.canvasRect(layout, targetWidth, targetHeight);
            if (layoutBounds == null && targetRects != null && index < targetRects.size()) {
                layoutBounds = targetRects.get(index);
            }
            if (layoutBounds == null) {
                layoutBounds = new EfficientLayoutGeometry.Rect(
                        window.x, window.y, window.x + window.width,
                        window.y + window.height);
            }
            Entry entry = findEntry(window.instanceKey);
            if (entry == null) {
                entry = createEntry(window, app, layoutBounds, canvas);
                if (entry == null) {
                    continue;
                }
                pendingStarts.add(entry);
            } else {
                if (!entry.app.isSameInstance(app)) {
                    entry.app = app;
                }
                entry.window = window;
                entry.layoutBounds = layoutBounds;
                entry.runtimeBounds = layoutBounds;
                // Rebuild runtime geometry from the layout, preserving temporary state.
                if (entry.runtimeMaximized) {
                    entry.bounds = canvas;
                } else {
                    entry.bounds = entry.runtimeBounds;
                }
                int savedRotation = VirtualWindowState.normalizeRotation(
                        window.contentRotation);
                if (entry.contentRotation != savedRotation) {
                    entry.contentRotation = savedRotation;
                    if (entry.host != null) {
                        entry.host.setContentRotation(savedRotation);
                    }
                }
                if (entry.host != null) {
                    entry.host.setFixedDisplaySize(entry.bounds.width(),
                            entry.bounds.height());
                }
            }
            reordered.add(entry);
        }
        // Release entries the layout no longer contains.
        for (Entry entry : new ArrayList<>(entries)) {
            if (!reordered.contains(entry)) {
                releaseEntry(entry, true);
            }
        }
        entries.clear();
        entries.addAll(reordered);
        applyZOrder();
        updateMinimizedDock();
        updateOverlays();
        if (focused != null && (!entries.contains(focused) || focused.minimized)) {
            focused = null;
        }
        if (focused == null && !entries.isEmpty()) {
            for (Entry entry : entries) {
                if (!entry.minimized && entry.host != null
                        && entry.host.hasResolvedHostedTask(entry.app)) {
                    focused = entry;
                    break;
                }
            }
        }
        pumpPendingStarts();
    }

    private static String launchOwnerKey(LauncherApp app) {
        if (app == null) {
            return "";
        }
        return app.userId() + ":" + app.packageName;
    }

    private boolean hasPendingSamePackage(LauncherApp app) {
        String key = launchOwnerKey(app);
        for (Entry pending : pendingStarts) {
            if (pending != null && key.equals(launchOwnerKey(pending.app))) {
                return true;
            }
        }
        return false;
    }

    private int countSamePackageEntries(Entry entry) {
        if (entry == null || entry.app == null) {
            return 0;
        }
        String key = launchOwnerKey(entry.app);
        int count = 0;
        for (Entry existing : entries) {
            if (existing != null && key.equals(launchOwnerKey(existing.app))) {
                count++;
            }
        }
        return count;
    }

    private void pumpPendingStarts() {
        if (closing) {
            pendingStarts.clear();
            return;
        }
        boolean progressed;
        do {
            progressed = false;
            for (int index = 0; index < pendingStarts.size(); index++) {
                Entry entry = pendingStarts.get(index);
                if (entry == null || entry.host == null || entry.app == null
                        || !entries.contains(entry) || entry.pseudoSlot < 0) {
                    pendingStarts.remove(index--);
                    progressed = true;
                    continue;
                }
                String key = launchOwnerKey(entry.app);
                if (activeLaunchOwners.contains(key)) {
                    continue;
                }
                pendingStarts.remove(index--);
                progressed = true;
                boolean waitForAdvance = entry.app.isShortcutEntry()
                        && hasPendingSamePackage(entry.app);
                int samePackageEntries = countSamePackageEntries(entry);
                boolean monitorLaunch = entry.app.isShortcutEntry()
                        && (waitForAdvance || samePackageEntries > 1);
                boolean started = entry.host.start(entry.app);
                Log.i(TAG, "Layout app start: " + entry.app.packageName
                        + " started=" + started + " waitForAdvance=" + waitForAdvance
                        + " monitor=" + monitorLaunch);
                if (started && monitorLaunch) {
                    if (waitForAdvance) {
                        activeLaunchOwners.add(key);
                    }
                    final long staggerMs = waitForAdvance && samePackageEntries >= 3
                            ? 3000L : 0L;
                    long advanceTimeoutMs = waitForAdvance ? 12000L : 30000L;
                    entry.host.waitForLayoutShortcutAdvance(entry.app, advanceTimeoutMs, () -> {
                        if (staggerMs > 0L) {
                            // Several instances of the same app booting at once can saturate
                            // the device and trigger focus-dispatch ANRs; space their startup.
                            container.postDelayed(() -> {
                                activeLaunchOwners.remove(key);
                                pumpPendingStarts();
                            }, staggerMs);
                        } else {
                            activeLaunchOwners.remove(key);
                            pumpPendingStarts();
                        }
                    });
                }
            }
        } while (progressed && !pendingStarts.isEmpty());
    }

    /**
     * Normal apps below full-canvas ones; pinned apps always on the very top.
     * Uses the temporary runtime maximize flag so restoring a maximised layout window
     * also returns it to the normal layer while keeping the saved layout untouched.
     */
    private static int zRank(Entry entry) {
        if (entry == null || entry.window == null) {
            return 0;
        }
        if (entry.window.pinned) {
            return 2;
        }
        return entry.runtimeMaximized ? 1 : 0;
    }

    private void applyZOrder() {
        Collections.sort(entries, (first, second) ->
                Integer.compare(zRank(first), zRank(second)));
        List<Integer> layerSlots = new ArrayList<>();
        for (Entry entry : entries) {
            if (entry.pseudoSlot >= 0) {
                layerSlots.add(entry.pseudoSlot);
            }
        }
        Collections.sort(layerSlots);
        int slotCount = layerSlots.size();
        for (int index = 0; index < entries.size(); index++) {
            Entry entry = entries.get(index);
            if (entry.host != null && slotCount > 0) {
                // Smaller layer slot = higher SurfaceControl layer: topmost entries
                // take the smallest slot so pinned/fullscreen apps really show on top.
                int reversed = slotCount - 1 - Math.min(index, slotCount - 1);
                entry.host.setRestingLayerSlot(layerSlots.get(reversed));
            }
            if (entry.view != null) {
                container.bringChildToFront(entry.view);
            }
        }
    }

    private Entry findEntry(String instanceKey) {
        for (Entry entry : entries) {
            if (entry.window != null && TextUtils.equals(entry.window.instanceKey,
                    instanceKey)) {
                return entry;
            }
        }
        return null;
    }

    private Entry createEntry(EfficientLayout.AppWindow window, LauncherApp app,
                              EfficientLayoutGeometry.Rect layoutBounds,
                              EfficientLayoutGeometry.Rect canvas) {
        Entry entry = new Entry();
        entry.window = window;
        entry.app = app;
        entry.layoutBounds = layoutBounds;
        entry.runtimeBounds = layoutBounds;
        entry.runtimeMaximized = window.maximized;
        entry.minimized = false;
        entry.contentRotation = VirtualWindowState.normalizeRotation(
                window.contentRotation);
        entry.bounds = entry.runtimeMaximized ? canvas : layoutBounds;
        if (entry.bounds == null) {
            entry.bounds = layoutBounds;
        }
        int pseudoSlot = callbacks.allocateLayoutSlot(app);
        if (pseudoSlot < 0) {
            hostFailure();
            return null;
        }
        entry.pseudoSlot = pseudoSlot;
        RootVirtualDisplayHost host = new RootVirtualDisplayHost(owner,
                callbacks.context(), pseudoSlot, callbacks.rootCallbacks(),
                false, true, true, true);
        entry.host = host;
        if (window.densityDpi > 0) {
            host.setFloatingDensityDpi(window.densityDpi);
        }
        // Open the app at the layout window's own resolution first; the slot frame
        // then only scales that finished display into its small rectangle.
        host.setFixedDisplaySize(entry.bounds.width(), entry.bounds.height());
        host.setContentRotation(entry.contentRotation);

        FrameLayout wrapper = new FrameLayout(callbacks.context());
        wrapper.setClipChildren(true);
        wrapper.addView(host.getView(), new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        entry.wrapper = wrapper;
        entry.view = wrapper;
        entry.chrome = new LayoutWindowChromeOverlay(new LayoutWindowChromeOverlay.Host() {
            @Override
            public Context context() {
                return callbacks.context();
            }

            @Override
            public WindowManager windowManager() {
                return owner.getWindowManager();
            }

            @Override
            public IBinder windowToken() {
                View decor = owner.getWindow().getDecorView();
                return decor == null ? null : decor.getWindowToken();
            }

            @Override
            public int dp(float value) {
                return callbacks.dp(value);
            }

            @Override
            public void onFocus() {
                setFocused(entry);
            }

            @Override
            public void onMinimize() {
                minimizeEntry(entry);
            }

            @Override
            public void onMaximizeToggle() {
                toggleEntryMaximized(entry);
            }

            @Override
            public void onContentRotate() {
                rotateEntryContent(entry);
            }

            @Override
            public void onRestart() {
                if (closing || entry.host == null || entry.app == null) {
                    return;
                }
                Log.i(TAG, "Restart layout app: " + entry.app.packageName);
                if (!entry.host.restartHostedApp()) {
                    Log.w(TAG, "Restart layout app rejected: " + entry.app.packageName);
                }
            }
        });
        container.addView(entry.view, new FrameLayout.LayoutParams(1, 1));
        if (!host.isAvailable()) {
            Log.w(TAG, "Layout host unavailable for " + app.packageName);
        }
        return entry;
    }

    private LauncherApp resolveApp(EfficientLayout.AppWindow window) {
        return window == null ? null : owner.findLauncherAppForLayoutWindow(window);
    }

    private Entry entryAt(float x, float y) {
        for (int index = entries.size() - 1; index >= 0; index--) {
            Entry entry = entries.get(index);
            View view = entry.view;
            if (view == null || view.getVisibility() != View.VISIBLE) {
                continue;
            }
            if (x >= view.getLeft() && x < view.getRight()
                    && y >= view.getTop() && y < view.getBottom()) {
                return entry;
            }
        }
        return null;
    }

    private void setFocused(Entry entry) {
        if (entry == null || entry == focused) {
            return;
        }
        focused = entry;
        if (callbacks != null && entry.window != null) {
            callbacks.onLayoutAppFocused(entry.window.instanceKey);
        }
    }

    private Entry topVisibleEntry() {
        for (int index = entries.size() - 1; index >= 0; index--) {
            Entry entry = entries.get(index);
            if (!entry.minimized && entry.view != null
                    && entry.view.getVisibility() == View.VISIBLE) {
                return entry;
            }
        }
        return null;
    }

    /** Minimize: hide the window and aggregate its icon on the slot's screen edge. */
    private void minimizeEntry(Entry entry) {
        if (entry == null || entry.minimized || closing || entry.wrapper == null) {
            return;
        }
        entry.minimized = true;
        entry.wrapper.setVisibility(View.GONE);
        if (focused == entry) {
            Entry next = topVisibleEntry();
            focused = next;
            if (callbacks != null) {
                callbacks.onLayoutAppFocused(next == null || next.window == null
                        ? "" : next.window.instanceKey);
            }
        }
        updateMinimizedDock();
        updateOverlays();
    }

    /** Restore a minimised window exactly as it was (including temporary maximize). */
    private void restoreMinimized(String instanceKey) {
        Entry entry = findEntry(instanceKey);
        if (entry == null || !entry.minimized || entry.wrapper == null || closing) {
            return;
        }
        entry.minimized = false;
        entry.wrapper.setVisibility(View.VISIBLE);
        setFocused(entry);
        if (entry.host != null && entry.bounds != null) {
            entry.host.setFixedDisplaySize(entry.bounds.width(), entry.bounds.height());
        }
        refreshContainerSize(true);
        applyZOrder();
        updateMinimizedDock();
        updateOverlays();
        container.post(() -> {
            if (!closing && entries.contains(entry) && !entry.minimized) {
                refreshContainerSize(true);
                updateOverlays();
            }
        });
    }

    /**
     * Toggle temporary maximize: maximize fills the layout canvas, cancel restores the
     * rectangle saved in the layout. The saved layout object is never modified.
     */
    private void toggleEntryMaximized(Entry entry) {
        if (entry == null || entry.minimized || closing || layout == null) {
            return;
        }
        setFocused(entry);
        entry.runtimeMaximized = !entry.runtimeMaximized;
        if (entry.runtimeMaximized) {
            entry.bounds = EfficientLayoutGeometry.canvasRect(
                    layout, targetWidth, targetHeight);
        } else if (entry.runtimeBounds != null) {
            entry.bounds = entry.runtimeBounds;
        } else if (entry.layoutBounds != null) {
            entry.bounds = entry.layoutBounds;
        }
        if (entry.bounds == null) {
            return;
        }
        if (entry.host != null) {
            entry.host.setFixedDisplaySize(entry.bounds.width(), entry.bounds.height());
        }
        // Raise the toggled window within its rank (pinned apps still stay on top).
        entries.remove(entry);
        entries.add(entry);
        refreshContainerSize(true);
        applyZOrder();
        updateOverlays();
    }

    /**
     * Temporarily rotates this small window's app content by 90 degrees inside the
     * unchanged frame (four-direction cycle). Window bounds, maximised state and the
     * saved layout configuration are never modified.
     */
    private void rotateEntryContent(Entry entry) {
        if (entry == null || entry.minimized || closing || layout == null) {
            return;
        }
        setFocused(entry);
        entry.contentRotation = (entry.contentRotation + 1) & 3;
        if (entry.host != null) {
            entry.host.setContentRotation(entry.contentRotation);
        }
        updateOverlays();
    }

    private void ensureSlotChrome() {
        if (slotChrome != null) {
            return;
        }
        slotChrome = new LayoutSlotChromeOverlay(new LayoutSlotChromeOverlay.Host() {
            @Override
            public Context context() {
                return callbacks.context();
            }

            @Override
            public WindowManager windowManager() {
                return owner.getWindowManager();
            }

            @Override
            public IBinder windowToken() {
                View decor = owner.getWindow().getDecorView();
                return decor == null ? null : decor.getWindowToken();
            }

            @Override
            public int dp(float value) {
                return callbacks.dp(value);
            }

            @Override
            public void onRotateContent() {
                rotateLayoutDisplay();
            }
        });
    }

    /**
     * Rotates every small window of this layout together by 90 degrees and rescales the
     * composition to fit the slot. This is a display-only transform: no hosted virtual
     * display is resized or recreated.
     */
    private void rotateLayoutDisplay() {
        if (closing || layout == null) {
            return;
        }
        displayRotation = (displayRotation + 1) & 3;
        refreshContainerSize(false);
        container.invalidate();
        Log.i(TAG, "Layout display rotated: id=" + layout.id
                + ", rotation=" + (displayRotation * 90));
    }

    /**
     * Re-lays out the child views at their rotated rectangles and applies the matching
     * SurfaceControl rotation to each child's composited surface. Child buffers (virtual
     * displays) keep their original resolution; only the display transform changes.
     */
    private void updateDisplayTransforms() {
        for (Entry entry : entries) {
            if (entry.host == null || entry.view == null) {
                continue;
            }
            entry.host.setLayoutTouchQuarterTurns(displayRotation);
            if (entry.minimized || entry.view.getWidth() <= 0
                    || entry.view.getHeight() <= 0) {
                continue;
            }
            int[] location = new int[2];
            entry.view.getLocationInWindow(location);
            float[] transform = EfficientLayoutDisplayPolicy.surfaceTransform(
                    displayRotation, entry.view.getWidth(), entry.view.getHeight(),
                    location[0], location[1]);
            entry.host.setLayoutDisplayTransform(transform[0], transform[1],
                    transform[2], transform[3], transform[4], transform[5]);
        }
    }

    private Rect slotScreenRect() {
        int[] location = new int[2];
        container.getLocationOnScreen(location);
        int width = container.getWidth();
        int height = container.getHeight();
        if (width <= 0 || height <= 0) {
            android.util.DisplayMetrics metrics =
                    callbacks.context().getResources().getDisplayMetrics();
            width = metrics.widthPixels;
            height = metrics.heightPixels;
            location[0] = 0;
            location[1] = 0;
        }
        return new Rect(location[0], location[1],
                location[0] + width, location[1] + height);
    }

    private MinimizedWindowDock.Host createDockHost() {
        return new MinimizedWindowDock.Host() {
            @Override
            public Context context() {
                return callbacks.context();
            }

            @Override
            public WindowManager windowManager() {
                return owner.getWindowManager();
            }

            @Override
            public IBinder windowToken() {
                View decor = owner.getWindow().getDecorView();
                return decor == null ? null : decor.getWindowToken();
            }

            @Override
            public int areaWidth() {
                return slotScreenRect().width();
            }

            @Override
            public int areaHeight() {
                return slotScreenRect().height();
            }

            @Override
            public int areaLeft() {
                return slotScreenRect().left;
            }

            @Override
            public int areaTop() {
                return slotScreenRect().top;
            }

            @Override
            public int dp(float value) {
                return callbacks.dp(value);
            }

            @Override
            public int edgeInsetPx() {
                // Keep the minimised tab visibly inside the slot instead of flush
                // against the screen/OneStep frame edge.
                return callbacks.dp(8f);
            }

            @Override
            public boolean floatingBallOnRight() {
                // Reuse the floating dock's edge convention: for a left slot edge the
                // dock must sit on the left, i.e. "ball on right" is true.
                return callbacks.layoutSlotScreenEdge() <= 0;
            }

            @Override
            public void onRestore(int index) {
                String key = index >= 0 && index < minimizedDockKeys.size()
                        ? minimizedDockKeys.get(index) : null;
                if (!TextUtils.isEmpty(key)) {
                    // Never remove the dock window from inside its own touch dispatch.
                    container.post(() -> restoreMinimized(key));
                }
            }
        };
    }

    private void updateMinimizedDock() {
        List<MinimizedWindowDock.Item> items = new ArrayList<>();
        List<String> keys = new ArrayList<>();
        if (!closing) {
            for (Entry entry : entries) {
                if (entry.minimized && entry.window != null && entry.app != null) {
                    items.add(new MinimizedWindowDock.Item(
                            entry.window.instanceKey, entry.app.icon));
                    keys.add(entry.window.instanceKey);
                }
            }
        }
        minimizedDockKeys.clear();
        minimizedDockKeys.addAll(keys);
        if (items.isEmpty()) {
            if (minimizedDock != null) {
                minimizedDock.setItems(items);
            }
            return;
        }
        if (minimizedDock == null) {
            minimizedDock = new MinimizedWindowDock(createDockHost());
        }
        if (overlaysSuspended || callbacks.isSlotMinimized()) {
            // Suspend before setItems so a newly created dock never flashes in a
            // minimised slot; it re-attaches once the slot returns to the main area.
            minimizedDock.suspend();
        }
        minimizedDock.setItems(items);
    }

    /**
     * Chrome and dock live in system overlay windows above the child surfaces; keep
     * them glued to the current on-screen rectangles (including slot moves).
     */
    private void updateOverlays() {
        if (closing || overlaysSuspended) {
            return;
        }
        if (callbacks.isSlotMinimized()) {
            if (!slotMinimizedHidden) {
                slotMinimizedHidden = true;
                hideAllOverlays();
            }
            return;
        }
        if (slotMinimizedHidden) {
            slotMinimizedHidden = false;
            if (minimizedDock != null) {
                minimizedDock.resume();
            }
        }
        boolean containerReady = container.isAttachedToWindow() && container.isShown()
                && container.getWidth() > 0 && container.getHeight() > 0;
        int[] containerLocation = new int[2];
        container.getLocationOnScreen(containerLocation);
        Rect[] rects = new Rect[entries.size()];
        for (int index = 0; index < entries.size(); index++) {
            Entry entry = entries.get(index);
            if (!containerReady || entry.minimized || entry.wrapper == null
                    || entry.wrapper.getVisibility() != View.VISIBLE
                    || entry.wrapper.getWidth() <= 0 || entry.wrapper.getHeight() <= 0) {
                continue;
            }
            int[] location = new int[2];
            entry.wrapper.getLocationOnScreen(location);
            rects[index] = new Rect(location[0], location[1],
                    location[0] + entry.wrapper.getWidth(),
                    location[1] + entry.wrapper.getHeight());
        }
        boolean overlayWindowAppeared = false;
        for (int index = 0; index < entries.size(); index++) {
            Entry entry = entries.get(index);
            if (entry.chrome == null) {
                continue;
            }
            Rect rect = rects[index];
            boolean visible = rect != null && !entry.minimized
                    && !isChromeCoveredByHigher(index, rect, entry, rects);
            entry.chrome.update(visible, visible ? rect : null, entry.runtimeMaximized);
            boolean chromeNow = entry.chrome.isAttached();
            if (chromeNow && !entry.chromeAttached) {
                overlayWindowAppeared = true;
            }
            entry.chromeAttached = chromeNow;
        }
        ensureSlotChrome();
        int containerW = container.getWidth();
        int containerH = container.getHeight();
        Rect slotRect = containerReady
                ? new Rect(containerLocation[0], containerLocation[1],
                        containerLocation[0] + containerW,
                        containerLocation[1] + containerH)
                : null;
        slotChrome.update(slotRect != null, slotRect);
        boolean slotChromeNow = slotChrome.isAttached();
        if (slotChromeNow && !slotChromeAttached) {
            overlayWindowAppeared = true;
        }
        slotChromeAttached = slotChromeNow;
        if (minimizedDock != null) {
            minimizedDock.refreshBounds();
            boolean dockNow = minimizedDock.isAttached();
            if (dockNow && !minimizedDockAttached) {
                overlayWindowAppeared = true;
            }
            minimizedDockAttached = dockNow;
        } else {
            minimizedDockAttached = false;
        }
        if (overlayWindowAppeared && !closing) {
            callbacks.onLayoutOverlayLayerChanged();
        }
    }

    /** Re-adds attached chrome/dock windows above ordinary floating windows. */
    public void raiseOverlays() {
        if (closing || overlaysSuspended) {
            return;
        }
        for (Entry entry : entries) {
            if (entry.chrome != null) {
                entry.chrome.raise();
            }
        }
        if (slotChrome != null) {
            slotChrome.raise();
        }
        if (minimizedDock != null) {
            minimizedDock.raise(true);
        }
    }

    /**
     * Chrome overlays are separate windows above every app surface, so a lower
     * overlapping window's handle must be hidden while a higher window covers the
     * drawn handle line (for example while another app is temporarily maximised).
     * Only the visible handle line counts: the overlay window around it is taller
     * than the line itself, so using the whole touch band hides a fullscreen
     * window's handle when an upper window merely touches its top edge. An open
     * toolbar is not part of the test either, otherwise operating its own rows
     * (for example rotate) would hide the overlay it belongs to.
     */
    private boolean isChromeCoveredByHigher(int index, Rect selfRect, Entry self,
                                           Rect[] rects) {
        if (selfRect == null) {
            return false;
        }
        int handleWidth = Math.max(callbacks.dp(32f),
                Math.round(selfRect.width() * 0.6f));
        int handleLeft = selfRect.left + (selfRect.width() - handleWidth) / 2;
        int lineTop = selfRect.top + callbacks.dp(5f);
        int lineHeight = Math.max(1, callbacks.dp(2.1f));
        Rect region = new Rect(handleLeft, lineTop,
                handleLeft + handleWidth, lineTop + lineHeight);
        for (int aboveIndex = index + 1; aboveIndex < entries.size(); aboveIndex++) {
            Entry above = entries.get(aboveIndex);
            Rect other = rects[aboveIndex];
            if (above == self || above.minimized || other == null) {
                continue;
            }
            if (Rect.intersects(region, other)) {
                return true;
            }
        }
        return false;
    }

    private void releaseChrome(Entry entry) {
        if (entry != null && entry.chrome != null) {
            entry.chrome.release();
            entry.chrome = null;
        }
    }

    private void removeOverlayPreDrawListener() {
        if (overlayPreDrawListener == null) {
            return;
        }
        ViewTreeObserver observer = container.getViewTreeObserver();
        if (observer.isAlive()) {
            observer.removeOnPreDrawListener(overlayPreDrawListener);
        }
    }

    @Override
    public void refreshContainerSize() {
        refreshContainerSize(false);
    }

    @Override
    public void refreshContainerSize(boolean forceVirtualDisplayResize) {
        int width = container.getWidth();
        int height = container.getHeight();
        if (width <= 0 || height <= 0) {
            return;
        }
        for (Entry entry : entries) {
            if (entry.view == null || entry.bounds == null) {
                continue;
            }
            int[] rect = EfficientLayoutDisplayPolicy.displayRect(
                    Math.max(1, targetWidth), Math.max(1, targetHeight),
                    entry.bounds.left, entry.bounds.top,
                    entry.bounds.width(), entry.bounds.height(),
                    displayRotation, width, height);
            int left = rect[0];
            int top = rect[1];
            int windowWidth = rect[2];
            int windowHeight = rect[3];
            FrameLayout.LayoutParams params = (FrameLayout.LayoutParams)
                    entry.view.getLayoutParams();
            if (params == null) {
                params = new FrameLayout.LayoutParams(windowWidth, windowHeight);
            }
            if (params.width != windowWidth || params.height != windowHeight
                    || params.leftMargin != left || params.topMargin != top) {
                params.width = windowWidth;
                params.height = windowHeight;
                params.leftMargin = left;
                params.topMargin = top;
                entry.view.setLayoutParams(params);
            }
        }
        container.requestLayout();
        for (Entry entry : entries) {
            if (entry.host != null && !entry.minimized) {
                entry.host.refreshContainerSize(forceVirtualDisplayResize);
            }
        }
        updateOverlays();
    }

    @Override
    public void sendBack() {
        Entry target = focused;
        if (target == null) {
            for (Entry entry : entries) {
                if (entry.host != null && !entry.minimized) {
                    target = entry;
                    break;
                }
            }
        }
        if (target != null && target.host != null) {
            target.host.sendBack();
        }
    }

    @Override
    public boolean sendKeyboardEvent(android.view.KeyEvent event) {
        if (event == null || closing) {
            return false;
        }
        Entry target = focused;
        if (target == null || target.minimized || target.host == null) {
            target = topVisibleEntry();
        }
        return target != null && target.host != null
                && target.host.sendKeyboardEvent(event);
    }

    @Override
    public void sendHome() {
        for (Entry entry : entries) {
            if (entry.host != null) {
                try {
                    entry.host.sendHome();
                } catch (RuntimeException ignored) {
                }
            }
        }
    }

    @Override
    public void invalidateTaskResolution() {
        for (Entry entry : entries) {
            if (entry.host != null) {
                entry.host.invalidateTaskResolution();
            }
        }
    }

    @Override
    public void closeApp(LauncherApp app, Runnable onClosed) {
        closeAll(onClosed);
    }

    /**
     * Kills every app hosted by the layout (remove task + force-stop) and releases the
     * displays. The slot itself is released by the MainActivity after the callback.
     */
    public void closeAll(Runnable onClosed) {
        if (closing) {
            if (onClosed != null) {
                onClosed.run();
            }
            return;
        }
        closing = true;
        pendingStarts.clear();
        activeLaunchOwners.clear();
        List<Entry> closingEntries = new ArrayList<>(entries);
        entries.clear();
        focused = null;
        removeOverlayPreDrawListener();
        for (Entry entry : closingEntries) {
            releaseChrome(entry);
            if (entry.view != null) {
                container.removeView(entry.view);
            }
        }
        if (minimizedDock != null) {
            minimizedDock.release();
            minimizedDock = null;
        }
        if (slotChrome != null) {
            slotChrome.release();
            slotChrome = null;
        }
        slotChromeAttached = false;
        minimizedDockKeys.clear();
        slotMinimizedHidden = false;
        if (closingEntries.isEmpty()) {
            if (onClosed != null) {
                onClosed.run();
            }
            return;
        }
        final int[] pending = {closingEntries.size()};
        for (Entry entry : closingEntries) {
            RootVirtualDisplayHost host = entry.host;
            LauncherApp app = entry.app;
            if (host == null) {
                releasePseudoSlot(entry);
                if (--pending[0] == 0) {
                    finishCloseAll(onClosed);
                }
                continue;
            }
            try {
                host.closeApp(app, () -> {
                    host.release();
                    releasePseudoSlot(entry);
                    if (--pending[0] == 0) {
                        finishCloseAll(onClosed);
                    }
                });
            } catch (RuntimeException e) {
                host.release();
                releasePseudoSlot(entry);
                if (--pending[0] == 0) {
                    finishCloseAll(onClosed);
                }
            }
        }
    }

    private void releasePseudoSlot(Entry entry) {
        if (entry != null && entry.pseudoSlot >= 0) {
            callbacks.releaseLayoutSlot(entry.pseudoSlot);
            entry.pseudoSlot = -1;
        }
    }

    private void finishCloseAll(Runnable onClosed) {
        if (callbacks != null) {
            callbacks.onLayoutAllClosed();
        }
        if (onClosed != null) {
            onClosed.run();
        }
    }

    private void releaseEntry(Entry entry, boolean kill) {
        if (entry == null) {
            return;
        }
        pendingStarts.remove(entry);
        releaseChrome(entry);
        if (entry.view != null) {
            container.removeView(entry.view);
        }
        RootVirtualDisplayHost host = entry.host;
        LauncherApp app = entry.app;
        if (host == null) {
            if (entry.pseudoSlot >= 0) {
                callbacks.releaseLayoutSlot(entry.pseudoSlot);
                entry.pseudoSlot = -1;
            }
            return;
        }
        if (kill) {
            try {
                host.closeApp(app, () -> {
                    host.release();
                    if (entry.pseudoSlot >= 0) {
                        callbacks.releaseLayoutSlot(entry.pseudoSlot);
                        entry.pseudoSlot = -1;
                    }
                });
                return;
            } catch (RuntimeException ignored) {
            }
        }
        host.release();
        if (entry.pseudoSlot >= 0) {
            callbacks.releaseLayoutSlot(entry.pseudoSlot);
            entry.pseudoSlot = -1;
        }
    }

    private void hostFailure() {
        if (callbacks != null) {
            callbacks.onLayoutAllClosed();
        }
    }

    @Override
    public void release() {
        pendingStarts.clear();
        activeLaunchOwners.clear();
        List<Entry> releasing = new ArrayList<>(entries);
        entries.clear();
        focused = null;
        removeOverlayPreDrawListener();
        for (Entry entry : releasing) {
            releaseChrome(entry);
            if (entry.view != null) {
                container.removeView(entry.view);
            }
            if (entry.host != null) {
                entry.host.release();
            }
            if (entry.pseudoSlot >= 0) {
                callbacks.releaseLayoutSlot(entry.pseudoSlot);
                entry.pseudoSlot = -1;
            }
        }
        if (minimizedDock != null) {
            minimizedDock.release();
            minimizedDock = null;
        }
        if (slotChrome != null) {
            slotChrome.release();
            slotChrome = null;
        }
        slotChromeAttached = false;
        minimizedDockKeys.clear();
        layout = null;
    }

    @Override
    public String getUnavailableReason() {
        return "";
    }
}
