package com.sangluo.onestep;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.ActivityOptions;
import android.app.AlertDialog;
import android.app.PendingIntent;
import android.app.Presentation;
import android.app.WallpaperManager;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.LauncherApps;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.content.res.Resources;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Outline;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.Image;
import android.media.ImageReader;
import android.media.MediaDescription;
import android.media.MediaMetadata;
import android.media.Rating;
import android.media.session.MediaController;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.service.notification.NotificationListenerService;
import android.text.TextUtils;
import android.util.Log;
import android.util.TypedValue;
import android.view.AttachedSurfaceControl;
import android.view.Display;
import android.view.Gravity;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.Surface;
import android.view.SurfaceControl;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.ViewPropertyAnimator;
import android.view.ViewParent;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.RequiresApi;
import androidx.recyclerview.widget.RecyclerView;
import androidx.viewpager2.widget.ViewPager2;

import com.sangluo.onestep.feature.embedding.EmbeddedAppHost;
import com.sangluo.onestep.xiaobu.ScreenTranslateRefresh;
import com.sangluo.onestep.feature.embedding.DeviceOrientationMapper;
import com.sangluo.onestep.feature.embedding.DismissedAppClosePolicy;
import com.sangluo.onestep.feature.embedding.EmbeddedStartEpochStore;
import com.sangluo.onestep.feature.embedding.HiddenActivityViewHost;
import com.sangluo.onestep.feature.embedding.HostedBackDispatchPolicy;
import com.sangluo.onestep.feature.embedding.HostedBackExitPolicy;
import com.sangluo.onestep.feature.embedding.HostedDisplayRotationController;
import com.sangluo.onestep.feature.embedding.HostedInputFocusPolicy;
import com.sangluo.onestep.feature.embedding.HostedSurfaceReusePolicy;
import com.sangluo.onestep.feature.embedding.HostedTaskParser;
import com.sangluo.onestep.feature.drag.ImageShareTargetPolicy;
import com.sangluo.onestep.feature.embedding.VirtualDisplayHomeKeyPolicy;
import com.sangluo.onestep.feature.embedding.VirtualDisplayImePolicyReadinessPolicy;
import com.sangluo.onestep.feature.embedding.VirtualDisplayViewportPolicy;
import com.sangluo.onestep.feature.embedding.VirtualNavigationInputPolicy;
import com.sangluo.onestep.data.settings.OneStepSettingsStore;
import com.sangluo.onestep.feature.navigation.NavigationDisplayFormatter;
import com.sangluo.onestep.feature.media.MediaSessionCoordinator;
import com.sangluo.onestep.frida.FridaBridge;
import com.sangluo.onestep.hook.OneStepPrimaryHomePolicy;
import com.sangluo.onestep.model.LauncherApp;
import com.sangluo.onestep.model.PinnedTaskState;
import com.sangluo.onestep.model.VirtualDisplaySpec;
import com.sangluo.onestep.system.display.RootVirtualDisplayBridgeClient;
import com.sangluo.onestep.system.root.PersistentRootShell;
import com.sangluo.onestep.system.root.RootBridgePolicyCompat;
import com.sangluo.onestep.system.root.ShellCommandResult;
import com.sangluo.onestep.system.input.RootInputBridgeClient;
import com.sangluo.onestep.system.ui.SystemUiController;
import com.sangluo.onestep.ui.topbar.TopComponentPage;
import com.sangluo.onestep.ui.topbar.TopComponentPagerAdapter;
import com.sangluo.onestep.ui.format.DurationFormatter;
import com.sangluo.onestep.ui.background.BlurredBackgroundView;
import com.sangluo.onestep.ui.widget.AspectRatioImageView;
import com.sangluo.onestep.ui.widget.AppShortcutView;
import com.sangluo.onestep.ui.widget.FixedViewportFrameLayout;
import com.sangluo.onestep.ui.widget.PagingHorizontalScrollView;
import com.sangluo.onestep.ui.window.OneStepWindowView;
import com.sangluo.onestep.ui.window.WindowLayoutCalculator;
import com.sangluo.onestep.ui.window.OneStepWindowView;
import com.sangluo.onestep.utils.DeviceUtil;
import com.sangluo.onestep.utils.ExtDisplayUtil;
import com.sangluo.onestep.utils.ShizukuServiceUtil;
import com.sangluo.onestep.utils.SysServiceObjUtil;
import com.sangluo.onestep.view.MouseSurfaceView;

import java.lang.reflect.Method;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import static com.sangluo.onestep.data.settings.OneStepSettings.CORNER_TRIGGER_SENSITIVITY_DEFAULT;
import static com.sangluo.onestep.data.settings.OneStepSettings.CORNER_TRIGGER_SENSITIVITY_MAX;
import static com.sangluo.onestep.data.settings.OneStepSettings.CORNER_TRIGGER_SENSITIVITY_MIN;
import static com.sangluo.onestep.data.settings.OneStepSettings.CORNER_TRIGGER_SIZE_DEFAULT_DP;
import static com.sangluo.onestep.data.settings.OneStepSettings.CORNER_TRIGGER_SIZE_MAX_DP;
import static com.sangluo.onestep.data.settings.OneStepSettings.CORNER_TRIGGER_SIZE_MIN_DP;
import static com.sangluo.onestep.data.settings.OneStepSettings.DEFAULT_SIDE_WINDOWS;
import static com.sangluo.onestep.data.settings.OneStepSettings.DESKTOP_PAGE_COLUMNS;
import static com.sangluo.onestep.data.settings.OneStepSettings.DESKTOP_PAGE_ROWS;
import static com.sangluo.onestep.data.settings.OneStepSettings.MAX_FLOATING_WINDOWS;
import static com.sangluo.onestep.data.settings.OneStepSettings.MAX_SIDE_WINDOWS;
import static com.sangluo.onestep.data.settings.OneStepSettings.MIN_SIDE_WINDOWS;
import static com.sangluo.onestep.data.settings.OneStepSettings.TOP_APP_ICON_SCALE_DEFAULT;
import static com.sangluo.onestep.data.settings.OneStepSettings.TOP_APP_ICON_SCALE_MAX;
import static com.sangluo.onestep.data.settings.OneStepSettings.TOP_APP_ICON_SCALE_MIN;
import static com.sangluo.onestep.data.settings.OneStepSettings.TOP_APP_ICON_SIZE_DEFAULT_DP;
import static com.sangluo.onestep.data.settings.OneStepSettings.TOP_APP_STRIP_SPACING_SCALE_DEFAULT;
import static com.sangluo.onestep.data.settings.OneStepSettings.TOP_APP_STRIP_SPACING_SCALE_MAX;
import static com.sangluo.onestep.data.settings.OneStepSettings.TOP_APP_STRIP_SPACING_SCALE_MIN;
import static com.sangluo.onestep.data.settings.OneStepSettings.TOP_APP_STRIP_VERTICAL_PADDING_SCALE_DEFAULT;
import static com.sangluo.onestep.data.settings.OneStepSettings.TOP_APP_STRIP_VERTICAL_PADDING_SCALE_MAX;
import static com.sangluo.onestep.data.settings.OneStepSettings.TOP_APP_STRIP_VERTICAL_PADDING_SCALE_MIN;
import static com.sangluo.onestep.data.settings.OneStepSettings.TOP_NAV_HEIGHT_DEFAULT_DP;
import static com.sangluo.onestep.data.settings.OneStepSettings.TOP_NAV_HEIGHT_SCALE_DEFAULT;
import static com.sangluo.onestep.data.settings.OneStepSettings.TOP_NAV_HEIGHT_SCALE_MAX;
import static com.sangluo.onestep.data.settings.OneStepSettings.TOP_NAV_HEIGHT_SCALE_MIN;
import static com.sangluo.onestep.data.settings.OneStepSettings.clamp;
import static com.sangluo.onestep.data.settings.OneStepSettings.isSupportedGridLayout;
import static com.sangluo.onestep.data.settings.OneStepSettings.sanitizeCornerTriggerSensitivity;
import static com.sangluo.onestep.data.settings.OneStepSettings.sanitizeTopAppIconScale;
import static com.sangluo.onestep.data.settings.OneStepSettings.sanitizeTopAppStripSpacingScale;
import static com.sangluo.onestep.data.settings.OneStepSettings.sanitizeTopAppStripVerticalPaddingScale;


public final class RootVirtualDisplayHost implements EmbeddedAppHost,
        SurfaceHolder.Callback, View.OnTouchListener {
    interface Callbacks {
        LauncherApp[] windowApps();
        OneStepWindowView[] windowViews();
        boolean[] embeddedSlotClosing();
        Handler mainHandler();
        ExecutorService displayImePolicyExecutor();
        ExecutorService sensorPolicyExecutor();
        PersistentRootShell persistentRootShell();
        EmbeddedStartEpochStore embeddedStartEpochStore();
        Object rootInputBridgeStartLock();
        int embeddedStartEpoch();
        boolean shouldRunEmbeddedStart(int startEpoch);
        boolean isMainDisplaySlot(int slot);
        boolean isMainPaneSlot(int slot);
        boolean isDualMainLayout();
        boolean isLargeScreenDevice();
        boolean activateMainSlot(int slot);
        boolean isActivityDestroyed();
        boolean isWindowFrameAnimationRunning();
        boolean isMultiWindowMode();
        boolean isWindowSlotEnabled(int slot);
        boolean suppressEmbeddedStarts();
        View workspace();
        int mainSlotSwitchPendingSlot();
        int activeMainSlot();
        boolean claimStaleSensorUidOverrideRecovery();
        int latestPhysicalLandscapeRotation();
        boolean hasGrantedSystemEmbeddingPermission();
        boolean isSystemAppInstall();
        void showEmbeddingHint(String reason);
        void showRootAuthorizationHint();
        void swapWithMain(int slot);
        int dp(float value);
        /** The configured "设置dpi" layout density, the reference for floating windows. */
        int configuredDisplayDensityDpi();
        Set<String> recordedSensorUidOverrides();
        void recordSensorUidOverride(String packageName);
        void clearSensorUidOverrideRecord(String packageName);
        long rootInputBridgeLastStartUptime();
        void setRootInputBridgeLastStartUptime(long uptime);
        boolean claimTrustedDisplayRoleSetup();
        Rect[] calculateWindowRects();
        Intent consumeRoutedLaunchIntent(int slot, String packageName);
        boolean onCrossAppLaunch(int sourceDisplayId, String sourcePackage,
                                 Intent intent, String targetPackage,
                                 String sharedImageMimeType,
                                 android.os.ParcelFileDescriptor sharedImageDescriptor);
        void onSystemTaskEvent(int event, int displayId, int taskId, String packageName,
                               String componentName);
        boolean onImageDragTouch(int sourceSlot, MotionEvent event);
        void onHostedAppExitedAfterBack(
                int slot, LauncherApp app, Runnable afterDesktopTakeover);

        /** An adopt-existing-task routed launch finished (moved the task or failed). */
        default void onHostedTaskAdopted(int slot, LauncherApp app, int taskId,
                                         boolean success) {
        }

        /**
         * True for the shared slot id used by 高效布局 child hosts. Such a host runs in
         * floating mode and must not read or hide the real slot's content.
         */
        default boolean isLayoutHostSlot(int slot) {
            return false;
        }
    }

    private static final String TAG = "OneStep40";
    /** True when this host backs the floating window instead of a main/side slot. */
    private final boolean floatingMode;
    private final boolean floatingRestartOnLaunch;
    private static volatile Boolean cachedSuCommandAvailable;
    private static final int ROOT_COMMAND_TIMEOUT_SECONDS = 8;
    private static final int LONG_PRESS_SWAP_MS = 450;
    private static final int DEFAULT_DISPLAY_ID = 0;
    /** Real slots (main pane, side slots, floating windows) plus 高效布局 child hosts. */
    private static final int MAX_WINDOWS = MAX_SIDE_WINDOWS + 2 + MAX_FLOATING_WINDOWS + 64;
    private static final int WINDOW_SURFACE_RESTING_LAYER_BASE = -10_000;
    private static final int ROOT_INPUT_BRIDGE_CONNECT_LOG_THROTTLE_MS = 2000;
    private static final int ROOT_INPUT_BRIDGE_START_THROTTLE_MS = 800;
    private static final int ROOT_INPUT_BRIDGE_READY_TIMEOUT_MS = 30000;
    private static final int ROOT_INPUT_BRIDGE_READY_RETRY_MS = 50;
    private static final int ROOT_DISPLAY_REGISTRATION_TIMEOUT_MS = 800;
    private static final int DISPLAY_IME_POLICY_READY_TIMEOUT_MS = 2000;
    private static final int DISPLAY_IME_POLICY_READY_RETRY_MS = 32;
    private static final String TASK_STACK_LIST_COMMAND =
            "cmd activity stack list 2>/dev/null || am stack list";
    private static final int VIRTUAL_DISPLAY_RELEASE_RETRY_MS = 120;
    private static final int VIRTUAL_DISPLAY_RELEASE_MAX_ATTEMPTS = 4;
    private static final int VIRTUAL_DISPLAY_MIN_SHORT_EDGE_PX = 1080;
    private static final int VIRTUAL_DISPLAY_MIN_AREA_PX =
            VIRTUAL_DISPLAY_MIN_SHORT_EDGE_PX * VIRTUAL_DISPLAY_MIN_SHORT_EDGE_PX;
    private static final int VIRTUAL_DISPLAY_FALLBACK_MAX_LONG_EDGE_PX = 2480;
    private static final float VIRTUAL_DISPLAY_ASPECT_RATIO_TOLERANCE = 0.005f;
    private static final int VIRTUAL_DISPLAY_FLAG_SUPPORTS_TOUCH_HIDDEN = 1 << 6;
    private static final int VIRTUAL_DISPLAY_FLAG_ROTATES_WITH_CONTENT_HIDDEN = 1 << 7;
    private static final int VIRTUAL_DISPLAY_FLAG_SHOULD_SHOW_SYSTEM_DECORATIONS_HIDDEN =
            1 << 9;
    private static final int DISPLAY_FLAG_ROTATES_WITH_CONTENT_HIDDEN = 1 << 14;
    private static final int DISPLAY_FLAG_SHOULD_SHOW_SYSTEM_DECORATIONS_HIDDEN = 1 << 6;
    private static final int VIRTUAL_DISPLAY_FLAG_TRUSTED_HIDDEN = 1 << 10;
    private static final int VIRTUAL_DISPLAY_FLAG_OWN_FOCUS_HIDDEN = 1 << 14;
    private static final int DISPLAY_IME_POLICY_LOCAL_HIDDEN = 0;
    private static final String ROOT_INPUT_BRIDGE_CLASS =
            "com.sangluo.onestep.RootInputBridge";
    private static final String ADD_TRUSTED_DISPLAY_PERMISSION =
            "android.permission.ADD_TRUSTED_DISPLAY";
    private static final String VIRTUAL_DISPLAY_ROLE =
            "android.app.role.COMPANION_DEVICE_APP_STREAMING";
    private static final String EXTRA_CLONE_RESOLVER_CONFIRMED =
            "called_from_doubleapp_resolver";
    private static final String EXTRA_CLONE_RESOLVER_CALLING_USER =
            "userId_called_from_doubleapp_resolver";
    private static final String EXTRA_CLONE_RESOLVER_CALLING_PACKAGE =
            "doubleapp_calling_package";
    private static final String EXTRA_XSPACE_AUTHORIZED =
            "android.intent.extra.auth_to_call_xspace";
    private static final String EXTRA_XSPACE_TARGET_USER =
            "android.intent.extra.xspace_cached_uid";
    private static final int[] HOSTED_TASK_RESOLUTION_DELAYS_MS = {80, 240, 700, 1500};
    private static final int[] IMAGE_SHARE_READINESS_DELAYS_MS = {
            80, 180, 360, 700, 1200, 2000, 3500, 5000
    };
    private static final long IMAGE_SHARE_VALIDATION_GUARD_MS = 6000L;
    private static final int[] ROUTED_IMAGE_SHARE_APP_READY_RETRY_MS = {
            300, 300, 300, 300
    };
    private static final int ROUTED_IMAGE_SHARE_STABLE_SCANS = 1;
    private static final int[] BACK_EXIT_CHECK_DELAYS_MS = {60, 180, 450};
    private static final long ROUTED_LAUNCH_AFTER_MAIN_DELAY_MS = 240L;
    private static final long HOSTED_SURFACE_REVEAL_AFTER_VISIBLE_MS = 96L;
    private static final int VIRTUAL_NAVIGATION_BAR_FALLBACK_HEIGHT_DP = 48;
    private static final String[] VIRTUAL_NAVIGATION_BAR_HEIGHT_RESOURCES = {
            "navigation_bar_height",
            "navigation_bar_height_landscape",
            "navigation_bar_frame_height",
            "navigation_bar_gesture_height"
    };
    private final MainActivity owner;
    private final Callbacks callbacks;
    private final PackageManager packageManager;
    private final LauncherApps launcherApps;
    private final DisplayManager displayManager;
    private final LauncherApp[] windowApps;
    private final OneStepWindowView[] windowViews;
    private final boolean[] embeddedSlotClosing;
    private final Handler mainHandler;
    private final ExecutorService displayImePolicyExecutor;
    private final ExecutorService sensorPolicyExecutor;
    private final PersistentRootShell persistentRootShell;
    private EmbeddedStartEpochStore embeddedStartEpochStore;
    private final Object rootInputBridgeStartLock;
    private final OneStepSettingsStore settingsStore;
    private final FrameLayout hostView;
    private final SurfaceView surfaceView;
    private SurfaceControl windowAnimationLeash;
    private SurfaceControl windowAnimationSurface;
    private float hostedSurfaceAlpha = 1f;
    /** Display-only 2D transform for 高效布局 slot rotation (never changes display size). */
    private boolean layoutDisplayTransformActive;
    private float layoutTransformDsdx = 1f;
    private float layoutTransformDtdx;
    private float layoutTransformDtdy;
    private float layoutTransformDsdy = 1f;
    private float layoutTransformTx;
    private float layoutTransformTy;
    private static java.lang.reflect.Method surfaceSetMatrixMethod;
    private static boolean surfaceSetMatrixResolved;
    private final ExecutorService rootExecutor = Executors.newSingleThreadExecutor();
    private final ExecutorService inputDispatchExecutor =
            Executors.newSingleThreadExecutor();
    private final Object inputDispatchLock = new Object();
    private final ArrayDeque<PendingMotionEvent> pendingMotionEvents = new ArrayDeque<>();
    private final Matrix touchCoordinateTransform = new Matrix();
    /** Quarter turns the 高效布局 slot display is rotated (touch mapping only). */
    private int layoutTouchQuarterTurns;
    private final RootInputBridgeClient rootInputBridgeClient =
            new RootInputBridgeClient();
    private final RootVirtualDisplayBridgeClient rootVirtualDisplayBridgeClient =
            new RootVirtualDisplayBridgeClient();
    private final int slot;
    /** SurfaceControl layer slot override used by 高效布局 child hosts for z-order. */
    private int restingLayerSlotOverride = -1;
    /** Index used for the shared slot state arrays (always the host's own slot). */
    private final int stateSlot;
    private final boolean layoutHostMode;
    private final boolean systemLaunchAvailable;

    private volatile VirtualDisplay virtualDisplay;
    private volatile boolean rootManagedVirtualDisplay;
    private volatile boolean primaryHomeEnhancementActive;
    private LauncherApp pendingApp;
    private volatile int displayId = -1;
    private volatile int hostedTaskId = -1;
    private boolean hostedSurfaceRevealPending;
    private String hostedSurfaceRevealInstanceKey;
    private int hostedSurfaceRevealDisplayId = -1;
    private int hostedSurfaceRevealGeneration;
    private Runnable hostedSurfaceRevealedCallback;
    private String hostedSurfaceRevealCallbackInstanceKey;
    private int displayWidth;
    private int displayHeight;
    private int displayDensityDpi;
    /** Title-bar DPI override for this floating window; 0 follows the configured DPI. */
    private int floatingDensityOverrideDpi;
    /** 高效布局 child hosts render at their layout window size, not the slot view size. */
    private int fixedDisplayWidth;
    private int fixedDisplayHeight;
    /** App content rotation inside the fixed-shape window: 0/90/180/270. */
    private int contentRotation = Surface.ROTATION_0;
    private int virtualNavigationBarHeightPx;
    private boolean virtualDisplayHasSystemDecorations;
    private boolean displayUsesDualMainLayout;
    private int lastViewWidth;
    private int lastViewHeight;
    private float touchDownX;
    private float touchDownY;
    private float latestTouchX;
    private float latestTouchY;
    private float latestTouchRawX;
    private float latestTouchRawY;
    private long touchDownTime;
    private long touchDownWallTime;
    private int touchTargetDisplayId = -1;
    private int touchTargetDisplayWidth;
    private int touchTargetDisplayHeight;
    private int touchTargetViewWidth;
    private int touchTargetViewHeight;
    private int touchTargetDisplayRotation = Surface.ROTATION_0;
    private long touchTraceSequence;
    private long activeTouchTraceId;
    private boolean touchMoved;
    private boolean touchStartedOnMain;
    private boolean touchSequenceSuppressed;
    /** A primary mouse click/drag sequence is converted to touch for the hosted app. */
    private boolean mouseTouchSequence;
    private int touchFocusRequestGeneration;
    private boolean skipActivityOptionsLaunch;
    private String launchRequestedPackage = "";
    private int launchRequestedUserId = -1;
    private int launchRequestedDisplayId = -1;
    private volatile int taskResolutionToken;
    private int hostedTaskValidationGeneration;
    private boolean hostedTaskValidationInFlight;
    private int routedLaunchGeneration;
    private int imageShareReadinessGeneration;
    private long imageShareValidationGuardUntilUptimeMs;
    private int backExitCheckGeneration;
    private int systemResumeExitCheckGeneration;
    private boolean surfaceDetached;
    /** Valid stand-in output surface that keeps the display ON while OneStep is hidden. */
    private Surface backgroundDisplaySurface;
    private ImageReader backgroundDisplayReader;
    private HandlerThread backgroundDisplayThread;
    private int displayReleaseGeneration;
    private boolean virtualDisplayCreationInProgress;
    private int virtualDisplayCreateGeneration;
    private volatile boolean taskResolutionInFlight;
    private volatile boolean rootInputBridgeRecoveryScheduled;
    private boolean inputDispatchRunning;
    private boolean inputDispatchClosed;
    private volatile String cachedRootInputBridgeToken;
    private Presentation demotedFocusWindow;
    private FrameLayout demotedFocusContent;
    private volatile int focusRequestGeneration;
    private volatile int sensorPolicyGeneration;
    private volatile int sensorLandscapeRotationGeneration;
    private volatile int imePolicyConfiguredDisplayId = -1;
    private int imePolicySetupGeneration;
    private int imePolicySetupDisplayId = -1;
    private long lastMotionUnavailableLogUptime;
    private String sensorServiceIdlePackage = "";
    private boolean sensorServiceUidOverrideConfirmed;
    private boolean retainSensorPolicyOnRelease;
    private int requestedSensorLandscapeRotation = -1;
    private boolean sensorLandscapeRotationApplied;
    private boolean bridgePrewarmOnly;
    /** True while the floating window is dragged/resized: display updates wait for release. */
    private boolean containerResizeSuspended;
    private String unavailableReason = "";
    RootVirtualDisplayHost(MainActivity owner, Context context, int slot, Callbacks callbacks) {
        this(owner, context, slot, callbacks, false, false);
    }

    RootVirtualDisplayHost(MainActivity owner, Context context, int slot, Callbacks callbacks,
                           boolean bridgePrewarmOnly) {
        this(owner, context, slot, callbacks, bridgePrewarmOnly, false);
    }

    /**
     * @param floatingMode hosts the app inside the Windows-style floating window: touches are
     *                     always injected, the display follows the window's own size and the
     *                     main-slot launch routing / sensor isolation stays untouched.
     */
    RootVirtualDisplayHost(MainActivity owner, Context context, int slot, Callbacks callbacks,
                           boolean bridgePrewarmOnly, boolean floatingMode) {
        this(owner, context, slot, callbacks, bridgePrewarmOnly, floatingMode, true);
    }

    /**
     * @param restartOnLaunch when true a floating launch force-stops the app first so a
     *                        running task does not swallow the intent; pass false when the
     *                        caller already removed the task and wants the process kept.
     */
    RootVirtualDisplayHost(MainActivity owner, Context context, int slot, Callbacks callbacks,
                           boolean bridgePrewarmOnly, boolean floatingMode,
                           boolean restartOnLaunch) {
        this(owner, context, slot, callbacks, bridgePrewarmOnly, floatingMode,
                restartOnLaunch, false);
    }

    /**
     * @param layoutChildHost true for one app inside a 高效布局 region. Such hosts are
     *                        independent floating displays sharing no real slot; they
     *                        never read or hide the slot's content.
     */
    RootVirtualDisplayHost(MainActivity owner, Context context, int slot, Callbacks callbacks,
                           boolean bridgePrewarmOnly, boolean floatingMode,
                           boolean restartOnLaunch, boolean layoutChildHost) {
        this.owner = owner;
        this.floatingMode = floatingMode;
        this.floatingRestartOnLaunch = restartOnLaunch;
        this.callbacks = callbacks;
        this.slot = slot;
        this.layoutHostMode = layoutChildHost
                || (floatingMode && callbacks.isLayoutHostSlot(slot));
        this.stateSlot = slot;
        this.bridgePrewarmOnly = bridgePrewarmOnly;
        windowApps = callbacks.windowApps();
        windowViews = callbacks.windowViews();
        embeddedSlotClosing = callbacks.embeddedSlotClosing();
        mainHandler = callbacks.mainHandler();
        displayImePolicyExecutor = callbacks.displayImePolicyExecutor();
        sensorPolicyExecutor = callbacks.sensorPolicyExecutor();
        persistentRootShell = callbacks.persistentRootShell();
        embeddedStartEpochStore = callbacks.embeddedStartEpochStore();
        rootInputBridgeStartLock = callbacks.rootInputBridgeStartLock();
        settingsStore = new OneStepSettingsStore(context);
        packageManager = context.getPackageManager();
        launcherApps = context.getSystemService(LauncherApps.class);
        displayManager = (DisplayManager) context.getSystemService(Context.DISPLAY_SERVICE);
        hostView = new FrameLayout(context);
        hostView.setClipChildren(true);
        surfaceView = new MouseSurfaceView(context, this);
        // Touch is injected into the hosted display directly.  The host SurfaceView must not
        // become the default-display IME target when the remote app focuses an editor.
        surfaceView.setFocusable(false);
        surfaceView.setFocusableInTouchMode(false);
        surfaceView.setKeepScreenOn(true);
        surfaceView.getHolder().setFormat(PixelFormat.OPAQUE);
        VirtualDisplaySpec initialSpec = makeVirtualDisplaySpec();
        surfaceView.getHolder().setFixedSize(initialSpec.width, initialSpec.height);
        surfaceView.setOnTouchListener(this);
        surfaceView.getHolder().addCallback(this);
        FrameLayout.LayoutParams matchParent = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        hostView.addView(surfaceView, matchParent);
        systemLaunchAvailable = hasGrantedSystemEmbeddingPermission() || isSystemAppInstall();
        if (!bridgePrewarmOnly) {
            recoverStaleSensorServiceUidOverridesAsync();
        }
    }

    public boolean onMouseGenericMotionEvent(MotionEvent event) {
        if (event == null) {
            return false;
        }

        if ((event.getSource() & InputDevice.SOURCE_MOUSE)
                != InputDevice.SOURCE_MOUSE) {
            return false;
        }
        if (isMouseToTouchEnabledForCurrentApp()
                && shouldSuppressMouseGenericForTouch(event)) {
            return true;
        }

        final int targetDisplayId = displayId;
        if (layoutTouchQuarterTurns != 0) {
            touchTargetDisplayId = displayId;
            touchTargetDisplayWidth = displayWidth;
            touchTargetDisplayHeight = displayHeight;
            touchTargetViewWidth = Math.max(1, surfaceView.getWidth());
            touchTargetViewHeight = Math.max(1, surfaceView.getHeight());
            touchTargetDisplayRotation = getTargetDisplayRotation();
            configureTouchCoordinateTransform();
        }

        // 不要修改原始 event，复制一份给异步队列
        MotionEvent transformedEvent =
                obtainTransformedMotionEvent(event);

        final int actionMasked = transformedEvent.getActionMasked();
        if (actionMasked == MotionEvent.ACTION_SCROLL) {
            // 滚动期间先隐藏译文，最后一次滚动后重新翻译。
            ScreenTranslateRefresh.notifyInputStart(owner);
            ScreenTranslateRefresh.notifyInputEnd(owner);
        }

        final long traceId = activeTouchTraceId;

        /*Log.d(TAG,
                "MouseTrace host-received"
                        + " action=" + actionMasked
                        + " display=" + targetDisplayId
                        + " device=" + transformedEvent.getDeviceId()
                        + " source=0x" + Integer.toHexString(
                        transformedEvent.getSource())
                        + " tool=" + transformedEvent.getToolType(0)
                        + " buttons=" + transformedEvent.getButtonState()
                        + " x=" + transformedEvent.getX()
                        + " y=" + transformedEvent.getY()
                        + " vscroll=" + transformedEvent.getAxisValue(
                        MotionEvent.AXIS_VSCROLL)
                        + " hscroll=" + transformedEvent.getAxisValue(
                        MotionEvent.AXIS_HSCROLL));*/

        boolean sent = sendMotionThroughRootBridge(
                targetDisplayId,
                transformedEvent,
                traceId,
                0       // 鼠标不要使用 touchFocusRequestGeneration
        );

        if (!sent) {
            Log.w(TAG,
                    "MouseTrace send failed display=" + targetDisplayId);
            // sendMotionThroughRootBridge owns the copied event and already recycles it
            // when it returns false; recycling again here would abort the process.
            return false;
        }

        return true;
    }

    PinnedTaskState queryPinnedTaskState() {
        return rootInputBridgeClient.getPinnedTaskState(getRootInputBridgeToken());
    }

    boolean dockPinnedTask(int taskId, Rect targetBounds, Rect restoreBounds) {
        return rootInputBridgeClient.dockPinnedTask(getRootInputBridgeToken(), taskId,
                targetBounds, restoreBounds);
    }

    boolean undockPinnedTask(int taskId, Rect restoreBounds) {
        return rootInputBridgeClient.undockPinnedTask(getRootInputBridgeToken(), taskId,
                restoreBounds);
    }

    /**
     * Reassigns the SurfaceControl stacking slot of this layout child host. Smaller
     * values stack higher, so the layout host can put pinned apps on top even though
     * every app is a SurfaceView in the same window.
     */
    void setRestingLayerSlot(int layerSlot) {
        int value = Math.max(0, layerSlot);
        if (restingLayerSlotOverride == value) {
            return;
        }
        restingLayerSlotOverride = value;
        applyRestingLayerSlot();
    }

    private int restingLayerSlot() {
        return restingLayerSlotOverride >= 0 ? restingLayerSlotOverride : slot;
    }

    private void applyRestingLayerSlot() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            return;
        }
        SurfaceControl leash = windowAnimationLeash;
        if (leash == null || !leash.isValid()) {
            return;
        }
        try {
            SurfaceControl.Transaction transaction = new SurfaceControl.Transaction();
            transaction.setLayer(leash,
                    WINDOW_SURFACE_RESTING_LAYER_BASE - restingLayerSlot());
            transaction.apply();
            transaction.close();
        } catch (RuntimeException e) {
            Log.w(TAG, "Apply layout surface layer failed: slot=" + slot
                    + ", error=" + e.getClass().getSimpleName());
        }
    }

    /**
     * Applies a display-only 2D transform (rotation + scale + translation) to this child
     * host's composited surface. Used by 高效布局 to rotate all small windows together
     * without changing any hosted virtual-display resolution.
     */
    public void setLayoutDisplayTransform(float dsdx, float dtdx, float dtdy, float dsdy,
                                          float tx, float ty) {
        boolean active = Math.abs(dsdx - 1f) > 1e-4f || Math.abs(dsdy - 1f) > 1e-4f
                || Math.abs(dtdx) > 1e-4f || Math.abs(dtdy) > 1e-4f
                || Math.abs(tx) > 1e-3f || Math.abs(ty) > 1e-3f;
        if (active == layoutDisplayTransformActive
                && Math.abs(dsdx - layoutTransformDsdx) < 1e-4f
                && Math.abs(dtdx - layoutTransformDtdx) < 1e-4f
                && Math.abs(dtdy - layoutTransformDtdy) < 1e-4f
                && Math.abs(dsdy - layoutTransformDsdy) < 1e-4f
                && Math.abs(tx - layoutTransformTx) < 1e-3f
                && Math.abs(ty - layoutTransformTy) < 1e-3f) {
            return;
        }
        layoutDisplayTransformActive = active;
        layoutTransformDsdx = dsdx;
        layoutTransformDtdx = dtdx;
        layoutTransformDtdy = dtdy;
        layoutTransformDsdy = dsdy;
        layoutTransformTx = tx;
        layoutTransformTy = ty;
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            return;
        }
        try {
            if (!ensureWindowAnimationLeash()) {
                return;
            }
            SurfaceControl.Transaction transaction = new SurfaceControl.Transaction();
            applyLayoutDisplayTransform(transaction);
            transaction.apply();
            transaction.close();
        } catch (RuntimeException e) {
            Log.w(TAG, "Apply layout display transform failed: slot=" + slot
                    + ", error=" + e.getClass().getSimpleName());
        }
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private void applyLayoutDisplayTransform(SurfaceControl.Transaction transaction) {
        if (windowAnimationLeash == null || !windowAnimationLeash.isValid()) {
            return;
        }
        if (!layoutDisplayTransformActive) {
            if (setSurfaceMatrix(transaction, windowAnimationLeash, 1f, 0f, 0f, 1f)) {
                transaction.setPosition(windowAnimationLeash, 0f, 0f);
            } else {
                transaction.setPosition(windowAnimationLeash, 0f, 0f)
                        .setScale(windowAnimationLeash, 1f, 1f);
            }
            return;
        }
        if (setSurfaceMatrix(transaction, windowAnimationLeash,
                layoutTransformDsdx, layoutTransformDtdx,
                layoutTransformDtdy, layoutTransformDsdy)) {
            transaction.setPosition(windowAnimationLeash,
                    layoutTransformTx, layoutTransformTy);
        }
    }

    private static boolean setSurfaceMatrix(SurfaceControl.Transaction transaction,
                                            SurfaceControl surface,
                                            float dsdx, float dtdx, float dtdy, float dsdy) {
        java.lang.reflect.Method method = resolveSurfaceSetMatrixMethod();
        if (method == null) {
            return false;
        }
        try {
            method.invoke(transaction, surface, dsdx, dtdx, dtdy, dsdy);
            return true;
        } catch (Throwable t) {
            Log.w(TAG, "SurfaceControl setMatrix unavailable: " + t.getClass().getSimpleName());
            return false;
        }
    }

    private static synchronized java.lang.reflect.Method resolveSurfaceSetMatrixMethod() {
        if (surfaceSetMatrixResolved) {
            return surfaceSetMatrixMethod;
        }
        surfaceSetMatrixResolved = true;
        try {
            java.lang.reflect.Method method = SurfaceControl.Transaction.class
                    .getDeclaredMethod("setMatrix", SurfaceControl.class,
                            float.class, float.class, float.class, float.class);
            method.setAccessible(true);
            surfaceSetMatrixMethod = method;
        } catch (Throwable t) {
            Log.w(TAG, "Resolve SurfaceControl.Transaction#setMatrix failed: "
                    + t.getClass().getSimpleName());
        }
        return surfaceSetMatrixMethod;
    }

    public boolean ensureWindowAnimationLeash() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU
                || !surfaceView.isAttachedToWindow()) {
            return false;
        }
        SurfaceControl surfaceControl = surfaceView.getSurfaceControl();
        AttachedSurfaceControl rootSurfaceControl = surfaceView.getRootSurfaceControl();
        if (surfaceControl == null || !surfaceControl.isValid()
                || rootSurfaceControl == null) {
            return false;
        }
        if (windowAnimationLeash != null && windowAnimationLeash.isValid()
                && windowAnimationSurface == surfaceControl) {
            return true;
        }
        releaseStaleWindowAnimationLeash();
        SurfaceControl leash = null;
        try {
            leash = new SurfaceControl.Builder()
                    .setName("OneStep window animation leash " + slot)
                    .setHidden(true)
                    .build();
            SurfaceControl.Transaction transaction =
                    rootSurfaceControl.buildReparentTransaction(leash);
            if (transaction == null) {
                leash.release();
                return false;
            }
            transaction.reparent(surfaceControl, leash)
                    .setAlpha(surfaceControl, 1f)
                    .setLayer(surfaceControl, 0)
                    .setLayer(leash, WINDOW_SURFACE_RESTING_LAYER_BASE - restingLayerSlot())
                    .setAlpha(leash, hostedSurfaceAlpha)
                    .setVisibility(leash, true);
            windowAnimationLeash = leash;
            windowAnimationSurface = surfaceControl;
            applyLayoutDisplayTransform(transaction);
            transaction.apply();
            transaction.close();
            return true;
        } catch (RuntimeException e) {
            if (leash != null) {
                leash.release();
            }
            Log.w(TAG, "Create SurfaceControl animation leash failed: slot=" + slot
                    + ", error=" + e.getClass().getSimpleName());
            return false;
        }
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    public void prepareWindowSurfaceAnimation(SurfaceControl.Transaction transaction, int layer) {
        applyLayoutDisplayTransform(transaction);
        transaction.setAlpha(windowAnimationLeash, hostedSurfaceAlpha)
                .setLayer(windowAnimationLeash, layer)
                .setLayer(windowAnimationSurface, 0)
                .setVisibility(windowAnimationLeash, true);
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    public void applyWindowSurfaceAnimation(SurfaceControl.Transaction transaction,
                                     float translationX, float translationY,
                                     float scaleX, float scaleY) {
        if (!layoutDisplayTransformActive) {
            transaction.setPosition(windowAnimationLeash, translationX, translationY)
                    .setScale(windowAnimationLeash, scaleX, scaleY);
            return;
        }
        // Compose the host-slot window animation on top of the layout display transform.
        float dsdx = scaleX * layoutTransformDsdx;
        float dtdx = scaleY * layoutTransformDtdx;
        float dtdy = scaleX * layoutTransformDtdy;
        float dsdy = scaleY * layoutTransformDsdy;
        float tx = scaleX * layoutTransformTx + translationX;
        float ty = scaleY * layoutTransformTy + translationY;
        setSurfaceMatrix(transaction, windowAnimationLeash, dsdx, dtdx, dtdy, dsdy);
        transaction.setPosition(windowAnimationLeash, tx, ty);
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    public void resetWindowSurfaceAnimation(SurfaceControl.Transaction transaction) {
        if (windowAnimationLeash == null || !windowAnimationLeash.isValid()) {
            return;
        }
        applyLayoutDisplayTransform(transaction);
        transaction.setAlpha(windowAnimationLeash, hostedSurfaceAlpha)
                .setLayer(windowAnimationLeash, WINDOW_SURFACE_RESTING_LAYER_BASE - restingLayerSlot());
    }

    public void setHostedSurfaceAlpha(float alpha) {
        applyHostedSurfaceAlpha(alpha, false);
    }

    private void applyHostedSurfaceAlpha(float alpha, boolean forceRestingTransform) {
        hostedSurfaceAlpha = Math.max(0f, Math.min(1f, alpha));
        boolean hasAnimationLeash = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && windowAnimationLeash != null && windowAnimationLeash.isValid();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && (hasAnimationLeash
                || (forceRestingTransform && ensureWindowAnimationLeash()))) {
            surfaceView.setAlpha(1f);
            SurfaceControl.Transaction transaction = new SurfaceControl.Transaction();
            if (forceRestingTransform) {
                applyLayoutDisplayTransform(transaction);
            }
            transaction.setAlpha(windowAnimationLeash, hostedSurfaceAlpha);
            transaction.apply();
            transaction.close();
            return;
        }
        surfaceView.setAlpha(hostedSurfaceAlpha);
    }

    private void releaseStaleWindowAnimationLeash() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            return;
        }
        SurfaceControl leash = windowAnimationLeash;
        SurfaceControl surfaceControl = windowAnimationSurface;
        windowAnimationLeash = null;
        windowAnimationSurface = null;
        if (leash == null) {
            return;
        }
        try {
            AttachedSurfaceControl rootSurfaceControl = surfaceView.getRootSurfaceControl();
            SurfaceControl.Transaction transaction = surfaceControl != null
                    && surfaceControl.isValid() && rootSurfaceControl != null
                    ? rootSurfaceControl.buildReparentTransaction(surfaceControl) : null;
            if (transaction != null) {
                transaction.setAlpha(surfaceControl, hostedSurfaceAlpha)
                        .setLayer(surfaceControl,
                                WINDOW_SURFACE_RESTING_LAYER_BASE - restingLayerSlot())
                        .reparent(leash, null)
                        .apply();
                transaction.close();
            } else {
                return;
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "Release SurfaceControl animation leash failed: slot=" + slot
                    + ", error=" + e.getClass().getSimpleName());
        } finally {
            leash.release();
        }
    }

    @Override
    public boolean isAvailable() {
        return displayManager != null;
    }

    @Override
    public View getView() {
        return hostView;
    }

    private void setLiveAppVisibleSafely(boolean visible) {
        if (!layoutHostMode && slot >= 0 && slot < windowViews.length) {
            OneStepWindowView view = windowViews[stateSlot];
            if (view != null) {
                view.setLiveAppVisible(visible);
            }
        }
    }

    @Override
    public boolean canStartBeforeLayout() {
        return true;
    }

    void prepareDirectBootDisplay(LauncherApp desktopApp) {
        if (!bridgePrewarmOnly || desktopApp == null || !isAvailable()) {
            return;
        }
        windowApps[stateSlot] = desktopApp;
        pendingApp = desktopApp;
        surfaceView.setVisibility(View.VISIBLE);
        hostView.post(() -> {
            if (!bridgePrewarmOnly || !isAvailable()) {
                return;
            }
            int width = surfaceView.getWidth();
            int height = surfaceView.getHeight();
            Surface surface = surfaceView.getHolder().getSurface();
            if (width > 0 && height > 0 && surface != null && surface.isValid()) {
                createVirtualDisplay(surfaceView.getHolder(), width, height);
                if (displayId > DEFAULT_DISPLAY_ID && pendingApp != null) {
                    LauncherApp pendingDesktop = pendingApp;
                    pendingApp = null;
                    start(pendingDesktop);
                }
            }
        });
    }

    void completeDirectBootPrewarm() {
        if (!bridgePrewarmOnly) {
            return;
        }
        bridgePrewarmOnly = false;
        embeddedStartEpochStore = callbacks.embeddedStartEpochStore();
        recoverStaleSensorServiceUidOverridesAsync();
    }

    @Override
    public boolean start(LauncherApp app) {
        return start(app, false);
    }

    @Override
    public boolean restart(LauncherApp app) {
        return start(app, true);
    }

    /**
     * Restarts the app hosted in this host without recreating its display or window:
     * removes only the tasks on this host's own display, then launches the same app
     * instance again. Used by the restart toolbar button on floating windows and
     * opened layout windows.
     */
    public boolean restartHostedApp() {
        if (displayId <= DEFAULT_DISPLAY_ID || embeddedSlotClosing[stateSlot]) {
            return false;
        }
        LauncherApp current = slot >= 0 && slot < MAX_WINDOWS ? windowApps[stateSlot] : null;
        if (current == null) {
            current = pendingApp;
        }
        if (current == null) {
            return false;
        }
        final LauncherApp targetApp = current;
        final int targetDisplayId = displayId;
        final int startEpoch = callbacks.embeddedStartEpoch();
        Log.i(TAG, "Restart hosted app: slot=" + slot + ", display=" + targetDisplayId
                + ", package=" + targetApp.packageName);
        invalidateTaskResolution();
        pendingApp = null;
        launchRequestedPackage = "";
        launchRequestedUserId = -1;
        launchRequestedDisplayId = -1;
        try {
            rootExecutor.execute(() -> {
                if (!shouldRunEmbeddedStart(startEpoch) || displayId != targetDisplayId
                        || embeddedSlotClosing[stateSlot]) {
                    return;
                }
                rootInputBridgeClient.removeTasksForPackageOnDisplay(
                        getRootInputBridgeToken(), targetApp.packageName,
                        targetApp.userId(), targetDisplayId);
                mainHandler.post(() -> {
                    if (!shouldRunEmbeddedStart(startEpoch)
                            || displayId != targetDisplayId
                            || embeddedSlotClosing[stateSlot]) {
                        return;
                    }
                    LauncherApp latest = slot >= 0 && slot < MAX_WINDOWS
                            ? windowApps[stateSlot] : null;
                    if (layoutHostMode && latest != null
                            && !latest.isSameInstance(targetApp)) {
                        return;
                    }
                    boolean started = start(targetApp, true);
                    Log.i(TAG, "Restarted hosted app: slot=" + slot
                            + ", display=" + targetDisplayId
                            + ", package=" + targetApp.packageName
                            + ", started=" + started);
                    if (!started) {
                        applyHostedSurfaceAlpha(1f, false);
                        return;
                    }
                    if (targetApp.isShortcutEntry()) {
                        waitForLayoutShortcutAdvance(targetApp, 30000L, () -> {
                        });
                    }
                });
            });
        } catch (RuntimeException e) {
            Log.w(TAG, "Queue hosted app restart failed: slot=" + slot, e);
            return false;
        }
        return true;
    }

    private boolean start(LauncherApp app, boolean forceLaunch) {
        if (!isAvailable()) {
            return false;
        }
        if (embeddedSlotClosing[stateSlot]) {
            return false;
        }
        final int startEpoch = callbacks.embeddedStartEpoch();
        if (!shouldRunEmbeddedStart(startEpoch)) {
            unavailableReason = "启动已取消";
            return false;
        }

        if (displayId < 0 || !hasVirtualDisplay()) {
            int viewWidth = surfaceView.getWidth();
            int viewHeight = surfaceView.getHeight();
            Surface surface = surfaceView.getHolder().getSurface();
            if (viewWidth > 0 && viewHeight > 0 && surface != null && surface.isValid()) {
                createVirtualDisplay(surfaceView.getHolder(), viewWidth, viewHeight);
            }
            if (displayId < 0) {
                pendingApp = app;
                Log.i(TAG, "Defer app start until virtual display ready: slot=" + slot
                        + ", package=" + app.packageName);
                hostedTaskId = -1;
                unavailableReason = "虚拟显示初始化中";
                surfaceView.setVisibility(View.VISIBLE);
                return true;
            }
        }

        boolean enhancedHomeLaunch = app.isHomeEntry()
                && primaryHomeEnhancementActive;
        Intent launcherIntent = app.createLaunchIntent(enhancedHomeLaunch);
        if (app.isHomeEntry()) {
            Log.i(TAG, "Start built-in desktop: slot=" + slot
                    + ", display=" + displayId
                    + ", mode=" + (enhancedHomeLaunch ? "enhanced-home" : "regular-app")
                    + ", component=" + app.componentName.flattenToShortString());
        }

        Intent routedLaunchIntent = layoutHostMode ? null
                : callbacks.consumeRoutedLaunchIntent(slot, app.packageName);
        boolean reusingHostedApp = routedLaunchIntent == null
                && !forceLaunch
                && matchesLaunchRequest(app);
        boolean keepVisibleDuringValidation =
                shouldKeepHostedSurfaceVisibleDuringValidation(app);
        if (HostedSurfaceReusePolicy.shouldBeginReveal(
                reusingHostedApp, hostedTaskId > 0, hostedSurfaceRevealPending,
                keepVisibleDuringValidation)) {
            beginHostedSurfaceReveal(app);
        }
        if (!reusingHostedApp && (floatingMode || callbacks.isMainPaneSlot(slot))) {
            ensureDisplayImeLocalPolicyAsync("main display app launch " + app.packageName);
        }
        boolean b = continueHostedAppStart(app, launcherIntent, routedLaunchIntent,
                startEpoch, reusingHostedApp);
        this.forbidOrientationRequest();
        return b;
    }

    private void forbidOrientationRequest(){
        if (MainActivity.embeddedHosts.length > 0){
            for (int i = 0; i < MainActivity.embeddedHosts.length; i++) {
                EmbeddedAppHost embeddedHost = MainActivity.embeddedHosts[i];
                if (!(embeddedHost instanceof RootVirtualDisplayHost)) {
                    continue;
                }
                RootVirtualDisplayHost rootVirtualDisplayHost = (RootVirtualDisplayHost) embeddedHost;
                int displayId = rootVirtualDisplayHost.getDisplayId();
                String shellCmd = "cmd window set-ignore-orientation-request -d "+ displayId +" true";
                persistentRootShell.run(shellCmd, 10);
            }
        }
    }

    private boolean continueHostedAppStart(LauncherApp app, Intent launcherIntent,
                                           Intent routedLaunchIntent,
                                           int startEpoch,
                                           boolean reusingHostedApp) {
        if (!shouldRunEmbeddedStart(startEpoch) || embeddedSlotClosing[stateSlot]
                || displayId <= DEFAULT_DISPLAY_ID || !hasVirtualDisplay()) {
            unavailableReason = "启动已取消";
            return false;
        }
        if (app.isCurrentUser() && !bridgePrewarmOnly && !floatingMode) {
            syncHostedSensorIsolationAsync(app.packageName);
        }
        if (reusingHostedApp) {
            pendingApp = null;
            unavailableReason = "";
            if (!HostedSurfaceReusePolicy.shouldValidateReusedTask(
                    isImageShareValidationGuardActive(app))) {
                Log.i(TAG, "Keep pending image share launch during duplicate host start: slot="
                        + slot + ", display=" + displayId
                        + ", package=" + app.packageName);
                return true;
            }
            validateReusedHostedApp(app, startEpoch);
            return true;
        }

        pendingApp = null;
        invalidateTaskResolution();

        syncLaunchRoutingSource();
        rootVirtualDisplayBridgeClient.allowNextLaunch(getRootInputBridgeToken(), app.packageName);

        if (app.isShortcutEntry()) {
            return launchAppShortcutInHost(app, startEpoch);
        }

        // When ActivityOptions launch is unavailable (non-system install), the fallback
        // shell command can only carry action/categories/component. Any routed launch
        // extras and flags from the source app would be lost. Start the original intent
        // through the root bridge, which parcels the complete Intent.
        boolean waitForImageReady = routedLaunchIntent != null
                && routedLaunchIntent.getBooleanExtra(
                MainActivity.EXTRA_IMAGE_SHARE_ROUTE, false)
                && routedLaunchIntent.getBooleanExtra(
                MainActivity.EXTRA_IMAGE_SHARE_WAIT_FOR_APP_READY, false);
        int adoptedTaskId = routedLaunchIntent == null
                ? -1 : routedLaunchIntent.getIntExtra(
                CrossAppLaunchRoutingPolicy.EXTRA_ADOPT_EXISTING_TASK, -1);
        if (adoptedTaskId > 0) {
            boolean allowFallback = routedLaunchIntent.getBooleanExtra(
                    CrossAppLaunchRoutingPolicy.EXTRA_ADOPT_FALLBACK_LAUNCH, false);
            return adoptExternalHostedTask(app, adoptedTaskId, startEpoch, allowFallback);
        }
        if (routedLaunchIntent != null
                && (!systemLaunchAvailable || skipActivityOptionsLaunch)
                && !waitForImageReady
                && startRoutedIntentViaRootBridge(routedLaunchIntent, app, startEpoch)) {
            launchRequestedPackage = app.packageName;
            launchRequestedUserId = app.userId();
            launchRequestedDisplayId = displayId;
            if (routedLaunchIntent.getBooleanExtra(
                    MainActivity.EXTRA_IMAGE_SHARE_ROUTE, false)) {
                armImageShareValidationGuard();
                ComponentName initialComponent = routedLaunchIntent.getComponent();
                scheduleImageShareReadinessChecks(app,
                        initialComponent == null ? null : initialComponent.getClassName());
            }
            scheduleHostedTaskResolution("routed launch " + app.packageName);
            unavailableReason = "";
            return true;
        }

        boolean directImageShare = routedLaunchIntent != null
                && routedLaunchIntent.getBooleanExtra(
                MainActivity.EXTRA_IMAGE_SHARE_ROUTE, false)
                && !routedLaunchIntent.getBooleanExtra(
                MainActivity.EXTRA_IMAGE_SHARE_WAIT_FOR_APP_READY, false);
        if (directImageShare && systemLaunchAvailable
                && !skipActivityOptionsLaunch
                && startWithActivityOptions(
                routedLaunchIntent, app, startEpoch, false)) {
            launchRequestedPackage = app.packageName;
            launchRequestedUserId = app.userId();
            launchRequestedDisplayId = displayId;
            armImageShareValidationGuard();
            scheduleHostedTaskResolution("direct image share " + app.packageName);
            ComponentName initialComponent = routedLaunchIntent.getComponent();
            scheduleImageShareReadinessChecks(app,
                    initialComponent == null ? null : initialComponent.getClassName());
            unavailableReason = "";
            return true;
        }

        if (routedLaunchIntent != null && systemLaunchAvailable
                && !skipActivityOptionsLaunch
                && startWithActivityOptions(launcherIntent, app, startEpoch, true)) {
            launchRequestedPackage = app.packageName;
            launchRequestedUserId = app.userId();
            launchRequestedDisplayId = displayId;
            scheduleRoutedLaunch(app, routedLaunchIntent, startEpoch, displayId);
            unavailableReason = "";
            return true;
        }

        Intent requestedLaunchIntent = routedLaunchIntent != null
                ? routedLaunchIntent : launcherIntent;
        boolean preferDirectUserLaunch = routedLaunchIntent == null
                && !app.isHomeEntry();
        if (!preferDirectUserLaunch
                && systemLaunchAvailable && !skipActivityOptionsLaunch
                && startWithActivityOptions(requestedLaunchIntent,
                app, startEpoch, routedLaunchIntent == null)) {
            launchRequestedPackage = app.packageName;
            launchRequestedUserId = app.userId();
            launchRequestedDisplayId = displayId;
            scheduleHostedTaskResolution("launch " + app.packageName);
            unavailableReason = "";
            return true;
        }

        ComponentName componentName = resolveLaunchComponent(requestedLaunchIntent);
        if (componentName != null) {
            String command = buildDisplayStartCommand(
                    requestedLaunchIntent, componentName, app);
            // Also applies to slot launches: an app task left on the default display
            // after OneStep restarted can otherwise capture the launch and appear on the
            // physical screen instead of inside this slot's virtual display.
            boolean removeStaleTasks = true;
            launchRequestedPackage = app.packageName;
            launchRequestedUserId = app.userId();
            launchRequestedDisplayId = displayId;
            if (removeStaleTasks) {
                // A running task stays on its old display when am start targets another
                // one ("delivered to currently running top-most instance"), leaving the
                // window black. Removing tasks whose base component belongs to this
                // package clears stale host tasks (including WebAPK tasks whose top
                // activity belongs to Chrome) before the replacement launches here.
                final String packageName = app.packageName;
                final int userId = app.userId();
                final String startCommand = command;
                final String description = "start " + packageName
                        + " on display " + displayId;
                rootExecutor.execute(() -> {
                    if (!shouldRunEmbeddedStart(startEpoch)) {
                        return;
                    }
                    rootInputBridgeClient.removeTasksForPackage(
                            getRootInputBridgeToken(), packageName, userId);
                    if (!shouldRunEmbeddedStart(startEpoch)) {
                        return;
                    }
                    runStartCommandAsync(startCommand, startEpoch, description);
                });
            } else {
                runStartCommandAsync(command, startEpoch,
                        "start " + app.packageName + " on display " + displayId);
            }
            scheduleHostedTaskResolution("launch " + app.packageName);
            unavailableReason = "";
            return true;
        }

        unavailableReason = "没有可用的 display 启动权限";
        launchRequestedPackage = "";
        launchRequestedUserId = -1;
        launchRequestedDisplayId = -1;
        return false;
    }

    private boolean startRoutedIntentViaRootBridge(Intent routedLaunchIntent,
                                                   LauncherApp app, int startEpoch) {
        if (!shouldRunEmbeddedStart(startEpoch) || embeddedSlotClosing[stateSlot]
                || displayId <= DEFAULT_DISPLAY_ID || !hasVirtualDisplay()) {
            unavailableReason = "启动已取消";
            return false;
        }
        // Routed launches (for example a container app starting a secondary activity
        // with extras) can reuse a stale task on another display. Remove old tasks first.
        rootInputBridgeClient.removeTasksForPackage(
                getRootInputBridgeToken(), app.packageName, app.userId());
        if (!shouldRunEmbeddedStart(startEpoch) || embeddedSlotClosing[stateSlot]) {
            unavailableReason = "启动已取消";
            return false;
        }
        Intent displayIntent = new Intent(routedLaunchIntent);
        displayIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        boolean started = rootVirtualDisplayBridgeClient.startActivityAsUser(
                getRootInputBridgeToken(), displayIntent,
                android.os.Process.myUserHandle().hashCode(),
                app.userId(), displayId);
        if (!started) {
            unavailableReason = "root bridge routed launch failed";
            Log.w(TAG, "Start routed intent via root bridge failed: slot=" + slot
                    + ", package=" + app.packageName + ", user=" + app.userId()
                    + ", display=" + displayId + ", intent=" + routedLaunchIntent);
            return false;
        }
        Log.i(TAG, "Start routed intent via root bridge: slot=" + slot
                + ", package=" + app.packageName + ", user=" + app.userId()
                + ", display=" + displayId
                + ", flags=0x" + Integer.toHexString(routedLaunchIntent.getFlags())
                + ", intent=" + routedLaunchIntent);
        return true;
    }

    private boolean adoptExternalHostedTask(LauncherApp app, int taskId, int startEpoch,
                                            boolean allowFallbackLaunch) {
        if (!shouldRunEmbeddedStart(startEpoch) || embeddedSlotClosing[stateSlot]
                || displayId <= DEFAULT_DISPLAY_ID || !hasVirtualDisplay()) {
            unavailableReason = "启动已取消";
            callbacks.onHostedTaskAdopted(slot, app, taskId, false);
            return false;
        }
        final int targetDisplayId = displayId;
        final int adoptedTaskId = taskId;
        final int previousHostedTaskId = hostedTaskId;
        launchRequestedPackage = app.packageName;
        launchRequestedUserId = app.userId();
        launchRequestedDisplayId = targetDisplayId;
        hostedTaskId = -1;
        invalidateTaskResolution();
        unavailableReason = "";
        if (adoptedTaskId == previousHostedTaskId) {
            // The task is already on this host's display (for example an app that was
            // put in the background from the same slot); just verify and reveal it.
            hostedTaskId = adoptedTaskId;
            callbacks.onHostedTaskAdopted(slot, app, adoptedTaskId, true);
            validateReusedHostedApp(app, startEpoch);
            return true;
        }
        try {
            rootExecutor.execute(() -> {
                if (!shouldRunEmbeddedStart(startEpoch)) {
                    mainHandler.post(() -> callbacks.onHostedTaskAdopted(
                            slot, app, adoptedTaskId, false));
                    return;
                }
                boolean moved = rootInputBridgeClient.moveTaskToDisplayQuiet(
                        getRootInputBridgeToken(), adoptedTaskId, targetDisplayId);
                Log.i(TAG, "Adopt external task: slot=" + slot
                        + ", package=" + app.packageName
                        + ", task=" + adoptedTaskId
                        + ", display=" + targetDisplayId
                        + ", moved=" + moved);
                mainHandler.post(() -> {
                    if (!shouldRunEmbeddedStart(startEpoch)
                            || displayId != targetDisplayId
                            || embeddedSlotClosing[stateSlot]) {
                        callbacks.onHostedTaskAdopted(slot, app, adoptedTaskId, false);
                        return;
                    }
                    callbacks.onHostedTaskAdopted(slot, app, adoptedTaskId, moved);
                    if (moved) {
                        scheduleHostedTaskResolution("adopted task " + app.packageName);
                        return;
                    }
                    unavailableReason = "任务移动失败";
                    Log.w(TAG, "Adopt external task failed: slot=" + slot
                            + ", package=" + app.packageName
                            + ", task=" + adoptedTaskId
                            + ", display=" + targetDisplayId);
                    if (allowFallbackLaunch) {
                        // A stale recent-task entry can point at a task that no longer
                        // exists; fall back to a normal launch instead of leaving the slot
                        // blank.
                        launchRequestedPackage = "";
                        launchRequestedUserId = -1;
                        launchRequestedDisplayId = -1;
                        hostedTaskId = -1;
                        unavailableReason = "";
                        boolean live = start(app);
                        setLiveAppVisibleSafely(live
                                && !isHostedSurfaceRevealPending(app));
                    }
                });
            });
        } catch (RuntimeException e) {
            unavailableReason = "任务移动失败";
            callbacks.onHostedTaskAdopted(slot, app, taskId, false);
            Log.w(TAG, "Queue adopted task move failed: slot=" + slot
                    + ", package=" + app.packageName, e);
            return false;
        }
        return true;
    }

    /** Current hosted task id, or -1 when it has not been resolved yet. */
    int getHostedTaskId() {
        return hostedTaskId;
    }

    /**
     * Reports the task currently visible on this host's display. Resolves it on demand
     * through the task stack list when the launch has not recorded it yet.
     */
    void requestHostedTaskId(java.util.function.IntConsumer callback) {
        if (callback == null) {
            return;
        }
        int known = hostedTaskId;
        if (known > 0) {
            callback.accept(known);
            return;
        }
        final int targetDisplayId = displayId;
        final LauncherApp currentApp = slot >= 0 && slot < MAX_WINDOWS
                ? windowApps[stateSlot] : null;
        if (targetDisplayId <= DEFAULT_DISPLAY_ID || currentApp == null) {
            callback.accept(-1);
            return;
        }
        final String instanceKey = currentApp.instanceKey();
        try {
            rootExecutor.execute(() -> {
                ShellCommandResult stackList = runPrivilegedCommand(
                        TASK_STACK_LIST_COMMAND, "resolve task before transfer", false);
                int resolved = stackList.exitCode == 0 && !TextUtils.isEmpty(stackList.output)
                        ? findVisibleHostedTaskId(stackList.output, targetDisplayId, currentApp)
                        : -1;
                mainHandler.post(() -> {
                    LauncherApp latest = slot >= 0 && slot < MAX_WINDOWS
                            ? windowApps[stateSlot] : null;
                    if (displayId != targetDisplayId || latest == null
                            || !TextUtils.equals(instanceKey, latest.instanceKey())) {
                        callback.accept(-1);
                        return;
                    }
                    if (resolved > 0) {
                        hostedTaskId = resolved;
                    }
                    callback.accept(resolved);
                });
            });
        } catch (RuntimeException e) {
            callback.accept(-1);
        }
    }

    private boolean launchAppShortcutInHost(LauncherApp app, int startEpoch) {
        if (!shouldRunEmbeddedStart(startEpoch) || embeddedSlotClosing[stateSlot]
                || displayId <= DEFAULT_DISPLAY_ID || !hasVirtualDisplay()) {
            unavailableReason = "启动已取消";
            return false;
        }
        // Shortcut entries can launch a WebAPK shell whose task still exists on the
        // default display (for example after OneStep restarted). Remove only stale tasks
        // on the default display: a layout can host several shortcuts from the same
        // package (e.g. 小X分身 shortcuts), and those are already on OneStep displays.
        rootInputBridgeClient.removeStaleTasksForShortcut(
                getRootInputBridgeToken(), app.packageName, app.userId());
        Intent shortcutIntent = app.createLaunchIntent();
        boolean launched = false;
        if (shortcutIntent != null && !skipActivityOptionsLaunch) {
            // Reuse the normal ActivityOptions path with the shortcut's own explicit
            // intent. LauncherApps.startShortcut would be blocked as a background
            // activity launch when invoked from the shell-UID helper.
            launched = startWithActivityOptions(shortcutIntent, app, startEpoch, false);
        }
        if (!launched) {
            unavailableReason = "快捷方式启动失败";
            launchRequestedPackage = "";
            launchRequestedUserId = -1;
            launchRequestedDisplayId = -1;
            return false;
        }
        launchRequestedPackage = app.packageName;
        launchRequestedUserId = app.userId();
        launchRequestedDisplayId = displayId;
        scheduleHostedTaskResolution("shortcut " + app.packageName);
        unavailableReason = "";
        Log.i(TAG, "Start shortcut in host: slot=" + slot + ", package=" + app.packageName
                + ", shortcut=" + app.shortcutId() + ", user=" + app.userId()
                + ", display=" + displayId);
        return true;
    }

    private String buildDisplayStartCommand(Intent launchIntent,
                                            ComponentName componentName,
                                            LauncherApp app) {
        StringBuilder command = new StringBuilder("am start --display ")
                .append(displayId)
                .append(" --user ")
                .append(app.userId());
        if ((launchIntent.getFlags() & Intent.FLAG_ACTIVITY_NO_ANIMATION) != 0) {
            command.append(" --activity-no-animation");
        }
        if (!TextUtils.isEmpty(launchIntent.getAction())) {
            command.append(" -a ").append(shellQuote(launchIntent.getAction()));
        }
        Set<String> categories = launchIntent.getCategories();
        if (categories != null) {
            for (String category : categories) {
                command.append(" -c ").append(shellQuote(category));
            }
        }
        if (launchIntent.getBooleanExtra(
                OneStepPrimaryHomePolicy.EXTRA_EMBEDDED_PRIMARY_HOME, false)) {
            command.append(" --ez ")
                    .append(shellQuote(
                            OneStepPrimaryHomePolicy.EXTRA_EMBEDDED_PRIMARY_HOME))
                    .append(" true");
        }
        if (!app.isHomeEntry() && usesOemCloneResolver()) {
            // The OEM launcher adds these after the user has selected an app instance.
            // Supplying them with an explicit --user makes each top-bar icon launch directly.
            command.append(" --ez ")
                    .append(shellQuote(EXTRA_XSPACE_AUTHORIZED))
                    .append(" true")
                    .append(" --ei ")
                    .append(shellQuote(EXTRA_XSPACE_TARGET_USER))
                    .append(' ')
                    .append(app.userId())
                    .append(" --ez ")
                    .append(shellQuote(EXTRA_CLONE_RESOLVER_CONFIRMED))
                    .append(" true")
                    .append(" --ei ")
                    .append(shellQuote(EXTRA_CLONE_RESOLVER_CALLING_USER))
                    .append(' ')
                    .append(android.os.Process.myUserHandle().hashCode())
                    .append(" --es ")
                    .append(shellQuote(EXTRA_CLONE_RESOLVER_CALLING_PACKAGE))
                    .append(' ')
                    .append(shellQuote(owner.getPackageName()));
        }
        return command.append(" -n ")
                .append(shellQuote(componentName.flattenToShortString()))
                .toString();
    }

    private boolean usesOemCloneResolver() {
        return "nubia".equalsIgnoreCase(Build.MANUFACTURER)
                || "zte".equalsIgnoreCase(Build.MANUFACTURER);
    }

    private void scheduleRoutedLaunch(LauncherApp app, Intent routedLaunchIntent,
                                      int startEpoch, int targetDisplayId) {
        final int generation = ++routedLaunchGeneration;
        final Intent routedIntent = new Intent(routedLaunchIntent);
        if (routedIntent.getBooleanExtra(
                MainActivity.EXTRA_IMAGE_SHARE_WAIT_FOR_APP_READY, false)) {
            armImageShareValidationGuard();
            scheduleRoutedImageShareAppReadyCheck(
                    generation, app, routedIntent, startEpoch, targetDisplayId,
                    0, "", 0);
            return;
        }
        mainHandler.postDelayed(() -> launchRoutedIntentIfCurrent(
                generation, app, routedIntent, startEpoch, targetDisplayId),
                ROUTED_LAUNCH_AFTER_MAIN_DELAY_MS);
    }

    private void scheduleRoutedImageShareAppReadyCheck(
            int generation, LauncherApp app, Intent routedIntent,
            int startEpoch, int targetDisplayId, int attempt,
            String previousTopActivity, int stableScans) {
        if (attempt < 0 || attempt >= ROUTED_IMAGE_SHARE_APP_READY_RETRY_MS.length) {
            return;
        }
        mainHandler.postDelayed(() -> checkRoutedImageShareAppReady(
                generation, app, routedIntent, startEpoch, targetDisplayId,
                attempt, previousTopActivity, stableScans),
                ROUTED_IMAGE_SHARE_APP_READY_RETRY_MS[attempt]);
    }

    private void checkRoutedImageShareAppReady(
            int generation, LauncherApp app, Intent routedIntent,
            int startEpoch, int targetDisplayId, int attempt,
            String previousTopActivity, int stableScans) {
        if (!isCurrentRoutedLaunch(
                generation, app, startEpoch, targetDisplayId)) {
            return;
        }
        try {
            rootExecutor.execute(() -> {
                ShellCommandResult stackList = runPrivilegedCommand(
                        TASK_STACK_LIST_COMMAND,
                        "wait for routed share app " + app.packageName, false);
                String topActivity = stackList.exitCode == 0
                        && !TextUtils.isEmpty(stackList.output)
                        ? HostedTaskParser.findVisibleTopActivity(
                        stackList.output, targetDisplayId, app.packageName) : "";
                int nextStableScans = TextUtils.isEmpty(topActivity) ? 0
                        : TextUtils.equals(previousTopActivity, topActivity)
                        ? stableScans + 1 : 1;
                mainHandler.post(() -> {
                    if (!isCurrentRoutedLaunch(
                            generation, app, startEpoch, targetDisplayId)) {
                        return;
                    }
                    boolean finalAttempt = attempt + 1
                            >= ROUTED_IMAGE_SHARE_APP_READY_RETRY_MS.length;
                    if (nextStableScans >= ROUTED_IMAGE_SHARE_STABLE_SCANS
                            || finalAttempt) {
                        Log.i(TAG, "Routed share app initialization complete: slot=" + slot
                                + ", display=" + targetDisplayId
                                + ", package=" + app.packageName
                                + ", component=" + topActivity
                                + ", stableScans=" + nextStableScans
                                + ", fallback=" + (nextStableScans
                                < ROUTED_IMAGE_SHARE_STABLE_SCANS));
                        launchRoutedIntentIfCurrent(
                                generation, app, routedIntent,
                                startEpoch, targetDisplayId);
                        return;
                    }
                    scheduleRoutedImageShareAppReadyCheck(
                            generation, app, routedIntent, startEpoch,
                            targetDisplayId, attempt + 1,
                            topActivity, nextStableScans);
                });
            });
        } catch (RuntimeException e) {
            scheduleRoutedImageShareAppReadyCheck(
                    generation, app, routedIntent, startEpoch,
                    targetDisplayId, attempt + 1, "", 0);
        }
    }

    private void launchRoutedIntentIfCurrent(
            int generation, LauncherApp app, Intent routedIntent,
            int startEpoch, int targetDisplayId) {
        if (!isCurrentRoutedLaunch(
                generation, app, startEpoch, targetDisplayId)) {
            return;
        }
        rootVirtualDisplayBridgeClient.allowNextLaunch(getRootInputBridgeToken(), app.packageName);
        boolean routed = startWithActivityOptions(
                routedIntent, app, startEpoch, false);
        if (routed && routedIntent.getBooleanExtra(
                MainActivity.EXTRA_IMAGE_SHARE_ROUTE, false)) {
            armImageShareValidationGuard();
            ComponentName initialComponent = routedIntent.getComponent();
            scheduleImageShareReadinessChecks(app,
                    initialComponent == null
                            ? null : initialComponent.getClassName());
        }
        scheduleHostedTaskResolution((routed ? "routed launch "
                : "launcher fallback after routed launch failure ") + app.packageName);
        // The launcher task remains visible if an app-owned routing activity exits.
        unavailableReason = "";
        routedLaunchGeneration++;
    }

    private boolean isCurrentRoutedLaunch(
            int generation, LauncherApp app,
            int startEpoch, int targetDisplayId) {
        LauncherApp currentApp = slot >= 0 && slot < windowApps.length
                ? windowApps[stateSlot] : null;
        return generation == routedLaunchGeneration
                && targetDisplayId == displayId
                && shouldRunEmbeddedStart(startEpoch)
                && !embeddedSlotClosing[stateSlot]
                && currentApp != null
                && currentApp.isSameInstance(app);
    }

    private void validateReusedHostedApp(LauncherApp app, int startEpoch) {
        if (hostedTaskValidationInFlight
                || displayId <= DEFAULT_DISPLAY_ID) {
            return;
        }
        final int generation = ++hostedTaskValidationGeneration;
        final int targetDisplayId = displayId;
        final String targetPackage = app.packageName;
        hostedTaskValidationInFlight = true;
        try {
            rootExecutor.execute(() -> {
                ShellCommandResult stackList = runPrivilegedCommand(
                        TASK_STACK_LIST_COMMAND, "validate reused hosted app", false);
                int resolvedTaskId = stackList.exitCode == 0
                        && !TextUtils.isEmpty(stackList.output)
                        ? findVisibleHostedTaskId(
                        stackList.output, targetDisplayId, app) : -1;
                boolean scanSucceeded = stackList.exitCode == 0
                        && !TextUtils.isEmpty(stackList.output);
                mainHandler.post(() -> {
                    if (generation != hostedTaskValidationGeneration) {
                        return;
                    }
                    hostedTaskValidationInFlight = false;
                    LauncherApp currentApp = slot >= 0 && slot < MAX_WINDOWS
                            ? windowApps[stateSlot] : null;
                    if (!scanSucceeded || targetDisplayId != displayId
                            || !shouldRunEmbeddedStart(startEpoch)
                            || embeddedSlotClosing[stateSlot]
                            || currentApp == null
                            || !currentApp.isSameInstance(app)
                            || !TextUtils.equals(launchRequestedPackage, targetPackage)
                            || launchRequestedUserId != app.userId()
                            || launchRequestedDisplayId != targetDisplayId) {
                        return;
                    }
                    if (resolvedTaskId > 0) {
                        hostedTaskId = resolvedTaskId;
                        scheduleHostedSurfaceReveal(app, targetDisplayId);
                        return;
                    }
                    Log.w(TAG, "Restart hosted app after stale task reuse: slot=" + slot
                            + ", display=" + targetDisplayId
                            + ", package=" + targetPackage);
                    hostedTaskId = -1;
                    launchRequestedPackage = "";
                    launchRequestedUserId = -1;
                    launchRequestedDisplayId = -1;
                    boolean live = start(app);
                    setLiveAppVisibleSafely(live && !isHostedSurfaceRevealPending(app));
                    if (!live) {
                        unavailableReason = "应用任务已结束，重新启动失败";
                    }
                });
            });
        } catch (RuntimeException e) {
            hostedTaskValidationInFlight = false;
        }
    }

    private void syncHostedSensorIsolation(String packageName) {
        if (TextUtils.isEmpty(packageName)) {
            resetSensorServiceUidOverride();
            return;
        }
        if (TextUtils.equals(sensorServiceIdlePackage, packageName)
                && sensorServiceUidOverrideConfirmed) {
            return;
        }
        if (!resetSensorServiceUidOverride()) {
            return;
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            Log.w(TAG, "SensorService UID isolation requires Android 9 or newer: package="
                    + packageName);
            return;
        }
        if (!isSafeSensorUidOverrideTarget(packageName)) {
            return;
        }
        String command = buildSensorUidIdleCommand(packageName);
        recordSensorUidOverride(packageName);
        sensorServiceIdlePackage = packageName;
        sensorServiceUidOverrideConfirmed = false;
        ShellCommandResult result = runPrivilegedCommand(command,
                "isolate hosted sensors for " + packageName, true);
        String output = result.output == null ? "" : result.output;
        if (result.exitCode == 0 && output.contains("__ONESTEP_SENSOR_UID_IDLE")) {
            sensorServiceUidOverrideConfirmed = true;
            Log.i(TAG, "SensorService UID isolation active: slot=" + slot
                    + ", display=" + displayId + ", package=" + packageName
                    + ", mode=uid");
        } else {
            Log.w(TAG, "SensorService UID isolation unavailable: slot=" + slot
                    + ", display=" + displayId + ", package=" + packageName);
            if (result.exitCode > 0) {
                sensorServiceIdlePackage = "";
                sensorServiceUidOverrideConfirmed = false;
                clearSensorUidOverrideRecord(packageName);
            } else {
                resetSensorServiceUidOverride();
            }
        }
    }

    private void syncHostedSensorIsolationAsync(String packageName) {
        final int generation = ++sensorPolicyGeneration;
        try {
            sensorPolicyExecutor.execute(() -> {
                if (generation != sensorPolicyGeneration || callbacks.isActivityDestroyed()) {
                    return;
                }
                syncHostedSensorIsolation(packageName);
            });
        } catch (RuntimeException e) {
            Log.w(TAG, "Queue hosted sensor isolation failed: slot=" + slot
                    + ", package=" + packageName + ", error="
                    + e.getClass().getSimpleName());
        }
    }

    private void resetSensorServiceUidOverrideAsync() {
        final int generation = ++sensorPolicyGeneration;
        try {
            sensorPolicyExecutor.execute(() -> {
                if (generation == sensorPolicyGeneration) {
                    resetSensorServiceUidOverride();
                }
            });
        } catch (RuntimeException e) {
            Log.w(TAG, "Queue hosted sensor reset failed: slot=" + slot
                    + ", error=" + e.getClass().getSimpleName());
        }
    }

    private boolean isSafeSensorUidOverrideTarget(String packageName) {
        try {
            ApplicationInfo applicationInfo = packageManager.getApplicationInfo(
                    packageName, 0);
            int uid = applicationInfo.uid;
            int appId = Math.floorMod(uid, 100000);
            if (appId < 10000 || uid == android.os.Process.myUid()) {
                Log.w(TAG, "Refuse sensor UID isolation for system/self UID: package="
                        + packageName + ", uid=" + uid);
                return false;
            }
            String[] uidPackages = packageManager.getPackagesForUid(uid);
            if (uidPackages == null || uidPackages.length != 1
                    || !TextUtils.equals(uidPackages[0], packageName)) {
                Log.w(TAG, "Refuse sensor UID isolation for shared UID: package="
                        + packageName + ", uid=" + uid);
                return false;
            }
            return true;
        } catch (PackageManager.NameNotFoundException | RuntimeException e) {
            Log.w(TAG, "Resolve sensor isolation UID failed for " + packageName + ": "
                    + e.getClass().getSimpleName());
            return false;
        }
    }

    private boolean resetSensorServiceUidOverride() {
        String packageName = sensorServiceIdlePackage;
        if (TextUtils.isEmpty(packageName)) {
            return true;
        }
        String command = buildSensorUidResetCommand(packageName);
        ShellCommandResult result = runPrivilegedCommand(command,
                "restore hosted sensors for " + packageName, true);
        String output = result.output == null ? "" : result.output;
        if (result.exitCode == 0 && output.contains("__ONESTEP_SENSOR_UID_RESET")) {
            sensorServiceIdlePackage = "";
            sensorServiceUidOverrideConfirmed = false;
            clearSensorUidOverrideRecord(packageName);
            return true;
        } else {
            Log.w(TAG, "Restore SensorService UID state failed: package=" + packageName);
            return false;
        }
    }

    private String buildSensorUidIdleCommand(String packageName) {
        int userId = getCurrentAndroidUserId();
        String quotedPackage = shellQuote(packageName);
        String command = "if cmd sensorservice set-uid-state " + quotedPackage
                + " idle --user " + userId + " >/dev/null 2>&1; then "
                + "echo __ONESTEP_SENSOR_UID_IDLE mode=user; ";
        if (userId == 0) {
            command += "elif cmd sensorservice set-uid-state " + quotedPackage
                    + " idle >/dev/null 2>&1; then "
                    + "echo __ONESTEP_SENSOR_UID_IDLE mode=legacy; ";
        }
        return command
                + "else echo __ONESTEP_SENSOR_UID_IDLE unavailable; exit 1; fi";
    }

    private String buildSensorUidResetCommand(String packageName) {
        int userId = getCurrentAndroidUserId();
        String quotedPackage = shellQuote(packageName);
        String command = "if cmd sensorservice reset-uid-state " + quotedPackage
                + " --user " + userId + " >/dev/null 2>&1; then "
                + "echo __ONESTEP_SENSOR_UID_RESET mode=user; ";
        if (userId == 0) {
            command += "elif cmd sensorservice reset-uid-state " + quotedPackage
                    + " >/dev/null 2>&1; then "
                    + "echo __ONESTEP_SENSOR_UID_RESET mode=legacy; ";
        }
        return command
                + "else echo __ONESTEP_SENSOR_UID_RESET unavailable; exit 1; fi";
    }

    private int getCurrentAndroidUserId() {
        return Math.max(0, android.os.Process.myUid() / 100000);
    }

    private void recoverStaleSensorServiceUidOverrides() {
        synchronized (owner) {
            if (!callbacks.claimStaleSensorUidOverrideRecovery()) {
                return;
            }
        }

        Set<String> packages = getRecordedSensorUidOverrides();
        for (String packageName : packages) {
            ShellCommandResult result = runPrivilegedCommand(
                    buildSensorUidResetCommand(packageName),
                    "recover stale sensor state for " + packageName, true);
            String output = result.output == null ? "" : result.output;
            if (result.exitCode == 0
                    && output.contains("__ONESTEP_SENSOR_UID_RESET")) {
                clearSensorUidOverrideRecord(packageName);
            } else {
                Log.w(TAG, "Stale SensorService UID state remains: package="
                        + packageName);
            }
        }
    }

    private void recoverStaleSensorServiceUidOverridesAsync() {
        try {
            sensorPolicyExecutor.execute(this::recoverStaleSensorServiceUidOverrides);
        } catch (RuntimeException e) {
            Log.w(TAG, "Queue stale sensor state recovery failed: "
                    + e.getClass().getSimpleName());
        }
    }

    /** Defers virtual display rebuilds while an interactive drag/resize is in progress. */
    public void suspendContainerResize(boolean suspended) {
        containerResizeSuspended = suspended;
    }

    @Override
    public void refreshContainerSize() {
        refreshContainerSize(false);
    }

    @Override
    public void refreshContainerSize(boolean forceVirtualDisplayResize) {
        if (embeddedSlotClosing[stateSlot]) {
            return;
        }
        int viewWidth = surfaceView.getWidth();
        int viewHeight = surfaceView.getHeight();
        if (!hasVirtualDisplay() || displayId < 0 || viewWidth <= 0 || viewHeight <= 0) {
            return;
        }
        if (containerResizeSuspended) {
            // The finger is still down: keep the current buffer and let the compositor
            // scale it. The display is rebuilt once the gesture finishes.
            keepVirtualDisplaySurfaceSize(
                    surfaceView.getHolder(), viewWidth, viewHeight);
            return;
        }
        if (callbacks.isWindowFrameAnimationRunning()) {
            return;
        }
        refreshVirtualDisplaySize(
                surfaceView.getHolder(), viewWidth, viewHeight, forceVirtualDisplayResize);
    }

    boolean needsSizeRefreshForTargetAspect(int targetWidth, int targetHeight) {
        // Slot displays no longer follow their view aspect, so a layout change never needs a
        // virtual display resize.
        return floatingMode && VirtualDisplayViewportPolicy.shouldRefreshForTargetAspect(
                displayWidth, displayHeight, targetWidth, targetHeight);
    }

    /**
     * Floating-ball Back is intentionally blocked when the hosted task has only one
     * Activity left. Dispatching Back at that point finishes the task and the normal
     * task-removal recovery promotes another slot, which is not the expected behavior
     * for this gesture.
     */
    public void sendBackFromFloatingBall(
            java.util.function.Consumer<Boolean> completion) {
        LauncherApp app = slot >= 0 && slot < MAX_WINDOWS ? windowApps[stateSlot] : null;
        int targetDisplayId = displayId;
        int targetTaskId = hostedTaskId;
        if (app == null || app.isHomeEntry() || targetDisplayId <= DEFAULT_DISPLAY_ID
                || targetTaskId <= 0 || !isMainDisplaySlot(slot)) {
            if (completion != null) {
                completion.accept(false);
            }
            return;
        }
        try {
            rootExecutor.execute(() -> {
                ShellCommandResult activities = runPrivilegedCommand(
                        "dumpsys activity activities", "check task before floating-ball back",
                        false);
                int activityCount = activities.exitCode == 0
                        ? HostedTaskParser.findTaskActivityCount(
                                activities.output, targetTaskId)
                        : -1;
                mainHandler.post(() -> {
                    if (slot < 0 || slot >= MAX_WINDOWS || displayId != targetDisplayId
                            || !isMainDisplaySlot(slot) || embeddedSlotClosing[stateSlot]
                            || windowApps[stateSlot] == null
                            || !app.isSameInstance(windowApps[stateSlot])) {
                        if (completion != null) completion.accept(false);
                        return;
                    }
                    if (activityCount <= 1) {
                        Log.i(TAG, "Floating-ball Back blocked: task=" + targetTaskId
                                + " activityCount=" + activityCount + " slot=" + slot);
                        if (completion != null) completion.accept(false);
                        return;
                    }
                    sendBack();
                    if (completion != null) completion.accept(true);
                });
            });
        } catch (RuntimeException e) {
            Log.w(TAG, "Queue floating-ball Back precheck failed: "
                    + e.getClass().getSimpleName());
            if (completion != null) completion.accept(false);
        }
    }

    @Override
    public void sendBack() {
        if (displayId <= DEFAULT_DISPLAY_ID) {
            return;
        }
        LauncherApp app = slot >= 0 && slot < MAX_WINDOWS ? windowApps[stateSlot] : null;
        int targetDisplayId = displayId;
        int targetTaskId = hostedTaskId;
        int generation = ++backExitCheckGeneration;
        if (HostedBackDispatchPolicy.shouldDispatchBeforeExitCheck(
                app != null, app != null && app.isHomeEntry(), isMainDisplaySlot(slot))) {
            // A single Activity can still own a Fragment, WebView, or Compose back stack.
            // Always let the hosted app consume Back before deciding whether its task exited.
            injectBackAndScheduleExitCheck(
                    app, targetDisplayId, targetTaskId, generation);
            return;
        }
        injectKeyDirectAsync(KeyEvent.KEYCODE_BACK, "back display " + displayId);
    }

    private void injectBackAndScheduleExitCheck(LauncherApp app, int targetDisplayId,
                                                int targetTaskId, int generation) {
        injectKeyDirectAsync(KeyEvent.KEYCODE_BACK, "back display " + targetDisplayId);
        scheduleBackExitCheck(app, targetDisplayId, targetTaskId,
                generation, 0, 0);
    }

    private void scheduleBackExitCheck(LauncherApp app, int targetDisplayId,
                                       int targetTaskId, int generation, int attempt,
                                       int consecutiveMissingScans) {
        if (attempt < 0 || attempt >= BACK_EXIT_CHECK_DELAYS_MS.length) {
            return;
        }
        mainHandler.postDelayed(() -> runBackExitCheck(
                        app, targetDisplayId, targetTaskId, generation, attempt,
                        consecutiveMissingScans),
                BACK_EXIT_CHECK_DELAYS_MS[attempt]);
    }

    private void runBackExitCheck(LauncherApp app, int targetDisplayId,
                                  int targetTaskId, int generation, int attempt,
                                  int consecutiveMissingScans) {
        if (!isCurrentBackExitCheck(app, targetDisplayId, generation)) {
            return;
        }
        try {
            rootExecutor.execute(() -> {
                ShellCommandResult stackList = runPrivilegedCommand(
                        TASK_STACK_LIST_COMMAND, "check app after back", false);
                boolean scanSucceeded = stackList.exitCode == 0
                        && !TextUtils.isEmpty(stackList.output);
                boolean taskPresent = scanSucceeded && (targetTaskId > 0
                        ? HostedTaskParser.containsTaskOnDisplay(
                        stackList.output, targetDisplayId, targetTaskId)
                        : HostedTaskParser.findHostedTaskId(
                        stackList.output, targetDisplayId, app.packageName) > 0);
                mainHandler.post(() -> finishBackExitCheck(
                        app, targetDisplayId, targetTaskId, generation, attempt,
                        consecutiveMissingScans, scanSucceeded, taskPresent));
            });
        } catch (RuntimeException e) {
            Log.w(TAG, "Queue app exit check after back failed for slot " + slot + ": "
                    + e.getClass().getSimpleName());
        }
    }

    private void finishBackExitCheck(LauncherApp app, int targetDisplayId,
                                     int targetTaskId, int generation, int attempt,
                                     int consecutiveMissingScans,
                                     boolean scanSucceeded, boolean taskPresent) {
        if (!isCurrentBackExitCheck(app, targetDisplayId, generation)) {
            return;
        }
        boolean canRetry = attempt + 1 < BACK_EXIT_CHECK_DELAYS_MS.length;
        HostedBackExitPolicy.Action action = HostedBackExitPolicy.afterScan(
                scanSucceeded, taskPresent, consecutiveMissingScans, canRetry);
        if (action == HostedBackExitPolicy.Action.KEEP_APP) {
            return;
        }
        if (action == HostedBackExitPolicy.Action.SHOW_DESKTOP) {
            hostedTaskId = -1;
            launchRequestedPackage = "";
            launchRequestedUserId = -1;
            launchRequestedDisplayId = -1;
            callbacks.onHostedAppExitedAfterBack(slot, app, null);
            return;
        }
        int nextMissingScans = scanSucceeded && !taskPresent
                ? consecutiveMissingScans + 1 : 0;
        scheduleBackExitCheck(app, targetDisplayId, targetTaskId, generation,
                attempt + 1, nextMissingScans);
    }

    private boolean isCurrentBackExitCheck(LauncherApp expectedApp,
                                           int targetDisplayId, int generation) {
        if (generation != backExitCheckGeneration || targetDisplayId != displayId
                || slot < 0 || slot >= MAX_WINDOWS || !isMainDisplaySlot(slot)
                || embeddedSlotClosing[stateSlot]) {
            return false;
        }
        LauncherApp currentApp = windowApps[stateSlot];
        return currentApp != null && expectedApp.isSameInstance(currentApp);
    }

    void checkHostedTaskAfterSystemTaskChange() {
        if (displayId <= DEFAULT_DISPLAY_ID || !isMainDisplaySlot(slot)
                || embeddedSlotClosing[stateSlot]) {
            return;
        }
        LauncherApp app = slot >= 0 && slot < MAX_WINDOWS ? windowApps[stateSlot] : null;
        if (app == null || app.isHomeEntry() || isHostedSurfaceRevealPending(app)) {
            return;
        }
        int targetDisplayId = displayId;
        int targetTaskId = hostedTaskId;
        int generation = ++systemResumeExitCheckGeneration;
        try {
            rootExecutor.execute(() -> {
                ShellCommandResult stackList = runPrivilegedCommand(
                        TASK_STACK_LIST_COMMAND,
                        "check hosted task on activity resume", false);
                boolean scanSucceeded = stackList.exitCode == 0
                        && !TextUtils.isEmpty(stackList.output);
                boolean taskPresent = scanSucceeded && (targetTaskId > 0
                        ? HostedTaskParser.containsTaskOnDisplay(
                        stackList.output, targetDisplayId, targetTaskId)
                        : HostedTaskParser.findHostedTaskId(
                        stackList.output, targetDisplayId, app.packageName) > 0);
                mainHandler.post(() -> {
                    if (generation != systemResumeExitCheckGeneration
                            || !isCurrentSystemResumeExitCheck(
                            app, targetDisplayId)) {
                        return;
                    }
                    if (scanSucceeded && !taskPresent) {
                        Log.i(TAG, "Hosted task disappeared after system task change: slot="
                                + slot
                                + ", display=" + targetDisplayId
                                + ", app=" + app.packageName);
                        hostedTaskId = -1;
                        launchRequestedPackage = "";
                        launchRequestedUserId = -1;
                        launchRequestedDisplayId = -1;
                        callbacks.onHostedAppExitedAfterBack(slot, app, null);
                    }
                });
            });
        } catch (RuntimeException e) {
            Log.w(TAG, "Queue hosted task check on activity resume failed for slot " + slot);
        }
    }

    private boolean isCurrentSystemResumeExitCheck(
            LauncherApp expectedApp, int targetDisplayId) {
        if (targetDisplayId != displayId || !isMainDisplaySlot(slot)
                || embeddedSlotClosing[stateSlot]) {
            return false;
        }
        LauncherApp currentApp = windowApps[stateSlot];
        return currentApp != null && expectedApp.isSameInstance(currentApp);
    }

    boolean matchesHostedTask(LauncherApp app, int taskId) {
        if (app == null || taskId <= 0 || taskId != hostedTaskId
                || slot < 0 || slot >= MAX_WINDOWS) {
            return false;
        }
        LauncherApp currentApp = windowApps[stateSlot];
        return currentApp != null && app.isSameInstance(currentApp);
    }

    boolean onHostedTaskMovedToFront(
            LauncherApp expectedApp, int taskId, String topPackageName) {
        if (expectedApp == null || taskId <= 0 || displayId <= DEFAULT_DISPLAY_ID
                || slot < 0 || slot >= MAX_WINDOWS || embeddedSlotClosing[stateSlot]) {
            return false;
        }
        LauncherApp currentApp = windowApps[stateSlot];
        if (currentApp == null || !expectedApp.isSameInstance(currentApp)) {
            return false;
        }
        boolean targetApp = TextUtils.equals(expectedApp.packageName, topPackageName);
        if (!targetApp && !isHostedSurfaceRevealPending(expectedApp)) {
            return false;
        }

        hostedTaskId = taskId;
        if (isHostedSurfaceRevealPending(expectedApp)) {
            Log.i(TAG, "Reveal hosted launch UI: slot=" + slot
                    + ", display=" + displayId
                    + ", taskId=" + taskId
                    + ", topPackage=" + topPackageName
                    + ", targetPackage=" + expectedApp.packageName);
            scheduleHostedSurfaceReveal(expectedApp, displayId);
        }
        return true;
    }

    @Override
    public void sendHome() {
        if (displayId <= DEFAULT_DISPLAY_ID) {
            return;
        }
        invalidateTaskResolution();
        invalidateDisplayImePolicySetup();
        pendingApp = null;
        launchRequestedPackage = "";
        launchRequestedUserId = -1;
        launchRequestedDisplayId = -1;
        if (!VirtualDisplayHomeKeyPolicy.shouldInjectHomeKey(Build.VERSION.SDK_INT)) {
            Log.i(TAG, "Skip virtual HOME key on Android 11 display " + displayId);
            return;
        }
        injectKeyDirectAsync(KeyEvent.KEYCODE_HOME, "home display " + displayId);
    }

    @Override
    public void invalidateTaskResolution() {
        backExitCheckGeneration++;
        taskResolutionToken++;
        taskResolutionInFlight = false;
        hostedTaskId = -1;
        hostedTaskValidationGeneration++;
        hostedTaskValidationInFlight = false;
        routedLaunchGeneration++;
        imageShareValidationGuardUntilUptimeMs = 0L;
    }

    boolean hasResolvedHostedTask(LauncherApp app) {
        return app != null && hostedTaskId > 0
                && displayId > DEFAULT_DISPLAY_ID && matchesLaunchRequest(app);
    }

    boolean shouldKeepHostedSurfaceVisibleDuringValidation(LauncherApp app) {
        return app != null && hasVirtualDisplay()
                && HostedSurfaceReusePolicy.shouldKeepVisibleDuringValidation(
                matchesLaunchRequest(app), isHostedSurfaceRevealPending(app),
                hostedSurfaceAlpha > 0f);
    }

    private boolean matchesLaunchRequest(LauncherApp app) {
        return app != null
                && displayId == launchRequestedDisplayId
                && TextUtils.equals(app.packageName, launchRequestedPackage)
                && launchRequestedUserId == app.userId();
    }

    void validateHostedTaskVisible(LauncherApp app,
                                   java.util.function.Consumer<Boolean> callback) {
        if (app == null || callback == null || displayId <= DEFAULT_DISPLAY_ID) {
            if (callback != null) {
                mainHandler.post(() -> callback.accept(false));
            }
            return;
        }
        final int targetDisplayId = displayId;
        final String targetInstanceKey = app.instanceKey();
        try {
            rootExecutor.execute(() -> {
                ShellCommandResult stackList = runPrivilegedCommand(
                        TASK_STACK_LIST_COMMAND, "validate hosted task visibility", false);
                int resolvedTaskId = stackList.exitCode == 0
                        && !TextUtils.isEmpty(stackList.output)
                        ? findVisibleHostedTaskId(stackList.output, targetDisplayId, app) : -1;
                mainHandler.post(() -> {
                    LauncherApp currentApp = slot >= 0 && slot < MAX_WINDOWS
                            ? windowApps[stateSlot] : null;
                    boolean current = targetDisplayId == displayId && currentApp != null
                            && targetInstanceKey.equals(currentApp.instanceKey())
                            && !embeddedSlotClosing[stateSlot];
                    if (current && resolvedTaskId > 0) {
                        hostedTaskId = resolvedTaskId;
                        launchRequestedPackage = app.packageName;
                        launchRequestedUserId = app.userId();
                        launchRequestedDisplayId = targetDisplayId;
                    } else if (current) {
                        hostedTaskId = -1;
                    }
                    callback.accept(current && resolvedTaskId > 0);
                });
            });
        } catch (RuntimeException e) {
            mainHandler.post(() -> callback.accept(false));
        }
    }

    void runAfterHostedTaskVisible(LauncherApp app, Runnable callback) {
        if (callback == null) {
            return;
        }
        if (hasResolvedHostedTask(app) && !isHostedSurfaceRevealPending(app)) {
            callback.run();
            return;
        }
        if (isHostedSurfaceRevealPending(app)) {
            hostedSurfaceRevealedCallback = callback;
            hostedSurfaceRevealCallbackInstanceKey = app.instanceKey();
            return;
        }
        LauncherApp currentApp = slot >= 0 && slot < MAX_WINDOWS ? windowApps[stateSlot] : null;
        if (currentApp != null && app != null && app.isSameInstance(currentApp)) {
            hostedSurfaceRevealedCallback = callback;
            hostedSurfaceRevealCallbackInstanceKey = app.instanceKey();
        }
    }

    boolean isHostedSurfaceRevealPending(LauncherApp app) {
        return app != null && hostedSurfaceRevealPending
                && displayId == hostedSurfaceRevealDisplayId
                && app.instanceKey().equals(hostedSurfaceRevealInstanceKey);
    }

    void concealHostedSurfaceForDesktopTakeover(LauncherApp app) {
        LauncherApp currentApp = slot >= 0 && slot < MAX_WINDOWS ? windowApps[stateSlot] : null;
        if (app == null || currentApp == null || !app.isSameInstance(currentApp)) {
            return;
        }
        systemResumeExitCheckGeneration++;
        invalidateTaskResolution();
        pendingApp = null;
        launchRequestedPackage = "";
        launchRequestedUserId = -1;
        launchRequestedDisplayId = -1;
        cancelHostedSurfaceReveal();
        applyHostedSurfaceAlpha(0f, false);
        setLiveAppVisibleSafely(false);
    }

    @Override
    public void closeApp(LauncherApp app, Runnable onClosed) {
        closeAppInternal(app, onClosed, false);
    }

    /**
     * Removes the hosted task without force-stopping the package: the process (and any
     * in-memory state the app keeps there) survives so the app can be re-hosted in a
     * side slot or a floating window.
     */
    public void closeAppKeepingProcess(LauncherApp app, Runnable onClosed) {
        closeAppInternal(app, onClosed, true);
    }

    private void closeAppInternal(LauncherApp app, Runnable onClosed, boolean keepProcess) {
        final String targetPackage = app == null || TextUtils.isEmpty(app.packageName)
                ? getHostedPackageName() : app.packageName;
        final boolean forceStopPackage = !keepProcess
                && DismissedAppClosePolicy.shouldForceStop(app != null && app.isHomeEntry());
        final int targetUserId = app == null
                ? android.os.Process.myUserHandle().hashCode()
                : app.userId();
        final boolean targetCurrentUser = app == null || app.isCurrentUser();
        final int targetTaskId = hostedTaskId;
        invalidateTaskResolution();
        invalidateDisplayImePolicySetup();
        pendingApp = null;
        launchRequestedPackage = "";
        launchRequestedUserId = -1;
        launchRequestedDisplayId = -1;
        cancelHostedSurfaceReveal();
        try {
            rootExecutor.execute(() -> {
                if (!TextUtils.isEmpty(targetPackage)) {
                    removeDismissedHostedTask(targetPackage, targetTaskId);
                    if (forceStopPackage) {
                        ShellCommandResult result = runPrivilegedCommand(
                                "am force-stop --user " + targetUserId + " "
                                        + shellQuote(targetPackage),
                                "force-stop dismissed app " + targetPackage, true);
                        if (result.exitCode != 0 && targetCurrentUser) {
                            result = runPrivilegedCommand(
                                    "am force-stop " + shellQuote(targetPackage),
                                    "fallback force-stop dismissed app " + targetPackage, true);
                        }
                        if (result.exitCode != 0) {
                            Log.e(TAG, "Force-stop dismissed app failed: " + targetPackage
                                    + " exit=" + result.exitCode);
                        }
                    } else {
                        Log.i(TAG, "Keep package running after dismissal: " + targetPackage);
                    }
                }
                resetSensorServiceUidOverrideAsync();
                mainHandler.post(() -> {
                    if (onClosed != null) {
                        onClosed.run();
                    }
                });
            });
        } catch (RuntimeException e) {
            Log.w(TAG, "Queue hosted app close failed for slot " + slot + ": "
                    + e.getClass().getSimpleName());
            mainHandler.post(() -> {
                resetSensorServiceUidOverrideAsync();
                if (onClosed != null) {
                    onClosed.run();
                }
            });
        }
    }

    private void removeDismissedHostedTask(String packageName, int taskId) {
        if (taskId <= 0) {
            Log.w(TAG, "No resolved task ID while dismissing app: " + packageName);
            return;
        }
        boolean removed = rootInputBridgeClient.removeTask(getRootInputBridgeToken(), taskId);
        if (!removed) {
            Log.e(TAG, "Remove dismissed app task failed: package=" + packageName
                    + ", taskId=" + taskId);
        }
    }

    @Override
    public void release() {
        shutdownInputDispatch();
        invalidateDisplayImePolicySetup();
        // The owning activity defers this call during HOME-driven instance replacement so the
        // framework cannot dispatch a pending HOME request to an already removed display.
        releaseVirtualDisplayWithRetry("host release", null);
        releaseStaleWindowAnimationLeash();
        rootInputBridgeClient.close();
        rootExecutor.shutdownNow();
    }

    void releaseForActivityReplacement() {
        retainSensorPolicyOnRelease = true;
        release();
    }

    @Override
    public String getUnavailableReason() {
        return unavailableReason;
    }

    @Override
    public void surfaceCreated(SurfaceHolder holder) {
        surfaceView.post(this::ensureWindowAnimationLeash);
    }

    @Override
    public void surfaceChanged(SurfaceHolder holder, int format, int width, int height) {
        if (embeddedSlotClosing[stateSlot]) {
            return;
        }
        int viewWidth = surfaceView.getWidth();
        int viewHeight = surfaceView.getHeight();
        if (viewWidth <= 0 || viewHeight <= 0 || !isAvailable()) {
            return;
        }
        LauncherApp appToStart = pendingApp;
        if (appToStart == null && slot >= 0 && slot < MAX_WINDOWS) {
            appToStart = windowApps[stateSlot];
        }
        if (appToStart == null && !hasVirtualDisplay()) {
            return;
        }
        if (!hasVirtualDisplay()) {
            // releaseVirtualDisplay() clears pendingApp while creating the display, so
            // remember the deferred launch first and start it once the display exists.
            LauncherApp deferredApp = pendingApp;
            createVirtualDisplay(holder, viewWidth, viewHeight);
            startDeferredAppIfReady(deferredApp);
        } else {
            if (surfaceDetached) {
                attachVirtualDisplaySurface(holder);
            }
            if (callbacks.isWindowFrameAnimationRunning()) {
                return;
            }
            if (viewWidth != lastViewWidth || viewHeight != lastViewHeight) {
                refreshVirtualDisplaySize(holder, viewWidth, viewHeight, false);
            }
        }
    }

    /** Starts an app whose launch was deferred until the virtual display existed. */
    private void startDeferredAppIfReady(LauncherApp deferredApp) {
        if (deferredApp == null || displayId <= DEFAULT_DISPLAY_ID) {
            return;
        }
        pendingApp = null;
        Log.i(TAG, "Start deferred app after virtual display ready: slot=" + slot
                + ", display=" + displayId + ", package=" + deferredApp.packageName);
        if (!start(deferredApp)) {
            Log.w(TAG, "Deferred app start rejected: slot=" + slot
                    + ", package=" + deferredApp.packageName
                    + ", reason=" + getUnavailableReason());
        }
    }

    @Override
    public void surfaceDestroyed(SurfaceHolder holder) {
        // SurfaceView may recreate its Surface during visibility and layout changes. Keep the
        // display/task and reattach in surfaceChanged instead of creating another SF output.
        detachVirtualDisplaySurface();
        releaseStaleWindowAnimationLeash();
    }

    private final class PendingMotionEvent {
        final int displayId;
        final int actionMasked;
        final MotionEvent event;
        final long traceId;
        final int focusRequestGeneration;

        PendingMotionEvent(int displayId, MotionEvent event, long traceId,
                           int focusRequestGeneration) {
            this.displayId = displayId;
            this.event = event;
            actionMasked = event.getActionMasked();
            this.traceId = traceId;
            this.focusRequestGeneration = focusRequestGeneration;
        }

        void recycle() {
            event.recycle();
        }
    }

    @Override
    public boolean onTouch(View view, MotionEvent event) {
        latestTouchX = event.getX();
        latestTouchY = event.getY();
        latestTouchRawX = event.getRawX();
        latestTouchRawY = event.getRawY();
        if (callbacks.onImageDragTouch(slot, event)) {
            if (event.getActionMasked() == MotionEvent.ACTION_UP
                    || event.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                clearTouchState();
            }
            return true;
        }
        int actionMasked = event.getActionMasked();
        if (displayId < 0 || callbacks.mainSlotSwitchPendingSlot() >= 0
                || callbacks.isWindowFrameAnimationRunning()) {
            if (actionMasked == MotionEvent.ACTION_DOWN) {
                clearTouchState();
            }
            return true;
        }
        switch (actionMasked) {
            case MotionEvent.ACTION_DOWN:
                touchDownX = event.getX();
                touchDownY = event.getY();
                touchDownTime = event.getEventTime();
                touchDownWallTime = toWallTimeMillis(touchDownTime);
                touchMoved = false;
                touchStartedOnMain = floatingMode
                        || (callbacks.isMainPaneSlot(slot) && callbacks.activateMainSlot(slot));
                touchSequenceSuppressed = false;
                touchFocusRequestGeneration = 0;
                activeTouchTraceId = 0L;
                if (touchStartedOnMain) {
                    touchTargetDisplayId = displayId;
                    touchTargetDisplayWidth = displayWidth;
                    touchTargetDisplayHeight = displayHeight;
                    touchTargetViewWidth = Math.max(1, surfaceView.getWidth());
                    touchTargetViewHeight = Math.max(1, surfaceView.getHeight());
                    touchTargetDisplayRotation = getTargetDisplayRotation();
                    configureTouchCoordinateTransform();
                    touchSequenceSuppressed = startsInHiddenVirtualNavigationRegion(event);
                    if (!touchSequenceSuppressed) {
                        activeTouchTraceId = ++touchTraceSequence;
                        touchFocusRequestGeneration = ++focusRequestGeneration;
                        syncLaunchRoutingSource();
                    }
                } else {
                    touchTargetDisplayId = -1;
                }
                ViewParent parent = surfaceView.getParent();
                if (parent != null) {
                    parent.requestDisallowInterceptTouchEvent(true);
                }
                if (touchStartedOnMain && !touchSequenceSuppressed) {
                    ScreenTranslateRefresh.notifyInputStart(owner);
                    injectMotionDirect(event);
                }
                return true;
            case MotionEvent.ACTION_MOVE:
                touchMoved |= movedPastTouchSlop(event.getX(), event.getY());
                if (touchStartedOnMain && !touchSequenceSuppressed) {
                    injectMotionDirect(event);
                }
                return true;
            case MotionEvent.ACTION_POINTER_DOWN:
            case MotionEvent.ACTION_POINTER_UP:
                if (touchStartedOnMain && !touchSequenceSuppressed) {
                    injectMotionDirect(event);
                }
                return true;
            case MotionEvent.ACTION_UP:
                if (!touchStartedOnMain) {
                    if (!touchMoved) {
                        view.performClick();
                        if (!isMainDisplaySlot(slot)) {
                            swapWithMain(slot);
                        }
                    }
                    clearTouchState();
                    return true;
                }
                if (touchSequenceSuppressed) {
                    clearTouchState();
                    return true;
                }
                injectMotionDirect(event);
                ScreenTranslateRefresh.notifyInputEnd(owner);
                clearTouchState();
                return true;
            case MotionEvent.ACTION_CANCEL:
                if (touchStartedOnMain && !touchSequenceSuppressed) {
                    injectMotionDirect(event);
                    ScreenTranslateRefresh.notifyInputEnd(owner);
                }
                clearTouchState();
                return true;
            default:
                return true;
        }
    }

    private void clearTouchState() {
        touchStartedOnMain = false;
        touchSequenceSuppressed = false;
        mouseTouchSequence = false;
        touchFocusRequestGeneration = 0;
        activeTouchTraceId = 0L;
        touchTargetDisplayId = -1;
        touchTargetDisplayWidth = 0;
        touchTargetDisplayHeight = 0;
        touchTargetViewWidth = 0;
        touchTargetViewHeight = 0;
        touchTargetDisplayRotation = Surface.ROTATION_0;
    }

    boolean launchImageShareActivity(LauncherApp app, Intent shareIntent) {
        if (app == null || shareIntent == null
                || displayId <= DEFAULT_DISPLAY_ID || !hasVirtualDisplay()
                || embeddedSlotClosing[stateSlot]) {
            return false;
        }
        LauncherApp currentApp = slot >= 0 && slot < MAX_WINDOWS
                ? windowApps[stateSlot] : null;
        if (currentApp == null || !currentApp.isSameInstance(app)) {
            return false;
        }
        int startEpoch = callbacks.embeddedStartEpoch();
        if (!shouldRunEmbeddedStart(startEpoch)) {
            return false;
        }
        syncLaunchRoutingSource();
        rootVirtualDisplayBridgeClient.allowNextLaunch(getRootInputBridgeToken(), app.packageName);
        boolean launched = startWithActivityOptions(
                shareIntent, app, startEpoch, false);
        if (!launched) {
            return false;
        }
        launchRequestedPackage = app.packageName;
        launchRequestedUserId = app.userId();
        launchRequestedDisplayId = displayId;
        armImageShareValidationGuard();
        scheduleHostedTaskResolution("image share " + app.packageName);
        ComponentName initialComponent = shareIntent.getComponent();
        scheduleImageShareReadinessChecks(app,
                initialComponent == null ? null : initialComponent.getClassName());
        return true;
    }

    private void scheduleImageShareReadinessChecks(
            LauncherApp app, String initialActivityName) {
        if (app == null || displayId <= DEFAULT_DISPLAY_ID) {
            return;
        }
        int generation = ++imageShareReadinessGeneration;
        int targetDisplayId = displayId;
        for (int delayMs : IMAGE_SHARE_READINESS_DELAYS_MS) {
            mainHandler.postDelayed(() -> checkImageShareReadiness(
                    generation, targetDisplayId, app, initialActivityName), delayMs);
        }
    }

    private void checkImageShareReadiness(
            int generation, int targetDisplayId, LauncherApp expectedApp,
            String initialActivityName) {
        if (generation != imageShareReadinessGeneration
                || targetDisplayId != displayId || embeddedSlotClosing[stateSlot]
                || slot < 0 || slot >= MAX_WINDOWS
                || windowApps[stateSlot] == null
                || !windowApps[stateSlot].isSameInstance(expectedApp)) {
            return;
        }
        try {
            rootExecutor.execute(() -> {
                ShellCommandResult stackList = runPrivilegedCommand(
                        TASK_STACK_LIST_COMMAND,
                        "check image share activity " + expectedApp.packageName, false);
                if (generation != imageShareReadinessGeneration
                        || targetDisplayId != displayId
                        || stackList.exitCode != 0
                        || TextUtils.isEmpty(stackList.output)) {
                    return;
                }
                String topActivity = HostedTaskParser.findVisibleTopActivity(
                        stackList.output, targetDisplayId, expectedApp.packageName);
                if (TextUtils.isEmpty(topActivity)
                        || !ImageShareTargetPolicy.isShareUiReady(
                        expectedApp.packageName, topActivity, initialActivityName)) {
                    return;
                }
                mainHandler.post(() -> {
                    if (generation != imageShareReadinessGeneration
                            || targetDisplayId != displayId
                            || embeddedSlotClosing[stateSlot]
                            || windowApps[stateSlot] == null
                            || !windowApps[stateSlot].isSameInstance(expectedApp)) {
                        return;
                    }
                    imageShareReadinessGeneration++;
                    imageShareValidationGuardUntilUptimeMs = 0L;
                    Log.i(TAG, "Image share activity ready: slot=" + slot
                            + ", display=" + targetDisplayId
                            + ", component=" + topActivity
                            + ", initial=" + initialActivityName);
                    callbacks.onSystemTaskEvent(
                            RootVirtualDisplayBridge.TASK_EVENT_MOVED_TO_FRONT,
                            targetDisplayId, hostedTaskId,
                            expectedApp.packageName, topActivity);
                });
            });
        } catch (RuntimeException e) {
            Log.w(TAG, "Queue image share readiness check failed for slot " + slot);
        }
    }

    private void armImageShareValidationGuard() {
        imageShareValidationGuardUntilUptimeMs =
                SystemClock.uptimeMillis() + IMAGE_SHARE_VALIDATION_GUARD_MS;
    }

    private boolean isImageShareValidationGuardActive(LauncherApp app) {
        return matchesLaunchRequest(app)
                && SystemClock.uptimeMillis() < imageShareValidationGuardUntilUptimeMs;
    }

    void cancelInjectedTouchForImageDrag() {
        if (!touchStartedOnMain || touchSequenceSuppressed
                || touchTargetDisplayId <= DEFAULT_DISPLAY_ID) {
            return;
        }
        MotionEvent cancel = MotionEvent.obtain(
                touchDownTime, SystemClock.uptimeMillis(), MotionEvent.ACTION_CANCEL,
                latestTouchX, latestTouchY, 0);
        try {
            injectMotionDirect(cancel);
            touchSequenceSuppressed = true;
        } finally {
            cancel.recycle();
        }
    }

    boolean hasActiveTouchForImageDrag() {
        return touchStartedOnMain && !touchSequenceSuppressed
                && touchTargetDisplayId == displayId;
    }

    float getLatestTouchRawX() {
        return latestTouchRawX;
    }

    float getLatestTouchRawY() {
        return latestTouchRawY;
    }

    private boolean movedPastTouchSlop(float x, float y) {
        float dx = x - touchDownX;
        float dy = y - touchDownY;
        float touchSlop = dp(8);
        return dx * dx + dy * dy > touchSlop * touchSlop;
    }

    private void injectMotionDirect(MotionEvent event) {
        if (!touchStartedOnMain || touchTargetDisplayId <= DEFAULT_DISPLAY_ID) {
            return;
        }
        final int targetDisplayId = touchTargetDisplayId;
        final int actionMasked = event.getActionMasked();
        final long downTime = event.getDownTime();
        final long eventTime = event.getEventTime();
        if (actionMasked == MotionEvent.ACTION_DOWN) {
            mouseTouchSequence = isMouseToTouchEnabledForCurrentApp()
                    && isPrimaryMouseButtonEvent(event);
        }
        MotionEvent transformedEvent = obtainTransformedMotionEvent(event);
        if (mouseTouchSequence) {
            // Games/apps listening for touch input ignore mouse-sourced clicks. Convert the
            // primary mouse gesture to a single-finger touchscreen sequence; mouse
            // hover/scroll and right/middle clicks keep their original mouse semantics.
            MotionEvent touchEvent = convertMouseEventToTouch(transformedEvent);
            if (touchEvent != null) {
                transformedEvent.recycle();
                transformedEvent = touchEvent;
            }
        }
        float x = transformedEvent.getX();
        float y = transformedEvent.getY();
        final long traceId = activeTouchTraceId;
        logTouchTraceHost(traceId, targetDisplayId, actionMasked, downTime,
                eventTime, x, y, transformedEvent.getPointerCount());
        boolean sent = sendMotionThroughRootBridge(
                targetDisplayId, transformedEvent, traceId,
                actionMasked == MotionEvent.ACTION_DOWN
                        ? touchFocusRequestGeneration : 0);
        if (!sent) {
            if (actionMasked == MotionEvent.ACTION_DOWN) {
                touchSequenceSuppressed = true;
            }
            logMotionUnavailable(targetDisplayId);
        }
    }

    /** True when the hosted app is listed in the mouse-click-to-touch whitelist. */
    private boolean isMouseToTouchEnabledForCurrentApp() {
        LauncherApp currentApp = stateSlot >= 0 && stateSlot < windowApps.length
                ? windowApps[stateSlot] : null;
        String packageName = currentApp == null ? null : currentApp.packageName;
        if (TextUtils.isEmpty(packageName)) {
            packageName = launchRequestedPackage;
        }
        return !TextUtils.isEmpty(packageName)
                && settingsStore.loadMouseToTouchWhitelistPackages()
                        .contains(packageName);
    }

    /**
     * Generic mouse button events for the primary button (and hover events carrying the
     * primary button state) must not reach a whitelisted hosted app: the same physical
     * gesture is already sent as a touchscreen down/up/move sequence, and forwarding
     * both would leave apps/games that track mouse button state stuck in the pressed
     * state.
     */
    private static boolean shouldSuppressMouseGenericForTouch(MotionEvent event) {
        if (event == null || !event.isFromSource(InputDevice.SOURCE_MOUSE)) {
            return false;
        }
        int actionButton = event.getActionButton();
        int buttonState = event.getButtonState();
        int nonPrimaryButtons = MotionEvent.BUTTON_SECONDARY
                | MotionEvent.BUTTON_TERTIARY;
        if (actionButton == MotionEvent.BUTTON_SECONDARY
                || actionButton == MotionEvent.BUTTON_TERTIARY
                || (buttonState & nonPrimaryButtons) != 0) {
            return false;
        }
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_BUTTON_PRESS
                || action == MotionEvent.ACTION_BUTTON_RELEASE) {
            return actionButton == MotionEvent.BUTTON_PRIMARY || actionButton == 0
                    || (buttonState & MotionEvent.BUTTON_PRIMARY) != 0;
        }
        return (buttonState & MotionEvent.BUTTON_PRIMARY) != 0;
    }

    private static boolean isPrimaryMouseButtonEvent(MotionEvent event) {
        if (event == null || !event.isFromSource(InputDevice.SOURCE_MOUSE)
                || event.getToolType(0) != MotionEvent.TOOL_TYPE_MOUSE) {
            return false;
        }
        int buttonState = event.getButtonState();
        if (buttonState != 0) {
            return (buttonState & MotionEvent.BUTTON_PRIMARY) != 0
                    || event.getActionButton() == MotionEvent.BUTTON_PRIMARY;
        }
        // Some input paths report ACTION_DOWN without buttonState; treat that as the
        // primary button, while a real right/middle click carries its button bit.
        return event.getActionButton() == MotionEvent.BUTTON_PRIMARY
                || event.getActionButton() == 0;
    }

    private static MotionEvent convertMouseEventToTouch(MotionEvent source) {
        if (source == null) {
            return null;
        }
        int pointerCount = source.getPointerCount();
        if (pointerCount <= 0) {
            return null;
        }
        try {
            MotionEvent.PointerProperties[] properties =
                    new MotionEvent.PointerProperties[pointerCount];
            MotionEvent.PointerCoords[] coords =
                    new MotionEvent.PointerCoords[pointerCount];
            int actionMasked = source.getActionMasked();
            float pressure = actionMasked == MotionEvent.ACTION_UP
                    || actionMasked == MotionEvent.ACTION_CANCEL ? 0f : 1f;
            for (int index = 0; index < pointerCount; index++) {
                properties[index] = new MotionEvent.PointerProperties();
                source.getPointerProperties(index, properties[index]);
                properties[index].toolType = MotionEvent.TOOL_TYPE_FINGER;
                coords[index] = new MotionEvent.PointerCoords();
                source.getPointerCoords(index, coords[index]);
                coords[index].pressure = pressure;
                coords[index].size = 1f;
            }
            MotionEvent converted = MotionEvent.obtain(source.getDownTime(),
                    source.getEventTime(), source.getAction(), pointerCount,
                    properties, coords, source.getMetaState(), 0,
                    source.getXPrecision(), source.getYPrecision(),
                    source.getDeviceId(), source.getEdgeFlags(),
                    InputDevice.SOURCE_TOUCHSCREEN, source.getFlags());
            return converted;
        } catch (RuntimeException e) {
            Log.w(TAG, "Mouse-to-touch conversion failed: "
                    + e.getClass().getSimpleName());
            return null;
        }
    }

    private MotionEvent obtainTransformedMotionEvent(MotionEvent sourceEvent) {
        MotionEvent transformedEvent = MotionEvent.obtain(sourceEvent);
        transformedEvent.transform(touchCoordinateTransform);
        return transformedEvent;
    }

    /** Tells touch mapping that the layout slot view is rotated (0..3 quarter turns). */
    public void setLayoutTouchQuarterTurns(int quarterTurns) {
        int normalized = ((quarterTurns % 4) + 4) % 4;
        if (layoutTouchQuarterTurns == normalized) {
            return;
        }
        layoutTouchQuarterTurns = normalized;
        if (touchTargetViewWidth > 0 && touchTargetDisplayWidth > 0) {
            configureTouchCoordinateTransform();
        }
    }

    private void configureTouchCoordinateTransform() {
        float[] matrix = com.sangluo.onestep.feature.layout.EfficientLayoutDisplayPolicy
                .touchMatrix(layoutTouchQuarterTurns, touchTargetDisplayRotation,
                        touchTargetDisplayWidth, touchTargetDisplayHeight,
                        touchTargetViewWidth, touchTargetViewHeight);
        touchCoordinateTransform.setValues(matrix);
    }

    private boolean startsInHiddenVirtualNavigationRegion(MotionEvent sourceEvent) {
        MotionEvent transformedEvent = obtainTransformedMotionEvent(sourceEvent);
        try {
            /*return VirtualNavigationInputPolicy.startsInReservedBottomRegion(
                    transformedEvent.getY(), touchTargetDisplayHeight,
                    virtualNavigationBarHeightPx);*/
            return false;
        } finally {
            transformedEvent.recycle();
        }
    }

    public boolean sendKeyboardEvent(KeyEvent event) {
        if (event == null) {
            return false;
        }

        Log.d(TAG, "KeyTrace host-received"
                + " action=" + event.getAction()
                + " keyCode=" + event.getKeyCode()
                + " keyName=" + KeyEvent.keyCodeToString(event.getKeyCode())
                + " deviceId=" + event.getDeviceId()
                + " source=0x" + Integer.toHexString(event.getSource())
                + " repeat=" + event.getRepeatCount()
                + " flags=0x" + Integer.toHexString(event.getFlags()));

        final int targetDisplayId = displayId;
        final KeyEvent keyEvent = new KeyEvent(event);
        final long traceId = activeTouchTraceId;

        inputDispatchExecutor.execute(() -> {
            try {
                rootInputBridgeClient.sendKeyEvent(
                        getRootInputBridgeToken(), targetDisplayId,
                        keyEvent, traceId);
            } catch (Exception e) {
                Log.e(TAG, "KeyTrace send failed", e);
            }
        });

        return true;
    }

    private boolean sendMotionThroughRootBridge(int targetDisplayId,
                                                 MotionEvent transformedEvent,
                                                 long traceId,
                                                 int focusGeneration) {
        PendingMotionEvent motion = new PendingMotionEvent(
                targetDisplayId, transformedEvent, traceId, focusGeneration);
        synchronized (inputDispatchLock) {
            if (inputDispatchClosed) {
                motion.recycle();
                return false;
            }
            PendingMotionEvent last = pendingMotionEvents.peekLast();
            if (motion.actionMasked == MotionEvent.ACTION_MOVE
                    && last != null
                    && last.actionMasked == MotionEvent.ACTION_MOVE
                    && last.traceId == motion.traceId
                    && last.displayId == motion.displayId) {
                pendingMotionEvents.removeLast();
                last.recycle();
            }
            pendingMotionEvents.addLast(motion);
            if (inputDispatchRunning) {
                return true;
            }
            inputDispatchRunning = true;
            try {
                inputDispatchExecutor.execute(this::drainPendingMotionEvents);
                return true;
            } catch (RuntimeException e) {
                inputDispatchRunning = false;
                recyclePendingMotionEventsLocked();
                return false;
            }
        }
    }

    private void drainPendingMotionEvents() {
        while (true) {
            PendingMotionEvent motion;
            synchronized (inputDispatchLock) {
                if (inputDispatchClosed) {
                    recyclePendingMotionEventsLocked();
                    inputDispatchRunning = false;
                    return;
                }
                motion = pendingMotionEvents.pollFirst();
                if (motion == null) {
                    inputDispatchRunning = false;
                    return;
                }
            }
            boolean sent;
            try {
                if (motion.focusRequestGeneration > 0) {
                    // Run focus and DOWN on the same serial queue. A separate focus request can
                    // otherwise overtake asynchronous motion injection and strand the IME on 0.
                    boolean currentRequest = motion.focusRequestGeneration
                            == focusRequestGeneration
                            && motion.displayId == displayId
                            && (floatingMode || slot == callbacks.activeMainSlot())
                            && !callbacks.isActivityDestroyed();
                    boolean focused = currentRequest && rootInputBridgeClient.focusHostedDisplay(
                            getRootInputBridgeToken(), motion.displayId);
                    if (currentRequest && motion.displayId > DEFAULT_DISPLAY_ID) {
                        DeviceUtil.noteExpectedKeyboardDisplay(motion.displayId);
                    }
                    if (currentRequest && !focused) {
                        Log.w(TAG, "Focus hosted display before touch failed: slot=" + slot
                                + ", display=" + motion.displayId);
                    }
                }
                sent = rootInputBridgeClient.sendMotion(
                        getRootInputBridgeToken(), motion.displayId,
                        motion.event, motion.traceId);
            } finally {
                motion.recycle();
            }
            if (!sent) {
                logMotionUnavailable(motion.displayId);
                scheduleRootInputBridgeRecovery();
            }
        }
    }

    private void recyclePendingMotionEventsLocked() {
        PendingMotionEvent pending;
        while ((pending = pendingMotionEvents.pollFirst()) != null) {
            pending.recycle();
        }
    }

    private void shutdownInputDispatch() {
        synchronized (inputDispatchLock) {
            inputDispatchClosed = true;
            recyclePendingMotionEventsLocked();
        }
        inputDispatchExecutor.shutdownNow();
    }

    private void injectKeyDirectAsync(int keyCode, String description) {
        final int targetDisplayId = displayId;
        // The bridge send is a synchronous binder round-trip and the service
        // injects keys with WAIT_FOR_FINISH, so calling it inline blocks the UI
        // thread (the edge-back gesture dispatches here on ACTION_UP) until the
        // hosted window finishes handling the key - perceived as a delay right
        // after the finger lifts. Hand it to the single-thread input executor
        // already used for motion so submission stays ordered but off the UI
        // thread; fall back inline if that executor is already shut down.
        try {
            inputDispatchExecutor.execute(() -> {
                if (!sendKeyThroughDirectBridge(targetDisplayId, keyCode)) {
                    Log.w(TAG, "Direct input bridge unavailable: " + description);
                }
            });
        } catch (RuntimeException e) {
            if (!sendKeyThroughDirectBridge(targetDisplayId, keyCode)) {
                Log.w(TAG, "Direct input bridge unavailable: " + description);
            }
        }
    }

    private void logTouchTraceHost(long traceId, int targetDisplayId, int actionMasked,
                                   long downTime, long eventTime, float x, float y,
                                   int pointerCount) {
        if (actionMasked != MotionEvent.ACTION_DOWN
                && actionMasked != MotionEvent.ACTION_POINTER_DOWN
                && actionMasked != MotionEvent.ACTION_POINTER_UP
                && actionMasked != MotionEvent.ACTION_UP
                && actionMasked != MotionEvent.ACTION_CANCEL) {
            return;
        }
        long eventWallTime = toWallTimeMillis(eventTime);
        long receiveWallTime = System.currentTimeMillis();
        String actionName = motionActionName(actionMasked);
        if (actionMasked == MotionEvent.ACTION_DOWN) {
            Log.i(TAG, "TouchTrace host-received action=" + actionName
                    + " traceId=" + traceId
                    + " slot=" + slot
                    + " display=" + targetDisplayId
                    + " downTimestamp=" + formatTimestamp(eventWallTime)
                    + " receiveTimestamp=" + formatTimestamp(receiveWallTime)
                    + " eventUptimeMs=" + eventTime
                    + " pointers=" + pointerCount
                    + " x=" + formatCoordinate(x)
                    + " y=" + formatCoordinate(y));
            return;
        }
        Log.i(TAG, "TouchTrace host-received action=" + actionName
                + " traceId=" + traceId
                + " slot=" + slot
                + " display=" + targetDisplayId
                + " downTimestamp=" + formatTimestamp(touchDownWallTime)
                + " upTimestamp=" + formatTimestamp(eventWallTime)
                + " receiveTimestamp=" + formatTimestamp(receiveWallTime)
                + " durationMs=" + Math.max(0L, eventTime - downTime)
                + " eventUptimeMs=" + eventTime
                + " pointers=" + pointerCount
                + " x=" + formatCoordinate(x)
                + " y=" + formatCoordinate(y));
//        FridaBridge.startFixedPollingMonitorSyncBridge(targetDisplayId);
    }

    private boolean sendKeyThroughDirectBridge(int targetDisplayId, int keyCode) {
        if (rootInputBridgeClient.sendKey(getRootInputBridgeToken(), targetDisplayId,
                keyCode)) {
            return true;
        }
        scheduleRootInputBridgeRecovery();
        return false;
    }

    private static int curDisplayId = 0;
    private static int lastDisplayId = 999;
    private static boolean isFirstRun = true;
    void focusHostedDisplayAsync(String reason, Runnable onFinished) {
        final int targetDisplayId = displayId;
        final int requestGeneration = ++focusRequestGeneration;
        syncLaunchRoutingSource();
        if (isFirstRun) {
            // Bind external devices to the host display before the asynchronous focus
            // below rebinds the keyboard to the touched hosted display; otherwise the
            // first run can overwrite that focus binding.
            Integer hdmiDisplayIdBridge = ExtDisplayUtil.getHdmiDisplayId(
                    OneStepApplication.getContext());
            Integer hdmiDisplayId = hdmiDisplayIdBridge != null ? hdmiDisplayIdBridge : 0;
            DeviceUtil.bindDeviceToVirtualDisplay(
                    SysServiceObjUtil.getInputManager(), 0, hdmiDisplayId);
            isFirstRun = false;
        }
        try {
            displayImePolicyExecutor.execute(() -> {
                boolean currentRequest = requestGeneration == focusRequestGeneration
                        && targetDisplayId == displayId
                        && (floatingMode || slot == callbacks.activeMainSlot())
                        && !callbacks.isActivityDestroyed();
                boolean focused = currentRequest && targetDisplayId > DEFAULT_DISPLAY_ID
                        && rootInputBridgeClient.focusHostedDisplay(getRootInputBridgeToken(), targetDisplayId);
                if (currentRequest && targetDisplayId > DEFAULT_DISPLAY_ID) {
                    DeviceUtil.noteExpectedKeyboardDisplay(targetDisplayId);
                }
                if (currentRequest && !focused) {
                    Log.w(TAG, "Focus promoted display failed: slot=" + slot
                            + ", display=" + targetDisplayId + ", reason=" + reason);
                }
                if (onFinished != null) {
                    mainHandler.post(onFinished);
                }
            });
        } catch (RuntimeException e) {
            Log.w(TAG, "Queue promoted display focus failed: slot=" + slot
                    + ", display=" + targetDisplayId + ", error="
                    + e.getClass().getSimpleName());
            if (onFinished != null) {
                mainHandler.post(onFinished);
            }
        }
    }

    boolean moveSystemTaskToHostedDisplay(int taskId, String componentName) {
        ComponentName component = ComponentName.unflattenFromString(componentName);
        return taskId > 0 && displayId > DEFAULT_DISPLAY_ID && component != null
                && rootInputBridgeClient.moveTaskToDisplay(
                        getRootInputBridgeToken(), taskId, displayId, component);
    }

    void dismissHostedSystemRecents() {
        injectKeyDirectAsync(KeyEvent.KEYCODE_BACK, "dismiss recents display " + displayId);
    }

    private void logMotionUnavailable(int targetDisplayId) {
        long now = SystemClock.uptimeMillis();
        if (now - lastMotionUnavailableLogUptime
                < ROOT_INPUT_BRIDGE_CONNECT_LOG_THROTTLE_MS) {
            return;
        }
        lastMotionUnavailableLogUptime = now;
        Log.w(TAG, "Direct input unavailable: motion display " + targetDisplayId);
    }

    private void scheduleRootInputBridgeRecovery() {
        if (rootInputBridgeRecoveryScheduled) {
            return;
        }
        rootInputBridgeRecoveryScheduled = true;
        try {
            rootExecutor.execute(() -> {
                try {
                    ensureRootInputBridgeStarted(true, true);
                } finally {
                    rootInputBridgeRecoveryScheduled = false;
                }
            });
        } catch (RuntimeException e) {
            rootInputBridgeRecoveryScheduled = false;
        }
    }

    private int getTargetDisplayRotation() {
        try {
            Display currentDisplay = getHostedDisplay();
            if (currentDisplay != null) {
                return currentDisplay.getRotation();
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "Read virtual display rotation failed for slot " + slot + ": "
                    + e.getClass().getSimpleName());
        }
        return Surface.ROTATION_0;
    }

    void onPhysicalLandscapeRotationChanged(int targetRotation) {
        if (floatingMode
                || !DeviceOrientationMapper.isLandscapeRotation(targetRotation)
                || displayId <= DEFAULT_DISPLAY_ID
                || callbacks.isWindowFrameAnimationRunning()
                || callbacks.mainSlotSwitchPendingSlot() >= 0) {
            return;
        }
        int currentRotation = getTargetDisplayRotation();
        if (!DeviceOrientationMapper.isLandscapeRotation(currentRotation)) {
            return;
        }
        requestSensorLandscapeRotationAsync(targetRotation,
                "physical device landscape changed");
    }

    void onHostedDisplayRotationChanged() {
        if (floatingMode) {
            return;
        }
        int currentRotation = getTargetDisplayRotation();
        if (DeviceOrientationMapper.isLandscapeRotation(currentRotation)) {
            int latestRotation = getLatestPhysicalLandscapeRotation();
            if (latestRotation >= 0
                    && !callbacks.isWindowFrameAnimationRunning()
                    && callbacks.mainSlotSwitchPendingSlot() < 0) {
                requestSensorLandscapeRotationAsync(latestRotation,
                        "hosted app entered landscape fullscreen");
            }
            return;
        }
        stopSensorLandscapeRotationAsync("hosted app left landscape fullscreen");
    }

    void onWindowSwitchSettledForSensorRotation() {
        if (floatingMode) {
            return;
        }
        int latestRotation = getLatestPhysicalLandscapeRotation();
        if (latestRotation < 0
                || !DeviceOrientationMapper.isLandscapeRotation(
                getTargetDisplayRotation())) {
            return;
        }
        requestSensorLandscapeRotationAsync(latestRotation,
                "window switch settled");
    }

    public void requestSensorLandscapeRotationAsync(int targetRotation, String reason) {
        if (floatingMode
                || displayId <= DEFAULT_DISPLAY_ID
                || !hasVirtualDisplay()) {
            return;
        }
        int currentRotation = getTargetDisplayRotation();
        if (currentRotation == targetRotation) {
            if (requestedSensorLandscapeRotation >= 0
                    && requestedSensorLandscapeRotation != targetRotation) {
                sensorLandscapeRotationGeneration++;
                requestedSensorLandscapeRotation = -1;
            }
            return;
        }
        if (requestedSensorLandscapeRotation == targetRotation) {
            return;
        }

        final int targetDisplayId = displayId;
        final int generation = ++sensorLandscapeRotationGeneration;
        requestedSensorLandscapeRotation = targetRotation;
        try {
            rootExecutor.execute(() -> {
                if (generation != sensorLandscapeRotationGeneration
                        || displayId != targetDisplayId) {
                    clearSensorLandscapeRotationRequest(generation, targetRotation);
                    return;
                }
                boolean applied = applySensorLandscapeDisplayRotation(
                        targetDisplayId, targetRotation,
                        reason + " on display " + targetDisplayId);
                mainHandler.post(() -> {
                    if (generation != sensorLandscapeRotationGeneration
                            || displayId != targetDisplayId) {
                        return;
                    }
                    if (applied) {
                        sensorLandscapeRotationApplied = true;
                        Log.i(TAG, "Forwarded physical landscape rotation: slot=" + slot
                                + ", display=" + targetDisplayId
                                + ", rotation=" + targetRotation
                                + ", reason=" + reason);
                    } else if (requestedSensorLandscapeRotation == targetRotation) {
                        requestedSensorLandscapeRotation = -1;
                    }
                });
            });
        } catch (RuntimeException e) {
            if (generation == sensorLandscapeRotationGeneration) {
                requestedSensorLandscapeRotation = -1;
            }
            Log.w(TAG, "Queue landscape sensor rotation failed: slot=" + slot
                    + ", display=" + targetDisplayId
                    + ", error=" + e.getClass().getSimpleName());
        }
    }

    private void clearSensorLandscapeRotationRequest(int generation, int targetRotation) {
        mainHandler.post(() -> {
            if (generation == sensorLandscapeRotationGeneration
                    && requestedSensorLandscapeRotation == targetRotation) {
                requestedSensorLandscapeRotation = -1;
            }
        });
    }

    void stopSensorLandscapeRotationAsync(String reason) {
        if (floatingMode) {
            // Floating displays stay pinned to their window orientation; there is no
            // sensor rotation lock to restore to content-driven auto rotation.
            return;
        }
        boolean rotationMayBeLocked = sensorLandscapeRotationApplied
                || requestedSensorLandscapeRotation >= 0;
        sensorLandscapeRotationGeneration++;
        requestedSensorLandscapeRotation = -1;
        sensorLandscapeRotationApplied = false;
        final int targetDisplayId = displayId;
        if (!rotationMayBeLocked || targetDisplayId <= DEFAULT_DISPLAY_ID
                || !hasVirtualDisplay()) {
            return;
        }
        try {
            rootExecutor.execute(() -> {
                if (displayId != targetDisplayId || !hasVirtualDisplay()) {
                    return;
                }
                if (!applyContentDrivenDisplayRotation(targetDisplayId,
                        reason + " on display " + targetDisplayId)) {
                    Log.w(TAG, "Restore content-driven rotation failed: slot=" + slot
                            + ", display=" + targetDisplayId + ", reason=" + reason);
                }
            });
        } catch (RuntimeException e) {
            Log.w(TAG, "Queue content-driven rotation restore failed: slot=" + slot
                    + ", display=" + targetDisplayId
                    + ", error=" + e.getClass().getSimpleName());
        }
    }

    private int getDisplayFlagsForDiagnostics(Display display) {
        if (display == null) {
            return -1;
        }
        try {
            Method getFlags = Display.class.getDeclaredMethod("getFlags");
            getFlags.setAccessible(true);
            Object value = getFlags.invoke(display);
            return value instanceof Integer ? (Integer) value : 0;
        } catch (ReflectiveOperationException | RuntimeException e) {
            Log.w(TAG, "Read display flags failed for slot " + slot + ": "
                    + e.getClass().getSimpleName());
            return -1;
        }
    }

    private boolean hasVirtualDisplay() {
        if (displayId <= DEFAULT_DISPLAY_ID
                || (!rootManagedVirtualDisplay && virtualDisplay == null)
                || displayManager == null) {
            return false;
        }
        try {
            return displayManager.getDisplay(displayId) != null;
        } catch (RuntimeException e) {
            Log.w(TAG, "Check virtual display liveness failed for slot " + slot + ": "
                    + e.getClass().getSimpleName());
            return false;
        }
    }

    private Display getHostedDisplay() {
        VirtualDisplay directDisplay = virtualDisplay;
        if (directDisplay != null) {
            try {
                return directDisplay.getDisplay();
            } catch (RuntimeException e) {
                Log.w(TAG, "Read direct virtual display failed for slot " + slot + ": "
                        + e.getClass().getSimpleName());
            }
        }
        return displayId > DEFAULT_DISPLAY_ID ? displayManager.getDisplay(displayId) : null;
    }

    private Display waitForHostedDisplay(int targetDisplayId) {
        if (targetDisplayId <= DEFAULT_DISPLAY_ID) {
            return null;
        }
        long deadline = SystemClock.uptimeMillis() + ROOT_DISPLAY_REGISTRATION_TIMEOUT_MS;
        do {
            Display display = displayManager.getDisplay(targetDisplayId);
            if (display != null) {
                return display;
            }
            long remainingMs = deadline - SystemClock.uptimeMillis();
            if (remainingMs <= 0L) {
                return null;
            }
            SystemClock.sleep(Math.min(16L, remainingMs));
        } while (true);
    }

    private boolean setHostedDisplaySurface(Surface surface) {
        if (rootManagedVirtualDisplay) {
            return rootVirtualDisplayBridgeClient.setSurface(getRootInputBridgeToken(), slot, surface);
        }
        VirtualDisplay directDisplay = virtualDisplay;
        if (directDisplay == null) {
            return false;
        }
        directDisplay.setSurface(surface);
        return true;
    }

    void depriveHostedInputFocus() {
        focusRequestGeneration++;
        if (!HostedInputFocusPolicy.shouldUseDemotedFocusWindow(Build.VERSION.SDK_INT)) {
            destroyHostedInputFocusGuard();
            Log.i(TAG, "Keep hosted task visible without focus guard: slot=" + slot
                    + ", display=" + displayId + ", sdk=" + Build.VERSION.SDK_INT);
            return;
        }
        Presentation existingWindow = demotedFocusWindow;
        if (existingWindow != null && existingWindow.isShowing()) {
            return;
        }
        Display targetDisplay = getHostedDisplay();
        if (targetDisplay == null || targetDisplay.getDisplayId() != displayId
                || displayId <= DEFAULT_DISPLAY_ID) {
            return;
        }

        try {
            if (existingWindow != null) {
                existingWindow.show();
                Window existingPresentationWindow = existingWindow.getWindow();
                if (existingPresentationWindow != null) {
                    existingPresentationWindow.setLayout(1, 1);
                }
                if (demotedFocusContent != null) {
                    demotedFocusContent.requestFocus();
                }
                Log.i(TAG, "Reused hosted input focus guard: slot=" + slot
                        + ", display=" + displayId);
                return;
            }
            Presentation focusWindow = new Presentation(owner, targetDisplay);
            focusWindow.setCancelable(false);
            FrameLayout content = new FrameLayout(focusWindow.getContext());
            content.setBackgroundColor(Color.TRANSPARENT);
            content.setFocusable(true);
            content.setFocusableInTouchMode(true);
            content.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            focusWindow.setContentView(content, new ViewGroup.LayoutParams(1, 1));

            Window window = focusWindow.getWindow();
            if (window == null) {
                throw new IllegalStateException("demoted focus window unavailable");
            }
            window.setBackgroundDrawableResource(android.R.color.transparent);
            window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND
                    | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                    | WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM);
            window.addFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                    | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL);
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN
                    | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING);
            WindowManager.LayoutParams attributes = window.getAttributes();
            attributes.width = 1;
            attributes.height = 1;
            attributes.gravity = Gravity.TOP | Gravity.START;
            attributes.dimAmount = 0f;
            attributes.windowAnimations = 0;
            window.setAttributes(attributes);

            demotedFocusWindow = focusWindow;
            demotedFocusContent = content;
            focusWindow.show();
            window.setLayout(1, 1);
            content.requestFocus();
            Log.i(TAG, "Deprived hosted input focus: slot=" + slot
                    + ", display=" + displayId);
        } catch (RuntimeException e) {
            destroyHostedInputFocusGuard();
            Log.w(TAG, "Deprive hosted input focus failed: slot=" + slot
                    + ", display=" + displayId + ", error="
                    + e.getClass().getSimpleName());
        }
    }

    void restoreHostedInputFocus() {
        Presentation focusWindow = demotedFocusWindow;
        if (focusWindow == null) {
            return;
        }
        try {
            if (focusWindow.isShowing()) {
                focusWindow.hide();
            }
            Log.i(TAG, "Restored hosted input focus: slot=" + slot
                    + ", display=" + displayId);
        } catch (RuntimeException e) {
            Log.w(TAG, "Restore hosted input focus failed: slot=" + slot
                    + ", error=" + e.getClass().getSimpleName());
        }
    }

    private void destroyHostedInputFocusGuard() {
        Presentation focusWindow = demotedFocusWindow;
        demotedFocusWindow = null;
        demotedFocusContent = null;
        if (focusWindow == null) {
            return;
        }
        try {
            focusWindow.dismiss();
        } catch (RuntimeException e) {
            Log.w(TAG, "Destroy hosted input focus guard failed: slot=" + slot
                    + ", error=" + e.getClass().getSimpleName());
        }
    }

    private void ensureDisplayImeLocalPolicyAsync(String reason) {
        final int targetDisplayId = displayId;
        if (targetDisplayId <= DEFAULT_DISPLAY_ID || !hasVirtualDisplay()
                || imePolicyConfiguredDisplayId == targetDisplayId
                || imePolicySetupDisplayId == targetDisplayId) {
            return;
        }
        final int generation = ++imePolicySetupGeneration;
        imePolicySetupDisplayId = targetDisplayId;
        checkDisplayImeLocalPolicy(reason, () -> {
            if (generation == imePolicySetupGeneration && targetDisplayId == displayId) {
                imePolicySetupDisplayId = -1;
            }
        }, () -> {
            if (generation == imePolicySetupGeneration && targetDisplayId == displayId) {
                imePolicySetupDisplayId = -1;
                Log.w(TAG, "Virtual display IME policy setup failed without blocking launch: "
                        + "slot=" + slot + ", display=" + targetDisplayId
                        + ", reason=" + reason);
            }
        });
    }

    void checkDisplayImeLocalPolicy(String reason, Runnable onConfirmed,
                                            Runnable onRejected) {
        long readyDeadlineUptimeMs = SystemClock.uptimeMillis()
                + DISPLAY_IME_POLICY_READY_TIMEOUT_MS;
        checkDisplayImeLocalPolicyUntilReady(reason, onConfirmed, onRejected,
                readyDeadlineUptimeMs, 0);
    }

    private void checkDisplayImeLocalPolicyUntilReady(
            String reason, Runnable onConfirmed, Runnable onRejected,
            long readyDeadlineUptimeMs, int readinessAttempt) {
        final int targetDisplayId = displayId;
        VirtualDisplayImePolicyReadinessPolicy.Decision readiness =
                VirtualDisplayImePolicyReadinessPolicy.evaluate(
                        targetDisplayId, hasVirtualDisplay(), embeddedSlotClosing[stateSlot],
                        SystemClock.uptimeMillis(), readyDeadlineUptimeMs);
        if (readiness == VirtualDisplayImePolicyReadinessPolicy.Decision.RETRY) {
            if (readinessAttempt == 0) {
                Log.i(TAG, "Wait for virtual display before IME policy: slot=" + slot
                        + ", display=" + targetDisplayId + ", reason=" + reason);
            }
            mainHandler.postDelayed(() -> checkDisplayImeLocalPolicyUntilReady(
                            reason, onConfirmed, onRejected, readyDeadlineUptimeMs,
                            readinessAttempt + 1),
                    DISPLAY_IME_POLICY_READY_RETRY_MS);
            return;
        }
        if (readiness == VirtualDisplayImePolicyReadinessPolicy.Decision.REJECT) {
            Log.w(TAG, "Virtual display was not ready for IME policy: slot=" + slot
                    + ", display=" + targetDisplayId
                    + ", attempts=" + readinessAttempt
                    + ", closing=" + embeddedSlotClosing[stateSlot]
                    + ", reason=" + reason);
            mainHandler.post(onRejected);
            return;
        }
        if (imePolicyConfiguredDisplayId == targetDisplayId) {
            mainHandler.post(onConfirmed);
            return;
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            // Before Android 10 there is no per-display IME policy. The single system IME is
            // hosted by the default display while its InputConnection can target the focused
            // app on the virtual display.
            imePolicyConfiguredDisplayId = targetDisplayId;
            Log.i(TAG, "Virtual display IME policy: slot=" + slot
                    + ", display=" + targetDisplayId
                    + ", policy=PLATFORM_DEFAULT"
                    + ", imeDisplay=" + DEFAULT_DISPLAY_ID
                    + ", configured=true"
                    + ", reason=" + reason
                    + ", backend=pre-Q");
            mainHandler.post(onConfirmed);
            return;
        }
        try {
            displayImePolicyExecutor.execute(() -> {
                boolean configured = applyDisplayImeLocalPolicy(targetDisplayId, reason);
                mainHandler.post(() -> {
                    if (targetDisplayId != displayId || !hasVirtualDisplay()) {
                        checkDisplayImeLocalPolicyUntilReady(
                                reason, onConfirmed, onRejected,
                                readyDeadlineUptimeMs, readinessAttempt + 1);
                    } else if (configured) {
                        onConfirmed.run();
                    } else {
                        onRejected.run();
                    }
                });
            });
        } catch (RuntimeException e) {
            Log.w(TAG, "Queue virtual display IME policy failed: slot=" + slot
                    + ", display=" + targetDisplayId + ", error="
                    + e.getClass().getSimpleName());
            mainHandler.post(onRejected);
        }
    }

    private boolean applyDisplayImeLocalPolicy(int targetDisplayId, String reason) {
        if (targetDisplayId != displayId || !hasVirtualDisplay()) {
            return false;
        }
        Integer beforePolicy = null;

        boolean windowManagerRequested = false;
        Integer actualPolicy;
        boolean rootBridgeRequested = false;
        rootBridgeRequested = true;
        actualPolicy = rootInputBridgeClient.setDisplayImePolicy(
                getRootInputBridgeToken(), targetDisplayId,
                DISPLAY_IME_POLICY_LOCAL_HIDDEN);
        if (actualPolicy == null && targetDisplayId == displayId
                && hasVirtualDisplay()) {
            // A prewarm may have been in flight when the first request failed. Retry the
            // shell bridge once before treating this as a capability failure.
            ensureRootInputBridgeStarted(false, true);
            actualPolicy = rootInputBridgeClient.setDisplayImePolicy(
                    getRootInputBridgeToken(), targetDisplayId,
                    DISPLAY_IME_POLICY_LOCAL_HIDDEN);
            if (actualPolicy == null && targetDisplayId == displayId
                    && hasVirtualDisplay()) {
                ensureRootInputBridgeStarted(true, true);
                actualPolicy = rootInputBridgeClient.setDisplayImePolicy(
                        getRootInputBridgeToken(), targetDisplayId,
                        DISPLAY_IME_POLICY_LOCAL_HIDDEN);
            }
        }
        boolean configured = actualPolicy != null
                ? actualPolicy == DISPLAY_IME_POLICY_LOCAL_HIDDEN
                : false;
        if (configured && targetDisplayId == displayId && hasVirtualDisplay()) {
            imePolicyConfiguredDisplayId = targetDisplayId;
        }
        String rootVerification = actualPolicy == null ? "deferred"
                : configured ? "confirmed" : "failed";
        String policyBackend = "WindowManager(root-bridge)";
        int logPriority = configured ? Log.INFO : Log.WARN;
        Log.println(logPriority, TAG, "Virtual display IME policy: slot=" + slot
                + ", display=" + targetDisplayId
                + ", policy=LOCAL"
                + ", imeDisplay=" + targetDisplayId
                + ", before=" + formatDisplayImePolicy(beforePolicy)
                + ", actual=" + formatDisplayImePolicy(actualPolicy)
                + ", rootVerification=" + rootVerification
                + ", windowManagerRequested=" + windowManagerRequested
                + ", rootBridgeRequested=" + rootBridgeRequested
                + ", configured=" + configured
                + ", reason=" + reason
                + ", backend=" + policyBackend);
        return configured;
    }

    private String formatDisplayImePolicy(Integer policy) {
        if (policy == null) {
            return "unknown";
        }
        return policy == DISPLAY_IME_POLICY_LOCAL_HIDDEN
                ? "LOCAL" : String.valueOf(policy);
    }

    @SuppressLint("BlockedPrivateApi")
    private Integer getDisplayImePolicyThroughWindowManager(int targetDisplayId) {
        Object windowManager = owner.getSystemService(Context.WINDOW_SERVICE);
        if (windowManager == null) {
            return null;
        }
        try {
            Method method = WindowManager.class.getDeclaredMethod(
                    "getDisplayImePolicy", int.class);
            method.setAccessible(true);
            Object value = method.invoke(windowManager, targetDisplayId);
            return value instanceof Integer ? (Integer) value : null;
        } catch (NoSuchMethodException e) {
            return null;
        } catch (ReflectiveOperationException | RuntimeException e) {
            Log.w(TAG, "Read virtual display IME policy failed: slot=" + slot
                    + ", display=" + targetDisplayId + ", error="
                    + e.getClass().getSimpleName());
            return null;
        }
    }

    @SuppressLint("BlockedPrivateApi")
    private boolean setDisplayImePolicyThroughWindowManager(int targetDisplayId,
                                                              int policy) {
        Object windowManager = owner.getSystemService(Context.WINDOW_SERVICE);
        if (windowManager == null) {
            return false;
        }
        try {
            Method method = WindowManager.class.getDeclaredMethod(
                    "setDisplayImePolicy", int.class, int.class);
            method.setAccessible(true);
            method.invoke(windowManager, targetDisplayId, policy);
            return true;
        } catch (NoSuchMethodException e) {
            Log.w(TAG, "Display IME policy API missing: slot=" + slot
                    + ", display=" + targetDisplayId
                    + ", sdk=" + Build.VERSION.SDK_INT);
            return false;
        } catch (ReflectiveOperationException | RuntimeException e) {
            Log.w(TAG, "Set virtual display IME policy failed: slot=" + slot
                    + ", display=" + targetDisplayId
                    + ", policy=" + policy + ", error="
                    + e.getClass().getSimpleName());
            return false;
        }
    }

    private boolean applyContentDrivenDisplayRotation(int targetDisplayId,
                                                      String description) {
        long startedAt = SystemClock.uptimeMillis();
        String bridgeToken = getRootInputBridgeToken();
        boolean applied = rootInputBridgeClient.setDisplayRotationAuto(
                bridgeToken, targetDisplayId);
        if (!applied) {
            ensureRootInputBridgeStarted(false, true);
            applied = rootInputBridgeClient.setDisplayRotationAuto(
                    bridgeToken, targetDisplayId);
        }
        if (applied) {
            Log.i(TAG, "Content-driven rotation Binder ok("
                    + (SystemClock.uptimeMillis() - startedAt) + "ms): " + description);
            return true;
        }
        String command = "cmd window set-ignore-orientation-request -d " + targetDisplayId
                + " false >/dev/null 2>&1; ignore_status=$?; "
                + "wm fixed-to-user-rotation -d " + targetDisplayId
                + " disabled >/dev/null 2>&1; fixed_status=$?; "
                + "if [ \"$fixed_status\" -ne 0 ]; then "
                + "wm set-fix-to-user-rotation -d " + targetDisplayId
                + " disabled >/dev/null 2>&1; fixed_status=$?; fi; "
                + "wm user-rotation -d " + targetDisplayId
                + " free >/dev/null 2>&1; rotation_status=$?; "
                + "if [ \"$rotation_status\" -ne 0 ]; then "
                + "wm set-user-rotation free -d " + targetDisplayId
                + " >/dev/null 2>&1; rotation_status=$?; fi; "
                + "echo __ONESTEP_ROTATION_AUTO ignore=$ignore_status"
                + " fixed=$fixed_status rotation=$rotation_status";
        ShellCommandResult result = runPrivilegedCommand(
                command, description + " shell fallback", true);
        String output = result.output == null ? "" : result.output;
        return result.exitCode == 0 && output.contains("ignore=0")
                && output.contains("fixed=0") && output.contains("rotation=0");
    }

    /**
     * Pins a floating display to a rotation while ignoring the hosted app's orientation
     * request. The Surface a floating window composes into has a fixed shape, so letting
     * the display rotate itself would paint the app sideways inside that surface.
     */
    private boolean applyFixedDisplayRotation(int targetDisplayId, int targetRotation,
                                              String description) {
        long startedAt = SystemClock.uptimeMillis();
        String bridgeToken = getRootInputBridgeToken();
        boolean applied = rootInputBridgeClient.setDisplayFixedRotation(
                bridgeToken, targetDisplayId, targetRotation);
        if (!applied) {
            ensureRootInputBridgeStarted(false, true);
            applied = rootInputBridgeClient.setDisplayFixedRotation(
                    getRootInputBridgeToken(), targetDisplayId, targetRotation);
        }
        if (applied) {
            Log.i(TAG, "Fixed display orientation Binder ok("
                    + (SystemClock.uptimeMillis() - startedAt) + "ms): " + description);
            return true;
        }
        String command = "cmd window set-ignore-orientation-request -d " + targetDisplayId
                + " true >/dev/null 2>&1; ignore_status=$?; "
                + "wm fixed-to-user-rotation -d " + targetDisplayId
                + " disabled >/dev/null 2>&1; fixed_status=$?; "
                + "if [ \"$fixed_status\" -ne 0 ]; then "
                + "wm set-fix-to-user-rotation -d " + targetDisplayId
                + " disabled >/dev/null 2>&1; fixed_status=$?; fi; "
                + "wm user-rotation -d " + targetDisplayId
                + " lock " + targetRotation
                + " >/dev/null 2>&1; rotation_status=$?; "
                + "if [ \"$rotation_status\" -ne 0 ]; then "
                + "wm set-user-rotation lock " + targetRotation
                + " -d " + targetDisplayId
                + " >/dev/null 2>&1; rotation_status=$?; fi; "
                + "echo __ONESTEP_FIXED_ROTATION ignore=$ignore_status"
                + " fixed=$fixed_status rotation=$rotation_status";
        ShellCommandResult result = runPrivilegedCommand(
                command, description + " shell fallback", true);
        String output = result.output == null ? "" : result.output;
        return result.exitCode == 0 && output.contains("ignore=0")
                && output.contains("fixed=0") && output.contains("rotation=0");
    }

    private boolean applySensorLandscapeDisplayRotation(int targetDisplayId,
                                                        int targetRotation,
                                                        String description) {
        long startedAt = SystemClock.uptimeMillis();
        String bridgeToken = getRootInputBridgeToken();
        boolean applied = rootInputBridgeClient.setDisplayLandscapeRotation(
                bridgeToken, targetDisplayId, targetRotation);
        if (!applied) {
            ensureRootInputBridgeStarted(false, true);
            applied = rootInputBridgeClient.setDisplayLandscapeRotation(
                    getRootInputBridgeToken(), targetDisplayId, targetRotation);
        }
        if (applied) {
            Log.i(TAG, "Landscape sensor rotation Binder ok("
                    + (SystemClock.uptimeMillis() - startedAt) + "ms): " + description);
            return true;
        }
        String command = "cmd window set-ignore-orientation-request -d " + targetDisplayId
                + " true >/dev/null 2>&1; ignore_status=$?; "
                + "wm fixed-to-user-rotation -d " + targetDisplayId
                + " disabled >/dev/null 2>&1; fixed_status=$?; "
                + "if [ \"$fixed_status\" -ne 0 ]; then "
                + "wm set-fix-to-user-rotation -d " + targetDisplayId
                + " disabled >/dev/null 2>&1; fixed_status=$?; fi; "
                + "wm user-rotation -d " + targetDisplayId
                + " lock " + targetRotation
                + " >/dev/null 2>&1; rotation_status=$?; "
                + "if [ \"$rotation_status\" -ne 0 ]; then "
                + "wm set-user-rotation lock " + targetRotation
                + " -d " + targetDisplayId
                + " >/dev/null 2>&1; rotation_status=$?; fi; "
                + "echo __ONESTEP_LANDSCAPE_ROTATION ignore=$ignore_status"
                + " fixed=$fixed_status rotation=$rotation_status";
        ShellCommandResult result = runPrivilegedCommand(
                command, description + " shell fallback", true);
        String output = result.output == null ? "" : result.output;
        return result.exitCode == 0 && output.contains("ignore=0")
                && output.contains("fixed=0") && output.contains("rotation=0");
    }

    private void configureNativeDisplayOrientationAsync(int targetDisplayId, String reason) {
        try {
            rootExecutor.execute(() -> {
                if (displayId != targetDisplayId) {
                    return;
                }
                boolean applied;
                if (floatingMode) {
                    // Keep the display aligned with the fixed-shape window surface,
                    // applying the requested in-window content rotation.
                    applied = applyFixedDisplayRotation(targetDisplayId,
                            contentRotation,
                            reason + " on floating display " + targetDisplayId);
                    if (!applied) {
                        Log.w(TAG, "Fixed floating display orientation unavailable for display "
                                + targetDisplayId);
                    }
                    return;
                }
                applied = applyContentDrivenDisplayRotation(targetDisplayId,
                        reason + " on display " + targetDisplayId);
                if (!applied) {
                    Log.w(TAG, "Content-driven rotation unavailable for display "
                            + targetDisplayId);
                }
            });
        } catch (RuntimeException e) {
            Log.w(TAG, "Queue content-driven display rotation failed: "
                    + e.getClass().getSimpleName());
        }
    }

    /**
     * Lets a layout host wait until a shortcut launch has moved past its initial
     * launcher activity before starting another shortcut from the same package.
     * Concurrent launches of the same process on two displays make Android route
     * child starts made from a service/application context to the process's newest
     * top task, which collapses both shortcut flows onto one display.
     */
    void waitForLayoutShortcutAdvance(LauncherApp app, long advanceTimeoutMs,
                                      Runnable onSettled) {
        if (onSettled == null) {
            return;
        }
        if (app == null || !app.isShortcutEntry()) {
            onSettled.run();
            return;
        }
        Intent launchIntent = app.createLaunchIntent();
        ComponentName initialComponent = launchIntent == null
                ? null : launchIntent.getComponent();
        if (initialComponent == null) {
            onSettled.run();
            return;
        }
        final String initial = HostedTaskParser.normalizeComponent(
                initialComponent.flattenToString());
        waitForLayoutShortcutLaunchIssued(app, initial,
                SystemClock.uptimeMillis() + 5000L, advanceTimeoutMs, onSettled);
    }

    /**
     * A layout host may still be waiting for its virtual display/surface before the
     * shortcut launch is actually issued; only start watching for chain progress once
     * this host has really launched its shortcut on its own display.
     */
    private void waitForLayoutShortcutLaunchIssued(LauncherApp app, String initialComponent,
                                                   long launchDeadline, long advanceTimeoutMs,
                                                   Runnable onSettled) {
        mainHandler.postDelayed(() -> {
            if (embeddedSlotClosing[stateSlot]) {
                onSettled.run();
                return;
            }
            if (displayId > DEFAULT_DISPLAY_ID
                    && launchRequestedDisplayId == displayId
                    && TextUtils.equals(launchRequestedPackage, app.packageName)) {
                final int targetDisplayId = displayId;
                final long advanceDeadline = SystemClock.uptimeMillis() + advanceTimeoutMs;
                scheduleLayoutShortcutAdvancePoll(targetDisplayId, app.packageName,
                        initialComponent, new HashSet<>(), new boolean[] {false},
                        advanceDeadline, onSettled);
                return;
            }
            if (SystemClock.uptimeMillis() >= launchDeadline) {
                onSettled.run();
                return;
            }
            waitForLayoutShortcutLaunchIssued(app, initialComponent,
                    launchDeadline, advanceTimeoutMs, onSettled);
        }, 70L);
    }

    private void scheduleLayoutShortcutAdvancePoll(int targetDisplayId,
                                                   String targetPackage,
                                                   String initialComponent,
                                                   Set<Integer> knownTaskIds,
                                                   boolean[] baselineReady,
                                                   long deadline, Runnable onSettled) {
        mainHandler.postDelayed(() -> {
            if (displayId != targetDisplayId || embeddedSlotClosing[stateSlot]) {
                onSettled.run();
                return;
            }
            try {
                rootExecutor.execute(() -> {
                    boolean advanced = false;
                    if (displayId == targetDisplayId && !embeddedSlotClosing[stateSlot]) {
                        ShellCommandResult stackList = runPrivilegedCommand(
                                TASK_STACK_LIST_COMMAND,
                                "check layout shortcut launch advance", false);
                        if (stackList.exitCode == 0 && !TextUtils.isEmpty(stackList.output)) {
                            List<HostedTaskParser.PackageTask> tasks =
                                    HostedTaskParser.findPackageTasks(
                                            stackList.output, targetPackage);
                            // The target display is dedicated to this layout entry; once a
                            // task beyond the launcher shell shows there, the chain is in
                            // place on this host.
                            for (HostedTaskParser.PackageTask task : tasks) {
                                if (task.displayId == targetDisplayId
                                        && !initialComponent.equals(task.topActivity)) {
                                    advanced = true;
                                    break;
                                }
                            }
                            if (!baselineReady[0]) {
                                for (HostedTaskParser.PackageTask task : tasks) {
                                    knownTaskIds.add(task.taskId);
                                }
                                baselineReady[0] = true;
                            } else if (!advanced) {
                                // Child activities started from an app service/application
                                // context have no source Activity; Android may attribute
                                // them to whichever task of the process was most recently
                                // focused on another display. Move the new task to the
                                // layout entry that launched this shortcut.
                                for (HostedTaskParser.PackageTask task : tasks) {
                                    if (knownTaskIds.contains(task.taskId)
                                            || task.displayId == targetDisplayId) {
                                        continue;
                                    }
                                    boolean moved = rootInputBridgeClient
                                            .moveTaskToDisplayQuiet(
                                                    getRootInputBridgeToken(),
                                                    task.taskId, targetDisplayId);
                                    Log.i(TAG, "Rehome layout shortcut task: slot=" + slot
                                            + ", task=" + task.taskId
                                            + ", fromDisplay=" + task.displayId
                                            + ", toDisplay=" + targetDisplayId
                                            + ", top=" + task.topActivity
                                            + ", moved=" + moved);
                                    if (moved) {
                                        break;
                                    }
                                }
                            }
                        }
                    }
                    final boolean done = advanced
                            || SystemClock.uptimeMillis() >= deadline
                            || displayId != targetDisplayId
                            || embeddedSlotClosing[stateSlot];
                    mainHandler.post(() -> {
                        if (done) {
                            onSettled.run();
                        } else {
                            scheduleLayoutShortcutAdvancePoll(targetDisplayId,
                                    targetPackage, initialComponent, knownTaskIds,
                                    baselineReady, deadline, onSettled);
                        }
                    });
                });
            } catch (RuntimeException e) {
                mainHandler.post(onSettled);
            }
        }, 160L);
    }

    private void scheduleHostedTaskResolution(String reason) {
        if (bridgePrewarmOnly || !canResolveHostedTask() || hostedTaskId > 0) {
            return;
        }
        int token = ++taskResolutionToken;
        for (int delayMs : HOSTED_TASK_RESOLUTION_DELAYS_MS) {
            mainHandler.postDelayed(() -> {
                if (token == taskResolutionToken && hostedTaskId <= 0) {
                    resolveHostedTask(reason, token);
                }
            }, delayMs);
        }
    }

    private boolean canResolveHostedTask() {
        return displayId > DEFAULT_DISPLAY_ID
                && slot >= 0
                && slot < MAX_WINDOWS
                && windowApps[stateSlot] != null
                && callbacks.isWindowSlotEnabled(slot)
                && isAvailable()
                && !callbacks.suppressEmbeddedStarts();
    }

    private void resolveHostedTask(String reason, int token) {
        final int targetDisplayId = displayId;
        final LauncherApp targetApp = slot >= 0 && slot < MAX_WINDOWS
                ? windowApps[stateSlot] : null;
        if (!canResolveHostedTask() || hostedTaskId > 0 || taskResolutionInFlight) {
            return;
        }
        taskResolutionInFlight = true;
        try {
            rootExecutor.execute(() -> {
                try {
                    if (token != taskResolutionToken || !canResolveHostedTask()) {
                        return;
                    }
                    ShellCommandResult stackList = runPrivilegedCommand(
                            TASK_STACK_LIST_COMMAND, "resolve task after " + reason, false);
                    if (token != taskResolutionToken || targetDisplayId != displayId) {
                        return;
                    }
                    if (stackList.exitCode != 0 || TextUtils.isEmpty(stackList.output)) {
                        Log.w(TAG, "Hosted task scan empty after " + reason);
                        return;
                    }
                    int resolvedTaskId = findVisibleHostedTaskId(
                            stackList.output, targetDisplayId, targetApp);
                    if (resolvedTaskId > 0) {
                        hostedTaskId = resolvedTaskId;
                        Log.i(TAG, "Resolved hosted task: slot=" + slot
                                + ", display=" + targetDisplayId
                                + ", taskId=" + resolvedTaskId);
                        mainHandler.post(() -> scheduleHostedSurfaceReveal(
                                targetApp, targetDisplayId));
                    }
                } finally {
                    taskResolutionInFlight = false;
                }
            });
        } catch (RuntimeException e) {
            taskResolutionInFlight = false;
        }
    }

    private int findHostedTaskId(String stackList, int targetDisplayId, LauncherApp app) {
        if (app == null) {
            return -1;
        }
        if (app.isHomeEntry()) {
            return HostedTaskParser.findHostedTaskIdForComponent(
                    stackList, targetDisplayId, app.packageName,
                    app.componentName.getClassName());
        }
        return HostedTaskParser.findHostedTaskId(
                stackList, targetDisplayId, app.packageName);
    }

    private int findVisibleHostedTaskId(
            String stackList, int targetDisplayId, LauncherApp app) {
        if (app == null) {
            return -1;
        }
        if (app.isHomeEntry()) {
            return HostedTaskParser.findVisibleHostedTaskIdForComponent(
                    stackList, targetDisplayId, app.packageName,
                    app.componentName.getClassName());
        }
        return HostedTaskParser.findVisibleHostedTaskId(
                stackList, targetDisplayId, app.packageName);
    }

    private void beginHostedSurfaceReveal(LauncherApp app) {
        if (hostedSurfaceRevealCallbackInstanceKey != null
                && !app.instanceKey().equals(hostedSurfaceRevealCallbackInstanceKey)) {
            hostedSurfaceRevealedCallback = null;
            hostedSurfaceRevealCallbackInstanceKey = null;
        }
        hostedSurfaceRevealPending = true;
        hostedSurfaceRevealInstanceKey = app.instanceKey();
        hostedSurfaceRevealDisplayId = displayId;
        hostedSurfaceRevealGeneration++;
        applyHostedSurfaceAlpha(0f, false);
        setLiveAppVisibleSafely(false);
    }

    private void scheduleHostedSurfaceReveal(LauncherApp app, int targetDisplayId) {
        final int generation = hostedSurfaceRevealGeneration;
        mainHandler.postDelayed(() -> {
            if (generation == hostedSurfaceRevealGeneration) {
                revealHostedSurfaceIfCurrent(app, targetDisplayId);
            }
        }, HOSTED_SURFACE_REVEAL_AFTER_VISIBLE_MS);
    }

    private void revealHostedSurfaceIfCurrent(LauncherApp app, int targetDisplayId) {
        if (app == null || !isHostedSurfaceRevealPending(app)
                || targetDisplayId != displayId || hostedTaskId <= 0
                || embeddedSlotClosing[stateSlot]) {
            return;
        }
        LauncherApp currentApp = slot >= 0 && slot < MAX_WINDOWS ? windowApps[stateSlot] : null;
        if (currentApp == null || !app.isSameInstance(currentApp)) {
            return;
        }
        Runnable onRevealed = app.instanceKey().equals(hostedSurfaceRevealCallbackInstanceKey)
                ? hostedSurfaceRevealedCallback : null;
        hostedSurfaceRevealPending = false;
        hostedSurfaceRevealInstanceKey = null;
        hostedSurfaceRevealDisplayId = -1;
        hostedSurfaceRevealedCallback = null;
        hostedSurfaceRevealCallbackInstanceKey = null;
        applyHostedSurfaceAlpha(1f, false);
        setLiveAppVisibleSafely(true);
        if (onRevealed != null) {
            onRevealed.run();
        }
    }

    private void cancelHostedSurfaceReveal() {
        hostedSurfaceRevealGeneration++;
        hostedSurfaceRevealPending = false;
        hostedSurfaceRevealInstanceKey = null;
        hostedSurfaceRevealDisplayId = -1;
        hostedSurfaceRevealedCallback = null;
        hostedSurfaceRevealCallbackInstanceKey = null;
    }

    private void createVirtualDisplay(SurfaceHolder holder, int viewWidth, int viewHeight) {
        if (virtualDisplayCreationInProgress) {
            Log.w(TAG, "Skip concurrent virtual display creation for slot " + slot);
            return;
        }
        if (hasVirtualDisplay() && displayId > DEFAULT_DISPLAY_ID) {
            Log.w(TAG, "Keep existing virtual display instead of recreating slot " + slot
                    + ": display=" + displayId);
            attachVirtualDisplaySurface(holder);
            return;
        }
        virtualDisplayCreationInProgress = true;
        try {
            createVirtualDisplayInternal(holder, viewWidth, viewHeight);
        } finally {
            virtualDisplayCreationInProgress = false;
        }
    }

    private void createVirtualDisplayInternal(SurfaceHolder holder, int viewWidth,
                                              int viewHeight) {
        VirtualDisplaySpec spec = makeVirtualDisplaySpec();
        if (!ensureVirtualDisplaySurfaceReady(holder, spec)) {
            return;
        }
        ensureTrustedDisplayRole();
        Log.i(TAG, "Virtual display permissions: trusted="
                + (owner.checkSelfPermission(ADD_TRUSTED_DISPLAY_PERMISSION)
                == PackageManager.PERMISSION_GRANTED));
        displayReleaseGeneration++;
        if (!releaseVirtualDisplay()) {
            unavailableReason = "旧虚拟显示释放失败，已阻止重复创建";
            Log.e(TAG, unavailableReason + " for slot " + slot);
            return;
        }
        int createGeneration = ++virtualDisplayCreateGeneration;
        String displayName = "OneStepSlot-" + slot
                + "/P" + android.os.Process.myPid()
                + "/G" + createGeneration;
        int trustedInteractiveFlags = DisplayManager.VIRTUAL_DISPLAY_FLAG_PUBLIC
                | DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY
                | DisplayManager.VIRTUAL_DISPLAY_FLAG_PRESENTATION
                | VIRTUAL_DISPLAY_FLAG_SUPPORTS_TOUCH_HIDDEN
                | VIRTUAL_DISPLAY_FLAG_TRUSTED_HIDDEN
                | VIRTUAL_DISPLAY_FLAG_OWN_FOCUS_HIDDEN;
        int trustedPrivateFlags = DisplayManager.VIRTUAL_DISPLAY_FLAG_PRESENTATION
                | VIRTUAL_DISPLAY_FLAG_SUPPORTS_TOUCH_HIDDEN
                | VIRTUAL_DISPLAY_FLAG_TRUSTED_HIDDEN
                | VIRTUAL_DISPLAY_FLAG_OWN_FOCUS_HIDDEN;
        int touchInteractiveFlags = DisplayManager.VIRTUAL_DISPLAY_FLAG_PUBLIC
                | DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY
                | DisplayManager.VIRTUAL_DISPLAY_FLAG_PRESENTATION
                | VIRTUAL_DISPLAY_FLAG_SUPPORTS_TOUCH_HIDDEN;
        int touchPrivateFlags = DisplayManager.VIRTUAL_DISPLAY_FLAG_PRESENTATION
                | VIRTUAL_DISPLAY_FLAG_SUPPORTS_TOUCH_HIDDEN;
        int publicOwnContentFlags = DisplayManager.VIRTUAL_DISPLAY_FLAG_PUBLIC
                | DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY
                | DisplayManager.VIRTUAL_DISPLAY_FLAG_PRESENTATION;
        int[] flagCandidates = {
                trustedInteractiveFlags | VIRTUAL_DISPLAY_FLAG_ROTATES_WITH_CONTENT_HIDDEN,
                trustedPrivateFlags | VIRTUAL_DISPLAY_FLAG_ROTATES_WITH_CONTENT_HIDDEN,
                touchInteractiveFlags | VIRTUAL_DISPLAY_FLAG_ROTATES_WITH_CONTENT_HIDDEN,
                touchPrivateFlags | VIRTUAL_DISPLAY_FLAG_ROTATES_WITH_CONTENT_HIDDEN,
                publicOwnContentFlags | VIRTUAL_DISPLAY_FLAG_ROTATES_WITH_CONTENT_HIDDEN,
                trustedInteractiveFlags,
                trustedPrivateFlags,
                touchInteractiveFlags,
                touchPrivateFlags,
                publicOwnContentFlags,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_PUBLIC
                        | DisplayManager.VIRTUAL_DISPLAY_FLAG_PRESENTATION,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_PRESENTATION,
                0,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY
                        | DisplayManager.VIRTUAL_DISPLAY_FLAG_PRESENTATION,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_PUBLIC
                        | DisplayManager.VIRTUAL_DISPLAY_FLAG_PRESENTATION
        };
        int selectedFlags = 0;
        boolean homeSupportRequested = false;
        String homeSupportFailure = "";
        String failures = "";
        if (!startRootInputBridgeIfNeeded(false, true)) {
            unavailableReason = "root 虚拟显示桥未就绪";
            Log.e(TAG, unavailableReason + " for slot " + slot);
            return;
        }
        RootVirtualDisplayBridgeClient.CreateResult result =
                rootVirtualDisplayBridgeClient.create(
                        getRootInputBridgeToken(), slot, displayName,
                        spec.width, spec.height, spec.densityDpi,
                        holder.getSurface(), flagCandidates);
        if (result.isStaleSystemServiceFailure()) {
            Log.w(TAG, "Restart stale root display bridge before retrying slot " + slot);
            rootVirtualDisplayBridgeClient.close();
            if (startRootInputBridgeIfNeeded(true, true)) {
                result = rootVirtualDisplayBridgeClient.create(
                        getRootInputBridgeToken(), slot, displayName,
                        spec.width, spec.height, spec.densityDpi,
                        holder.getSurface(), flagCandidates);
            }
        }
        if (result.isSuccess()) {
            rootManagedVirtualDisplay = true;
            displayId = result.displayId;
            selectedFlags = result.selectedFlags;
            homeSupportRequested = result.homeSupportRequested;
            homeSupportFailure = result.homeSupportFailure;
            primaryHomeEnhancementActive =
                    VirtualDisplayHomeSupport.shouldUseEnhancedHomeLaunch(
                            true, result.homeSupportRequested,
                            result.primaryHomeHookActive);
//                ShizukuServiceUtil.bindShizukuMouseMonitorUserServiceByDisplayId(displayId, spec.width, spec.height);
        } else {
            failures = result.failure;
        }
        Display hostedDisplay = waitForHostedDisplay(displayId);
        if (!hasVirtualDisplay() || hostedDisplay == null) {
            if (rootManagedVirtualDisplay) {
                rootVirtualDisplayBridgeClient.release(getRootInputBridgeToken(), slot);
                rootManagedVirtualDisplay = false;
            }
            displayId = -1;
            unavailableReason = "创建虚拟显示失败 " + failures;
            Log.w(TAG, unavailableReason + " for slot " + slot);
            return;
        }
        lastViewWidth = viewWidth;
        lastViewHeight = viewHeight;
        displayWidth = spec.width;
        displayHeight = spec.height;
        displayDensityDpi = spec.densityDpi;
        displayUsesDualMainLayout = callbacks.isDualMainLayout();
        displayId = hostedDisplay.getDisplayId();
        surfaceDetached = false;
        unavailableReason = "";
        int actualDisplayFlags = getDisplayFlagsForDiagnostics(hostedDisplay);
        if (!RootVirtualDisplayFlags.hasRequiredTrustedDisplay(
                Build.VERSION.SDK_INT, rootManagedVirtualDisplay, actualDisplayFlags)) {
            unavailableReason = "root 虚拟显示未获得 trusted 标志";
            Log.e(TAG, unavailableReason + ": display=" + displayId
                    + ", flags=0x" + Integer.toHexString(actualDisplayFlags));
            releaseVirtualDisplay();
            return;
        }
        virtualDisplayHasSystemDecorations = actualDisplayFlags >= 0
                ? (actualDisplayFlags
                & DISPLAY_FLAG_SHOULD_SHOW_SYSTEM_DECORATIONS_HIDDEN) != 0
                : selectedFlags != 0;
        virtualNavigationBarHeightPx = virtualDisplayHasSystemDecorations
                ? resolveVirtualNavigationBarHeight(hostedDisplay) : 0;
        if ((selectedFlags & VIRTUAL_DISPLAY_FLAG_ROTATES_WITH_CONTENT_HIDDEN) == 0
                || (actualDisplayFlags >= 0
                && (actualDisplayFlags & DISPLAY_FLAG_ROTATES_WITH_CONTENT_HIDDEN) == 0)) {
            Log.w(TAG, "Virtual display cannot follow app orientation for slot " + slot
                    + ": requestedRotateFlag="
                    + ((selectedFlags & VIRTUAL_DISPLAY_FLAG_ROTATES_WITH_CONTENT_HIDDEN)
                    != 0)
                    + ", actualDisplayFlags=0x" + Integer.toHexString(actualDisplayFlags));
        }
        Log.i(TAG, "Root virtual display ready for slot " + slot + ": displayId=" + displayId
                + ", view=" + viewWidth + "x" + viewHeight
                + ", virtual=" + spec.width + "x" + spec.height
                + ", densityDpi=" + spec.densityDpi
                + ", hiddenNavigationHeight=" + virtualNavigationBarHeightPx
                + ", displayFlags=0x" + Integer.toHexString(actualDisplayFlags)
                + ", rotatesWithContent="
                + ((selectedFlags & VIRTUAL_DISPLAY_FLAG_ROTATES_WITH_CONTENT_HIDDEN) != 0)
                + ", displayRotatesWithContent="
                + (actualDisplayFlags < 0 ? "unknown" : String.valueOf(
                (actualDisplayFlags & DISPLAY_FLAG_ROTATES_WITH_CONTENT_HIDDEN) != 0))
                + ", homeSupport=" + homeSupportRequested
                + (homeSupportFailure.isEmpty()
                ? "" : ", homeSupportFallback=" + homeSupportFailure));
        configureNativeDisplayOrientationAsync(displayId, "initialize virtual display");
        ensureRootInputBridgeStarted();
        if (floatingMode || callbacks.isMainPaneSlot(slot)) {
            ensureDisplayImeLocalPolicyAsync("initialize virtual display");
        }
    }


    private String buildRootInputBridgeToken() {
        try {
            PackageInfo packageInfo = packageManager.getPackageInfo(owner.getPackageName(), 0);
            long versionCode = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
                    ? packageInfo.getLongVersionCode()
                    : packageInfo.versionCode;
            ApplicationInfo applicationInfo = owner.getApplicationInfo();
            return versionCode + ":" + packageInfo.lastUpdateTime + ":"
                    + applicationInfo.sourceDir;
        } catch (PackageManager.NameNotFoundException | RuntimeException e) {
            return "unknown";
        }
    }

    private String getRootInputBridgeToken() {
        String token = cachedRootInputBridgeToken;
        if (token != null) {
            return token;
        }
        synchronized (rootInputBridgeStartLock) {
            if (cachedRootInputBridgeToken == null) {
                cachedRootInputBridgeToken = buildRootInputBridgeToken();
            }
            return cachedRootInputBridgeToken;
        }
    }

    private void registerCrossAppLaunchRouting(String bridgeToken) {
        if (!rootVirtualDisplayBridgeClient.registerCrossAppLaunchCallback(
                bridgeToken,
                callbacks::onCrossAppLaunch,
                callbacks::onSystemTaskEvent)) {
            Log.w(TAG, "Cross-app launch routing callback unavailable for slot " + slot);
        }
    }

    private boolean startRootInputBridgeIfNeeded(boolean force) {
        return startRootInputBridgeIfNeeded(force, true);
    }

    private boolean startRootInputBridgeIfNeeded(boolean force, boolean requireRoot) {
        synchronized (rootInputBridgeStartLock) {
            if (!force) {
                registerCrossAppLaunchRouting(getRootInputBridgeToken());
                return true;
            }
            callbacks.setRootInputBridgeLastStartUptime(SystemClock.uptimeMillis());
            return restartRootInputBridge();
        }
    }

    private boolean restartRootInputBridge() {
        registerCrossAppLaunchRouting(getRootInputBridgeToken());
        return true;
    }

    private void ensureTrustedDisplayRole() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU
                || owner.checkSelfPermission(ADD_TRUSTED_DISPLAY_PERMISSION)
                == PackageManager.PERMISSION_GRANTED) {
            return;
        }
        synchronized (owner) {
            if (!callbacks.claimTrustedDisplayRoleSetup()) {
                return;
            }
        }

        String command = "cmd role add-role-holder --user 0 "
                + shellQuote(VIRTUAL_DISPLAY_ROLE) + " "
                + shellQuote(owner.getPackageName()) + " 0";
        ShellCommandResult result = runPrivilegedCommand(command,
                "grant trusted virtual display role", false);
        boolean granted = owner.checkSelfPermission(ADD_TRUSTED_DISPLAY_PERMISSION)
                == PackageManager.PERMISSION_GRANTED;
        Log.i(TAG, "Trusted virtual display role setup: granted=" + granted
                + ", exitCode=" + result.exitCode);
    }

    private void refreshVirtualDisplaySize(SurfaceHolder holder,
                                           int viewWidth, int viewHeight,
                                           boolean forceVirtualDisplayResize) {
        if (!hasVirtualDisplay() || displayId < 0) {
            createVirtualDisplay(holder, viewWidth, viewHeight);
            return;
        }
        if (floatingMode) {
            refreshFloatingDisplaySize(holder, viewWidth, viewHeight,
                    forceVirtualDisplayResize);
            return;
        }
        // Slot displays are pinned to the host display resolution. Layout changes only
        // rescale the SurfaceView buffer, so OneStep/fullscreen switching and main/side
        // swaps must never resize the display (that would re-render and relaunch the app).
        // A resize is only needed when the host display itself changed (rotation etc.).
        VirtualDisplaySpec targetSpec = makeHostDisplaySpec();
        boolean geometryMatches = displayWidth == targetSpec.width
                && displayHeight == targetSpec.height;
        boolean densityMatches = displayDensityDpi == targetSpec.densityDpi;
        if ((!geometryMatches || !densityMatches) && resizeVirtualDisplay(targetSpec)) {
            holder.setFixedSize(displayWidth, displayHeight);
            lastViewWidth = viewWidth;
            lastViewHeight = viewHeight;
            return;
        }
        keepVirtualDisplaySurfaceSize(holder, viewWidth, viewHeight);
    }

    /** Floating windows still follow their own surface size and DPI slider. */
    private void refreshFloatingDisplaySize(SurfaceHolder holder,
                                            int viewWidth, int viewHeight,
                                            boolean forceVirtualDisplayResize) {
        if (containerResizeSuspended) {
            keepVirtualDisplaySurfaceSize(holder, viewWidth, viewHeight);
            return;
        }
        boolean targetDualMainLayout = callbacks.isDualMainLayout();
        boolean leavingDualMainLayout = displayUsesDualMainLayout
                && !targetDualMainLayout;
        if (!forceVirtualDisplayResize
                && !VirtualDisplayViewportPolicy.shouldResizeForContainerLayout(
                callbacks.isLargeScreenDevice(), targetDualMainLayout, leavingDualMainLayout)) {
            keepVirtualDisplaySurfaceSize(holder, viewWidth, viewHeight);
            return;
        }
        Rect layoutReferenceRect = getReferenceRenderRect();
        if (!forceVirtualDisplayResize
                && !hasMatchingAspectRatio(viewWidth, viewHeight,
                layoutReferenceRect.width(), layoutReferenceRect.height())) {
            keepVirtualDisplaySurfaceSize(holder, viewWidth, viewHeight);
            return;
        }
        VirtualDisplaySpec targetSpec = applyMainPaneAspectCorrection(
                leavingDualMainLayout && !callbacks.isMultiWindowMode()
                        ? makeWorkspaceVirtualDisplaySpec() : makeTargetVirtualDisplaySpec());
        boolean targetAspectMatches = hasMatchingAspectRatio(
                displayWidth, displayHeight, targetSpec.width, targetSpec.height);
        boolean targetSizeMatches = displayWidth == targetSpec.width
                && displayHeight == targetSpec.height;
        boolean targetGeometryMatches = forceVirtualDisplayResize
                ? targetSizeMatches : targetAspectMatches;
        boolean targetDensityMatches = displayDensityDpi == targetSpec.densityDpi;
        if ((!targetGeometryMatches || !targetDensityMatches)
                && resizeVirtualDisplay(targetSpec)) {
            displayUsesDualMainLayout = targetDualMainLayout;
            holder.setFixedSize(displayWidth, displayHeight);
            lastViewWidth = viewWidth;
            lastViewHeight = viewHeight;
            return;
        }
        if (targetGeometryMatches && targetDensityMatches) {
            displayUsesDualMainLayout = targetDualMainLayout;
        }
        keepVirtualDisplaySurfaceSize(holder, viewWidth, viewHeight);
    }

    /**
     * Applies the title-bar DPI slider to this floating window and resizes the virtual
     * display when it is already running. 0 restores the configured display DPI.
     */
    public void setFloatingDensityDpi(int densityDpi) {
        int clamped = densityDpi <= 0 ? 0
                : VirtualDisplayDensityPolicy.clampWindowDensityDpi(densityDpi);
        if (floatingDensityOverrideDpi == clamped) {
            return;
        }
        floatingDensityOverrideDpi = clamped;
        Log.i(TAG, "Floating window density override: slot=" + slot
                + ", display=" + displayId + ", densityDpi=" + clamped);
        if (displayId >= 0 && hasVirtualDisplay()) {
            refreshContainerSize(true);
        }
    }

    /** Current virtual-display density, or 0 before the display exists. */
    public int getDensityDpi() {
        return displayDensityDpi;
    }

    private void keepVirtualDisplaySurfaceSize(SurfaceHolder holder,
                                               int viewWidth, int viewHeight) {
        Rect surfaceFrame = holder.getSurfaceFrame();
        if (surfaceFrame == null
                || surfaceFrame.width() != displayWidth
                || surfaceFrame.height() != displayHeight) {
            holder.setFixedSize(displayWidth, displayHeight);
        }
        lastViewWidth = viewWidth;
        lastViewHeight = viewHeight;
    }

    /** Pins the virtual-display resolution of a 高效布局 child window. */
    public void setFixedDisplaySize(int width, int height) {
        fixedDisplayWidth = Math.max(0, width);
        fixedDisplayHeight = Math.max(0, height);
    }

    /**
     * Rotates the hosted app content inside the unchanged window frame. The virtual
     * display keeps its base size (the window/SurfaceView size) and only its display
     * rotation changes, so 0/1/2/3 cycle the content through four directions.
     */
    public void setContentRotation(int rotation) {
        int normalized = ((rotation % 4) + 4) % 4;
        if (contentRotation == normalized) {
            return;
        }
        contentRotation = normalized;
        if (displayId <= DEFAULT_DISPLAY_ID || !hasVirtualDisplay()) {
            return;
        }
        final int targetDisplayId = displayId;
        final int targetRotation = normalized;
        try {
            rootExecutor.execute(() -> {
                if (displayId != targetDisplayId || !hasVirtualDisplay()) {
                    return;
                }
                if (!applyFixedDisplayRotation(targetDisplayId, targetRotation,
                        "content rotation on floating display " + targetDisplayId)) {
                    Log.w(TAG, "Content rotation unavailable for display "
                            + targetDisplayId);
                }
            });
        } catch (RuntimeException e) {
            Log.w(TAG, "Queue content rotation failed: "
                    + e.getClass().getSimpleName());
        }
    }

    /** Current app content rotation (0..3). */
    public int getContentRotation() {
        return contentRotation;
    }

    private VirtualDisplaySpec fixedDisplaySpec() {
        if (fixedDisplayWidth <= 0 || fixedDisplayHeight <= 0) {
            return null;
        }
        return new VirtualDisplaySpec(fixedDisplayWidth, fixedDisplayHeight,
                calculateFloatingDensityDpi());
    }

    private VirtualDisplaySpec makeVirtualDisplaySpec() {
        if (!floatingMode) {
            return makeHostDisplaySpec();
        }
        VirtualDisplaySpec fixed = fixedDisplaySpec();
        if (fixed != null) {
            return fixed;
        }
        if (displayWidth > 0 && displayHeight > 0 && displayDensityDpi > 0) {
            return new VirtualDisplaySpec(displayWidth, displayHeight, displayDensityDpi);
        }
        return makeTargetVirtualDisplaySpec();
    }

    private VirtualDisplaySpec makeTargetVirtualDisplaySpec() {
        if (!floatingMode) {
            return makeHostDisplaySpec();
        }
        VirtualDisplaySpec fixed = fixedDisplaySpec();
        if (fixed != null) {
            return fixed;
        }
        return applyMainPaneAspectCorrection(
                makeVirtualDisplaySpecForRect(resolveReferenceRectForSlot()));
    }

    /**
     * Resolution every on-screen slot runs at: exactly the display that hosts this activity.
     * Slot frames only uniformly scale that buffer, so moving an app between the main pane,
     * a side slot and fullscreen never changes the display mode and never re-renders or
     * relaunches the hosted app.
     */
    private VirtualDisplaySpec makeHostDisplaySpec() {
        android.util.DisplayMetrics metrics = owner.getResources().getDisplayMetrics();
        return new VirtualDisplaySpec(
                Math.max(1, metrics.widthPixels),
                Math.max(1, metrics.heightPixels),
                Math.max(1, metrics.densityDpi));
    }

    /**
     * A freshly opened secondary slot hosts an app that lays out against the device's logical
     * screen. Reusing the shrunk active-main rect here forces a narrower aspect than the app
     * paints, so the bottom band is never drawn (the "new second display has a black edge"
     * symptom). The active main keeps its own frame because its resident app reflows on resize.
     */
    private Rect resolveReferenceRectForSlot() {
        if (floatingMode) {
            int width = surfaceView.getWidth();
            int height = surfaceView.getHeight();
            if (width > 0 && height > 0) {
                return new Rect(0, 0, width, height);
            }
            return getReferenceRenderRect();
        }
        int activeMainSlot = callbacks.activeMainSlot();
        boolean isActiveMain = activeMainSlot >= 0 && activeMainSlot == slot;
        if (!isActiveMain) {
            View workspace = callbacks.workspace();
            if (workspace != null && workspace.getWidth() > 0 && workspace.getHeight() > 0) {
                return new Rect(0, 0, workspace.getWidth(), workspace.getHeight());
            }
        }
        return getReferenceRenderRect();
    }

    private Rect resolveOwnAspectRect() {
        if ((!floatingMode && !callbacks.isMainPaneSlot(slot)) || embeddedSlotClosing[stateSlot]) {
            return null;
        }
        int viewWidth = surfaceView.getWidth();
        int viewHeight = surfaceView.getHeight();
        if (viewWidth <= 0 || viewHeight <= 0) {
            return null;
        }
        return new Rect(0, 0, viewWidth, viewHeight);
    }

    /**
     * Keeps a main-pane buffer aligned with its own view aspect. The shared device-resolution
     * budget is preserved and the density is never touched, so an aspect correction resizes the
     * display without relaunching the hosted app or oscillating during main/side swaps.
     */
    private VirtualDisplaySpec applyMainPaneAspectCorrection(VirtualDisplaySpec baseSpec) {
        if (baseSpec == null || !floatingMode) {
            // Slot displays are pinned to the host display resolution; their frames keep the
            // same aspect ratio, so no per-slot aspect correction is needed or allowed.
            return baseSpec;
        }
        if (fixedDisplayWidth > 0 && fixedDisplayHeight > 0) {
            // 高效布局 child windows keep the exact resolution of their saved/layout rect
            // (including after temporary maximize cancel); never re-derive it from view
            // rounding or the window would drift from the layout configuration.
            return baseSpec;
        }
        Rect ownRect = resolveOwnAspectRect();
        if (ownRect == null
                || !VirtualDisplayViewportPolicy.shouldRefreshForTargetAspect(
                baseSpec.width, baseSpec.height, ownRect.width(), ownRect.height())) {
            return baseSpec;
        }
        int longEdge = Math.max(baseSpec.width, baseSpec.height);
        int correctedWidth;
        int correctedHeight;
        if (ownRect.width() >= ownRect.height()) {
            correctedWidth = longEdge;
            correctedHeight = Math.max(1, Math.round(longEdge
                    * ownRect.height() / (float) ownRect.width()));
        } else {
            correctedHeight = longEdge;
            correctedWidth = Math.max(1, Math.round(longEdge
                    * ownRect.width() / (float) ownRect.height()));
        }
        float qualityScale = calculateMinimumQualityScale(correctedWidth, correctedHeight);
        if (qualityScale > 1f) {
            correctedWidth = Math.max(1, Math.round(correctedWidth * qualityScale));
            correctedHeight = Math.max(1, Math.round(correctedHeight * qualityScale));
        }
        int[] capped = VirtualDisplaySizePolicy.capLongEdge(
                correctedWidth, correctedHeight, getHostDisplayMaxLongEdge());
        return new VirtualDisplaySpec(capped[0], capped[1], baseSpec.densityDpi);
    }

    private VirtualDisplaySpec makeWorkspaceVirtualDisplaySpec() {
        if (!floatingMode) {
            return makeHostDisplaySpec();
        }
        View workspace = callbacks.workspace();
        if (workspace == null || workspace.getWidth() <= 0 || workspace.getHeight() <= 0) {
            return makeTargetVirtualDisplaySpec();
        }
        return makeVirtualDisplaySpecForRect(
                new Rect(0, 0, workspace.getWidth(), workspace.getHeight()));
    }

    private VirtualDisplaySpec makeVirtualDisplaySpecForRect(Rect referenceRect) {
        // Every slot represents the same logical screen. Deriving the mode from each slot's
        // rounded view size made main/side swaps oscillate by a few pixels and relaunch apps.
        int referenceWidth = Math.max(1, referenceRect.width());
        int referenceHeight = Math.max(1, referenceRect.height());
        if (floatingMode) {
            // Render the floating window 1:1 with its surface at the configured "设置dpi":
            // text stays exactly full-screen sized while the window shows a smaller logical
            // viewport and the hosted app reflows into it.
            int[] floatingDimensions = VirtualDisplaySizePolicy.capLongEdge(
                    referenceWidth, referenceHeight, getHostDisplayMaxLongEdge());
            return new VirtualDisplaySpec(floatingDimensions[0], floatingDimensions[1],
                    calculateFloatingDensityDpi());
        }
        int virtualWidth = referenceWidth;
        int virtualHeight = referenceHeight;
        float qualityScale = calculateMinimumQualityScale(virtualWidth, virtualHeight);
        if (qualityScale > 1f) {
            virtualWidth = Math.max(1, Math.round(virtualWidth * qualityScale));
            virtualHeight = Math.max(1, Math.round(virtualHeight * qualityScale));
        }
        int[] cappedDimensions = VirtualDisplaySizePolicy.capLongEdge(
                virtualWidth, virtualHeight, getHostDisplayMaxLongEdge());
        virtualWidth = cappedDimensions[0];
        virtualHeight = cappedDimensions[1];
        boolean largeScreenDevice = callbacks.isLargeScreenDevice();
        boolean useTabletDensity = largeScreenDevice && !callbacks.isDualMainLayout();
        int densityDpi = VirtualDisplayDensityPolicy.calculateDensityDpi(
                referenceWidth,
                referenceHeight,
                virtualWidth,
                virtualHeight,
                owner.getResources().getDisplayMetrics().densityDpi,
                largeScreenDevice,
                useTabletDensity);
        float tabletPixelScale = VirtualDisplayDensityPolicy.calculateTabletPixelScale(
                virtualWidth, virtualHeight, densityDpi, useTabletDensity);
        if (tabletPixelScale > 1f) {
            virtualWidth = Math.max(1, Math.round(virtualWidth * tabletPixelScale));
            virtualHeight = Math.max(1, Math.round(virtualHeight * tabletPixelScale));
        }
        cappedDimensions = VirtualDisplaySizePolicy.capLongEdge(
                virtualWidth, virtualHeight, getHostDisplayMaxLongEdge());
        virtualWidth = cappedDimensions[0];
        virtualHeight = cappedDimensions[1];
        return new VirtualDisplaySpec(virtualWidth, virtualHeight, densityDpi);
    }

    /**
     * Density for the floating window's virtual display: the per-window slider value, or
     * {@link VirtualDisplayDensityPolicy#DEFAULT_WINDOW_DENSITY_DPI} (300) when the user
     * has not set one. It intentionally ignores the global "设置dpi".
     */
    private int calculateFloatingDensityDpi() {
        if (floatingDensityOverrideDpi > 0) {
            return floatingDensityOverrideDpi;
        }
        return VirtualDisplayDensityPolicy.DEFAULT_WINDOW_DENSITY_DPI;
    }

    private int getHostDisplayMaxLongEdge() {
        int width = owner.getResources().getDisplayMetrics().widthPixels;
        int height = owner.getResources().getDisplayMetrics().heightPixels;
        int maxLongEdge = Math.max(width, height);
        return maxLongEdge > 0 ? maxLongEdge : VIRTUAL_DISPLAY_FALLBACK_MAX_LONG_EDGE_PX;
    }

    private boolean resizeVirtualDisplay(VirtualDisplaySpec spec) {
        if (spec == null || !hasVirtualDisplay() || displayId <= DEFAULT_DISPLAY_ID) {
            return false;
        }
        int oldWidth = displayWidth;
        int oldHeight = displayHeight;
        boolean resized;
        if (rootManagedVirtualDisplay) {
            resized = rootVirtualDisplayBridgeClient.resize(
                    getRootInputBridgeToken(), slot,
                    spec.width, spec.height, spec.densityDpi);
        } else {
            try {
                virtualDisplay.resize(spec.width, spec.height, spec.densityDpi);
                resized = true;
            } catch (RuntimeException e) {
                resized = false;
                Log.w(TAG, "Virtual display resize failed for slot " + slot
                        + ": " + e.getClass().getSimpleName());
            }
        }
        if (!resized) {
            Log.w(TAG, "Virtual display kept old aspect after resize rejection: slot=" + slot
                    + ", display=" + displayId
                    + ", current=" + oldWidth + "x" + oldHeight
                    + ", requested=" + spec.width + "x" + spec.height);
            return false;
        }
        displayWidth = spec.width;
        displayHeight = spec.height;
        displayDensityDpi = spec.densityDpi;
        virtualNavigationBarHeightPx = virtualDisplayHasSystemDecorations
                ? resolveVirtualNavigationBarHeight(displayManager.getDisplay(displayId)) : 0;
        Log.i(TAG, "Virtual display resized to match container aspect: slot=" + slot
                + ", display=" + displayId
                + ", old=" + oldWidth + "x" + oldHeight
                + ", new=" + displayWidth + "x" + displayHeight
                + ", densityDpi=" + displayDensityDpi);
        if (floatingMode) {
            // A resize can leave the display rotated by the app's orientation request;
            // pin it back so the new window shape shows upright content.
            configureNativeDisplayOrientationAsync(displayId,
                    "resize floating display");
        }
        return true;
    }

    private static boolean hasMatchingAspectRatio(int firstWidth, int firstHeight,
                                                  int secondWidth, int secondHeight) {
        if (firstWidth <= 0 || firstHeight <= 0 || secondWidth <= 0 || secondHeight <= 0) {
            return false;
        }
        float firstAspect = firstWidth / (float) firstHeight;
        float secondAspect = secondWidth / (float) secondHeight;
        return Math.abs(firstAspect - secondAspect)
                / Math.max(0.0001f, secondAspect)
                <= VIRTUAL_DISPLAY_ASPECT_RATIO_TOLERANCE;
    }

    private boolean ensureVirtualDisplaySurfaceReady(SurfaceHolder holder,
                                                     VirtualDisplaySpec spec) {
        if (holder == null || spec == null) {
            return false;
        }
        Surface surface = holder.getSurface();
        if (surface == null || !surface.isValid()) {
            return false;
        }
        Rect frame = holder.getSurfaceFrame();
        if (frame != null && frame.width() == spec.width && frame.height() == spec.height) {
            return true;
        }
        holder.setFixedSize(spec.width, spec.height);
        Log.i(TAG, "Wait for full-size Surface before virtual display creation: slot=" + slot
                + ", current=" + (frame == null ? "unknown"
                : frame.width() + "x" + frame.height())
                + ", required=" + spec.width + "x" + spec.height);
        return false;
    }

    private Rect getReferenceRenderRect() {
        View workspace = callbacks.workspace();
        if (workspace != null && workspace.getWidth() > 0 && workspace.getHeight() > 0) {
            return new Rect(0, 0, workspace.getWidth(), workspace.getHeight());
        }
        int width = Math.max(1, owner.getResources().getDisplayMetrics().widthPixels);
        int height = Math.max(1, owner.getResources().getDisplayMetrics().heightPixels);
        return new Rect(0, 0, width, height);
    }

    private float calculateMinimumQualityScale(int width, int height) {
        int shortEdge = Math.min(width, height);
        long area = (long) width * (long) height;
        float shortEdgeScale = VIRTUAL_DISPLAY_MIN_SHORT_EDGE_PX
                / (float) Math.max(1, shortEdge);
        float areaScale = (float) Math.sqrt(VIRTUAL_DISPLAY_MIN_AREA_PX
                / (double) Math.max(1L, area));
        return Math.max(1f, Math.max(shortEdgeScale, areaScale));
    }

    private boolean releaseVirtualDisplay() {
        invalidateTaskResolution();
        invalidateDisplayImePolicySetup();
        sensorLandscapeRotationGeneration++;
        requestedSensorLandscapeRotation = -1;
        sensorLandscapeRotationApplied = false;
        if (retainSensorPolicyOnRelease) {
            sensorPolicyGeneration++;
            sensorServiceIdlePackage = "";
            sensorServiceUidOverrideConfirmed = false;
        } else {
            resetSensorServiceUidOverrideAsync();
        }
        focusRequestGeneration++;
        destroyHostedInputFocusGuard();
        pendingApp = null;
        cancelHostedSurfaceReveal();
        launchRequestedPackage = "";
        launchRequestedUserId = -1;
        launchRequestedDisplayId = -1;
        rootInputBridgeClient.close();
        VirtualDisplay displayToRelease = virtualDisplay;
        boolean rootDisplayToRelease = rootManagedVirtualDisplay;
        int displayIdToRelease = displayId;
        if (rootDisplayToRelease) {
            rootVirtualDisplayBridgeClient.setSurface(
                    getRootInputBridgeToken(), slot, null);
            rootVirtualDisplayBridgeClient.release(getRootInputBridgeToken(), slot);
            rootManagedVirtualDisplay = false;
            Log.i(TAG, "Released root virtual display for slot " + slot
                    + ": displayId=" + displayIdToRelease);
        } else if (displayToRelease != null) {
            try {
                displayToRelease.setSurface(null);
                surfaceDetached = true;
            } catch (RuntimeException e) {
                Log.w(TAG, "Detach virtual display before release failed for slot " + slot
                        + ", display=" + displayIdToRelease + ": "
                        + e.getClass().getSimpleName());
            }
            try {
                displayToRelease.release();
            } catch (RuntimeException e) {
                Log.e(TAG, "Release virtual display failed for slot " + slot
                        + ", display=" + displayIdToRelease + ": "
                        + e.getClass().getSimpleName());
                return false;
            }
            if (virtualDisplay == displayToRelease) {
                virtualDisplay = null;
            }
            Log.i(TAG, "Released virtual display for slot " + slot
                    + ": displayId=" + displayIdToRelease);
        }
        closeBackgroundDisplaySurface();
        displayId = -1;
        primaryHomeEnhancementActive = false;
        hostedTaskId = -1;
        imePolicyConfiguredDisplayId = -1;
        displayWidth = 0;
        displayHeight = 0;
        displayDensityDpi = 0;
        virtualNavigationBarHeightPx = 0;
        virtualDisplayHasSystemDecorations = false;
        displayUsesDualMainLayout = false;
        lastViewWidth = 0;
        lastViewHeight = 0;
        surfaceDetached = false;
        return true;
    }

    private int resolveVirtualNavigationBarHeight(Display display) {
        int densityDpi = displayDensityDpi > 0 ? displayDensityDpi
                : owner.getResources().getDisplayMetrics().densityDpi;
        int fallback = Math.max(1, Math.round(
                VIRTUAL_NAVIGATION_BAR_FALLBACK_HEIGHT_DP
                        * Math.max(1, densityDpi) / 160f));
        if (display == null) {
            return Math.min(Math.max(0, displayHeight), fallback);
        }
        int resolved = 0;
        try {
            Resources resources = owner.createDisplayContext(display).getResources();
            for (String resourceName : VIRTUAL_NAVIGATION_BAR_HEIGHT_RESOURCES) {
                int resourceId = resources.getIdentifier(resourceName, "dimen", "android");
                if (resourceId != 0) {
                    resolved = Math.max(resolved,
                            resources.getDimensionPixelSize(resourceId));
                }
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "Could not resolve virtual navigation height for display "
                    + display.getDisplayId() + ": " + e.getClass().getSimpleName());
        }
        int height = resolved > 0 ? resolved : fallback;
        return Math.min(Math.max(0, displayHeight), height);
    }

    private void releaseVirtualDisplayWithRetry(String reason, Runnable onReleased) {
        int generation = ++displayReleaseGeneration;
        releaseVirtualDisplayWithRetry(reason, onReleased, generation, 1);
    }

    private void releaseVirtualDisplayWithRetry(String reason, Runnable onReleased,
                                                int generation, int attempt) {
        if (generation != displayReleaseGeneration) {
            return;
        }
        if (releaseVirtualDisplay()) {
            if (onReleased != null) {
                onReleased.run();
            }
            return;
        }
        if (attempt >= VIRTUAL_DISPLAY_RELEASE_MAX_ATTEMPTS) {
            Log.e(TAG, "Virtual display release exhausted retries for slot " + slot
                    + ", display=" + displayId + ", reason=" + reason);
            return;
        }
        mainHandler.postDelayed(() -> releaseVirtualDisplayWithRetry(
                        reason, onReleased, generation, attempt + 1),
                VIRTUAL_DISPLAY_RELEASE_RETRY_MS);
    }

    private void discardVirtualDisplayCandidate(VirtualDisplay candidate, int flags) {
        try {
            candidate.setSurface(null);
        } catch (RuntimeException e) {
            Log.w(TAG, "Detach rejected virtual display candidate failed for slot " + slot
                    + ", flags=" + flags + ": " + e.getClass().getSimpleName());
        }
        try {
            candidate.release();
        } catch (RuntimeException e) {
            Log.e(TAG, "Release rejected virtual display candidate failed for slot " + slot
                    + ", flags=" + flags + ": " + e.getClass().getSimpleName());
        }
    }

    private void invalidateDisplayImePolicySetup() {
        imePolicySetupGeneration++;
        imePolicySetupDisplayId = -1;
    }

    private void attachVirtualDisplaySurface(SurfaceHolder holder) {
        if (!hasVirtualDisplay() || holder == null || holder.getSurface() == null
                || !holder.getSurface().isValid()) {
            return;
        }
        try {
            displayReleaseGeneration++;
            if (setHostedDisplaySurface(holder.getSurface())) {
                surfaceDetached = false;
                closeBackgroundDisplaySurface();
            } else {
                throw new IllegalStateException("virtual display surface rejected");
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "Attach virtual display surface failed for slot " + slot
                    + ": " + e.getClass().getSimpleName());
        }
    }

    private void detachVirtualDisplaySurface() {
        if (!hasVirtualDisplay() || surfaceDetached) {
            return;
        }
        try {
            // The host window is hidden (OneStep moved to the background), so the
            // SurfaceView surface is about to die. Hand the display a dummy surface
            // instead of null: a null surface turns the display OFF, which sleeps the
            // hosted activities. A live surface keeps them resumed in the background.
            Surface backgroundSurface = ensureBackgroundDisplaySurface();
            if (backgroundSurface != null && setHostedDisplaySurface(backgroundSurface)) {
                surfaceDetached = true;
            } else {
                throw new IllegalStateException("virtual display keep-alive surface rejected");
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "Detach virtual display surface failed for slot " + slot + ": "
                    + e.getClass().getSimpleName());
            try {
                if (setHostedDisplaySurface(null)) {
                    surfaceDetached = true;
                }
            } catch (RuntimeException ignored) {
            }
        }
    }

    private Surface ensureBackgroundDisplaySurface() {
        if (backgroundDisplaySurface != null && backgroundDisplaySurface.isValid()) {
            return backgroundDisplaySurface;
        }
        closeBackgroundDisplaySurface();
        // The placeholder only keeps the display powered while OneStep is hidden; its
        // buffer size does not affect the hosted app's resolution. Keep it tiny so every
        // backgrounded slot does not pin two full-display buffers in memory.
        int width = 64;
        int height = 64;
        try {
            HandlerThread thread = new HandlerThread("OneStepDisplayKeepAlive-" + slot);
            thread.start();
            ImageReader reader = ImageReader.newInstance(
                    width, height, PixelFormat.RGBA_8888, 2);
            reader.setOnImageAvailableListener(r -> {
                try {
                    Image image = r.acquireLatestImage();
                    if (image != null) {
                        image.close();
                    }
                } catch (RuntimeException ignored) {
                    // Reader closed while a frame was being delivered.
                }
            }, new Handler(thread.getLooper()));
            backgroundDisplayThread = thread;
            backgroundDisplayReader = reader;
            backgroundDisplaySurface = reader.getSurface();
            Log.i(TAG, "Keep virtual display alive in background for slot " + slot
                    + ": display=" + displayId + ", " + width + "x" + height);
            return backgroundDisplaySurface;
        } catch (RuntimeException e) {
            Log.w(TAG, "Create background display surface failed for slot " + slot + ": "
                    + e.getClass().getSimpleName());
            closeBackgroundDisplaySurface();
            return null;
        }
    }

    private void closeBackgroundDisplaySurface() {
        ImageReader reader = backgroundDisplayReader;
        HandlerThread thread = backgroundDisplayThread;
        Surface surface = backgroundDisplaySurface;
        backgroundDisplaySurface = null;
        backgroundDisplayReader = null;
        backgroundDisplayThread = null;
        if (surface != null) {
            try {
                surface.release();
            } catch (RuntimeException ignored) {
            }
        }
        if (reader != null) {
            try {
                reader.setOnImageAvailableListener(null, null);
                reader.close();
            } catch (RuntimeException ignored) {
            }
        }
        if (thread != null) {
            thread.quitSafely();
        }
    }

    private String getHostedPackageName() {
        LauncherApp currentApp = slot >= 0 && slot < MAX_WINDOWS ? windowApps[stateSlot] : null;
        if (currentApp != null) {
            return currentApp.packageName;
        }
        return pendingApp != null ? pendingApp.packageName : "";
    }

    private boolean startWithActivityOptions(Intent launchIntent, LauncherApp app,
                                             int startEpoch, boolean launcherMainActivity) {
        if (!shouldRunEmbeddedStart(startEpoch)) {
            unavailableReason = "启动已取消";
            return false;
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            unavailableReason = "系统版本不支持 displayId 启动";
            return false;
        }

        Intent displayIntent = new Intent(launchIntent);
        displayIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        boolean oemCloneDirectLaunch = !app.isHomeEntry() && usesOemCloneResolver();
        if (oemCloneDirectLaunch) {
            // HyperOS resolves both installed instances before ActivityTaskManager applies
            // the requested user. Its system-app authorization plus cached target user
            // bypasses that chooser while preserving the explicit user selection.
            displayIntent.putExtra(EXTRA_XSPACE_AUTHORIZED, true)
                    .putExtra(EXTRA_XSPACE_TARGET_USER, app.userId())
                    .putExtra(EXTRA_CLONE_RESOLVER_CONFIRMED, true)
                    .putExtra(EXTRA_CLONE_RESOLVER_CALLING_USER,
                            android.os.Process.myUserHandle().hashCode())
                    .putExtra(EXTRA_CLONE_RESOLVER_CALLING_PACKAGE,
                            owner.getPackageName());
        }
        ActivityOptions options = (displayIntent.getFlags()
                & Intent.FLAG_ACTIVITY_NO_ANIMATION) != 0
                ? ActivityOptions.makeCustomAnimation(owner, 0, 0)
                : ActivityOptions.makeBasic();
        options.setLaunchDisplayId(displayId);
        try {
            if (launcherMainActivity && !app.isHomeEntry() && launcherApps != null
                    && !oemCloneDirectLaunch) {
                launcherApps.startMainActivity(
                        app.componentName, app.userHandle, null, options.toBundle());
            } else if (!app.isShortcutEntry()
                    && (app.isCurrentUser() || oemCloneDirectLaunch)) {
                // XSpace consumes EXTRA_XSPACE_TARGET_USER while the outbound Binder
                // caller remains OneStep. This both selects the exact app instance and
                // lets Android validate/grant the source URI against OneStep's UID.
                owner.startActivity(displayIntent, options.toBundle());
            } else {
                boolean rootStarted = rootVirtualDisplayBridgeClient.startActivityAsUser(
                        getRootInputBridgeToken(), displayIntent,
                        android.os.Process.myUserHandle().hashCode(),
                        app.userId(), displayId);
                if (!rootStarted) {
                    return false;
                }
            }
            Log.i(TAG, "ActivityOptions start ok: " + app.packageName
                    + " user=" + app.userId()
                    + " on display " + displayId);
            return true;
        } catch (RuntimeException e) {
            unavailableReason = e.getClass().getSimpleName();
            if (e instanceof SecurityException) {
                skipActivityOptionsLaunch = true;
            }
            Log.w(TAG, "ActivityOptions start failed: " + app.packageName
                    + " user=" + app.userId()
                    + " on display " + displayId + ": " + unavailableReason);
            return false;
        }
    }

    private ComponentName resolveLaunchComponent(Intent launchIntent) {
        ComponentName componentName = launchIntent.getComponent();
        if (componentName != null) {
            return componentName;
        }
        return launchIntent.resolveActivity(packageManager);
    }

    private boolean hasSuCommand() {
        Boolean cached = cachedSuCommandAvailable;
        if (cached != null) {
            return cached;
        }
        synchronized (RootVirtualDisplayHost.class) {
            cached = cachedSuCommandAvailable;
            if (cached != null) {
                return cached;
            }
            String[] knownPaths = {
                "/system/bin/su",
                "/system/xbin/su",
                "/product/bin/su",
                "/sbin/su",
                "/su/bin/su",
                "/debug_ramdisk/su"
            };
            for (String path : knownPaths) {
                if (new File(path).exists()) {
                    cachedSuCommandAvailable = true;
                    return true;
                }
            }

            Process process = null;
            try {
                process = new ProcessBuilder("sh", "-c", "command -v su")
                        .redirectErrorStream(true)
                        .start();
                boolean finished = waitForProcess(process, 600L);
                cachedSuCommandAvailable = finished && process.exitValue() == 0;
                return cachedSuCommandAvailable;
            } catch (IOException | InterruptedException | RuntimeException e) {
                if (e instanceof InterruptedException) {
                    Thread.currentThread().interrupt();
                }
                cachedSuCommandAvailable = false;
                return false;
            } finally {
                if (process != null) {
                    process.destroy();
                }
            }
        }
    }

    private void runPrivilegedCommandAsync(String command, String description) {
        runRootCommandAsync(command, description);
    }

    void ensureRootInputBridgeStarted() {
        ensureRootInputBridgeStarted(false, false);
    }

    void cleanupStaleTasksForPackages(String[] packageNames, int userId) {
        if (packageNames == null || packageNames.length == 0) {
            return;
        }
        rootExecutor.execute(() -> {
            ShizukuServiceUtil.waitServiceInitOver();
            for (String packageName : packageNames) {
                if (TextUtils.isEmpty(packageName)) {
                    continue;
                }
                boolean cleaned = rootInputBridgeClient.removeTasksForPackage(
                        getRootInputBridgeToken(), packageName, userId);
                Log.i(TAG, "Cleanup stale startup tasks: package=" + packageName
                        + ", userId=" + userId + ", result=" + cleaned);
            }
        });
    }

    /**
     * Refreshes this host after KernelSU grants ROOT while the OneStep process stays alive.
     * The virtual display itself is intentionally kept; only the cached capability and the
     * services that depend on it need to be brought online.
     */
    void onRootAuthorizationGranted() {
        cachedSuCommandAvailable = true;
        unavailableReason = "";
        ensureRootInputBridgeStarted();
        if (hasVirtualDisplay()) {
            syncLaunchRoutingSource();
            if (floatingMode || callbacks.isMainPaneSlot(slot)) {
                ensureDisplayImeLocalPolicyAsync("ROOT authorization granted");
            }
            scheduleHostedTaskResolution("ROOT authorization granted");
        }
        Log.i(TAG, "ROOT authorization applied to virtual display host: slot=" + slot
                + ", display=" + displayId);
    }

    private void ensureRootInputBridgeStarted(boolean force, boolean synchronous) {
        rootExecutor.execute(new Runnable() {
            @Override
            public void run() {
                ShizukuServiceUtil.waitServiceInitOver();

                if (synchronous) {
                    startRootInputBridgeIfNeeded(force);
                    return;
                }
                try {
                    rootExecutor.execute(() -> startRootInputBridgeIfNeeded(force));
                } catch (RuntimeException e) {
                    Log.w(TAG, "Queue direct input bridge start failed: "
                            + e.getClass().getSimpleName());
                }
            }
        });
    }

    private void showRootAuthorizationHintIfContentUnavailable() {
        mainHandler.post(() -> {
            if (layoutHostMode) {
                return;
            }
            boolean contentUnavailable = !callbacks.isActivityDestroyed()
                    && slot >= 0 && slot < MAX_WINDOWS
                    && windowApps[stateSlot] != null
                    && callbacks.isWindowSlotEnabled(slot)
                    && !callbacks.suppressEmbeddedStarts()
                    && hostedTaskId <= 0
                    && hostedSurfaceAlpha <= 0f;
            if (contentUnavailable) {
                callbacks.showRootAuthorizationHint();
            }
        });
    }

    void syncLaunchRoutingSource() {
        boolean floatingRoutingSource = floatingMode && !layoutHostMode
                && slot >= MainActivity.FLOATING_SLOT
                && slot < MainActivity.FLOATING_SLOT + MAX_FLOATING_WINDOWS;
        boolean active = (floatingRoutingSource
                || (!floatingMode && slot == callbacks.activeMainSlot()
                        && slot >= 0 && slot < MAX_WINDOWS))
                && displayId > DEFAULT_DISPLAY_ID
                && slot >= 0 && slot < windowApps.length
                && windowApps[stateSlot] != null;
        String packageName = active ? windowApps[stateSlot].packageName : "";
        sensorPolicyExecutor.execute(() -> rootVirtualDisplayBridgeClient.updateLaunchSource(
                getRootInputBridgeToken(), active ? displayId : DEFAULT_DISPLAY_ID,
                packageName, active));
    }

    private void runStartCommandAsync(String command, int startEpoch, String description) {
        runRootCommandAsync(buildGuardedStartCommand(command, startEpoch), description,
                startEpoch);
    }

    private String buildGuardedStartCommand(String command, int startEpoch) {
        if (embeddedStartEpochStore == null) {
            return command;
        }
        return "epoch=$(cat " + shellQuote(embeddedStartEpochStore.getFilePath())
                + " 2>/dev/null); if [ \"$epoch\" != \"" + startEpoch
                + "\" ]; then echo stale embedded start; exit 73; fi; " + command;
    }

    private ShellCommandResult runPrivilegedCommand(String command, String description) {
        return runPrivilegedCommand(command, description, true);
    }

    private ShellCommandResult runPrivilegedCommand(String command, String description,
                                                   boolean logOutput) {
        long startedAt = System.currentTimeMillis();
        ShellCommandResult result = runRootCommand(command);
        long elapsedMs = System.currentTimeMillis() - startedAt;
        if (result.exitCode == 0) {
            Log.i(TAG, "Root command ok(" + elapsedMs + "ms): "
                    + description + formatCommandLogOutput(result.output, logOutput));
        } else {
            Log.w(TAG, "Root command failed(" + result.exitCode + ", "
                    + elapsedMs + "ms): "
                    + description + formatCommandLogOutput(result.output, logOutput));
        }
        return result;
    }

    private void runRootCommandAsync(String command, String description) {
        runRootCommandAsync(rootExecutor, command, description);
    }

    private void runRootCommandAsync(ExecutorService executor, String command,
                                     String description) {
        executor.execute(() -> {
            long startedAt = System.currentTimeMillis();
            ShellCommandResult result = runRootCommand(command);
            long elapsedMs = System.currentTimeMillis() - startedAt;
            if (result.exitCode == 0) {
                Log.i(TAG, "Root command ok(" + elapsedMs + "ms): "
                        + description + " " + result.output);
            } else {
                Log.w(TAG, "Root command failed(" + result.exitCode + ", "
                        + elapsedMs + "ms): "
                        + description + " " + result.output);
            }
        });
    }

    private void runRootCommandAsync(String command, String description, int startEpoch) {
        rootExecutor.execute(() -> {
            if (!shouldRunEmbeddedStart(startEpoch)) {
                Log.i(TAG, "Skip stale start command: " + description);
                return;
            }
            long startedAt = System.currentTimeMillis();
            ShellCommandResult result = runRootCommand(command);
            if (result.exitCode == 73) {
                Log.i(TAG, "Skip stale start command: " + description);
                return;
            }
            long elapsedMs = System.currentTimeMillis() - startedAt;
            if (result.exitCode == 0) {
                Log.i(TAG, "Root command ok(" + elapsedMs + "ms): "
                        + description + " " + result.output);
            } else {
                Log.w(TAG, "Root command failed(" + result.exitCode + ", "
                        + elapsedMs + "ms): " + description + " " + result.output);
            }
        });
    }

    private ShellCommandResult runRootCommand(String command) {
        return persistentRootShell.run(command, ROOT_COMMAND_TIMEOUT_SECONDS);
    }

    private String formatCommandLogOutput(String output, boolean includeOutput) {
        if (TextUtils.isEmpty(output)) {
            return "";
        }
        return includeOutput ? " " + output : " <" + output.length() + " chars>";
    }

    private String shellQuote(String value) {
        return "'" + value.replace("'", "'\"'\"'") + "'";
    }

    private boolean hasGrantedSystemEmbeddingPermission() {
        return callbacks.hasGrantedSystemEmbeddingPermission();
    }

    private boolean isSystemAppInstall() {
        return callbacks.isSystemAppInstall();
    }

    private boolean shouldRunEmbeddedStart(int startEpoch) {
        // A floating window is an independent overlay. The main pane suspends embedded
        // starts while it goes fullscreen/background, but that must not cancel a window
        // the user opens explicitly (it used to make later floating windows fail with
        // "启动已取消").
        return floatingMode || callbacks.shouldRunEmbeddedStart(startEpoch);
    }

    private boolean isMainDisplaySlot(int targetSlot) {
        return callbacks.isMainDisplaySlot(targetSlot);
    }

    private void showEmbeddingHintIfNeeded(String reason) {
        callbacks.showEmbeddingHint(reason);
    }

    private void swapWithMain(int targetSlot) {
        callbacks.swapWithMain(targetSlot);
    }

    private int dp(float value) {
        return callbacks.dp(value);
    }

    private int getLatestPhysicalLandscapeRotation() {
        return callbacks.latestPhysicalLandscapeRotation();
    }

    private Set<String> getRecordedSensorUidOverrides() {
        return callbacks.recordedSensorUidOverrides();
    }

    private void recordSensorUidOverride(String packageName) {
        callbacks.recordSensorUidOverride(packageName);
    }

    private void clearSensorUidOverrideRecord(String packageName) {
        callbacks.clearSensorUidOverrideRecord(packageName);
    }

    private static boolean waitForProcess(Process process, long timeoutMs)
            throws InterruptedException {
        long deadline = SystemClock.uptimeMillis() + Math.max(0L, timeoutMs);
        while (SystemClock.uptimeMillis() <= deadline) {
            try {
                process.exitValue();
                return true;
            } catch (IllegalThreadStateException running) {
                long remaining = deadline - SystemClock.uptimeMillis();
                if (remaining <= 0L) {
                    return false;
                }
                Thread.sleep(Math.min(20L, remaining));
            }
        }
        return false;
    }

    int getDisplayId() {
        return displayId;
    }

    int getDisplayWidth() {
        return displayWidth;
    }

    int getDisplayHeight() {
        return displayHeight;
    }

    int getSlot() {
        return slot;
    }

    boolean hasRootAccess() {
        IShizukuCommonService rootInputBridgeService = ShizukuServiceUtil.getShizukuCommonService();
        return rootInputBridgeService != null;
    }
    private static long toWallTimeMillis(long uptimeMillis) {
        long nowWallTime = System.currentTimeMillis();
        long nowUptime = SystemClock.uptimeMillis();
        return nowWallTime - Math.max(0L, nowUptime - uptimeMillis);
    }

    private static String formatTimestamp(long wallTimeMillis) {
        return String.format(Locale.US, "%tF %<tT.%<tL", wallTimeMillis);
    }

    private static String formatCoordinate(float value) {
        return String.format(Locale.US, "%.1f", value);
    }

    private static String motionActionName(int actionMasked) {
        switch (actionMasked) {
            case MotionEvent.ACTION_DOWN:
                return "DOWN";
            case MotionEvent.ACTION_UP:
                return "UP";
            case MotionEvent.ACTION_MOVE:
                return "MOVE";
            case MotionEvent.ACTION_POINTER_DOWN:
                return "POINTER_DOWN";
            case MotionEvent.ACTION_POINTER_UP:
                return "POINTER_UP";
            case MotionEvent.ACTION_CANCEL:
                return "CANCEL";
            default:
                return String.valueOf(actionMasked);
        }
    }
}
