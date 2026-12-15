package com.sangluo.onestep.ui.floatingball;

import android.app.Activity;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.IBinder;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.Display;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewParent;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;

import com.sangluo.onestep.MediaNotificationListenerService;
import com.sangluo.onestep.OneStepApplication;
import com.sangluo.onestep.data.settings.OneStepSettings;
import com.sangluo.onestep.feature.notification.NotificationPanelView;
import com.sangluo.onestep.model.LauncherApp;
import com.sangluo.onestep.utils.DeviceUtil;
import com.sangluo.onestep.utils.ExtDisplayUtil;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Owns the floating ball's lifecycle, gesture state machine, ring geometry and
 * action dispatch.
 *
 * <p>Both the ball and the ring live in their own windows: OneStep hosts apps inside
 * {@code SurfaceView}s, and a view added to the activity's hierarchy is covered by those
 * surfaces once an app takes the pane fullscreen. When the "display over other apps"
 * app-op is granted the windows are {@code TYPE_APPLICATION_OVERLAY}, so the ball also
 * stays above apps that open on top of OneStep's display (for example an app started on
 * the virtual screen); otherwise they fall back to attached panels above the activity
 * window, exactly like the main-pane swap control.</p>
 */
public final class FloatingBallController {
    private static final String TAG = "OneStep40_FloatingBall";
    private static final float DEFAULT_Y_RATIO = 0.82f;
    private static final float BALL_EDGE_MARGIN_DP = 8f;
    /** Visible-side inset used when auto-docking is disabled. */
    private static final float FULL_VISIBLE_SIDE_INSET_DP = 8f;
    /** Idle time before the ball slides back to the edge, leaving half of it visible. */
    private static final long AUTO_DOCK_DELAY_MS = 1000L;
    private static final long DOCK_ANIM_MS = 180L;
    private static final long BACK_SWIPE_MAX_DURATION_MS = 500L;
    private static final float BACK_SWIPE_MIN_DISTANCE_DP = 56f;
    /** A quick downward swipe on the ball opens the notification panel. */
    private static final long DOWN_SWIPE_MAX_DURATION_MS = 500L;
    private static final float DOWN_SWIPE_MIN_DISTANCE_DP = 56f;
    private static final long ATTACH_RETRY_MS = 100L;
    private static final long RAISE_THROTTLE_MS = 250L;
    /** Slack around the ring disc that still counts as the expanded area on hover. */
    private static final float HOVER_REGION_SLOP_DP = 8f;
    /** One extra icon ring of tolerance before the pointer counts as having left. */
    private static final float HOVER_REGION_EXTRA_RING_DP =
            2f * FloatingBallLayoutPolicy.ITEM_RADIUS_DP;
    /**
     * Pressing a mouse button makes Android emit a hover exit right before the down
     * event; wait this long so a click is not mistaken for the pointer leaving.
     */
    private static final long HOVER_EXIT_GRACE_MS = 150L;
    /**
     * Side slots with content install their own {@code TYPE_APPLICATION_PANEL} touch
     * shields, which sit above any panel sub-window added earlier and swallow the ball's
     * gestures. Attached-dialog windows sort above panels, so the ball stays clickable
     * even when it overlaps a shrunken slot.
     */
    private static final int SUB_WINDOW_TYPE =
            WindowManager.LayoutParams.TYPE_APPLICATION_ATTACHED_DIALOG;
    private static final int FALLBACK_SUB_WINDOW_TYPE =
            WindowManager.LayoutParams.TYPE_APPLICATION_PANEL;
    /**
     * System alert windows sort above every application window, including apps that open
     * on top of OneStep's own display. Only usable when the "display over other apps"
     * app-op is granted and requires a token-less window.
     */
    private static final int OVERLAY_WINDOW_TYPE =
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY;

    public interface Callbacks {
        boolean isEnabled();

        boolean isDockingEnabled();

        int ballOpacityPercent();

        /** Snapshot of apps currently hosted in OneStep slots, in visual order. */
        List<FloatingBallItem> openedAppItems();

        /** User-configured second-layer apps, already reconciled with the launcher list. */
        List<LauncherApp> pinnedApps();

        Drawable collapsedIcon();

        String collapsedLabel();

        boolean isInteractionBlocked();

        void onFocusSlot(int slot, LauncherApp app);

        /** Sends Back to the currently active main-pane slot. */
        void onBackSwipe();

        void onOpenApp(LauncherApp app);

        void onOpenPicker();

        /** Runs the system smart-sidebar 识屏 (screen recognition). */
        void onScreenOcr();

        /** Kills the app covering OneStep's display, or the active main-slot app. */
        void onKillApp();

        /** Captures the display and opens the screenshot editor. */
        void onScreenshot();

        /** Opens the notification's application inside OneStep. */
        void onOpenNotification(
                MediaNotificationListenerService.NotificationSnapshot notification);

        /** Moves the active app to the background and frees its slot. */
        void onBackgroundApp();

        /** Opens the running-app task manager. */
        void onShowTaskManager();

        /** Opens the note app as a floating window on the HDMI display. */
        void onTakeNote();

        /** Runs the full-screen translation on OneStep's display. */
        void onTranslate();

        /** Toggles "every app launches as a floating window". */
        void onToggleWindowLaunch();

        /** Opens or closes the 高效布局 home page. */
        void onEfficientLayout();

        boolean hasNotificationAccess();

        void onRequestNotificationAccess();

        /** The grouped notification panel window was shown or hidden. */
        void onNotificationPanelChanged(boolean shown);

        void onExpandedChanged(boolean expanded);

        float[] savedPosition();

        void onPositionChanged(float xRatio, float yRatio);
    }

    private enum State {
        IDLE, PRESSED, DRAGGING, EXPANDED, LOCKED
    }

    private enum Layer {
        OPENED, PINNED
    }

    private final Activity activity;
    private final Callbacks callbacks;
    private final float density;
    private final int ballSizePx;
    private final float itemRadiusPx;
    private final float hitSlopPx;
    private final float touchSlopPx;
    private final float relightSlopPx;

    private final Runnable attachRetryRunnable = this::ensureWindows;

    private FloatingBallView ball;
    private FloatingBallOverlayView overlay;
    private WindowManager.LayoutParams ballParams;
    private WindowManager.LayoutParams overlayParams;
    private boolean ballWindowAttached;
    private boolean overlayWindowAttached;
    /** True while the ball window is a system overlay rather than a panel sub-window. */
    private boolean ballUsesSystemOverlay;
    private boolean attached;
    private boolean suppressed;

    private State state = State.IDLE;
    private Layer layer = Layer.OPENED;

    private float downRawX;
    private float downRawY;
    private long downEventTime;
    private float lastRawX;
    private float lastRawY;
    private float relightAnchorX;
    private float relightAnchorY;
    private boolean relightPending;
    /** While true the highlight is pointer-driven: no haptics, no dwell switching. */
    private boolean hoverHighlighting;
    /** Pointer currently rests inside the expanded ring / satellite area. */
    private boolean hoverInsideRing;
    /** True between an overlay ACTION_DOWN and its UP/CANCEL. */
    private boolean overlayPointerDown;
    private Runnable hoverExitCollapseRunnable;

    private List<FloatingBallItem> ringItems = Collections.emptyList();
    private float[] ringCenters = new float[0];
    private int highlightIndex = -1;
    /** Screen-positioned 识屏 control, drawn on the switch's horizontal line. */
    private boolean ocrHighlighted;
    private float ocrCenterX;
    private float ocrCenterY;
    private boolean killHighlighted;
    private float killCenterX;
    private float killCenterY;
    /** Screen-positioned screenshot control, above the screen-recognition control. */
    private boolean screenshotHighlighted;
    private float screenshotCenterX;
    private float screenshotCenterY;
    /** Screen-positioned notification control, below the screen-recognition control. */
    private boolean notificationHighlighted;
    private float notificationCenterX;
    private float notificationCenterY;
    /** Screen-positioned 放入后台 control, above the kill control. */
    private boolean backgroundActionHighlighted;
    private float backgroundActionCenterX;
    private float backgroundActionCenterY;
    /** Screen-positioned 高效布局 control, above the 放入后台 control. */
    private boolean efficientLayoutHighlighted;
    private float efficientLayoutCenterX;
    private float efficientLayoutCenterY;
    /** Screen-positioned 任务管理 control, below the kill control. */
    private boolean taskManagerHighlighted;
    private float taskManagerCenterX;
    private float taskManagerCenterY;
    /** Screen-positioned 记笔记 control, between 任务管理 and 通知. */
    private boolean noteHighlighted;
    private float noteCenterX;
    private float noteCenterY;
    /** Screen-positioned 翻译 control, above 记笔记. */
    private boolean translateHighlighted;
    private float translateCenterX;
    private float translateCenterY;
    /** Screen-positioned 小窗启动 control, left of 截图. */
    private boolean windowLaunchHighlighted;
    private float windowLaunchCenterX;
    private float windowLaunchCenterY;
    private boolean windowLaunchEnabled;

    private final MediaNotificationListenerService.NotificationUpdateListener
            notificationUpdateListener = this::onNotificationsChanged;

    private NotificationPanelView notificationPanel;
    private WindowManager.LayoutParams notificationPanelParams;
    private boolean notificationPanelAttached;
    private boolean notificationPanelShown;

    private float positionYRatio = DEFAULT_Y_RATIO;
    private boolean dockedRight = true;
    private boolean docked = true;
    private ValueAnimator dockAnimator;
    private Runnable autoDockRunnable;
    private long lastRaiseUptime;

    private Runnable longPressRunnable;
    private Runnable dwellRunnable;
    private Runnable lockTimeoutRunnable;

    public FloatingBallController(Activity activity, Callbacks callbacks) {
        this.activity = activity;
        this.callbacks = callbacks;
        this.density = activity.getResources().getDisplayMetrics().density;
        this.ballSizePx = dp(OneStepSettings.FLOATING_BALL_SIZE_DP);
        this.itemRadiusPx = dp(FloatingBallLayoutPolicy.ITEM_RADIUS_DP);
        this.hitSlopPx = dp(FloatingBallLayoutPolicy.HIT_SLOP_DP);
        // The system slop is a floor; the policy value is the design intent.
        this.touchSlopPx = Math.max(dp(FloatingBallGesturePolicy.TOUCH_SLOP_DP),
                ViewConfiguration.get(activity).getScaledTouchSlop());
        this.relightSlopPx = dp(FloatingBallGesturePolicy.RELIGHT_SLOP_DP);
    }

    // --------------------------------------------------------------- lifecycle

    public void attach() {
        if (attached) {
            return;
        }
        attached = true;
        float[] saved = callbacks.savedPosition();
        if (saved != null && saved.length == 2) {
            dockedRight = saved[0] >= 0.5f;
            positionYRatio = saved[1];
        }
        ball = new FloatingBallView(activity);
        ball.setAlpha(opacityAlpha());
        ball.setBallTouchListener(this::onBallTouch);
        ball.setBallHoverListener(this::onBallHover);
        ballParams = createBallParams();
        overlay = new FloatingBallOverlayView(activity);
        overlay.setVisibility(View.GONE);
        overlay.setTouchListener(this::onOverlayTouch);
        overlay.setHoverListener(this::onOverlayHover);
        overlayParams = createOverlayParams();
        MediaNotificationListenerService.addNotificationUpdateListener(
                notificationUpdateListener);
        refresh();
        onSettingsChanged();
    }

    public void detach() {
        attached = false;
        cancelAutoDock();
        cancelDockAnimation();
        cancelLongPress();
        cancelDwell();
        cancelLockTimeout();
        cancelHoverExitCollapse();
        MediaNotificationListenerService.removeNotificationUpdateListener(
                notificationUpdateListener);
        notificationPanelShown = false;
        removeNotificationPanelWindow();
        notificationPanel = null;
        notificationPanelParams = null;
        removeBallWindow();
        removeOverlayWindow();
        activity.getWindow().getDecorView().removeCallbacks(attachRetryRunnable);
        ball = null;
        overlay = null;
        state = State.IDLE;
        hoverInsideRing = false;
    }

    private void ensureWindows() {
        if (!attached || suppressed || !callbacks.isEnabled()) {
            return;
        }
        View decor = activity.getWindow().getDecorView();
        IBinder token = decor.getWindowToken();
        if (token == null || !decor.isAttachedToWindow()) {
            decor.removeCallbacks(attachRetryRunnable);
            decor.postDelayed(attachRetryRunnable, ATTACH_RETRY_MS);
            return;
        }
        if (ball != null && !ballWindowAttached) {
            boolean allowOverlay = preferSystemOverlay();
            ballUsesSystemOverlay = allowOverlay;
            ballParams.token = allowOverlay ? null : token;
            applyBallPosition();
            if (!addSubWindow(ball, ballParams, "ball", token, allowOverlay)) {
                decor.removeCallbacks(attachRetryRunnable);
                decor.postDelayed(attachRetryRunnable, ATTACH_RETRY_MS);
                return;
            }
            ballWindowAttached = true;
            ballUsesSystemOverlay = ballParams.type == OVERLAY_WINDOW_TYPE;
            if (ballUsesSystemOverlay != allowOverlay) {
                // The overlay was rejected and the panel fallback has a different
                // coordinate origin, so redo the position with the resolved mode.
                applyBallPosition();
            }
        }
        if (overlay != null && !overlayWindowAttached) {
            // Keep the ring in the same window family as the ball: a panel ring below a
            // covering app would be invisible even while the overlay ball stays usable.
            boolean allowOverlay = ballUsesSystemOverlay;
            overlayParams.token = allowOverlay ? null : token;
            if (addSubWindow(overlay, overlayParams, "ring", token, allowOverlay)) {
                overlayWindowAttached = true;
            }
        }
    }

    /**
     * Adds a floating-ball window. Prefers a system alert overlay so the ball stays above
     * any app covering OneStep's display, then falls back to sub-windows of the activity
     * (above the panel shields, then a plain panel).
     */
    private boolean addSubWindow(View view, WindowManager.LayoutParams params, String name,
                                 IBinder token, boolean allowOverlay) {
        if (allowOverlay) {
            params.type = OVERLAY_WINDOW_TYPE;
            params.token = null;
            try {
                activity.getWindowManager().addView(view, params);
                return true;
            } catch (RuntimeException e) {
                Log.w(TAG, "Unable to attach floating ball " + name + " as system overlay: "
                        + e.getClass().getSimpleName());
            }
        }
        params.type = SUB_WINDOW_TYPE;
        params.token = token;
        try {
            activity.getWindowManager().addView(view, params);
            return true;
        } catch (RuntimeException e) {
            Log.w(TAG, "Unable to attach floating ball " + name + " as "
                    + SUB_WINDOW_TYPE + ": " + e.getClass().getSimpleName());
        }
        params.type = FALLBACK_SUB_WINDOW_TYPE;
        try {
            activity.getWindowManager().addView(view, params);
            return true;
        } catch (RuntimeException e) {
            Log.w(TAG, "Unable to attach floating ball " + name + ": "
                    + e.getClass().getSimpleName());
            return false;
        }
    }

    /** System alert windows need the user-visible "display over other apps" app-op. */
    private boolean preferSystemOverlay() {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                && Settings.canDrawOverlays(activity);
    }

    private WindowManager.LayoutParams createBallParams() {
        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                ballSizePx,
                ballSizePx,
                SUB_WINDOW_TYPE,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.START;
        params.setTitle("OneStep floating ball");
        return params;
    }

    private WindowManager.LayoutParams createOverlayParams() {
        DisplayMetrics metrics = screenMetrics();
        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                metrics.widthPixels,
                metrics.heightPixels,
                SUB_WINDOW_TYPE,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.START;
        params.setTitle("OneStep floating ball ring");
        return params;
    }

    private void removeBallWindow() {
        if (!ballWindowAttached || ball == null) {
            ballWindowAttached = false;
            return;
        }
        try {
            activity.getWindowManager().removeViewImmediate(ball);
        } catch (IllegalArgumentException ignored) {
        }
        ballWindowAttached = false;
    }

    private void removeOverlayWindow() {
        if (!overlayWindowAttached || overlay == null) {
            overlayWindowAttached = false;
            return;
        }
        try {
            activity.getWindowManager().removeViewImmediate(overlay);
        } catch (IllegalArgumentException ignored) {
        }
        overlayWindowAttached = false;
    }

    /** Re-reads slot state; only touches the ball while collapsed. */
    public void refresh() {
        if (!attached || ball == null) {
            return;
        }
        if (!callbacks.isEnabled() || suppressed) {
            collapse();
            cancelAutoDock();
            cancelDockAnimation();
            docked = callbacks.isDockingEnabled();
            removeBallWindow();
            return;
        }
        ensureWindows();
        ball.setIcon(callbacks.collapsedIcon());
        ball.setContentLabel(callbacks.collapsedLabel());
        ball.setAlpha(opacityAlpha());
        ball.setBadgeCount(callbacks.openedAppItems().size());
        ball.setUnreadBadgeCount(MediaNotificationListenerService.getUnreadCount());
        if (state == State.IDLE && (dockAnimator == null || !dockAnimator.isRunning())) {
            applyBallPosition();
        }
    }

    /** Ball bounds in screen coordinates, or {@code null} while it has no window. */
    public Rect ballScreenRect() {
        if (ball == null || !ballWindowAttached || ball.getWidth() <= 0) {
            return null;
        }
        int[] location = new int[2];
        ball.getLocationOnScreen(location);
        return new Rect(location[0], location[1],
                location[0] + ball.getWidth(), location[1] + ball.getHeight());
    }

    /**
     * Re-attaches the ball (and ring) windows so they sort above windows added later.
     *
     * <p>Sub-windows of the same parent are stacked by insertion order, not by type:
     * the side-slot touch shields are created lazily and would otherwise bury the ball.
     * Only done while idle, since removing the window would cancel an active gesture.</p>
     */
    public void raise() {
        raise(false);
    }

    /**
     * Re-attaches the ball so it sorts above windows added later, such as the floating
     * windows. System-alert overlays are re-added too: same-uid overlays are stacked by
     * insertion order, so re-adding is what puts the ball back on top.
     *
     * @param force skip the idle/throttle guards when a window just appeared above the ball
     */
    public void raise(boolean force) {
        if (!attached || ball == null || !ballWindowAttached
                || suppressed || notificationPanelShown || !callbacks.isEnabled()) {
            return;
        }
        if (state != State.IDLE && state != State.LOCKED) {
            return;
        }
        long now = SystemClock.uptimeMillis();
        if (!force && now - lastRaiseUptime < RAISE_THROTTLE_MS) {
            return;
        }
        lastRaiseUptime = now;
        cancelDockAnimation();
        WindowManager windowManager = activity.getWindowManager();
        try {
            windowManager.removeViewImmediate(ball);
        } catch (RuntimeException ignored) {
        }
        ballWindowAttached = false;
        if (overlayWindowAttached && overlay != null) {
            try {
                windowManager.removeViewImmediate(overlay);
            } catch (RuntimeException ignored) {
            }
            overlayWindowAttached = false;
        }
        ensureWindows();
    }

    /** Temporarily hides the ball, e.g. while a modal dialog owns the screen. */
    public void setSuppressed(boolean suppressed) {
        if (this.suppressed == suppressed) {
            return;
        }
        this.suppressed = suppressed;
        if (suppressed) {
            hideNotificationPanel();
        }
        refresh();
    }

    /** Apply the latest persisted visual and docking settings immediately. */
    public void onSettingsChanged() {
        if (ball == null) {
            return;
        }
        ball.setAlpha(opacityAlpha());
        boolean shouldDock = callbacks.isDockingEnabled();
        if (!shouldDock) {
            cancelAutoDock();
            cancelDockAnimation();
            docked = false;
            setBallWindowPosition(fullVisibleLeft(), ballTop(), false);
        } else if (state == State.IDLE) {
            if (docked) {
                applyBallPosition();
            } else {
                scheduleAutoDock();
            }
        }
    }

    private float opacityAlpha() {
        int opacity = Math.max(OneStepSettings.FLOATING_BALL_OPACITY_MIN,
                Math.min(OneStepSettings.FLOATING_BALL_OPACITY_MAX,
                        callbacks.ballOpacityPercent()));
        return opacity / 100f;
    }

    public boolean isTouchOnBall(float rawX, float rawY) {
        if (ball == null || !ballWindowAttached || ball.getWidth() <= 0) {
            return false;
        }
        int[] location = new int[2];
        ball.getLocationOnScreen(location);
        return rawX >= location[0] && rawX <= location[0] + ball.getWidth()
                && rawY >= location[1] && rawY <= location[1] + ball.getHeight();
    }

    public boolean isExpanded() {
        return state == State.EXPANDED || state == State.LOCKED;
    }

    public void collapse() {
        if (state == State.IDLE) {
            return;
        }
        boolean wasExpanded = isExpanded();
        boolean wasDragging = state == State.DRAGGING;
        cancelLongPress();
        cancelDwell();
        cancelLockTimeout();
        cancelHoverExitCollapse();
        state = State.IDLE;
        hoverInsideRing = false;
        overlayPointerDown = false;
        highlightIndex = -1;
        ocrHighlighted = false;
        killHighlighted = false;
        screenshotHighlighted = false;
        notificationHighlighted = false;
        backgroundActionHighlighted = false;
        efficientLayoutHighlighted = false;
        taskManagerHighlighted = false;
        noteHighlighted = false;
        translateHighlighted = false;
        windowLaunchHighlighted = false;
        if (overlay != null) {
            setOverlayInteractive(false);
            overlay.setHighlight(-1);
            overlay.setOcrHighlighted(false);
            overlay.setKillHighlighted(false);
            overlay.setScreenshotHighlighted(false);
            overlay.setNotificationHighlighted(false);
            overlay.setBackgroundActionHighlighted(false);
            overlay.setEfficientLayoutHighlighted(false);
            overlay.setTaskManagerHighlighted(false);
            overlay.setNoteHighlighted(false);
            overlay.setTranslateHighlighted(false);
            overlay.setWindowLaunchHighlighted(false);
            overlay.playCollapse();
        }
        if (ball != null) {
            ball.setPressed(false);
        }
        if (wasDragging) {
            snapToSide();
        }
        if (wasExpanded) {
            callbacks.onExpandedChanged(false);
        }
        scheduleAutoDock();
    }

    /**
     * Hides the ball and ring immediately so neither is composed into a screenshot. The
     * caller must invoke {@link #restoreAfterScreenshot()} when editing finishes.
     */
    public void hideForScreenshot() {
        if (!attached) {
            return;
        }
        boolean wasExpanded = isExpanded();
        cancelLongPress();
        cancelDwell();
        cancelLockTimeout();
        cancelAutoDock();
        cancelDockAnimation();
        state = State.IDLE;
        hoverInsideRing = false;
        highlightIndex = -1;
        ocrHighlighted = false;
        killHighlighted = false;
        screenshotHighlighted = false;
        hideNotificationPanel();
        if (overlay != null) {
            setOverlayInteractive(false);
            overlay.setHighlight(-1);
            overlay.setOcrHighlighted(false);
            overlay.setKillHighlighted(false);
            overlay.setScreenshotHighlighted(false);
            overlay.setNotificationHighlighted(false);
            overlay.setBackgroundActionHighlighted(false);
            overlay.setEfficientLayoutHighlighted(false);
            overlay.setTaskManagerHighlighted(false);
            overlay.setNoteHighlighted(false);
            overlay.setTranslateHighlighted(false);
            overlay.setWindowLaunchHighlighted(false);
            overlay.setEfficientLayoutHighlighted(false);
        }
        setSuppressed(true);
        if (overlay != null) {
            overlay.setVisibility(View.GONE);
        }
        removeOverlayWindow();
        removeBallWindow();
        if (wasExpanded) {
            callbacks.onExpandedChanged(false);
        }
    }

    /** Re-attaches the ball after the screenshot editor closes. */
    public void restoreAfterScreenshot() {
        if (!attached) {
            return;
        }
        setSuppressed(false);
    }

    // ----------------------------------------------------------- notifications

    /** Opens the grouped notification panel, collapsing the ring first. */
    public void showNotificationPanel() {
        if (!attached || suppressed || !callbacks.isEnabled()) {
            return;
        }
        collapse();
        ensureWindows();
        if (notificationPanel == null) {
            notificationPanel = new NotificationPanelView(activity);
            notificationPanel.setCallbacks(new NotificationPanelView.Callbacks() {
                @Override
                public void onClose() {
                    hideNotificationPanel();
                }

                @Override
                public void onOpenNotification(
                        MediaNotificationListenerService.NotificationSnapshot notification) {
                    hideNotificationPanel();
                    callbacks.onOpenNotification(notification);
                }

                @Override
                public void onDismissNotification(
                        MediaNotificationListenerService.NotificationSnapshot notification) {
                    MediaNotificationListenerService.dismissNotification(notification.key);
                }

                @Override
                public void onDismissApp(String packageName) {
                    MediaNotificationListenerService.dismissNotificationsForPackage(packageName);
                }

                @Override
                public void onDismissAll() {
                    MediaNotificationListenerService.dismissAllNotifications();
                }

                @Override
                public void onRequestAccess() {
                    callbacks.onRequestNotificationAccess();
                }

                @Override
                public boolean hasNotificationAccess() {
                    return callbacks.hasNotificationAccess();
                }
            });
            notificationPanelParams = createNotificationPanelParams();
        }
        notificationPanel.setContent(MediaNotificationListenerService.getNotifications(),
                callbacks.hasNotificationAccess());
        if (!notificationPanelAttached) {
            IBinder token = activity.getWindow().getDecorView().getWindowToken();
            if (token == null) {
                return;
            }
            boolean allowOverlay = ballUsesSystemOverlay;
            notificationPanelParams.token = allowOverlay ? null : token;
            if (!addSubWindow(notificationPanel, notificationPanelParams,
                    "notification panel", token, allowOverlay)) {
                return;
            }
            notificationPanelAttached = true;
        }
        if (!notificationPanelShown) {
            notificationPanelShown = true;
            notificationPanel.playShow();
            callbacks.onNotificationPanelChanged(true);
            Log.d(TAG, "show notification panel");
        }
        if (callbacks.hasNotificationAccess()) {
            if (!MediaNotificationListenerService.isConnected()) {
                // The listener can be enabled but unbound right after an APK update or a
                // reboot; ask the activity to rebind before the user sees an empty list.
                callbacks.onRequestNotificationAccess();
            }
            MediaNotificationListenerService.markAllSeen();
        }
    }

    public boolean isNotificationPanelShown() {
        return notificationPanelShown;
    }

    public void hideNotificationPanel() {
        if (!notificationPanelShown) {
            return;
        }
        notificationPanelShown = false;
        removeNotificationPanelWindow();
        if (notificationPanel != null) {
            notificationPanel.setVisibility(View.GONE);
        }
        Log.d(TAG, "hide notification panel");
        callbacks.onNotificationPanelChanged(false);
        scheduleAutoDock();
    }

    /** Re-reads the notification list while the panel (or its badge) is visible. */
    public void refreshNotificationPanel() {
        if (notificationPanel == null) {
            return;
        }
        notificationPanel.setContent(MediaNotificationListenerService.getNotifications(),
                callbacks.hasNotificationAccess());
    }

    private void onNotificationsChanged() {
        activity.runOnUiThread(() -> {
            if (!attached) {
                return;
            }
            if (ball != null) {
                ball.setUnreadBadgeCount(MediaNotificationListenerService.getUnreadCount());
            }
            if (notificationPanelShown && notificationPanel != null) {
                refreshNotificationPanel();
                MediaNotificationListenerService.markAllSeen();
            }
        });
    }

    private WindowManager.LayoutParams createNotificationPanelParams() {
        DisplayMetrics metrics = screenMetrics();
        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                metrics.widthPixels,
                metrics.heightPixels,
                SUB_WINDOW_TYPE,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.START;
        params.setTitle("OneStep notification panel");
        return params;
    }

    private void removeNotificationPanelWindow() {
        if (!notificationPanelAttached || notificationPanel == null) {
            notificationPanelAttached = false;
            return;
        }
        try {
            activity.getWindowManager().removeViewImmediate(notificationPanel);
        } catch (IllegalArgumentException ignored) {
        }
        notificationPanelAttached = false;
    }

    // ---------------------------------------------------------------- gestures

    private boolean onBallTouch(FloatingBallView view, MotionEvent event) {
        if (!callbacks.isEnabled()) {
            return false;
        }
        float rawX = event.getRawX();
        float rawY = event.getRawY();
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (state != State.IDLE) {
                    return true;
                }
                downRawX = rawX;
                downRawY = rawY;
                downEventTime = event.getEventTime();
                lastRawX = rawX;
                lastRawY = rawY;
                state = State.PRESSED;
                undock();
                view.setPressed(true);
                ViewParent parent = view.getParent();
                if (parent != null) {
                    parent.requestDisallowInterceptTouchEvent(true);
                }
                scheduleLongPress();
                return true;
            case MotionEvent.ACTION_MOVE:
                lastRawX = rawX;
                lastRawY = rawY;
                handleMove(rawX, rawY);
                return true;
            case MotionEvent.ACTION_UP:
                lastRawX = rawX;
                lastRawY = rawY;
                handleUp(rawX, rawY);
                return true;
            case MotionEvent.ACTION_CANCEL:
            case MotionEvent.ACTION_POINTER_DOWN:
                collapse();
                return true;
            default:
                return true;
        }
    }

    /**
     * Mouse hover: resting the pointer on the ball opens the ring like a tap does.
     * While the pointer stays inside the ring the idle timeout is suspended; once the
     * pointer leaves the ring the menu folds away immediately.
     */
    private void onBallHover(boolean hovered) {
        if (!callbacks.isEnabled() || suppressed) {
            return;
        }
        if (hovered) {
            if (state == State.IDLE && overlayWindowAttached
                    && !callbacks.isInteractionBlocked()) {
                expand(true, false);
            }
            // The pointer is on the ball, which is the centre of the expanded area.
            hoverInsideRing = true;
            cancelLockTimeout();
        } else if (isExpanded() && !hoverInsideRing) {
            // Pointer-driven expansion folds away the moment the pointer leaves.
            collapse();
        }
    }

    private void onOverlayHover(FloatingBallOverlayView view, MotionEvent event) {
        if (!isExpanded()) {
            return;
        }
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_HOVER_ENTER:
            case MotionEvent.ACTION_HOVER_MOVE:
                cancelHoverExitCollapse();
                hoverHighlighting = true;
                updateHighlightAt(event.getRawX(), event.getRawY());
                hoverHighlighting = false;
                hoverInsideRing = isWithinExpandedRegion(
                        event.getRawX(), event.getRawY());
                if (hoverInsideRing) {
                    cancelLockTimeout();
                } else {
                    // The pointer left the menu: fold it away immediately.
                    collapse();
                }
                break;
            case MotionEvent.ACTION_HOVER_EXIT:
                hoverInsideRing = false;
                clearHoverHighlight();
                if (!overlayPointerDown) {
                    scheduleHoverExitCollapse();
                }
                break;
            default:
                break;
        }
    }

    /**
     * True while the pointer rests on the ball, inside the icon ring plus one extra
     * ring of tolerance, or on one of the satellite controls.
     */
    private boolean isWithinExpandedRegion(float rawX, float rawY) {
        if (overlay == null || !overlayWindowAttached) {
            return false;
        }
        int[] location = new int[2];
        overlay.getLocationOnScreen(location);
        float x = rawX - location[0];
        float y = rawY - location[1];
        float[] geometry = computeGeometry();
        float ringRadius = geometry[2] + itemRadiusPx
                + dp(HOVER_REGION_EXTRA_RING_DP) + dp(HOVER_REGION_SLOP_DP);
        if (distanceSquared(x, y, geometry[0], geometry[1]) <= ringRadius * ringRadius) {
            return true;
        }
        float threshold = itemRadiusPx + hitSlopPx;
        return isNear(x, y, ocrCenterX, ocrCenterY, threshold)
                || isNear(x, y, killCenterX, killCenterY, threshold)
                || isNear(x, y, screenshotCenterX, screenshotCenterY, threshold)
                || isNear(x, y, notificationCenterX, notificationCenterY, threshold)
                || isNear(x, y, backgroundActionCenterX, backgroundActionCenterY, threshold)
                || isNear(x, y, efficientLayoutCenterX, efficientLayoutCenterY, threshold)
                || isNear(x, y, taskManagerCenterX, taskManagerCenterY, threshold)
                || isNear(x, y, noteCenterX, noteCenterY, threshold)
                || isNear(x, y, translateCenterX, translateCenterY, threshold)
                || isNear(x, y, windowLaunchCenterX, windowLaunchCenterY, threshold);
    }

    private static boolean isNear(float x, float y, float centerX, float centerY,
                                  float radius) {
        return distanceSquared(x, y, centerX, centerY) <= radius * radius;
    }

    /** Folds the ring away just after the pointer leaves, unless a press came first. */
    private void scheduleHoverExitCollapse() {
        cancelHoverExitCollapse();
        if (ball == null) {
            collapse();
            return;
        }
        hoverExitCollapseRunnable = () -> {
            hoverExitCollapseRunnable = null;
            if (isExpanded() && !hoverInsideRing) {
                collapse();
            }
        };
        ball.postDelayed(hoverExitCollapseRunnable, HOVER_EXIT_GRACE_MS);
    }

    private void cancelHoverExitCollapse() {
        if (hoverExitCollapseRunnable != null && ball != null) {
            ball.removeCallbacks(hoverExitCollapseRunnable);
        }
        hoverExitCollapseRunnable = null;
    }

    /** Clears the pointer highlight without the touch-mode haptics. */
    private void clearHoverHighlight() {
        hoverHighlighting = true;
        setOcrHighlighted(false);
        setKillHighlighted(false);
        setScreenshotHighlighted(false);
        setNotificationHighlighted(false);
        setBackgroundActionHighlighted(false);
        setEfficientLayoutHighlighted(false);
        setTaskManagerHighlighted(false);
        setNoteHighlighted(false);
        setTranslateHighlighted(false);
        setWindowLaunchHighlighted(false);
        setHighlight(-1);
        hoverHighlighting = false;
    }

    private void handleMove(float rawX, float rawY) {
        switch (state) {
            case PRESSED:
                if (!FloatingBallGesturePolicy.shouldStartLongPress(
                        rawX - downRawX, rawY - downRawY, touchSlopPx)) {
                    cancelLongPress();
                    state = State.DRAGGING;
                    moveBallTo(rawX, rawY);
                }
                break;
            case DRAGGING:
                moveBallTo(rawX, rawY);
                break;
            case EXPANDED:
            case LOCKED:
                updateHighlightAt(rawX, rawY);
                break;
            default:
                break;
        }
    }

    private void handleUp(float rawX, float rawY) {
        float dx = rawX - downRawX;
        float dy = rawY - downRawY;
        long duration = Math.max(0L, SystemClock.uptimeMillis() - downEventTime);
        if (dy >= dp(DOWN_SWIPE_MIN_DISTANCE_DP)
                && Math.abs(dy) >= Math.abs(dx) * 1.25f
                && duration <= DOWN_SWIPE_MAX_DURATION_MS
                && (state == State.PRESSED || state == State.DRAGGING)) {
            cancelLongPress();
            cancelAutoDock();
            state = State.IDLE;
            docked = false;
            if (ball != null) {
                ball.setPressed(false);
                ball.performHapticFeedback(HapticFeedbackConstants.CONFIRM);
            }
            Log.d(TAG, "ball swipe down: open notifications");
            snapToSide();
            scheduleAutoDock();
            showNotificationPanel();
            return;
        }
        if (dx <= -dp(BACK_SWIPE_MIN_DISTANCE_DP)
                && Math.abs(dx) >= Math.abs(dy) * 1.25f
                && duration <= BACK_SWIPE_MAX_DURATION_MS
                && (state == State.PRESSED || state == State.DRAGGING)) {
            cancelLongPress();
            cancelAutoDock();
            state = State.IDLE;
            docked = false;
            if (ball != null) {
                ball.setPressed(false);
                ball.performHapticFeedback(HapticFeedbackConstants.CONFIRM);
            }
            callbacks.onBackSwipe();
            snapToSide();
            scheduleAutoDock();
            return;
        }
        switch (state) {
            case PRESSED:
                // Plain tap: open the ring in click-to-select mode.
                resetPressed();
                expand(true);
                break;
            case DRAGGING:
                moveBallTo(rawX, rawY);
                finishDrag();
                break;
            case EXPANDED:
            case LOCKED:
                if (FloatingBallGesturePolicy.isWithinSlop(
                        rawX - downRawX, rawY - downRawY, touchSlopPx)) {
                    collapse();
                    break;
                }
                updateHighlightAt(rawX, rawY);
                if (screenshotHighlighted) {
                    collapse();
                    callbacks.onScreenshot();
                } else if (killHighlighted) {
                    collapse();
                    callbacks.onKillApp();
                } else if (ocrHighlighted) {
                    collapse();
                    callbacks.onScreenOcr();
                } else if (notificationHighlighted) {
                    collapse();
                    showNotificationPanel();
                } else if (backgroundActionHighlighted) {
                    collapse();
                    callbacks.onBackgroundApp();
                } else if (efficientLayoutHighlighted) {
                    collapse();
                    callbacks.onEfficientLayout();
                } else if (taskManagerHighlighted) {
                    collapse();
                    callbacks.onShowTaskManager();
                } else if (noteHighlighted) {
                    collapse();
                    callbacks.onTakeNote();
                } else if (translateHighlighted) {
                    collapse();
                    callbacks.onTranslate();
                } else if (windowLaunchHighlighted) {
                    collapse();
                    callbacks.onToggleWindowLaunch();
                } else if (highlightIndex >= 0) {
                    execute(highlightIndex);
                } else {
                    collapse();
                }
                break;
            default:
                break;
        }
    }

    private void scheduleLongPress() {
        cancelLongPress();
        longPressRunnable = () -> {
            longPressRunnable = null;
            if (state != State.PRESSED) {
                return;
            }
            if (callbacks.isInteractionBlocked()) {
                collapse();
                return;
            }
            expand(false);
        };
        if (ball != null) {
            ball.postDelayed(longPressRunnable,
                    FloatingBallGesturePolicy.LONG_PRESS_TIMEOUT_MS);
        }
    }

    /** Display that hosts this OneStep window (virtual display or HDMI). */
    private int activityDisplayId() {
        Display display = activity != null
                ? activity.getWindowManager().getDefaultDisplay() : null;
        return display == null ? Display.DEFAULT_DISPLAY : display.getDisplayId();
    }

    private void cancelLongPress() {
        if (longPressRunnable != null && ball != null) {
            ball.removeCallbacks(longPressRunnable);
        }
        longPressRunnable = null;
    }

    private void resetPressed() {
        cancelLongPress();
        state = State.IDLE;
        if (ball != null) {
            ball.setPressed(false);
        }
    }

    private void expand(boolean locked) {
        expand(locked, true);
    }

    private void expand(boolean locked, boolean haptic) {
        int displayId = activityDisplayId();
        Boolean b = ExtDisplayUtil.judgeIsExternal(OneStepApplication.getContext(), displayId);
        DeviceUtil.ensureLocalImePolicy(displayId);
        if (isExpanded() || overlay == null) {
            return;
        }
        if (callbacks.isInteractionBlocked() || !overlayWindowAttached) {
            scheduleAutoDock();
            return;
        }
        layer = initialLayer();
        state = locked ? State.LOCKED : State.EXPANDED;
        relightPending = false;
        rebuildRing();
        Log.d(TAG, "expand locked=" + locked + " layer=" + layer
                + " items=" + ringItems.size());
        setOverlayInteractive(locked);
        overlay.playExpand();
        if (locked) {
            scheduleLockTimeout();
        }
        if (haptic && ball != null) {
            ball.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        }
        callbacks.onExpandedChanged(true);
    }

    private Layer initialLayer() {
        return callbacks.openedAppItems().isEmpty() ? Layer.PINNED : Layer.OPENED;
    }

    private void rebuildRing() {
        List<FloatingBallItem> items = new ArrayList<>();
        items.add(FloatingBallItem.layerSwitch());
        if (layer == Layer.OPENED) {
            items.addAll(callbacks.openedAppItems());
        } else {
            Set<String> openedKeys = openedInstanceKeys();
            for (LauncherApp app : callbacks.pinnedApps()) {
                items.add(FloatingBallItem.pinnedApp(app,
                        openedKeys.contains(app.instanceKey())));
            }
            items.add(FloatingBallItem.addButton());
        }
        ringItems = items;
        highlightIndex = -1;
        float[] geometry = computeGeometry();
        ringCenters = FloatingBallLayoutPolicy.computeCenters(
                geometry[0], geometry[1], geometry[2], items.size());
        ocrCenterX = FloatingBallLayoutPolicy.ocrCenterX(ringCenters[0], itemRadiusPx);
        ocrCenterY = FloatingBallLayoutPolicy.ocrCenterY(
                ringCenters[1], itemRadiusPx, screenMetrics().heightPixels);
        ocrHighlighted = false;
        killCenterX = FloatingBallLayoutPolicy.killCenterX(ringCenters[0], itemRadiusPx);
        killCenterY = FloatingBallLayoutPolicy.killCenterY(
                ringCenters[1], itemRadiusPx, screenMetrics().heightPixels);
        killHighlighted = false;
        screenshotCenterX = FloatingBallLayoutPolicy.screenshotCenterX(
                ringCenters[0], itemRadiusPx);
        screenshotCenterY = FloatingBallLayoutPolicy.screenshotCenterY(
                ringCenters[1], itemRadiusPx, screenMetrics().heightPixels);
        screenshotHighlighted = false;
        notificationCenterX = FloatingBallLayoutPolicy.notificationCenterX(
                ringCenters[0], itemRadiusPx);
        notificationCenterY = FloatingBallLayoutPolicy.notificationCenterY(
                ringCenters[1], itemRadiusPx, screenMetrics().heightPixels);
        notificationHighlighted = false;
        backgroundActionCenterX = FloatingBallLayoutPolicy.backgroundCenterX(
                ringCenters[0], itemRadiusPx);
        backgroundActionCenterY = FloatingBallLayoutPolicy.backgroundCenterY(
                ringCenters[1], itemRadiusPx, screenMetrics().heightPixels);
        backgroundActionHighlighted = false;
        efficientLayoutCenterX = FloatingBallLayoutPolicy.efficientLayoutCenterX(
                ringCenters[0], itemRadiusPx);
        efficientLayoutCenterY = FloatingBallLayoutPolicy.efficientLayoutCenterY(
                ringCenters[1], itemRadiusPx, screenMetrics().heightPixels);
        efficientLayoutHighlighted = false;
        taskManagerCenterX = FloatingBallLayoutPolicy.taskManagerCenterX(
                ringCenters[0], itemRadiusPx);
        taskManagerCenterY = FloatingBallLayoutPolicy.taskManagerCenterY(
                ringCenters[1], itemRadiusPx, screenMetrics().heightPixels);
        taskManagerHighlighted = false;
        noteCenterX = FloatingBallLayoutPolicy.noteCenterX(ringCenters[0]);
        noteCenterY = FloatingBallLayoutPolicy.noteCenterY(
                ringCenters[1], itemRadiusPx, screenMetrics().heightPixels);
        noteHighlighted = false;
        translateCenterX = FloatingBallLayoutPolicy.translateCenterX(ringCenters[0]);
        translateCenterY = FloatingBallLayoutPolicy.translateCenterY(
                ringCenters[1], itemRadiusPx, screenMetrics().heightPixels);
        translateHighlighted = false;
        windowLaunchCenterX = FloatingBallLayoutPolicy.windowLaunchCenterX(
                ringCenters[0], itemRadiusPx);
        windowLaunchCenterY = FloatingBallLayoutPolicy.windowLaunchCenterY(
                ringCenters[1], itemRadiusPx, screenMetrics().heightPixels);
        windowLaunchHighlighted = false;
        Log.d(TAG, "ring geometry center=" + ringCenters[0] + "," + ringCenters[1]
                + " radius=" + geometry[2] + " item=" + itemRadiusPx
                + " note=" + noteCenterX + "," + noteCenterY
                + " translate=" + translateCenterX + "," + translateCenterY
                + " windowLaunch=" + windowLaunchCenterX + "," + windowLaunchCenterY);
        overlay.setWindowLaunchEnabled(windowLaunchEnabled);
        overlay.setRing(items, layerLabel(), geometry[0], geometry[1], geometry[2],
                itemRadiusPx);
        overlay.setHighlight(-1);
    }

    private Set<String> openedInstanceKeys() {
        Set<String> keys = new HashSet<>();
        for (FloatingBallItem item : callbacks.openedAppItems()) {
            if (item != null && item.app != null) {
                keys.add(item.instanceKey());
            }
        }
        return keys;
    }

    private String layerLabel() {
        int max = OneStepSettings.MAX_FLOATING_BALL_APPS;
        if (layer == Layer.OPENED) {
            return "已打开 " + callbacks.openedAppItems().size() + "/" + max;
        }
        return "应用 " + callbacks.pinnedApps().size() + "/" + max;
    }

    // --------------------------------------------------------------- geometry

    private DisplayMetrics screenMetrics() {
        DisplayMetrics metrics = new DisplayMetrics();
        activity.getWindowManager().getDefaultDisplay().getRealMetrics(metrics);
        return metrics;
    }

    private void parentLocationOnScreen(int[] out) {
        activity.getWindow().getDecorView().getLocationOnScreen(out);
    }

    /**
     * Origin of the ball window's coordinate space: a system overlay is positioned
     * against the whole display, while a panel is positioned inside its parent window.
     */
    private void windowOriginOnScreen(int[] out) {
        if (ballUsesSystemOverlay) {
            out[0] = 0;
            out[1] = 0;
            return;
        }
        parentLocationOnScreen(out);
    }

    /** Ring centre and radius in screen coordinates: {@code [centerX, centerY, radius]}. */
    private float[] computeGeometry() {
        int[] location = new int[2];
        float ballCenterX = 0f;
        float ballCenterY = 0f;
        if (ball != null && ballWindowAttached) {
            ball.getLocationOnScreen(location);
            ballCenterX = location[0] + ballSizePx / 2f;
            ballCenterY = location[1] + ballSizePx / 2f;
        }
        DisplayMetrics metrics = screenMetrics();
        float available = FloatingBallLayoutPolicy.availableRadius(
                ballCenterX, ballCenterY, metrics.widthPixels, metrics.heightPixels);
        float radiusPx = FloatingBallLayoutPolicy.resolveRadiusDp(available / density) * density;
        float centerX = FloatingBallLayoutPolicy.clampCenterX(
                ballCenterX, metrics.widthPixels, radiusPx);
        float centerY = FloatingBallLayoutPolicy.clampCenterY(
                ballCenterY, metrics.heightPixels, radiusPx);
        return new float[]{centerX, centerY, radiusPx};
    }

    private void updateHighlightAt(float rawX, float rawY) {
        if (relightPending) {
            if (!FloatingBallGesturePolicy.canRelight(rawX - relightAnchorX,
                    rawY - relightAnchorY, relightSlopPx)) {
                return;
            }
            relightPending = false;
        }
        if (overlay == null || !overlayWindowAttached) {
            return;
        }
        int[] location = new int[2];
        overlay.getLocationOnScreen(location);
        float touchX = rawX - location[0];
        float touchY = rawY - location[1];
        int index = FloatingBallLayoutPolicy.hitTest(ringCenters,
                touchX, touchY, itemRadiusPx, hitSlopPx);
        boolean onOcr = isOcrHit(touchX, touchY);
        boolean onKill = isKillHit(touchX, touchY);
        boolean onScreenshot = isScreenshotHit(touchX, touchY);
        boolean onNotification = isNotificationHit(touchX, touchY);
        boolean onBackgroundAction = isBackgroundActionHit(touchX, touchY);
        boolean onEfficientLayout = isEfficientLayoutHit(touchX, touchY);
        boolean onTaskManager = isTaskManagerHit(touchX, touchY);
        boolean onNote = isNoteHit(touchX, touchY);
        boolean onTranslate = isTranslateHit(touchX, touchY);
        boolean onWindowLaunch = isWindowLaunchHit(touchX, touchY);
        if ((onOcr || onKill || onScreenshot || onNotification || onBackgroundAction
                || onEfficientLayout || onTaskManager || onNote || onTranslate
                || onWindowLaunch) && index >= 0) {
            // The satellites sit close to the ring near 12 o'clock; nearest wins.
            float ringDistance = distanceSquared(touchX, touchY,
                    ringCenters[index * 2], ringCenters[index * 2 + 1]);
            onOcr = onOcr && distanceSquared(touchX, touchY,
                    ocrCenterX, ocrCenterY) < ringDistance;
            onKill = onKill && distanceSquared(touchX, touchY,
                    killCenterX, killCenterY) < ringDistance;
            onScreenshot = onScreenshot && distanceSquared(touchX, touchY,
                    screenshotCenterX, screenshotCenterY) < ringDistance;
            onNotification = onNotification && distanceSquared(touchX, touchY,
                    notificationCenterX, notificationCenterY) < ringDistance;
            onBackgroundAction = onBackgroundAction && distanceSquared(touchX, touchY,
                    backgroundActionCenterX, backgroundActionCenterY) < ringDistance;
            onEfficientLayout = onEfficientLayout && distanceSquared(touchX, touchY,
                    efficientLayoutCenterX, efficientLayoutCenterY) < ringDistance;
            onTaskManager = onTaskManager && distanceSquared(touchX, touchY,
                    taskManagerCenterX, taskManagerCenterY) < ringDistance;
            onNote = onNote && distanceSquared(touchX, touchY,
                    noteCenterX, noteCenterY) < ringDistance;
            onTranslate = onTranslate && distanceSquared(touchX, touchY,
                    translateCenterX, translateCenterY) < ringDistance;
            onWindowLaunch = onWindowLaunch && distanceSquared(touchX, touchY,
                    windowLaunchCenterX, windowLaunchCenterY) < ringDistance;
        }
        if (onOcr || onKill || onScreenshot || onNotification || onBackgroundAction
                || onEfficientLayout || onTaskManager || onNote || onTranslate
                || onWindowLaunch) {
            float bestDistance = Float.MAX_VALUE;
            boolean bestOcr = false;
            boolean bestKill = false;
            boolean bestScreenshot = false;
            boolean bestNotification = false;
            boolean bestBackgroundAction = false;
            boolean bestEfficientLayout = false;
            boolean bestTaskManager = false;
            boolean bestNote = false;
            boolean bestTranslate = false;
            boolean bestWindowLaunch = false;
            if (onOcr) {
                bestDistance = distanceSquared(touchX, touchY, ocrCenterX, ocrCenterY);
                bestOcr = true;
            }
            if (onKill) {
                float distance = distanceSquared(touchX, touchY, killCenterX, killCenterY);
                if (distance < bestDistance) {
                    bestDistance = distance;
                    bestOcr = false;
                    bestKill = true;
                    bestScreenshot = false;
                    bestNotification = false;
                }
            }
            if (onScreenshot) {
                float distance = distanceSquared(
                        touchX, touchY, screenshotCenterX, screenshotCenterY);
                if (distance < bestDistance) {
                    bestDistance = distance;
                    bestOcr = false;
                    bestKill = false;
                    bestScreenshot = true;
                    bestNotification = false;
                    bestBackgroundAction = false;
                    bestTaskManager = false;
                }
            }
            if (onNotification) {
                float distance = distanceSquared(
                        touchX, touchY, notificationCenterX, notificationCenterY);
                if (distance < bestDistance) {
                    bestDistance = distance;
                    bestOcr = false;
                    bestKill = false;
                    bestScreenshot = false;
                    bestNotification = true;
                    bestBackgroundAction = false;
                    bestTaskManager = false;
                }
            }
            if (onBackgroundAction) {
                float distance = distanceSquared(touchX, touchY,
                        backgroundActionCenterX, backgroundActionCenterY);
                if (distance < bestDistance) {
                    bestOcr = false;
                    bestKill = false;
                    bestScreenshot = false;
                    bestNotification = false;
                    bestBackgroundAction = true;
                    bestTaskManager = false;
                }
            }
            if (onEfficientLayout) {
                float distance = distanceSquared(touchX, touchY,
                        efficientLayoutCenterX, efficientLayoutCenterY);
                if (distance < bestDistance) {
                    bestDistance = distance;
                    bestOcr = false;
                    bestKill = false;
                    bestScreenshot = false;
                    bestNotification = false;
                    bestBackgroundAction = false;
                    bestEfficientLayout = true;
                }
            }
            if (onTaskManager) {
                float distance = distanceSquared(touchX, touchY,
                        taskManagerCenterX, taskManagerCenterY);
                if (distance < bestDistance) {
                    bestDistance = distance;
                    bestOcr = false;
                    bestKill = false;
                    bestScreenshot = false;
                    bestNotification = false;
                    bestBackgroundAction = false;
                    bestEfficientLayout = false;
                    bestTaskManager = true;
                }
            }
            if (onNote) {
                float distance = distanceSquared(touchX, touchY, noteCenterX, noteCenterY);
                if (distance < bestDistance) {
                    bestDistance = distance;
                    bestOcr = false;
                    bestKill = false;
                    bestScreenshot = false;
                    bestNotification = false;
                    bestBackgroundAction = false;
                    bestEfficientLayout = false;
                    bestTaskManager = false;
                    bestNote = true;
                }
            }
            if (onTranslate) {
                float distance = distanceSquared(
                        touchX, touchY, translateCenterX, translateCenterY);
                if (distance < bestDistance) {
                    bestDistance = distance;
                    bestOcr = false;
                    bestKill = false;
                    bestScreenshot = false;
                    bestNotification = false;
                    bestBackgroundAction = false;
                    bestEfficientLayout = false;
                    bestTaskManager = false;
                    bestNote = false;
                    bestTranslate = true;
                }
            }
            if (onWindowLaunch) {
                float distance = distanceSquared(
                        touchX, touchY, windowLaunchCenterX, windowLaunchCenterY);
                if (distance < bestDistance) {
                    bestDistance = distance;
                    bestOcr = false;
                    bestKill = false;
                    bestScreenshot = false;
                    bestNotification = false;
                    bestBackgroundAction = false;
                    bestEfficientLayout = false;
                    bestTaskManager = false;
                    bestNote = false;
                    bestTranslate = false;
                    bestWindowLaunch = true;
                }
            }
            onOcr = bestOcr;
            onKill = bestKill;
            onScreenshot = bestScreenshot;
            onNotification = bestNotification;
            onBackgroundAction = bestBackgroundAction;
            onEfficientLayout = bestEfficientLayout;
            onTaskManager = bestTaskManager;
            onNote = bestNote;
            onTranslate = bestTranslate;
            onWindowLaunch = bestWindowLaunch;
            index = -1;
        }
        setOcrHighlighted(onOcr);
        setKillHighlighted(onKill);
        setScreenshotHighlighted(onScreenshot);
        setNotificationHighlighted(onNotification);
        setBackgroundActionHighlighted(onBackgroundAction);
        setEfficientLayoutHighlighted(onEfficientLayout);
        setTaskManagerHighlighted(onTaskManager);
        setNoteHighlighted(onNote);
        setTranslateHighlighted(onTranslate);
        setWindowLaunchHighlighted(onWindowLaunch);
        setHighlight(index);
    }

    private void setHighlight(int index) {
        if (index == highlightIndex) {
            return;
        }
        highlightIndex = index;
        if (overlay != null) {
            overlay.setHighlight(index);
        }
        cancelDwell();
        if (!hoverHighlighting && index == FloatingBallLayoutPolicy.SWITCH_INDEX) {
            scheduleDwell();
        }
        if (!hoverHighlighting && index >= 0 && ball != null) {
            ball.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        }
    }

    private boolean isOcrHit(float touchX, float touchY) {
        float threshold = itemRadiusPx + hitSlopPx;
        return distanceSquared(touchX, touchY, ocrCenterX, ocrCenterY)
                <= threshold * threshold;
    }

    private boolean isKillHit(float touchX, float touchY) {
        float threshold = itemRadiusPx + hitSlopPx;
        return distanceSquared(touchX, touchY, killCenterX, killCenterY)
                <= threshold * threshold;
    }

    private boolean isScreenshotHit(float touchX, float touchY) {
        float threshold = itemRadiusPx + hitSlopPx;
        return distanceSquared(touchX, touchY, screenshotCenterX, screenshotCenterY)
                <= threshold * threshold;
    }

    private boolean isNotificationHit(float touchX, float touchY) {
        float threshold = itemRadiusPx + hitSlopPx;
        return distanceSquared(touchX, touchY, notificationCenterX, notificationCenterY)
                <= threshold * threshold;
    }

    private boolean isBackgroundActionHit(float touchX, float touchY) {
        float threshold = itemRadiusPx + hitSlopPx;
        return distanceSquared(touchX, touchY, backgroundActionCenterX,
                backgroundActionCenterY) <= threshold * threshold;
    }

    private boolean isEfficientLayoutHit(float touchX, float touchY) {
        float threshold = itemRadiusPx + hitSlopPx;
        return distanceSquared(touchX, touchY, efficientLayoutCenterX,
                efficientLayoutCenterY) <= threshold * threshold;
    }

    private boolean isTaskManagerHit(float touchX, float touchY) {
        float threshold = itemRadiusPx + hitSlopPx;
        return distanceSquared(touchX, touchY, taskManagerCenterX,
                taskManagerCenterY) <= threshold * threshold;
    }

    private boolean isNoteHit(float touchX, float touchY) {
        float threshold = itemRadiusPx + hitSlopPx;
        return distanceSquared(touchX, touchY, noteCenterX,
                noteCenterY) <= threshold * threshold;
    }

    private boolean isTranslateHit(float touchX, float touchY) {
        float threshold = itemRadiusPx + hitSlopPx;
        return distanceSquared(touchX, touchY, translateCenterX,
                translateCenterY) <= threshold * threshold;
    }

    private boolean isWindowLaunchHit(float touchX, float touchY) {
        float threshold = itemRadiusPx + hitSlopPx;
        return distanceSquared(touchX, touchY, windowLaunchCenterX,
                windowLaunchCenterY) <= threshold * threshold;
    }

    private void setOcrHighlighted(boolean highlighted) {
        if (ocrHighlighted == highlighted) {
            return;
        }
        ocrHighlighted = highlighted;
        if (overlay != null) {
            overlay.setOcrHighlighted(highlighted);
        }
        if (highlighted) {
            cancelDwell();
            if (!hoverHighlighting && ball != null) {
                ball.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            }
        }
    }

    private void setKillHighlighted(boolean highlighted) {
        if (killHighlighted == highlighted) {
            return;
        }
        killHighlighted = highlighted;
        if (overlay != null) {
            overlay.setKillHighlighted(highlighted);
        }
        if (highlighted) {
            cancelDwell();
            if (!hoverHighlighting && ball != null) {
                ball.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            }
        }
    }

    private void setScreenshotHighlighted(boolean highlighted) {
        if (screenshotHighlighted == highlighted) {
            return;
        }
        screenshotHighlighted = highlighted;
        if (overlay != null) {
            overlay.setScreenshotHighlighted(highlighted);
        }
        if (highlighted) {
            cancelDwell();
            if (!hoverHighlighting && ball != null) {
                ball.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            }
        }
    }

    private void setNotificationHighlighted(boolean highlighted) {
        if (notificationHighlighted == highlighted) {
            return;
        }
        notificationHighlighted = highlighted;
        if (overlay != null) {
            overlay.setNotificationHighlighted(highlighted);
        }
        if (highlighted) {
            cancelDwell();
            if (!hoverHighlighting && ball != null) {
                ball.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            }
        }
    }

    private void setBackgroundActionHighlighted(boolean highlighted) {
        if (backgroundActionHighlighted == highlighted) {
            return;
        }
        backgroundActionHighlighted = highlighted;
        if (overlay != null) {
            overlay.setBackgroundActionHighlighted(highlighted);
        }
        if (highlighted) {
            cancelDwell();
            if (!hoverHighlighting && ball != null) {
                ball.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            }
        }
    }

    private void setEfficientLayoutHighlighted(boolean highlighted) {
        if (efficientLayoutHighlighted == highlighted) {
            return;
        }
        efficientLayoutHighlighted = highlighted;
        if (overlay != null) {
            overlay.setEfficientLayoutHighlighted(highlighted);
        }
        if (highlighted) {
            cancelDwell();
            if (!hoverHighlighting && ball != null) {
                ball.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            }
        }
    }

    private void setTaskManagerHighlighted(boolean highlighted) {
        if (taskManagerHighlighted == highlighted) {
            return;
        }
        taskManagerHighlighted = highlighted;
        if (overlay != null) {
            overlay.setTaskManagerHighlighted(highlighted);
        }
        if (highlighted) {
            cancelDwell();
            if (!hoverHighlighting && ball != null) {
                ball.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            }
        }
    }

    private void setNoteHighlighted(boolean highlighted) {
        if (noteHighlighted == highlighted) {
            return;
        }
        noteHighlighted = highlighted;
        if (overlay != null) {
            overlay.setNoteHighlighted(highlighted);
        }
        if (highlighted) {
            cancelDwell();
            if (!hoverHighlighting && ball != null) {
                ball.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            }
        }
    }

    private void setTranslateHighlighted(boolean highlighted) {
        if (translateHighlighted == highlighted) {
            return;
        }
        translateHighlighted = highlighted;
        if (overlay != null) {
            overlay.setTranslateHighlighted(highlighted);
        }
        if (highlighted) {
            cancelDwell();
            if (!hoverHighlighting && ball != null) {
                ball.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            }
        }
    }

    private void setWindowLaunchHighlighted(boolean highlighted) {
        if (windowLaunchHighlighted == highlighted) {
            return;
        }
        windowLaunchHighlighted = highlighted;
        if (overlay != null) {
            overlay.setWindowLaunchHighlighted(highlighted);
        }
        if (highlighted) {
            cancelDwell();
            if (!hoverHighlighting && ball != null) {
                ball.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            }
        }
    }

    /** Shows the 小窗启动 state on the ball control (enabled uses its accent colour). */
    public void setWindowLaunchEnabled(boolean enabled) {
        if (windowLaunchEnabled == enabled) {
            return;
        }
        windowLaunchEnabled = enabled;
        if (overlay != null) {
            overlay.setWindowLaunchEnabled(enabled);
        }
    }

    private static float distanceSquared(float ax, float ay, float bx, float by) {
        float dx = ax - bx;
        float dy = ay - by;
        return dx * dx + dy * dy;
    }

    private void scheduleDwell() {
        cancelDwell();
        dwellRunnable = () -> {
            dwellRunnable = null;
            if (!isExpanded() || highlightIndex != FloatingBallLayoutPolicy.SWITCH_INDEX) {
                return;
            }
            switchLayer();
        };
        if (ball != null) {
            ball.postDelayed(dwellRunnable, FloatingBallGesturePolicy.SWITCH_DWELL_MS);
        }
    }

    private void cancelDwell() {
        if (dwellRunnable != null && ball != null) {
            ball.removeCallbacks(dwellRunnable);
        }
        dwellRunnable = null;
    }

    private void switchLayer() {
        layer = layer == Layer.OPENED ? Layer.PINNED : Layer.OPENED;
        rebuildRing();
        relightPending = true;
        relightAnchorX = lastRawX;
        relightAnchorY = lastRawY;
        if (ball != null) {
            ball.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
        }
    }

    private void execute(int index) {
        if (index < 0 || index >= ringItems.size()) {
            collapse();
            return;
        }
        FloatingBallItem item = ringItems.get(index);
        Log.d(TAG, "execute " + item.kind + (item.app == null ? "" : " " + item.app.label)
                + " slot=" + item.slot);
        switch (item.kind) {
            case SWITCH:
                switchLayer();
                state = State.LOCKED;
                setOverlayInteractive(true);
                scheduleLockTimeout();
                break;
            case OPENED_APP:
                collapse();
                callbacks.onFocusSlot(item.slot, item.app);
                break;
            case PINNED_APP:
                collapse();
                callbacks.onOpenApp(item.app);
                break;
            case ADD:
                collapse();
                callbacks.onOpenPicker();
                break;
            default:
                collapse();
                break;
        }
    }

    // ------------------------------------------------------------- locked mode

    private boolean onOverlayTouch(FloatingBallOverlayView view, MotionEvent event) {
        if (state != State.LOCKED) {
            return false;
        }
        float rawX = event.getRawX();
        float rawY = event.getRawY();
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                overlayPointerDown = true;
                cancelHoverExitCollapse();
                lastRawX = rawX;
                lastRawY = rawY;
                updateHighlightAt(rawX, rawY);
                resetLockTimeout();
                return true;
            case MotionEvent.ACTION_MOVE:
                lastRawX = rawX;
                lastRawY = rawY;
                updateHighlightAt(rawX, rawY);
                resetLockTimeout();
                return true;
            case MotionEvent.ACTION_UP:
                overlayPointerDown = false;
                lastRawX = rawX;
                lastRawY = rawY;
                updateHighlightAt(rawX, rawY);
                if (screenshotHighlighted) {
                    collapse();
                    callbacks.onScreenshot();
                } else if (killHighlighted) {
                    collapse();
                    callbacks.onKillApp();
                } else if (ocrHighlighted) {
                    collapse();
                    callbacks.onScreenOcr();
                } else if (notificationHighlighted) {
                    collapse();
                    showNotificationPanel();
                } else if (backgroundActionHighlighted) {
                    collapse();
                    callbacks.onBackgroundApp();
                } else if (efficientLayoutHighlighted) {
                    collapse();
                    callbacks.onEfficientLayout();
                } else if (taskManagerHighlighted) {
                    collapse();
                    callbacks.onShowTaskManager();
                } else if (noteHighlighted) {
                    collapse();
                    callbacks.onTakeNote();
                } else if (translateHighlighted) {
                    collapse();
                    callbacks.onTranslate();
                } else if (windowLaunchHighlighted) {
                    collapse();
                    callbacks.onToggleWindowLaunch();
                } else if (highlightIndex >= 0) {
                    execute(highlightIndex);
                } else {
                    collapse();
                }
                return true;
            case MotionEvent.ACTION_CANCEL:
                overlayPointerDown = false;
                collapse();
                return true;
            default:
                return true;
        }
    }

    private void setOverlayInteractive(boolean interactive) {
        if (overlay == null) {
            return;
        }
        overlay.setInteractive(interactive);
        if (overlayParams == null) {
            return;
        }
        if (interactive) {
            overlayParams.flags &= ~WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        } else {
            overlayParams.flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        }
        if (overlayWindowAttached) {
            try {
                activity.getWindowManager().updateViewLayout(overlay, overlayParams);
            } catch (IllegalArgumentException ignored) {
            }
        }
    }

    private void scheduleLockTimeout() {
        cancelLockTimeout();
        lockTimeoutRunnable = () -> {
            lockTimeoutRunnable = null;
            if (state == State.LOCKED) {
                collapse();
            }
        };
        if (ball != null) {
            ball.postDelayed(lockTimeoutRunnable,
                    FloatingBallGesturePolicy.LOCKED_AUTO_COLLAPSE_MS);
        }
    }

    private void resetLockTimeout() {
        if (state == State.LOCKED) {
            scheduleLockTimeout();
        }
    }

    private void cancelLockTimeout() {
        if (lockTimeoutRunnable != null && ball != null) {
            ball.removeCallbacks(lockTimeoutRunnable);
        }
        lockTimeoutRunnable = null;
    }

    // ------------------------------------------------------------- positioning

    private void applyBallPosition() {
        if (ballParams == null) {
            return;
        }
        if (docked) {
            setBallWindowPosition(dockedLeft(), ballTop(), false);
        } else {
            setBallWindowPosition(fullVisibleLeft(), ballTop(), false);
        }
    }

    /** Left edge of the ball window while docked: half of it hangs off screen. */
    private int dockedLeft() {
        DisplayMetrics metrics = screenMetrics();
        return dockedRight ? metrics.widthPixels - ballSizePx / 2 : -ballSizePx / 2;
    }

    /** Left edge of the ball window while fully visible, pinned to its side. */
    private int fullVisibleLeft() {
        DisplayMetrics metrics = screenMetrics();
        int margin = dp(FULL_VISIBLE_SIDE_INSET_DP);
        return dockedRight
                ? Math.max(0, metrics.widthPixels - ballSizePx - margin) : margin;
    }

    private int ballTop() {
        DisplayMetrics metrics = screenMetrics();
        int half = ballSizePx / 2;
        int centerY = Math.round(positionYRatio * metrics.heightPixels);
        centerY = clampInt(centerY, half + dp(BALL_EDGE_MARGIN_DP),
                metrics.heightPixels - half - dp(BALL_EDGE_MARGIN_DP));
        return centerY - half;
    }

    private void setBallWindowPosition(int left, int top, boolean animate) {
        if (ballParams == null) {
            return;
        }
        int[] parent = new int[2];
        windowOriginOnScreen(parent);
        int targetX = left - parent[0];
        int targetY = top - parent[1];
        if (!animate || !ballWindowAttached) {
            ballParams.x = targetX;
            ballParams.y = targetY;
            updateBallLayout();
            return;
        }
        animateBallTo(targetX, targetY);
    }

    private void updateBallLayout() {
        if (!ballWindowAttached || ballParams == null) {
            return;
        }
        try {
            activity.getWindowManager().updateViewLayout(ball, ballParams);
        } catch (IllegalArgumentException ignored) {
        }
    }

    private void animateBallTo(int targetX, int targetY) {
        cancelDockAnimation();
        int fromX = ballParams.x;
        int fromY = ballParams.y;
        if (fromX == targetX && fromY == targetY) {
            return;
        }
        dockAnimator = ValueAnimator.ofFloat(0f, 1f);
        dockAnimator.setDuration(DOCK_ANIM_MS);
        dockAnimator.setInterpolator(new DecelerateInterpolator());
        dockAnimator.addUpdateListener(animation -> {
            float fraction = (float) animation.getAnimatedValue();
            ballParams.x = Math.round(fromX + (targetX - fromX) * fraction);
            ballParams.y = Math.round(fromY + (targetY - fromY) * fraction);
            updateBallLayout();
        });
        dockAnimator.start();
    }

    private void cancelDockAnimation() {
        if (dockAnimator != null) {
            dockAnimator.cancel();
            dockAnimator = null;
        }
    }

    /** Slides the ball to the nearest side; called when a drag ends. */
    private void snapToSide() {
        docked = false;
        setBallWindowPosition(fullVisibleLeft(), ballTop(), true);
        if (!callbacks.isDockingEnabled()) {
            cancelAutoDock();
        }
    }

    /** Pulls the ball back to half-hidden whenever the user stops interacting. */
    private void scheduleAutoDock() {
        if (autoDockRunnable != null || !ballWindowAttached || !attached || suppressed
                || docked || !callbacks.isEnabled() || !callbacks.isDockingEnabled()) {
            return;
        }
        autoDockRunnable = () -> {
            autoDockRunnable = null;
            if (state == State.IDLE && !suppressed && ballWindowAttached) {
                docked = true;
                setBallWindowPosition(dockedLeft(), ballTop(), true);
            }
        };
        activity.getWindow().getDecorView().postDelayed(autoDockRunnable, AUTO_DOCK_DELAY_MS);
    }

    private void cancelAutoDock() {
        if (autoDockRunnable != null) {
            activity.getWindow().getDecorView().removeCallbacks(autoDockRunnable);
        }
        autoDockRunnable = null;
    }

    /** Brings a docked ball fully on screen as soon as the user touches it. */
    private void undock() {
        cancelAutoDock();
        cancelDockAnimation();
        docked = false;
        setBallWindowPosition(fullVisibleLeft(), ballTop(), false);
    }

    private void moveBallTo(float rawX, float rawY) {
        if (ballParams == null || !ballWindowAttached) {
            return;
        }
        DisplayMetrics metrics = screenMetrics();
        int half = ballSizePx / 2;
        int[] parent = new int[2];
        windowOriginOnScreen(parent);
        int left = Math.round(rawX) - half;
        int top = Math.round(rawY) - half;
        left = clampInt(left, 0, Math.max(0, metrics.widthPixels - ballSizePx));
        top = clampInt(top, dp(BALL_EDGE_MARGIN_DP),
                Math.max(0, metrics.heightPixels - ballSizePx - dp(BALL_EDGE_MARGIN_DP)));
        ballParams.x = left - parent[0];
        ballParams.y = top - parent[1];
        updateBallLayout();
    }

    private void finishDrag() {
        state = State.IDLE;
        if (ball != null) {
            ball.setPressed(false);
        }
        DisplayMetrics metrics = screenMetrics();
        if (metrics.widthPixels <= 0 || metrics.heightPixels <= 0 || ballParams == null) {
            return;
        }
        int[] parent = new int[2];
        windowOriginOnScreen(parent);
        float centerX = ballParams.x + parent[0] + ballSizePx / 2f;
        float centerY = ballParams.y + parent[1] + ballSizePx / 2f;
        dockedRight = centerX >= metrics.widthPixels / 2f;
        positionYRatio = clampRatio(centerY / metrics.heightPixels);
        callbacks.onPositionChanged(dockedRight ? 1f : 0f, positionYRatio);
        snapToSide();
        scheduleAutoDock();
    }

    private static int clampInt(int value, int min, int max) {
        if (max < min) {
            return (min + max) / 2;
        }
        return Math.max(min, Math.min(max, value));
    }

    private static float clampRatio(float value) {
        if (Float.isNaN(value)) {
            return 0.5f;
        }
        return Math.max(0f, Math.min(1f, value));
    }

    private int dp(float value) {
        return Math.round(value * density);
    }
}
