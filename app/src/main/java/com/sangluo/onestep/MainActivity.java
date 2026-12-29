package com.sangluo.onestep;

import com.sangluo.onestep.ui.widget.BatteryIndicatorView;
import com.sangluo.onestep.ui.widget.OneStepEditText;
import com.sangluo.onestep.xiaobu.ScreenTranslateRefresh;
import android.annotation.SuppressLint;
import android.Manifest;
import android.app.Activity;
import android.app.ActivityManager;
import android.app.ActivityOptions;
import android.app.WallpaperManager;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.ComponentName;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.ServiceConnection;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.LauncherApps;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Point;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.RippleDrawable;
import android.hardware.display.DisplayManager;
import android.hardware.input.InputManager;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.os.RemoteException;
import android.os.SystemClock;
import android.os.UserHandle;
import android.os.UserManager;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.provider.Settings;
import android.provider.MediaStore;
import android.service.notification.NotificationListenerService;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.util.Log;
import android.util.TypedValue;
import android.view.Display;
import android.view.Gravity;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.PixelCopy;
import android.view.Surface;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewPropertyAnimator;
import android.view.ViewParent;
import android.view.ViewTreeObserver;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextClock;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.content.FileProvider;

import com.sangluo.onestep.constant.CommonConstant;
import com.sangluo.onestep.ui.OneStepToast;
import com.sangluo.onestep.hook.BaiduImeHook;
import com.sangluo.onestep.utils.BaiduImeSwitcher;
import com.sangluo.onestep.ui.format.DurationFormatter;
import com.sangluo.onestep.data.settings.FloatingBallAppListPolicy;
import com.sangluo.onestep.data.settings.KeyShortcutAction;
import com.sangluo.onestep.data.settings.KeyShortcut;
import com.sangluo.onestep.data.settings.KeyShortcutStore;
import com.sangluo.onestep.data.settings.OneStepSettings;
import com.sangluo.onestep.data.settings.EfficientLayoutStore;
import com.sangluo.onestep.data.settings.SlotLayoutStore;
import com.sangluo.onestep.data.settings.OneStepSettingsStore;
import com.sangluo.onestep.data.settings.TopAppListPolicy;
import com.sangluo.onestep.data.apps.LauncherAppRepository;
import com.sangluo.onestep.feature.embedding.EmbeddedAppHost;
import com.sangluo.onestep.feature.embedding.HostedOrientationRequest;
import com.sangluo.onestep.feature.audio.AudioOutputController;
import com.sangluo.onestep.feature.embedding.DismissedAppClosePolicy;
import com.sangluo.onestep.feature.embedding.DefaultHomeRoutingPolicy;
import com.sangluo.onestep.feature.embedding.EmbeddedStartEpochStore;
import com.sangluo.onestep.feature.embedding.HiddenActivityViewHost;
import com.sangluo.onestep.feature.embedding.HostedDisplayRotationController;
import com.sangluo.onestep.feature.embedding.HostedTaskParser;
import com.sangluo.onestep.feature.drag.ImageDragSessionController;
import com.sangluo.onestep.feature.drag.ImageDragBridgeRegistry;
import com.sangluo.onestep.feature.drag.ImageDragFeatureGate;
import com.sangluo.onestep.feature.drag.ImageDragShareTarget;
import com.sangluo.onestep.feature.drag.ImageDragSourcePolicy;
import com.sangluo.onestep.feature.drag.ImageFileNamePolicy;
import com.sangluo.onestep.feature.drag.ImageShareTargetPolicy;
import com.sangluo.onestep.feature.layout.EfficientLayout;
import com.sangluo.onestep.feature.layout.EfficientLayoutController;
import com.sangluo.onestep.feature.layout.EfficientLayoutOverlayView;
import com.sangluo.onestep.feature.layout.EfficientLayoutGeometry;
import com.sangluo.onestep.feature.layout.SlotLayout;
import com.sangluo.onestep.feature.logging.SessionLogRecorder;
import com.sangluo.onestep.feature.screenshot.ScreenshotCaptureClient;
import com.sangluo.onestep.feature.screenshot.ScreenshotEditorActivity;
import com.sangluo.onestep.feature.screenrecord.RecordingDisplayOption;
import com.sangluo.onestep.feature.screenrecord.ScreenRecordingController;
import com.sangluo.onestep.feature.screenrecord.ScreenRecordingPickerDialog;
import com.sangluo.onestep.feature.tasks.RunningActivityCatalog;
import com.sangluo.onestep.feature.tasks.RunningTaskAppResolver;
import com.sangluo.onestep.feature.tasks.RunningTaskCatalog;
import com.sangluo.onestep.frida.FridaBridge;
import com.sangluo.onestep.model.LauncherApp;
import com.sangluo.onestep.model.PinnedTaskState;
import com.sangluo.onestep.shizuku.ShizukuKeyService;
import com.sangluo.onestep.system.root.PersistentRootShell;
import com.sangluo.onestep.system.root.ShellCommandResult;
import com.sangluo.onestep.system.root.ZygiskHookConfig;
import com.sangluo.onestep.system.ui.SystemUiController;
import com.sangluo.onestep.ui.audio.AudioOutputDialog;
import com.sangluo.onestep.ui.background.BlurredBackgroundView;
import com.sangluo.onestep.ui.floatingball.FloatingBallController;
import com.sangluo.onestep.ui.floatingball.FloatingBallItem;
import com.sangluo.onestep.ui.gesture.CornerTriggerGesturePolicy;
import com.sangluo.onestep.ui.performance.PerformanceMonitorController;
import com.sangluo.onestep.ui.settings.AppSearchPickerDialog;
import com.sangluo.onestep.ui.settings.SettingsPanelController;
import com.sangluo.onestep.ui.settings.ShortcutKeyCapture;
import com.sangluo.onestep.ui.tasks.TaskManagerDialog;
import com.sangluo.onestep.ui.virtualwindow.FloatingWindowSwitcherView;
import com.sangluo.onestep.ui.virtualwindow.MinimizedWindowDock;
import com.sangluo.onestep.ui.virtualwindow.VirtualDisplayContent;
import com.sangluo.onestep.ui.virtualwindow.VirtualWindowController;
import com.sangluo.onestep.ui.virtualwindow.VirtualWindowState;
import com.sangluo.onestep.ui.topbar.TopPanelController;
import com.sangluo.onestep.ui.widget.AppShortcutView;
import com.sangluo.onestep.ui.widget.FixedViewportFrameLayout;
import com.sangluo.onestep.ui.widget.PagingHorizontalScrollView;
import com.sangluo.onestep.ui.window.AppLaunchPlacement;
import com.sangluo.onestep.ui.window.EmptySideSlotClickPolicy;
import com.sangluo.onestep.ui.window.MainPaneFullscreenPolicy;
import com.sangluo.onestep.ui.window.OneStepWindowView;
import com.sangluo.onestep.ui.window.SideWindowInputShieldController;
import com.sangluo.onestep.ui.window.WindowAnimationController;
import com.sangluo.onestep.ui.window.WindowLayoutCalculator;
import com.sangluo.onestep.ui.window.WindowLayoutModePolicy;
import com.sangluo.onestep.utils.DeviceUtil;
import com.sangluo.onestep.utils.ExtDisplayUtil;
import com.sangluo.onestep.utils.ReflectUtil;
import com.sangluo.onestep.utils.ShizukuServiceUtil;
import com.sangluo.onestep.utils.SysServiceObjUtil;
import com.sangluo.onestep.view.EdgeBackIndicatorView;
import com.sangluo.onestep.speechassist.SpeechAssistSwitch;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.ref.WeakReference;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;

import static com.sangluo.onestep.data.settings.OneStepSettings.CORNER_TRIGGER_SENSITIVITY_DEFAULT;
import static com.sangluo.onestep.data.settings.OneStepSettings.HDMI_DENSITY_DEFAULT;
import static com.sangluo.onestep.data.settings.OneStepSettings.ONE_STEP_TRIGGER_AREA_SCALE_DEFAULT;
import static com.sangluo.onestep.data.settings.OneStepSettings.DEFAULT_SIDE_WINDOWS;
import static com.sangluo.onestep.data.settings.OneStepSettings.DESKTOP_PAGE_COLUMNS;
import static com.sangluo.onestep.data.settings.OneStepSettings.DESKTOP_PAGE_ROWS;
import static com.sangluo.onestep.data.settings.OneStepSettings.MAX_SIDE_WINDOWS;
import static com.sangluo.onestep.data.settings.OneStepSettings.TOP_APP_ICON_SCALE_DEFAULT;
import static com.sangluo.onestep.data.settings.OneStepSettings.TOP_APP_ICON_SIZE_DEFAULT_DP;
import static com.sangluo.onestep.data.settings.OneStepSettings.TOP_APP_STRIP_SPACING_SCALE_DEFAULT;
import static com.sangluo.onestep.data.settings.OneStepSettings.TOP_APP_STRIP_VERTICAL_PADDING_SCALE_DEFAULT;
import static com.sangluo.onestep.data.settings.OneStepSettings.TOP_NAV_CONTENT_HEIGHT_DP;
import static com.sangluo.onestep.data.settings.OneStepSettings.TOP_NAV_VERTICAL_MARGIN_SCALE_DEFAULT;
import static com.sangluo.onestep.data.settings.OneStepSettings.isSupportedGridLayout;
import static com.sangluo.onestep.data.settings.OneStepSettings.sanitizeCornerTriggerSensitivity;
import static com.sangluo.onestep.data.settings.OneStepSettings.sanitizeFloatingWindowCount;
import static com.sangluo.onestep.data.settings.OneStepSettings.sanitizeHdmiDensity;
import static com.sangluo.onestep.data.settings.OneStepSettings.oneStepTriggerAreaSizeDp;
import static com.sangluo.onestep.data.settings.OneStepSettings.sanitizeTopAppIconScale;
import static com.sangluo.onestep.data.settings.OneStepSettings.sanitizeTopAppStripSpacingScale;
import static com.sangluo.onestep.data.settings.OneStepSettings.sanitizeTopAppStripVerticalPaddingScale;
import static com.sangluo.onestep.data.settings.OneStepSettings.sanitizeOneStepTriggerAreaScale;
import static com.sangluo.onestep.data.settings.OneStepSettings.sanitizeTopNavVerticalMarginScale;

import rikka.shizuku.Shizuku;

public class MainActivity extends Activity {
    private static final String TAG = "OneStep40";
    private static final String ACTION_OPLUS_SKIN_CHANGED =
            "oplus.intent.action.SKIN_CHANGED";
    private static final String ACTION_MIUI_THEME_CHANGED =
            "miui.intent.action.THEME_CHANGED";
    private static final String ACTION_SMARTISAN_ICONS_CHANGED =
            "com.smartisanos.launcher.update_icon";
    private static final String ACTION_OVERLAY_CHANGED =
            "android.intent.action.OVERLAY_CHANGED";
    private static final int LAUNCHER_APP_LOAD_CACHED = 0;
    private static final int LAUNCHER_APP_LOAD_RELOAD = 1;
    private static final int LAUNCHER_APP_LOAD_THEME_REFRESH = 2;
    static final String EXTRA_SHOW_DESKTOP_HOME =
            "com.sangluo.onestep.extra.SHOW_DESKTOP_HOME";
    static final String EXTRA_DEFAULT_DISPLAY_RELAY_ATTEMPTED =
            "com.sangluo.onestep.extra.DEFAULT_DISPLAY_RELAY_ATTEMPTED";
    static WeakReference<MainActivity> defaultDisplayInstance =
            new WeakReference<>(null);
    private static final int MAX_WINDOWS = MAX_SIDE_WINDOWS + 2;
    /** First of the consecutive slot indices owned by the Windows-style floating windows. */
    static final int FLOATING_SLOT = MAX_WINDOWS;
    private static final int FLOATING_SLOT_COUNT = OneStepSettings.MAX_FLOATING_WINDOWS;
    /** Every per-slot array covers the layout slots plus every floating-window slot. */
    /** Pseudo slot range hosting the individual apps of a 高效布局 region. */
    static final int LAYOUT_APP_SLOT_BASE = MAX_WINDOWS + FLOATING_SLOT_COUNT;
    static final int LAYOUT_APP_SLOT_COUNT = 64;
    private static final int SLOT_CAPACITY =
            LAYOUT_APP_SLOT_BASE + LAYOUT_APP_SLOT_COUNT;
    private static final int REQUEST_PICK_BACKGROUND = 42;
    private static final int REQUEST_EXPORT_LOG_STORAGE = 43;
    private static final int TOP_MEDIA_AREA_MIN_HEIGHT_DP = 116;
    private static final int TOP_MEDIA_PLAYER_HEIGHT_DP = 76;
    private static final long PIP_MONITOR_INTERVAL_MS = 450L;
    private static final long PIP_MONITOR_RETRY_INTERVAL_MS = 1200L;
    private static final long RUNNING_TASK_MONITOR_INTERVAL_MS = 500L;
    private static final long RUNNING_TASK_MONITOR_RETRY_INTERVAL_MS = 2000L;
    private static final long RUNNING_TASK_EVENT_REFRESH_DELAY_MS = 32L;
    private static final int RUNNING_TASK_QUERY_LIMIT = 256;
    private static final long SUPERSEDED_DISPLAY_RELEASE_GRACE_MS = 5000L;
    private static final int TOP_NAV_VERTICAL_SPACING_DEFAULT_DP = 20;
    private static final int TOP_BAR_HEIGHT_DEFAULT_DP = 74;
    private static final int TOP_NAV_BUTTON_SIZE_DP = 24;
    private static final int TOP_NAV_BUTTON_SPACING_DP = 2;
    private static final int TOP_NAV_ICON_SIZE_DP = 20;
    private static final int MAIN_PANE_SWAP_BUTTON_WIDTH_DP = 40;
    private static final int MAIN_PANE_SWAP_BUTTON_HEIGHT_DP = 64;
    private static final int MAIN_PANE_SWAP_ICON_HORIZONTAL_PADDING_DP = 10;
    private static final int MAIN_PANE_SWAP_ICON_VERTICAL_PADDING_DP = 12;
    private static final int MEDIA_ROOT_COMMAND_TIMEOUT_SECONDS = 8;
    /** App opened by the floating-ball 记笔记 control. */
    private static final String NOTE_APP_PACKAGE = "md.obsidian";
    private static final String NOTE_APP_ACTIVITY = "md.obsidian.MainActivity";
    /** OEM freeform windowing mode used by the 记笔记 floating window. */
    private static final int NOTE_FLOATING_WINDOWING_MODE = 100;
    /** 翻译 app hosting the full-screen translation service used by the 翻译 control. */
    private static final String TRANSLATE_APP_PACKAGE = "com.coloros.translate";
    private static final String TRANSLATE_APP_PACKAGE_ALT = "com.oplus.translate";
    private static final String TRANSLATE_SERVICE_CLASS =
            "com.coloros.translate.screen.ScreenTranslationService";
    /** The service captures the display right after start; return the ball afterwards. */
    private static final long TRANSLATE_BALL_RESTORE_DELAY_MS = 2000L;
    private static final long DEVICE_BINDING_REPAIR_INTERVAL_MS = 1500L;
    /** USB data-role re-negotiation pacing when the external touchscreen is missing. */
    private static final long EXTERNAL_TOUCH_RECOVERY_FIRST_DELAY_MS = 2500L;
    private static final long EXTERNAL_TOUCH_RECOVERY_MIN_BACKOFF_MS = 5000L;
    private static final long EXTERNAL_TOUCH_RECOVERY_MAX_BACKOFF_MS = 60000L;
    private static final int EXTERNAL_TOUCH_RECOVERY_MAX_ATTEMPTS = 2;
    /** 记笔记 floating window size and centre, as fractions of the target display. */
    private static final float NOTE_WINDOW_WIDTH_RATIO = 0.36f;
    private static final float NOTE_WINDOW_HEIGHT_RATIO = 0.92f;
    private static final float NOTE_WINDOW_CENTER_X_RATIO = 0.5f;
    private static final float NOTE_WINDOW_CENTER_Y_RATIO = 0.5f;
    private static final String TASK_STACK_LIST_COMMAND =
            "cmd activity stack list 2>/dev/null || am stack list";
    private static final long SCREENSHOT_SETTLE_DELAY_MS = 48L;
    private static final long SCREENSHOT_EDITOR_LAUNCH_TIMEOUT_MS = 8000L;
    private static final long SCREEN_OCR_TOGGLE_WINDOW_MS = 60000L;
    private static final String[] KERNEL_SU_MANAGER_PACKAGES = {
            "me.weishu.kernelsu",
            "com.rifsxd.ksunext"
    };
    private static final int EMBEDDED_START_RETRY_MS = 25;
    private static final int EMBEDDED_START_MAX_RETRIES = 120;
    private static final int WINDOW_FRAME_SWITCH_ANIMATION_MS = 200;
    private static final int TOP_APP_REORDER_ANIMATION_MS = 220;
    private static final long WINDOW_SWITCH_IDLE_WARMUP_THRESHOLD_MS = 3000L;
    private static final int SIDE_DISMISS_DISTANCE_DP = 48;
    private static final int SIDE_DISMISS_SETTLE_MS = 180;
    /** Extra settle time for HOME injection when backgrounding a slot app. */
    private static final long BACKGROUND_HOME_SETTLE_MS = 260L;
    private static final int WINDOW_SCALE_APPEAR_MS = 240;
    private static final float WINDOW_SCALE_APPEAR_START = 0.82f;
    private static final int MAIN_APP_REPLACE_FADE_OUT_MS = 160;
    private static final int CORNER_TRIGGER_DISTANCE_DEFAULT_DP = 36;
    private static final int CORNER_TRIGGER_PREVIEW_HIDE_DELAY_MS = 2000;
    private static final int EXIT_FULLSCREEN_LAYOUT_DELAY_MS = 180;
    private static final int EMBEDDED_LAYOUT_REFRESH_DELAY_MS = 320;
    private static final int VIRTUAL_DISPLAY_MIN_SHORT_EDGE_PX = 1080;
    private static final long POST_ANIMATION_NON_CRITICAL_WORK_DELAY_MS = 64L;
    private static final long CROSS_APP_ROUTE_RETRY_MS = 60L;
    private static final long DEFAULT_HOME_RESTORE_DELAY_MS = 80L;
    private static final long HOSTED_DISPLAY_FOCUS_DELAY_MS = 80L;
    private static final long BLOCKED_RECENTS_RESTORE_TIMEOUT_MS = 1000L;
    private static final long DIRECT_BOOT_BRIDGE_PREWARM_RELEASE_DELAY_MS = 5000L;
    private static final int MAX_PENDING_CROSS_APP_ROUTES = 8;
    private static final long IMAGE_DRAG_CACHE_TTL_MS = 10L * 60L * 1000L;
    private static final long IMAGE_DRAG_CALLBACK_TIMEOUT_MS = 5000L;
    private static final int IMAGE_DRAG_SHARE_ANIMATION_MS = 180;
    static final String EXTRA_IMAGE_SHARE_ROUTE =
            "com.sangluo.onestep.extra.IMAGE_SHARE_ROUTE";
    static final String EXTRA_IMAGE_SHARE_WAIT_FOR_APP_READY =
            "com.sangluo.onestep.extra.IMAGE_SHARE_WAIT_FOR_APP_READY";
    private static final long MAX_SHARED_IMAGE_BYTES = 512L * 1024L * 1024L;
    private static final int DEFERRED_MEDIA_SESSION_REFRESH = 1;
    private static final int DEFERRED_MEDIA_UI_REFRESH = 1 << 1;
    private static final int DEFERRED_PLAYLIST_REFRESH = 1 << 2;
    private static final int DEFERRED_TOP_COMPONENT_REFRESH = 1 << 3;
    // Honors an app's fullscreen orientation request without waiting for device rotation.
    // WindowManager.DisplayImePolicy is hidden on older SDKs; keep the stable value here.
    private static final String[] REQUIRED_EMBEDDING_PERMISSIONS = {
            "android.permission.ACTIVITY_EMBEDDING",
            "android.permission.MANAGE_ACTIVITY_TASKS",
            "android.permission.MANAGE_ACTIVITY_STACKS",
            "android.permission.INTERNAL_SYSTEM_WINDOW",
            "android.permission.REAL_GET_TASKS",
            "android.permission.START_ACTIVITIES_FROM_BACKGROUND",
            "android.permission.ADD_TRUSTED_DISPLAY",
            "android.permission.MEDIA_CONTENT_CONTROL",
            "android.permission.STATUS_BAR",
            "android.permission.ASSOCIATE_INPUT_DEVICE_TO_DISPLAY"
    };

    private final LauncherApp[] windowApps = new LauncherApp[SLOT_CAPACITY];
    final OneStepWindowView[] windowViews = new OneStepWindowView[SLOT_CAPACITY];
    public static final EmbeddedAppHost[] embeddedHosts = new EmbeddedAppHost[SLOT_CAPACITY];
    private final int[] embeddedSyncGenerations = new int[SLOT_CAPACITY];
    private final boolean[] embeddedSlotClosing = new boolean[SLOT_CAPACITY];
    private final List<AppShortcutView> shortcutViews = new ArrayList<>();
    private final Set<String> taskBackedAppInstances = new HashSet<>();
    private final List<Integer> sideSlotOrder = new ArrayList<>();
    private final ArrayDeque<RoutedAppLaunch> pendingCrossAppRoutes = new ArrayDeque<>();
    private final Map<String, Intent> routedLaunchIntents = new HashMap<>();
    private final Map<String, PendingPreservedCallerRoute> pendingPreservedCallerRoutes =
            new HashMap<>();
    private static final long PRESERVED_CALLER_TASK_TIMEOUT_MS = 6000L;

    private static final class PendingPreservedCallerRoute {
        final LauncherApp targetApp;
        final int sourceDisplayId;
        final int sourceSlot;
        final String sourcePackage;
        final long createdAtUptime;

        PendingPreservedCallerRoute(LauncherApp targetApp, int sourceDisplayId, int sourceSlot,
                                    String sourcePackage, long createdAtUptime) {
            this.targetApp = targetApp;
            this.sourceDisplayId = sourceDisplayId;
            this.sourceSlot = sourceSlot;
            this.sourcePackage = sourcePackage;
            this.createdAtUptime = createdAtUptime;
        }
    }
    private PendingImageSharePromotion pendingImageSharePromotion;

    private List<LauncherApp> launcherApps = Collections.emptyList();
    /** Picker-only app pages without a launcher icon; never rendered on the desktop. */
    private List<LauncherApp> unlistedEntryApps = Collections.emptyList();
    private boolean unlistedEntryAppsLoading;
    private boolean unlistedEntryAppsPendingReload;
    private List<LauncherApp> shortcutEntryApps = Collections.emptyList();
    private boolean shortcutEntryAppsLoading;
    private boolean shortcutEntryAppsPendingReload;
    private boolean shortcutEntryAppsLoaded;
    private final com.sangluo.onestep.system.display.RootVirtualDisplayBridgeClient
            shortcutBridgeClient =
            new com.sangluo.onestep.system.display.RootVirtualDisplayBridgeClient();
    private List<LauncherApp> orderedTopAppCandidates = Collections.emptyList();
    private List<LauncherApp> topAppStripApps = Collections.emptyList();
    private Set<String> selectedTopAppInstanceKeys = Collections.emptySet();
    private List<LauncherApp> floatingBallApps = Collections.emptyList();
    private List<String> floatingBallAppKeys = Collections.emptyList();
    private boolean floatingBallEnabled = true;
    private boolean floatingBallDockingEnabled = true;
    private boolean notificationListenerBindForcePending;
    private int floatingBallOpacity = 100;
    private FloatingBallController floatingBallController;
    private ScreenRecordingController screenRecordingController;
    private boolean screenshotEditorOpen;
    private boolean deviceBindingRepairActive;
    private boolean inputDeviceListenerRegistered;
    private final InputManager.InputDeviceListener inputDeviceListener =
            new InputManager.InputDeviceListener() {
                @Override
                public void onInputDeviceAdded(int deviceId) {
                    scheduleImmediateDeviceBindingRepair();
                }

                @Override
                public void onInputDeviceRemoved(int deviceId) {
                }

                @Override
                public void onInputDeviceChanged(int deviceId) {
                }
            };
    private final ExecutorService deviceBindingExecutor =
            Executors.newSingleThreadExecutor(runnable -> {
                Thread thread = new Thread(runnable, "OneStep-device-binding");
                thread.setDaemon(true);
                return thread;
            });
    private final Runnable deviceBindingRepairRunnable = this::runDeviceBindingRepair;
    private volatile boolean externalTouchRecoveryInFlight;
    private volatile int externalTouchRecoveryDisplayId = -1;
    private volatile long externalTouchRecoveryBackoffMs;
    private volatile long lastExternalTouchRecoveryUptime;
    private volatile int externalTouchRecoveryAttempts;
    private volatile boolean externalTouchRecoverySuspended;
    private boolean screenshotCaptureInFlight;
    private long screenOcrActivatedAtUptime;
    private TaskManagerDialog taskManagerDialog;
    private List<LauncherApp> builtInDesktopApps = Collections.emptyList();
    private LauncherApp builtInDesktopApp;
    private boolean builtInDesktopResolutionFresh;
    private boolean oneStepDesktopSelected = true;
    private LauncherAppRepository launcherAppRepository;
    private final PersistentRootShell persistentRootShell = new PersistentRootShell();
    private boolean embeddingHintShown;
    private boolean rootAuthorizationHintShown;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService mediaRootExecutor = Executors.newSingleThreadExecutor();
    private final ExecutorService hookSettingsExecutor = Executors.newSingleThreadExecutor();
    private final ExecutorService displayImePolicyExecutor =
            Executors.newSingleThreadExecutor();
    private final ExecutorService sensorPolicyExecutor =
            Executors.newSingleThreadExecutor();
    private final ExecutorService visualEffectExecutor =
            Executors.newSingleThreadExecutor();
    private final ExecutorService wallpaperExecutor =
            Executors.newSingleThreadExecutor();
    private final ExecutorService pipDockExecutor = Executors.newSingleThreadExecutor();
    private final ExecutorService runningTaskExecutor = Executors.newSingleThreadExecutor();
    private final ExecutorService launcherIconExecutor = Executors.newSingleThreadExecutor();
    private final ExecutorService imageDragIoExecutor = Executors.newSingleThreadExecutor();
    private final Object rootInputBridgeStartLock = new Object();
    private boolean launcherIconReceiverRegistered;
    private LauncherApps launcherAppsManager;
    private boolean launcherAppsCallbackRegistered;
    private boolean launcherIconRefreshInFlight;
    private int pendingLauncherAppLoadMode = -1;
    private int launcherIconDensityDpi;
    private int launcherIconUiModeNight;
    private String launcherIconLocales = "";
    private static IShizukuKeyService mKeyService;
    private static boolean one_step_mode_flag = false;
    private static boolean focusFlag = false;
    private static final Shizuku.UserServiceArgs args = new Shizuku.UserServiceArgs(
            new ComponentName(CommonConstant.APP_PACKAGE_NAME, ShizukuKeyService.class.getName())
    )
            .daemon(false)
            .processNameSuffix("key_filter")
            .version(3);
    private static final ServiceConnection mConnection = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder service) {
            // 拿到 Shizuku 进程传回来的 Binder 代理
            mKeyService = IShizukuKeyService.Stub.asInterface(service);
            try {
                // 监听 Shizuku 进程发来的 ESC 事件回调
                mKeyService.setCallback(new IEscCallback.Stub() {
                    private long lastClickTime = 0;
                    private static final long DEBOUNCE_DELAY = 400; // 400ms 防抖

                    @Override
                    public void onEscPressed(String key_type) {
                        // 2. 切换到主线程执行 UI 和按键逻辑
                        new Handler(Looper.getMainLooper()).post(() -> {
                            // The shortcut editor owns the next key while it is open.
                            if (ShortcutKeyCapture.dispatch(key_type)) {
                                return;
                            }
                            long currentTime = System.currentTimeMillis();
                            // Alt-Tab repeats Tab on purpose; only debounce the rest.
                            if (!key_type.endsWith("KEY_TAB")
                                    && currentTime - lastClickTime < DEBOUNCE_DELAY) {
                                Log.w(TAG, "忽略重复的按键触发信号");
                                return;
                            }
                            lastClickTime = currentTime;

                            MainActivity that = defaultDisplayInstance.get();
                            if (that == null || that.activityDestroyed) {
                                return;
                            }
                            KeyShortcutStore store = new KeyShortcutStore(
                                    that.getApplicationContext());
                            KeyShortcutAction action = store.findAction(key_type);
                            if (action == null) {
                                return;
                            }
                            if (action == KeyShortcutAction.TOGGLE_SHORTCUTS) {
                                boolean enabled = !store.areShortcutsEnabled();
                                store.setShortcutsEnabled(enabled);
                                OneStepToast.makeText(that,
                                        enabled ? "快捷键已启用" : "快捷键已禁用",
                                        Toast.LENGTH_SHORT).show();
                                return;
                            }
                            if (!store.areShortcutsEnabled()) {
                                return;
                            }
                            that.lastShortcutKeySpec = key_type;
                            that.performKeyShortcut(action);
                        });
                    }

                    @Override
                    public void onKeyReleased(String key_type) {
                        new Handler(Looper.getMainLooper()).post(() -> {
                            MainActivity that = defaultDisplayInstance.get();
                            if (that != null && !that.activityDestroyed) {
                                that.onShortcutKeyReleased(key_type);
                            }
                        });
                    }
                });
            } catch (Exception e) {
                Log.e(TAG, "onServiceConnected e: "+e.getMessage());
                e.printStackTrace();
            }
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            mKeyService = null;
            Shizuku.unbindUserService(args, mConnection, true);
        }
    };

    public static void changeFocusFlag(boolean focusFlag){
        MainActivity.focusFlag = focusFlag;
    }

    /** Runs the OneStep ability bound to a shortcut key. */
    private void performKeyShortcut(KeyShortcutAction action) {
        if (action == null || activityDestroyed) {
            return;
        }
        Log.i(TAG, "快捷键触发: " + action.name());
        switch (action) {
            case TOGGLE_ONE_STEP:
                if (multiWindowMode) {
                    exitOneStepMode();
                } else {
                    enterOneStepMode(true);
                }
                break;
            case NOTIFICATIONS:
                toggleNotificationPanel();
                break;
            case TASK_MANAGER:
                toggleTaskManager();
                break;
            case KILL_APP:
                killFloatingBallTarget();
                break;
            case BACKGROUND_APP:
                backgroundFloatingBallTarget();
                break;
            case SCREEN_OCR:
                toggleScreenOcr();
                break;
            case SCREENSHOT:
                toggleScreenshot();
                break;
            case SCREEN_RECORD:
                toggleScreenRecordingShortcut();
                break;
            case BACK:
                sendBackShortcut();
                break;
            case MUTE:
                toggleMuteShortcut();
                break;
            case SCREEN_POWER:
                togglePhoneScreenPower();
                break;
            case BIND_DEVICE:
                togglePeripheralBinding();
                break;
            case WINDOW_MAIN_SLOT:
                openMainSlotAsFloating();
                break;
            case TOGGLE_NOTE:
                toggleNoteWindow();
                break;
            case SCREEN_TRANSLATE:
                triggerScreenTranslate();
                break;
            case TOGGLE_WINDOW_LAUNCH:
                toggleWindowLaunch();
                break;
            case WINDOW_SWITCHER:
                onWindowSwitcherShortcut();
                break;
            case LAYOUT_HOME:
                toggleEfficientLayoutHome();
                break;
            case LAYOUT_EDITOR:
                openEfficientLayoutEditor();
                break;
        }
    }

    /** Binds the input device to the OneStep display, or releases it back to the phone. */
    private void togglePeripheralBinding() {
        int displayId;
        if (focusFlag) {
            Integer hdmiDisplayId = ExtDisplayUtil.getHdmiDisplayId(getApplicationContext());
            displayId = hdmiDisplayId != null ? hdmiDisplayId : 0;
        } else {
            if (activeMainSlot < 0 || activeMainSlot >= MAX_WINDOWS
                    || !(embeddedHosts[activeMainSlot] instanceof RootVirtualDisplayHost)) {
                Log.w(TAG, "无法切换外设绑定：当前主 slot 不可用");
                return;
            }
            displayId = ((RootVirtualDisplayHost) embeddedHosts[activeMainSlot]).getDisplayId();
        }
        Log.i(TAG, "切换外设绑定: display=" + displayId + ", focusFlag=" + focusFlag);
        DeviceUtil.bindDeviceToVirtualDisplay(SysServiceObjUtil.getInputManager(), 0, displayId);
        DeviceUtil.noteExpectedKeyboardDisplay(displayId);
        if (focusFlag) {
            // Turning the manual binding off: mice follow the current OneStep screen.
            DeviceUtil.noteExpectedMouseDisplay(getActivityDisplayId());
        } else {
            DeviceUtil.noteExpectedMouseDisplay(displayId);
        }
        focusFlag = !focusFlag;
    }

    /** Notification shortcut: a second press closes the panel. */
    private void toggleNotificationPanel() {
        if (floatingBallController == null || !floatingBallEnabled) {
            OneStepToast.makeText(this, "悬浮球已关闭，无法打开通知面板",
                    Toast.LENGTH_SHORT).show();
            return;
        }
        if (floatingBallController.isNotificationPanelShown()) {
            floatingBallController.hideNotificationPanel();
        } else {
            floatingBallController.showNotificationPanel();
        }
    }

    /** Task-manager shortcut: a second press dismisses the dialog. */
    private void toggleTaskManager() {
        if (taskManagerDialog != null && taskManagerDialog.isShowing()) {
            taskManagerDialog.dismiss();
            return;
        }
        showTaskManager();
    }

    /** Screenshot shortcut: a second press closes the open editor. */
    private void toggleScreenshot() {
        if (ScreenshotEditorActivity.dismissCurrent() || screenshotCaptureInFlight) {
            return;
        }
        startScreenshotCapture();
    }

    /**
     * 识屏 shortcut: the system OCR page has no in-app state, so a second press inside
     * the toggle window sends Back to the display the page was opened on.
     */
    private void toggleScreenOcr() {
        long now = SystemClock.uptimeMillis();
        if (screenOcrActivatedAtUptime > 0
                && now - screenOcrActivatedAtUptime <= SCREEN_OCR_TOGGLE_WINDOW_MS) {
            screenOcrActivatedAtUptime = 0;
            injectBackToDisplay(getActivityDisplayId());
            return;
        }
        screenOcrActivatedAtUptime = now;
        triggerScreenOcr();
    }

    private void injectBackToDisplay(int displayId) {
        final String command = "input -d " + displayId + " keyevent 4";
        final IShizukuCommonService service = ShizukuServiceUtil.getShizukuCommonService();
        try {
            mediaRootExecutor.execute(() -> {
                if (service != null) {
                    try {
                        if (service.runShellCommand(command, 5)) {
                            return;
                        }
                    } catch (RemoteException e) {
                        Log.w(TAG, "Shizuku 返回键注入失败", e);
                    }
                }
                runMainPrivilegedCommand(command,
                        "shortcut back display " + displayId, false);
            });
        } catch (RuntimeException e) {
            Log.w(TAG, "Queue shortcut back failed", e);
        }
    }

    /**
     * Back shortcut: dispatches Back to the main slot unconditionally. Unlike the
     * floating-ball gesture there is no "already on the last page" guard, so the app
     * can exit its last activity and the normal slot recovery takes over.
     */
    private void sendBackShortcut() {
        if (floatingBallController != null
                && floatingBallController.isNotificationPanelShown()) {
            floatingBallController.hideNotificationPanel();
            return;
        }
        if (sendBackToActiveMainHost()) {
            return;
        }
        injectBackToDisplay(getActivityDisplayId());
    }

    /** Mute shortcut: toggles the media stream mute state. */
    private void toggleMuteShortcut() {
        AudioManager audioManager = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        if (audioManager == null) {
            return;
        }
        boolean muted = audioManager.isStreamMute(AudioManager.STREAM_MUSIC);
        audioManager.adjustStreamVolume(AudioManager.STREAM_MUSIC,
                muted ? AudioManager.ADJUST_UNMUTE : AudioManager.ADJUST_MUTE, 0);
        OneStepToast.makeText(this, muted ? "已取消静音" : "已静音",
                Toast.LENGTH_SHORT).show();
    }

    /** Screen shortcut: powers the built-in phone display while HDMI stays lit. */
    private void togglePhoneScreenPower() {
        final IShizukuCommonService service = ShizukuServiceUtil.getShizukuCommonService();
        if (service == null) {
            OneStepToast.makeText(this, "Shizuku 服务未连接", Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            mediaRootExecutor.execute(() -> {
                try {
                    boolean on = service.isPhoneDisplayPowerOn();
                    boolean ok = service.setPhoneDisplayPower(!on);
                    if (!ok) {
                        mainHandler.post(() -> {
                            if (!activityDestroyed) {
                                OneStepToast.makeText(this, "切换手机屏幕电源失败",
                                        Toast.LENGTH_SHORT).show();
                            }
                        });
                    }
                } catch (RemoteException e) {
                    Log.e(TAG, "切换手机屏幕电源失败", e);
                }
            });
        } catch (RuntimeException e) {
            Log.w(TAG, "Queue screen power toggle failed", e);
        }
    }

    private final BroadcastReceiver hostedOrientationRequestReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent == null
                    || !HostedOrientationRequest.ACTION.equals(intent.getAction())) {
                return;
            }
            int displayId = intent.getIntExtra(
                    HostedOrientationRequest.EXTRA_DISPLAY_ID, -1);
            int requestedOrientation = intent.getIntExtra(
                    HostedOrientationRequest.EXTRA_REQUESTED_ORIENTATION,
                    ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
            handleHostedFloatingOrientationRequest(displayId, requestedOrientation);
        }
    };

    private final BroadcastReceiver imeModeHintReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent == null || !BaiduImeHook.ACTION_MODE_HINT.equals(intent.getAction())) {
                return;
            }
            String mode = intent.getStringExtra(BaiduImeHook.EXTRA_MODE);
            if (mode == null || mode.isEmpty()) {
                return;
            }
            OneStepToast.makeText(MainActivity.this, "输入法：" + mode,
                    Toast.LENGTH_SHORT).show();
        }
    };
    private boolean imeModeHintReceiverRegistered;

    private final BroadcastReceiver launcherIconChangeReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            String action = intent == null ? "theme broadcast" : intent.getAction();
            if (Intent.ACTION_CONFIGURATION_CHANGED.equals(action)) {
                if (recordLauncherIconConfiguration()) {
                    requestLauncherAppLoad(action, LAUNCHER_APP_LOAD_RELOAD);
                }
                return;
            }
            requestLauncherAppLoad(action, LAUNCHER_APP_LOAD_THEME_REFRESH);
        }
    };
    private final LauncherApps.Callback launcherAppsCallback = new LauncherApps.Callback() {
        @Override
        public void onPackageAdded(String packageName, UserHandle user) {
            requestLauncherAppLoad("package added: " + packageName,
                    LAUNCHER_APP_LOAD_RELOAD);
        }

        @Override
        public void onPackageChanged(String packageName, UserHandle user) {
            requestLauncherAppLoad("package changed: " + packageName,
                    LAUNCHER_APP_LOAD_RELOAD);
        }

        @Override
        public void onPackageRemoved(String packageName, UserHandle user) {
            requestLauncherAppLoad("package removed: " + packageName,
                    LAUNCHER_APP_LOAD_RELOAD);
        }

        @Override
        public void onPackagesAvailable(
                String[] packageNames, UserHandle user, boolean replacing) {
            requestLauncherAppLoad("packages available", LAUNCHER_APP_LOAD_RELOAD);
        }

        @Override
        public void onPackagesUnavailable(
                String[] packageNames, UserHandle user, boolean replacing) {
            requestLauncherAppLoad("packages unavailable", LAUNCHER_APP_LOAD_RELOAD);
        }
    };
    private final Runnable refreshAllEmbeddedSlotLayoutsRunnable =
            this::runScheduledEmbeddedSlotRefresh;
    private boolean forceEmbeddedLayoutRefresh;
    private ViewTreeObserver embeddedLayoutRefreshObserver;
    private ViewTreeObserver.OnPreDrawListener embeddedLayoutRefreshPreDrawListener;
    private final Runnable syncSideInputProtectionRunnable =
            this::syncSideInputProtection;
    private final Runnable cornerTriggerPreviewHideRunnable = this::hideCornerTriggerPreview;
    private final Runnable drainCrossAppRoutesRunnable = this::drainCrossAppRoutes;
    private final OneStepWindowView.Callbacks windowViewCallbacks =
            new OneStepWindowView.Callbacks() {
                @Override
                public View createDesktopHome() {
                    return oneStepDesktopSelected
                            ? MainActivity.this.createDesktopHome() : null;
                }

                @Override
                public void configureDesktopHomeViewport(OneStepWindowView windowView) {
                    MainActivity.this.configureDesktopHomeViewport(windowView);
                }

                @Override
                public void drawSharedBackground(Canvas canvas, View target) {
                    if (oneStepBackgroundView != null) {
                        oneStepBackgroundView.drawSharedBackground(canvas, target);
                    }
                }

                @Override
                public boolean isVerticalWindowLayout() {
                    return verticalWindowLayout;
                }

                @Override
                public int getSideDismissDirection() {
                    return MainActivity.this.getSideDismissDirection();
                }

                @Override
                public int getSideDismissDistancePx() {
                    return dp(SIDE_DISMISS_DISTANCE_DP);
                }

                @Override
                public boolean canDismissSlot(int slot) {
                    return slot >= 0 && slot < MAX_WINDOWS
                            && (windowApps[slot] != null || isInternalSettingsSlot(slot)
                            || isDesktopHomeSlot(slot));
                }

                @Override
                public boolean movedPastSideDismissThreshold(float dx, float dy) {
                    return MainActivity.this.movedPastSideDismissThreshold(dx, dy);
                }

                @Override
                public boolean movedPastSideFloatingThreshold(float dx, float dy) {
                    return MainActivity.this.movedPastSideFloatingThreshold(dx, dy);
                }

                @Override
                public void dismissSideWindow(int slot) {
                    MainActivity.this.dismissSideWindow(slot);
                }

                @Override
                public void openSideWindowAsFloating(int slot) {
                    MainActivity.this.openSideWindowAsFloating(slot);
                }

                @Override
                public void settleSideWindowBack(OneStepWindowView windowView) {
                    MainActivity.this.settleSideWindowBack(windowView);
                }

                @Override
                public boolean shouldRetainEmbeddedSurface(int slot) {
                    return slot >= 0 && slot < MAX_WINDOWS
                            && windowApps[slot] != null
                            && embeddedHosts[slot] instanceof RootVirtualDisplayHost;
                }
            };
    private final RootVirtualDisplayHost.Callbacks rootVirtualDisplayCallbacks =
            new RootVirtualDisplayHost.Callbacks() {
                @Override public LauncherApp[] windowApps() { return windowApps; }
                @Override public OneStepWindowView[] windowViews() { return windowViews; }
                @Override public boolean[] embeddedSlotClosing() { return embeddedSlotClosing; }
                @Override public Handler mainHandler() { return mainHandler; }
                @Override public ExecutorService displayImePolicyExecutor() {
                    return displayImePolicyExecutor;
                }
                @Override public ExecutorService sensorPolicyExecutor() {
                    return sensorPolicyExecutor;
                }
                @Override public PersistentRootShell persistentRootShell() {
                    return persistentRootShell;
                }
                @Override public EmbeddedStartEpochStore embeddedStartEpochStore() {
                    return embeddedStartEpochStore;
                }
                @Override public Object rootInputBridgeStartLock() {
                    return rootInputBridgeStartLock;
                }
                @Override public int embeddedStartEpoch() { return embeddedStartEpoch; }
                @Override public boolean shouldRunEmbeddedStart(int startEpoch) {
                    return MainActivity.this.shouldRunEmbeddedStart(startEpoch);
                }
                @Override public boolean isMainDisplaySlot(int slot) {
                    return MainActivity.this.isMainDisplaySlot(slot);
                }
                @Override public boolean isMainPaneSlot(int slot) {
                    return MainActivity.this.isMainPaneSlot(slot);
                }
                @Override public boolean isDualMainLayout() { return dualMainLayout; }
                @Override public boolean isLargeScreenDevice() {
                    return WindowLayoutModePolicy.isLargeScreen(
                            getResources().getConfiguration().smallestScreenWidthDp);
                }
                @Override public boolean activateMainSlot(int slot) {
                    return MainActivity.this.activateMainPane(slot, false);
                }
                @Override public boolean isActivityDestroyed() { return activityDestroyed; }
                @Override public boolean isWindowFrameAnimationRunning() {
                    return isWindowAnimationRunning();
                }
                @Override public boolean isMultiWindowMode() { return multiWindowMode; }
                @Override public boolean isWindowSlotEnabled(int slot) {
                    return MainActivity.this.isWindowSlotEnabled(slot);
                }
                @Override public boolean suppressEmbeddedStarts() {
                    return suppressEmbeddedStarts;
                }
                @Override public View workspace() { return workspace; }
                @Override public int mainSlotSwitchPendingSlot() {
                    return mainSlotSwitchPendingSlot;
                }
                @Override public int activeMainSlot() { return activeMainSlot; }
                @Override public boolean claimStaleSensorUidOverrideRecovery() {
                    if (staleSensorUidOverridesRecoveryAttempted) {
                        return false;
                    }
                    staleSensorUidOverridesRecoveryAttempted = true;
                    return true;
                }
                @Override public int latestPhysicalLandscapeRotation() {
                    return getLatestPhysicalLandscapeRotation();
                }
                @Override public boolean hasGrantedSystemEmbeddingPermission() {
                    return MainActivity.this.hasGrantedSystemEmbeddingPermission();
                }
                @Override public boolean isSystemAppInstall() {
                    return MainActivity.this.isSystemAppInstall();
                }
                @Override public void showEmbeddingHint(String reason) {
                    showEmbeddingHintIfNeeded(reason);
                }
                @Override public void showRootAuthorizationHint() {
                    showRootAuthorizationHintIfNeeded();
                }
                @Override public void swapWithMain(int slot) {
                    MainActivity.this.swapWithMain(slot);
                }
                @Override public int dp(float value) { return MainActivity.this.dp(value); }
                @Override public int configuredDisplayDensityDpi() {
                    // "设置dpi" is the HDMI/extended-screen layout density: use it as the
                    // reference only while OneStep itself runs on that display.
                    Integer hdmiDisplayId =
                            ExtDisplayUtil.getHdmiDisplayId(getApplicationContext());
                    if (hdmiDisplayId != null && hdmiDensity > 0
                            && getWindowManager().getDefaultDisplay().getDisplayId()
                            == hdmiDisplayId) {
                        return hdmiDensity;
                    }
                    return getResources().getDisplayMetrics().densityDpi;
                }
                @Override public Set<String> recordedSensorUidOverrides() {
                    return getRecordedSensorUidOverrides();
                }
                @Override public void recordSensorUidOverride(String packageName) {
                    MainActivity.this.recordSensorUidOverride(packageName);
                }
                @Override public void clearSensorUidOverrideRecord(String packageName) {
                    MainActivity.this.clearSensorUidOverrideRecord(packageName);
                }
                @Override public long rootInputBridgeLastStartUptime() {
                    return rootInputBridgeLastStartUptime;
                }
                @Override public void setRootInputBridgeLastStartUptime(long uptime) {
                    rootInputBridgeLastStartUptime = uptime;
                }
                @Override public boolean claimTrustedDisplayRoleSetup() {
                    if (trustedDisplayRoleSetupAttempted) {
                        return false;
                    }
                    trustedDisplayRoleSetupAttempted = true;
                    return true;
                }
                @Override public Rect[] calculateWindowRects() {
                    return MainActivity.this.calculateWindowRects();
                }
                @Override public Intent consumeRoutedLaunchIntent(
                        int slot, String packageName) {
                    return MainActivity.this.consumeRoutedLaunchIntent(slot, packageName);
                }
                @Override public boolean onCrossAppLaunch(
                        int sourceDisplayId, String sourcePackage,
                        Intent intent, String targetPackage,
                        String sharedImageMimeType,
                        ParcelFileDescriptor sharedImageDescriptor) {
                    return MainActivity.this.onCrossAppLaunch(
                            sourceDisplayId, sourcePackage, intent, targetPackage,
                            sharedImageMimeType, sharedImageDescriptor);
                }
                @Override public void onSystemTaskEvent(
                        int event, int displayId, int taskId, String packageName,
                        String componentName) {
                    MainActivity.this.onSystemTaskEvent(
                            event, displayId, taskId, packageName, componentName);
                }
                @Override public boolean onImageDragTouch(
                        int sourceSlot, MotionEvent event) {
                    return imageDragSessionController != null
                            && imageDragSessionController.onTouch(sourceSlot, event);
                }
                @Override public void onHostedAppExitedAfterBack(
                        int slot, LauncherApp app, Runnable afterDesktopTakeover) {
                    MainActivity.this.onHostedAppExitedAfterBack(
                            slot, app, afterDesktopTakeover);
                }
                @Override public void onHostedTaskAdopted(int slot, LauncherApp app,
                                                          int taskId, boolean success) {
                    MainActivity.this.onHostedTaskAdopted(slot, app, taskId, success);
                }
                @Override public boolean isLayoutHostSlot(int slot) {
                    return false;
                }
            };
    private OneStepSettingsStore settingsStore;
    private EmbeddedStartEpochStore embeddedStartEpochStore;
    private FrameLayout workspace;
    private View screenContainerBackground;
    private FrameLayout rootContainer;
    private final VirtualWindowController[] floatingWindowControllers =
            new VirtualWindowController[FLOATING_SLOT_COUNT];

    // ---------------------------------------------------- 高效布局 (efficient layout)
    private EfficientLayoutController efficientLayoutController;
    private EfficientLayoutStore efficientLayoutStore;
    private SlotLayoutStore slotLayoutStore;
    private final Map<Integer, LayoutSlotSession> layoutSessions = new HashMap<>();
    private long floatingWindowsAllowedUntilUptime;
    private final boolean[] layoutAppSlotUsed = new boolean[LAYOUT_APP_SLOT_COUNT];

    /** Pending app handoff between a slot and a floating window via task adoption. */
    private static final class PendingTaskAdoption {
        final String instanceKey;
        final int targetSlot;
        final Runnable onSuccess;
        final Runnable onFailure;

        PendingTaskAdoption(String instanceKey, int targetSlot,
                            Runnable onSuccess, Runnable onFailure) {
            this.instanceKey = instanceKey == null ? "" : instanceKey;
            this.targetSlot = targetSlot;
            this.onSuccess = onSuccess;
            this.onFailure = onFailure;
        }
    }

    private PendingTaskAdoption pendingTaskAdoption;

    /** One 高效布局 opened as a whole region inside a slot. */
    private static final class LayoutSlotSession {
        String layoutId;
        EfficientLayout layout;
        EmbeddedLayoutHost host;
        LauncherApp syntheticApp;
        String focusedInstanceKey = "";
    }
    /** How many floating windows are currently on screen (0 means side input is needed). */
    private int visibleFloatingWindows;
    /** Floating-window slot the user last interacted with; Back-key target. */
    private int focusedFloatingSlot = -1;
    /** Floating-window slot currently stacked above the other floating windows. */
    private int topFloatingSlot = -1;
    /** Floating-window slot whose hosted app is currently rotated to landscape. */
    private int hostedFloatingFullscreenSlot = -1;
    /** Content rotation to restore for portrait slot displays rotated by app request. */
    private final Map<Integer, Integer> hostedSlotContentRotationRestore = new HashMap<>();
    private boolean hostedOrientationReceiverRegistered;
    /** True while floating windows are detached for the ColorOS screen-OCR page. */
    private boolean floatingWindowsLoweredForOcr;
    /** True between requesting OCR and its page closing, before windows are lowered. */
    private boolean screenOcrTriggerPending;
    /** Alt-Tab style page listing the running floating windows. */
    private FloatingWindowSwitcherView windowSwitcherView;
    private boolean windowSwitcherShown;
    private String windowSwitcherHoldKey;
    private int windowSwitcherSelection;
    private int windowSwitcherGeneration;
    private final List<VirtualWindowController> windowSwitcherWindows = new ArrayList<>();
    /** Edge stack that shows one icon for every minimised floating window. */
    private MinimizedWindowDock minimizedWindowDock;
    /** Controllers backing the dock icons, in the same order as the icons. */
    private final List<VirtualWindowController> minimizedWindowDockControllers =
            new ArrayList<>();
    /** Floating-window packages, most recently used first (Alt-Tab order). */
    private final List<String> floatingWindowMru = new ArrayList<>();
    private Runnable windowSwitcherTimeout;
    /** Key spec that triggered the running shortcut (e.g. LALT+KEY_TAB). */
    private String lastShortcutKeySpec = "";
    private FrameLayout topChromeContainer;
    private LinearLayout topChromeContent;
    private FrameLayout topAppStripRoot;
    private LinearLayout topNavLeftControls;
    private LinearLayout topNavRightControls;
    private TextClock topNavClockView;
    private BatteryIndicatorView topNavBatteryView;
    private TextView topNavTitleView;
    private View screenRecordingFloatingView;
    private TextView screenRecordingFloatingTimeView;
    private final Runnable screenRecordingOverlayTicker = new Runnable() {
        @Override public void run() {
            if (screenRecordingController == null
                    || !screenRecordingController.isRecording()) {
                updateScreenRecordingOverlayVisibility();
                return;
            }
            updateScreenRecordingOverlayTime();
            mainHandler.postDelayed(this, 500L);
        }
    };
    private ImageView topNavSettingsControl;
    private ImageView topNavPerformanceControl;
    private ImageView topNavBluetoothControl;
    private ImageView topNavWifiControl;
    private ImageView topNavAudioOutputControl;
    private ImageView topNavCloseControl;
    private ImageView topNavExpandLeftControl;
    private ImageView topNavExpandRightControl;
    private LauncherApp quickSettingsApp;
    private boolean quickSettingsActive;
    private ImageView mainPaneSwapControl;
    private WindowManager mainPaneSwapWindowManager;
    private WindowManager.LayoutParams mainPaneSwapWindowLayoutParams;
    private boolean mainPaneSwapWindowAttached;
    private BlurredBackgroundView oneStepBackgroundView;
    private HorizontalScrollView topAppStripScrollView;
    private LinearLayout topAppStripRow;
    private int topAppStripOrderAnimationGeneration;
    private HorizontalScrollView imageDragShareTargetScrollView;
    private View[] imageDragShareTargetViews = new View[0];
    private boolean[] imageDragShareTargetEnabled = new boolean[0];
    private List<ImageDragShareEntry> imageDragShareEntries = Collections.emptyList();
    private final Rect imageDragShareHitRect = new Rect();
    private boolean imageDragShareTargetsVisible;
    private int imageDragShareAnimationGeneration;
    private View statusGestureShield;
    private View leftCornerTrigger;
    private View rightCornerTrigger;
    private boolean cornerTriggerTracking;
    private boolean cornerTriggerFromLeft;
    private boolean cornerTriggerConsumed;
    private boolean cornerTriggerExit;
    private float cornerTriggerDownX;
    private float cornerTriggerDownY;
    private final int[] cornerTriggerLocationOnScreen = new int[2];
    private FrameLayout cornerTriggerPreviewLayer;
    private View leftCornerTriggerPreview;
    private View rightCornerTriggerPreview;
    // Edge-swipe-back (native-like) on the main pane, in and outside OneStep mode.
    // Base band, measured inward/outward from the main pane's left/right border,
    // within which a touch-down starts an edge-swipe-back. Like the corner gesture
    // it is scaled live by the "corner trigger sensitivity" setting (see
    // getEdgeBackTriggerWidthPx): higher sensitivity widens the band so the swipe
    // need not start at the very edge; this value is what 100% sensitivity gives.
    private static final int EDGE_BACK_TRIGGER_WIDTH_DEFAULT_DP = 30;
    private static final int EDGE_BACK_MIN_TRIGGER_DP = 24;
    private static final int EDGE_BACK_MAX_DISTANCE_DP = 120;
    private static final float EDGE_BACK_COMMIT_RATIO = 0.25f;
    // Dragging into the last quarter of the bar (red tip) kills the hosted app
    // instead of sending back when released.
    private static final float EDGE_BACK_KILL_RATIO = 0.75f;
    // A short but fast inward flick commits even below the distance threshold.
    private static final int EDGE_BACK_FLING_VELOCITY_DP = 700;
    private static final float EDGE_BACK_BAND_START_RATIO = 0.32f;
    private static final float EDGE_BACK_BAND_END_RATIO = 0.95f;
    private EdgeBackIndicatorView edgeBackIndicator;
    private boolean edgeBackTracking;
    private boolean edgeBackActive;
    private boolean edgeBackFromLeft;
    private float edgeBackDownX;
    private float edgeBackDownY;
    private float edgeBackLastMoveX;
    private long edgeBackLastMoveUptime;
    private boolean edgeBackCommitHaptic;
    private boolean edgeBackKillHaptic;
    private final int[] edgeBackRootLocation = new int[2];
    public volatile int activeMainSlot;
    private int firstMainSlot;
    private int secondMainSlot = -1;
    private boolean dualMainLayout;
    private boolean mainPanesSwapped;
    // One-shot: the next main-slot promotion keeps the side strip on its current
    // screen edge; consumed (and always cleared) by completeMainSlotSwitch.
    private boolean mainSlotSwitchKeepSideEdge;
    // A red-zone kill can re-promote the main slot through whichever async path
    // wins first (built-in desktop takeover, our own side promote, cascades). Until
    // this uptime deadline, no promotion is allowed to move the side strip to the
    // opposite screen edge. Sized to cover the dismiss animation + takeover.
    private static final long KILL_KEEP_EDGE_WINDOW_MS = 1200L;
    /** Lets the ColorOS sidebar snapshot the screen (with floating windows) before hiding. */
    private static final long OCR_PAGE_HIDE_DELAY_MS = 700L;
    private long edgeKillKeepEdgeUntilUptime;
    private HostedDisplayRotationController hostedDisplayRotationController;
    private boolean mainOnLeft = true;
    private boolean multiWindowMode;
    private boolean exitOneStepPending;
    private boolean activityDestroyed;
    private boolean activityResumed;
    private boolean activityLifecycleResumed;
    private boolean nonDefaultDisplayHomeRelay;
    private boolean directBootHome;
    private boolean directBootUnlockReceiverRegistered;
    private boolean directBootInitializationRequested;
    private boolean fullHomeInitialized;
    private int lastHostDisplayWidth;
    private int lastHostDisplayHeight;
    private FrameLayout directBootRootContainer;
    private RootVirtualDisplayHost directBootBridgePrewarmHost;
    private LauncherApp directBootPrewarmDesktopApp;
    private boolean embeddedResourcesReleased;
    private WindowAnimationController windowAnimationController;
    private boolean windowSwitchAnimationCritical;
    private int deferredWindowSwitchUiWork;
    private boolean staleSensorUidOverridesRecoveryAttempted;
    private boolean kernelSuAuthorizationReturnPending;
    private boolean kernelSuAuthorizationRecoveryInFlight;
    private int mainSlotSwitchGeneration;
    private int mainSlotSwitchPendingSlot = -1;
    private int mainSlotSwitchPendingOldSlot = -1;
    private int mainContentReplacementGeneration;
    private int mainContentReplacementPendingSlot = -1;
    private int desktopTakeoverGeneration;
    private int pendingMainAppStartSlot = -1;
    private LauncherApp pendingMainAppStart;
    private int pendingInternalSettingsSlot = -1;
    private int internalSettingsPreviousMainSlot = -1;
    private int pendingDesktopHomeSlot = -1;
    private boolean desktopHomeRequestPending;
    private long rootInputBridgeLastStartUptime;
    private boolean trustedDisplayRoleSetupAttempted;
    private volatile boolean suppressEmbeddedStarts;
    private volatile int embeddedStartEpoch;
    private int desktopGridRows = DESKTOP_PAGE_ROWS;
    private int desktopGridColumns = DESKTOP_PAGE_COLUMNS;
    private int topAppIconScalePct = TOP_APP_ICON_SCALE_DEFAULT;
    private int topAppStripSpacingScalePct = TOP_APP_STRIP_SPACING_SCALE_DEFAULT;
    private int topAppStripVerticalPaddingScalePct =
            TOP_APP_STRIP_VERTICAL_PADDING_SCALE_DEFAULT;
    private boolean topComponentsVisible = true;
    private boolean topAppListVisible = true;
    private boolean topNavShowSeconds;
    private boolean statusBarSpacingEnabled;
    private boolean verticalWindowLayout;
    private int sideWindowCount = DEFAULT_SIDE_WINDOWS;
    private int floatingWindowCount = OneStepSettings.DEFAULT_FLOATING_WINDOWS;
    /** When on, every app the user launches opens as a Windows-style floating window. */
    private volatile boolean windowLaunchEnabled;
    private int topNavVerticalMarginScalePct = TOP_NAV_VERTICAL_MARGIN_SCALE_DEFAULT;
    private int oneStepTriggerAreaScalePct = ONE_STEP_TRIGGER_AREA_SCALE_DEFAULT;
    private int cornerTriggerSensitivityPct = CORNER_TRIGGER_SENSITIVITY_DEFAULT;
    private boolean logRecordingEnabled;
    private int hdmiDensity = HDMI_DENSITY_DEFAULT;
    private SystemUiController systemUiController;
    private SessionLogRecorder sessionLogRecorder;
    private SettingsPanelController settingsPanelController;
    private PerformanceMonitorController performanceMonitorController;
    private TopPanelController topPanelController;
    private SideWindowInputShieldController sideInputShieldController;
    private ImageDragSessionController imageDragSessionController;
    private android.window.OnBackInvokedCallback systemBackCallback;
    private boolean pipMonitoringActive;
    private boolean pipQueryInFlight;
    private boolean pipDockInFlight;
    private boolean pipActive;
    private boolean pipDockApplied;
    private int pipTaskId = -1;
    private int pipMonitorGeneration;
    private boolean runningTaskMonitoringActive;
    private boolean runningTaskQueryInFlight;
    private boolean runningTaskRefreshPending;
    private boolean runningTaskQueryFailureLogged;
    private int runningTaskMonitorGeneration;
    private boolean defaultHomeRestorePending;
    private int hostedDisplayFocusGeneration;
    private boolean blockedDefaultRecentsRestorePending;
    private boolean systemRecentsComponentResolved;
    private ComponentName systemRecentsComponent;
    private final Rect pipRestoreBounds = new Rect();
    private final Runnable flushDeferredWindowSwitchWorkRunnable =
            this::flushDeferredWindowSwitchWork;
    private final Runnable showDesktopHomeRunnable = this::showDesktopHomeInMain;
    private final Runnable restoreOneStepHomeRunnable = this::restoreOneStepHomeNow;
    private final Runnable clearBlockedDefaultRecentsRestoreRunnable =
            () -> blockedDefaultRecentsRestorePending = false;
    private int lastActivityDisplayId = -1;
    private boolean hostDisplayRestartPending;
    private final Runnable pipMonitorRunnable = this::queryPipStateAsync;
    private final Runnable pipDockBoundsUpdateRunnable = this::requestPipDockFromSlot;
    private final Runnable runningTaskMonitorRunnable = this::queryRunningTaskStatusesAsync;
    private final BroadcastReceiver directBootUnlockReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (Intent.ACTION_USER_UNLOCKED.equals(intent == null ? null : intent.getAction())) {
                initializeFullHomeAfterDirectBootUnlock();
            }
        }
    };
    private final ImageDragBridgeRegistry.Listener imageDragBridgeListener =
            new ImageDragBridgeRegistry.Listener() {
                @Override public boolean canAccept(
                        int callingUid, int sourceDisplayId, String sourcePackage) {
                    return canAcceptImageDragSource(
                            callingUid, sourceDisplayId, sourcePackage);
                }

                @Override public boolean onImageReady(
                        int sourceDisplayId, String sourcePackage,
                        String mimeType, Uri sourceUri, File imageFile) {
                    return beginImageDragFileBlocking(
                            sourceDisplayId, sourcePackage, imageFile, mimeType, sourceUri);
                }
            };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        Log.d(TAG + "_LIFECYCLE", "onCreate");
        if (isSystemAppInstall()) {
            setTheme(R.style.Theme_OneStep40_TransparentNavigation);
        }
        super.onCreate(savedInstanceState);
        if (!isCurrentUserUnlocked()) {
            directBootHome = true;
            showDirectBootHome();
            registerDirectBootUnlockReceiver();
            Log.i(TAG, "Showing Direct Boot HOME until user unlock");
            return;
        }
        mediaRootExecutor.execute(() -> {
            ShizukuServiceUtil.waitServiceInitOver();
            Integer hdmiDisplayId = ExtDisplayUtil.getHdmiDisplayId(getApplicationContext());
            if (hdmiDisplayId != null){
                hdmiDensity = new OneStepSettingsStore(getApplicationContext()).loadHdmiDensity();
                persistentRootShell.run("wm density " + hdmiDensity + " -d " + hdmiDisplayId);
            }
            ensureFloatingBallOverlayAppOp();

            MainActivity.this.mainHandler.post(() -> {
                requestWindowFeature(Window.FEATURE_NO_TITLE);
                initializeFullHome();
                sendBuiltInDesktopApp();
            });
        });
    }

    public static void startEscListener() {
        // 绑定注册 Shizuku UserService
        Shizuku.bindUserService(args, mConnection);
    }

    /** Builds the HOME surface while keeping the already-rendered Direct Boot surface alive. */
    private void initializeFullHome() {
        directBootHome = false;
        unregisterDirectBootUnlockReceiver();
        applyOneStepRotationPolicy(getResources().getConfiguration());
        defaultDisplayInstance = new WeakReference<>(this);
        Window hostWindow = getWindow();
        hostWindow.clearFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER);
        hostWindow.setFormat(PixelFormat.OPAQUE);
        hostWindow.setBackgroundDrawable(new ColorDrawable(Color.BLACK));
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            hostWindow.setStatusBarColor(Color.TRANSPARENT);
            hostWindow.setNavigationBarColor(
                    isSystemAppInstall() ? Color.TRANSPARENT : Color.BLACK);
        }

        loadOneStepSettings();
        if (logRecordingEnabled) {
            startSessionLogRecording();
        }
        efficientLayoutStore = new EfficientLayoutStore(this);
        slotLayoutStore = new SlotLayoutStore(this);
        settingsPanelController = createSettingsPanelController();
        performanceMonitorController = new PerformanceMonitorController(this,
                new PerformanceMonitorController.Callbacks() {
                    @Override public OneStepWindowView activeMainWindowView() {
                        return activeMainSlot >= 0 && activeMainSlot < windowViews.length
                                ? windowViews[activeMainSlot] : null;
                    }

                    @Override public ShellCommandResult runPrivilegedCommand(
                            String command, String description, boolean logOutput) {
                        return runMainPrivilegedCommand(command, description, logOutput);
                    }

                    @Override public String shellQuote(String value) {
                        return mainShellQuote(value);
                    }
                });
        screenRecordingController = new ScreenRecordingController(this, persistentRootShell,
                new ScreenRecordingController.Listener() {
                    @Override public void onRecordingStateChanged(boolean recording) {
                        updateScreenRecordingOverlayVisibility();
                    }

                    @Override public void onRecordingResult(boolean success, String message,
                                                            String path) {
                        if (!activityDestroyed && !TextUtils.isEmpty(message)) {
                            OneStepToast.makeText(MainActivity.this, message,
                                    Toast.LENGTH_LONG).show();
                        }
                        updateScreenRecordingOverlayVisibility();
                    }
                });
        topPanelController = createTopPanelController();
        windowAnimationController = createWindowAnimationController();
        initializeEmbeddedBridgeState();
        launcherAppRepository = new LauncherAppRepository(this);
        // The notification listener normally starts this process before HOME is opened, so its
        // warmed catalog can be rendered in the first frame without another icon scan.
        launcherApps = LauncherAppRepository.getCachedLauncherApps();
        recordLauncherIconConfiguration();
        reconcileTopAppListConfiguration();
        reconcileFloatingBallApps();
        loadBuiltInDesktopAppsForStartup();
        reconcileDirectBootPrewarmDesktop();
        setContentView(createDesktop());
        directBootRootContainer = null;
        finishFullHomeInitialization();
    }

    private void finishFullHomeInitialization() {
        if (activityDestroyed || fullHomeInitialized) {
            return;
        }
        Window hostWindow = getWindow();
        if (ImageDragFeatureGate.isEnabled()) {
            imageDragSessionController = createImageDragSessionController();
            ImageDragBridgeRegistry.register(imageDragBridgeListener);
            cleanupStaleImageDragFiles();
        }
        registerLauncherIconChangeReceiver();
        registerHostedOrientationRequestReceiver();
        registerImeModeHintReceiver();
        sideInputShieldController = new SideWindowInputShieldController(
                this, MAX_WINDOWS, new SideWindowInputShieldController.Callbacks() {
            @Override
            public boolean shouldShieldSlot(int slot) {
                return shouldShieldSideInput(slot);
            }

            @Override
            public OneStepWindowView windowView(int slot) {
                return slot >= 0 && slot < MAX_WINDOWS ? windowViews[slot] : null;
            }
        });
        // setContentView installs the decor and may refresh its default pixel format.
        // Keep the HOME task opaque so a system HOME transition cannot expose wallpaper.
        hostWindow.setFormat(PixelFormat.OPAQUE);
        hostWindow.getDecorView().setBackgroundColor(Color.BLACK);
        systemUiController = new SystemUiController(
                this, this::shouldHideStatusBarForOneStep,
                () -> activityDestroyed, this::isSystemAppInstall, this::handleSystemBack);
        getWindow().getDecorView().post(() -> Log.i(TAG, "Hardware acceleration: decor="
                + getWindow().getDecorView().isHardwareAccelerated()));
        applyStatusBarForCurrentMode();
        registerSystemBackCallback();
        logSystemPermissionState();
        createEmbeddedHosts();
        initializeHostedLandscapeOrientationForwarding();
        prewarmRootInputBridge();
        renderWindows();
        // Open in OneStep mode first, with the side slots on the left; fullscreen is
        // only entered by an explicit gesture.
        enterOneStepMode(true);
        mainHandler.post(this::requestDesktopHomeInMain);
        initMediaMonitoring();
        initAmapNavigationMonitoring();
        recordHostDisplaySize();
        lastActivityDisplayId = getActivityDisplayId();
        fullHomeInitialized = true;
        KeepAliveService.start(this);
        restoreNotificationListenerAfterTaskExit();
        requestLauncherAppLoad("initial HOME load", LAUNCHER_APP_LOAD_CACHED);
        // Keeps ball slots that point at icon-less app pages resolvable after a restart.
        loadUnlistedEntryAppsAsync(false);
        // App-published shortcuts are searchable in the same pickers as installed apps.
        loadShortcutEntryAppsAsync(false);
        mainHandler.postDelayed(this::releaseDirectBootBridgePrewarmHost,
                DIRECT_BOOT_BRIDGE_PREWARM_RELEASE_DELAY_MS);
        if (activityLifecycleResumed) {
            resumeFullHome();
            KeepAliveService.requestExemptionsOnce(this);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        activityLifecycleResumed = true;
        // 外接屏幕可能是虚拟屏幕，其他进程不一定能查到；把实际屏幕 id 发布出去。
        publishHostDisplayId();
        if (nonDefaultDisplayHomeRelay || directBootHome) {
            return;
        }
        if (!fullHomeInitialized) {
            return;
        }
        if (checkHostDisplayChanged()) {
            return;
        }
        if (kernelSuAuthorizationReturnPending && !kernelSuAuthorizationRecoveryInFlight) {
            recoverAfterKernelSuAuthorizationReturn();
        }
        resumeFullHome();
        KeepAliveService.start(this);
        KeepAliveService.requestExemptionsOnce(this);
        showLayoutOverlaysAfterHostedPage();
        if (floatingBallController != null) {
            rebindNotificationListenerIfEnabled();
            floatingBallController.refreshNotificationPanel();
        }
        AudioOutputController audioOutput = AudioOutputController.get(this);
        audioOutput.start();
        audioOutput.refreshPinned();
    }

    private void showAudioOutputPicker() {
        if (activityDestroyed || exitOneStepPending) {
            return;
        }
        AudioOutputDialog.show(this, AudioOutputController.get(this));
    }

    /** Applies the new KernelSU authorization without destroying the existing HOME task. */
    private void recoverAfterKernelSuAuthorizationReturn() {
        kernelSuAuthorizationReturnPending = false;
        kernelSuAuthorizationRecoveryInFlight = true;
        hookSettingsExecutor.execute(() -> {
            ShellCommandResult result = runMainPrivilegedCommand(
                    "id -u", "verify ROOT authorization after KernelSU return", false);
            boolean granted = result.isSuccess() && outputContainsLine(result.output, "0");
            mainHandler.post(() -> {
                kernelSuAuthorizationRecoveryInFlight = false;
                if (activityDestroyed) {
                    return;
                }
                if (!activityLifecycleResumed) {
                    kernelSuAuthorizationReturnPending = granted;
                    return;
                }
                if (granted) {
                    Log.i(TAG, "KernelSU authorization returned; refreshing existing HOME task");
                    applyRootAuthorizationToEmbeddedHosts();
                } else {
                    Log.i(TAG, "KernelSU authorization not available after return; keep HOME task");
                }
            });
        });
    }

    private void applyRootAuthorizationToEmbeddedHosts() {
        for (EmbeddedAppHost host : embeddedHosts) {
            if (host instanceof RootVirtualDisplayHost) {
                ((RootVirtualDisplayHost) host).onRootAuthorizationGranted();
            }
        }
        if (settingsPanelController != null) {
            settingsPanelController.onRootAuthorizationGranted();
        }
        prewarmRootInputBridge();
        scheduleHostedDisplayFocus("ROOT authorization granted");
    }

    @Override
    public boolean dispatchGenericMotionEvent(MotionEvent ev) {
        /*Log.d(TAG,
                        " x=" + ev.getX() +
                        " y=" + ev.getY());*/
        return super.dispatchGenericMotionEvent(ev);
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        Log.e(TAG + "KEY_TEST", "Activity dispatchKeyEvent: "
                + event.getAction()
                + " keyCode=" + event.getKeyCode());

        return super.dispatchKeyEvent(event);
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        if (event == null) {
            return false;
        }
        int action = event.getActionMasked();
        // Defensive recovery: a committed edge-back gesture only clears on UP/CANCEL.
        // If that event is ever lost (interrupted stream) a fresh DOWN must reset the
        // state, otherwise every later touch would be swallowed and the screen would
        // appear permanently unresponsive.
        if (action == MotionEvent.ACTION_DOWN && (edgeBackActive || edgeBackTracking)) {
            if (edgeBackActive) {
                edgeBackActive = false;
                hideEdgeBackIndicator();
            }
            edgeBackTracking = false;
        }
        if (edgeBackActive) {
            if (action == MotionEvent.ACTION_MOVE) {
                edgeBackLastMoveX = event.getRawX();
                edgeBackLastMoveUptime = event.getEventTime();
                updateEdgeBackProgress(event.getRawX(), event.getRawY());
            } else if (action == MotionEvent.ACTION_UP) {
                finishEdgeBack(event, true);
            } else if (action == MotionEvent.ACTION_CANCEL) {
                finishEdgeBack(event, false);
            }
            return true;
        }
        if (action == MotionEvent.ACTION_DOWN && floatingBallController != null
                && floatingBallController.isTouchOnBall(event.getRawX(), event.getRawY())) {
            // The floating ball owns this gesture: never start corner-trigger or
            // edge-back tracking underneath it.
            return super.dispatchTouchEvent(event);
        }
        if (action == MotionEvent.ACTION_DOWN) {
            cornerTriggerTracking = false;
            cornerTriggerConsumed = false;
            cornerTriggerExit = false;
            edgeBackTracking = false;
            Boolean fromLeft = resolveCornerTriggerSide(event.getRawX(), event.getRawY());
            if (fromLeft != null) {
                cornerTriggerTracking = true;
                cornerTriggerFromLeft = fromLeft;
                cornerTriggerExit = multiWindowMode;
                cornerTriggerDownX = event.getRawX();
                cornerTriggerDownY = event.getRawY();
            } else {
                Boolean edgeSide = resolveEdgeBackSide(event.getRawX(), event.getRawY());
                if (edgeSide != null) {
                    edgeBackTracking = true;
                    edgeBackFromLeft = edgeSide;
                    edgeBackDownX = event.getRawX();
                    edgeBackDownY = event.getRawY();
                } else if (multiWindowMode || nearMainPaneEdge(event.getRawX())) {
                    Log.d(TAG, "edgeBack: down not matched raw=("
                            + event.getRawX() + "," + event.getRawY() + ")");
                }
            }
        } else if (cornerTriggerConsumed) {
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                cornerTriggerConsumed = false;
            }
            return true;
        } else if (cornerTriggerTracking) {
            if (action == MotionEvent.ACTION_POINTER_DOWN) {
                cornerTriggerTracking = false;
            } else if (action == MotionEvent.ACTION_MOVE
                    && matchesCornerTriggerGesture(cornerTriggerExit,
                    cornerTriggerFromLeft,
                    event.getRawX() - cornerTriggerDownX,
                    event.getRawY() - cornerTriggerDownY)) {
                cornerTriggerTracking = false;
                cornerTriggerConsumed = true;
                MotionEvent cancelEvent = MotionEvent.obtain(event);
                try {
                    cancelEvent.setAction(MotionEvent.ACTION_CANCEL);
                    super.dispatchTouchEvent(cancelEvent);
                } finally {
                    cancelEvent.recycle();
                }
                if (cornerTriggerExit) {
                    exitOneStepMode();
                } else {
                    enterOneStepMode(cornerTriggerFromLeft);
                }
                return true;
            } else if (action == MotionEvent.ACTION_UP
                    || action == MotionEvent.ACTION_CANCEL) {
                cornerTriggerTracking = false;
            }
        } else if (edgeBackTracking) {
            if (action == MotionEvent.ACTION_POINTER_DOWN) {
                edgeBackTracking = false;
            } else if (action == MotionEvent.ACTION_MOVE) {
                float dx = event.getRawX() - edgeBackDownX;
                float dy = event.getRawY() - edgeBackDownY;
                float inward = edgeBackFromLeft ? dx : -dx;
                if (inward >= dp(EDGE_BACK_MIN_TRIGGER_DP) && inward >= Math.abs(dy)) {
                    Log.d(TAG, "edgeBack: activate inward=" + inward
                            + " min=" + dp(EDGE_BACK_MIN_TRIGGER_DP));
                    edgeBackTracking = false;
                    edgeBackActive = true;
                    edgeBackCommitHaptic = false;
                    edgeBackKillHaptic = false;
                    edgeBackLastMoveX = event.getRawX();
                    edgeBackLastMoveUptime = event.getEventTime();
                    MotionEvent cancelEvent = MotionEvent.obtain(event);
                    try {
                        cancelEvent.setAction(MotionEvent.ACTION_CANCEL);
                        super.dispatchTouchEvent(cancelEvent);
                    } finally {
                        cancelEvent.recycle();
                    }
                    if (rootContainer != null) {
                        showEdgeBackIndicator();
                    }
                    updateEdgeBackProgress(event.getRawX(), event.getRawY());
                    return true;
                }
            } else if (action == MotionEvent.ACTION_UP
                    || action == MotionEvent.ACTION_CANCEL) {
                edgeBackTracking = false;
            }
        }
        return super.dispatchTouchEvent(event);
    }

    private Boolean resolveEdgeBackSide(float rawX, float rawY) {
        // Trigger on the active main pane's own edges, in and outside OneStep mode:
        // inside OneStep one pane edge usually sits next to the slot strip, while
        // outside OneStep the pane fills the whole screen.
        Rect pane = getMainPaneScreenRect();
        if (pane == null || pane.width() <= 0 || pane.height() <= 0
                || rawX < 0 || rawY < 0) {
            Log.d(TAG, "edgeBack: down raw=(" + rawX + "," + rawY + ") pane=" + pane);
            return null;
        }
        int edge = getEdgeBackTriggerWidthPx();
        // Stay within +/- edge of the pane border itself; a plain "<=" would also
        // match touches far away on the slot strip on the other side of it.
        boolean left = Math.abs(rawX - pane.left) <= edge;
        boolean right = Math.abs(rawX - pane.right) <= edge;
        if (!left && !right) {
            return null;
        }
        float bandTop = pane.top + pane.height() * EDGE_BACK_BAND_START_RATIO;
        float bandBottom = pane.top + pane.height() * EDGE_BACK_BAND_END_RATIO;
        if (rawY < bandTop || rawY > bandBottom) {
            return null;
        }
        Log.d(TAG, "edgeBack: down matched side=" + (left ? "left" : "right")
                + " raw=(" + rawX + "," + rawY + ") pane=" + pane);
        return left;
    }

    private boolean nearMainPaneEdge(float rawX) {
        Rect pane = getMainPaneScreenRect();
        if (pane == null) {
            return false;
        }
        int slack = getEdgeBackTriggerWidthPx() * 2;
        return Math.abs(rawX - pane.left) <= slack || Math.abs(rawX - pane.right) <= slack;
    }

    private Rect getMainPaneScreenRect() {
        if (activeMainSlot < 0 || activeMainSlot >= windowViews.length) {
            return null;
        }
        OneStepWindowView paneView = windowViews[activeMainSlot];
        if (paneView == null || paneView.getWidth() <= 0 || paneView.getHeight() <= 0) {
            return null;
        }
        int[] location = new int[2];
        paneView.getLocationOnScreen(location);
        return new Rect(location[0], location[1],
                location[0] + paneView.getWidth(), location[1] + paneView.getHeight());
    }

    /**
     * Adds the indicator surface to the root overlay only for the duration of one
     * gesture, aligned to the main pane edge the swipe started from.
     */
    private void showEdgeBackIndicator() {
        if (rootContainer == null) {
            return;
        }
        Rect pane = getMainPaneScreenRect();
        if (pane == null) {
            return;
        }
        rootContainer.getLocationOnScreen(edgeBackRootLocation);
        if (edgeBackIndicator == null) {
            edgeBackIndicator = new EdgeBackIndicatorView(this);
        }
        if (edgeBackIndicator.getParent() == null) {
            rootContainer.addView(edgeBackIndicator, matchFrame());
        }
        float edgeX = (edgeBackFromLeft ? pane.left : pane.right)
                - edgeBackRootLocation[0];
        Log.d(TAG, "edgeBack: show indicator fromLeft=" + edgeBackFromLeft
                + " edgeX=" + edgeX + " overlay="
                + rootContainer.getWidth() + "x" + rootContainer.getHeight());
        edgeBackIndicator.begin(edgeBackFromLeft,
                rootContainer.getWidth(), rootContainer.getHeight(), edgeX);
    }

    private float edgeBackInward(float rawX) {
        float dx = rawX - edgeBackDownX;
        return edgeBackFromLeft ? dx : -dx;
    }

    private void updateEdgeBackProgress(float rawX, float rawY) {
        if (edgeBackIndicator == null) {
            return;
        }
        float max = Math.max(1f, dp(EDGE_BACK_MAX_DISTANCE_DP));
        edgeBackIndicator.setAnchorY(rawY - edgeBackRootLocation[1]);
        float progress = edgeBackInward(rawX) / max;
        edgeBackIndicator.setProgress(progress);
        // Buzz every time the drag crosses the back-commit point; retreating below
        // the line re-arms it so approaching again vibrates once more.
        if (progress >= EDGE_BACK_COMMIT_RATIO) {
            if (!edgeBackCommitHaptic) {
                edgeBackCommitHaptic = true;
                vibrateEdgeBackCommit();
            }
        } else {
            edgeBackCommitHaptic = false;
        }
        // Separate warning for entering the red kill zone.
        if (progress >= EDGE_BACK_KILL_RATIO) {
            if (!edgeBackKillHaptic) {
                edgeBackKillHaptic = true;
                vibrateEdgeBackKill();
            }
        } else {
            edgeBackKillHaptic = false;
        }
    }

    private void vibrateEdgeBackKill() {
        try {
            Vibrator vibrator = getSystemService(Vibrator.class);
            if (vibrator == null || !vibrator.hasVibrator()) {
                return;
            }
            vibrator.vibrate(VibrationEffect.createOneShot(
                    30, VibrationEffect.DEFAULT_AMPLITUDE));
        } catch (RuntimeException e) {
            Log.w(TAG, "edgeBack: kill vibration failed", e);
        }
    }

    private void vibrateEdgeBackCommit() {
        try {
            Vibrator vibrator = getSystemService(Vibrator.class);
            if (vibrator == null || !vibrator.hasVibrator()) {
                return;
            }
            vibrator.vibrate(VibrationEffect.createOneShot(
                    16, VibrationEffect.DEFAULT_AMPLITUDE));
        } catch (RuntimeException e) {
            Log.w(TAG, "edgeBack: commit vibration failed", e);
        }
    }

    private void finishEdgeBack(MotionEvent event, boolean allowCommit) {
        edgeBackActive = false;
        edgeBackTracking = false;
        boolean commit = false;
        boolean kill = false;
        if (allowCommit) {
            float max = Math.max(1f, dp(EDGE_BACK_MAX_DISTANCE_DP));
            float ratio = edgeBackInward(event.getRawX()) / max;
            // Manual inward velocity from the last MOVE sample; MotionEvent's
            // velocity getters resolve unreliably against this project's compile jars.
            long deltaMillis = Math.max(1L,
                    event.getEventTime() - edgeBackLastMoveUptime);
            float velocityPx = (event.getRawX() - edgeBackLastMoveX) * 1000f / deltaMillis;
            float velocity = edgeBackFromLeft ? velocityPx : -velocityPx;
            kill = ratio >= EDGE_BACK_KILL_RATIO;
            commit = kill
                    || ratio >= EDGE_BACK_COMMIT_RATIO
                    || velocity >= dp(EDGE_BACK_FLING_VELOCITY_DP);
            Log.d(TAG, "edgeBack: finish ratio=" + ratio + " velocity=" + velocity
                    + " commit=" + commit + " kill=" + kill);
            // Fling commits may never cross the distance line while dragging.
            if (commit && !edgeBackCommitHaptic) {
                edgeBackCommitHaptic = true;
                vibrateEdgeBackCommit();
            }
        }
        hideEdgeBackIndicator();
        if (kill) {
            dispatchKillEdgeBackToMainPane();
        } else if (commit) {
            dispatchEdgeBackToMainPane();
        }
    }

    private void dispatchEdgeBackToMainPane() {
        if (activeMainSlot < 0 || activeMainSlot >= embeddedHosts.length) {
            return;
        }
        if (sendBackToLayoutSlot(activeMainSlot)) {
            return;
        }
        EmbeddedAppHost host = embeddedHosts[activeMainSlot];
        if (host != null) {
            host.sendBack();
        }
    }

    private void dispatchKillEdgeBackToMainPane() {
        if (activeMainSlot < 0 || activeMainSlot >= embeddedHosts.length) {
            return;
        }
        // Nothing to kill on a desktop/settings main pane, and their dismiss
        // branches are built for side windows; don't slide the main slot out.
        // isDisplayedMainDesktopSlot also covers a real launcher desktop APP
        // (isHomeEntry) sitting in the main pane, not just the OneStep home
        // overlay: killing that would pull the desktop up and switch slots, so
        // treat a desktop main pane as a no-op here.
        if (isLayoutSlot(activeMainSlot)) {
            killLayoutSlot(activeMainSlot);
            return;
        }
        if (isDisplayedMainDesktopSlot(activeMainSlot) || isInternalSettingsSlot(activeMainSlot)) {
            return;
        }
        // Freeze the side-strip edge now: the kill may cascade into one or more
        // main-slot re-promotions below the settle window, none of which should
        // make the slot list jump to the other side.
        edgeKillKeepEdgeUntilUptime = SystemClock.uptimeMillis() + KILL_KEEP_EDGE_WINDOW_MS;
        // Reuse the slot-list swipe-to-dismiss pipeline: closing flag,
        // slide-out animation, task removal + force-stop via closeApp, and the
        // post-animation slot cleanup/repaint. allowMainPane lets it act on the
        // active main slot; HOME/desktop/settings slots get their own branches.
        final int slot = activeMainSlot;
        dismissAppWindow(slot, true, () -> {
            if (activityDestroyed) {
                return;
            }
            Log.d(TAG, "edgeBack: kill completion emptied=" + slot
                    + " activeMain=" + activeMainSlot
                    + " desktopSlot=" + findDesktopAppSlot());
            // A swipe-kill must never promote an unrelated side window over the
            // main pane (that was the "desktop shows, then it jumps to another
            // app" bug). If the takeover already moved the main pane elsewhere,
            // leave it alone.
            if (activeMainSlot != slot) {
                return;
            }
            // The killed slot is still the (now empty) main pane. When the desktop
            // already lives in another slot, REUSE it by promoting that slot: the
            // system exposes a single HOME instance, so starting a second desktop
            // here would strip the existing slot's live surface and render it black
            // (the reported "other slot went black"). Keep the side strip in place.
            int desktopSlot = findDesktopAppSlot();
            if (desktopSlot >= 0 && desktopSlot != slot) {
                mainSlotSwitchKeepSideEdge = true;
                Log.d(TAG, "edgeBack: kill reuse existing desktop slot=" + desktopSlot
                        + " emptied=" + slot);
                switchMainSlot(desktopSlot, true);
                return;
            }
            // No desktop anywhere: open one in the killed slot, in place.
            ensureDesktopAfterKill(slot);
        });
    }

    /** Puts the built-in desktop back into an emptied main slot; re-checked once
     *  later because the async desktop takeover may land after this point and
     *  leave the slot empty again. */
    private void ensureDesktopAfterKill(int slot) {
        if (activityDestroyed || slot < 0 || slot >= MAX_WINDOWS) {
            return;
        }
        if (hasWindowContent(slot)) {
            // Already refilled (by us or by the takeover path).
            return;
        }
        LauncherApp desktopApp = resolveBuiltInDesktopApp();
        if (desktopApp != null) {
            // Only safe to create one when no other slot already holds the single
            // HOME instance; a duplicate strips the existing slot's surface (black).
            if (isDesktopHeldInOtherSlot(desktopApp, slot)) {
                return;
            }
            startAppInSlot(slot, desktopApp);
            return;
        }
        // OneStep-drawers can only re-evaluate a desktop choice on a later
        // attempt; if the main slot is still empty then, try once more.
        windowViews[slot].postDelayed(() -> {
            if (activityDestroyed || slot != activeMainSlot
                    || hasWindowContent(slot) || embeddedSlotClosing[slot]) {
                return;
            }
            LauncherApp retry = resolveBuiltInDesktopApp();
            if (retry != null && !isDesktopHeldInOtherSlot(retry, slot)) {
                startAppInSlot(slot, retry);
            }
        }, KILL_KEEP_EDGE_WINDOW_MS / 2L);
    }

    /**
     * True when the built-in desktop already lives in a slot other than
     * {@code slot}. Starting a second instance would hand the single system HOME
     * task to the new slot and strip the old one's live surface, blacking it out.
     */
    private boolean isDesktopHeldInOtherSlot(LauncherApp desktopApp, int slot) {
        if (desktopApp == null || desktopApp.componentName == null) {
            return false;
        }
        int existing = findSlotByComponent(desktopApp.componentName);
        return existing >= 0 && existing != slot;
    }

    private void hideEdgeBackIndicator() {
        if (edgeBackIndicator == null) {
            return;
        }
        final EdgeBackIndicatorView indicator = edgeBackIndicator;
        edgeBackIndicator = null;
        indicator.clearNow();
        indicator.release();
        ViewParent parent = indicator.getParent();
        if (parent instanceof ViewGroup) {
            ((ViewGroup) parent).removeView(indicator);
        }
    }

    /**
     * Resolves which top corner a down event belongs to. Outside OneStep the
     * dedicated trigger views are shown and used directly; inside OneStep they
     * are hidden, so the corner is matched against the raw screen geometry.
     */
    private Boolean resolveCornerTriggerSide(float rawX, float rawY) {
        if (multiWindowMode) {
            return findExitCornerTriggerSide(rawX, rawY);
        }
        View trigger = findCornerTrigger(rawX, rawY);
        if (trigger == null) {
            return null;
        }
        return trigger == leftCornerTrigger;
    }

    private Boolean findExitCornerTriggerSide(float rawX, float rawY) {
        int size = getCornerTriggerSizePx();
        int width = rootContainer == null ? 0 : rootContainer.getWidth();
        if (size <= 0 || width <= 0 || rawY < 0 || rawY > size || rawX < 0) {
            return null;
        }
        if (rawX <= size) {
            return Boolean.TRUE;
        }
        if (rawX >= width - size) {
            return Boolean.FALSE;
        }
        return null;
    }

    private boolean matchesCornerTriggerGesture(boolean exit, boolean fromLeft,
            float dx, float dy) {
        int distance = getCornerTriggerDistancePx();
        return exit
                ? CornerTriggerGesturePolicy.matchesExit(fromLeft, dx, dy, distance)
                : CornerTriggerGesturePolicy.matches(fromLeft, dx, dy, distance);
    }

    private View findCornerTrigger(float rawX, float rawY) {
        if (isPointInsideCornerTrigger(leftCornerTrigger, rawX, rawY)) {
            return leftCornerTrigger;
        }
        return isPointInsideCornerTrigger(rightCornerTrigger, rawX, rawY)
                ? rightCornerTrigger : null;
    }

    private boolean isPointInsideCornerTrigger(View trigger, float rawX, float rawY) {
        if (trigger == null || !trigger.isShown()
                || trigger.getWidth() <= 0 || trigger.getHeight() <= 0) {
            return false;
        }
        trigger.getLocationOnScreen(cornerTriggerLocationOnScreen);
        int left = cornerTriggerLocationOnScreen[0];
        int top = cornerTriggerLocationOnScreen[1];
        return rawX >= left && rawX < left + trigger.getWidth()
                && rawY >= top && rawY < top + trigger.getHeight();
    }

    private void resumeFullHome() {
        boolean returningToForeground = !activityResumed;
        activityResumed = true;
        int imeDisplayId = getActivityDisplayId();
        if (imeDisplayId > Display.DEFAULT_DISPLAY) {
            // Keep OneStep's own display able to host the IME (settings search,
            // dialogs, note window) after resuming from another app/page.
            DeviceUtil.ensureLocalImePolicy(imeDisplayId);
        }
        restoreFloatingWindowsAfterOcrPage();
        startDeviceBindingRepair();
        startRunningTaskMonitoring();
        suppressEmbeddedStarts = false;
        if (returningToForeground && systemUiController != null) {
            systemUiController.invalidateAppliedState();
        }
        applyStatusBarForCurrentMode();
        hostedDisplayRotationController.enable();
        resumeMediaMonitoring();
        startPipMonitoring();
        scheduleSideInputProtectionSync();
        scheduleHostedDisplayFocus("OneStep resumed");
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        Log.d(TAG + "_LIFECYCLE", "onConfigurationChanged");
        super.onConfigurationChanged(newConfig);
        publishHostDisplayId();
        if (deviceBindingRepairActive) {
            publishBaiduImeEnhanceState(true);
        }
        if (directBootHome || !fullHomeInitialized) {
            return;
        }
        if (checkHostDisplayChanged()) {
            return;
        }
        if (!nonDefaultDisplayHomeRelay) {
            boolean hostDisplaySizeChanged = recordHostDisplaySize();
            applyOneStepRotationPolicy(newConfig);
            refreshMinimizedWindowDock();
            if (hostDisplaySizeChanged) {
                refreshFloatingWindowBounds();
            }
            boolean mainPaneCountChanged = reconcileMainPaneCount(newConfig);
            if (workspace != null) {
                workspace.post(() -> {
                    applyWindowLayout(false);
                    if (mainPaneCountChanged) {
                        configureMainPaneImePolicies();
                    }
                    if (hostDisplaySizeChanged) {
                        scheduleEmbeddedSlotRefresh(true);
                    }
                });
            }
        }
    }

    private boolean recordHostDisplaySize() {
        int width = getResources().getDisplayMetrics().widthPixels;
        int height = getResources().getDisplayMetrics().heightPixels;
        boolean changed = lastHostDisplayWidth > 0 && lastHostDisplayHeight > 0
                && (lastHostDisplayWidth != width || lastHostDisplayHeight != height);
        if (changed) {
            Log.i(TAG, "Host display size changed: old="
                    + lastHostDisplayWidth + "x" + lastHostDisplayHeight
                    + ", new=" + width + "x" + height);
        }
        lastHostDisplayWidth = width;
        lastHostDisplayHeight = height;
        return changed;
    }

    private void registerLauncherIconChangeReceiver() {
        if (launcherIconReceiverRegistered) {
            return;
        }
        IntentFilter filter = new IntentFilter();
        filter.addAction(Intent.ACTION_CONFIGURATION_CHANGED);
        filter.addAction(ACTION_OVERLAY_CHANGED);
        filter.addAction(ACTION_MIUI_THEME_CHANGED);
        filter.addAction(ACTION_OPLUS_SKIN_CHANGED);
        filter.addAction(ACTION_SMARTISAN_ICONS_CHANGED);
        try {
            ContextCompat.registerReceiver(this, launcherIconChangeReceiver, filter,
                    ContextCompat.RECEIVER_EXPORTED);
            launcherIconReceiverRegistered = true;
        } catch (RuntimeException e) {
            Log.w(TAG, "Unable to register theme icon receiver", e);
        }
        launcherAppsManager = getSystemService(LauncherApps.class);
        if (launcherAppsManager != null) {
            try {
                launcherAppsManager.registerCallback(launcherAppsCallback, mainHandler);
                launcherAppsCallbackRegistered = true;
            } catch (RuntimeException e) {
                Log.w(TAG, "Unable to register launcher app callback", e);
            }
        }
    }

    private void unregisterLauncherIconChangeReceiver() {
        if (launcherIconReceiverRegistered) {
            try {
                unregisterReceiver(launcherIconChangeReceiver);
            } catch (RuntimeException e) {
                Log.w(TAG, "Unable to unregister theme icon receiver", e);
            }
        }
        launcherIconReceiverRegistered = false;
        if (launcherAppsCallbackRegistered && launcherAppsManager != null) {
            try {
                launcherAppsManager.unregisterCallback(launcherAppsCallback);
            } catch (RuntimeException e) {
                Log.w(TAG, "Unable to unregister launcher app callback", e);
            }
        }
        launcherAppsCallbackRegistered = false;
        launcherAppsManager = null;
    }

    private boolean recordLauncherIconConfiguration() {
        Configuration configuration = getResources().getConfiguration();
        int densityDpi = configuration.densityDpi;
        int uiModeNight = configuration.uiMode & Configuration.UI_MODE_NIGHT_MASK;
        String locales = configuration.getLocales().toLanguageTags();
        boolean changed = launcherIconDensityDpi != 0
                && (launcherIconDensityDpi != densityDpi
                || launcherIconUiModeNight != uiModeNight
                || !TextUtils.equals(launcherIconLocales, locales));
        launcherIconDensityDpi = densityDpi;
        launcherIconUiModeNight = uiModeNight;
        launcherIconLocales = locales;
        return changed;
    }

    private void requestLauncherAppLoad(String reason, int loadMode) {
        if (activityDestroyed || nonDefaultDisplayHomeRelay || launcherAppRepository == null) {
            return;
        }
        if (launcherIconRefreshInFlight) {
            pendingLauncherAppLoadMode = Math.max(pendingLauncherAppLoadMode, loadMode);
            return;
        }
        launcherIconRefreshInFlight = true;
        long startedAt = SystemClock.elapsedRealtime();
        try {
            launcherIconExecutor.execute(() -> {
                List<LauncherApp> refreshedApps = null;
                List<LauncherApp> refreshedDesktopApps = null;
                RuntimeException loadError = null;
                try {
                    if (loadMode == LAUNCHER_APP_LOAD_THEME_REFRESH) {
                        refreshedApps = launcherAppRepository.refreshLauncherApps();
                    } else if (loadMode == LAUNCHER_APP_LOAD_RELOAD) {
                        refreshedApps = launcherAppRepository.reloadLauncherApps();
                    } else {
                        refreshedApps = launcherAppRepository.loadLauncherApps();
                    }
                    refreshedDesktopApps = launcherAppRepository.loadHomeApps();
                } catch (RuntimeException e) {
                    loadError = e;
                }
                List<LauncherApp> result = refreshedApps;
                List<LauncherApp> desktopResult = refreshedDesktopApps;
                RuntimeException error = loadError;
                mainHandler.post(() -> finishLauncherIconRefresh(
                        reason, loadMode, startedAt, result, desktopResult, error));
            });
        } catch (RuntimeException e) {
            launcherIconRefreshInFlight = false;
            Log.w(TAG, "Unable to schedule themed icon refresh", e);
        }
    }

    private void finishLauncherIconRefresh(
            String reason, int loadMode, long startedAt, List<LauncherApp> refreshedApps,
            List<LauncherApp> refreshedDesktopApps, RuntimeException error) {
        launcherIconRefreshInFlight = false;
        if (!activityDestroyed && error == null && refreshedApps != null) {
            applyRefreshedLauncherApps(refreshedApps);
            applyRefreshedBuiltInDesktopApps(refreshedDesktopApps);
            Log.i(TAG, "Loaded launcher apps: reason=" + reason
                    + ", mode=" + loadMode + ", count=" + refreshedApps.size()
                    + ", elapsedMs=" + (SystemClock.elapsedRealtime() - startedAt));
            if (loadMode == LAUNCHER_APP_LOAD_RELOAD && launcherAppRepository != null) {
                // A package was installed, replaced or removed: rescan icon-less pages too.
                launcherAppRepository.invalidateUnlistedEntryApps();
                loadUnlistedEntryAppsAsync(true);
                loadShortcutEntryAppsAsync(true);
            }
        } else if (error != null) {
            Log.w(TAG, "Loading launcher apps failed: reason=" + reason, error);
        }
        if (pendingLauncherAppLoadMode >= 0 && !activityDestroyed) {
            int pendingMode = pendingLauncherAppLoadMode;
            pendingLauncherAppLoadMode = -1;
            requestLauncherAppLoad("coalesced launcher change", pendingMode);
        }
    }

    private void applyRefreshedLauncherApps(List<LauncherApp> refreshedApps) {
        boolean structureChanged = launcherApps.size() != refreshedApps.size();
        if (!structureChanged) {
            for (int i = 0; i < launcherApps.size(); i++) {
                LauncherApp oldApp = launcherApps.get(i);
                LauncherApp newApp = refreshedApps.get(i);
                if (!oldApp.isSameInstance(newApp)
                        || !TextUtils.equals(oldApp.label, newApp.label)) {
                    structureChanged = true;
                    break;
                }
            }
        }

        launcherApps = refreshedApps;
        reconcileTopAppListConfiguration();
        reconcileFloatingBallApps();
        Map<String, LauncherApp> refreshedByInstance = new HashMap<>();
        Map<String, LauncherApp> refreshedByPackage = new HashMap<>();
        for (LauncherApp app : refreshedApps) {
            refreshedByInstance.put(app.instanceKey(), app);
            if (app.isCurrentUser()) {
                refreshedByPackage.putIfAbsent(app.packageName, app);
            }
        }
        for (int slot = 0; slot < windowApps.length; slot++) {
            LauncherApp current = windowApps[slot];
            if (current == null) {
                continue;
            }
            if (builtInDesktopApp != null
                    && builtInDesktopApp.componentName.equals(current.componentName)) {
                continue;
            }
            LauncherApp refreshed = refreshedByInstance.get(current.instanceKey());
            if (refreshed == null && current.isCurrentUser()) {
                refreshed = refreshedByPackage.get(current.packageName);
            }
            if (refreshed != null) {
                windowApps[slot] = refreshed;
            }
        }

        if (structureChanged) {
            rebuildTopChromeContent();
        } else {
            for (AppShortcutView shortcut : shortcutViews) {
                LauncherApp app = refreshedByInstance.get(shortcut.getInstanceKeyValue());
                if (app != null) {
                    shortcut.bind(app);
                }
            }
        }
        if (topPanelController != null) {
            topPanelController.refreshAppIcons();
        }
    }

    private void applyRefreshedBuiltInDesktopApps(List<LauncherApp> refreshedApps) {
        if (refreshedApps == null) {
            return;
        }
        builtInDesktopApps = refreshedApps;
        oneStepDesktopSelected = settingsStore.isOneStepDesktopSelected();
        ComponentName selectedComponent = settingsStore.getBuiltInDesktopComponent();
        LauncherApp selected = oneStepDesktopSelected
                ? null : findAppByComponent(refreshedApps, selectedComponent);
        if (!oneStepDesktopSelected && selected == null) {
            oneStepDesktopSelected = true;
            settingsStore.saveOneStepDesktop();
        }
        builtInDesktopApp = selected;
        if (selected != null) {
            for (int slot = 0; slot < windowApps.length; slot++) {
                LauncherApp current = windowApps[slot];
                if (current != null && selected.componentName.equals(current.componentName)) {
                    windowApps[slot] = selected;
                }
            }
        }
        updateSettingsPageViews();
        renderWindows();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (directBootHome) {
            if (isCurrentUserUnlocked()) {
                initializeFullHomeAfterDirectBootUnlock();
            }
            return;
        }
        if (!fullHomeInitialized) {
            return;
        }
        if (nonDefaultDisplayHomeRelay) {
            redirectHomeToDefaultDisplay();
            return;
        }
        if (checkHostDisplayChanged()) {
            return;
        }
        boolean desktopHomeRequest = isDesktopHomeRequestIntent(intent);
        if (desktopHomeRequest && activityResumed) {
            suppressEmbeddedStarts = false;
            requestDesktopHomeInMain();
            return;
        }
        if (desktopHomeRequest) {
            overridePendingTransition(0, 0);
        }
        suppressEmbeddedStarts = false;
        applyStatusBarForCurrentMode();
        hostedDisplayRotationController.enable();
        resumeMediaMonitoring();
        startPipMonitoring();
        if (desktopHomeRequest) {
            mainHandler.post(this::requestDesktopHomeInMain);
        }
    }

    private boolean isDesktopHomeRequestIntent(Intent intent) {
        return isSystemHomeIntent(intent)
                || (intent != null && intent.getBooleanExtra(EXTRA_SHOW_DESKTOP_HOME, false));
    }

    private boolean isSystemHomeIntent(Intent intent) {
        return intent != null && TextUtils.equals(Intent.ACTION_MAIN, intent.getAction())
                && intent.hasCategory(Intent.CATEGORY_HOME);
    }

    @Override
    protected void onPause() {
        activityLifecycleResumed = false;
        if (nonDefaultDisplayHomeRelay || directBootHome || !fullHomeInitialized) {
            super.onPause();
            return;
        }
        cancelScheduledHostedDisplayFocus();
        stopDeviceBindingRepair();
        activityResumed = false;
        // The OCR result page is an activity above OneStep and pauses us. Give the
        // sidebar service a moment to grab its screen snapshot first (the floating
        // windows must be part of the recognized text), then hide them from the page.
        if (screenOcrTriggerPending) {
            mainHandler.postDelayed(screenOcrPageHideRunnable, OCR_PAGE_HIDE_DELAY_MS);
        }
        stopRunningTaskMonitoring();
        pauseMediaMonitoring();
        if (floatingBallController != null) {
            floatingBallController.hideNotificationPanel();
            floatingBallController.collapse();
        }
        hideWindowSwitcher();
        super.onPause();
    }

    @Override
    protected void onStop() {
        if (nonDefaultDisplayHomeRelay || directBootHome || !fullHomeInitialized) {
            super.onStop();
            return;
        }
        if (hostedFloatingFullscreenSlot >= 0) {
            exitHostedFloatingFullscreen("OneStep stopped");
        }
        hostedDisplayRotationController.disable();
        stopAllHostedSensorLandscapeRotations("OneStep stopped");
        hostedDisplayRotationController.clearLatestRotation();
        pauseMediaMonitoring();
        stopPipMonitoring(true);
        suspendWindowInputRouting();
        hideLayoutOverlaysForHostedPage();
        if (floatingBallController != null) {
            floatingBallController.collapse();
        }
        super.onStop();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (directBootHome || !fullHomeInitialized) {
            return;
        }
        if (hasFocus) {
            applyStatusBarForCurrentMode();
            scheduleSideInputProtectionSync();
        } else if (floatingBallController != null) {
            floatingBallController.collapse();
        }
    }

    private void initializeHostedLandscapeOrientationForwarding() {
        hostedDisplayRotationController = new HostedDisplayRotationController(
                this, mainHandler, new HostedDisplayRotationController.Listener() {
            @Override
            public void onHostedDisplayChanged(int displayId) {
                RootVirtualDisplayHost host = findRootVirtualDisplayHost(displayId);
                if (host != null) {
                    host.onHostedDisplayRotationChanged();
                }
            }

            @Override
            public void onPhysicalLandscapeRotationChanged(int rotation) {
                dispatchPhysicalLandscapeRotationToHostedDisplays(rotation);
            }
        });
        hostedDisplayRotationController.register();
    }

    private void dispatchPhysicalLandscapeRotationToHostedDisplays(int targetRotation) {
        Integer hdmiDisplayId = ExtDisplayUtil.getHdmiDisplayId(OneStepApplication.getContext());
        if (hdmiDisplayId != null){
            String cmd = String.format(Locale.US, "wm user-rotation -d %d lock %d",
                    hdmiDisplayId, targetRotation);
            persistentRootShell.run(cmd);
        }else{
            for(EmbeddedAppHost embeddedHost : embeddedHosts){
                if (!(embeddedHost instanceof RootVirtualDisplayHost)) {
                    continue;
                }
                RootVirtualDisplayHost rootVirtualDisplayHost = (RootVirtualDisplayHost) embeddedHost;
                int displayId = rootVirtualDisplayHost.getDisplayId();
                rootVirtualDisplayHost.requestSensorLandscapeRotationAsync(targetRotation, "physical device landscape changed");
            }
        }

    }

    private void refreshAllHostedSensorLandscapeRotations() {
        if (getLatestPhysicalLandscapeRotation() < 0) {
            return;
        }
        for (EmbeddedAppHost host : embeddedHosts) {
            if (host instanceof RootVirtualDisplayHost) {
                ((RootVirtualDisplayHost) host).onWindowSwitchSettledForSensorRotation();
            }
        }
    }

    private int getLatestPhysicalLandscapeRotation() {
        return hostedDisplayRotationController == null
                ? -1 : hostedDisplayRotationController.getLatestLandscapeRotation();
    }

    private void stopAllHostedSensorLandscapeRotations(String reason) {
        for (EmbeddedAppHost host : embeddedHosts) {
            if (host instanceof RootVirtualDisplayHost) {
                ((RootVirtualDisplayHost) host).stopSensorLandscapeRotationAsync(reason);
            }
        }
    }

    private RootVirtualDisplayHost findRootVirtualDisplayHost(int targetDisplayId) {
        if (targetDisplayId <= Display.DEFAULT_DISPLAY) {
            return null;
        }
        for (EmbeddedAppHost host : embeddedHosts) {
            if (host instanceof RootVirtualDisplayHost
                    && ((RootVirtualDisplayHost) host).getDisplayId() == targetDisplayId) {
                return (RootVirtualDisplayHost) host;
            }
        }
        return null;
    }

    private void applyStatusBarForCurrentMode() {
        if (systemUiController != null) {
            systemUiController.apply();
        }
    }

    private void focusActiveHostedDisplay(String reason) {
        RootVirtualDisplayHost activeHost = activeMainSlot >= 0
                && activeMainSlot < embeddedHosts.length
                && embeddedHosts[activeMainSlot] instanceof RootVirtualDisplayHost
                ? (RootVirtualDisplayHost) embeddedHosts[activeMainSlot] : null;
        if (activeHost != null) {
            activeHost.focusHostedDisplayAsync(reason, null);
        }
    }

    private int getActivityDisplayId() {
        if (Build.VERSION.SDK_INT >= 30) {
            Display display = getDisplay();
            if (display != null) {
                return display.getDisplayId();
            }
        }
        Display display = getWindowManager().getDefaultDisplay();
        return display == null ? Display.DEFAULT_DISPLAY : display.getDisplayId();
    }

    /**
     * Identity used to persist floating-window geometry for the current display.
     * Display ids are reused for different devices, so the phone screen, each HDMI
     * screen and each virtual screen (resolution + display name) get their own bucket
     * and never overwrite each other's position, size, DPI or aspect.
     */
    private String virtualWindowDisplayKey() {
        int displayId = getActivityDisplayId();
        if (displayId == Display.DEFAULT_DISPLAY) {
            return "internal";
        }
        try {
            Display display = ExtDisplayUtil.getDisplayObj(this, displayId);
            if (display == null) {
                return "display_" + displayId;
            }
            String name = display.getName();
            if (name == null) {
                name = "";
            }
            // OneStep's own virtual displays append "/P<pid>/G<generation>", which
            // changes every session; keep only the stable part of the name.
            name = name.replaceAll("/P\\d+/G\\d+", "");
            name = name.replaceAll("[^A-Za-z0-9._-]", "_");
            if (name.isEmpty()) {
                name = "display";
            }
            if (Boolean.TRUE.equals(ExtDisplayUtil.judgeIsExternal(this, displayId))) {
                return "hdmi_" + name;
            }
            android.graphics.Point size = new android.graphics.Point();
            display.getRealSize(size);
            return "virtual_" + size.x + "x" + size.y + "_" + name;
        } catch (RuntimeException e) {
            return "display_" + displayId;
        }
    }

    /** 把宿主实际所在屏幕告诉翻译进程（外接虚拟屏幕对其他进程可能不可见）。 */
    private void publishHostDisplayId() {
        SpeechAssistSwitch.setHostDisplayId(this, getActivityDisplayId());
    }

    private void redirectHomeToDefaultDisplay() {
        MainActivity defaultActivity = defaultDisplayInstance.get();
        if (defaultActivity != null && !defaultActivity.activityDestroyed
                && defaultActivity != this) {
            defaultActivity.scheduleHostedDisplayFocus("virtual HOME redirected");
            defaultActivity.suppressEmbeddedStarts = false;
            defaultActivity.requestDesktopHomeInMain();
            finish();
            overridePendingTransition(0, 0);
            return;
        }
        if (getIntent().getBooleanExtra(EXTRA_DEFAULT_DISPLAY_RELAY_ATTEMPTED, false)) {
            Log.e(TAG, "Stop repeated HOME redirect because no default-display instance exists");
            finish();
            overridePendingTransition(0, 0);
            return;
        }
        Intent redirectIntent = new Intent(this, HomeRedirectActivity.class)
                .putExtra(EXTRA_SHOW_DESKTOP_HOME, true)
                .putExtra(EXTRA_DEFAULT_DISPLAY_RELAY_ATTEMPTED, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ActivityOptions options = ActivityOptions.makeBasic();
                options.setLaunchDisplayId(Display.DEFAULT_DISPLAY);
                startActivity(redirectIntent, options.toBundle());
            } else {
                startActivity(redirectIntent);
            }
        } catch (ActivityNotFoundException | SecurityException e) {
            Log.e(TAG, "Unable to redirect HOME to default display", e);
        } finally {
            finish();
            overridePendingTransition(0, 0);
        }
    }

    private void onSystemTaskEvent(
            int event, int displayId, int taskId, String packageName, String componentName) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            handleSystemTaskEvent(event, displayId, taskId, packageName, componentName);
            return;
        }
        CountDownLatch handled = new CountDownLatch(1);
        mainHandler.post(() -> {
            try {
                handleSystemTaskEvent(event, displayId, taskId, packageName, componentName);
            } finally {
                handled.countDown();
            }
        });
        try {
            handled.await(120L, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private void handleSystemTaskEvent(
            int event, int displayId, int taskId, String packageName, String componentName) {
        requestRunningTaskStatusRefresh();
        if (handlePendingPreservedCallerTask(
                event, displayId, taskId, packageName, componentName)) {
            return;
        }
        if (event == RootVirtualDisplayBridge.TASK_EVENT_MOVED_TO_FRONT
                && displayId == getActivityDisplayId()) {
            if (isScreenOcrPagePackage(packageName)) {
                lowerFloatingWindowsForOcrPage();
            } else {
                restoreFloatingWindowsAfterOcrPage();
            }
        }
        promotePendingImageShareIfReady(
                event, displayId, packageName, componentName);
        if (activityDestroyed || activeMainSlot < 0 || activeMainSlot >= MAX_WINDOWS) {
            return;
        }
        LauncherApp currentMainApp = windowApps[activeMainSlot];
        EmbeddedAppHost activeHost = embeddedHosts[activeMainSlot];
        RootVirtualDisplayHost rootHost = activeHost instanceof RootVirtualDisplayHost
                ? (RootVirtualDisplayHost) activeHost : null;
        boolean systemRecentsMovedToFront = event
                == RootVirtualDisplayBridge.TASK_EVENT_MOVED_TO_FRONT
                && isSystemRecentsTask(packageName, componentName);
        if (systemRecentsMovedToFront) {
            if (displayId == Display.DEFAULT_DISPLAY && !isOneStepDefaultHome()) {
                cancelPendingOneStepHomeRestore();
                Log.i(TAG, "Leave default-display recents to the configured system HOME");
                return;
            }
            boolean mainShowsHostedDesktop = rootHost != null
                    && currentMainApp != null && currentMainApp.isHomeEntry();
            if (displayId == Display.DEFAULT_DISPLAY) {
                handleDefaultDisplaySystemRecents(
                        rootHost, taskId, componentName, mainShowsHostedDesktop);
                return;
            }
            RootVirtualDisplayHost recentsHost = findRootVirtualDisplayHost(displayId);
            if (mainShowsHostedDesktop && displayId == rootHost.getDisplayId()) {
                return;
            }
            if (mainShowsHostedDesktop
                    && rootHost.moveSystemTaskToHostedDisplay(taskId, componentName)) {
                Log.i(TAG, "Moved system recents from display " + displayId
                        + " into main desktop display " + rootHost.getDisplayId());
                return;
            }
            Log.i(TAG, "Dismiss system recents outside main desktop: display=" + displayId
                    + ", mainDesktop=" + mainShowsHostedDesktop);
            if (recentsHost != null) {
                recentsHost.dismissHostedSystemRecents();
            }
            scheduleHostedDisplayFocus("hosted recents dismissed");
            return;
        }
        if (event == RootVirtualDisplayBridge.TASK_EVENT_MOVED_TO_FRONT
                && displayId > Display.DEFAULT_DISPLAY
                && findRootVirtualDisplayHost(displayId) != null) {
            scheduleHostedDisplayFocus("hosted task moved to front");
        }
        boolean oneStepHomeMovedToFront = event
                == RootVirtualDisplayBridge.TASK_EVENT_MOVED_TO_FRONT
                && displayId == Display.DEFAULT_DISPLAY
                && TextUtils.equals(packageName, getPackageName());
        if (oneStepHomeMovedToFront) {
            if (blockedDefaultRecentsRestorePending) {
                blockedDefaultRecentsRestorePending = false;
                mainHandler.removeCallbacks(clearBlockedDefaultRecentsRestoreRunnable);
                Log.i(TAG, "Keep current main content after blocking default-display recents");
                scheduleHostedDisplayFocus("default-display recents blocked");
                return;
            }
            if (!isOneStepDefaultHome()) {
                // Reopening OneStep from the launcher icon or recents also moves its task
                // to the front. Only a real HOME press (when OneStep is the default HOME)
                // should switch the main slot back to the built-in desktop.
                Log.i(TAG, "OneStep reopened while not default HOME; keep current main slot");
                return;
            }
            Log.i(TAG, "Route default-display HOME through OneStep containers");
            requestDesktopHomeInMain();
            return;
        }
        boolean systemDesktopMovedToDefaultDisplay = event
                == RootVirtualDisplayBridge.TASK_EVENT_MOVED_TO_FRONT
                && displayId == Display.DEFAULT_DISPLAY
                && isBuiltInDesktopHomeTask(packageName, componentName);
        if (systemDesktopMovedToDefaultDisplay) {
            if (!isOneStepDefaultHome()) {
                cancelPendingOneStepHomeRestore();
                Log.i(TAG, "Keep configured system HOME in front: " + componentName);
                return;
            }
            Log.i(TAG, "Restore OneStep after system HOME moved desktop to default display: "
                    + componentName);
            bringOneStepHomeToFront();
            return;
        }
        RootVirtualDisplayHost eventHost = findRootVirtualDisplayHost(displayId);
        int eventSlot = eventHost == null ? activeMainSlot : eventHost.getSlot();
        if (eventHost != null && isMainPaneSlot(eventSlot)) {
            rootHost = eventHost;
            currentMainApp = windowApps[eventSlot];
        } else {
            eventSlot = activeMainSlot;
        }
        if (rootHost == null) {
            return;
        }
        if (displayId > Display.DEFAULT_DISPLAY
                && rootHost.getDisplayId() != displayId) {
            return;
        }
        LauncherApp currentApp = currentMainApp;
        if (currentApp == null || currentApp.isHomeEntry()) {
            return;
        }
        if (event == RootVirtualDisplayBridge.TASK_EVENT_STACK_CHANGED) {
            rootHost.checkHostedTaskAfterSystemTaskChange();
            return;
        }
        boolean hostedTaskRemovalStarted = event
                == RootVirtualDisplayBridge.TASK_EVENT_REMOVAL_STARTED
                && (TextUtils.equals(currentApp.packageName, packageName)
                || (TextUtils.isEmpty(packageName)
                && rootHost.matchesHostedTask(currentApp, taskId)));
        boolean systemDesktopMovedToFront = event
                == RootVirtualDisplayBridge.TASK_EVENT_MOVED_TO_FRONT
                && displayId == rootHost.getDisplayId()
                && isBuiltInDesktopHomeTask(packageName, componentName);
        if (systemDesktopMovedToFront && rootHost.isHostedSurfaceRevealPending(currentApp)) {
            Log.i(TAG, "Keep secondary desktop concealed while hosted app is launching: slot="
                    + activeMainSlot + ", app=" + currentApp.packageName);
            return;
        }
        boolean hostedTaskMovedToFront = event
                == RootVirtualDisplayBridge.TASK_EVENT_MOVED_TO_FRONT
                && displayId == rootHost.getDisplayId()
                && !TextUtils.equals(packageName, getPackageName())
                && !systemDesktopMovedToFront;
        if (hostedTaskMovedToFront
                && rootHost.onHostedTaskMovedToFront(
                currentApp, taskId, packageName)) {
            return;
        }
        if (hostedTaskRemovalStarted) {
            if (eventSlot != activeMainSlot) {
                clearInactiveMainAfterTaskRemoval(eventSlot, currentApp);
                return;
            }
            Log.i(TAG, "Take over desktop when hosted task removal starts: slot="
                    + activeMainSlot + ", task=" + taskId
                    + ", app=" + currentApp.packageName);
            onHostedAppExitedAfterBack(activeMainSlot, currentApp, null);
            return;
        }
        if (systemDesktopMovedToFront) {
            handleHostedHomeRequest(activeMainSlot, currentApp, rootHost);
            return;
        }
        if (displayId <= Display.DEFAULT_DISPLAY) {
            rootHost.checkHostedTaskAfterSystemTaskChange();
        }
    }

    private void clearInactiveMainAfterTaskRemoval(int slot, LauncherApp removedApp) {
        if (!isMainPaneSlot(slot) || slot == activeMainSlot || removedApp == null
                || windowApps[slot] == null
                || !removedApp.isSameInstance(windowApps[slot])) {
            return;
        }
        embeddedSyncGenerations[slot]++;
        windowApps[slot] = null;
        clearHostedAppRevealState(slot);
        windowViews[slot].setLiveAppVisible(false);
        renderWindows();
        Log.i(TAG, "Cleared inactive main pane after hosted task removal: slot=" + slot
                + ", app=" + removedApp.packageName);
    }

    private void handleHostedHomeRequest(
            int sourceSlot, LauncherApp currentApp, RootVirtualDisplayHost sourceHost) {
        LauncherApp selectedDesktop = resolveBuiltInDesktopApp();
        int existingDesktopSlot = selectedDesktop == null
                ? findDesktopHomeSlot()
                : findSlotByComponent(selectedDesktop.componentName);
        // A system dialog (permission pages, pickers) or an app backgrounding itself can
        // briefly reveal the desktop task that sits under the hosted app on the same
        // virtual display. That transient surface is not a HOME request: routing it would
        // spawn an extra slot and hijack the main pane. Only a desktop that already owns
        // a OneStep container represents a real HOME request.
        if (existingDesktopSlot < 0) {
            Log.i(TAG, "Keep desktop out of a new slot after transient HOME surface: sourceSlot="
                    + sourceSlot + ", app=" + currentApp.packageName);
            if (!sourceHost.restart(currentApp)) {
                sourceHost.concealHostedSurfaceForDesktopTakeover(currentApp);
            }
            return;
        }
        boolean canKeepCurrentApp = findEmptySideSlot() >= 0
                || (existingDesktopSlot != sourceSlot
                && !embeddedSlotClosing[existingDesktopSlot]);

        Log.i(TAG, "Route hosted HOME through OneStep containers: sourceSlot="
                + sourceSlot + ", app=" + currentApp.packageName
                + ", keepCurrent=" + canKeepCurrentApp
                + ", existingDesktopSlot=" + existingDesktopSlot);
        if (canKeepCurrentApp) {
            // HOME has already put the launcher task above this app on its display.
            // Bring the app back before that display becomes a side container.
            if (!sourceHost.restart(currentApp)) {
                sourceHost.concealHostedSurfaceForDesktopTakeover(currentApp);
            }
        } else {
            sourceHost.concealHostedSurfaceForDesktopTakeover(currentApp);
        }
        requestDesktopHomeInMain();
    }

    private void bringOneStepHomeToFront() {
        if (!isOneStepDefaultHome()) {
            cancelPendingOneStepHomeRestore();
            return;
        }
        if (defaultHomeRestorePending) {
            return;
        }
        defaultHomeRestorePending = true;
        Log.i(TAG, "Restore OneStep after system HOME moved desktop to default display");
        mainHandler.postDelayed(restoreOneStepHomeRunnable, DEFAULT_HOME_RESTORE_DELAY_MS);
    }

    private void handleDefaultDisplaySystemRecents(
            RootVirtualDisplayHost rootHost, int taskId, String componentName,
            boolean moveIntoHostedDesktop) {
        if (!isOneStepDefaultHome()) {
            cancelPendingOneStepHomeRestore();
            Log.i(TAG, "Do not intercept default-display recents while OneStep is not HOME");
            return;
        }
        if (blockedDefaultRecentsRestorePending) {
            return;
        }
        blockedDefaultRecentsRestorePending = true;
        mainHandler.removeCallbacks(clearBlockedDefaultRecentsRestoreRunnable);
        mainHandler.postDelayed(clearBlockedDefaultRecentsRestoreRunnable,
                BLOCKED_RECENTS_RESTORE_TIMEOUT_MS);
        if (moveIntoHostedDesktop && rootHost != null
                && rootHost.moveSystemTaskToHostedDisplay(taskId, componentName)) {
            Log.i(TAG, "Moved system recents into hosted desktop: task=" + taskId
                    + ", display=" + rootHost.getDisplayId());
            return;
        }
        Log.i(TAG, moveIntoHostedDesktop
                ? "Block default-display recents because task migration failed"
                : "Block default-display recents because main content is not desktop");
        Intent restoreIntent = new Intent(this, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                        | Intent.FLAG_ACTIVITY_CLEAR_TOP
                        | Intent.FLAG_ACTIVITY_SINGLE_TOP
                        | Intent.FLAG_ACTIVITY_NO_ANIMATION);
        if (!moveIntoHostedDesktop) {
            restoreIntent.putExtra(EXTRA_SHOW_DESKTOP_HOME, true);
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ActivityOptions options = ActivityOptions.makeBasic();
                options.setLaunchDisplayId(Display.DEFAULT_DISPLAY);
                startActivity(restoreIntent, options.toBundle());
            } else {
                startActivity(restoreIntent);
            }
            overridePendingTransition(0, 0);
        } catch (ActivityNotFoundException | SecurityException e) {
            blockedDefaultRecentsRestorePending = false;
            mainHandler.removeCallbacks(clearBlockedDefaultRecentsRestoreRunnable);
            Log.e(TAG, "Unable to restore OneStep after blocking system recents", e);
        }
    }

    private void scheduleHostedDisplayFocus(String reason) {
        final int generation = ++hostedDisplayFocusGeneration;
        mainHandler.postDelayed(() -> {
            if (!activityDestroyed && activityResumed
                    && generation == hostedDisplayFocusGeneration) {
                focusActiveHostedDisplay(reason);
            }
        }, HOSTED_DISPLAY_FOCUS_DELAY_MS);
    }

    private void cancelScheduledHostedDisplayFocus() {
        hostedDisplayFocusGeneration++;
    }

    private void restoreOneStepHomeNow() {
        defaultHomeRestorePending = false;
        if (activityDestroyed) {
            return;
        }
        if (!isOneStepDefaultHome()) {
            Log.i(TAG, "Cancel OneStep HOME restore because the default HOME changed");
            return;
        }
        Intent homeIntent = new Intent(this, MainActivity.class)
                .putExtra(EXTRA_SHOW_DESKTOP_HOME, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                        | Intent.FLAG_ACTIVITY_CLEAR_TOP
                        | Intent.FLAG_ACTIVITY_SINGLE_TOP
                        | Intent.FLAG_ACTIVITY_NO_ANIMATION);
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ActivityOptions options = ActivityOptions.makeBasic();
                options.setLaunchDisplayId(Display.DEFAULT_DISPLAY);
                startActivity(homeIntent, options.toBundle());
            } else {
                startActivity(homeIntent);
            }
            overridePendingTransition(0, 0);
        } catch (ActivityNotFoundException | SecurityException e) {
            Log.e(TAG, "Unable to restore OneStep after system HOME", e);
            requestDesktopHomeInMain();
        }
    }

    private void cancelPendingOneStepHomeRestore() {
        if (!defaultHomeRestorePending) {
            return;
        }
        defaultHomeRestorePending = false;
        mainHandler.removeCallbacks(restoreOneStepHomeRunnable);
    }

    private boolean isOneStepDefaultHome() {
        try {
            ComponentName defaultHome = new Intent(Intent.ACTION_MAIN)
                    .addCategory(Intent.CATEGORY_HOME)
                    .resolveActivity(getPackageManager());
            String defaultHomePackage = defaultHome == null
                    ? null : defaultHome.getPackageName();
            return DefaultHomeRoutingPolicy.shouldInterceptSystemHome(
                    getPackageName(), defaultHomePackage);
        } catch (RuntimeException e) {
            return false;
        }
    }

    private boolean isBuiltInDesktopPackage(String packageName) {
        if (TextUtils.isEmpty(packageName)) {
            return false;
        }
        if (builtInDesktopApp != null
                && TextUtils.equals(builtInDesktopApp.packageName, packageName)) {
            return true;
        }
        for (LauncherApp desktopApp : builtInDesktopApps) {
            if (desktopApp != null
                    && TextUtils.equals(desktopApp.packageName, packageName)) {
                return true;
            }
        }
        return false;
    }

    private boolean isBuiltInDesktopHomeTask(String packageName, String componentName) {
        if (!isBuiltInDesktopPackage(packageName) || TextUtils.isEmpty(componentName)) {
            return false;
        }
        ComponentName taskComponent = ComponentName.unflattenFromString(componentName);
        if (taskComponent == null) {
            return false;
        }
        if (builtInDesktopApp != null
                && taskComponent.equals(builtInDesktopApp.componentName)) {
            return true;
        }
        for (LauncherApp desktopApp : builtInDesktopApps) {
            if (desktopApp != null && taskComponent.equals(desktopApp.componentName)) {
                return true;
            }
        }
        return false;
    }

    private boolean isSystemRecentsTask(String packageName, String componentName) {
        if (TextUtils.isEmpty(componentName)) {
            return false;
        }
        ComponentName taskComponent = ComponentName.unflattenFromString(componentName);
        if (taskComponent == null) {
            return false;
        }
        ComponentName configuredRecents = resolveSystemRecentsComponent();
        if (configuredRecents != null) {
            return configuredRecents.equals(taskComponent);
        }
        return isBuiltInDesktopPackage(packageName)
                && taskComponent.getClassName().endsWith("RecentsActivity");
    }

    private ComponentName resolveSystemRecentsComponent() {
        if (systemRecentsComponentResolved) {
            return systemRecentsComponent;
        }
        systemRecentsComponentResolved = true;
        try {
            Resources systemResources = Resources.getSystem();
            int resourceId = systemResources.getIdentifier(
                    "config_recentsComponentName", "string", "android");
            if (resourceId != 0) {
                systemRecentsComponent = ComponentName.unflattenFromString(
                        systemResources.getString(resourceId));
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "Unable to resolve system recents component: "
                    + e.getClass().getSimpleName());
        }
        return systemRecentsComponent;
    }

    private boolean shouldHideStatusBarForOneStep() {
        return !multiWindowMode || exitOneStepPending || !statusBarSpacingEnabled;
    }

    private synchronized Set<String> getRecordedSensorUidOverrides() {
        return settingsStore.getSensorUidOverrides();
    }

    private synchronized void recordSensorUidOverride(String packageName) {
        settingsStore.recordSensorUidOverride(packageName);
    }

    private synchronized void clearSensorUidOverrideRecord(String packageName) {
        settingsStore.clearSensorUidOverride(packageName);
    }

    @Override
    protected void onDestroy() {
        Log.d(TAG + "_LIFECYCLE", "onDestroy");
        activityDestroyed = true;
        if (directBootHome) {
            unregisterDirectBootUnlockReceiver();
            releaseDirectBootResources();
            super.onDestroy();
            return;
        }
        releaseDirectBootBridgePrewarmHost();
        if (performanceMonitorController != null) {
            performanceMonitorController.release();
            performanceMonitorController = null;
        }
        if (efficientLayoutController != null) {
            efficientLayoutController.dismissPage();
            efficientLayoutController = null;
        }
        layoutSessions.clear();
        hideWindowSwitcher();
        if (minimizedWindowDock != null) {
            minimizedWindowDock.release();
            minimizedWindowDock = null;
        }
        minimizedWindowDockControllers.clear();
        if (hostedFloatingFullscreenSlot >= 0) {
            exitHostedFloatingFullscreen("OneStep destroyed");
        }
        for (int i = 0; i < floatingWindowControllers.length; i++) {
            VirtualWindowController controller = floatingWindowControllers[i];
            if (controller != null) {
                controller.release();
                floatingWindowControllers[i] = null;
            }
        }
        visibleFloatingWindows = 0;
        focusedFloatingSlot = -1;
        topFloatingSlot = -1;
        if (imageDragSessionController != null) {
            imageDragSessionController.cancel();
            imageDragSessionController = null;
        }
        ImageDragBridgeRegistry.unregister(imageDragBridgeListener);
        removeMainPaneSwapWindow(true);
        if (floatingBallController != null) {
            floatingBallController.detach();
            floatingBallController = null;
        }
        if (sessionLogRecorder != null) {
            sessionLogRecorder.close();
            sessionLogRecorder = null;
        }
        MainActivity replacementActivity = defaultDisplayInstance.get();
        boolean supersededOnDefaultDisplay = replacementActivity != null
                && replacementActivity != this
                && !replacementActivity.activityDestroyed;
        if (replacementActivity == this) {
            defaultDisplayInstance.clear();
        }
        mainHandler.removeCallbacks(screenRecordingOverlayTicker);
        if (screenRecordingController != null) {
            screenRecordingController.shutdown();
            screenRecordingController = null;
        }
        stopDeviceBindingRepair();
        deviceBindingExecutor.shutdownNow();
        if (nonDefaultDisplayHomeRelay) {
            launcherIconExecutor.shutdownNow();
            imageDragIoExecutor.shutdownNow();
            mediaRootExecutor.shutdownNow();
            hookSettingsExecutor.shutdownNow();
            visualEffectExecutor.shutdownNow();
            wallpaperExecutor.shutdownNow();
            pipDockExecutor.shutdownNow();
            runningTaskExecutor.shutdownNow();
            releaseEmbeddedResources();
            super.onDestroy();
            return;
        }
        cancelScheduledHostedDisplayFocus();
        unregisterLauncherIconChangeReceiver();
        unregisterHostedOrientationRequestReceiver();
        unregisterImeModeHintReceiver();
        cancelWindowSurfaceAnimation();
        if (hostedDisplayRotationController != null) {
            hostedDisplayRotationController.close();
        }
        if (systemUiController != null) {
            systemUiController.close();
            systemUiController = null;
        }
        mainHandler.removeCallbacks(cornerTriggerPreviewHideRunnable);
        mainHandler.removeCallbacks(drainCrossAppRoutesRunnable);
        mainHandler.removeCallbacks(flushDeferredWindowSwitchWorkRunnable);
        mainHandler.removeCallbacks(showDesktopHomeRunnable);
        mainHandler.removeCallbacks(restoreOneStepHomeRunnable);
        mainHandler.removeCallbacks(clearBlockedDefaultRecentsRestoreRunnable);
        mainHandler.removeCallbacks(pipMonitorRunnable);
        mainHandler.removeCallbacks(pipDockBoundsUpdateRunnable);
        mainHandler.removeCallbacks(runningTaskMonitorRunnable);
        mainHandler.removeCallbacks(syncSideInputProtectionRunnable);
        cancelScheduledEmbeddedSlotRefresh();
        if (sideInputShieldController != null) {
            sideInputShieldController.release();
            sideInputShieldController = null;
        }
        windowSwitchAnimationCritical = false;
        deferredWindowSwitchUiWork = 0;
        pendingCrossAppRoutes.clear();
        pendingPreservedCallerRoutes.clear();
        routedLaunchIntents.clear();
        pauseMediaMonitoring();
        if (!supersededOnDefaultDisplay && (isFinishing() || exitOneStepPending)) {
            backgroundOpenedApps();
        }
        if (topPanelController != null) {
            topPanelController.close();
            topPanelController = null;
        }
        mediaRootExecutor.shutdownNow();
        hookSettingsExecutor.shutdownNow();
        launcherIconExecutor.shutdownNow();
        imageDragIoExecutor.shutdownNow();
        visualEffectExecutor.shutdownNow();
        wallpaperExecutor.shutdownNow();
        pipDockExecutor.shutdown();
        runningTaskExecutor.shutdownNow();
        if (supersededOnDefaultDisplay && !embeddedResourcesReleased) {
            Log.w(TAG, "Keep superseded virtual displays for "
                    + SUPERSEDED_DISPLAY_RELEASE_GRACE_MS
                    + "ms while Android completes the pending HOME dispatch");
            mainHandler.postDelayed(() -> releaseEmbeddedResources(true),
                    SUPERSEDED_DISPLAY_RELEASE_GRACE_MS);
        } else {
            releaseEmbeddedResources();
            if (!supersededOnDefaultDisplay) {
                DeviceUtil.releaseDevicesToDefaultDisplay();
                BaiduImeSwitcher.restoreOnExit(this);
            }
        }
        unregisterSystemBackCallback();
        super.onDestroy();
    }

    private void releaseEmbeddedResources() {
        releaseEmbeddedResources(false);
    }

    private void releaseEmbeddedResources(boolean supersededByReplacement) {
        if (embeddedResourcesReleased) {
            return;
        }
        embeddedResourcesReleased = true;
        for (EmbeddedAppHost host : embeddedHosts) {
            if (host != null) {
                if (supersededByReplacement && host instanceof RootVirtualDisplayHost) {
                    ((RootVirtualDisplayHost) host).releaseForActivityReplacement();
                } else {
                    host.release();
                }
            }
        }
        displayImePolicyExecutor.shutdownNow();
        try {
            sensorPolicyExecutor.shutdown();
        } catch (RuntimeException e) {
            sensorPolicyExecutor.shutdownNow();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_PICK_BACKGROUND && resultCode == RESULT_OK && data != null) {
            saveSelectedBackground(data.getData(), data.getFlags());
        }
    }

    private void exportSessionLog() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q
                && checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE},
                    REQUEST_EXPORT_LOG_STORAGE);
            return;
        }
        performSessionLogExport();
    }

    private void performSessionLogExport() {
        SessionLogRecorder recorder = sessionLogRecorder;
        if (recorder == null) {
            OneStepToast.makeText(this, "日志记录器未启动", Toast.LENGTH_SHORT).show();
            return;
        }
        boolean accepted = recorder.export(result -> mainHandler.post(() -> {
            if (activityDestroyed) {
                return;
            }
            String message = result.isSuccessful()
                    ? "日志已导出：Download/" + result.getFileName()
                    : "日志导出失败：" + result.getErrorMessage();
            OneStepToast.makeText(MainActivity.this, message, Toast.LENGTH_LONG).show();
        }));
        OneStepToast.makeText(this, accepted ? "正在导出日志…" : "日志正在导出",
                Toast.LENGTH_SHORT).show();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions,
            int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode != REQUEST_EXPORT_LOG_STORAGE) {
            return;
        }
        if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            performSessionLogExport();
        } else {
            OneStepToast.makeText(this, "未获得存储权限，无法导出日志", Toast.LENGTH_SHORT).show();
        }
    }

    @SuppressLint("GestureBackNavigation")
    @Override
    public void onBackPressed() {
        if (directBootHome || !fullHomeInitialized) {
            return;
        }
        handleSystemBack();
    }

    private boolean isCurrentUserUnlocked() {
        UserManager userManager = getSystemService(UserManager.class);
        return userManager == null || userManager.isUserUnlocked();
    }

    private void showDirectBootHome() {
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        Window directBootWindow = getWindow();
        directBootWindow.clearFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER);
        directBootWindow.setFormat(PixelFormat.OPAQUE);
        directBootWindow.setBackgroundDrawable(new ColorDrawable(Color.BLACK));
        directBootWindow.setStatusBarColor(Color.BLACK);
        directBootWindow.setNavigationBarColor(Color.BLACK);

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        directBootRootContainer = root;

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setGravity(Gravity.CENTER);
        content.setBackgroundColor(Color.BLACK);

        ImageView icon = new ImageView(this);
        icon.setImageResource(R.mipmap.ic_launcher);
        icon.setContentDescription(getString(R.string.app_name));
        int iconSize = dp(72);
        content.addView(icon, new LinearLayout.LayoutParams(iconSize, iconSize));

        TextView label = new TextView(this);
        label.setText(R.string.app_name);
        label.setTextColor(Color.WHITE);
        label.setGravity(Gravity.CENTER);
        setDpTextSize(label, 18f);
        LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        labelParams.topMargin = dp(16);
        content.addView(label, labelParams);
        root.addView(content, matchFrame());
        setContentView(root);
        root.post(this::prewarmDirectBootRootBridge);
    }

    private void prewarmDirectBootRootBridge() {
        if (!directBootHome || activityDestroyed || directBootBridgePrewarmHost != null) {
            return;
        }
        RootVirtualDisplayHost prewarmHost = new RootVirtualDisplayHost(
                this, this, 0, rootVirtualDisplayCallbacks, true);
        if (!prewarmHost.hasRootAccess()) {
            prewarmHost.release();
            return;
        }
        directBootBridgePrewarmHost = prewarmHost;
        prewarmHost.ensureRootInputBridgeStarted();
        ComponentName desktopComponent =
                OneStepSettingsStore.getDirectBootBuiltInDesktopComponent(this);
        if (desktopComponent != null) {
            try {
                LauncherApp desktopApp = new LauncherAppRepository(this)
                        .loadHomeApp(desktopComponent);
                if (desktopApp != null && directBootRootContainer != null) {
                    directBootPrewarmDesktopApp = desktopApp;
                    directBootRootContainer.addView(prewarmHost.getView(), 0, matchFrame());
                    prewarmHost.prepareDirectBootDisplay(desktopApp);
                }
            } catch (RuntimeException e) {
                Log.w(TAG, "Direct Boot desktop prelaunch unavailable", e);
            }
        }
        Log.i(TAG, "Prewarming root display bridge during Direct Boot: desktop="
                + (directBootPrewarmDesktopApp == null ? "none"
                : directBootPrewarmDesktopApp.componentKey()));
    }

    private void releaseDirectBootBridgePrewarmHost() {
        RootVirtualDisplayHost prewarmHost = directBootBridgePrewarmHost;
        LauncherApp prewarmDesktop = directBootPrewarmDesktopApp;
        directBootBridgePrewarmHost = null;
        directBootPrewarmDesktopApp = null;
        if (prewarmDesktop != null && windowApps[0] != null
                && prewarmDesktop.isSameInstance(windowApps[0])) {
            windowApps[0] = null;
        }
        if (prewarmHost != null) {
            prewarmHost.release();
        }
    }

    private void reconcileDirectBootPrewarmDesktop() {
        if (directBootBridgePrewarmHost == null) {
            return;
        }
        if (directBootPrewarmDesktopApp != null && builtInDesktopApp != null
                && directBootPrewarmDesktopApp.isSameInstance(builtInDesktopApp)) {
            return;
        }
        releaseDirectBootBridgePrewarmHost();
    }

    private void registerDirectBootUnlockReceiver() {
        if (directBootUnlockReceiverRegistered) {
            return;
        }
        IntentFilter filter = new IntentFilter(Intent.ACTION_USER_UNLOCKED);
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(directBootUnlockReceiver, filter, Context.RECEIVER_EXPORTED);
            } else {
                registerReceiver(directBootUnlockReceiver, filter);
            }
            directBootUnlockReceiverRegistered = true;
        } catch (RuntimeException e) {
            Log.w(TAG, "Unable to register Direct Boot unlock receiver", e);
        }
        if (isCurrentUserUnlocked()) {
            initializeFullHomeAfterDirectBootUnlock();
        }
    }

    private void unregisterDirectBootUnlockReceiver() {
        if (!directBootUnlockReceiverRegistered) {
            return;
        }
        try {
            unregisterReceiver(directBootUnlockReceiver);
        } catch (RuntimeException ignored) {
        }
        directBootUnlockReceiverRegistered = false;
    }

    private void initializeFullHomeAfterDirectBootUnlock() {
        if (!directBootHome || directBootInitializationRequested || activityDestroyed
                || !isCurrentUserUnlocked()) {
            return;
        }
        directBootInitializationRequested = true;
        unregisterDirectBootUnlockReceiver();
        Log.i(TAG, "User unlocked; initializing full OneStep HOME in place");
        mainHandler.post(() -> {
            if (!activityDestroyed && directBootHome) {
                initializeFullHome();
            }
        });
    }

    private void releaseDirectBootResources() {
        releaseDirectBootBridgePrewarmHost();
        mainHandler.removeCallbacksAndMessages(null);
        mediaRootExecutor.shutdownNow();
        hookSettingsExecutor.shutdownNow();
        displayImePolicyExecutor.shutdownNow();
        sensorPolicyExecutor.shutdownNow();
        visualEffectExecutor.shutdownNow();
        wallpaperExecutor.shutdownNow();
        pipDockExecutor.shutdownNow();
        runningTaskExecutor.shutdownNow();
        launcherIconExecutor.shutdownNow();
        imageDragIoExecutor.shutdownNow();
    }

    private void registerSystemBackCallback() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || systemBackCallback != null) {
            return;
        }
        systemBackCallback = this::handleSystemBack;
        getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, systemBackCallback);
    }

    private void unregisterSystemBackCallback() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || systemBackCallback == null) {
            return;
        }
        try {
            getOnBackInvokedDispatcher().unregisterOnBackInvokedCallback(systemBackCallback);
        } catch (IllegalArgumentException ignored) {
        }
        systemBackCallback = null;
    }

    @SuppressLint("MissingPermission")
    private View createDesktop() {
        FrameLayout root = new FrameLayout(this);
        rootContainer = root;
        root.setBackground(makeWallpaperFallback());
        try {
            root.setBackground(WallpaperManager.getInstance(this).getDrawable());
        } catch (RuntimeException ignored) {
            root.setBackground(makeWallpaperFallback());
        }

        oneStepBackgroundView = new BlurredBackgroundView(
                this,
                visualEffectExecutor,
                this::loadCurrentListBackgroundDrawable,
                () -> windowSwitchAnimationCritical,
                () -> activityDestroyed,
                this::invalidateWindowPlaceholderBackgrounds);
        root.addView(oneStepBackgroundView, matchFrame());

        workspace = new FrameLayout(this);
        workspace.setBackgroundColor(Color.TRANSPARENT);
        workspace.setClipChildren(true);
        workspace.setClipToPadding(true);
        workspace.addOnLayoutChangeListener((view, left, top, right, bottom,
                                             oldLeft, oldTop, oldRight, oldBottom) -> {
            int width = right - left;
            int height = bottom - top;
            int oldWidth = oldRight - oldLeft;
            int oldHeight = oldBottom - oldTop;
            if (activityDestroyed || oldWidth <= 0 || oldHeight <= 0
                    || width <= 0 || height <= 0
                    || (width == oldWidth && height == oldHeight)) {
                return;
            }
            view.post(() -> {
                if (!activityDestroyed && view == workspace
                        && view.getWidth() == width && view.getHeight() == height) {
                    applyWindowLayout(false);
                }
            });
        });
        root.addView(workspace, matchFrame());

        // Aspect-locked slot frames can leave workspace space around the panes; let the
        // shared wallpaper background show through instead of painting black bars there.
        screenContainerBackground = new View(this);
        screenContainerBackground.setBackgroundColor(Color.TRANSPARENT);
        workspace.addView(screenContainerBackground, matchFrame());

        topChromeContainer = new FrameLayout(this);
        topChromeContent = new LinearLayout(this);
        topChromeContent.setOrientation(LinearLayout.VERTICAL);
        topChromeContent.setPadding(0, getStatusBarSpacingHeight(), 0, 0);
        topChromeContainer.addView(topChromeContent, matchFrame());
        topChromeContent.addView(createTopMediaArea(), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, getTopMediaAreaHeight()));
        topChromeContent.addView(createTopNavigationBar(), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, getTopNavHeight()));
        topChromeContent.addView(createTopAppStrip(), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                topAppListVisible ? getTopAppStripHeight() : 0));
        FrameLayout.LayoutParams topChromeLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, getTopChromeHeight(), Gravity.TOP);
        root.addView(topChromeContainer, topChromeLp);

        activeMainSlot = 0;
        firstMainSlot = activeMainSlot;
        dualMainLayout = shouldUseDualMainLayout(getResources().getConfiguration());
        secondMainSlot = dualMainLayout ? 1 : -1;
        multiWindowMode = false;
        initializeSideSlotOrder();

        for (int i = 0; i < MAX_WINDOWS; i++) {
            final int slot = i;
            windowViews[i] = new OneStepWindowView(
                    this, i == activeMainSlot, makeWindowPlaceholderBorder(), windowViewCallbacks);
            windowViews[i].setMainWindowMode(isMainPaneSlot(i));
            windowViews[i].setOnClickListener(v -> {
                if (isMainPaneSlot(slot)) {
                    activateMainPane(slot, true);
                } else {
                    handleSideSlotClick(slot);
                }
            });
            windowViews[i].setOnLongClickListener(v -> {
                if (isMainPaneSlot(slot)) {
                    activateMainPane(slot, true);
                    syncEmbeddedSlot(slot);
                } else {
                    swapWithMain(slot);
                }
                return true;
            });
        }

        mainPaneSwapControl = createMainPaneSwapControl();
        mainPaneSwapWindowManager = getWindowManager();

        setTopChromeVisible(false, false);
        applyWindowLayout(false);
        addCornerTriggers(root);
        floatingBallController = createFloatingBallController();
        floatingBallController.setWindowLaunchEnabled(windowLaunchEnabled);
        floatingBallController.attach();
        return root;
    }

    private void initializeSideSlotOrder() {
        sideSlotOrder.clear();
        for (int slot = 0; slot < MAX_WINDOWS; slot++) {
            if (!isMainPaneSlot(slot)) {
                sideSlotOrder.add(slot);
            }
        }
    }

    private void applyWindowLayout(boolean animate) {
        applyWindowLayout(animate, null);
    }

    private void applyWindowLayout(boolean animate, Runnable onAnimationFinished) {
        applyWindowLayout(animate, onAnimationFinished, true);
    }

    private void applyWindowLayout(boolean animate, Runnable onAnimationFinished,
                                   boolean allowSurfaceLayerAnimation) {
        if (workspace == null) {
            return;
        }
        if (workspace.getWidth() == 0 || workspace.getHeight() == 0) {
            workspace.post(() -> applyWindowLayout(false, onAnimationFinished));
            return;
        }
        if (animate && floatingBallController != null) {
            floatingBallController.collapse();
        }

        Rect[] targetRects = calculateWindowRects();
        suspendWindowInputRouting();
        updateScreenContainerBackground();
        ensureWindowChildren();
        updateMainPaneSwapControl(targetRects);

        for (int slot = 0; slot < MAX_WINDOWS; slot++) {
            boolean visible = isWindowSlotEnabled(slot) && !embeddedSlotClosing[slot];
            windowViews[slot].setVisibility(visible ? View.VISIBLE : View.INVISIBLE);
            windowViews[slot].setMainWindowMode(isMainPaneSlot(slot));
        }

        Runnable layoutFinished = () -> {
            restoreWindowInputRoutingAfterLayout();
            configureMainDesktopHomeViewports();
            keepMainPaneSwapControlOnTop();
            if (onAnimationFinished != null) {
                onAnimationFinished.run();
            } else {
                refreshAllEmbeddedSlotLayouts();
            }
            scheduleEmbeddedSlotRefresh();
        };

        if (!animate || !hasLaidOutWindowFrames()) {
            cancelWindowSurfaceAnimation();
            for (int slot = 0; slot < MAX_WINDOWS; slot++) {
                setWindowFrame(windowViews[slot], targetRects[slot]);
                resetWindowTransform(windowViews[slot]);
            }
            applyWindowZOrder();
            layoutFinished.run();
            return;
        }

        animateWindowFrames(targetRects, layoutFinished, allowSurfaceLayerAnimation);
    }

    private void configureDesktopHomeViewport(OneStepWindowView windowView) {
        if (windowView == null || workspace == null) {
            return;
        }
        int viewportWidth = workspace.getWidth();
        int viewportHeight = workspace.getHeight();
        if (viewportWidth <= 0 || viewportHeight <= 0) {
            return;
        }
        windowView.updateDesktopHomeViewport(viewportWidth, viewportHeight);
    }

    private void configureMainDesktopHomeViewports() {
        configureDesktopHomeViewport(windowViews[activeMainSlot]);
        int otherMainSlot = getOtherMainSlot(activeMainSlot);
        if (otherMainSlot >= 0) {
            configureDesktopHomeViewport(windowViews[otherMainSlot]);
        }
    }

    private void ensureWindowChildren() {
        for (int slot = 0; slot < MAX_WINDOWS; slot++) {
            OneStepWindowView windowView = windowViews[slot];
            if (windowView.getParent() != workspace) {
                ViewParent parent = windowView.getParent();
                if (parent instanceof ViewGroup) {
                    ((ViewGroup) parent).removeView(windowView);
                }
                workspace.addView(windowView);
            }
        }
    }

    private void updateScreenContainerBackground() {
        if (screenContainerBackground == null) {
            return;
        }
        int topMargin = multiWindowMode ? getTopChromeHeight() : 0;
        FrameLayout.LayoutParams layoutParams =
                (FrameLayout.LayoutParams) screenContainerBackground.getLayoutParams();
        if (layoutParams.topMargin == topMargin) {
            return;
        }
        layoutParams.topMargin = topMargin;
        screenContainerBackground.setLayoutParams(layoutParams);
    }

    private Rect[] calculateWindowRects() {
        int layoutFirstMainSlot = firstMainSlot;
        int layoutSecondMainSlot = secondMainSlot;
        if (mainPanesSwapped && secondMainSlot >= 0) {
            layoutFirstMainSlot = secondMainSlot;
            layoutSecondMainSlot = firstMainSlot;
        }
        updateSideWindowCountFromLayout();
        return WindowLayoutCalculator.calculate(
                MAX_WINDOWS,
                workspace.getWidth(),
                workspace.getHeight(),
                dp(2),
                getTopChromeHeight(),
                multiWindowMode,
                verticalWindowLayout,
                activeMainSlot,
                layoutFirstMainSlot,
                layoutSecondMainSlot,
                sideSlotOrder,
                getVisibleSideWindowCount(),
                mainOnLeft,
                dp(3),
                getHostDisplayAspectRatio());
    }

    /**
     * Side slot count is no longer user-configurable: every slot renders at the host display
     * resolution, so the number of previews that fit completely is a function of the current
     * workspace and display aspect ratio.
     */
    private void updateSideWindowCountFromLayout() {
        if (workspace == null) {
            return;
        }
        int width = workspace.getWidth();
        int height = workspace.getHeight();
        if (width <= 0 || height <= 0) {
            return;
        }
        int count = WindowLayoutCalculator.calculateSideSlotCount(
                width,
                height,
                getTopChromeHeight(),
                verticalWindowLayout,
                getHostDisplayAspectRatio(),
                dp(2),
                MAX_SIDE_WINDOWS,
                sideSlotOrder.size());
        sideWindowCount = Math.max(0, count);
    }

    /**
     * Aspect ratio of the display that hosts this activity. It matches the resolution every
     * slot's virtual display is created with, so slot frames that keep this ratio render the
     * remote app at 1:1 with no distortion and no letterbox bars.
     */
    private float getHostDisplayAspectRatio() {
        DisplayMetrics metrics = getResources().getDisplayMetrics();
        if (metrics.widthPixels > 0 && metrics.heightPixels > 0) {
            return metrics.widthPixels / (float) metrics.heightPixels;
        }
        return 1f;
    }

    private ImageView createMainPaneSwapControl() {
        ImageView control = new ImageView(this);
        control.setImageResource(R.drawable.main_pane_swap);
        control.setPadding(
                dp(MAIN_PANE_SWAP_ICON_HORIZONTAL_PADDING_DP),
                dp(MAIN_PANE_SWAP_ICON_VERTICAL_PADDING_DP),
                dp(MAIN_PANE_SWAP_ICON_HORIZONTAL_PADDING_DP),
                dp(MAIN_PANE_SWAP_ICON_VERTICAL_PADDING_DP));
        control.setScaleType(ImageView.ScaleType.FIT_CENTER);
        control.setContentDescription("交换两个主屏幕");
        control.setClickable(true);
        control.setFocusable(true);
        control.setElevation(dp(32));
        control.setTranslationZ(dp(32));

        GradientDrawable background = new GradientDrawable();
        background.setShape(GradientDrawable.RECTANGLE);
        background.setCornerRadius(dp(MAIN_PANE_SWAP_BUTTON_WIDTH_DP / 2f));
        background.setColor(0xe629332e);
        background.setStroke(dp(1), 0xb3ffffff);
        control.setBackground(new RippleDrawable(
                ColorStateList.valueOf(0x40ffffff), background, null));
        control.setVisibility(View.GONE);
        control.setOnClickListener(v -> swapMainPanePositions());
        return control;
    }

    private void updateMainPaneSwapControl(Rect[] targetRects) {
        if (mainPaneSwapControl == null) {
            return;
        }
        boolean visible = dualMainLayout && multiWindowMode
                && firstMainSlot >= 0 && secondMainSlot >= 0
                && firstMainSlot < targetRects.length && secondMainSlot < targetRects.length;
        if (!visible) {
            removeMainPaneSwapWindow(false);
            return;
        }

        Rect firstRect = targetRects[firstMainSlot];
        Rect secondRect = targetRects[secondMainSlot];
        Rect leftRect = firstRect.left <= secondRect.left ? firstRect : secondRect;
        Rect rightRect = leftRect == firstRect ? secondRect : firstRect;
        int centerX = (leftRect.right + rightRect.left) / 2;
        int overlapTop = Math.max(leftRect.top, rightRect.top);
        int overlapBottom = Math.min(leftRect.bottom, rightRect.bottom);
        int centerY = (overlapTop + overlapBottom) / 2;
        int buttonWidth = dp(MAIN_PANE_SWAP_BUTTON_WIDTH_DP);
        int buttonHeight = dp(MAIN_PANE_SWAP_BUTTON_HEIGHT_DP);
        int[] workspaceLocation = new int[2];
        workspace.getLocationOnScreen(workspaceLocation);
        showOrUpdateMainPaneSwapWindow(
                workspaceLocation[0] + centerX - buttonWidth / 2,
                workspaceLocation[1] + centerY - buttonHeight / 2,
                buttonWidth,
                buttonHeight);
    }

    private void showOrUpdateMainPaneSwapWindow(
            int left, int top, int width, int height) {
        if (activityDestroyed || rootContainer == null || mainPaneSwapControl == null) {
            return;
        }
        View decorView = getWindow().getDecorView();
        if (!rootContainer.isAttachedToWindow() || decorView.getWindowToken() == null) {
            rootContainer.post(() -> {
                if (!activityDestroyed) {
                    applyWindowLayout(false);
                }
            });
            return;
        }

        if (mainPaneSwapWindowLayoutParams == null) {
            mainPaneSwapWindowLayoutParams = new WindowManager.LayoutParams(
                    width,
                    height,
                    WindowManager.LayoutParams.TYPE_APPLICATION_PANEL,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                            | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                    PixelFormat.TRANSLUCENT);
            mainPaneSwapWindowLayoutParams.gravity = Gravity.TOP | Gravity.START;
            mainPaneSwapWindowLayoutParams.setTitle("OneStep main pane swap");
        }
        mainPaneSwapWindowLayoutParams.token = decorView.getWindowToken();
        mainPaneSwapWindowLayoutParams.x = left;
        mainPaneSwapWindowLayoutParams.y = top;
        mainPaneSwapWindowLayoutParams.width = width;
        mainPaneSwapWindowLayoutParams.height = height;
        mainPaneSwapControl.setVisibility(View.VISIBLE);

        try {
            if (mainPaneSwapWindowAttached) {
                mainPaneSwapWindowManager.updateViewLayout(
                        mainPaneSwapControl, mainPaneSwapWindowLayoutParams);
            } else {
                mainPaneSwapWindowManager.addView(
                        mainPaneSwapControl, mainPaneSwapWindowLayoutParams);
                mainPaneSwapWindowAttached = true;
            }
        } catch (WindowManager.BadTokenException | IllegalArgumentException e) {
            mainPaneSwapWindowAttached = false;
            mainPaneSwapControl.setVisibility(View.GONE);
            Log.w(TAG, "Unable to attach main pane swap window: "
                    + e.getClass().getSimpleName());
        }
    }

    private void removeMainPaneSwapWindow(boolean immediate) {
        if (!mainPaneSwapWindowAttached || mainPaneSwapWindowManager == null
                || mainPaneSwapControl == null) {
            return;
        }
        try {
            if (immediate) {
                mainPaneSwapWindowManager.removeViewImmediate(mainPaneSwapControl);
            } else {
                mainPaneSwapWindowManager.removeView(mainPaneSwapControl);
            }
        } catch (IllegalArgumentException ignored) {
        }
        mainPaneSwapWindowAttached = false;
        mainPaneSwapControl.setVisibility(View.GONE);
    }

    private void keepMainPaneSwapControlOnTop() {
        if (mainPaneSwapWindowAttached && mainPaneSwapControl != null) {
            mainPaneSwapControl.invalidate();
        }
    }

    private void swapMainPanePositions() {
        if (!dualMainLayout || !multiWindowMode || secondMainSlot < 0
                || exitOneStepPending || isWindowAnimationRunning()) {
            return;
        }
        mainPanesSwapped = !mainPanesSwapped;
        applyWindowLayout(true, null, false);
    }

    private boolean hasLaidOutWindowFrames() {
        for (int slot = 0; slot < MAX_WINDOWS; slot++) {
            if (!isWindowSlotEnabled(slot)) {
                continue;
            }
            OneStepWindowView windowView = windowViews[slot];
            if (windowView.getWidth() <= 0 || windowView.getHeight() <= 0) {
                return false;
            }
        }
        return true;
    }

    private void animateWindowFrames(Rect[] targetRects, Runnable onAnimationFinished,
                                     boolean allowSurfaceLayerAnimation) {
        windowAnimationController.animate(
                targetRects, onAnimationFinished,
                allowSurfaceLayerAnimation && !mainPaneSwapWindowAttached);
    }

    private void cancelWindowSurfaceAnimation() {
        if (windowAnimationController != null) {
            windowAnimationController.cancelAndReset();
        }
    }

    private boolean isWindowAnimationRunning() {
        return windowAnimationController != null && windowAnimationController.isRunning();
    }

    private void beginWindowSwitchAnimationCriticalSection() {
        mainHandler.removeCallbacks(flushDeferredWindowSwitchWorkRunnable);
        windowSwitchAnimationCritical = true;
    }

    private void startDeviceBindingRepair() {
        publishBaiduImeEnhanceState(true);
        if (deviceBindingRepairActive) {
            return;
        }
        deviceBindingRepairActive = true;
        BaiduImeSwitcher.activateOnStart(this);
        registerInputDeviceListener();
        mainHandler.removeCallbacks(deviceBindingRepairRunnable);
        mainHandler.postDelayed(deviceBindingRepairRunnable, DEVICE_BINDING_REPAIR_INTERVAL_MS);
    }

    private void stopDeviceBindingRepair() {
        deviceBindingRepairActive = false;
        publishBaiduImeEnhanceState(false);
        mainHandler.removeCallbacks(deviceBindingRepairRunnable);
        unregisterInputDeviceListener();
    }

    private boolean isHostDisplayPortrait() {
        try {
            android.view.Display display = getWindowManager().getDefaultDisplay();
            if (display == null) {
                return false;
            }
            android.util.DisplayMetrics dm = new android.util.DisplayMetrics();
            display.getRealMetrics(dm);
            return dm.heightPixels > dm.widthPixels;
        } catch (RuntimeException error) {
            android.content.res.Configuration config = getResources().getConfiguration();
            return config.screenHeightDp > config.screenWidthDp;
        }
    }

    private void publishBaiduImeEnhanceState(boolean active) {
        final int hostDisplayId = active ? getActivityDisplayId() : -1;
        final boolean hostPortrait = active && isHostDisplayPortrait();
        final String command = "settings put global "
                + BaiduImeHook.ACTIVE_GLOBAL_KEY + " " + (active ? 1 : 0)
                + "; settings put global " + BaiduImeHook.HOST_DISPLAY_GLOBAL_KEY
                + " " + hostDisplayId
                + "; settings put global " + BaiduImeHook.HOST_PORTRAIT_GLOBAL_KEY
                + " " + (hostPortrait ? 1 : 0);
        Thread thread = new Thread(() -> {
            try {
                persistentRootShell.run(command, 5);
            } catch (Throwable error) {
                Log.w(TAG, "publish Baidu IME enhance state failed", error);
            }
        }, "onestep-baidu-ime-state");
        thread.setDaemon(true);
        thread.start();
    }

    private void registerInputDeviceListener() {
        if (inputDeviceListenerRegistered) {
            return;
        }
        try {
            InputManager inputManager = (InputManager) getSystemService(Context.INPUT_SERVICE);
            if (inputManager == null) {
                return;
            }
            inputManager.registerInputDeviceListener(inputDeviceListener, mainHandler);
            inputDeviceListenerRegistered = true;
        } catch (RuntimeException error) {
            Log.w(TAG, "注册输入设备监听失败: " + error.getMessage());
        }
    }

    private void unregisterInputDeviceListener() {
        if (!inputDeviceListenerRegistered) {
            return;
        }
        inputDeviceListenerRegistered = false;
        try {
            InputManager inputManager = (InputManager) getSystemService(Context.INPUT_SERVICE);
            if (inputManager != null) {
                inputManager.unregisterInputDeviceListener(inputDeviceListener);
            }
        } catch (RuntimeException ignored) {
        }
    }

    private void scheduleImmediateDeviceBindingRepair() {
        if (!deviceBindingRepairActive || activityDestroyed) {
            return;
        }
        mainHandler.removeCallbacks(deviceBindingRepairRunnable);
        mainHandler.postDelayed(deviceBindingRepairRunnable, 0L);
    }

    private void runDeviceBindingRepair() {
        if (!deviceBindingRepairActive || activityDestroyed) {
            return;
        }
        final int displayId = getActivityDisplayId();
        final int keyboardTarget = DeviceUtil.getExpectedKeyboardDisplayId();
        final int expectedMouseTarget = DeviceUtil.getExpectedMouseDisplayId();
        final boolean forceMouseBinding = expectedMouseTarget >= 0;
        final int mouseTarget = forceMouseBinding
                ? expectedMouseTarget
                : (displayId > Display.DEFAULT_DISPLAY ? displayId : -1);
        if (keyboardTarget > Display.DEFAULT_DISPLAY
                || mouseTarget > Display.DEFAULT_DISPLAY) {
            try {
                deviceBindingExecutor.execute(() ->
                        DeviceUtil.repairDevicesIfOnDefaultDisplay(
                                keyboardTarget, mouseTarget, forceMouseBinding));
            } catch (RuntimeException ignored) {
            }
        }
        if (displayId > Display.DEFAULT_DISPLAY) {
            if (DeviceUtil.isPhysicalExternalDisplayId(displayId)) {
                scheduleExternalTouchRecovery(displayId);
            }
        } else {
            externalTouchRecoveryDisplayId = -1;
            externalTouchRecoveryBackoffMs = 0L;
            lastExternalTouchRecoveryUptime = 0L;
            externalTouchRecoveryAttempts = 0;
            externalTouchRecoverySuspended = false;
        }
        mainHandler.postDelayed(deviceBindingRepairRunnable, DEVICE_BINDING_REPAIR_INTERVAL_MS);
    }

    /**
     * Android 16/17: a USB-C one-cable monitor can leave the port reporting
     * data_role=host while its USB hub/touch digitizer is never enumerated on the host
     * bus, so no external touchscreen input device exists and the external screen does
     * not respond to touch. Force a USB data-role re-negotiation through the root shell
     * (same effect as replugging the cable), but only when the USB host bus has no
     * enumerated device at all; if USB devices (e.g. a dock hub) are already present a
     * role reset only cycles the dock and makes the external screen flash black, so the
     * recovery suspends itself until the touchscreen or display changes.
     */
    private void scheduleExternalTouchRecovery(int displayId) {
        if (externalTouchRecoveryInFlight) {
            return;
        }
        if (externalTouchRecoveryDisplayId != displayId) {
            externalTouchRecoveryDisplayId = displayId;
            externalTouchRecoveryBackoffMs = 0L;
            lastExternalTouchRecoveryUptime = 0L;
            externalTouchRecoveryAttempts = 0;
            externalTouchRecoverySuspended = false;
        }
        long now = SystemClock.uptimeMillis();
        long delayMs = externalTouchRecoveryBackoffMs <= 0L
                ? EXTERNAL_TOUCH_RECOVERY_FIRST_DELAY_MS
                : externalTouchRecoveryBackoffMs;
        if (lastExternalTouchRecoveryUptime != 0L
                && now - lastExternalTouchRecoveryUptime < delayMs) {
            return;
        }
        externalTouchRecoveryInFlight = true;
        try {
            deviceBindingExecutor.execute(() -> {
                try {
                    long checkTime = SystemClock.uptimeMillis();
                    if (DeviceUtil.hasExternalTouchscreenDevice()) {
                        externalTouchRecoveryBackoffMs = 0L;
                        externalTouchRecoveryAttempts = 0;
                        externalTouchRecoverySuspended = false;
                        lastExternalTouchRecoveryUptime = checkTime;
                        return;
                    }
                    if (externalTouchRecoverySuspended) {
                        lastExternalTouchRecoveryUptime = checkTime;
                        return;
                    }
                    ShellCommandResult result = persistentRootShell.run(
                            DeviceUtil.buildUsbHostRoleResetCommand(), 8);
                    Log.i(TAG, "外接触摸恢复: USB 角色重置 display=" + displayId
                            + " exit=" + result.exitCode
                            + (TextUtils.isEmpty(result.output)
                            ? "" : " output=" + result.output));
                    lastExternalTouchRecoveryUptime = SystemClock.uptimeMillis();
                    if (result.output != null
                            && result.output.contains(DeviceUtil.USB_ROLE_RESET_SKIPPED)) {
                        // Something is already enumerated on the USB host bus; resetting
                        // the data role would only cycle the dock (external screen black
                        // flash) without helping. Stop until the bus/display changes.
                        externalTouchRecoverySuspended = true;
                        return;
                    }
                    externalTouchRecoveryAttempts++;
                    if (externalTouchRecoveryAttempts >= EXTERNAL_TOUCH_RECOVERY_MAX_ATTEMPTS) {
                        externalTouchRecoverySuspended = true;
                        return;
                    }
                    externalTouchRecoveryBackoffMs = externalTouchRecoveryBackoffMs <= 0L
                            ? EXTERNAL_TOUCH_RECOVERY_MIN_BACKOFF_MS
                            : Math.min(EXTERNAL_TOUCH_RECOVERY_MAX_BACKOFF_MS,
                            externalTouchRecoveryBackoffMs * 2);
                } catch (RuntimeException error) {
                    Log.w(TAG, "外接触摸恢复失败: " + error.getMessage());
                    lastExternalTouchRecoveryUptime = SystemClock.uptimeMillis();
                } finally {
                    externalTouchRecoveryInFlight = false;
                }
            });
        } catch (RuntimeException error) {
            externalTouchRecoveryInFlight = false;
        }
    }

    private void scheduleDeferredWindowSwitchWorkFlush() {
        mainHandler.removeCallbacks(flushDeferredWindowSwitchWorkRunnable);
        mainHandler.postDelayed(flushDeferredWindowSwitchWorkRunnable,
                POST_ANIMATION_NON_CRITICAL_WORK_DELAY_MS);
    }

    private boolean deferWindowSwitchUiWork(int workFlags) {
        if (!windowSwitchAnimationCritical) {
            return false;
        }
        deferredWindowSwitchUiWork |= workFlags;
        return true;
    }

    private void flushDeferredWindowSwitchWork() {
        if (activityDestroyed) {
            windowSwitchAnimationCritical = false;
            deferredWindowSwitchUiWork = 0;
            return;
        }
        if (isWindowAnimationRunning()) {
            scheduleDeferredWindowSwitchWorkFlush();
            return;
        }
        windowSwitchAnimationCritical = false;
        int workFlags = deferredWindowSwitchUiWork;
        deferredWindowSwitchUiWork = 0;

        if ((workFlags & DEFERRED_MEDIA_SESSION_REFRESH) != 0) {
            refreshActiveMediaController();
        } else if ((workFlags & DEFERRED_MEDIA_UI_REFRESH) != 0) {
            updateMediaUi();
        } else if ((workFlags & DEFERRED_PLAYLIST_REFRESH) != 0) {
            updatePlaylistPanel();
        }
        if ((workFlags & DEFERRED_TOP_COMPONENT_REFRESH) != 0) {
            refreshTopStatusComponents();
        }
    }

    private void applyWindowZOrder() {
        for (int slot : sideSlotOrder) {
            if (!isWindowSlotEnabled(slot)) {
                continue;
            }
            OneStepWindowView sideView = windowViews[slot];
            sideView.setElevation(0f);
            sideView.setTranslationZ(0f);
            sideView.setZ(0f);
            sideView.bringToFront();
        }
        int otherMainSlot = getOtherMainSlot(activeMainSlot);
        if (otherMainSlot >= 0) {
            OneStepWindowView otherMainView = windowViews[otherMainSlot];
            otherMainView.setElevation(dp(4));
            otherMainView.setTranslationZ(dp(4));
            otherMainView.setZ(dp(8));
            otherMainView.bringToFront();
        }
        OneStepWindowView activeMainView = windowViews[activeMainSlot];
        activeMainView.setElevation(dp(8));
        activeMainView.setTranslationZ(dp(8));
        activeMainView.setZ(dp(16));
        activeMainView.bringToFront();
        keepMainPaneSwapControlOnTop();
        workspace.invalidate();
    }

    private int getVisibleSideWindowCount() {
        return Math.min(sideWindowCount, sideSlotOrder.size());
    }

    private int getEnabledWindowCount() {
        return (secondMainSlot >= 0 ? 2 : 1) + getVisibleSideWindowCount();
    }

    private boolean isWindowSlotEnabled(int slot) {
        if (slot >= LAYOUT_APP_SLOT_BASE && slot < SLOT_CAPACITY) {
            return true;
        }
        if (isFloatingWindowSlot(slot)) {
            return true;
        }
        if (isMainPaneSlot(slot)) {
            return true;
        }
        int sideIndex = sideSlotOrder.indexOf(slot);
        return sideIndex >= 0 && sideIndex < getVisibleSideWindowCount();
    }

    private void configureWindowPivot(View view, Rect currentRect, Rect targetRect) {
        if (targetRect.left == 0 && currentRect.left == 0) {
            view.setPivotX(0);
        } else if (targetRect.right == workspace.getWidth()
                && currentRect.right == workspace.getWidth()) {
            view.setPivotX(currentRect.width());
        } else {
            view.setPivotX(currentRect.width() / 2f);
        }

        if (targetRect.top == 0 && currentRect.top == 0) {
            view.setPivotY(0);
        } else if (targetRect.bottom == workspace.getHeight()
                && currentRect.bottom == workspace.getHeight()) {
            view.setPivotY(currentRect.height());
        } else {
            view.setPivotY(currentRect.height() / 2f);
        }
    }

    private float calculateTranslationX(View view, Rect currentRect, Rect targetRect,
                                        float targetScaleX) {
        return targetRect.left - currentRect.left
                - view.getPivotX() * (1f - targetScaleX);
    }

    private float calculateTranslationY(View view, Rect currentRect, Rect targetRect,
                                        float targetScaleY) {
        return targetRect.top - currentRect.top
                - view.getPivotY() * (1f - targetScaleY);
    }

    private Rect getWindowFrame(View view) {
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) view.getLayoutParams();
        return new Rect(lp.leftMargin, lp.topMargin,
                lp.leftMargin + Math.max(1, lp.width),
                lp.topMargin + Math.max(1, lp.height));
    }

    private void setWindowFrame(View view, Rect rect) {
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) view.getLayoutParams();
        if (lp == null) {
            lp = new FrameLayout.LayoutParams(rect.width(), rect.height());
        }
        if (lp.width == rect.width() && lp.height == rect.height()
                && lp.leftMargin == rect.left && lp.topMargin == rect.top) {
            return;
        }
        lp.width = rect.width();
        lp.height = rect.height();
        lp.leftMargin = rect.left;
        lp.topMargin = rect.top;
        view.setLayoutParams(lp);
    }

    private void resetWindowTransform(View view) {
        view.animate().cancel();
        view.setTranslationX(0);
        view.setTranslationY(0);
        view.setScaleX(1f);
        view.setScaleY(1f);
    }

    private int getTopChromeHeight() {
        return getStatusBarSpacingHeight() + getTopMediaAreaHeight()
                + getTopNavHeight() + (topAppListVisible ? getTopAppStripHeight() : 0);
    }

    private void setTopChromeVisible(boolean visible, boolean animate) {
        if (topChromeContainer == null) {
            return;
        }
        int chromeHeight = Math.max(1, getTopChromeHeight());
        topChromeContent.setPadding(0, getStatusBarSpacingHeight(), 0, 0);
        ViewGroup.LayoutParams layoutParams = topChromeContainer.getLayoutParams();
        if (layoutParams != null && layoutParams.height != chromeHeight) {
            layoutParams.height = chromeHeight;
            topChromeContainer.setLayoutParams(layoutParams);
        }
        topChromeContainer.animate().cancel();
        if (visible) {
            topChromeContainer.setVisibility(View.VISIBLE);
            if (!animate) {
                topChromeContainer.setTranslationY(0f);
                schedulePipDockBoundsUpdate();
                return;
            }
            topChromeContainer.setTranslationY(-chromeHeight);
            topChromeContainer.animate()
                    .translationY(0f)
                    .setDuration(WINDOW_FRAME_SWITCH_ANIMATION_MS)
                    .setInterpolator(new AccelerateDecelerateInterpolator())
                    .withEndAction(this::schedulePipDockBoundsUpdate)
                    .start();
            return;
        }
        if (!animate) {
            topChromeContainer.setTranslationY(-chromeHeight);
            topChromeContainer.setVisibility(View.GONE);
            return;
        }
        topChromeContainer.animate()
                .translationY(-chromeHeight)
                .setDuration(WINDOW_FRAME_SWITCH_ANIMATION_MS)
                .setInterpolator(new AccelerateDecelerateInterpolator())
                .withEndAction(() -> topChromeContainer.setVisibility(View.GONE))
                .start();
    }

    private void rebuildTopChromeContent() {
        if (topChromeContainer == null || topChromeContent == null) {
            return;
        }
        shortcutViews.clear();
        topChromeContent.removeAllViews();
        topChromeContent.setPadding(0, getStatusBarSpacingHeight(), 0, 0);
        topChromeContent.addView(createTopMediaArea(), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, getTopMediaAreaHeight()));
        topChromeContent.addView(createTopNavigationBar(), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, getTopNavHeight()));
        topChromeContent.addView(createTopAppStrip(), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                topAppListVisible ? getTopAppStripHeight() : 0));

        ViewGroup.LayoutParams rawLp = topChromeContainer.getLayoutParams();
        if (rawLp != null && rawLp.height != getTopChromeHeight()) {
            rawLp.height = getTopChromeHeight();
            topChromeContainer.setLayoutParams(rawLp);
        }
        topChromeContainer.setTranslationY(multiWindowMode ? 0f : -getTopChromeHeight());
        rebuildDesktopHomeViews();
        updateShortcutAppStatuses();
        requestRunningTaskStatusRefresh();
        applyWindowLayout(false);
        scheduleEmbeddedSlotRefresh();
    }

    private void addCornerTriggers(FrameLayout root) {
        int gestureShieldHeight = getTopGestureShieldHeight();
        statusGestureShield = new View(this);
        statusGestureShield.setBackgroundColor(Color.TRANSPARENT);
        statusGestureShield.setVisibility(View.GONE);
        root.addView(statusGestureShield, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, gestureShieldHeight,
                Gravity.TOP));

        cornerTriggerPreviewLayer = new FrameLayout(this);
        cornerTriggerPreviewLayer.setClipChildren(false);
        cornerTriggerPreviewLayer.setClipToPadding(false);
        cornerTriggerPreviewLayer.setClickable(false);
        cornerTriggerPreviewLayer.setFocusable(false);
        cornerTriggerPreviewLayer.setImportantForAccessibility(
                View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        cornerTriggerPreviewLayer.setVisibility(View.GONE);
        leftCornerTriggerPreview = createCornerTriggerPreviewMask();
        rightCornerTriggerPreview = createCornerTriggerPreviewMask();
        cornerTriggerPreviewLayer.addView(leftCornerTriggerPreview);
        cornerTriggerPreviewLayer.addView(rightCornerTriggerPreview);
        root.addView(cornerTriggerPreviewLayer, matchFrame());

        leftCornerTrigger = createCornerTrigger();
        rightCornerTrigger = createCornerTrigger();
        FrameLayout.LayoutParams leftLp = new FrameLayout.LayoutParams(getCornerTriggerSizePx(),
                getCornerTriggerSizePx(),
                Gravity.START | Gravity.TOP);
        FrameLayout.LayoutParams rightLp = new FrameLayout.LayoutParams(getCornerTriggerSizePx(),
                getCornerTriggerSizePx(),
                Gravity.END | Gravity.TOP);
        root.addView(leftCornerTrigger, leftLp);
        root.addView(rightCornerTrigger, rightLp);
        // The edge-back indicator is added lazily while a gesture is active so it
        // never participates in slot layout passes otherwise.
        updateCornerTriggerBounds();
        updateCornerTriggers();
    }

    private int getTopGestureShieldHeight() {
        return Math.max(dp(28), getStatusBarHeight() + dp(8));
    }

    private View createCornerTrigger() {
        View trigger = new View(this);
        trigger.setBackgroundColor(Color.TRANSPARENT);
        trigger.setClickable(false);
        trigger.setFocusable(false);
        trigger.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return trigger;
    }

    private View createCornerTriggerPreviewMask() {
        View preview = new View(this);
        preview.setBackground(makePanelBackground(0x553f8cff, 0xff2f80ff, dp(14)));
        preview.setClipToOutline(true);
        preview.setClickable(false);
        preview.setFocusable(false);
        preview.setLongClickable(false);
        preview.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return preview;
    }

    private void updateCornerTriggerBounds() {
        int size = getCornerTriggerSizePx();
        updateCornerTriggerBounds(leftCornerTrigger, size, Gravity.START | Gravity.TOP);
        updateCornerTriggerBounds(rightCornerTrigger, size, Gravity.END | Gravity.TOP);
        updateCornerTriggerBounds(leftCornerTriggerPreview, size, Gravity.START | Gravity.TOP);
        updateCornerTriggerBounds(rightCornerTriggerPreview, size, Gravity.END | Gravity.TOP);
    }

    private void updateCornerTriggerBounds(View view, int size, int gravity) {
        if (view == null) {
            return;
        }
        ViewGroup.LayoutParams rawParams = view.getLayoutParams();
        FrameLayout.LayoutParams params = rawParams instanceof FrameLayout.LayoutParams
                ? (FrameLayout.LayoutParams) rawParams
                : new FrameLayout.LayoutParams(size, size, gravity);
        params.width = size;
        params.height = size;
        params.gravity = gravity;
        params.topMargin = multiWindowMode ? 0 : getStatusBarHeight();
        view.setLayoutParams(params);
    }

    private void showCornerTriggerPreview() {
        if (cornerTriggerPreviewLayer == null) {
            return;
        }
        updateCornerTriggerBounds();
        mainHandler.removeCallbacks(cornerTriggerPreviewHideRunnable);
        cornerTriggerPreviewLayer.setAlpha(1f);
        cornerTriggerPreviewLayer.setVisibility(View.VISIBLE);
        mainHandler.postDelayed(cornerTriggerPreviewHideRunnable,
                CORNER_TRIGGER_PREVIEW_HIDE_DELAY_MS);
    }

    private void hideCornerTriggerPreview() {
        if (cornerTriggerPreviewLayer == null) {
            return;
        }
        cornerTriggerPreviewLayer.setAlpha(1f);
        cornerTriggerPreviewLayer.setVisibility(View.GONE);
    }

    private void updateCornerTriggers() {
        int visibility = multiWindowMode ? View.GONE : View.VISIBLE;
        updateCornerTriggerBounds();
        if (statusGestureShield != null) {
            statusGestureShield.setVisibility(View.GONE);
        }
        if (leftCornerTrigger != null) {
            leftCornerTrigger.setVisibility(visibility);
            if (visibility == View.VISIBLE) {
                leftCornerTrigger.bringToFront();
            }
        }
        if (rightCornerTrigger != null) {
            rightCornerTrigger.setVisibility(visibility);
            if (visibility == View.VISIBLE) {
                rightCornerTrigger.bringToFront();
            }
        }
        if (rootContainer != null) {
            rootContainer.invalidate();
        }
    }

    private void enterOneStepMode(boolean sideFromLeft) {
        one_step_mode_flag = true;
        suppressEmbeddedStarts = false;
        mainOnLeft = !sideFromLeft;
        updateTopNavigationControls();
        multiWindowMode = false;
        applyWindowLayout(false);
        multiWindowMode = true;
        boolean refreshMainSizeForOneStep = needsMainSizeRefreshForCurrentLayout(
                "OneStep mode");
        applyStatusBarForCurrentMode();
        setTopChromeVisible(true, true);
        updateCornerTriggers();
        applyWindowLayoutWithMainSizeRefresh(refreshMainSizeForOneStep);
    }

    private void exitOneStepMode() {
        if (!multiWindowMode || exitOneStepPending) {
            return;
        }
        exitOneStepPending = true;
        requestPipUndock();
        applyStatusBarForCurrentMode();
        suspendEmbeddedStartsForFullscreen();
        workspace.postDelayed(this::completeExitOneStepMode,
                EXIT_FULLSCREEN_LAYOUT_DELAY_MS);
    }

    private void completeExitOneStepMode() {
        exitOneStepPending = false;
        if (!multiWindowMode) {
            return;
        }
        one_step_mode_flag = false;
        activateEdgeMainPaneForFullscreen();
        boolean refreshMainSizeForFullscreen = needsMainSizeRefresh(
                workspace == null ? 0 : workspace.getWidth(),
                workspace == null ? 0 : workspace.getHeight(),
                "fullscreen");
        multiWindowMode = false;
        applyStatusBarForCurrentMode();
        setTopChromeVisible(false, true);
        updateCornerTriggers();
        applyWindowLayoutWithMainSizeRefresh(refreshMainSizeForFullscreen);
    }

    private boolean needsMainSizeRefreshForCurrentLayout(String targetMode) {
        if (workspace == null || workspace.getWidth() <= 0 || workspace.getHeight() <= 0
                || activeMainSlot < 0 || activeMainSlot >= windowViews.length) {
            return false;
        }
        Rect[] targetRects = calculateWindowRects();
        Rect mainRect = targetRects[activeMainSlot];
        return mainRect != null && needsMainSizeRefresh(
                mainRect.width(), mainRect.height(), targetMode);
    }

    private boolean needsMainSizeRefresh(int targetWidth, int targetHeight, String targetMode) {
        if (targetWidth <= 0 || targetHeight <= 0
                || activeMainSlot < 0 || activeMainSlot >= embeddedHosts.length) {
            return false;
        }
        EmbeddedAppHost host = embeddedHosts[activeMainSlot];
        if (!(host instanceof RootVirtualDisplayHost)) {
            return false;
        }
        boolean needsRefresh = ((RootVirtualDisplayHost) host).needsSizeRefreshForTargetAspect(
                targetWidth, targetHeight);
        if (needsRefresh) {
            Log.i(TAG, "Refresh main virtual display for " + targetMode + " aspect: slot="
                    + activeMainSlot + ", target=" + targetWidth + "x" + targetHeight);
        }
        return needsRefresh;
    }

    private void applyWindowLayoutWithMainSizeRefresh(boolean refreshMainSize) {
        if (!refreshMainSize) {
            applyWindowLayout(true);
            return;
        }
        applyWindowLayout(true, () -> {
            refreshAllEmbeddedSlotLayouts();
            refreshMainSizeAfterLayout();
        });
    }

    private void refreshMainSizeAfterLayout() {
        if (activeMainSlot < 0 || activeMainSlot >= embeddedHosts.length
                || embeddedSlotClosing[activeMainSlot]) {
            return;
        }
        EmbeddedAppHost host = embeddedHosts[activeMainSlot];
        if (host != null) {
            host.refreshContainerSize(true);
        }
    }

    private View createTopMediaArea() {
        return topPanelController.createView();
    }

    private float getPipAspectRatio() {
        return topPanelController.getPipAspectRatio();
    }

    private boolean shouldShowTopComponentArea() {
        return topPanelController.shouldShowTopComponentArea();
    }

    private View createTopNavigationBar() {
        FrameLayout navRoot = new FrameLayout(this);
        navRoot.setBackgroundColor(Color.TRANSPARENT);

        topNavLeftControls = new LinearLayout(this);
        topNavLeftControls.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        topNavLeftControls.setPadding(dp(8), 0, 0, 0);
        FrameLayout.LayoutParams leftLp = new FrameLayout.LayoutParams(
                dp(138), ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.START | Gravity.CENTER_VERTICAL);
        navRoot.addView(topNavLeftControls, leftLp);

        topNavClockView = new TextClock(this);
        topNavClockView.setFormat24Hour(topNavShowSeconds ? "HH:mm:ss" : "HH:mm");
        topNavClockView.setFormat12Hour(topNavShowSeconds ? "HH:mm:ss" : "HH:mm");
        topNavClockView.setGravity(Gravity.CENTER);
        topNavClockView.setTextColor(0xd9ffffff);
        topNavClockView.setTypeface(Typeface.DEFAULT_BOLD);
        topNavClockView.setShadowLayer(dp(1), 0, dp(1), 0x33000000);
        setDpTextSize(topNavClockView, 15);
        topNavClockView.setContentDescription("时间");

        topNavBatteryView = new BatteryIndicatorView(this);
        topNavPerformanceControl = createTopNavImageControl(
                R.drawable.top_nav_performance, "性能监控");
        topNavPerformanceControl.setOnClickListener(v -> showPerformanceMonitorPage());

        topNavSettingsControl = createTopNavImageControl(
                R.drawable.top_nav_settings, "设置");
        topNavSettingsControl.setOnClickListener(v -> showInternalSettingsPage());
        topNavBluetoothControl = createTopNavImageControl(
                R.drawable.top_nav_bluetooth, "蓝牙管理");
        topNavBluetoothControl.setOnClickListener(v ->
                openSystemSettingsPage(Settings.ACTION_BLUETOOTH_SETTINGS));
        topNavWifiControl = createTopNavImageControl(
                R.drawable.top_nav_wifi, "WLAN管理");
        topNavWifiControl.setOnClickListener(v ->
                openSystemSettingsPage(Settings.ACTION_WIFI_SETTINGS));
        topNavAudioOutputControl = createTopNavImageControl(
                R.drawable.top_nav_audio_output, "声音输出");
        topNavAudioOutputControl.setOnClickListener(v -> showAudioOutputPicker());
        topNavCloseControl = createTopNavImageControl(
                R.drawable.top_nav_close, "关闭设置页面");
        topNavCloseControl.setOnClickListener(v -> closeQuickSettingsPage());
        topNavExpandLeftControl = createTopNavImageControl(
                R.drawable.top_nav_expand_left, "展开");
        topNavExpandLeftControl.setOnClickListener(v -> exitOneStepMode());
        topNavExpandRightControl = createTopNavImageControl(
                R.drawable.top_nav_expand_right, "展开");
        topNavExpandRightControl.setOnClickListener(v -> exitOneStepMode());

        TextView title = new TextView(this);
        title.setText("One Step");
        title.setGravity(Gravity.CENTER);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setTextColor(0x86ffffff);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setShadowLayer(dp(1), 0, dp(1), 0x26000000);
        setDpTextSize(title, 20);
        FrameLayout.LayoutParams titleLp = new FrameLayout.LayoutParams(
                dp(172), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        navRoot.addView(title, titleLp);
        topNavTitleView = title;

        LinearLayout recordingOverlay = new LinearLayout(this);
        recordingOverlay.setOrientation(LinearLayout.HORIZONTAL);
        recordingOverlay.setGravity(Gravity.CENTER_VERTICAL);
        GradientDrawable recordingBackground = new GradientDrawable();
        recordingBackground.setShape(GradientDrawable.RECTANGLE);
        recordingBackground.setCornerRadius(dp(14));
        recordingBackground.setColor(0x73000000);
        recordingOverlay.setBackground(recordingBackground);
        recordingOverlay.setPadding(dp(9), dp(2), dp(4), dp(2));
        TextView recordingLabel = new TextView(this);
        recordingLabel.setText("正在录屏");
        recordingLabel.setTextColor(0xd9ffffff);
        recordingLabel.setSingleLine(true);
        recordingLabel.setTypeface(Typeface.DEFAULT_BOLD);
        setDpTextSize(recordingLabel, 12);
        recordingOverlay.addView(recordingLabel, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView recordingTime = new TextView(this);
        recordingTime.setText("0:00");
        recordingTime.setTextColor(0xb3ffffff);
        recordingTime.setSingleLine(true);
        setDpTextSize(recordingTime, 11);
        LinearLayout.LayoutParams recordingTimeLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        recordingTimeLp.leftMargin = dp(5);
        recordingTimeLp.rightMargin = dp(4);
        recordingOverlay.addView(recordingTime, recordingTimeLp);
        ImageView recordingStop = new ImageView(this);
        GradientDrawable recordingStopBackground = new GradientDrawable();
        recordingStopBackground.setShape(GradientDrawable.OVAL);
        recordingStopBackground.setColor(0xffff3b30);
        recordingStop.setBackground(recordingStopBackground);
        recordingStop.setContentDescription("停止录屏");
        recordingStop.setClickable(true);
        recordingStop.setFocusable(true);
        recordingStop.setOnClickListener(v -> stopScreenRecording());
        recordingOverlay.addView(recordingStop, new LinearLayout.LayoutParams(
                dp(18), dp(18)));
        FrameLayout.LayoutParams recordingOverlayLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER);
        navRoot.addView(recordingOverlay, recordingOverlayLp);
        recordingOverlay.setVisibility(View.GONE);
        screenRecordingFloatingView = recordingOverlay;
        screenRecordingFloatingTimeView = recordingTime;
        updateScreenRecordingOverlayVisibility();

        topNavRightControls = new LinearLayout(this);
        topNavRightControls.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        topNavRightControls.setPadding(0, 0, dp(16), 0);
        FrameLayout.LayoutParams rightLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.END | Gravity.CENTER_VERTICAL);
        navRoot.addView(topNavRightControls, rightLp);
        updateTopNavigationControls();

        View topLine = new View(this);
        topLine.setBackgroundColor(0x18715f53);
        FrameLayout.LayoutParams topLineLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(1), Gravity.TOP);
        navRoot.addView(topLine, topLineLp);

        View bottomLine = new View(this);
        bottomLine.setBackgroundColor(0x18715f53);
        FrameLayout.LayoutParams bottomLineLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(1), Gravity.BOTTOM);
        navRoot.addView(bottomLine, bottomLineLp);
        return navRoot;
    }

    private ImageView createTopNavImageControl(int drawableResId, String description) {
        ImageView control = new ImageView(this);
        LayerDrawable icon = new LayerDrawable(new Drawable[]{getDrawable(drawableResId)});
        icon.setLayerSize(0, dp(TOP_NAV_ICON_SIZE_DP), dp(TOP_NAV_ICON_SIZE_DP));
        icon.setLayerGravity(0, Gravity.CENTER);
        control.setImageDrawable(icon);
        control.setScaleType(ImageView.ScaleType.CENTER);
        control.setPadding(0, 0, 0, 0);
        control.setImageAlpha(217);
        control.setContentDescription(description);
        control.setClickable(true);
        control.setFocusable(true);
        return control;
    }

    private void updateTopNavClockFormat() {
        if (topNavClockView == null) {
            return;
        }
        String format = topNavShowSeconds ? "HH:mm:ss" : "HH:mm";
        topNavClockView.setFormat24Hour(format);
        topNavClockView.setFormat12Hour(format);
    }

    private void updateTopNavigationControls() {
        if (topNavLeftControls == null || topNavRightControls == null
                || topNavClockView == null || topNavSettingsControl == null
                || topNavPerformanceControl == null
                || topNavBluetoothControl == null || topNavWifiControl == null
                || topNavAudioOutputControl == null || topNavCloseControl == null
                || topNavExpandLeftControl == null
                || topNavExpandRightControl == null) {
            return;
        }
        updateTopNavClockFormat();
        topNavLeftControls.removeAllViews();
        topNavRightControls.removeAllViews();
        boolean quickSettingsOpen = isQuickSettingsPageOpen();
        if (verticalWindowLayout || mainOnLeft) {
            addTopNavControl(topNavLeftControls, topNavExpandLeftControl);
            addTopNavControl(topNavLeftControls, topNavSettingsControl);
            addTopNavControl(topNavLeftControls, topNavBluetoothControl);
            addTopNavControl(topNavLeftControls, topNavWifiControl);
            addTopNavControl(topNavLeftControls, topNavAudioOutputControl);
            addTopNavControl(topNavRightControls, topNavPerformanceControl);
            addTopNavBattery(topNavRightControls, topNavBatteryView);
            addTopNavClock(topNavRightControls, topNavClockView);
            if (quickSettingsOpen) {
                addTopNavControl(topNavRightControls, topNavCloseControl);
            }
            return;
        }
        addTopNavControl(topNavLeftControls, topNavExpandLeftControl);
        addTopNavControl(topNavLeftControls, topNavSettingsControl);
        addTopNavControl(topNavLeftControls, topNavBluetoothControl);
        addTopNavControl(topNavLeftControls, topNavWifiControl);
        addTopNavControl(topNavLeftControls, topNavAudioOutputControl);
        addTopNavControl(topNavRightControls, topNavPerformanceControl);
        addTopNavBattery(topNavRightControls, topNavBatteryView);
        addTopNavClock(topNavRightControls, topNavClockView);
        if (quickSettingsOpen) {
            addTopNavControl(topNavRightControls, topNavCloseControl);
        }
    }

    private void addTopNavControl(LinearLayout container, View control) {
        LinearLayout.LayoutParams layoutParams = new LinearLayout.LayoutParams(
                dp(TOP_NAV_BUTTON_SIZE_DP), dp(TOP_NAV_BUTTON_SIZE_DP));
        if (container.getChildCount() > 0) {
            layoutParams.leftMargin = dp(TOP_NAV_BUTTON_SPACING_DP);
        }
        container.addView(control, layoutParams);
    }

    /** Battery icon sits immediately to the left of the clock, vertically centred. */
    private void addTopNavBattery(LinearLayout container, View control) {
        LinearLayout.LayoutParams layoutParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(TOP_NAV_BUTTON_SIZE_DP));
        layoutParams.gravity = Gravity.CENTER_VERTICAL;
        if (container.getChildCount() > 0) {
            // Previous control is a 24dp icon slot with a 20dp glyph; match the visual
            // gap used between the left-side icon buttons.
            layoutParams.leftMargin = dp(TOP_NAV_BUTTON_SPACING_DP
                    + (TOP_NAV_BUTTON_SIZE_DP - TOP_NAV_ICON_SIZE_DP) / 2);
        }
        container.addView(control, layoutParams);
    }

    /** The clock needs its natural width; a square button slot would clip "17:30". */
    private void addTopNavClock(LinearLayout container, View control) {
        LinearLayout.LayoutParams layoutParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(TOP_NAV_BUTTON_SIZE_DP));
        if (container.getChildCount() > 0) {
            // Match the visual gap between the left-side icon buttons: their 20dp icons
            // sit centred in 24dp slots with 2dp spacing (2 + 2 + 2 = 6dp total).
            View previous = container.getChildAt(container.getChildCount() - 1);
            layoutParams.leftMargin = previous instanceof BatteryIndicatorView
                    ? dp(TOP_NAV_BUTTON_SPACING_DP
                            + TOP_NAV_BUTTON_SIZE_DP - TOP_NAV_ICON_SIZE_DP)
                    : dp(TOP_NAV_BUTTON_SPACING_DP);
        }
        container.addView(control, layoutParams);
    }

    private TextView createTopNavControl(String symbol, float sizeDp, String description) {
        TextView control = new TextView(this);
        control.setText(symbol);
        control.setGravity(Gravity.CENTER);
        control.setTextColor(0xd9ffffff);
        control.setTypeface(Typeface.DEFAULT_BOLD);
        control.setContentDescription(description);
        control.setShadowLayer(dp(1), 0, dp(1), 0x33000000);
        setDpTextSize(control, sizeDp);
        return control;
    }

    private void scrollTopAppStripPage(int visualDirection) {
        HorizontalScrollView scrollView = topAppStripScrollView;
        if (scrollView == null || scrollView.getChildCount() == 0 || scrollView.getWidth() <= 0) {
            return;
        }
        int pageWidth = Math.max(1, scrollView.getWidth());
        int childWidth = scrollView.getChildAt(0).getWidth();
        int maxScrollX = Math.max(0, childWidth - scrollView.getWidth());
        int targetScrollX = scrollView.getScrollX() + visualDirection * pageWidth;
        targetScrollX = Math.max(0, Math.min(maxScrollX, targetScrollX));
        scrollView.smoothScrollTo(targetScrollX, 0);
    }

    private void initMediaMonitoring() {
        topPanelController.startMediaMonitoring();
    }

    private void initAmapNavigationMonitoring() {
        topPanelController.startNavigationMonitoring();
    }

    private void resumeMediaMonitoring() {
        topPanelController.resume();
    }

    private void pauseMediaMonitoring() {
        if (topPanelController != null) {
            topPanelController.pause();
        }
    }

    private void refreshTopStatusComponents() {
        topPanelController.refreshTopStatusComponents();
    }

    private void initializeEmbeddedBridgeState() {
        embeddedStartEpochStore = new EmbeddedStartEpochStore(this);
        embeddedStartEpoch = embeddedStartEpochStore.beginSession();
    }

    private void refreshActiveMediaController() {
        topPanelController.refreshActiveMediaController();
    }

    private void updateMediaUi() {
        topPanelController.updateMediaUi();
    }

    private boolean hidePlaylistPanel() {
        return topPanelController.hidePlaylistPanel();
    }

    private void updatePlaylistPanel() {
        topPanelController.updatePlaylistPanel();
    }

    private View createTopAppStrip() {
        FrameLayout stripRoot = new FrameLayout(this);
        topAppStripRoot = stripRoot;
        stripRoot.setBackgroundColor(Color.TRANSPARENT);
        stripRoot.setClipChildren(true);
        stripRoot.setClipToPadding(true);

        HorizontalScrollView scrollView = new HorizontalScrollView(this);
        topAppStripScrollView = scrollView;
        scrollView.setOnGenericMotionListener((v, event) -> {
            if (event.getActionMasked() != MotionEvent.ACTION_SCROLL) {
                return false;
            }
            if ((event.getSource() & InputDevice.SOURCE_MOUSE) == 0) {
                return false;
            }
            float delta = event.getAxisValue(MotionEvent.AXIS_VSCROLL);
            if (delta > 0) {
                // 滚轮向上 → 向左翻页
                scrollTopAppStripPage(-1);
            } else if (delta < 0) {
                // 滚轮向下 → 向右翻页
                scrollTopAppStripPage(1);
            }
            return true;
        });
        scrollView.setHorizontalScrollBarEnabled(false);
        scrollView.setOverScrollMode(View.OVER_SCROLL_NEVER);
        stripRoot.addView(scrollView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, getTopAppStripHeight(), Gravity.TOP));

        LinearLayout row = new LinearLayout(this);
        topAppStripRow = row;
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(getTopAppStripSidePaddingDp()), dp(getTopAppStripVerticalPaddingDp()),
                dp(getTopAppStripSidePaddingDp()), dp(getTopAppStripVerticalPaddingDp()));
        scrollView.addView(row, new HorizontalScrollView.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));

        for (LauncherApp app : getPrioritizedTopAppStripApps()) {
            int iconSizeDp = getTopAppIconSizeDp();
            AppShortcutView shortcut = new AppShortcutView(this, false, iconSizeDp, 0);
            shortcut.setStatusIndicatorEnabled(true);
            shortcut.bind(app);
            shortcut.setOnClickListener(v -> openAppFromUser(app));
            int cellWidthDp = getTopAppStripCellWidthDp(iconSizeDp);
            LinearLayout.LayoutParams shortcutLp = new LinearLayout.LayoutParams(dp(cellWidthDp),
                    ViewGroup.LayoutParams.MATCH_PARENT);
            row.addView(shortcut, shortcutLp);
            shortcutViews.add(shortcut);
        }

        if (ImageDragFeatureGate.isEnabled()) {
            imageDragShareTargetScrollView = createImageDragShareTargetStrip();
            imageDragShareTargetScrollView.setVisibility(View.INVISIBLE);
            imageDragShareTargetScrollView.setTranslationY(-getTopAppStripHeight());
            stripRoot.addView(imageDragShareTargetScrollView, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, getTopAppStripHeight(), Gravity.TOP));
        } else {
            imageDragShareTargetScrollView = null;
            imageDragShareTargetViews = new View[0];
            imageDragShareTargetEnabled = new boolean[0];
            imageDragShareEntries = Collections.emptyList();
        }
        imageDragShareTargetsVisible = false;
        imageDragShareAnimationGeneration++;

        View bottomLine = new View(this);
        bottomLine.setBackgroundColor(Color.BLACK);
        FrameLayout.LayoutParams lineLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(2), Gravity.BOTTOM);
        stripRoot.addView(bottomLine, lineLp);
        return stripRoot;
    }

    private List<LauncherApp> getPrioritizedTopAppStripApps() {
        Set<String> visibleKeys = getVisibleWindowAppInstanceKeys();
        List<String> configuredOrder = new ArrayList<>(topAppStripApps.size());
        Map<String, LauncherApp> appsByKey = new HashMap<>();
        for (LauncherApp app : topAppStripApps) {
            String key = app.instanceKey();
            configuredOrder.add(key);
            appsByKey.put(key, app);
        }
        List<String> displayOrder = TopAppListPolicy.prioritizeVisible(
                configuredOrder, visibleKeys);
        List<LauncherApp> result = new ArrayList<>(displayOrder.size());
        for (String key : displayOrder) {
            LauncherApp app = appsByKey.get(key);
            if (app != null) {
                result.add(app);
            }
        }
        return result;
    }

    private Set<String> getVisibleWindowAppInstanceKeys() {
        Set<String> visibleKeys = new LinkedHashSet<>();
        for (LauncherApp app : windowApps) {
            if (app != null) {
                visibleKeys.add(app.instanceKey());
            }
        }
        return visibleKeys;
    }

    private void updateTopAppStripOrder() {
        LinearLayout row = topAppStripRow;
        if (row == null) {
            return;
        }
        Set<String> visibleKeys = getVisibleWindowAppInstanceKeys();
        List<String> configuredOrder = new ArrayList<>(topAppStripApps.size());
        for (LauncherApp app : topAppStripApps) {
            configuredOrder.add(app.instanceKey());
        }
        List<String> desiredOrder = TopAppListPolicy.prioritizeVisible(
                configuredOrder, visibleKeys);
        Map<String, View> viewsByKey = new HashMap<>();
        List<String> currentOrder = new ArrayList<>(row.getChildCount());
        for (int index = 0; index < row.getChildCount(); index++) {
            View child = row.getChildAt(index);
            if (!(child instanceof AppShortcutView)) {
                continue;
            }
            String key = ((AppShortcutView) child).getInstanceKeyValue();
            currentOrder.add(key);
            viewsByKey.put(key, child);
        }
        if (currentOrder.equals(desiredOrder)) {
            return;
        }

        Map<String, Float> visualLeftByKey = new HashMap<>();
        for (Map.Entry<String, View> entry : viewsByKey.entrySet()) {
            View child = entry.getValue();
            child.animate().cancel();
            visualLeftByKey.put(entry.getKey(), child.getLeft() + child.getTranslationX());
            child.setTranslationX(0f);
        }
        HorizontalScrollView scrollView = topAppStripScrollView;
        int preservedScrollX = scrollView == null ? 0 : scrollView.getScrollX();
        int preservedScrollY = scrollView == null ? 0 : scrollView.getScrollY();
        boolean animate = row.isLaidOut() && row.getWidth() > 0 && row.isShown();
        row.removeAllViews();
        for (String key : desiredOrder) {
            View child = viewsByKey.get(key);
            if (child != null) {
                row.addView(child);
            }
        }
        int animationGeneration = ++topAppStripOrderAnimationGeneration;
        if (!animate) {
            if (scrollView != null) {
                scrollView.scrollTo(preservedScrollX, preservedScrollY);
            }
            return;
        }

        ViewTreeObserver.OnPreDrawListener listener = new ViewTreeObserver.OnPreDrawListener() {
            @Override
            public boolean onPreDraw() {
                ViewTreeObserver observer = row.getViewTreeObserver();
                if (observer.isAlive()) {
                    observer.removeOnPreDrawListener(this);
                }
                if (animationGeneration != topAppStripOrderAnimationGeneration
                        || row != topAppStripRow) {
                    return true;
                }
                if (scrollView != null) {
                    scrollView.scrollTo(preservedScrollX, preservedScrollY);
                }
                for (int index = 0; index < row.getChildCount(); index++) {
                    View child = row.getChildAt(index);
                    if (!(child instanceof AppShortcutView)) {
                        continue;
                    }
                    String key = ((AppShortcutView) child).getInstanceKeyValue();
                    Float previousVisualLeft = visualLeftByKey.get(key);
                    if (previousVisualLeft == null) {
                        continue;
                    }
                    float startTranslation = previousVisualLeft - child.getLeft();
                    if (Math.abs(startTranslation) < 0.5f) {
                        child.setTranslationX(0f);
                        continue;
                    }
                    child.setTranslationX(startTranslation);
                    child.animate()
                            .translationX(0f)
                            .setDuration(TOP_APP_REORDER_ANIMATION_MS)
                            .setInterpolator(new AccelerateDecelerateInterpolator())
                            .start();
                }
                return true;
            }
        };
        row.getViewTreeObserver().addOnPreDrawListener(listener);
        row.requestLayout();
    }

    private HorizontalScrollView createImageDragShareTargetStrip() {
        HorizontalScrollView scrollView = new HorizontalScrollView(this);
        scrollView.setHorizontalScrollBarEnabled(false);
        scrollView.setOverScrollMode(View.OVER_SCROLL_NEVER);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(getTopAppStripSidePaddingDp()),
                dp(getTopAppStripVerticalPaddingDp()),
                dp(getTopAppStripSidePaddingDp()),
                dp(getTopAppStripVerticalPaddingDp()));
        row.setBackgroundColor(Color.TRANSPARENT);
        scrollView.addView(row, new HorizontalScrollView.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));

        int iconSizeDp = getTopAppIconSizeDp();
        int cellWidthDp = getTopAppStripCellWidthDp(iconSizeDp);
        imageDragShareEntries = buildImageDragShareEntries();
        imageDragShareTargetViews = new View[imageDragShareEntries.size()];
        imageDragShareTargetEnabled = new boolean[imageDragShareEntries.size()];
        for (int index = 0; index < imageDragShareEntries.size(); index++) {
            ImageDragShareEntry entry = imageDragShareEntries.get(index);
            ImageDragShareTarget target = entry.target;
            AppShortcutView shortcut = new AppShortcutView(
                    this, false, iconSizeDp, 0);
            shortcut.setStatusIndicatorEnabled(false);
            Drawable icon = getDrawable(imageDragShareTargetDrawable(target));
            if (entry.app != null && !entry.app.isCurrentUser()
                    && launcherAppRepository != null) {
                icon = launcherAppRepository.addCloneBadge(icon);
            }
            shortcut.bindIcon(icon,
                    imageDragShareTargetDescription(target));
            shortcut.setFocusable(false);
            shortcut.setClickable(false);
            row.addView(shortcut, new LinearLayout.LayoutParams(
                    dp(cellWidthDp),
                    ViewGroup.LayoutParams.MATCH_PARENT));
            imageDragShareTargetViews[index] = shortcut;
            imageDragShareTargetEnabled[index] = false;
        }
        return scrollView;
    }

    private List<ImageDragShareEntry> buildImageDragShareEntries() {
        List<ImageDragShareEntry> entries = new ArrayList<>();
        for (ImageDragShareTarget target : ImageDragShareTarget.values()) {
            if (!target.usesAppInstance()) {
                if (isImageDragSharePackageInstalled(target.packageName())) {
                    entries.add(new ImageDragShareEntry(target, null));
                }
                continue;
            }
            List<LauncherApp> instances = imageDragShareInstances(target.packageName());
            for (LauncherApp app : instances) {
                entries.add(new ImageDragShareEntry(target, app));
            }
        }
        return entries;
    }

    private boolean isImageDragSharePackageInstalled(String packageName) {
        if (TextUtils.isEmpty(packageName)) {
            return false;
        }
        try {
            getPackageManager().getApplicationInfo(
                    packageName, PackageManager.MATCH_DISABLED_COMPONENTS);
            return true;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        } catch (RuntimeException e) {
            return false;
        }
    }

    private List<LauncherApp> imageDragShareInstances(String packageName) {
        List<LauncherApp> candidates = new ArrayList<>();
        if (launcherAppRepository != null) {
            try {
                candidates.addAll(launcherAppRepository.loadLauncherAppsForPackage(packageName));
            } catch (RuntimeException e) {
                Log.w(TAG, "Cannot enumerate share target instances: " + packageName, e);
            }
        }
        if (candidates.isEmpty()) {
            LauncherApp current = createLauncherAppForPackage(packageName);
            if (current != null) {
                candidates.add(current);
            }
        }
        List<LauncherApp> result = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (LauncherApp candidate : candidates) {
            if (candidate != null && seen.add(String.valueOf(candidate.userId()))) {
                result.add(candidate);
            }
        }
        result.sort((left, right) -> {
            if (left.isCurrentUser() != right.isCurrentUser()) {
                return left.isCurrentUser() ? -1 : 1;
            }
            return Integer.compare(left.userId(), right.userId());
        });
        return result;
    }

    private int imageDragShareTargetDrawable(ImageDragShareTarget target) {
        switch (target) {
            case WECHAT_TIMELINE:
                return R.drawable.drag_share_wechat_timeline;
            case WECHAT_FAVORITE:
                return R.drawable.drag_share_wechat_favorite;
            case QQ_FAVORITE:
                return R.drawable.drag_share_qq_favorite;
            case QQ_COMPUTER:
                return R.drawable.drag_share_qq_computer;
            case BLUETOOTH:
                return R.drawable.drag_share_bluetooth;
            case PRINT:
                return R.drawable.drag_share_print;
            case ALIPAY:
                return R.drawable.drag_share_alipay;
            case DOUYIN:
                return R.drawable.drag_share_douyin;
            case JD:
                return R.drawable.drag_share_jd;
            case EMAIL:
                return R.drawable.drag_share_email;
            case NOTES:
                return R.drawable.drag_share_notes;
            case SCANNER:
            default:
                return R.drawable.drag_share_scanner;
        }
    }

    private String imageDragShareTargetDescription(ImageDragShareTarget target) {
        switch (target) {
            case WECHAT_TIMELINE:
                return "分享到朋友圈";
            case WECHAT_FAVORITE:
                return "添加到微信收藏";
            case QQ_FAVORITE:
                return "保存到QQ收藏";
            case QQ_COMPUTER:
                return "发送到QQ我的电脑";
            case BLUETOOTH:
                return "蓝牙发送";
            case PRINT:
                return "打印";
            case ALIPAY:
                return "支付宝";
            case DOUYIN:
                return "抖音";
            case JD:
                return "京东";
            case EMAIL:
                return "电子邮件";
            case NOTES:
                return "笔记";
            case SCANNER:
            default:
                return "扫一扫";
        }
    }

    private void showImageDragShareTargets(String mimeType) {
        if (!topAppListVisible || topAppStripRoot == null || topAppStripScrollView == null
                || imageDragShareTargetScrollView == null) {
            return;
        }
        String resolvedMime = TextUtils.isEmpty(mimeType) ? "image/*" : mimeType;
        for (int index = 0; index < imageDragShareEntries.size(); index++) {
            ImageDragShareEntry entry = imageDragShareEntries.get(index);
            boolean enabled = resolveImageDragShareActivity(
                    entry.target, resolvedMime) != null
                    && (!entry.target.usesAppInstance()
                    || entry.app != null);
            imageDragShareTargetEnabled[index] = enabled;
            View targetView = imageDragShareTargetViews[index];
            if (targetView != null) {
                targetView.setVisibility(enabled ? View.VISIBLE : View.GONE);
            }
        }
        setHoveredImageDragShareTarget(-1);

        int stripHeight = getTopAppStripHeight();
        ++imageDragShareAnimationGeneration;
        imageDragShareTargetsVisible = true;
        imageDragShareTargetScrollView.animate().cancel();
        topAppStripScrollView.animate().cancel();
        imageDragShareTargetScrollView.setVisibility(View.VISIBLE);
        imageDragShareTargetScrollView.setTranslationY(-stripHeight);
        topAppStripScrollView.setTranslationY(0f);
        imageDragShareTargetScrollView.animate()
                .translationY(0f)
                .setDuration(IMAGE_DRAG_SHARE_ANIMATION_MS)
                .setInterpolator(new AccelerateDecelerateInterpolator())
                .start();
        topAppStripScrollView.animate()
                .translationY(stripHeight)
                .setDuration(IMAGE_DRAG_SHARE_ANIMATION_MS)
                .setInterpolator(new AccelerateDecelerateInterpolator())
                .start();
    }

    private void hideImageDragShareTargets() {
        if (topAppStripScrollView == null || imageDragShareTargetScrollView == null) {
            return;
        }
        int stripHeight = getTopAppStripHeight();
        int generation = ++imageDragShareAnimationGeneration;
        boolean animate = imageDragShareTargetsVisible;
        imageDragShareTargetsVisible = false;
        setHoveredImageDragShareTarget(-1);
        imageDragShareTargetScrollView.animate().cancel();
        topAppStripScrollView.animate().cancel();
        if (!animate) {
            imageDragShareTargetScrollView.setTranslationY(-stripHeight);
            imageDragShareTargetScrollView.setVisibility(View.INVISIBLE);
            topAppStripScrollView.setTranslationY(0f);
            return;
        }
        imageDragShareTargetScrollView.animate()
                .translationY(-stripHeight)
                .setDuration(IMAGE_DRAG_SHARE_ANIMATION_MS)
                .setInterpolator(new AccelerateDecelerateInterpolator())
                .withEndAction(() -> {
                    if (generation == imageDragShareAnimationGeneration
                            && !imageDragShareTargetsVisible) {
                        imageDragShareTargetScrollView.setVisibility(View.INVISIBLE);
                    }
                })
                .start();
        topAppStripScrollView.animate()
                .translationY(0f)
                .setDuration(IMAGE_DRAG_SHARE_ANIMATION_MS)
                .setInterpolator(new AccelerateDecelerateInterpolator())
                .start();
        mainHandler.postDelayed(() -> finishHidingImageDragShareTargets(generation),
                IMAGE_DRAG_SHARE_ANIMATION_MS + 32L);
    }

    private void finishHidingImageDragShareTargets(int generation) {
        if (generation != imageDragShareAnimationGeneration
                || imageDragShareTargetsVisible
                || imageDragShareTargetScrollView == null
                || topAppStripScrollView == null) {
            return;
        }
        imageDragShareTargetScrollView.setVisibility(View.INVISIBLE);
        imageDragShareTargetScrollView.setTranslationY(-getTopAppStripHeight());
        topAppStripScrollView.setTranslationY(0f);
    }

    private int findImageDragShareTarget(float rawX, float rawY) {
        if (!imageDragShareTargetsVisible || imageDragShareTargetScrollView == null
                || imageDragShareTargetScrollView.getVisibility() != View.VISIBLE) {
            return -1;
        }
        autoScrollImageDragShareTargets(rawX, rawY);
        for (int index = 0; index < imageDragShareTargetViews.length; index++) {
            View target = imageDragShareTargetViews[index];
            if (!imageDragShareTargetEnabled[index] || target == null
                    || !target.getGlobalVisibleRect(imageDragShareHitRect)) {
                continue;
            }
            if (imageDragShareHitRect.contains(Math.round(rawX), Math.round(rawY))) {
                return index;
            }
        }
        return -1;
    }

    private void autoScrollImageDragShareTargets(float rawX, float rawY) {
        if (imageDragShareTargetScrollView == null
                || imageDragShareTargetScrollView.getChildCount() == 0
                || !imageDragShareTargetScrollView.getGlobalVisibleRect(
                imageDragShareHitRect)
                || rawY < imageDragShareHitRect.top
                || rawY > imageDragShareHitRect.bottom) {
            return;
        }
        int edgeSize = Math.min(dp(36), imageDragShareHitRect.width() / 4);
        int delta = 0;
        if (rawX < imageDragShareHitRect.left + edgeSize) {
            delta = -dp(8);
        } else if (rawX > imageDragShareHitRect.right - edgeSize) {
            delta = dp(8);
        }
        if (delta == 0) {
            return;
        }
        View content = imageDragShareTargetScrollView.getChildAt(0);
        int maxScroll = Math.max(
                0, content.getWidth() - imageDragShareTargetScrollView.getWidth());
        int targetScroll = Math.max(0, Math.min(maxScroll,
                imageDragShareTargetScrollView.getScrollX() + delta));
        imageDragShareTargetScrollView.scrollTo(targetScroll, 0);
    }

    private void setHoveredImageDragShareTarget(int targetIndex) {
        for (int index = 0; index < imageDragShareTargetViews.length; index++) {
            View target = imageDragShareTargetViews[index];
            if (target == null) {
                continue;
            }
            boolean enabled = imageDragShareTargetEnabled[index];
            boolean hovered = enabled && index == targetIndex;
            target.animate().cancel();
            target.setBackground(null);
            target.setAlpha(enabled ? 1f : 0.28f);
            target.animate()
                    .scaleX(hovered ? 1.1f : 1f)
                    .scaleY(hovered ? 1.1f : 1f)
                    .setDuration(100L)
                    .start();
        }
    }

    private View createDesktopHome() {
        FixedViewportFrameLayout page = new FixedViewportFrameLayout(this);
        page.setCropToFill(true);
        FrameLayout homeRoot = page.getViewport();
        ImageView background = new ImageView(this);
        applyCurrentListBackground(background);
        homeRoot.addView(background, matchFrame());

        LinearLayout home = new LinearLayout(this);
        home.setOrientation(LinearLayout.VERTICAL);
        home.setPadding(0, dp(10), 0, 0);
        home.setBackgroundColor(0x00000000);
        homeRoot.addView(home, matchFrame());

        home.addView(createPagedDesktopAppGrid(), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        View dockLine = new View(this);
        dockLine.setBackgroundColor(0x1a315c3e);
        home.addView(dockLine, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(1)));

        FrameLayout dock = new FrameLayout(this);
        dock.setPadding(0, dp(4), 0, dp(26));
        dock.setBackgroundColor(0x1275aa72);
        int dockCount = getDockAppCount();
        int dockStart = Math.max(0, launcherApps.size() - dockCount);
        dock.addView(createAppRows(dockStart, dockCount, desktopGridColumns,
                94, getDesktopGridIconSizeDp(), getDesktopGridTextSizeDp(), true),
                matchFrame());
        home.addView(dock, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(128)));
        return page;
    }

    private View createPagedDesktopAppGrid() {
        FrameLayout panel = new FrameLayout(this);
        panel.setPadding(0, 0, 0, 0);
        panel.setBackgroundColor(Color.TRANSPARENT);

        PagingHorizontalScrollView pager = new PagingHorizontalScrollView(this);
        pager.setFillViewport(true);
        pager.setHorizontalScrollBarEnabled(false);
        pager.setVerticalScrollBarEnabled(false);
        pager.setOverScrollMode(View.OVER_SCROLL_NEVER);
        panel.addView(pager, matchFrame());

        LinearLayout pages = new LinearLayout(this);
        pages.setOrientation(LinearLayout.HORIZONTAL);
        pages.setGravity(Gravity.CENTER_VERTICAL);
        pager.addView(pages, new HorizontalScrollView.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));

        int appCount = Math.max(0, launcherApps.size() - getDockAppCount());
        int pageSize = desktopGridRows * desktopGridColumns;
        int pageCount = Math.max(1, (appCount + pageSize - 1) / pageSize);
        for (int pageIndex = 0; pageIndex < pageCount; pageIndex++) {
            LinearLayout page = createFixedAppGridPage(pageIndex * pageSize,
                    Math.min(pageSize, Math.max(0, appCount - pageIndex * pageSize)));
            pages.addView(page, new LinearLayout.LayoutParams(dp(320),
                    ViewGroup.LayoutParams.MATCH_PARENT));
        }

        pager.addOnLayoutChangeListener((view, left, top, right, bottom,
                                         oldLeft, oldTop, oldRight, oldBottom) ->
                updatePagedGridPageWidths(pager, pages));
        pager.post(() -> updatePagedGridPageWidths(pager, pages));
        return panel;
    }

    private int getDockAppCount() {
        return Math.min(desktopGridColumns, Math.max(0, launcherApps.size()));
    }

    private void updatePagedGridPageWidths(HorizontalScrollView pager, LinearLayout pages) {
        int pageWidth = Math.max(1, pager.getWidth());
        for (int i = 0; i < pages.getChildCount(); i++) {
            View child = pages.getChildAt(i);
            ViewGroup.LayoutParams lp = child.getLayoutParams();
            if (lp.width != pageWidth) {
                lp.width = pageWidth;
                child.setLayoutParams(lp);
            }
        }
        if (pager instanceof PagingHorizontalScrollView) {
            ((PagingHorizontalScrollView) pager).snapToNearestPage();
        }
    }

    private LinearLayout createFixedAppGridPage(int startIndex, int count) {
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(0, 0, 0, 0);

        for (int rowIndex = 0; rowIndex < desktopGridRows; rowIndex++) {
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER);
            page.addView(row, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

            for (int column = 0; column < desktopGridColumns; column++) {
                int localIndex = rowIndex * desktopGridColumns + column;
                int appIndex = startIndex + localIndex;
                FrameLayout cell = new FrameLayout(this);
                row.addView(cell, new LinearLayout.LayoutParams(0,
                        ViewGroup.LayoutParams.MATCH_PARENT, 1f));

                if (localIndex >= count || appIndex >= launcherApps.size()) {
                    continue;
                }

                LauncherApp app = launcherApps.get(appIndex);
                AppShortcutView shortcut = new AppShortcutView(this, true,
                        getDesktopGridIconSizeDp(), getDesktopGridTextSizeDp());
                shortcut.bind(app);
                shortcut.setOnClickListener(v -> openAppFromUser(app));
                cell.addView(shortcut, matchFrame());
                shortcutViews.add(shortcut);
            }
        }
        return page;
    }

    private int getDesktopGridIconSizeDp() {
        if (desktopGridRows >= 6 || desktopGridColumns >= 5) {
            return 38;
        }
        if (desktopGridRows >= 5 || desktopGridColumns >= 4) {
            return 44;
        }
        return 52;
    }

    private float getDesktopGridTextSizeDp() {
        if (desktopGridRows >= 6 || desktopGridColumns >= 5) {
            return 9f;
        }
        if (desktopGridRows >= 5 || desktopGridColumns >= 4) {
            return 10f;
        }
        return 11f;
    }

    private void loadOneStepSettings() {
        settingsStore = new OneStepSettingsStore(this);
        OneStepSettings settings = settingsStore.load();
        desktopGridRows = settings.desktopGridRows;
        desktopGridColumns = settings.desktopGridColumns;
        topAppIconScalePct = settings.topAppIconScalePct;
        topAppStripSpacingScalePct = settings.topAppStripSpacingScalePct;
        topAppStripVerticalPaddingScalePct = settings.topAppStripVerticalPaddingScalePct;
        topComponentsVisible = settings.topComponentsVisible;
        topAppListVisible = settingsStore.isTopAppListVisible();
        topNavShowSeconds = settingsStore.isTopNavShowSeconds();
        statusBarSpacingEnabled = settings.statusBarSpacingEnabled;
        verticalWindowLayout = settings.verticalWindowLayout;
        floatingWindowCount = Math.min(settings.floatingWindowCount, FLOATING_SLOT_COUNT);
        windowLaunchEnabled = settingsStore.isWindowLaunchEnabled();
        topNavVerticalMarginScalePct = settings.topNavVerticalMarginScalePct;
        oneStepTriggerAreaScalePct = settings.oneStepTriggerAreaScalePct;
        cornerTriggerSensitivityPct = settings.cornerTriggerSensitivityPct;
        logRecordingEnabled = settings.logRecordingEnabled;
        hdmiDensity = settings.hdmiDensity;
        floatingBallEnabled = settingsStore.isFloatingBallEnabled();
        floatingBallDockingEnabled = settingsStore.isFloatingBallDockingEnabled();
        floatingBallOpacity = settingsStore.getFloatingBallOpacity();
    }

    private void saveHdmiDensity(int density) {
        int sanitized = sanitizeHdmiDensity(density);
        if (sanitized == hdmiDensity) {
            return;
        }
        hdmiDensity = sanitized;
        if (settingsStore == null) {
            settingsStore = new OneStepSettingsStore(this);
        }
        settingsStore.saveHdmiDensity(sanitized);
        updateSettingsPageViews();
        applyHdmiDisplayDensity();
    }

    private void applyHdmiDisplayDensity() {
        final int density = hdmiDensity;
        mediaRootExecutor.execute(() -> {
            Integer hdmiDisplayId = ExtDisplayUtil.getHdmiDisplayId(getApplicationContext());
            if (hdmiDisplayId == null) {
                return;
            }
            persistentRootShell.run("wm density " + density + " -d " + hdmiDisplayId);
        });
    }

    private void reconcileTopAppListConfiguration() {
        OneStepSettingsStore.TopAppListConfig config = settingsStore.loadTopAppListConfig();
        List<String> availableKeys = new ArrayList<>(launcherApps.size());
        Map<String, LauncherApp> appsByKey = new HashMap<>();
        for (LauncherApp app : launcherApps) {
            String key = app.instanceKey();
            availableKeys.add(key);
            appsByKey.put(key, app);
        }
        TopAppListPolicy.State state = TopAppListPolicy.reconcile(
                availableKeys, config.configured, config.orderedKeys, config.selectedKeys);
        List<LauncherApp> orderedCandidates = new ArrayList<>(state.orderedKeys.size());
        List<LauncherApp> selectedApps = new ArrayList<>(state.selectedKeys.size());
        for (String key : state.orderedKeys) {
            LauncherApp app = appsByKey.get(key);
            if (app == null) {
                continue;
            }
            orderedCandidates.add(app);
            if (state.selectedKeys.contains(key)) {
                selectedApps.add(app);
            }
        }
        orderedTopAppCandidates = orderedCandidates;
        topAppStripApps = selectedApps;
        selectedTopAppInstanceKeys = new LinkedHashSet<>(state.selectedKeys);
    }

    private void saveTopAppListConfiguration(
            List<String> orderedKeys, Set<String> selectedKeys) {
        settingsStore.saveTopAppListConfig(orderedKeys, selectedKeys);
        reconcileTopAppListConfiguration();
        updateSettingsPageViews();
        rebuildTopChromeContent();
    }

    private void loadBuiltInDesktopApps() {
        try {
            builtInDesktopApps = launcherAppRepository.loadHomeApps();
        } catch (RuntimeException e) {
            builtInDesktopApps = Collections.emptyList();
            Log.w(TAG, "Loading system desktop applications failed", e);
        }
        ComponentName selectedComponent = settingsStore.getBuiltInDesktopComponent();
        oneStepDesktopSelected = settingsStore.isOneStepDesktopSelected();
        builtInDesktopApp = oneStepDesktopSelected
                ? null : findAppByComponent(builtInDesktopApps, selectedComponent);
        if (!oneStepDesktopSelected && builtInDesktopApp == null) {
            oneStepDesktopSelected = true;
            settingsStore.saveOneStepDesktop();
        }
        builtInDesktopResolutionFresh = true;
    }

    private void loadBuiltInDesktopAppsForStartup() {
        ComponentName selectedComponent = settingsStore.getBuiltInDesktopComponent();
        oneStepDesktopSelected = settingsStore.isOneStepDesktopSelected();
        if (!oneStepDesktopSelected && selectedComponent != null
                && directBootPrewarmDesktopApp != null
                && selectedComponent.equals(directBootPrewarmDesktopApp.componentName)) {
            builtInDesktopApp = directBootPrewarmDesktopApp;
            builtInDesktopApps = Collections.singletonList(directBootPrewarmDesktopApp);
            builtInDesktopResolutionFresh = true;
            return;
        }
        loadBuiltInDesktopApps();
    }

    private LauncherApp findAppByComponent(
            List<LauncherApp> apps, ComponentName componentName) {
        if (componentName == null || apps == null) {
            return null;
        }
        for (LauncherApp app : apps) {
            if (componentName.equals(app.componentName)) {
                return app;
            }
        }
        return null;
    }

    private void saveBuiltInDesktop(LauncherApp app) {
        if (app == null || launcherAppRepository == null) {
            return;
        }
        LauncherApp previousDesktop = oneStepDesktopSelected ? null : builtInDesktopApp;
        LauncherApp resolved;
        try {
            resolved = launcherAppRepository.loadHomeApp(app.componentName);
        } catch (RuntimeException e) {
            resolved = null;
        }
        if (resolved == null) {
            OneStepToast.makeText(this, "该桌面当前不可用", Toast.LENGTH_SHORT).show();
            loadBuiltInDesktopApps();
            updateSettingsPageViews();
            return;
        }
        boolean desktopChanged = previousDesktop == null
                || !previousDesktop.isSameInstance(resolved);
        builtInDesktopApp = resolved;
        oneStepDesktopSelected = false;
        settingsStore.saveBuiltInDesktopComponent(resolved.componentName);
        boolean replaced = false;
        List<LauncherApp> updatedApps = new ArrayList<>(builtInDesktopApps);
        for (int index = 0; index < updatedApps.size(); index++) {
            if (resolved.componentName.equals(updatedApps.get(index).componentName)) {
                updatedApps.set(index, resolved);
                replaced = true;
                break;
            }
        }
        if (!replaced) {
            updatedApps.add(resolved);
        }
        builtInDesktopApps = updatedApps;
        updateSettingsPageViews();
        OneStepToast.makeText(this, "已将“" + resolved.label + "”设为内置桌面",
                Toast.LENGTH_SHORT).show();
        if (desktopChanged) {
            LauncherApp selectedDesktop = resolved;
            stopPreviousBuiltInDesktop(previousDesktop,
                    () -> forceStopBuiltInDesktopBeforeRestart(
                            selectedDesktop, this::restartOneStepTask));
        }
    }

    private void stopPreviousBuiltInDesktop(LauncherApp previousDesktop, Runnable completion) {
        if (previousDesktop == null
                || TextUtils.equals(previousDesktop.packageName, getPackageName())) {
            mainHandler.post(completion);
            return;
        }
        int displayedSlot = findSlot(previousDesktop);
        if (displayedSlot >= 0 && isWindowSlotEnabled(displayedSlot)
                && windowViews[displayedSlot] != null) {
            dismissDisplayedBuiltInDesktop(displayedSlot, previousDesktop, completion);
            return;
        }
        String packageName = previousDesktop.packageName;
        int userId = previousDesktop.userId();
        boolean currentUser = previousDesktop.isCurrentUser();
        try {
            mediaRootExecutor.execute(() -> {
                ShellCommandResult result = runMainPrivilegedCommand(
                        "am force-stop --user " + userId + " " + mainShellQuote(packageName),
                        "force-stop previous built-in desktop " + packageName, true);
                if (!result.isSuccess() && currentUser) {
                    result = runMainPrivilegedCommand(
                            "am force-stop " + mainShellQuote(packageName),
                            "fallback force-stop previous built-in desktop "
                                    + packageName, true);
                }
                if (!result.isSuccess()) {
                    Log.e(TAG, "Force-stop previous built-in desktop failed: "
                            + packageName + " exit=" + result.exitCode);
                }
                mainHandler.post(completion);
            });
        } catch (RuntimeException e) {
            Log.w(TAG, "Queue previous built-in desktop stop failed: "
                    + e.getClass().getSimpleName());
            mainHandler.post(completion);
        }
    }

    private void forceStopBuiltInDesktopBeforeRestart(
            LauncherApp desktopApp, Runnable completion) {
        if (desktopApp == null
                || TextUtils.equals(desktopApp.packageName, getPackageName())) {
            mainHandler.post(completion);
            return;
        }
        String packageName = desktopApp.packageName;
        int userId = desktopApp.userId();
        boolean currentUser = desktopApp.isCurrentUser();
        try {
            mediaRootExecutor.execute(() -> {
                ShellCommandResult result = runMainPrivilegedCommand(
                        "am force-stop --user " + userId + " " + mainShellQuote(packageName),
                        "reset selected built-in desktop before OneStep restart "
                                + packageName, true);
                if (!result.isSuccess() && currentUser) {
                    result = runMainPrivilegedCommand(
                            "am force-stop " + mainShellQuote(packageName),
                            "fallback reset selected built-in desktop before OneStep restart "
                                    + packageName, true);
                }
                if (!result.isSuccess()) {
                    Log.e(TAG, "Reset selected built-in desktop failed: "
                            + packageName + " exit=" + result.exitCode);
                }
                mainHandler.post(completion);
            });
        } catch (RuntimeException e) {
            Log.w(TAG, "Queue selected built-in desktop reset failed: "
                    + e.getClass().getSimpleName());
            mainHandler.post(completion);
        }
    }

    /** True when a cross-display launch moved this task; OneStep restarts on that display. */
    private boolean checkHostDisplayChanged() {
        if (directBootHome || nonDefaultDisplayHomeRelay || !fullHomeInitialized
                || activityDestroyed || hostDisplayRestartPending) {
            return false;
        }
        int currentDisplayId = getActivityDisplayId();
        if (lastActivityDisplayId < 0) {
            lastActivityDisplayId = currentDisplayId;
            return false;
        }
        if (currentDisplayId == lastActivityDisplayId) {
            return false;
        }
        int previousDisplayId = lastActivityDisplayId;
        lastActivityDisplayId = currentDisplayId;
        hostDisplayRestartPending = true;
        Log.i(TAG, "Host display changed: " + previousDisplayId + " -> "
                + currentDisplayId + ", restarting OneStep");
        mainHandler.post(() -> restartOneStepForDisplayChange(currentDisplayId));
        return true;
    }

    private void restartOneStepForDisplayChange(int targetDisplayId) {
        if (activityDestroyed) {
            return;
        }
        // Stop pending callbacks before their executors are shut down, otherwise a
        // queued focus/host task can run against a terminated executor and crash the
        // process just before the replacement activity starts.
        activityResumed = false;
        cancelScheduledHostedDisplayFocus();
        activityDestroyed = true;
        if (floatingBallController != null) {
            floatingBallController.detach();
            floatingBallController = null;
        }
        prepareEmbeddedResourcesForDesktopRestart();
        Intent restartIntent = new Intent(this, MainActivity.class)
                .setAction(Intent.ACTION_MAIN)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                        | Intent.FLAG_ACTIVITY_CLEAR_TASK
                        | Intent.FLAG_ACTIVITY_NO_ANIMATION);
        try {
            android.app.ActivityOptions options = android.app.ActivityOptions.makeBasic();
            options.setLaunchDisplayId(targetDisplayId);
            startActivity(restartIntent, options.toBundle());
        } catch (RuntimeException optionsError) {
            Log.w(TAG, "Restart on display " + targetDisplayId
                    + " with options failed; retrying in current task", optionsError);
            try {
                startActivity(restartIntent);
            } catch (RuntimeException error) {
                Log.e(TAG, "Unable to restart OneStep for host display change", error);
                hostDisplayRestartPending = false;
                recreate();
                return;
            }
        }
        overridePendingTransition(0, 0);
        finish();
    }

    private void restartOneStepTask() {
        if (activityDestroyed) {
            return;
        }
        prepareEmbeddedResourcesForDesktopRestart();
        Intent restartIntent = new Intent(this, MainActivity.class)
                .setAction(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_HOME)
                .putExtra(EXTRA_SHOW_DESKTOP_HOME, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                        | Intent.FLAG_ACTIVITY_CLEAR_TASK
                        | Intent.FLAG_ACTIVITY_NO_ANIMATION);
        try {
            startActivity(restartIntent);
            overridePendingTransition(0, 0);
        } catch (ActivityNotFoundException | SecurityException e) {
            Log.e(TAG, "Unable to restart OneStep after built-in desktop change", e);
            recreate();
        }
    }

    @Override
    public void startActivity(Intent intent) {
        super.startActivity(intent);
    }

    @Override
    public void startActivity(Intent intent, @Nullable Bundle options) {
        super.startActivity(intent, options);
    }

    @Override
    public void startActivityForResult(Intent intent, int requestCode) {
        super.startActivityForResult(intent, requestCode);
    }

    @Override
    public void startActivityForResult(Intent intent, int requestCode, @Nullable Bundle options) {
        super.startActivityForResult(intent, requestCode, options);
    }

    private void prepareEmbeddedResourcesForDesktopRestart() {
        if (!suppressEmbeddedStarts) {
            suppressEmbeddedStarts = true;
            embeddedStartEpoch++;
            embeddedStartEpochStore.persist(embeddedStartEpoch);
        }
        mainSlotSwitchGeneration++;
        clearPendingMainSlotSwitch();
        releaseEmbeddedResources(true);
    }

    private void saveOneStepDesktop() {
        LauncherApp previousDesktop = oneStepDesktopSelected ? null : builtInDesktopApp;
        builtInDesktopApp = null;
        oneStepDesktopSelected = true;
        settingsStore.saveOneStepDesktop();
        updateSettingsPageViews();
        OneStepToast.makeText(this, "已将“OneStep桌面”设为内置桌面",
                Toast.LENGTH_SHORT).show();
        stopPreviousBuiltInDesktop(previousDesktop, () -> {
            if (activityDestroyed) {
                return;
            }
            rebuildDesktopHomeViews();
            requestDesktopHomeInMain();
        });
    }

    private List<LauncherApp> loadDefaultHomeCandidates() {
        if (launcherAppRepository == null) {
            return Collections.emptyList();
        }
        try {
            return launcherAppRepository.loadDefaultHomeApps();
        } catch (RuntimeException e) {
            Log.w(TAG, "Loading default HOME candidates failed", e);
            return Collections.emptyList();
        }
    }

    private void setDefaultHomeWithRoot(
            LauncherApp app, SettingsPanelController.DefaultHomeResultCallback callback) {
        if (app == null || callback == null) {
            return;
        }
        hookSettingsExecutor.execute(() -> {
            String targetPackage = mainShellQuote(app.packageName);
            String targetComponent = mainShellQuote(app.componentKey());
            int userId = app.userId();
            String command = "target_package=" + targetPackage + "\n"
                    + "target_component=" + targetComponent + "\n"
                    + "user_id=" + userId + "\n"
                    + "set_output=\"$(cmd package set-home-activity --user \"$user_id\" "
                    + "\"$target_component\" 2>&1)\"\n"
                    + "set_status=$?\n"
                    + "if [ \"$set_status\" -ne 0 ]; then\n"
                    + "  cmd role add-role-holder --user \"$user_id\" "
                    + "android.app.role.HOME \"$target_package\" 0 >/dev/null 2>&1\n"
                    + "fi\n"
                    + "attempt=0\n"
                    + "while [ \"$attempt\" -lt 10 ]; do\n"
                    + "  resolved=\"$(cmd package resolve-activity --brief --user "
                    + "\"$user_id\" -a android.intent.action.MAIN "
                    + "-c android.intent.category.HOME 2>&1)\"\n"
                    + "  case \"$resolved\" in\n"
                    + "    *\"$target_package/\"*) printf '%s\\n' \"$resolved\"; exit 0 ;;\n"
                    + "  esac\n"
                    + "  attempt=$((attempt + 1))\n"
                    + "  sleep 0.1\n"
                    + "done\n"
                    + "printf '%s\\n%s\\n' \"$set_output\" \"$resolved\"\n"
                    + "exit 1";
            ShellCommandResult result = runMainPrivilegedCommand(
                    command, "set default HOME to " + app.componentKey(), true);
            String message = result.isSuccess()
                    ? "已将“" + app.label + "”设为默认桌面"
                    : "设置“" + app.label + "”为默认桌面失败";
            mainHandler.post(() -> {
                if (!activityDestroyed) {
                    callback.onResult(result.isSuccess(), message);
                }
            });
        });
    }

    private void enableHyperOsGestureNavigation(
            SettingsPanelController.DefaultHomeResultCallback callback) {
        if (callback == null) {
            return;
        }
        hookSettingsExecutor.execute(() -> {
            String command = "marker_written=0\n"
                    + "state_helper=\n"
                    + "for module_dir in /data/adb/modules/onestep40_privapp "
                    + "/data/adb/modules/onestep4_ksu_privapp; do\n"
                    + "  if [ -d \"$module_dir\" ] && [ ! -e \"$module_dir/disable\" ] "
                    + "&& [ ! -e \"$module_dir/remove\" ]; then\n"
                    + "    mkdir -p \"$module_dir/hook-config\"\n"
                    + "    : > \"$module_dir/hook-config/enable-hyperos-third-party-gesture\"\n"
                    + "    chmod 0600 \"$module_dir/hook-config/enable-hyperos-third-party-gesture\"\n"
                    + "    if [ -x \"$module_dir/module-state.sh\" ]; then\n"
                    + "      state_helper=\"$module_dir/module-state.sh\"\n"
                    + "    fi\n"
                    + "    marker_written=1\n"
                    + "    break\n"
                    + "  fi\n"
                    + "done\n"
                    + "if [ -n \"$state_helper\" ]; then\n"
                    + "  \"$state_helper\" snapshot-navigation >/dev/null 2>&1\n"
                    + "fi\n"
                    + "settings put global force_fsg_nav_bar 1\n"
                    + "fsg_mode=\"$(settings get global force_fsg_nav_bar 2>/dev/null)\"\n"
                    + "if [ \"$fsg_mode\" = \"1\" ]; then\n"
                    + "  printf 'force_fsg_nav_bar=%s\\nmarker=%s\\n' "
                    + "\"$fsg_mode\" \"$marker_written\"\n"
                    + "  exit 0\n"
                    + "fi\n"
                    + "printf 'force_fsg_nav_bar=%s\\nmarker=%s\\n' "
                    + "\"$fsg_mode\" \"$marker_written\"\n"
                    + "exit 1";
            ShellCommandResult result = runMainPrivilegedCommand(
                    command, "enable HyperOS gesture navigation", true);
            String message = result.isSuccess()
                    ? "已启用 HyperOS 全面屏手势"
                    : "HyperOS 全面屏手势开关写入失败";
            mainHandler.post(() -> {
                if (!activityDestroyed) {
                    callback.onResult(result.isSuccess(), message);
                }
            });
        });
    }

    private SettingsPanelController createSettingsPanelController() {
        return new SettingsPanelController(this, new SettingsPanelController.Callbacks() {
            @Override public OneStepWindowView activeMainWindowView() {
                return activeMainSlot >= 0 && activeMainSlot < windowViews.length
                        ? windowViews[activeMainSlot] : null;
            }
            @Override public GradientDrawable panelBackground(
                    int fillColor, int strokeColor, float radius) {
                return makePanelBackground(fillColor, strokeColor, radius);
            }
            @Override public ImageView navigationIcon(int drawableResId, String description) {
                return createTopNavImageControl(drawableResId, description);
            }
            @Override public void applyBackground(ImageView target) {
                applyCurrentListBackground(target);
            }
            @Override public void pickBackground() { pickBackgroundFromGallery(); }
            @Override public void closeInternalSettings() {
                MainActivity.this.closeInternalSettingsAndRestoreSlot();
            }
            @Override public void previewCornerTrigger() { showCornerTriggerPreview(); }
            @Override public int oneStepTriggerAreaScalePct() {
                return oneStepTriggerAreaScalePct;
            }
            @Override public int cornerTriggerSensitivityPct() {
                return cornerTriggerSensitivityPct;
            }
            @Override public int topNavVerticalMarginScalePct() {
                return topNavVerticalMarginScalePct;
            }
            @Override public int topAppIconScalePct() { return topAppIconScalePct; }
            @Override public int topAppStripSpacingScalePct() {
                return topAppStripSpacingScalePct;
            }
            @Override public int topAppStripVerticalPaddingScalePct() {
                return topAppStripVerticalPaddingScalePct;
            }
            @Override public boolean topComponentsVisible() { return topComponentsVisible; }
            @Override public boolean topAppListVisible() { return topAppListVisible; }
            @Override public boolean statusBarSpacingEnabled() {
                return statusBarSpacingEnabled;
            }
            @Override public boolean topNavShowSeconds() { return topNavShowSeconds; }
            @Override public boolean verticalWindowLayout() { return verticalWindowLayout; }
            @Override public boolean floatingBallEnabled() { return floatingBallEnabled; }
            @Override public boolean floatingBallDockingEnabled() {
                return floatingBallDockingEnabled;
            }
            @Override public int floatingBallOpacity() { return floatingBallOpacity; }
            @Override public boolean logRecordingEnabled() { return logRecordingEnabled; }
            @Override public int hdmiDensity() { return hdmiDensity; }
            @Override public int floatingWindowCount() { return floatingWindowCount; }
            @Override public List<LauncherApp> topAppCandidates() {
                return new ArrayList<>(orderedTopAppCandidates);
            }
            @Override public Set<String> selectedTopAppInstanceKeys() {
                return new LinkedHashSet<>(selectedTopAppInstanceKeys);
            }
            @Override public void saveTopAppList(
                    List<String> orderedKeys, Set<String> selectedKeys) {
                MainActivity.this.saveTopAppListConfiguration(orderedKeys, selectedKeys);
            }
            @Override public List<LauncherApp> builtInDesktopApps() {
                return new ArrayList<>(builtInDesktopApps);
            }
            @Override public String builtInDesktopComponentKey() {
                return builtInDesktopApp == null ? "" : builtInDesktopApp.componentKey();
            }
            @Override public boolean oneStepDesktopSelected() {
                return oneStepDesktopSelected;
            }
            @Override public void refreshBuiltInDesktopApps() {
                MainActivity.this.loadBuiltInDesktopApps();
            }
            @Override public void saveOneStepDesktop() {
                MainActivity.this.saveOneStepDesktop();
            }
            @Override public void saveBuiltInDesktop(LauncherApp app) {
                MainActivity.this.saveBuiltInDesktop(app);
            }
            @Override public List<LauncherApp> defaultHomeCandidates() {
                return MainActivity.this.loadDefaultHomeCandidates();
            }
            @Override public List<LauncherApp> mouseToTouchAppCandidates() {
                return MainActivity.this.buildMouseToTouchAppCandidates();
            }
            @Override public void refreshMouseToTouchAppCandidates(
                    java.util.function.Consumer<List<LauncherApp>> callback) {
                refreshAppPickerCatalogsAsync(callback);
            }
            @Override public Set<String> mouseToTouchWhitelistPackages() {
                return settingsStore == null ? Collections.emptySet()
                        : settingsStore.loadMouseToTouchWhitelistPackages();
            }
            @Override public void saveMouseToTouchWhitelistPackages(Set<String> packages) {
                if (settingsStore != null) {
                    settingsStore.saveMouseToTouchWhitelistPackages(packages);
                }
            }
            @Override public void setDefaultHome(
                    LauncherApp app,
                    SettingsPanelController.DefaultHomeResultCallback callback) {
                MainActivity.this.setDefaultHomeWithRoot(app, callback);
            }
            @Override public void enableHyperOsGestureNavigation(
                    SettingsPanelController.DefaultHomeResultCallback callback) {
                MainActivity.this.enableHyperOsGestureNavigation(callback);
            }
            @Override public void saveOneStepTriggerAreaScale(int value) {
                MainActivity.this.saveOneStepTriggerAreaScale(value);
            }
            @Override public void saveCornerTriggerSensitivity(int value) {
                MainActivity.this.saveCornerTriggerSensitivity(value);
            }
            @Override public void saveTopNavVerticalMarginScale(int value) {
                MainActivity.this.saveTopNavVerticalMarginScale(value);
            }
            @Override public void saveTopAppIconScale(int value) {
                MainActivity.this.saveTopAppIconScale(value);
            }
            @Override public void saveTopAppStripSpacingScale(int value) {
                MainActivity.this.saveTopAppStripSpacingScale(value);
            }
            @Override public void saveTopAppStripVerticalPaddingScale(int value) {
                MainActivity.this.saveTopAppStripVerticalPaddingScale(value);
            }
            @Override public void saveTopComponentsVisible(boolean visible) {
                MainActivity.this.saveTopComponentsVisible(visible);
            }
            @Override public void saveTopAppListVisible(boolean visible) {
                MainActivity.this.saveTopAppListVisible(visible);
            }
            @Override public void saveStatusBarSpacingEnabled(boolean enabled) {
                MainActivity.this.saveStatusBarSpacingEnabled(enabled);
            }
            @Override public void saveTopNavShowSeconds(boolean showSeconds) {
                MainActivity.this.saveTopNavShowSeconds(showSeconds);
            }
            @Override public void saveVerticalWindowLayout(boolean enabled) {
                MainActivity.this.saveVerticalWindowLayout(enabled);
            }
            @Override public void saveLogRecordingEnabled(boolean enabled) {
                MainActivity.this.saveLogRecordingEnabled(enabled);
            }
            @Override public void saveFloatingBallEnabled(boolean enabled) {
                MainActivity.this.saveFloatingBallEnabled(enabled);
            }
            @Override public void saveFloatingBallDockingEnabled(boolean enabled) {
                MainActivity.this.saveFloatingBallDockingEnabled(enabled);
            }
            @Override public void saveFloatingBallOpacity(int opacityPct) {
                MainActivity.this.saveFloatingBallOpacity(opacityPct);
            }
            @Override public void saveHdmiDensity(int density) {
                MainActivity.this.saveHdmiDensity(density);
            }
            @Override public void saveFloatingWindowCount(int count) {
                MainActivity.this.saveFloatingWindowCount(count);
            }
            @Override public void exportSessionLog() {
                MainActivity.this.exportSessionLog();
            }
            @Override public boolean rootAuthorizationGranted() {
                return persistentRootShell.hasConfirmedRootAccess();
            }
            @Override public void requestRootAuthorization(
                    SettingsPanelController.RootAuthorizationResultCallback callback) {
                MainActivity.this.requestRootAuthorization(callback);
            }
            @Override public boolean openKernelSuManager() {
                return MainActivity.this.openKernelSuManager();
            }
            @Override public void loadZygiskHookSettings(
                    SettingsPanelController.HookSettingsResultCallback callback) {
                MainActivity.this.loadZygiskHookSettings(callback);
            }
            @Override public void saveZygiskHookSettings(
                    boolean secureWindowEnabled,
                    boolean statusBarOverlayEnabled,
                    boolean primaryHomeEnhancementEnabled,
                    boolean imageDragSharingEnabled,
                    SettingsPanelController.HookSettingsResultCallback callback) {
                MainActivity.this.saveZygiskHookSettings(
                        secureWindowEnabled, statusBarOverlayEnabled,
                        primaryHomeEnhancementEnabled, imageDragSharingEnabled,
                        callback);
            }
            @Override public void rebootDevice() {
                MainActivity.this.rebootDeviceForHookSettings();
            }
        });
    }

    private TopPanelController createTopPanelController() {
        return new TopPanelController(this, mediaRootExecutor,
                new TopPanelController.Callbacks() {
            @Override public boolean deferWindowSwitchUiWork(int flags) {
                return MainActivity.this.deferWindowSwitchUiWork(flags);
            }
            @Override public boolean pipActive() { return pipActive; }
            @Override public Rect pipRestoreBounds() { return new Rect(pipRestoreBounds); }
            @Override public boolean topComponentsVisible() { return topComponentsVisible; }
            @Override public boolean activityDestroyed() { return activityDestroyed; }
            @Override public void rebuildTopChromeContent() {
                MainActivity.this.rebuildTopChromeContent();
            }
            @Override public void setTopChromeVisible(boolean visible, boolean animate) {
                MainActivity.this.setTopChromeVisible(visible, animate);
            }
            @Override public void schedulePipDockBoundsUpdate() {
                MainActivity.this.schedulePipDockBoundsUpdate();
            }
            @Override public ShellCommandResult runPrivilegedCommand(
                    String command, String description, boolean logOutput) {
                return runMainPrivilegedCommand(command, description, logOutput);
            }
            @Override public String shellQuote(String value) {
                return mainShellQuote(value);
            }
            @Override public GradientDrawable panelBackground(
                    int fillColor, int strokeColor, float radius) {
                return makePanelBackground(fillColor, strokeColor, radius);
            }
            @Override public int topMediaPlayerTopMargin() {
                return getTopMediaPlayerTopMargin();
            }
            @Override public int topMediaAreaHeight() { return getTopMediaAreaHeight(); }
            @Override public int pipDockTopInset() { return getPipDockTopInset(); }
            @Override public FrameLayout rootContainer() { return rootContainer; }
            @Override public LauncherApp createLauncherApp(String packageName) {
                return createLauncherAppForPackage(packageName);
            }
            @Override public void addOrFocusApp(LauncherApp app) {
                openAppFromUser(app);
            }
            @Override public int dp(float value) { return MainActivity.this.dp(value); }
        });
    }

    private WindowAnimationController createWindowAnimationController() {
        return new WindowAnimationController(new WindowAnimationController.Callbacks() {
            @Override public OneStepWindowView[] windowViews() { return windowViews; }
            @Override public EmbeddedAppHost[] embeddedHosts() { return embeddedHosts; }
            @Override public LauncherApp[] windowApps() { return windowApps; }
            @Override public ViewGroup workspace() { return workspace; }
            @Override public Handler mainHandler() { return mainHandler; }
            @Override public int activeMainSlot() { return activeMainSlot; }
            @Override public void beginCriticalSection() {
                beginWindowSwitchAnimationCriticalSection();
            }
            @Override public void applyWindowZOrder() {
                MainActivity.this.applyWindowZOrder();
            }
            @Override public void refreshAllEmbeddedSlotLayouts() {
                MainActivity.this.refreshAllEmbeddedSlotLayouts();
            }
            @Override public void scheduleDeferredWorkFlush() {
                scheduleDeferredWindowSwitchWorkFlush();
            }
        });
    }

    private int getCornerTriggerSizePx() {
        return dp(oneStepTriggerAreaSizeDp(oneStepTriggerAreaScalePct));
    }

    private int getCornerTriggerDistancePx() {
        return Math.max(1, Math.round(dp(CORNER_TRIGGER_DISTANCE_DEFAULT_DP)
                * 100f / Math.max(1, cornerTriggerSensitivityPct)));
    }

    /**
     * Edge-swipe-back start band, driven by the same "corner trigger sensitivity"
     * setting as the corner gesture. Unlike the corner distance (which shrinks as
     * sensitivity rises), a wider start band is what makes the edge easier to
     * trigger, so this scales proportionally with the sensitivity percentage.
     */
    private int getEdgeBackTriggerWidthPx() {
        return Math.max(1, Math.round(dp(EDGE_BACK_TRIGGER_WIDTH_DEFAULT_DP)
                * Math.max(1, cornerTriggerSensitivityPct) / 100f));
    }

    private Uri getSelectedBackgroundUri() {
        return settingsStore == null ? null : settingsStore.getBackgroundUri();
    }

    @SuppressLint("MissingPermission")
    private Drawable loadCurrentListBackgroundDrawable() {
        Uri selectedUri = getSelectedBackgroundUri();
        if (selectedUri != null) {
            try (InputStream inputStream = getContentResolver().openInputStream(selectedUri)) {
                Drawable drawable = Drawable.createFromStream(inputStream, selectedUri.toString());
                if (drawable != null) {
                    return drawable;
                }
            } catch (IOException | RuntimeException ignored) {
            }
        }
        try {
            return WallpaperManager.getInstance(this).getDrawable();
        } catch (RuntimeException e) {
            return makeWallpaperFallback();
        }
    }

    private void applyCurrentListBackground(ImageView target) {
        target.setScaleType(ImageView.ScaleType.CENTER_CROP);
        target.setImageDrawable(loadCurrentListBackgroundDrawable());
    }

    private void refreshTopChromeBackground() {
        if (oneStepBackgroundView != null) {
            oneStepBackgroundView.refreshBackground();
        }
    }

    private void invalidateWindowPlaceholderBackgrounds() {
        for (OneStepWindowView windowView : windowViews) {
            if (windowView != null) {
                windowView.invalidatePlaceholderBackground();
            }
        }
    }

    private void showDesktopHomeInMain() {
        if (!desktopHomeRequestPending) {
            return;
        }
        if (activityDestroyed || activeMainSlot < 0 || activeMainSlot >= MAX_WINDOWS) {
            desktopHomeRequestPending = false;
            return;
        }
        if (isWindowAnimationRunning() || mainSlotSwitchPendingSlot >= 0
                || mainContentReplacementPendingSlot >= 0 || pendingMainAppStartSlot >= 0
                || pendingInternalSettingsSlot >= 0 || pendingDesktopHomeSlot >= 0) {
            mainHandler.removeCallbacks(showDesktopHomeRunnable);
            mainHandler.postDelayed(showDesktopHomeRunnable, 80L);
            return;
        }
        LauncherApp selectedDesktop = resolveBuiltInDesktopApp();
        if (selectedDesktop != null) {
            desktopHomeRequestPending = false;
            showBuiltInDesktopInMain(selectedDesktop);
            return;
        }
        int desktopSlot = findDesktopHomeSlot();
        if (desktopSlot == activeMainSlot) {
            desktopHomeRequestPending = false;
            return;
        }
        desktopHomeRequestPending = false;
        if (desktopSlot >= 0) {
            if (!embeddedSlotClosing[desktopSlot]) {
                switchMainSlot(desktopSlot, true);
            }
            return;
        }

        int emptySideSlot = findEmptySideSlot();
        boolean mainOccupied = windowApps[activeMainSlot] != null
                || isInternalSettingsSlot(activeMainSlot);
        AppLaunchPlacement placement = AppLaunchPlacement.decide(
                activeMainSlot, mainOccupied, emptySideSlot);
        switch (placement.action) {
            case START_IN_MAIN:
                windowViews[activeMainSlot].showDesktopHome();
                renderWindows();
                break;
            case START_IN_SIDE_AND_PROMOTE:
                stageDesktopHomeForMainPromotion(placement.targetSlot);
                break;
            case REPLACE_MAIN:
                replaceMainWithDesktopHome();
                break;
        }
    }

    private void sendBuiltInDesktopApp() {
        IRootInputBridgeService rootInputBridgeService = ShizukuServiceUtil.getRootInputBridgeService();
        LauncherApp launcherApp = resolveBuiltInDesktopApp();
        try {
            rootInputBridgeService.sendAppLaunchWhiteSet(new ArrayList<>(){{
                add(launcherApp != null ? launcherApp.componentName.getPackageName() : null);
            }});
        } catch (RemoteException e) {
            Log.e(TAG, "loadAppLaunchWhiteSet error: ", e);
            throw new RuntimeException(e);
        }
    }

    private LauncherApp resolveBuiltInDesktopApp() {
        if (oneStepDesktopSelected) {
            return null;
        }
        if (launcherAppRepository == null) {
            return null;
        }
        if (builtInDesktopApp == null) {
            loadBuiltInDesktopApps();
            updateSettingsPageViews();
            return builtInDesktopApp;
        }
        if (builtInDesktopResolutionFresh) {
            builtInDesktopResolutionFresh = false;
            return builtInDesktopApp;
        }
        try {
            LauncherApp resolved = launcherAppRepository.loadHomeApp(
                    builtInDesktopApp.componentName);
            if (resolved != null) {
                builtInDesktopApp = resolved;
                return resolved;
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "Resolving selected built-in desktop failed", e);
        }
        loadBuiltInDesktopApps();
        updateSettingsPageViews();
        return builtInDesktopApp;
    }

    private void showBuiltInDesktopInMain(LauncherApp desktopApp) {
        suppressEmbeddedStarts = false;
        int desktopSlot = findSlotByComponent(desktopApp.componentName);
        if (desktopSlot < 0) {
            addOrFocusApp(desktopApp);
            return;
        }

        windowApps[desktopSlot] = desktopApp;
        windowViews[desktopSlot].hideDesktopHome();
        boolean moveExistingDesktop = desktopSlot != activeMainSlot
                && !embeddedSlotClosing[desktopSlot];
        if (moveExistingDesktop) {
            renderWindows();
            switchMainSlot(desktopSlot, true);
            return;
        }

        EmbeddedAppHost host = embeddedHosts[desktopSlot];
        // OEM task callbacks can repeat during a recents animation. Reuse the existing desktop
        // task so its live Surface is never replaced by the blurred placeholder.
        boolean live = host != null && host.start(desktopApp);
        boolean revealPending = host instanceof RootVirtualDisplayHost
                && ((RootVirtualDisplayHost) host).isHostedSurfaceRevealPending(desktopApp);
        windowViews[desktopSlot].setLiveAppVisible(live && !revealPending);
        renderWindows();
        if (!live && host != null) {
            showEmbeddingHintIfNeeded(host.getUnavailableReason());
        }
    }

    private void requestDesktopHomeInMain() {
        desktopHomeRequestPending = true;
        showDesktopHomeInMain();
    }

    private void stageDesktopHomeForMainPromotion(int slot) {
        if (activityDestroyed || slot < 0 || slot >= MAX_WINDOWS || slot == activeMainSlot
                || windowApps[slot] != null || isInternalSettingsSlot(slot)
                || isDesktopHomeSlot(slot) || embeddedSlotClosing[slot]
                || !sideSlotOrder.contains(slot) || isWindowAnimationRunning()
                || mainSlotSwitchPendingSlot >= 0 || mainContentReplacementPendingSlot >= 0
                || pendingMainAppStartSlot >= 0 || pendingInternalSettingsSlot >= 0
                || pendingDesktopHomeSlot >= 0) {
            return;
        }
        pendingDesktopHomeSlot = slot;
        embeddedSyncGenerations[slot]++;
        windowViews[slot].setLiveAppVisible(false);
        switchMainSlot(slot, true);
    }

    private boolean isPendingDesktopHomeSlot(int slot) {
        return slot >= 0 && slot == pendingDesktopHomeSlot;
    }

    private void showPendingDesktopHomeAfterPromotion(int slot) {
        if (!isPendingDesktopHomeSlot(slot) || slot != activeMainSlot) {
            return;
        }
        pendingDesktopHomeSlot = -1;
        windowViews[slot].showDesktopHome();
        animateDesktopHomeAppear(slot);
    }

    private void replaceMainWithDesktopHome() {
        int slot = activeMainSlot;
        LauncherApp previousApp = windowApps[slot];
        EmbeddedAppHost previousHost = embeddedHosts[slot];
        boolean previousSettings = isInternalSettingsSlot(slot);
        OneStepWindowView windowView = windowViews[slot];
        if (windowView == null) {
            return;
        }
        if (previousApp == null && !previousSettings) {
            windowView.showDesktopHome();
            renderWindows();
            return;
        }

        if (previousApp != null && previousHost != null) {
            previousHost.invalidateTaskResolution();
        }
        mainSlotSwitchGeneration++;
        clearPendingMainSlotSwitch();
        final int replacementGeneration = ++mainContentReplacementGeneration;
        mainContentReplacementPendingSlot = slot;
        windowView.animate().cancel();
        windowView.setScaleX(1f);
        windowView.setScaleY(1f);
        windowView.setTranslationX(0f);
        windowView.setTranslationY(0f);
        windowView.animate()
                .alpha(0f)
                .setDuration(MAIN_APP_REPLACE_FADE_OUT_MS)
                .setInterpolator(new AccelerateDecelerateInterpolator())
                .withEndAction(() -> {
                    if (replacementGeneration != mainContentReplacementGeneration) {
                        return;
                    }
                    mainContentReplacementPendingSlot = -1;
                    boolean stillCurrent = previousApp != null
                            ? windowApps[slot] == previousApp
                            : previousSettings && isInternalSettingsSlot(slot);
                    if (activityDestroyed || slot != activeMainSlot || !stillCurrent) {
                        windowView.setAlpha(1f);
                        return;
                    }
                    if (previousApp != null) {
                        embeddedSyncGenerations[slot]++;
                        if (previousHost != null) {
                            previousHost.sendHome();
                        }
                        windowApps[slot] = null;
                        clearHostedAppRevealState(slot);
                    }
                    if (previousSettings) {
                        hideInternalSettingsPage();
                    }
                    renderWindows();
                    windowView.showDesktopHome();
                    Log.i(TAG, "Show desktop HOME in main slot " + slot);
                    animateDesktopHomeAppear(slot);
                })
                .start();
    }

    private boolean isDesktopHomeSlot(int slot) {
        return slot >= 0 && slot < MAX_WINDOWS && windowViews[slot] != null
                && windowViews[slot].isDesktopHomeShown();
    }

    int findDesktopHomeSlot() {
        for (int slot = 0; slot < MAX_WINDOWS; slot++) {
            if (isDesktopHomeSlot(slot)) {
                return slot;
            }
        }
        return -1;
    }

    /**
     * Slot whose bound content is the built-in desktop (HOME), or -1 when no
     * slot currently holds the desktop app. Looks at the slot bindings rather
     * than the rendered home view so it also detects a desktop parked in a
     * side slot that never draws its home surface.
     */
    private int findDesktopAppSlot() {
        LauncherApp desktopApp = resolveBuiltInDesktopApp();
        if (desktopApp == null || desktopApp.componentName == null) {
            return -1;
        }
        return findSlotByComponent(desktopApp.componentName);
    }

    private boolean isDisplayedMainDesktopSlot(int slot) {
        if (slot < 0 || slot >= MAX_WINDOWS || embeddedSlotClosing[slot]) {
            return false;
        }
        LauncherApp app = windowApps[slot];
        return isDesktopHomeSlot(slot) || (app != null && app.isHomeEntry());
    }

    private int findDisplayedMainDesktopSlot() {
        if (isDisplayedMainDesktopSlot(activeMainSlot)) {
            return activeMainSlot;
        }
        int otherMainSlot = getOtherMainSlot(activeMainSlot);
        if (otherMainSlot >= 0 && isDisplayedMainDesktopSlot(otherMainSlot)) {
            return otherMainSlot;
        }
        for (int slot : sideSlotOrder) {
            if (isWindowSlotEnabled(slot) && isDisplayedMainDesktopSlot(slot)) {
                return slot;
            }
        }
        return -1;
    }

    private void showPerformanceMonitorPage() {
        if (activityDestroyed || performanceMonitorController == null) {
            return;
        }
        if (performanceMonitorController.isVisible()) {
            performanceMonitorController.hide();
        } else {
            performanceMonitorController.show();
        }
    }

    private void showInternalSettingsPage() {
        Integer hdmiDisplayIdBridge = ExtDisplayUtil.getHdmiDisplayId(getApplicationContext());
        Integer displayId = hdmiDisplayIdBridge != null ? hdmiDisplayIdBridge : 0;
        DeviceUtil.bindDeviceToVirtualDisplay(SysServiceObjUtil.getInputManager(), 0, displayId);
        int expectedDisplayId = displayId == null
                ? Display.DEFAULT_DISPLAY : displayId;
        DeviceUtil.noteExpectedKeyboardDisplay(expectedDisplayId);
        DeviceUtil.noteExpectedMouseDisplay(expectedDisplayId);
        if (displayId != null && displayId > Display.DEFAULT_DISPLAY) {
            DeviceUtil.ensureLocalImePolicy(displayId);
        }
        Log.i(TAG, "2Focused hosted display=" + displayId);
        if (settingsPanelController == null || activeMainSlot < 0
                || activeMainSlot >= MAX_WINDOWS || isWindowAnimationRunning()
                || mainSlotSwitchPendingSlot >= 0 || mainContentReplacementPendingSlot >= 0
                || pendingMainAppStartSlot >= 0 || pendingInternalSettingsSlot >= 0
                || pendingDesktopHomeSlot >= 0) {
            return;
        }
        if (isInternalSettingsVisible()) {
            int settingsSlot = findInternalSettingsSlot();
            if (settingsSlot >= 0 && settingsSlot != activeMainSlot) {
                internalSettingsPreviousMainSlot = activeMainSlot;
                switchMainSlot(settingsSlot, true);
            } else {
                settingsPanelController.showInWindow(windowViews[activeMainSlot]);
            }
            return;
        }
        int emptySideSlot = findEmptySideSlot();
        AppLaunchPlacement placement = AppLaunchPlacement.decide(
                activeMainSlot, windowApps[activeMainSlot] != null
                        || isDesktopHomeSlot(activeMainSlot), emptySideSlot);
        if (placement.action == AppLaunchPlacement.Action.START_IN_SIDE_AND_PROMOTE) {
            stageInternalSettingsForMainPromotion(placement.targetSlot);
            return;
        }
        if (placement.action == AppLaunchPlacement.Action.REPLACE_MAIN) {
            replaceMainWithInternalSettings();
            return;
        }
        settingsPanelController.showInWindow(windowViews[activeMainSlot]);
        animateInternalSettingsAppear(activeMainSlot);
    }

    private void hideInternalSettingsPage() {
        pendingInternalSettingsSlot = -1;
        internalSettingsPreviousMainSlot = -1;
        settingsPanelController.hide();
    }

    /** Settings' own back control and the system back key both shrink its slot. */
    private void closeInternalSettingsAndRestoreSlot() {
        boolean settingsInActiveMain = isInternalSettingsSlot(activeMainSlot);
        int previousMainSlot = internalSettingsPreviousMainSlot;
        hideInternalSettingsPage();
        if (!settingsInActiveMain || previousMainSlot < 0
                || previousMainSlot >= MAX_WINDOWS
                || previousMainSlot == activeMainSlot
                || embeddedSlotClosing[previousMainSlot]
                || (windowApps[previousMainSlot] == null
                && !isDesktopHomeSlot(previousMainSlot))) {
            return;
        }
        Log.i(TAG, "关闭设置页面，主 slot 恢复为 " + previousMainSlot
                + "（设置 slot 缩回侧边）");
        switchMainSlot(previousMainSlot, true);
    }

    private boolean isInternalSettingsVisible() {
        return settingsPanelController != null && settingsPanelController.isVisible();
    }

    private boolean isInternalSettingsSlot(int slot) {
        return settingsPanelController != null && slot >= 0 && slot < MAX_WINDOWS
                && settingsPanelController.isShownInWindow(windowViews[slot]);
    }

    private int findInternalSettingsSlot() {
        for (int slot = 0; slot < MAX_WINDOWS; slot++) {
            if (isInternalSettingsSlot(slot)) {
                return slot;
            }
        }
        return -1;
    }

    private void updateSettingsPageViews() {
        if (settingsPanelController != null) {
            settingsPanelController.refresh();
        }
    }

    private void saveGridLayout(int rows, int columns) {
        if (!isSupportedGridLayout(rows, columns)) {
            return;
        }
        desktopGridRows = rows;
        desktopGridColumns = columns;
        settingsStore.saveGridLayout(rows, columns);
        updateSettingsPageViews();
        rebuildDesktopHomeViews();
    }

    private void saveOneStepTriggerAreaScale(int scalePct) {
        int sanitized = sanitizeOneStepTriggerAreaScale(scalePct);
        if (sanitized != oneStepTriggerAreaScalePct) {
            oneStepTriggerAreaScalePct = sanitized;
            settingsStore.saveOneStepTriggerAreaScale(sanitized);
            updateCornerTriggerBounds();
            updateSettingsPageViews();
        }
    }

    private void saveCornerTriggerSensitivity(int sensitivityPct) {
        int sanitized = sanitizeCornerTriggerSensitivity(sensitivityPct);
        if (sanitized == cornerTriggerSensitivityPct) {
            return;
        }
        cornerTriggerSensitivityPct = sanitized;
        settingsStore.saveCornerTriggerSensitivity(sanitized);
        updateSettingsPageViews();
    }

    private void saveTopAppIconScale(int scalePct) {
        int sanitized = sanitizeTopAppIconScale(scalePct);
        if (sanitized == topAppIconScalePct) {
            return;
        }
        topAppIconScalePct = sanitized;
        settingsStore.saveTopAppIconScale(sanitized);
        updateSettingsPageViews();
        rebuildTopChromeContent();
    }

    private void saveTopAppStripSpacingScale(int scalePct) {
        int sanitized = sanitizeTopAppStripSpacingScale(scalePct);
        if (sanitized == topAppStripSpacingScalePct) {
            return;
        }
        topAppStripSpacingScalePct = sanitized;
        settingsStore.saveTopAppStripSpacingScale(sanitized);
        updateSettingsPageViews();
        rebuildTopChromeContent();
    }

    private void saveTopAppStripVerticalPaddingScale(int scalePct) {
        int sanitized = sanitizeTopAppStripVerticalPaddingScale(scalePct);
        if (sanitized == topAppStripVerticalPaddingScalePct) {
            return;
        }
        topAppStripVerticalPaddingScalePct = sanitized;
        settingsStore.saveTopAppStripVerticalPaddingScale(sanitized);
        updateSettingsPageViews();
        rebuildTopChromeContent();
    }

    private void saveTopNavShowSeconds(boolean showSeconds) {
        if (showSeconds == topNavShowSeconds) {
            return;
        }
        topNavShowSeconds = showSeconds;
        if (settingsStore != null) {
            settingsStore.saveTopNavShowSeconds(showSeconds);
        }
        updateTopNavClockFormat();
    }

    private void saveTopAppListVisible(boolean visible) {
        if (visible == topAppListVisible) {
            return;
        }
        topAppListVisible = visible;
        if (settingsStore != null) {
            settingsStore.saveTopAppListVisible(visible);
        }
        if (!visible && imageDragSessionController != null) {
            imageDragSessionController.cancel();
        }
        rebuildTopChromeContent();
        applyWindowLayout(false);
        schedulePipDockBoundsUpdate();
        scheduleEmbeddedSlotRefresh(true);
    }

    private void saveTopComponentsVisible(boolean visible) {
        if (visible == topComponentsVisible) {
            return;
        }
        topComponentsVisible = visible;
        settingsStore.saveTopComponentsVisible(visible);
        if (!visible) {
            requestPipUndock();
        }
        updateSettingsPageViews();
        rebuildTopChromeContent();
        scheduleEmbeddedSlotRefresh(true);
    }

    private void saveStatusBarSpacingEnabled(boolean enabled) {
        if (enabled == statusBarSpacingEnabled) {
            return;
        }
        statusBarSpacingEnabled = enabled;
        settingsStore.saveStatusBarSpacingEnabled(enabled);
        applyStatusBarForCurrentMode();
        updateSettingsPageViews();
        rebuildTopChromeContent();
        scheduleEmbeddedSlotRefresh(true);
    }

    private void saveVerticalWindowLayout(boolean enabled) {
        if (enabled == verticalWindowLayout) {
            return;
        }
        verticalWindowLayout = enabled;
        settingsStore.saveVerticalWindowLayout(enabled);
        updateSettingsPageViews();
        rebuildTopChromeContent();
        applyWindowLayout(true);
        scheduleEmbeddedSlotRefresh();
    }

    private void saveFloatingBallDockingEnabled(boolean enabled) {
        if (enabled == floatingBallDockingEnabled) {
            return;
        }
        floatingBallDockingEnabled = enabled;
        if (settingsStore != null) {
            settingsStore.saveFloatingBallDockingEnabled(enabled);
        }
        if (floatingBallController != null) {
            floatingBallController.onSettingsChanged();
        }
    }

    private void saveFloatingBallOpacity(int opacityPct) {
        int sanitized = Math.max(OneStepSettings.FLOATING_BALL_OPACITY_MIN,
                Math.min(OneStepSettings.FLOATING_BALL_OPACITY_MAX, opacityPct));
        if (sanitized == floatingBallOpacity) {
            return;
        }
        floatingBallOpacity = sanitized;
        if (settingsStore != null) {
            settingsStore.saveFloatingBallOpacity(sanitized);
        }
        if (floatingBallController != null) {
            floatingBallController.onSettingsChanged();
        }
    }

    private void saveFloatingBallEnabled(boolean enabled) {
        if (enabled == floatingBallEnabled) {
            return;
        }
        floatingBallEnabled = enabled;
        if (settingsStore != null) {
            settingsStore.saveFloatingBallEnabled(enabled);
        }
        if (floatingBallController != null) {
            floatingBallController.refresh();
        }
        refreshMinimizedWindowDock();
    }

    private void saveLogRecordingEnabled(boolean enabled) {
        if (enabled == logRecordingEnabled) {
            return;
        }
        logRecordingEnabled = enabled;
        settingsStore.saveLogRecordingEnabled(enabled);
        if (enabled) {
            startSessionLogRecording();
        } else {
            stopSessionLogRecording();
        }
        updateSettingsPageViews();
    }

    private void startSessionLogRecording() {
        if (sessionLogRecorder != null) {
            return;
        }
        sessionLogRecorder = new SessionLogRecorder(getApplicationContext());
        sessionLogRecorder.start();
    }

    private void stopSessionLogRecording() {
        SessionLogRecorder recorder = sessionLogRecorder;
        sessionLogRecorder = null;
        if (recorder != null) {
            recorder.close();
        }
    }

    private void saveFloatingWindowCount(int count) {
        int sanitized = sanitizeFloatingWindowCount(count);
        if (!OneStepSettings.canUseFloatingWindowCount(sanitized)) {
            OneStepToast.makeText(this, "不支持该浮窗数量",
                    Toast.LENGTH_SHORT).show();
            return;
        }
        if (sanitized == floatingWindowCount) {
            return;
        }
        floatingWindowCount = sanitized;
        settingsStore.saveFloatingWindowCount(sanitized);
        updateSettingsPageViews();
        closeFloatingWindowsBeyondLimit();
    }

    /** Closes windows whose slot index no longer fits the configured count. */
    private void closeFloatingWindowsBeyondLimit() {
        int limit = floatingWindowLimit();
        for (int i = floatingWindowControllers.length - 1; i >= limit; i--) {
            VirtualWindowController controller = floatingWindowControllers[i];
            if (controller != null && controller.isShowing()) {
                controller.closeWindow(true);
            }
        }
    }

    private void saveTopNavVerticalMarginScale(int scalePct) {
        int sanitized = sanitizeTopNavVerticalMarginScale(scalePct);
        if (sanitized == topNavVerticalMarginScalePct) {
            return;
        }
        topNavVerticalMarginScalePct = sanitized;
        settingsStore.saveTopNavVerticalMarginScale(sanitized);
        updateSettingsPageViews();
        rebuildTopChromeContent();
    }

    private void pickBackgroundFromGallery() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("image/*");
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        try {
            startActivityForResult(intent, REQUEST_PICK_BACKGROUND);
        } catch (ActivityNotFoundException e) {
            Intent fallback = new Intent(Intent.ACTION_GET_CONTENT);
            fallback.setType("image/*");
            fallback.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            try {
                startActivityForResult(fallback, REQUEST_PICK_BACKGROUND);
            } catch (ActivityNotFoundException ignored) {
                OneStepToast.makeText(this, "找不到相册应用", Toast.LENGTH_SHORT).show();
            }
        }
    }

    private void saveSelectedBackground(Uri uri, int flags) {
        if (uri == null) {
            return;
        }
        int readFlag = flags & Intent.FLAG_GRANT_READ_URI_PERMISSION;
        if (readFlag != 0) {
            try {
                getContentResolver().takePersistableUriPermission(uri, readFlag);
            } catch (RuntimeException ignored) {
            }
        }
        settingsStore.saveBackgroundUri(uri);
        updateSettingsPageViews();
        refreshTopChromeBackground();
        rebuildDesktopHomeViews();
        syncSelectedBackgroundToSystem(uri);
    }

    private void syncSelectedBackgroundToSystem(Uri uri) {
        try {
            wallpaperExecutor.execute(() -> {
                try (InputStream inputStream = getContentResolver().openInputStream(uri)) {
                    if (inputStream == null) {
                        throw new IOException("Background image stream unavailable");
                    }
                    WallpaperManager wallpaperManager = WallpaperManager.getInstance(this);
                    if (!wallpaperManager.isWallpaperSupported()
                            || !wallpaperManager.isSetWallpaperAllowed()) {
                        throw new SecurityException("Setting the system wallpaper is disabled");
                    }
                    wallpaperManager.setStream(inputStream, null, true,
                            WallpaperManager.FLAG_SYSTEM);
                    Log.i(TAG, "System wallpaper synchronized with OneStep background");
                } catch (IOException | RuntimeException e) {
                    Log.w(TAG, "Synchronize system wallpaper failed: "
                            + e.getClass().getSimpleName(), e);
                    mainHandler.post(() -> {
                        if (!activityDestroyed) {
                            OneStepToast.makeText(this, "系统壁纸同步失败", Toast.LENGTH_SHORT).show();
                        }
                    });
                }
            });
        } catch (RuntimeException e) {
            Log.w(TAG, "Schedule system wallpaper synchronization failed: "
                    + e.getClass().getSimpleName(), e);
        }
    }

    private void rebuildDesktopHomeViews() {
        for (OneStepWindowView windowView : windowViews) {
            if (windowView != null) {
                windowView.rebuildDesktopHomeIfNeeded();
            }
        }
        renderWindows();
    }

    private LinearLayout createAppRows(int startIndex, int count, int columns, int cellHeightDp,
                                      int iconSizeDp, float textSizeDp, boolean showLabel) {
        LinearLayout rows = new LinearLayout(this);
        rows.setOrientation(LinearLayout.VERTICAL);

        int available = Math.min(count, Math.max(0, launcherApps.size() - startIndex));
        int rowCount = Math.max(1, (available + columns - 1) / columns);
        for (int rowIndex = 0; rowIndex < rowCount; rowIndex++) {
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER);
            rows.addView(row, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(cellHeightDp)));

            for (int column = 0; column < columns; column++) {
                int appIndex = startIndex + rowIndex * columns + column;
                FrameLayout cell = new FrameLayout(this);
                row.addView(cell, new LinearLayout.LayoutParams(0,
                        ViewGroup.LayoutParams.MATCH_PARENT, 1f));

                if (appIndex >= launcherApps.size() || appIndex >= startIndex + count) {
                    continue;
                }

                LauncherApp app = launcherApps.get(appIndex);
                AppShortcutView shortcut = new AppShortcutView(this, showLabel, iconSizeDp, textSizeDp);
                shortcut.bind(app);
                shortcut.setOnClickListener(v -> openAppFromUser(app));
                cell.addView(shortcut, matchFrame());
                shortcutViews.add(shortcut);
            }
        }
        return rows;
    }

    private void createEmbeddedHosts() {
        for (int i = 0; i < MAX_WINDOWS; i++) {
            installFreshEmbeddedHost(i);
        }
    }

    private void prewarmRootInputBridge() {
        for (EmbeddedAppHost host : embeddedHosts) {
            if (!(host instanceof RootVirtualDisplayHost)) {
                continue;
            }
            RootVirtualDisplayHost rootHost = (RootVirtualDisplayHost) host;
            if (!rootHost.hasRootAccess()) {
                return;
            }
            rootHost.ensureRootInputBridgeStarted();
            rootHost.cleanupStaleTasksForPackages(
                    CrossAppLaunchRoutingPolicy.preservedCallerTargetPackages(),
                    android.os.Process.myUserHandle().hashCode());
            return;
        }
    }

    private void startPipMonitoring() {
        if (activityDestroyed || pipMonitoringActive) {
            return;
        }
        pipMonitoringActive = true;
        pipMonitorGeneration++;
        mainHandler.removeCallbacks(pipMonitorRunnable);
        mainHandler.post(pipMonitorRunnable);
    }

    private void stopPipMonitoring(boolean restorePosition) {
        pipMonitoringActive = false;
        pipMonitorGeneration++;
        pipQueryInFlight = false;
        mainHandler.removeCallbacks(pipMonitorRunnable);
        mainHandler.removeCallbacks(pipDockBoundsUpdateRunnable);
        if (restorePosition) {
            requestPipUndock();
        }
    }

    private void queryPipStateAsync() {
        if (!pipMonitoringActive || activityDestroyed || pipQueryInFlight) {
            return;
        }
        RootVirtualDisplayHost host = findPipBridgeHost();
        if (host == null) {
            scheduleNextPipQuery(PIP_MONITOR_RETRY_INTERVAL_MS);
            return;
        }
        final int generation = pipMonitorGeneration;
        pipQueryInFlight = true;
        try {
            pipDockExecutor.execute(() -> {
                PinnedTaskState state = host.queryPinnedTaskState();
                mainHandler.post(() -> {
                    if (!pipMonitoringActive || activityDestroyed
                            || generation != pipMonitorGeneration) {
                        return;
                    }
                    pipQueryInFlight = false;
                    if (state != null) {
                        applyPinnedTaskState(state);
                    }
                    scheduleNextPipQuery(state == null || !state.active
                            ? PIP_MONITOR_RETRY_INTERVAL_MS : PIP_MONITOR_INTERVAL_MS);
                });
            });
        } catch (RuntimeException e) {
            pipQueryInFlight = false;
            scheduleNextPipQuery(PIP_MONITOR_RETRY_INTERVAL_MS);
        }
    }

    private void scheduleNextPipQuery(long delayMs) {
        if (!pipMonitoringActive || activityDestroyed) {
            return;
        }
        mainHandler.removeCallbacks(pipMonitorRunnable);
        mainHandler.postDelayed(pipMonitorRunnable, delayMs);
    }

    private void applyPinnedTaskState(PinnedTaskState state) {
        if (!state.active) {
            boolean wasActive = pipActive;
            pipActive = false;
            pipDockApplied = false;
            pipTaskId = -1;
            pipRestoreBounds.setEmpty();
            if (wasActive) {
                rebuildTopChromeContent();
            }
            return;
        }

        boolean taskChanged = pipTaskId != state.taskId;
        float previousAspectRatio = getPipAspectRatio();
        if (taskChanged || (!pipDockApplied && !multiWindowMode)) {
            pipRestoreBounds.set(state.bounds);
        }
        boolean aspectRatioChanged = Math.abs(previousAspectRatio - getPipAspectRatio()) > 0.01f;
        boolean needsRebuild = !pipActive || taskChanged || aspectRatioChanged;
        pipActive = true;
        pipTaskId = state.taskId;
        if (taskChanged) {
            pipDockApplied = false;
        }
        if (needsRebuild) {
            rebuildTopChromeContent();
        }
        schedulePipDockBoundsUpdate();
    }

    private RootVirtualDisplayHost findPipBridgeHost() {
        for (EmbeddedAppHost host : embeddedHosts) {
            if (host instanceof RootVirtualDisplayHost
                    && ((RootVirtualDisplayHost) host).hasRootAccess()) {
                return (RootVirtualDisplayHost) host;
            }
        }
        return null;
    }

    private void schedulePipDockBoundsUpdate() {
        mainHandler.removeCallbacks(pipDockBoundsUpdateRunnable);
        if (!shouldDockPip()) {
            return;
        }
        mainHandler.post(pipDockBoundsUpdateRunnable);
    }

    private boolean shouldDockPip() {
        FrameLayout pipDockSlot = topPanelController == null
                ? null : topPanelController.getPipDockSlot();
        return pipMonitoringActive && pipActive && pipTaskId > 0
                && multiWindowMode && !exitOneStepPending && pipDockSlot != null;
    }

    private void requestPipDockFromSlot() {
        if (!shouldDockPip() || pipDockInFlight || topChromeContainer == null
                || Math.abs(topChromeContainer.getTranslationY()) > 0.5f) {
            return;
        }
        Rect targetBounds = new Rect();
        FrameLayout pipDockSlot = topPanelController.getPipDockSlot();
        if (pipDockSlot == null || !pipDockSlot.getGlobalVisibleRect(targetBounds)
                || targetBounds.width() < dp(48) || targetBounds.height() < dp(48)
                || pipRestoreBounds.isEmpty()) {
            return;
        }
        RootVirtualDisplayHost host = findPipBridgeHost();
        if (host == null) {
            return;
        }
        final int taskId = pipTaskId;
        final Rect restoreBounds = new Rect(pipRestoreBounds);
        final Rect requestedBounds = new Rect(targetBounds);
        pipDockInFlight = true;
        try {
            pipDockExecutor.execute(() -> {
                boolean success = host.dockPinnedTask(taskId, requestedBounds, restoreBounds);
                mainHandler.post(() -> {
                    pipDockInFlight = false;
                    if (activityDestroyed || taskId != pipTaskId) {
                        return;
                    }
                    if (success && shouldDockPip()) {
                        pipDockApplied = true;
                    }
                });
            });
        } catch (RuntimeException e) {
            pipDockInFlight = false;
        }
    }

    private void requestPipUndock() {
        if (pipTaskId <= 0 || pipRestoreBounds.isEmpty()) {
            pipDockApplied = false;
            return;
        }
        RootVirtualDisplayHost host = findPipBridgeHost();
        if (host == null) {
            return;
        }
        final int taskId = pipTaskId;
        final Rect restoreBounds = new Rect(pipRestoreBounds);
        pipDockApplied = false;
        try {
            pipDockExecutor.execute(() -> host.undockPinnedTask(taskId, restoreBounds));
        } catch (RuntimeException ignored) {
        }
    }

    private void installFreshEmbeddedHost(int slot) {
        if (slot < 0 || slot >= MAX_WINDOWS || windowViews[slot] == null) {
            return;
        }
        if (slot == 0 && directBootBridgePrewarmHost != null
                && directBootPrewarmDesktopApp != null && builtInDesktopApp != null
                && directBootPrewarmDesktopApp.isSameInstance(builtInDesktopApp)) {
            RootVirtualDisplayHost prewarmHost = directBootBridgePrewarmHost;
            directBootBridgePrewarmHost = null;
            directBootPrewarmDesktopApp = null;
            prewarmHost.completeDirectBootPrewarm();
            embeddedHosts[slot] = prewarmHost;
            windowViews[slot].attachEmbeddedHost(prewarmHost.getView());
            Log.i(TAG, "Adopted Direct Boot virtual display for slot " + slot
                    + ": display=" + prewarmHost.getDisplayId());
            return;
        }
        EmbeddedAppHost host = createEmbeddedHost(this, slot);
        embeddedHosts[slot] = host;
        if (host.isAvailable()) {
            windowViews[slot].attachEmbeddedHost(host.getView());
            Log.i(TAG, "Embedded host ready for slot " + slot);
        } else {
            Log.w(TAG, "Embedded host unavailable for slot " + slot + ": "
                    + host.getUnavailableReason());
        }
    }

    private EmbeddedAppHost createEmbeddedHost(Context context, int slot) {
        EmbeddedAppHost rootHost = new RootVirtualDisplayHost(
                this, context, slot, rootVirtualDisplayCallbacks);
        if (rootHost.isAvailable()) {
            Log.i(TAG, "Using high-resolution virtual display host for slot " + slot);
            return rootHost;
        }
        Log.i(TAG, "Root virtual display host unavailable for slot " + slot + ": "
                + rootHost.getUnavailableReason());

        if (hasGrantedSystemEmbeddingPermission()) {
            EmbeddedAppHost systemHost = createHiddenActivityViewHost(context);
            if (systemHost.isAvailable()) {
                Log.i(TAG, "Using system ActivityView host for slot " + slot);
                return systemHost;
            }
            Log.i(TAG, "System ActivityView host unavailable for slot " + slot + ": "
                    + systemHost.getUnavailableReason());
        }

        return createHiddenActivityViewHost(context);
    }

    private HiddenActivityViewHost createHiddenActivityViewHost(Context context) {
        return new HiddenActivityViewHost(
                context, () -> !suppressEmbeddedStarts, this::closeHiddenActivityViewApp);
    }

    private void closeHiddenActivityViewApp(LauncherApp app, Runnable onClosed) {
        Runnable finish = () -> {
            if (onClosed != null) {
                onClosed.run();
            }
        };
        String packageName = app == null ? "" : app.packageName;
        if (TextUtils.isEmpty(packageName)) {
            mainHandler.post(finish);
            return;
        }
        if (!DismissedAppClosePolicy.shouldForceStop(app.isHomeEntry())) {
            Log.i(TAG, "Keep HOME package running after ActivityView dismissal: "
                    + packageName);
            mainHandler.post(finish);
            return;
        }
        try {
            mediaRootExecutor.execute(() -> {
                int userId = app.userId();
                ShellCommandResult result = runMainPrivilegedCommand(
                        "am force-stop --user " + userId + " " + mainShellQuote(packageName),
                        "force-stop dismissed ActivityView app " + packageName, true);
                if (!result.isSuccess() && app.isCurrentUser()) {
                    result = runMainPrivilegedCommand(
                            "am force-stop " + mainShellQuote(packageName),
                            "fallback force-stop dismissed ActivityView app " + packageName, true);
                }
                if (!result.isSuccess()) {
                    Log.e(TAG, "Force-stop dismissed ActivityView app failed: "
                            + packageName + " exit=" + result.exitCode);
                }
                mainHandler.post(finish);
            });
        } catch (RuntimeException e) {
            Log.w(TAG, "Queue dismissed ActivityView close failed: "
                    + e.getClass().getSimpleName());
            mainHandler.post(finish);
        }
    }

    private ImageDragSessionController createImageDragSessionController() {
        return new ImageDragSessionController(
                new ImageDragSessionController.Callbacks() {
                    @Override public ViewGroup previewContainer() {
                        return rootContainer;
                    }

                    @Override public int previewDisplayId() {
                        return getActivityDisplayId();
                    }

                    @Override public View workspace() { return workspace; }
                    @Override public Rect[] windowFrames() { return calculateWindowRects(); }
                    @Override public int slotCount() { return MAX_WINDOWS; }

                    @Override public boolean canDropOnSlot(
                            int sourceSlot, int candidateSlot) {
                        return candidateSlot >= 0 && candidateSlot < MAX_WINDOWS
                                && candidateSlot != sourceSlot
                                && isWindowSlotEnabled(candidateSlot)
                                && !embeddedSlotClosing[candidateSlot]
                                && windowApps[candidateSlot] != null;
                    }

                    @Override public void cancelInjectedSourceTouch(int sourceSlot) {
                        EmbeddedAppHost host = sourceSlot >= 0 && sourceSlot < MAX_WINDOWS
                                ? embeddedHosts[sourceSlot] : null;
                        if (host instanceof RootVirtualDisplayHost) {
                            ((RootVirtualDisplayHost) host).cancelInjectedTouchForImageDrag();
                        }
                    }

                    @Override public void showShareTargets(String mimeType) {
                        showImageDragShareTargets(mimeType);
                    }

                    @Override public int findShareTarget(float rawX, float rawY) {
                        return findImageDragShareTarget(rawX, rawY);
                    }

                    @Override public void setHoveredShareTarget(int targetIndex) {
                        setHoveredImageDragShareTarget(targetIndex);
                    }

                    @Override public void hideShareTargets() {
                        hideImageDragShareTargets();
                    }

                    @Override public void deliverToShareTarget(
                            int targetIndex, File imageFile,
                            String mimeType, Uri sourceUri) {
                        deliverDraggedImageToShareTarget(
                                targetIndex, imageFile, mimeType, sourceUri);
                    }

                    @Override public void deliverToSlot(
                            int slot, File imageFile, String mimeType, Uri sourceUri) {
                        deliverDraggedImage(slot, imageFile, mimeType, sourceUri);
                    }

                    @Override public int dp(float value) {
                        return MainActivity.this.dp(value);
                    }
                });
    }

    private boolean canAcceptImageDragSource(
            int callingUid, int sourceDisplayId, String sourcePackage) {
        if (callingUid <= 0
                || !ImageDragSourcePolicy.isAllowed(sourcePackage, sourceDisplayId)) {
            return false;
        }
        String[] packages = getPackageManager().getPackagesForUid(callingUid);
        boolean packageMatches = false;
        if (packages != null) {
            for (String packageName : packages) {
                if (TextUtils.equals(sourcePackage, packageName)) {
                    packageMatches = true;
                    break;
                }
            }
        }
        return packageMatches && runOnMainBlocking(() -> {
            RootVirtualDisplayHost sourceHost = findRootVirtualDisplayHost(sourceDisplayId);
            if (sourceHost == null || !sourceHost.hasActiveTouchForImageDrag()) {
                return false;
            }
            int sourceSlot = sourceHost.getSlot();
            LauncherApp sourceApp = sourceSlot >= 0 && sourceSlot < MAX_WINDOWS
                    ? windowApps[sourceSlot] : null;
            return sourceApp != null && isWindowSlotEnabled(sourceSlot)
                    && !embeddedSlotClosing[sourceSlot]
                    && TextUtils.equals(sourcePackage, sourceApp.packageName);
        }, 500L);
    }

    private boolean beginImageDragFileBlocking(
            int sourceDisplayId, String sourcePackage, File imageFile,
            String mimeType, Uri sourceUri) {
        return runOnMainBlocking(() -> beginImageDragOnMain(
                sourceDisplayId, sourcePackage, imageFile, mimeType, sourceUri),
                IMAGE_DRAG_CALLBACK_TIMEOUT_MS);
    }

    private boolean runOnMainBlocking(BooleanSupplier operation, long timeoutMs) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            return operation.getAsBoolean();
        }
        AtomicBoolean accepted = new AtomicBoolean();
        AtomicBoolean expired = new AtomicBoolean();
        CountDownLatch handled = new CountDownLatch(1);
        Runnable request = () -> {
            try {
                if (!expired.get()) {
                    accepted.set(operation.getAsBoolean());
                }
            } finally {
                handled.countDown();
            }
        };
        if (!mainHandler.post(request)) {
            return false;
        }
        try {
            if (!handled.await(timeoutMs, TimeUnit.MILLISECONDS)) {
                expired.set(true);
                mainHandler.removeCallbacks(request);
                return false;
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            expired.set(true);
            mainHandler.removeCallbacks(request);
            return false;
        }
        return accepted.get();
    }

    private boolean beginImageDragOnMain(
            int sourceDisplayId, String sourcePackage, File imageFile,
            String mimeType, Uri sourceUri) {
        RootVirtualDisplayHost sourceHost = findRootVirtualDisplayHost(sourceDisplayId);
        if (sourceHost == null || imageDragSessionController == null
                || !sourceHost.hasActiveTouchForImageDrag()) {
            return false;
        }
        int sourceSlot = sourceHost.getSlot();
        LauncherApp sourceApp = sourceSlot >= 0 && sourceSlot < MAX_WINDOWS
                ? windowApps[sourceSlot] : null;
        if (sourceApp == null || !isWindowSlotEnabled(sourceSlot)
                || embeddedSlotClosing[sourceSlot]
                || !TextUtils.equals(sourcePackage, sourceApp.packageName)) {
            return false;
        }
        Uri effectiveSourceUri = sourceUri;
        if (effectiveSourceUri == null
                || !"content".equals(effectiveSourceUri.getScheme())) {
            effectiveSourceUri = localDraggedImageUri(imageFile);
        }
        if (effectiveSourceUri == null) {
            Log.w(TAG, "Cannot expose generic dragged media file to OneStep targets");
            return false;
        }
        boolean started = imageDragSessionController.begin(
                sourceSlot, imageFile,
                TextUtils.isEmpty(mimeType) ? "image/*" : mimeType,
                effectiveSourceUri,
                sourceHost.getLatestTouchRawX(), sourceHost.getLatestTouchRawY());
        Log.i(TAG, "image drag session started=" + started
                + ", source=" + sourcePackage + ", slot=" + sourceSlot
                + ", previewDisplay=" + getActivityDisplayId());
        return started;
    }

    private void deliverDraggedImageToShareTarget(
            int targetIndex, File imageFile, String mimeType, Uri sourceUri) {
        ImageDragShareEntry entry = targetIndex >= 0
                && targetIndex < imageDragShareEntries.size()
                ? imageDragShareEntries.get(targetIndex) : null;
        ImageDragShareTarget target = entry == null ? null : entry.target;
        if (activityDestroyed || entry == null || target == null
                || imageFile == null || !imageFile.isFile()
                || sourceUri == null || !"content".equals(sourceUri.getScheme())) {
            deleteImageDragFile(imageFile);
            return;
        }
        String resolvedMime = TextUtils.isEmpty(mimeType) ? "image/*" : mimeType;
        Uri shareUri = grantDraggedImageUri(
                target.packageName(), sourceUri, imageFile, resolvedMime);
        if (shareUri == null) {
            deleteImageDragFile(imageFile);
            return;
        }
        Intent share = createImageDragShareTargetIntent(
                target, shareUri, resolvedMime);
        if (share == null) {
            Log.w(TAG, "Dragged media share target unavailable: " + target);
            deleteImageDragFile(imageFile);
            return;
        }
        if (!launchImageDragShareTarget(entry, share)) {
            Log.w(TAG, "Dragged media share launch failed: " + target);
            deleteImageDragFile(imageFile);
            return;
        }
        Log.i(TAG, "Dragged media share launched: target=" + target
                + ", user=" + (entry.app == null ? 0 : entry.app.userId())
                + ", component=" + share.getComponent()
                + ", sourceAuthority=" + shareUri.getAuthority());
        scheduleImageDragFileDeletion(imageFile);
    }

    private Uri grantDraggedImageUri(
            String packageName, Uri originalUri, File imageFile, String mimeType) {
        Uri shareUri = originalUri;
        if (isQqPackage(packageName) && isOneStepDraggedUri(originalUri)) {
            Uri mediaUri = publishQqCompatibleMedia(imageFile, mimeType);
            if (mediaUri != null) {
                shareUri = mediaUri;
                Log.i(TAG, "Published QQ-compatible media URI: " + mediaUri);
                scheduleImageDragMediaDeletion(mediaUri);
            } else {
                Log.w(TAG, "Cannot publish QQ-compatible media URI; use OneStep cache");
            }
        }
        if (!TextUtils.isEmpty(packageName) && shareUri != null
                && "content".equals(shareUri.getScheme())) {
            try {
                grantUriPermission(packageName, shareUri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION);
                return shareUri;
            } catch (RuntimeException e) {
                Log.w(TAG, "Original dragged media grant failed; use OneStep cache", e);
            }
        }
        Uri localUri = localDraggedImageUri(imageFile);
        if (localUri == null || TextUtils.isEmpty(packageName)) {
            return null;
        }
        try {
            grantUriPermission(packageName, localUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION);
            return localUri;
        } catch (RuntimeException e) {
            Log.w(TAG, "OneStep cached dragged media grant failed", e);
            return null;
        }
    }

    private boolean isQqPackage(String packageName) {
        return TextUtils.equals(ImageShareTargetPolicy.QQ_PACKAGE, packageName);
    }

    private boolean isOneStepDraggedUri(Uri uri) {
        return uri != null
                && "content".equals(uri.getScheme())
                && TextUtils.equals(getPackageName() + ".drag-files", uri.getAuthority());
    }

    /**
     * QQ resolves shared content URIs to a filesystem path. MediaStore supplies that path,
     * while the private FileProvider used for the drag preview does not.
     */
    private Uri publishQqCompatibleMedia(File imageFile, String mimeType) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q
                || imageFile == null || !imageFile.isFile()) {
            return null;
        }
        boolean video = ImageDragSourcePolicy.isVideoMimeType(mimeType);
        String mediaMime;
        if (video) {
            mediaMime = TextUtils.equals(mimeType, "video/*")
                    ? "video/mp4" : mimeType;
        } else {
            mediaMime = ImageDragSourcePolicy.isImageMimeType(mimeType)
                    && !TextUtils.equals(mimeType, "image/*") ? mimeType : "image/png";
        }
        String extension = ImageFileNamePolicy.extensionForMime(mediaMime);
        ContentValues values = new ContentValues();
        values.put(MediaStore.MediaColumns.DISPLAY_NAME,
                "OneStep-" + UUID.randomUUID() + extension);
        values.put(MediaStore.MediaColumns.MIME_TYPE, mediaMime);
        values.put(MediaStore.MediaColumns.RELATIVE_PATH,
                (video ? Environment.DIRECTORY_MOVIES : Environment.DIRECTORY_PICTURES)
                        + "/OneStep/");
        values.put(MediaStore.MediaColumns.IS_PENDING, 1);
        ContentResolver resolver = getContentResolver();
        Uri mediaUri = null;
        try {
            mediaUri = resolver.insert(
                    video ? MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                            : MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                    values);
            if (mediaUri == null) {
                return null;
            }
            try (InputStream input = new FileInputStream(imageFile);
                 OutputStream output = resolver.openOutputStream(mediaUri, "w")) {
                if (output == null) {
                    throw new IOException("MediaStore returned a null output stream");
                }
                byte[] buffer = new byte[128 * 1024];
                int count;
                while ((count = input.read(buffer)) >= 0) {
                    if (count > 0) {
                        output.write(buffer, 0, count);
                    }
                }
                output.flush();
            }
            ContentValues completed = new ContentValues();
            completed.put(MediaStore.MediaColumns.IS_PENDING, 0);
            resolver.update(mediaUri, completed, null, null);
            return mediaUri;
        } catch (IOException | RuntimeException error) {
            Log.w(TAG, "Cannot publish QQ-compatible media", error);
            if (mediaUri != null) {
                try {
                    resolver.delete(mediaUri, null, null);
                } catch (RuntimeException cleanupError) {
                    Log.w(TAG, "Cannot remove incomplete QQ-compatible media", cleanupError);
                }
            }
            return null;
        }
    }

    private void scheduleImageDragMediaDeletion(Uri mediaUri) {
        if (mediaUri == null) {
            return;
        }
        mainHandler.postDelayed(() -> {
            try {
                getContentResolver().delete(mediaUri, null, null);
            } catch (RuntimeException error) {
                Log.w(TAG, "Cannot remove temporary QQ-compatible media", error);
            }
        }, IMAGE_DRAG_CACHE_TTL_MS);
    }

    private Uri localDraggedImageUri(File imageFile) {
        if (imageFile == null || !imageFile.isFile()) {
            return null;
        }
        try {
            return FileProvider.getUriForFile(
                    this, getPackageName() + ".drag-files", imageFile);
        } catch (RuntimeException e) {
            Log.w(TAG, "Cannot create local dragged media URI", e);
            return null;
        }
    }

    private Intent createImageDragShareTargetIntent(
            ImageDragShareTarget target, Uri uri, String mimeType) {
        ResolveInfo resolved = resolveImageDragShareActivity(target, mimeType);
        if (resolved == null || resolved.activityInfo == null) {
            return null;
        }
        Intent share = new Intent(Intent.ACTION_SEND)
                .addCategory(Intent.CATEGORY_DEFAULT)
                .setPackage(target.packageName())
                .setType(mimeType)
                .setComponent(new ComponentName(
                        resolved.activityInfo.packageName, resolved.activityInfo.name))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                        | Intent.FLAG_GRANT_READ_URI_PERMISSION);
        if (target.initializesAppBeforeColdStartShare()) {
            share.putExtra(EXTRA_IMAGE_SHARE_ROUTE, true)
                    .putExtra(EXTRA_IMAGE_SHARE_WAIT_FOR_APP_READY, true);
        }
        share.putExtra(Intent.EXTRA_STREAM, uri);
        share.setClipData(ClipData.newUri(
                getContentResolver(), "OneStep media", uri));
        return share;
    }

    private ResolveInfo resolveImageDragShareActivity(
            ImageDragShareTarget target, String mimeType) {
        if (target == null || TextUtils.isEmpty(mimeType)) {
            return null;
        }
        Intent probe = new Intent(Intent.ACTION_SEND)
                .addCategory(Intent.CATEGORY_DEFAULT)
                .setPackage(target.packageName())
                .setType(mimeType);
        List<ResolveInfo> candidates;
        try {
            candidates = getPackageManager().queryIntentActivities(
                    probe, PackageManager.MATCH_DEFAULT_ONLY);
        } catch (RuntimeException e) {
            Log.w(TAG, "Query drag share target failed: " + target, e);
            return null;
        }
        ResolveInfo selected = null;
        int selectedPriority = Integer.MAX_VALUE;
        for (ResolveInfo candidate : candidates) {
            if (candidate != null && candidate.activityInfo != null
                    && TextUtils.equals(
                    target.packageName(), candidate.activityInfo.packageName)) {
                int priority = target.activityMatchPriority(candidate.activityInfo.name);
                if (priority >= 0 && priority < selectedPriority) {
                    selected = candidate;
                    selectedPriority = priority;
                }
            }
        }
        return selected;
    }

    private boolean launchImageDragShareTarget(
            ImageDragShareEntry entry, Intent share) {
        ImageDragShareTarget target = entry.target;
        LauncherApp targetApp = entry.app;
        if (!target.usesAppInstance()) {
            return launchDirectShareInContainer(target, share);
        }
        int targetSlot = targetApp == null ? -1 : findSlot(targetApp);
        if (targetSlot >= 0) {
            EmbeddedAppHost host = embeddedHosts[targetSlot];
            if (host instanceof RootVirtualDisplayHost
                    && ((RootVirtualDisplayHost) host)
                    .launchImageShareActivity(targetApp, share)) {
                armImageSharePromotion(targetSlot, targetApp, share.getComponent());
                return true;
            }
        }
        if (targetApp != null && target.usesAppInstance()) {
            routedLaunchIntents.put(targetApp.instanceKey(), share);
            addOrFocusApp(targetApp);
            return true;
        }
        try {
            ActivityOptions options = ActivityOptions.makeBasic();
            options.setLaunchDisplayId(Display.DEFAULT_DISPLAY);
            startActivity(share, options.toBundle());
            return true;
        } catch (ActivityNotFoundException | SecurityException e) {
            Log.w(TAG, "Cannot start drag share target on display 0: " + target, e);
            return false;
        }
    }

    /** Keep direct ACTION_SEND targets inside a OneStep virtual display. */
    private boolean launchDirectShareInContainer(
            ImageDragShareTarget target, Intent share) {
        if (share == null || share.getComponent() == null || activityDestroyed) {
            return false;
        }
        EmbeddedAppHost emptyHost = null;
        int targetSlot = findEmptySideSlot();
        if (targetSlot < 0) {
            targetSlot = findEmptyInactiveMainSlot();
        }
        if (targetSlot >= 0 && targetSlot < MAX_WINDOWS) {
            emptyHost = embeddedHosts[targetSlot];
        }
        if (targetSlot >= 0 && !(emptyHost instanceof RootVirtualDisplayHost)) {
            Log.w(TAG, "Cannot place direct share in slot without root display host: slot="
                    + targetSlot);
            return false;
        }

        LauncherApp directShareApp = new LauncherApp(
                imageDragShareTargetDescription(target),
                share.getComponent(),
                getDrawable(imageDragShareTargetDrawable(target)));
        Intent routedShare = new Intent(share)
                .putExtra(EXTRA_IMAGE_SHARE_ROUTE, true);
        routedShare.removeExtra(EXTRA_IMAGE_SHARE_WAIT_FOR_APP_READY);
        routedLaunchIntents.put(directShareApp.instanceKey(), routedShare);

        if (targetSlot >= 0 && targetSlot != activeMainSlot) {
            startAppInSlot(targetSlot, directShareApp);
            Log.i(TAG, "Place direct share in empty OneStep container: target=" + target
                    + ", slot=" + targetSlot);
            return true;
        }

        int mainSlot = activeMainSlot;
        if (mainSlot < 0 || mainSlot >= MAX_WINDOWS) {
            routedLaunchIntents.remove(directShareApp.instanceKey());
            return false;
        }
        if (isDesktopHomeSlot(mainSlot)) {
            replaceDesktopHomeWithApp(directShareApp);
        } else if (isInternalSettingsSlot(mainSlot)) {
            replaceInternalSettingsWithApp(directShareApp, -1);
        } else {
            replaceAppInSlot(mainSlot, directShareApp);
        }
        Log.i(TAG, "Replace active OneStep main container with direct share: target=" + target
                + ", slot=" + mainSlot);
        return true;
    }

    private void deliverDraggedImage(
            int targetSlot, File imageFile, String mimeType, Uri sourceUri) {
        if (activityDestroyed || imageFile == null || !imageFile.isFile()
                || targetSlot < 0 || targetSlot >= MAX_WINDOWS) {
            deleteImageDragFile(imageFile);
            return;
        }
        LauncherApp targetApp = windowApps[targetSlot];
        if (targetApp == null) {
            deleteImageDragFile(imageFile);
            return;
        }
        if (sourceUri == null || !"content".equals(sourceUri.getScheme())) {
            Log.w(TAG, "Dragged image has no shareable original URI");
            deleteImageDragFile(imageFile);
            return;
        }
        String resolvedMime = TextUtils.isEmpty(mimeType) ? "image/png" : mimeType;
        Uri uri = grantDraggedImageUri(
                targetApp.packageName, sourceUri, imageFile, resolvedMime);
        if (uri == null) {
            deleteImageDragFile(imageFile);
            return;
        }
        Intent share = createImageShareIntent(
                targetApp.packageName, uri, resolvedMime);
        if (share == null) {
            Log.w(TAG, "No standard image share target for " + targetApp.packageName);
            deleteImageDragFile(imageFile);
            return;
        }
        EmbeddedAppHost host = embeddedHosts[targetSlot];
        if (!(host instanceof RootVirtualDisplayHost)) {
            Log.w(TAG, "Image share target has no root display host: "
                    + targetApp.packageName);
            deleteImageDragFile(imageFile);
            return;
        }
        boolean launched = ((RootVirtualDisplayHost) host)
                .launchImageShareActivity(targetApp, share);
        if (!launched) {
            Log.w(TAG, "Image share activity launch failed: "
                    + targetApp.packageName + ", component="
                    + share.getComponent());
            deleteImageDragFile(imageFile);
            return;
        }
        Log.i(TAG, "Image share activity launched before main promotion: target="
                + targetApp.packageName + ", component=" + share.getComponent()
                + ", sourceAuthority=" + uri.getAuthority());
        scheduleImageDragFileDeletion(imageFile);
        armImageSharePromotion(targetSlot, targetApp, share.getComponent());
    }

    private void armImageSharePromotion(
            int targetSlot, LauncherApp targetApp, ComponentName shareComponent) {
        EmbeddedAppHost host = targetSlot >= 0 && targetSlot < MAX_WINDOWS
                ? embeddedHosts[targetSlot] : null;
        if (targetApp == null || !(host instanceof RootVirtualDisplayHost)) {
            return;
        }
        pendingImageSharePromotion = new PendingImageSharePromotion(
                targetSlot, targetApp.packageName, targetApp.instanceKey(),
                ((RootVirtualDisplayHost) host).getDisplayId(), shareComponent);
    }

    private void promotePendingImageShareIfReady(
            int event, int displayId, String packageName, String componentName) {
        PendingImageSharePromotion pending = pendingImageSharePromotion;
        if (pending == null
                || event != RootVirtualDisplayBridge.TASK_EVENT_MOVED_TO_FRONT
                || displayId != pending.displayId
                || !TextUtils.equals(packageName, pending.packageName)
                || TextUtils.isEmpty(componentName)
                || !ImageShareTargetPolicy.isShareUiReady(
                packageName, componentName,
                pending.shareComponent == null
                        ? null : pending.shareComponent.getClassName())) {
            return;
        }
        if (pending.targetSlot < 0 || pending.targetSlot >= MAX_WINDOWS
                || embeddedSlotClosing[pending.targetSlot]
                || windowApps[pending.targetSlot] == null
                || !TextUtils.equals(windowApps[pending.targetSlot].instanceKey(),
                pending.instanceKey)) {
            pendingImageSharePromotion = null;
            return;
        }
        pendingImageSharePromotion = null;
        Log.i(TAG, "Promote image share after target activity moved to front: target="
                + pending.packageName + ", component=" + componentName
                + ", initial=" + pending.shareComponent);
        if (pending.targetSlot != activeMainSlot) {
            swapWithMain(pending.targetSlot);
        }
    }

    private Intent createImageShareIntent(
            String packageName, Uri uri, String mimeType) {
        String resolvedMime = TextUtils.equals(
                ImageShareTargetPolicy.QQ_PACKAGE, packageName)
                && ImageDragSourcePolicy.isImageMimeType(mimeType)
                ? "image/*" : mimeType;
        Intent probe = new Intent(Intent.ACTION_SEND)
                .addCategory(Intent.CATEGORY_DEFAULT)
                .setPackage(packageName)
                .setType(resolvedMime)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                        | Intent.FLAG_GRANT_READ_URI_PERMISSION);
        probe.putExtra(Intent.EXTRA_STREAM, uri);
        probe.setClipData(ClipData.newUri(
                getContentResolver(), "OneStep image", uri));
        List<ResolveInfo> candidates;
        try {
            candidates = getPackageManager().queryIntentActivities(
                    probe, PackageManager.MATCH_DEFAULT_ONLY);
        } catch (RuntimeException e) {
            Log.w(TAG, "Query image share activities failed for " + packageName, e);
            return null;
        }
        String requiredActivity = ImageShareTargetPolicy.requiredActivity(packageName);
        ResolveInfo selected = null;
        for (ResolveInfo candidate : candidates) {
            if (candidate == null || candidate.activityInfo == null
                    || !TextUtils.equals(packageName, candidate.activityInfo.packageName)) {
                continue;
            }
            if (requiredActivity == null) {
                if (selected == null) {
                    selected = candidate;
                }
            } else if (TextUtils.equals(requiredActivity, candidate.activityInfo.name)) {
                selected = candidate;
                break;
            }
        }
        if (selected == null || selected.activityInfo == null) {
            return null;
        }
        ComponentName component = new ComponentName(
                selected.activityInfo.packageName, selected.activityInfo.name);
        return probe.setComponent(component);
    }

    private File imageDragDirectory() {
        return new File(getCacheDir(), "drag");
    }

    private void cleanupStaleImageDragFiles() {
        File[] files = imageDragDirectory().listFiles();
        if (files == null) {
            return;
        }
        long cutoff = System.currentTimeMillis() - IMAGE_DRAG_CACHE_TTL_MS;
        for (File file : files) {
            if (file.isFile() && file.lastModified() < cutoff) {
                deleteImageDragFile(file);
            }
        }
    }

    private void scheduleImageDragFileDeletion(File file) {
        mainHandler.postDelayed(() -> deleteImageDragFile(file), IMAGE_DRAG_CACHE_TTL_MS);
    }

    private static void deleteImageDragFile(File file) {
        if (file != null && file.isFile() && !file.delete()) {
            file.deleteOnExit();
        }
    }

    private boolean onCrossAppLaunch(int sourceDisplayId, String sourcePackage,
                                     Intent intent, String targetPackage,
                                     String sharedImageMimeType,
                                     ParcelFileDescriptor sharedImageDescriptor) {
        if (activityDestroyed || intent == null || TextUtils.isEmpty(sourcePackage)) {
            return false;
        }
        RootVirtualDisplayHost sourceHost = findRootVirtualDisplayHost(sourceDisplayId);
        if (TextUtils.isEmpty(targetPackage)
                || TextUtils.equals(sourcePackage, targetPackage)
                || TextUtils.equals(getPackageName(), targetPackage)) {
            return false;
        }
        if (sourceHost == null) {
            return false;
        }
        int sourceSlot = sourceHost.getSlot();
        boolean sourceSlotHosted = sourceSlot >= 0 && sourceSlot < windowApps.length
                && (sourceSlot < MAX_WINDOWS || isFloatingWindowSlot(sourceSlot));
        LauncherApp sourceApp = sourceSlotHosted ? windowApps[sourceSlot] : null;
        if (sourceApp == null || !TextUtils.equals(sourceApp.packageName, sourcePackage)) {
            return false;
        }
        int targetUserId = intent.getIntExtra(
                CrossAppLaunchRoutingPolicy.EXTRA_TARGET_USER, -1);
        if (intent.hasExtra(CrossAppLaunchRoutingPolicy.EXTRA_TARGET_USER)) {
            intent.removeExtra(CrossAppLaunchRoutingPolicy.EXTRA_TARGET_USER);
        }
        LauncherApp targetApp = createLauncherAppForPackage(
                targetPackage, targetUserId, intent.getComponent());
        if (targetApp == null) {
            return false;
        }
        ComponentName component = intent.getComponent();
        if (component != null && !TextUtils.equals(component.getPackageName(), targetPackage)) {
            return false;
        }
        if (intent.getBooleanExtra(
                CrossAppLaunchRoutingPolicy.EXTRA_PRESERVE_CALLER_ALLOW, false)) {
            intent.removeExtra(CrossAppLaunchRoutingPolicy.EXTRA_PRESERVE_CALLER_ALLOW);
            final LauncherApp preservedApp = targetApp;
            final int preservedDisplayId = sourceDisplayId;
            final int preservedSlot = sourceSlot;
            final String preservedSource = sourcePackage;
            return mainHandler.post(() -> registerPendingPreservedCallerRoute(
                    preservedApp, preservedDisplayId, preservedSlot, preservedSource));
        }
        if (sharedImageDescriptor != null
                && !TextUtils.isEmpty(sharedImageMimeType)
                && sharedImageMimeType.startsWith("image/")) {
            return enqueueCrossAppImageRoute(
                    sourceSlot, sourcePackage, targetApp, intent,
                    sharedImageMimeType, sharedImageDescriptor);
        }
        if (windowLaunchEnabled && !targetApp.isHomeEntry()) {
            LauncherApp launchApp = targetApp;
            Intent routedIntent = new Intent(intent);
            return mainHandler.post(() -> {
                if (!activityDestroyed) {
                    openAppFromUser(launchApp, routedIntent);
                }
            });
        }
        RoutedAppLaunch routedLaunch = new RoutedAppLaunch(
                sourceSlot, sourcePackage, targetApp, new Intent(intent), null);
        return mainHandler.post(() -> enqueueCrossAppRoute(routedLaunch));
    }

    private void registerPendingPreservedCallerRoute(LauncherApp targetApp, int sourceDisplayId,
                                                    int sourceSlot, String sourcePackage) {
        if (activityDestroyed || targetApp == null) {
            return;
        }
        pruneExpiredPreservedCallerRoutes(SystemClock.uptimeMillis());
        pendingPreservedCallerRoutes.put(targetApp.instanceKey(),
                new PendingPreservedCallerRoute(targetApp, sourceDisplayId, sourceSlot,
                        sourcePackage, SystemClock.uptimeMillis()));
        Log.i(TAG, "Pending preserved caller route: source=" + sourcePackage
                + " sourceSlot=" + sourceSlot + " sourceDisplay=" + sourceDisplayId
                + " target=" + targetApp.packageName);
    }

    private void pruneExpiredPreservedCallerRoutes(long now) {
        pendingPreservedCallerRoutes.entrySet().removeIf(entry ->
                entry.getValue() == null
                        || now - entry.getValue().createdAtUptime
                        > PRESERVED_CALLER_TASK_TIMEOUT_MS);
    }

    private boolean handlePendingPreservedCallerTask(int event, int displayId, int taskId,
                                                     String packageName, String componentName) {
        if (event != RootVirtualDisplayBridge.TASK_EVENT_MOVED_TO_FRONT
                || taskId <= 0 || TextUtils.isEmpty(packageName)
                || pendingPreservedCallerRoutes.isEmpty()) {
            return false;
        }
        long now = SystemClock.uptimeMillis();
        pruneExpiredPreservedCallerRoutes(now);
        PendingPreservedCallerRoute matched = null;
        String matchedKey = null;
        for (Map.Entry<String, PendingPreservedCallerRoute> entry
                : pendingPreservedCallerRoutes.entrySet()) {
            PendingPreservedCallerRoute route = entry.getValue();
            if (route == null || route.targetApp == null) {
                continue;
            }
            if (TextUtils.equals(route.targetApp.packageName, packageName)
                    && (route.sourceDisplayId <= 0
                        || displayId == route.sourceDisplayId
                        || displayId == Display.DEFAULT_DISPLAY)) {
                matched = route;
                matchedKey = entry.getKey();
                break;
            }
        }
        if (matched == null) {
            return false;
        }
        pendingPreservedCallerRoutes.remove(matchedKey);
        Log.i(TAG, "Relocate preserved caller task: source=" + matched.sourcePackage
                + " target=" + matched.targetApp.packageName
                + " task=" + taskId + " fromDisplay=" + displayId
                + " component=" + componentName);
        Intent adoptIntent = new Intent();
        adoptIntent.putExtra(CrossAppLaunchRoutingPolicy.EXTRA_ADOPT_EXISTING_TASK, taskId);
        openAppFromUser(matched.targetApp, adoptIntent);
        return true;
    }

    private boolean enqueueCrossAppImageRoute(
            int sourceSlot, String sourcePackage, LauncherApp targetApp,
            Intent originalIntent, String mimeType,
            ParcelFileDescriptor sharedImageDescriptor) {
        ParcelFileDescriptor descriptorCopy = null;
        File imageFile;
        try {
            descriptorCopy = ParcelFileDescriptor.dup(
                    sharedImageDescriptor.getFileDescriptor());
            imageFile = newSharedImageFile(mimeType);
        } catch (IOException | RuntimeException e) {
            if (descriptorCopy != null) {
                try {
                    descriptorCopy.close();
                } catch (IOException ignored) {
                }
            }
            Log.w(TAG, "Cannot retain cross-app shared image", e);
            return false;
        }
        ParcelFileDescriptor retainedDescriptor = descriptorCopy;
        Intent originalCopy = new Intent(originalIntent);
        try {
            imageDragIoExecutor.execute(() -> {
                if (!copySharedImage(retainedDescriptor, imageFile)) {
                    deleteImageDragFile(imageFile);
                    return;
                }
                Uri localUri;
                Intent localizedIntent;
                try {
                    localUri = FileProvider.getUriForFile(
                            this, getPackageName() + ".drag-files", imageFile);
                    grantUriPermission(targetApp.packageName, localUri,
                            Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    localizedIntent = localizeImageShareIntent(
                            originalCopy, localUri, mimeType);
                } catch (RuntimeException e) {
                    Log.w(TAG, "Cannot authorize retained shared image", e);
                    deleteImageDragFile(imageFile);
                    return;
                }
                RoutedAppLaunch routedLaunch = new RoutedAppLaunch(
                        sourceSlot, sourcePackage, targetApp,
                        localizedIntent, imageFile);
                if (!mainHandler.post(() -> enqueueCrossAppRoute(routedLaunch))) {
                    deleteImageDragFile(imageFile);
                }
            });
            return true;
        } catch (RuntimeException e) {
            try {
                retainedDescriptor.close();
            } catch (IOException ignored) {
            }
            deleteImageDragFile(imageFile);
            Log.w(TAG, "Cannot queue cross-app image copy", e);
            return false;
        }
    }

    private File newSharedImageFile(String mimeType) throws IOException {
        File directory = imageDragDirectory();
        if ((!directory.isDirectory() && !directory.mkdirs()) || !directory.isDirectory()) {
            throw new IOException("drag cache directory unavailable");
        }
        return new File(directory, "share-" + UUID.randomUUID()
                + ImageFileNamePolicy.extensionForMime(mimeType));
    }

    private boolean copySharedImage(ParcelFileDescriptor descriptor, File destination) {
        long copied = 0L;
        try (ParcelFileDescriptor.AutoCloseInputStream input =
                     new ParcelFileDescriptor.AutoCloseInputStream(descriptor);
             FileOutputStream output = new FileOutputStream(destination)) {
            byte[] buffer = new byte[128 * 1024];
            int count;
            while ((count = input.read(buffer)) >= 0) {
                if (count == 0) {
                    continue;
                }
                copied += count;
                if (copied > MAX_SHARED_IMAGE_BYTES) {
                    throw new IOException("shared image exceeds OneStep limit");
                }
                output.write(buffer, 0, count);
            }
            output.flush();
            if (copied == 0L) {
                throw new IOException("empty shared image");
            }
            Log.i(TAG, "Retained cross-app shared image: bytes=" + copied);
            return true;
        } catch (IOException | RuntimeException e) {
            Log.w(TAG, "Retain cross-app shared image failed after bytes=" + copied, e);
            return false;
        }
    }

    private Intent localizeImageShareIntent(Intent original, Uri localUri, String mimeType) {
        Intent localized = new Intent(original)
                .setType(mimeType)
                .putExtra(Intent.EXTRA_STREAM, localUri)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                        | Intent.FLAG_GRANT_READ_URI_PERMISSION)
                .putExtra(EXTRA_IMAGE_SHARE_ROUTE, true);
        localized.setClipData(ClipData.newUri(
                getContentResolver(), "OneStep image", localUri));
        Intent nested = nestedShareIntent(original);
        if (nested != null) {
            localized.putExtra(Intent.EXTRA_INTENT,
                    localizeImageShareIntent(nested, localUri, mimeType));
        }
        return localized;
    }

    private static Intent nestedShareIntent(Intent intent) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                return intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent.class);
            }
            return intent.getParcelableExtra(Intent.EXTRA_INTENT);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private void enqueueCrossAppRoute(RoutedAppLaunch routedLaunch) {
        if (activityDestroyed || routedLaunch == null) {
            if (routedLaunch != null) {
                deleteImageDragFile(routedLaunch.sharedImageFile);
            }
            return;
        }
        while (pendingCrossAppRoutes.size() >= MAX_PENDING_CROSS_APP_ROUTES) {
            deleteImageDragFile(pendingCrossAppRoutes.removeFirst().sharedImageFile);
        }
        pendingCrossAppRoutes.addLast(routedLaunch);
        mainHandler.removeCallbacks(drainCrossAppRoutesRunnable);
        mainHandler.post(drainCrossAppRoutesRunnable);
    }

    private void drainCrossAppRoutes() {
        if (activityDestroyed || pendingCrossAppRoutes.isEmpty()) {
            return;
        }
        if (isCrossAppRouteUiBusy()) {
            mainHandler.postDelayed(drainCrossAppRoutesRunnable, CROSS_APP_ROUTE_RETRY_MS);
            return;
        }
        RoutedAppLaunch launch = pendingCrossAppRoutes.peekFirst();
        LauncherApp currentSource = launch.sourceSlot >= 0 && launch.sourceSlot < MAX_WINDOWS
                ? windowApps[launch.sourceSlot] : null;
        if (currentSource != null
                && TextUtils.equals(currentSource.packageName, launch.sourcePackage)
                && launch.sourceSlot != activeMainSlot) {
            switchMainSlot(launch.sourceSlot, true);
            mainHandler.postDelayed(drainCrossAppRoutesRunnable, CROSS_APP_ROUTE_RETRY_MS);
            return;
        }

        pendingCrossAppRoutes.removeFirst();
        int existingSlot = findSlot(launch.targetApp);
        if (launch.sharedImageFile != null && existingSlot >= 0
                && !embeddedSlotClosing[existingSlot]
                && launchRoutedImageShare(launch, existingSlot)) {
            Log.i(TAG, "Route retained image directly into existing target: source="
                    + launch.sourcePackage + ", target=" + launch.targetApp.packageName
                    + ", slot=" + existingSlot);
            if (!pendingCrossAppRoutes.isEmpty()) {
                mainHandler.postDelayed(
                        drainCrossAppRoutesRunnable, CROSS_APP_ROUTE_RETRY_MS);
            }
            return;
        }
        if (launch.sharedImageFile != null) {
            scheduleImageDragFileDeletion(launch.sharedImageFile);
        }
        routedLaunchIntents.put(launch.targetApp.instanceKey(), launch.intent);
        if (existingSlot >= 0 && existingSlot != activeMainSlot
                && !embeddedSlotClosing[existingSlot]) {
            switchMainSlot(existingSlot, true);
        } else {
            addOrFocusApp(launch.targetApp);
        }
        Log.i(TAG, "Route cross-app launch inside OneStep: source=" + launch.sourcePackage
                + " sourceSlot=" + launch.sourceSlot
                + " target=" + launch.targetApp.packageName
                + " existingSlot=" + existingSlot);
        if (!pendingCrossAppRoutes.isEmpty()) {
            mainHandler.postDelayed(drainCrossAppRoutesRunnable, CROSS_APP_ROUTE_RETRY_MS);
        }
    }

    private boolean launchRoutedImageShare(RoutedAppLaunch launch, int targetSlot) {
        if (launch == null || launch.sharedImageFile == null
                || !launch.sharedImageFile.isFile()
                || targetSlot < 0 || targetSlot >= MAX_WINDOWS) {
            return false;
        }
        LauncherApp targetApp = windowApps[targetSlot];
        EmbeddedAppHost host = embeddedHosts[targetSlot];
        if (targetApp == null || !targetApp.isSameInstance(launch.targetApp)
                || !(host instanceof RootVirtualDisplayHost)) {
            return false;
        }
        Uri uri;
        Intent share;
        try {
            uri = FileProvider.getUriForFile(
                    this, getPackageName() + ".drag-files", launch.sharedImageFile);
            grantUriPermission(targetApp.packageName, uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION);
            share = createImageShareIntent(
                    targetApp.packageName, uri,
                    TextUtils.isEmpty(launch.intent.getType())
                            ? "image/*" : launch.intent.getType());
        } catch (RuntimeException e) {
            Log.w(TAG, "Cannot prepare retained image share", e);
            return false;
        }
        if (share == null || !((RootVirtualDisplayHost) host)
                .launchImageShareActivity(targetApp, share)) {
            Log.w(TAG, "Retained image share launch failed: target="
                    + targetApp.packageName);
            return false;
        }
        scheduleImageDragFileDeletion(launch.sharedImageFile);
        armImageSharePromotion(targetSlot, targetApp, share.getComponent());
        return true;
    }

    private boolean isCrossAppRouteUiBusy() {
        return isWindowAnimationRunning() || mainSlotSwitchPendingSlot >= 0
                || mainContentReplacementPendingSlot >= 0 || pendingMainAppStartSlot >= 0
                || pendingInternalSettingsSlot >= 0 || pendingDesktopHomeSlot >= 0;
    }

    private Intent consumeRoutedLaunchIntent(int slot, String packageName) {
        if (slot < 0 || slot >= windowApps.length || TextUtils.isEmpty(packageName)) {
            return null;
        }
        LauncherApp app = windowApps[slot];
        if (app == null || !TextUtils.equals(app.packageName, packageName)) {
            return null;
        }
        Intent routedIntent = routedLaunchIntents.remove(app.instanceKey());
        if (routedIntent == null && app.isCurrentUser()) {
            routedIntent = routedLaunchIntents.remove(packageName);
        }
        if (routedIntent != null
                && routedIntent.getBooleanExtra(EXTRA_IMAGE_SHARE_ROUTE, false)) {
            armImageSharePromotion(slot, app, routedIntent.getComponent());
        }
        return routedIntent;
    }

    private boolean hasRoutedLaunchIntent(LauncherApp app) {
        return app != null && (routedLaunchIntents.containsKey(app.instanceKey())
                || (app.isCurrentUser()
                && routedLaunchIntents.containsKey(app.packageName)));
    }

    /**
     * User-initiated app open. With 小窗启动 on, the app opens in a Windows-style floating
     * window; otherwise it takes a OneStep slot as usual. A routed intent (cross-app
     * launch) is handed to whichever host ends up starting the app.
     */
    private void openAppFromUser(LauncherApp app) {
        openAppFromUser(app, null);
    }

    private void openAppFromUser(LauncherApp app, Intent routedIntent) {
        if (app == null) {
            return;
        }
        if (app.opensAppInfo()) {
            openUnlistedEntryAppInfo(app);
            return;
        }
        // With 小窗启动 on, opening a single app as a floating window validates
        // that the app is not already open in a slot, a floating window or a layout.
        boolean wantsFloating = windowLaunchEnabled && !app.isHomeEntry()
                && hasRootAccessForAppLaunch();
        if (wantsFloating) {
            List<String> locations = openLocationsForApp(app);
            if (!locations.isEmpty()) {
                String conflict = formatOpenConflict(app.label, app.packageName, locations);
                boolean hasLayout = containsLayoutLocation(locations);
                if (hasLayout) {
                    OneStepToast.makeText(MainActivity.this,
                            "无法打开浮窗：" + conflict + "，请先关闭后再打开",
                            Toast.LENGTH_LONG).show();
                    return;
                }
                OneStepToast.makeText(MainActivity.this, conflict,
                        Toast.LENGTH_SHORT).show();
                if (locations.contains("slot") && findSlot(app) >= 0) {
                    addOrFocusApp(app);
                } else if (locations.contains("浮窗")) {
                    showFloatingApp(app, true);
                } else {
                    addOrFocusApp(app);
                }
                return;
            }
            if (routedIntent != null) {
                routedLaunchIntents.put(app.instanceKey(), routedIntent);
            }
            boolean queuedAdopt = queueExistingTaskAdoption(app);
            if (showFloatingApp(app, true)) {
                return;
            }
            if (queuedAdopt) {
                routedLaunchIntents.remove(app.instanceKey());
            }
        }
        // Slots may reuse an app that is already hosted in a slot, but an app open
        // in a floating window or an efficient layout cannot be opened in a slot.
        if (checkSlotOpenConflict(app)) {
            return;
        }
        if (!wantsFloating && routedIntent != null) {
            routedLaunchIntents.put(app.instanceKey(), routedIntent);
        }
        addOrFocusApp(app);
    }

    /** Ball control / keyboard shortcut: flips 小窗启动 and mirrors it on the ball. */
    private void toggleWindowLaunch() {
        setWindowLaunchEnabled(!windowLaunchEnabled);
    }

    private void setWindowLaunchEnabled(boolean enabled) {
        if (windowLaunchEnabled == enabled) {
            return;
        }
        windowLaunchEnabled = enabled;
        if (settingsStore != null) {
            settingsStore.saveWindowLaunchEnabled(enabled);
        }
        if (floatingBallController != null) {
            floatingBallController.setWindowLaunchEnabled(enabled);
        }
        OneStepToast.makeText(this, enabled ? "小窗启动已开启" : "小窗启动已关闭",
                Toast.LENGTH_SHORT).show();
    }

    private void addOrFocusApp(LauncherApp app) {
        if (app == null) {
            return;
        }
        if (checkSlotOpenConflict(app)) {
            return;
        }
        if (!hasRootAccessForAppLaunch()) {
            showRootAuthorizationHintIfNeeded();
            return;
        }
        if (isWindowAnimationRunning() || mainSlotSwitchPendingSlot >= 0
                || mainContentReplacementPendingSlot >= 0 || pendingMainAppStartSlot >= 0
                || pendingInternalSettingsSlot >= 0 || pendingDesktopHomeSlot >= 0) {
            return;
        }
        boolean replaceMainDesktopHome = isDesktopHomeSlot(activeMainSlot);
        boolean replaceMainSettings = isInternalSettingsSlot(activeMainSlot);
        int existingSlot = findSlot(app);
        if (replaceMainDesktopHome) {
            if (existingSlot >= 0 && embeddedSlotClosing[existingSlot]) {
                return;
            }
            if (existingSlot >= 0 && existingSlot != activeMainSlot) {
                switchMainSlot(existingSlot, true);
                return;
            }
            suppressEmbeddedStarts = false;
            replaceDesktopHomeWithApp(app);
            return;
        }
        if (replaceMainSettings) {
            if (existingSlot >= 0 && embeddedSlotClosing[existingSlot]) {
                return;
            }
            if (existingSlot >= 0 && existingSlot != activeMainSlot) {
                switchMainSlot(existingSlot, true);
                return;
            }
            int mainDesktopSlot = findDisplayedMainDesktopSlot();
            if (mainDesktopSlot >= 0 && mainDesktopSlot != activeMainSlot) {
                suppressEmbeddedStarts = false;
                stageAppForMainDesktopReplacement(mainDesktopSlot, app);
                return;
            }
            int emptySideSlot = findEmptySideSlot();
            if (emptySideSlot >= 0) {
                stageAppForMainPromotion(emptySideSlot, app);
                return;
            }
            replaceInternalSettingsWithApp(app, existingSlot);
            return;
        }
        if (existingSlot >= 0) {
            if (embeddedSlotClosing[existingSlot]) {
                return;
            }
            if (existingSlot != activeMainSlot) {
                switchMainSlot(existingSlot, true);
                return;
            }
            renderWindows();
            if (embeddedHosts[existingSlot] instanceof RootVirtualDisplayHost) {
                syncEmbeddedSlot(existingSlot);
            }
            return;
        }
        // Reopening an app that still has a live task in the background (for example
        // after 放入后台 or after OneStep restarted) moves that task into the slot so
        // its page state survives instead of launching the launcher activity again.
        queueExistingTaskAdoption(app);

        suppressEmbeddedStarts = false;
        int emptySideSlot = findEmptySideSlot();
        boolean mainOccupied = windowApps[activeMainSlot] != null;
        int mainDesktopSlot = findDisplayedMainDesktopSlot();
        if (mainDesktopSlot >= 0 && mainDesktopSlot != activeMainSlot
                && isMainPaneSlot(mainDesktopSlot)) {
            activateMainPane(mainDesktopSlot, false);
            if (isDesktopHomeSlot(mainDesktopSlot)) {
                replaceDesktopHomeWithApp(app);
            } else {
                replaceAppInSlot(mainDesktopSlot, app);
            }
            return;
        }
        int emptyMainSlot = findEmptyInactiveMainSlot();
        int preferredMainSlot = getPreferredNewAppMainSlot();
        AppLaunchPlacement placement = AppLaunchPlacement.decide(
                activeMainSlot, mainOccupied, emptyMainSlot, emptySideSlot, mainDesktopSlot,
                preferredMainSlot);
        switch (placement.action) {
            case START_IN_MAIN:
                startAppInSlot(placement.targetSlot, app);
                break;
            case START_IN_EMPTY_MAIN:
                if (activateMainPane(placement.targetSlot, false)) {
                    startAppInSlot(placement.targetSlot, app);
                    scheduleHostedDisplayFocus("app started in empty main pane");
                }
                break;
            case START_IN_SIDE_AND_PROMOTE:
                if (preferredMainSlot >= 0 && preferredMainSlot != activeMainSlot
                        && !activateMainPane(preferredMainSlot, false)) {
                    return;
                }
                stageAppForMainPromotion(placement.targetSlot, app);
                break;
            case REPLACE_SIDE_AND_PROMOTE:
                stageAppForMainDesktopReplacement(placement.targetSlot, app);
                break;
            case REPLACE_MAIN:
                if (isMainPaneSlot(placement.targetSlot)
                        && placement.targetSlot != activeMainSlot
                        && !activateMainPane(placement.targetSlot, false)) {
                    return;
                }
                if (isDesktopHomeSlot(placement.targetSlot)) {
                    replaceDesktopHomeWithApp(app);
                } else if (isInternalSettingsSlot(placement.targetSlot)) {
                    replaceInternalSettingsWithApp(app, -1);
                } else {
                    replaceAppInSlot(placement.targetSlot, app);
                }
                break;
        }
    }

    private boolean hasRootAccessForAppLaunch() {
        for (EmbeddedAppHost host : embeddedHosts) {
            if (host instanceof RootVirtualDisplayHost
                    && ((RootVirtualDisplayHost) host).hasRootAccess()) {
                return true;
            }
        }
        return false;
    }

    private int getPreferredNewAppMainSlot() {
        if (!dualMainLayout || !multiWindowMode || secondMainSlot < 0) {
            return -1;
        }
        int edgeMainSlot = getEdgeMainSlot();
        int middleMainSlot = getMiddleMainSlot();
        if (!isMainPaneSlot(edgeMainSlot) || !isMainPaneSlot(middleMainSlot)
                || edgeMainSlot == middleMainSlot || windowApps[edgeMainSlot] == null) {
            return -1;
        }
        return middleMainSlot;
    }

    private void startAppInSlot(int slot, LauncherApp app) {
        startAppInSlot(slot, app, true, false);
    }

    private void stageAppForMainPromotion(int slot, LauncherApp app) {
        if (activityDestroyed || slot < 0 || slot >= MAX_WINDOWS || app == null
                || slot == activeMainSlot || windowApps[slot] != null
                || embeddedSlotClosing[slot] || !sideSlotOrder.contains(slot)
                || isWindowAnimationRunning() || mainSlotSwitchPendingSlot >= 0
                || mainContentReplacementPendingSlot >= 0
                || pendingMainAppStartSlot >= 0 || pendingInternalSettingsSlot >= 0
                || pendingDesktopHomeSlot >= 0) {
            return;
        }
        pendingMainAppStartSlot = slot;
        pendingMainAppStart = app;
        embeddedSyncGenerations[slot]++;
        windowViews[slot].setLiveAppVisible(false);
        switchMainSlot(slot, true);
        if (isPendingMainAppStartSlot(slot)) {
            clearPendingMainAppStart(slot);
            startAppInSlot(slot, app, false, false);
        }
    }

    private boolean isPendingMainAppStartSlot(int slot) {
        return slot >= 0 && slot == pendingMainAppStartSlot && pendingMainAppStart != null;
    }

    private void startPendingMainAppAfterPromotion(int slot) {
        if (!isPendingMainAppStartSlot(slot) || slot != activeMainSlot) {
            return;
        }
        LauncherApp app = pendingMainAppStart;
        clearPendingMainAppStart(slot);
        if (isDesktopHomeSlot(slot)) {
            replaceDesktopHomeWithApp(app);
            return;
        }
        LauncherApp currentApp = windowApps[slot];
        if (currentApp != null && currentApp.isHomeEntry()) {
            replaceAppInSlot(slot, app);
            return;
        }
        startAppInSlot(slot, app, false, false);
    }

    private void stageAppForMainDesktopReplacement(int slot, LauncherApp app) {
        if (activityDestroyed || slot < 0 || slot >= MAX_WINDOWS || app == null
                || slot == activeMainSlot || !isDisplayedMainDesktopSlot(slot)
                || embeddedSlotClosing[slot]
                || !sideSlotOrder.contains(slot) || isWindowAnimationRunning()
                || mainSlotSwitchPendingSlot >= 0 || mainContentReplacementPendingSlot >= 0
                || pendingMainAppStartSlot >= 0 || pendingInternalSettingsSlot >= 0
                || pendingDesktopHomeSlot >= 0) {
            return;
        }
        pendingMainAppStartSlot = slot;
        pendingMainAppStart = app;
        embeddedSyncGenerations[slot]++;
        if (isDesktopHomeSlot(slot)) {
            windowViews[slot].setLiveAppVisible(false);
        }
        switchMainSlot(slot, true);
    }

    private void clearPendingMainAppStart(int slot) {
        if (slot != pendingMainAppStartSlot) {
            return;
        }
        pendingMainAppStartSlot = -1;
        pendingMainAppStart = null;
    }

    private void stageInternalSettingsForMainPromotion(int slot) {
        if (activityDestroyed || settingsPanelController == null || slot < 0
                || slot >= MAX_WINDOWS || slot == activeMainSlot || windowApps[slot] != null
                || embeddedSlotClosing[slot] || !sideSlotOrder.contains(slot)
                || isWindowAnimationRunning() || mainSlotSwitchPendingSlot >= 0
                || mainContentReplacementPendingSlot >= 0
                || pendingMainAppStartSlot >= 0 || pendingInternalSettingsSlot >= 0
                || pendingDesktopHomeSlot >= 0) {
            return;
        }
        pendingInternalSettingsSlot = slot;
        internalSettingsPreviousMainSlot = activeMainSlot;
        embeddedSyncGenerations[slot]++;
        windowViews[slot].setLiveAppVisible(false);
        switchMainSlot(slot, true);
    }

    private boolean isPendingInternalSettingsSlot(int slot) {
        return slot >= 0 && slot == pendingInternalSettingsSlot;
    }

    private void showPendingInternalSettingsAfterPromotion(int slot) {
        if (!isPendingInternalSettingsSlot(slot) || slot != activeMainSlot
                || settingsPanelController == null) {
            return;
        }
        pendingInternalSettingsSlot = -1;
        settingsPanelController.showInWindow(windowViews[slot]);
        animateInternalSettingsAppear(slot);
    }

    private void clearPendingMainPromotionContent(int slot) {
        clearPendingMainAppStart(slot);
        if (slot == pendingInternalSettingsSlot) {
            pendingInternalSettingsSlot = -1;
        }
        if (slot == pendingDesktopHomeSlot) {
            pendingDesktopHomeSlot = -1;
        }
    }

    private void startAppInSlot(int slot, LauncherApp app, boolean animateAppearance,
                                boolean fadeIn) {
        if (activityDestroyed || slot < 0 || slot >= MAX_WINDOWS || app == null) {
            return;
        }
        windowViews[slot].hideDesktopHome();
        windowApps[slot] = app;
        renderWindows();
        syncEmbeddedSlot(slot);
        if (animateAppearance) {
            animateWindowAppAppear(slot, app, fadeIn);
        }
    }

    private void replaceAppInSlot(int slot, LauncherApp replacementApp) {
        if (activityDestroyed || slot < 0 || slot >= MAX_WINDOWS || replacementApp == null
                || embeddedSlotClosing[slot]) {
            return;
        }
        LauncherApp previousApp = windowApps[slot];
        EmbeddedAppHost previousHost = embeddedHosts[slot];
        if (previousApp == null || previousHost == null) {
            startAppInSlot(slot, replacementApp);
            return;
        }
        if (previousApp.isSameInstance(replacementApp)) {
            startAppInSlot(slot, replacementApp);
            return;
        }

        if (slot == activeMainSlot) {
            previousHost.invalidateTaskResolution();
            mainSlotSwitchGeneration++;
            clearPendingMainSlotSwitch();
            launchMainAppReplacement(slot, previousApp, previousHost, replacementApp);
            return;
        }

        embeddedSlotClosing[slot] = true;
        embeddedSyncGenerations[slot]++;
        previousHost.invalidateTaskResolution();
        windowViews[slot].setLiveAppVisible(false);

        Runnable onClosed = () -> mainHandler.post(() -> {
            if (activityDestroyed || slot < 0 || slot >= MAX_WINDOWS
                    || embeddedHosts[slot] != previousHost
                    || windowApps[slot] != previousApp) {
                return;
            }
            embeddedSlotClosing[slot] = false;
            startAppInSlot(slot, replacementApp);
        });
        try {
            previousHost.closeApp(previousApp, onClosed);
        } catch (RuntimeException e) {
            Log.w(TAG, "Replace app close failed for slot " + slot + ": "
                    + e.getClass().getSimpleName());
            onClosed.run();
        }
    }

    private void launchMainAppReplacement(int slot, LauncherApp previousApp,
                                          EmbeddedAppHost previousHost,
                                          LauncherApp replacementApp) {
        OneStepWindowView windowView = windowViews[slot];
        if (windowView == null) {
            startAppInSlot(slot, replacementApp);
            return;
        }
        final int replacementGeneration = ++mainContentReplacementGeneration;
        mainContentReplacementPendingSlot = slot;
        windowView.animate().cancel();
        windowView.setAlpha(1f);
        windowView.setScaleX(1f);
        windowView.setScaleY(1f);
        windowView.setTranslationX(0f);
        windowView.setTranslationY(0f);
        beginMainAppReplacementLaunch(slot, previousApp, previousHost,
                replacementApp, windowView, replacementGeneration);
    }

    private void beginMainAppReplacementLaunch(
            int slot, LauncherApp previousApp, EmbeddedAppHost previousHost,
            LauncherApp replacementApp, OneStepWindowView windowView,
            int replacementGeneration) {
        if (replacementGeneration != mainContentReplacementGeneration) {
            return;
        }
        if (activityDestroyed || slot != activeMainSlot
                || embeddedHosts[slot] != previousHost
                || windowApps[slot] != previousApp) {
            mainContentReplacementPendingSlot = -1;
            return;
        }
        embeddedSyncGenerations[slot]++;
        windowApps[slot] = replacementApp;
        // Do not cover or hide this SurfaceView. WindowManager owns the immediate target
        // StartingWindow/task surface and swaps it with the app's first real buffer.
        renderWindows();
        setHostedSurfaceAlpha(slot, 1f);
        windowView.setLiveAppVisible(true);
        boolean launchStarted = previousHost.start(replacementApp);
        if (!launchStarted) {
            windowApps[slot] = previousApp;
            mainContentReplacementPendingSlot = -1;
            windowView.setLiveAppVisible(true);
            setHostedSurfaceAlpha(slot, 1f);
            renderWindows();
            showEmbeddingHintIfNeeded(previousHost.getUnavailableReason());
            return;
        }
        mainContentReplacementPendingSlot = -1;
        Log.i(TAG, "Launch replacement with WindowManager starting surface: previous="
                + previousApp.packageName + ", replacement="
                + replacementApp.packageName + ", slot=" + slot);
    }

    private void replaceDesktopHomeWithApp(LauncherApp app) {
        int slot = activeMainSlot;
        OneStepWindowView windowView = windowViews[slot];
        if (windowView == null || !isDesktopHomeSlot(slot)) {
            startAppInSlot(slot, app);
            return;
        }

        final int replacementGeneration = ++mainContentReplacementGeneration;
        mainContentReplacementPendingSlot = slot;
        windowView.animate().cancel();
        windowView.setScaleX(1f);
        windowView.setScaleY(1f);
        windowView.setTranslationX(0f);
        windowView.setTranslationY(0f);
        windowView.animate()
                .alpha(0f)
                .setDuration(MAIN_APP_REPLACE_FADE_OUT_MS)
                .setInterpolator(new AccelerateDecelerateInterpolator())
                .withEndAction(() -> {
                    if (replacementGeneration != mainContentReplacementGeneration) {
                        return;
                    }
                    mainContentReplacementPendingSlot = -1;
                    if (activityDestroyed || slot != activeMainSlot
                            || !isDesktopHomeSlot(slot)) {
                        windowView.setAlpha(1f);
                        return;
                    }
                    windowView.hideDesktopHome();
                    startAppInSlot(slot, app, true, true);
                })
                .start();
    }

    private void replaceMainWithInternalSettings() {
        int slot = activeMainSlot;
        if (isDesktopHomeSlot(slot)) {
            replaceDesktopHomeWithInternalSettings();
            return;
        }
        LauncherApp previousApp = windowApps[slot];
        EmbeddedAppHost previousHost = embeddedHosts[slot];
        OneStepWindowView windowView = windowViews[slot];
        if (previousApp == null || previousHost == null || windowView == null) {
            windowApps[slot] = null;
            clearHostedAppRevealState(slot);
            renderWindows();
            settingsPanelController.showInWindow(windowView);
            animateInternalSettingsAppear(slot);
            return;
        }

        previousHost.invalidateTaskResolution();
        mainSlotSwitchGeneration++;
        clearPendingMainSlotSwitch();
        final int replacementGeneration = ++mainContentReplacementGeneration;
        mainContentReplacementPendingSlot = slot;
        windowView.animate().cancel();
        windowView.setScaleX(1f);
        windowView.setScaleY(1f);
        windowView.setTranslationX(0f);
        windowView.setTranslationY(0f);
        windowView.animate()
                .alpha(0f)
                .setDuration(MAIN_APP_REPLACE_FADE_OUT_MS)
                .setInterpolator(new AccelerateDecelerateInterpolator())
                .withEndAction(() -> {
                    if (replacementGeneration != mainContentReplacementGeneration) {
                        return;
                    }
                    mainContentReplacementPendingSlot = -1;
                    if (activityDestroyed || slot != activeMainSlot
                            || windowApps[slot] != previousApp) {
                        windowView.setAlpha(1f);
                        return;
                    }
                    embeddedSyncGenerations[slot]++;
                    previousHost.sendHome();
                    windowApps[slot] = null;
                    clearHostedAppRevealState(slot);
                    renderWindows();
                    settingsPanelController.showInWindow(windowView);
                    Log.i(TAG, "Show internal settings and let Android background previous "
                            + "main app: previous=" + previousApp.packageName + ", slot=" + slot);
                    animateInternalSettingsAppear(slot);
                })
                .start();
    }

    private void replaceDesktopHomeWithInternalSettings() {
        int slot = activeMainSlot;
        OneStepWindowView windowView = windowViews[slot];
        if (windowView == null || !isDesktopHomeSlot(slot)) {
            return;
        }

        final int replacementGeneration = ++mainContentReplacementGeneration;
        mainContentReplacementPendingSlot = slot;
        windowView.animate().cancel();
        windowView.setScaleX(1f);
        windowView.setScaleY(1f);
        windowView.setTranslationX(0f);
        windowView.setTranslationY(0f);
        windowView.animate()
                .alpha(0f)
                .setDuration(MAIN_APP_REPLACE_FADE_OUT_MS)
                .setInterpolator(new AccelerateDecelerateInterpolator())
                .withEndAction(() -> {
                    if (replacementGeneration != mainContentReplacementGeneration) {
                        return;
                    }
                    mainContentReplacementPendingSlot = -1;
                    if (activityDestroyed || slot != activeMainSlot
                            || !isDesktopHomeSlot(slot)) {
                        windowView.setAlpha(1f);
                        return;
                    }
                    windowView.hideDesktopHome();
                    settingsPanelController.showInWindow(windowView);
                    animateInternalSettingsAppear(slot);
                })
                .start();
    }

    private void replaceInternalSettingsWithApp(LauncherApp app, int existingSlot) {
        int slot = activeMainSlot;
        OneStepWindowView windowView = windowViews[slot];
        if (windowView == null || !isInternalSettingsSlot(slot)) {
            hideInternalSettingsPage();
            startAppInSlot(slot, app);
            return;
        }

        final int replacementGeneration = ++mainContentReplacementGeneration;
        mainContentReplacementPendingSlot = slot;
        windowView.animate().cancel();
        windowView.setScaleX(1f);
        windowView.setScaleY(1f);
        windowView.setTranslationX(0f);
        windowView.setTranslationY(0f);
        windowView.animate()
                .alpha(0f)
                .setDuration(MAIN_APP_REPLACE_FADE_OUT_MS)
                .setInterpolator(new AccelerateDecelerateInterpolator())
                .withEndAction(() -> {
                    if (replacementGeneration != mainContentReplacementGeneration) {
                        return;
                    }
                    mainContentReplacementPendingSlot = -1;
                    if (activityDestroyed || slot != activeMainSlot
                            || !isInternalSettingsSlot(slot)) {
                        windowView.setAlpha(1f);
                        return;
                    }
                    hideInternalSettingsPage();
                    windowView.setAlpha(1f);
                    if (existingSlot >= 0 && existingSlot != slot
                            && existingSlot < MAX_WINDOWS
                            && windowApps[existingSlot] != null
                            && !embeddedSlotClosing[existingSlot]) {
                        switchMainSlot(existingSlot, true);
                        return;
                    }
                    startAppInSlot(slot, app, true, true);
                })
                .start();
    }

    private void animateWindowAppAppear(int slot, LauncherApp expectedApp, boolean fadeIn) {
        animateWindowContentAppear(slot, fadeIn, () -> {
            LauncherApp currentApp = windowApps[slot];
            return currentApp != null && currentApp.isSameInstance(expectedApp);
        });
    }

    private void animateInternalSettingsAppear(int slot) {
        animateWindowContentAppear(slot, true, () -> isInternalSettingsSlot(slot));
    }

    private void animateDesktopHomeAppear(int slot) {
        animateWindowContentAppear(slot, true, () -> isDesktopHomeSlot(slot));
    }

    private void animateWindowContentAppear(int slot, boolean fadeIn,
                                            BooleanSupplier stillCurrent) {
        if (slot < 0 || slot >= MAX_WINDOWS || !isWindowSlotEnabled(slot)
                || !stillCurrent.getAsBoolean()) {
            return;
        }
        OneStepWindowView windowView = windowViews[slot];
        if (windowView == null) {
            return;
        }
        windowView.animate().cancel();
        windowView.setPivotX(windowView.getWidth() / 2f);
        windowView.setPivotY(windowView.getHeight() / 2f);
        windowView.setTranslationX(0f);
        windowView.setTranslationY(0f);
        windowView.setScaleX(WINDOW_SCALE_APPEAR_START);
        windowView.setScaleY(WINDOW_SCALE_APPEAR_START);
        windowView.setAlpha(fadeIn ? 0f : 1f);
        windowView.post(() -> {
            if (isWindowAnimationRunning() || !stillCurrent.getAsBoolean()) {
                return;
            }
            windowView.animate().cancel();
            windowView.setPivotX(windowView.getWidth() / 2f);
            windowView.setPivotY(windowView.getHeight() / 2f);
            windowView.setTranslationX(0f);
            windowView.setTranslationY(0f);
            windowView.animate()
                    .alpha(1f)
                    .scaleX(1f)
                    .scaleY(1f)
                    .setDuration(WINDOW_SCALE_APPEAR_MS)
                    .setInterpolator(new AccelerateDecelerateInterpolator())
                    .start();
        });
    }

    private void refreshAllEmbeddedSlotLayouts() {
        refreshAllEmbeddedSlotLayouts(false);
    }

    private void refreshAllEmbeddedSlotLayouts(boolean forceVirtualDisplayResize) {
        if (isWindowAnimationRunning()) {
            scheduleEmbeddedSlotRefresh(forceVirtualDisplayResize);
            return;
        }
        for (int slot = 0; slot < MAX_WINDOWS; slot++) {
            if (windowViews[slot] == null || embeddedSlotClosing[slot]) {
                continue;
            }
            EmbeddedAppHost host = embeddedHosts[slot];
            windowViews[slot].requestLayout();
            windowViews[slot].invalidate();
            if (host != null) {
                View hostView = host.getView();
                if (hostView != null) {
                    hostView.requestLayout();
                    hostView.invalidate();
                }
                host.refreshContainerSize(forceVirtualDisplayResize);
            }
        }
    }

    private void scheduleEmbeddedSlotRefresh() {
        scheduleEmbeddedSlotRefresh(false);
    }

    private void scheduleEmbeddedSlotRefresh(boolean forceVirtualDisplayResize) {
        if (workspace == null) {
            return;
        }
        forceEmbeddedLayoutRefresh |= forceVirtualDisplayResize;
        workspace.removeCallbacks(refreshAllEmbeddedSlotLayoutsRunnable);
        removeEmbeddedLayoutRefreshPreDrawListener();
        workspace.requestLayout();
        ViewTreeObserver observer = workspace.getViewTreeObserver();
        if (observer.isAlive()) {
            embeddedLayoutRefreshObserver = observer;
            embeddedLayoutRefreshPreDrawListener = new ViewTreeObserver.OnPreDrawListener() {
                @Override
                public boolean onPreDraw() {
                    if (embeddedLayoutRefreshPreDrawListener != this) {
                        return true;
                    }
                    workspace.removeCallbacks(refreshAllEmbeddedSlotLayoutsRunnable);
                    runScheduledEmbeddedSlotRefresh();
                    return true;
                }
            };
            observer.addOnPreDrawListener(embeddedLayoutRefreshPreDrawListener);
        }
        workspace.postDelayed(refreshAllEmbeddedSlotLayoutsRunnable,
                EMBEDDED_LAYOUT_REFRESH_DELAY_MS);
    }

    private void runScheduledEmbeddedSlotRefresh() {
        removeEmbeddedLayoutRefreshPreDrawListener();
        boolean forceVirtualDisplayResize = forceEmbeddedLayoutRefresh;
        forceEmbeddedLayoutRefresh = false;
        refreshAllEmbeddedSlotLayouts(forceVirtualDisplayResize);
    }

    private void cancelScheduledEmbeddedSlotRefresh() {
        if (workspace != null) {
            workspace.removeCallbacks(refreshAllEmbeddedSlotLayoutsRunnable);
        }
        forceEmbeddedLayoutRefresh = false;
        removeEmbeddedLayoutRefreshPreDrawListener();
    }

    private void removeEmbeddedLayoutRefreshPreDrawListener() {
        if (embeddedLayoutRefreshObserver != null
                && embeddedLayoutRefreshObserver.isAlive()
                && embeddedLayoutRefreshPreDrawListener != null) {
            embeddedLayoutRefreshObserver.removeOnPreDrawListener(
                    embeddedLayoutRefreshPreDrawListener);
        }
        embeddedLayoutRefreshObserver = null;
        embeddedLayoutRefreshPreDrawListener = null;
    }

    private void dispatchMainBack() {
        if (handleOverlayBack()) {
            return;
        }
        sendBackToActiveMainHost();
    }

    private void handleSystemBack() {
        if (floatingBallController != null
                && floatingBallController.isNotificationPanelShown()) {
            floatingBallController.hideNotificationPanel();
            return;
        }
        if (efficientLayoutController != null && efficientLayoutController.isShowing()) {
            efficientLayoutController.handleBack();
            return;
        }
        if (handleOverlayBack()) {
            return;
        }
        if (sendBackToFloatingWindow()) {
            return;
        }
        if (sendBackToActiveMainHost()) {
            return;
        }
        Log.i(TAG, "Consume root launcher back");
    }

    private void sendBackFromFloatingBall() {
        if (activeMainSlot < 0 || activeMainSlot >= MAX_WINDOWS
                || windowApps[activeMainSlot] == null) {
            OneStepToast.makeText(this, "当前主屏没有可返回的应用", Toast.LENGTH_SHORT).show();
            return;
        }
        if (isLayoutSlot(activeMainSlot)) {
            sendBackToLayoutSlot(activeMainSlot);
            return;
        }
        EmbeddedAppHost host = embeddedHosts[activeMainSlot];
        if (host instanceof RootVirtualDisplayHost) {
            ((RootVirtualDisplayHost) host).sendBackFromFloatingBall(sent ->
                    OneStepToast.makeText(MainActivity.this,
                            sent ? "已发送返回" : "已在当前应用最后一页，保持不退出",
                            Toast.LENGTH_SHORT).show());
            return;
        }
        if (host != null) {
            host.sendBack();
            OneStepToast.makeText(this, "已发送返回", Toast.LENGTH_SHORT).show();
        } else {
            OneStepToast.makeText(this, "当前应用暂不支持返回", Toast.LENGTH_SHORT).show();
        }
    }

    private boolean sendBackToActiveMainHost() {
        if (activeMainSlot < 0 || activeMainSlot >= MAX_WINDOWS
                || windowApps[activeMainSlot] == null) {
            return false;
        }
        if (isLayoutSlot(activeMainSlot)) {
            return sendBackToLayoutSlot(activeMainSlot);
        }
        EmbeddedAppHost host = embeddedHosts[activeMainSlot];
        if (host == null) {
            return false;
        }
        host.sendBack();
        return true;
    }

    private void onHostedAppExitedAfterBack(
            int slot, LauncherApp exitedApp, Runnable afterDesktopTakeover) {
        if (activityDestroyed || exitedApp == null || exitedApp.isHomeEntry()
                || slot < 0 || slot >= MAX_WINDOWS || slot != activeMainSlot
                || embeddedSlotClosing[slot]) {
            return;
        }
        LauncherApp currentApp = windowApps[slot];
        if (currentApp == null || !exitedApp.isSameInstance(currentApp)) {
            return;
        }
        LauncherApp primaryDesktop = resolveBuiltInDesktopApp();
        int existingPrimaryDesktopSlot = primaryDesktop == null
                ? -1 : findSlotByComponent(primaryDesktop.componentName);
        Log.d(TAG, "edgeBack: takeover entered slot=" + slot
                + " existingDesktopSlot=" + existingPrimaryDesktopSlot
                + " killWindow=" + (SystemClock.uptimeMillis() < edgeKillKeepEdgeUntilUptime));
        final int takeoverGeneration = ++desktopTakeoverGeneration;
        desktopHomeRequestPending = false;
        suppressEmbeddedStarts = false;

        if (existingPrimaryDesktopSlot >= 0
                && existingPrimaryDesktopSlot != slot
                && !embeddedSlotClosing[existingPrimaryDesktopSlot]) {
            EmbeddedAppHost desktopHost = embeddedHosts[existingPrimaryDesktopSlot];
            if (desktopHost instanceof RootVirtualDisplayHost) {
                RootVirtualDisplayHost rootDesktopHost =
                        (RootVirtualDisplayHost) desktopHost;
                if (rootDesktopHost.hasResolvedHostedTask(primaryDesktop)) {
                    promoteExistingPrimaryDesktopAfterExit(
                            takeoverGeneration, slot, exitedApp, primaryDesktop,
                            existingPrimaryDesktopSlot, afterDesktopTakeover);
                } else {
                    final int desktopSlot = existingPrimaryDesktopSlot;
                    rootDesktopHost.validateHostedTaskVisible(primaryDesktop,
                            visible -> finishPrimaryDesktopValidationAfterExit(
                                    takeoverGeneration, slot, exitedApp, primaryDesktop,
                                    desktopSlot, afterDesktopTakeover, visible));
                }
            } else {
                promoteExistingPrimaryDesktopAfterExit(
                        takeoverGeneration, slot, exitedApp, primaryDesktop,
                        existingPrimaryDesktopSlot, afterDesktopTakeover);
            }
            return;
        }
        startPrimaryDesktopAfterExit(
                takeoverGeneration, slot, exitedApp, primaryDesktop,
                afterDesktopTakeover);
    }

    private void finishPrimaryDesktopValidationAfterExit(
            int generation, int exitedSlot, LauncherApp exitedApp,
            LauncherApp primaryDesktop, int desktopSlot,
            Runnable afterDesktopTakeover, boolean visible) {
        if (!isCurrentDesktopTakeover(generation, exitedSlot, exitedApp)) {
            return;
        }
        if (visible) {
            promoteExistingPrimaryDesktopAfterExit(
                    generation, exitedSlot, exitedApp, primaryDesktop,
                    desktopSlot, afterDesktopTakeover);
            return;
        }
        Log.w(TAG, "Discard stale built-in desktop slot before app exit takeover: slot="
                + desktopSlot + ", component="
                + primaryDesktop.componentName.flattenToShortString());
        clearStalePrimaryDesktopSlot(desktopSlot, primaryDesktop);
        startPrimaryDesktopAfterExit(
                generation, exitedSlot, exitedApp, primaryDesktop,
                afterDesktopTakeover);
    }

    private void promoteExistingPrimaryDesktopAfterExit(
            int generation, int exitedSlot, LauncherApp exitedApp,
            LauncherApp primaryDesktop, int desktopSlot,
            Runnable afterDesktopTakeover) {
        if (!isCurrentDesktopTakeover(generation, exitedSlot, exitedApp)
                || desktopSlot < 0 || desktopSlot >= MAX_WINDOWS
                || embeddedSlotClosing[desktopSlot]) {
            return;
        }
        LauncherApp desktopApp = windowApps[desktopSlot];
        if (desktopApp == null
                || !primaryDesktop.componentName.equals(desktopApp.componentName)) {
            startPrimaryDesktopAfterExit(
                    generation, exitedSlot, exitedApp, primaryDesktop,
                    afterDesktopTakeover);
            return;
        }
        Log.i(TAG, "Move verified built-in desktop main interface to main slot after app "
                + "exited: desktopSlot=" + desktopSlot
                + ", exitedSlot=" + exitedSlot + ", app=" + exitedApp.packageName);
        // Refilling the main pane with the desktop is a system-driven takeover, not
        // the user enlarging a specific window, so keep the side strip where it is
        // instead of jumping it to the opposite edge.
        mainSlotSwitchKeepSideEdge = true;
        switchMainSlot(desktopSlot, true);
        mainHandler.post(() -> finishExitedSlotCleanupAfterDesktopPromotion(
                generation, exitedSlot, exitedApp, primaryDesktop, desktopSlot,
                afterDesktopTakeover, 0));
    }

    private void startPrimaryDesktopAfterExit(
            int generation, int slot, LauncherApp exitedApp,
            LauncherApp primaryDesktop, Runnable afterDesktopTakeover) {
        if (!isCurrentDesktopTakeover(generation, slot, exitedApp)) {
            return;
        }
        clearExitedHostedAppSlot(slot, exitedApp);
        if (primaryDesktop != null) {
            Log.i(TAG, "Start built-in desktop main interface in exited main slot: slot=" + slot
                    + ", app=" + exitedApp.packageName
                    + ", desktop=" + primaryDesktop.componentName.flattenToShortString());
            startAppInSlot(slot, primaryDesktop, false, true);
            if (afterDesktopTakeover != null) {
                EmbeddedAppHost host = embeddedHosts[slot];
                if (host instanceof RootVirtualDisplayHost) {
                    ((RootVirtualDisplayHost) host).runAfterHostedTaskVisible(
                            primaryDesktop, afterDesktopTakeover);
                } else {
                    mainHandler.post(afterDesktopTakeover);
                }
            }
            return;
        }

        Log.w(TAG, "No system desktop main activity is available after app exited; use OneStep "
                + "desktop fallback");
        requestDesktopHomeInMain();
        if (afterDesktopTakeover != null) {
            mainHandler.post(afterDesktopTakeover);
        }
    }

    private boolean isCurrentDesktopTakeover(
            int generation, int slot, LauncherApp exitedApp) {
        if (generation != desktopTakeoverGeneration || activityDestroyed
                || slot < 0 || slot >= MAX_WINDOWS || slot != activeMainSlot
                || embeddedSlotClosing[slot]) {
            return false;
        }
        LauncherApp currentApp = windowApps[slot];
        return currentApp != null && exitedApp != null
                && exitedApp.isSameInstance(currentApp);
    }

    private void clearStalePrimaryDesktopSlot(int slot, LauncherApp primaryDesktop) {
        if (slot < 0 || slot >= MAX_WINDOWS || primaryDesktop == null) {
            return;
        }
        LauncherApp currentApp = windowApps[slot];
        if (currentApp == null
                || !primaryDesktop.componentName.equals(currentApp.componentName)) {
            return;
        }
        EmbeddedAppHost host = embeddedHosts[slot];
        if (host instanceof RootVirtualDisplayHost) {
            ((RootVirtualDisplayHost) host).concealHostedSurfaceForDesktopTakeover(currentApp);
        }
        embeddedSyncGenerations[slot]++;
        windowApps[slot] = null;
        clearHostedAppRevealState(slot);
        windowViews[slot].setLiveAppVisible(false);
        renderWindows();
    }

    private void finishExitedSlotCleanupAfterDesktopPromotion(
            int generation, int exitedSlot, LauncherApp exitedApp, LauncherApp primaryDesktop,
            int desktopSlot, Runnable afterDesktopTakeover, int attempt) {
        if (generation != desktopTakeoverGeneration || activityDestroyed
                || exitedSlot < 0 || exitedSlot >= MAX_WINDOWS
                || desktopSlot < 0 || desktopSlot >= MAX_WINDOWS) {
            return;
        }
        LauncherApp currentExitedSlotApp = windowApps[exitedSlot];
        if (currentExitedSlotApp == null
                || !exitedApp.isSameInstance(currentExitedSlotApp)) {
            return;
        }
        if (activeMainSlot == desktopSlot && !isWindowAnimationRunning()) {
            clearExitedHostedAppSlot(exitedSlot, exitedApp);
            if (afterDesktopTakeover != null) {
                afterDesktopTakeover.run();
            }
            return;
        }
        LauncherApp desktopApp = windowApps[desktopSlot];
        if (primaryDesktop == null || desktopApp == null
                || !primaryDesktop.componentName.equals(desktopApp.componentName)
                || embeddedSlotClosing[desktopSlot]) {
            Log.w(TAG, "Verified primary desktop slot disappeared during promotion: slot="
                    + desktopSlot);
            startPrimaryDesktopAfterExit(
                    generation, exitedSlot, exitedApp,
                    primaryDesktop, afterDesktopTakeover);
            return;
        }

        boolean animationRunning = isWindowAnimationRunning();
        if (!animationRunning && activeMainSlot != desktopSlot) {
            boolean staleCompletedSwitchPending = mainSlotSwitchPendingSlot == activeMainSlot
                    && mainSlotSwitchPendingOldSlot != activeMainSlot;
            if (staleCompletedSwitchPending) {
                Log.w(TAG, "Clear completed main-slot focus pending before desktop promotion: "
                        + "pending=" + mainSlotSwitchPendingSlot
                        + ", old=" + mainSlotSwitchPendingOldSlot
                        + ", desktop=" + desktopSlot);
                clearPendingMainSlotSwitch();
            }
            if (mainSlotSwitchPendingSlot < 0 && mainContentReplacementPendingSlot < 0) {
                Log.i(TAG, "Retry verified primary desktop promotion: desktopSlot="
                        + desktopSlot + ", exitedSlot=" + exitedSlot
                        + ", attempt=" + attempt);
                switchMainSlot(desktopSlot, true);
            }
        }
        mainHandler.postDelayed(() -> finishExitedSlotCleanupAfterDesktopPromotion(
                generation, exitedSlot, exitedApp, primaryDesktop, desktopSlot,
                afterDesktopTakeover, attempt + 1), 32L);
    }

    private void clearExitedHostedAppSlot(int slot, LauncherApp exitedApp) {
        if (slot < 0 || slot >= MAX_WINDOWS || exitedApp == null) {
            return;
        }
        LauncherApp currentApp = windowApps[slot];
        if (currentApp == null || !exitedApp.isSameInstance(currentApp)) {
            return;
        }
        embeddedSyncGenerations[slot]++;
        EmbeddedAppHost host = embeddedHosts[slot];
        if (host instanceof RootVirtualDisplayHost) {
            ((RootVirtualDisplayHost) host).concealHostedSurfaceForDesktopTakeover(exitedApp);
        }
        windowApps[slot] = null;
        clearHostedAppRevealState(slot);
        windowViews[slot].setLiveAppVisible(false);
        renderWindows();
    }

    private void backgroundOpenedApps() {
        if (!suppressEmbeddedStarts) {
            suppressEmbeddedStarts = true;
            embeddedStartEpoch++;
            embeddedStartEpochStore.persist(embeddedStartEpoch);
        }
        mainSlotSwitchGeneration++;
        clearPendingMainSlotSwitch();
        for (int slot = 0; slot < MAX_WINDOWS; slot++) {
            if (windowApps[slot] == null || embeddedHosts[slot] == null) {
                continue;
            }
            embeddedHosts[slot].invalidateTaskResolution();
        }
        for (int slot = 0; slot < MAX_WINDOWS; slot++) {
            if (windowApps[slot] == null || embeddedHosts[slot] == null) {
                continue;
            }
            embeddedSyncGenerations[slot]++;
            embeddedHosts[slot].sendHome();
        }
    }

    private void suspendEmbeddedStartsForFullscreen() {
        if (suppressEmbeddedStarts) {
            return;
        }
        suppressEmbeddedStarts = true;
        embeddedStartEpoch++;
        embeddedStartEpochStore.persist(embeddedStartEpoch);
    }

    private boolean shouldRunEmbeddedStart(int startEpoch) {
        return !suppressEmbeddedStarts && startEpoch == embeddedStartEpoch;
    }

    private boolean handleOverlayBack() {
        if (performanceMonitorController != null
                && performanceMonitorController.isVisible()) {
            performanceMonitorController.hide();
            return true;
        }
        if (isInternalSettingsVisible()) {
            closeInternalSettingsAndRestoreSlot();
            return true;
        }
        if (hidePlaylistPanel()) {
            return true;
        }
        return false;
    }

    private void openSettingsInMain() {
        openSystemSettingsPage(Settings.ACTION_SETTINGS);
    }

    private void openSystemSettingsPage(String action) {
        if (TextUtils.isEmpty(action)) {
            return;
        }
        Intent intent = new Intent(action);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        ResolveInfo resolveInfo = null;
        try {
            resolveInfo = getPackageManager().resolveActivity(intent,
                    PackageManager.MATCH_DEFAULT_ONLY);
        } catch (RuntimeException ignored) {
        }
        ComponentName componentName = resolveInfo != null && resolveInfo.activityInfo != null
                ? new ComponentName(resolveInfo.activityInfo.packageName,
                resolveInfo.activityInfo.name) : null;
        if (componentName != null) {
            intent.setComponent(componentName);
        }
        String packageName = componentName != null
                ? componentName.getPackageName() : "com.android.settings";
        LauncherApp settingsApp = createSettingsRouteApp(
                action, componentName, resolveInfo, packageName);
        if (settingsApp == null) {
            settingsApp = createLauncherAppForPackage(packageName);
        }
        if (settingsApp == null && !"com.android.settings".equals(packageName)) {
            settingsApp = createLauncherAppForPackage("com.android.settings");
        }
        if (settingsApp == null) {
            OneStepToast.makeText(this, "找不到系统设置", Toast.LENGTH_SHORT).show();
            return;
        }
        VirtualWindowController existingFloating = findFloatingWindow(settingsApp);
        if (existingFloating != null) {
            existingFloating.closeWindow(true, false);
        }
        quickSettingsApp = settingsApp;
        quickSettingsActive = true;
        routedLaunchIntents.put(settingsApp.instanceKey(), intent);
        hideInternalSettingsPage();
        if (!showFloatingApp(settingsApp, true, 800, 0.8f)) {
            quickSettingsActive = false;
            quickSettingsApp = null;
            routedLaunchIntents.remove(settingsApp.instanceKey());
        }
        updateTopNavigationControls();
        mainHandler.postDelayed(this::updateTopNavigationControls, 200L);
        mainHandler.postDelayed(this::updateTopNavigationControls, 700L);
    }

    /**
     * Builds an entry whose package matches the component actually started. On ColorOS
     * the Bluetooth/WLAN pages live in com.oplus.wirelesssettings while the Settings
     * launcher entry belongs to com.android.settings; hosted task resolution keys on
     * the component package, so the floating window would otherwise never reveal.
     */
    private LauncherApp createSettingsRouteApp(String action, ComponentName componentName,
                                               ResolveInfo resolveInfo, String packageName) {
        if (componentName == null || resolveInfo == null
                || resolveInfo.activityInfo == null) {
            return null;
        }
        Drawable icon = null;
        try {
            icon = resolveInfo.loadIcon(getPackageManager());
        } catch (RuntimeException ignored) {
        }
        String label = null;
        try {
            CharSequence text = resolveInfo.loadLabel(getPackageManager());
            if (!TextUtils.isEmpty(text)) {
                label = text.toString();
            }
        } catch (RuntimeException ignored) {
        }
        Intent launchIntent = new Intent(action);
        launchIntent.setComponent(componentName);
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return LauncherApp.createUnlistedEntry(
                TextUtils.isEmpty(label) ? "设置" : label,
                packageName, icon, launchIntent);
    }

    private boolean isQuickSettingsPageOpen() {
        if (!quickSettingsActive || quickSettingsApp == null) {
            return false;
        }
        if (findFloatingWindow(quickSettingsApp) != null) {
            return true;
        }
        quickSettingsActive = false;
        quickSettingsApp = null;
        return false;
    }

    private void closeQuickSettingsPage() {
        LauncherApp closingQuickSettingsApp = quickSettingsApp;
        quickSettingsActive = false;
        quickSettingsApp = null;
        if (closingQuickSettingsApp != null) {
            VirtualWindowController floating = findFloatingWindow(closingQuickSettingsApp);
            if (floating != null) {
                floating.closeWindow(true, true);
            }
        }
        updateTopNavigationControls();
    }

    private LauncherApp createLauncherAppForPackage(String packageName) {
        return createLauncherAppForPackage(packageName, -1, null);
    }

    private LauncherApp createLauncherAppForPackage(String packageName, int userId,
                                                    ComponentName componentName) {
        try {
            if (launcherAppRepository == null) {
                return null;
            }
            return userId >= 0
                    ? launcherAppRepository.loadLauncherApp(
                            packageName, userId, componentName)
                    : launcherAppRepository.loadLauncherApp(packageName);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private void addOrFocusLatestApp(String packageName) {
        for (LauncherApp app : launcherApps) {
            if (TextUtils.equals(app.packageName, packageName)) {
                addOrFocusApp(app);
                return;
            }
        }
        LauncherApp app = createLauncherAppForPackage(packageName);
        if (app != null) {
            addOrFocusApp(app);
        }
    }

    private void swapWithMain(int slot) {
        if (slot < 0 || slot >= MAX_WINDOWS || slot == activeMainSlot
                || (windowApps[slot] == null && !isInternalSettingsSlot(slot)
                && !isDesktopHomeSlot(slot))
                || embeddedSlotClosing[slot]) {
            return;
        }
        if (isMainPaneSlot(slot)) {
            activateMainPane(slot, true);
            return;
        }
        if (dualMainLayout) {
            int middleMainSlot = getMiddleMainSlot();
            if (middleMainSlot < 0 || !activateMainPane(middleMainSlot, false)) {
                return;
            }
        }
        switchMainSlot(slot, true);
    }

    private void handleSideSlotClick(int slot) {
        boolean emptySideSlot = slot >= 0 && slot < MAX_WINDOWS
                && !isMainPaneSlot(slot) && isWindowSlotEnabled(slot)
                && !hasWindowContent(slot) && !embeddedSlotClosing[slot];
        LauncherApp mainApp = activeMainSlot >= 0 && activeMainSlot < MAX_WINDOWS
                ? windowApps[activeMainSlot] : null;
        boolean interactionBlocked = activityDestroyed || suppressEmbeddedStarts
                || exitOneStepPending || isCrossAppRouteUiBusy();
        EmptySideSlotClickPolicy.Action action = EmptySideSlotClickPolicy.decide(
                emptySideSlot, findDisplayedMainDesktopSlot() >= 0,
                mainApp != null && !mainApp.isHomeEntry(), interactionBlocked);
        switch (action) {
            case SHOW_DESKTOP_ALREADY_DISPLAYED:
                OneStepToast.makeText(this, "当前已显示内置桌面", Toast.LENGTH_SHORT).show();
                return;
            case SHOW_DESKTOP_AND_PROMOTE:
                showBuiltInDesktopInEmptySideSlot(slot);
                return;
            case IGNORE:
            default:
                swapWithMain(slot);
        }
    }

    private void showBuiltInDesktopInEmptySideSlot(int slot) {
        if (dualMainLayout) {
            int middleMainSlot = getMiddleMainSlot();
            if (middleMainSlot < 0 || !activateMainPane(middleMainSlot, false)) {
                return;
            }
        }
        LauncherApp desktopApp = resolveBuiltInDesktopApp();
        if (desktopApp != null) {
            stageAppForMainPromotion(slot, desktopApp);
        } else {
            stageDesktopHomeForMainPromotion(slot);
        }
    }

    private void dismissSideWindow(int slot) {
        if (isLayoutSlot(slot)) {
            // 正方向划出: kill every app in the layout and release the slot.
            killLayoutSlot(slot);
            return;
        }
        dismissAppWindow(slot, false, null);
    }

    private void dismissDisplayedBuiltInDesktop(
            int slot, LauncherApp desktopApp, Runnable completion) {
        if (slot < 0 || slot >= MAX_WINDOWS || desktopApp == null
                || windowApps[slot] == null
                || !desktopApp.isSameInstance(windowApps[slot])) {
            mainHandler.post(completion);
            return;
        }
        dismissAppWindow(slot, true, completion);
    }

    private void dismissAppWindow(int slot, boolean allowMainPane, Runnable completion) {
        dismissAppWindow(slot, allowMainPane, false, completion);
    }

    private void backgroundAppWindow(int slot, boolean allowMainPane, Runnable completion) {
        dismissAppWindow(slot, allowMainPane, true, completion);
    }

    private void dismissAppWindow(int slot, boolean allowMainPane, boolean backgroundOnly,
                                  Runnable completion) {
        dismissAppWindow(slot, allowMainPane, backgroundOnly, false, completion);
    }

    private void dismissAppWindow(int slot, boolean allowMainPane, boolean backgroundOnly,
                                  boolean keepProcess, Runnable completion) {
        if (isLayoutSlot(slot)) {
            if (backgroundOnly) {
                OneStepToast.makeText(this, "高效布局不支持放入后台",
                        Toast.LENGTH_SHORT).show();
                if (completion != null) {
                    mainHandler.post(completion);
                }
                return;
            }
            closeLayoutSession(slot, true, completion);
            return;
        }
        if (slot < 0 || slot >= MAX_WINDOWS || (!allowMainPane && isMainPaneSlot(slot))
                || (windowApps[slot] == null && !isInternalSettingsSlot(slot)
                && !isDesktopHomeSlot(slot))
                || embeddedSlotClosing[slot]) {
            if (completion != null) {
                mainHandler.post(completion);
            }
            return;
        }
        if (isDesktopHomeSlot(slot)) {
            dismissDesktopHomeSideWindow(slot);
            return;
        }
        if (isInternalSettingsSlot(slot)) {
            dismissInternalSettingsSideWindow(slot);
            return;
        }
        embeddedSlotClosing[slot] = true;
        embeddedSyncGenerations[slot]++;
        LauncherApp dismissedApp = windowApps[slot];
        EmbeddedAppHost dismissedHost = embeddedHosts[slot];
        long dismissStartedUptime = SystemClock.uptimeMillis();
        OneStepWindowView windowView = windowViews[slot];
        int direction = getSideDismissDirection();
        windowView.animate().cancel();
        windowView.setElevation(0f);
        windowView.setTranslationZ(0f);
        windowView.setZ(0f);
        windowViews[activeMainSlot].bringToFront();
        ViewPropertyAnimator animator = windowView.animate()
                .alpha(0.18f)
                .setDuration(SIDE_DISMISS_SETTLE_MS)
                .setInterpolator(new AccelerateDecelerateInterpolator());
        if (verticalWindowLayout) {
            animator.translationY(windowView.getHeight() + dp(24));
        } else {
            animator.translationX(direction * (windowView.getWidth() + dp(24)));
        }
        animator.start();
        closeDismissedSlot(slot, dismissedApp, dismissedHost, windowView,
                dismissStartedUptime, allowMainPane, backgroundOnly, keepProcess, completion);
    }

    private void dismissInternalSettingsSideWindow(int slot) {
        OneStepWindowView windowView = windowViews[slot];
        int direction = getSideDismissDirection();
        windowView.animate().cancel();
        ViewPropertyAnimator animator = windowView.animate()
                .alpha(0.18f)
                .setDuration(SIDE_DISMISS_SETTLE_MS)
                .setInterpolator(new AccelerateDecelerateInterpolator());
        if (verticalWindowLayout) {
            animator.translationY(windowView.getHeight() + dp(24));
        } else {
            animator.translationX(direction * (windowView.getWidth() + dp(24)));
        }
        animator.withEndAction(() -> {
            if (activityDestroyed || isMainPaneSlot(slot) || !isInternalSettingsSlot(slot)) {
                return;
            }
            hideInternalSettingsPage();
            windowView.setTranslationX(0f);
            windowView.setTranslationY(0f);
            windowView.setScaleX(1f);
            windowView.setScaleY(1f);
            windowView.setAlpha(1f);
            renderWindows();
        }).start();
    }

    private void dismissDesktopHomeSideWindow(int slot) {
        OneStepWindowView windowView = windowViews[slot];
        int direction = getSideDismissDirection();
        windowView.animate().cancel();
        ViewPropertyAnimator animator = windowView.animate()
                .alpha(0.18f)
                .setDuration(SIDE_DISMISS_SETTLE_MS)
                .setInterpolator(new AccelerateDecelerateInterpolator());
        if (verticalWindowLayout) {
            animator.translationY(windowView.getHeight() + dp(24));
        } else {
            animator.translationX(direction * (windowView.getWidth() + dp(24)));
        }
        animator.withEndAction(() -> {
            if (activityDestroyed || isMainPaneSlot(slot) || !isDesktopHomeSlot(slot)) {
                return;
            }
            windowView.hideDesktopHome();
            windowView.setTranslationX(0f);
            windowView.setTranslationY(0f);
            windowView.setScaleX(1f);
            windowView.setScaleY(1f);
            windowView.setAlpha(1f);
            renderWindows();
        }).start();
    }

    private void closeDismissedSlot(int slot, LauncherApp dismissedApp,
                                    EmbeddedAppHost dismissedHost, OneStepWindowView windowView,
                                    long dismissStartedUptime, boolean allowMainPane,
                                    boolean backgroundOnly, boolean keepProcess,
                                    Runnable completion) {
        Runnable onClosed = () -> finishDismissedSlotAfterAnimation(slot, dismissedApp,
                dismissedHost, windowView, dismissStartedUptime, allowMainPane, completion);
        if (dismissedHost == null) {
            onClosed.run();
            return;
        }
        if (backgroundOnly) {
            try {
                dismissedHost.sendHome();
            } catch (RuntimeException e) {
                Log.w(TAG, "Background app failed for slot " + slot + ": "
                        + e.getClass().getSimpleName());
            }
            mainHandler.postDelayed(onClosed, BACKGROUND_HOME_SETTLE_MS);
            return;
        }
        try {
            if (keepProcess && dismissedHost instanceof RootVirtualDisplayHost) {
                ((RootVirtualDisplayHost) dismissedHost)
                        .closeAppKeepingProcess(dismissedApp, onClosed);
            } else {
                dismissedHost.closeApp(dismissedApp, onClosed);
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "Close dismissed app failed for slot " + slot + ": "
                    + e.getClass().getSimpleName());
            onClosed.run();
        }
    }

    private void finishDismissedSlotAfterAnimation(int slot, LauncherApp dismissedApp,
                                                   EmbeddedAppHost dismissedHost,
                                                   OneStepWindowView windowView,
                                                   long dismissStartedUptime,
                                                   boolean allowMainPane, Runnable completion) {
        long animationEndUptime = dismissStartedUptime + SIDE_DISMISS_SETTLE_MS + 16L;
        long remainingMs = Math.max(0L, animationEndUptime - SystemClock.uptimeMillis());
        windowView.postDelayed(() -> {
            if (slot >= 0 && slot < MAX_WINDOWS && embeddedSlotClosing[slot]
                    && windowApps[slot] == dismissedApp
                    && embeddedHosts[slot] == dismissedHost) {
                windowView.setLiveAppVisible(false);
                finishDismissedSlot(slot, dismissedApp, dismissedHost, windowView,
                        allowMainPane, completion);
            } else if (completion != null) {
                completion.run();
            }
        }, remainingMs);
    }

    private void finishDismissedSlot(int slot, LauncherApp dismissedApp,
                                     EmbeddedAppHost dismissedHost, OneStepWindowView windowView,
                                     boolean allowMainPane, Runnable completion) {
        mainHandler.post(() -> {
            if (activityDestroyed || slot < 0 || slot >= MAX_WINDOWS
                    || !embeddedSlotClosing[slot]
                    || (!allowMainPane && isMainPaneSlot(slot))
                    || embeddedHosts[slot] != dismissedHost
                    || windowApps[slot] != dismissedApp) {
                if (completion != null && !activityDestroyed) {
                    completion.run();
                }
                return;
            }
            windowApps[slot] = null;
            clearHostedAppRevealState(slot);
            embeddedSlotClosing[slot] = false;
            windowView.setTranslationX(0f);
            windowView.setTranslationY(0f);
            windowView.setScaleX(1f);
            windowView.setScaleY(1f);
            windowView.setAlpha(1f);
            renderWindows();
            applyWindowLayout(false);
            if (completion != null) {
                completion.run();
            }
        });
    }

    private void settleSideWindowBack(OneStepWindowView windowView) {
        windowView.animate().cancel();
        windowView.animate()
                .translationX(0f)
                .translationY(0f)
                .alpha(1f)
                .setDuration(160)
                .setInterpolator(new AccelerateDecelerateInterpolator())
                .start();
    }

    private boolean isSideRailOnLeft() {
        return !mainOnLeft;
    }

    private int getSideDismissDirection() {
        return isSideRailOnLeft() ? -1 : 1;
    }

    private boolean movedPastSideDismissThreshold(float dx, float dy) {
        if (verticalWindowLayout) {
            return dy > 0
                    && Math.abs(dy) >= dp(SIDE_DISMISS_DISTANCE_DP)
                    && Math.abs(dy) > Math.abs(dx) * 0.85f;
        }
        int direction = getSideDismissDirection();
        return dx * direction > 0
                && Math.abs(dx) >= dp(SIDE_DISMISS_DISTANCE_DP)
                && Math.abs(dx) > Math.abs(dy) * 0.85f;
    }

    private void switchMainSlot(int newMainSlot, boolean animate) {
        switchMainSlot(newMainSlot, animate, null);
    }

    private void switchMainSlot(int newMainSlot, boolean animate, LauncherApp fullscreenApp) {
        // TEMP diagnostics: identify every main-slot switch that happens while a
        // swipe-kill is settling so the unwanted 1->2 promotion can be traced.
        if (SystemClock.uptimeMillis() < edgeKillKeepEdgeUntilUptime) {
            StackTraceElement[] st = new Throwable().getStackTrace();
            StringBuilder sb = new StringBuilder();
            for (int i = 1; i < Math.min(st.length, 6); i++) {
                sb.append(st[i].getMethodName()).append('<');
            }
            Log.d(TAG, "edgeBack: switchMainSlot " + activeMainSlot + "->" + newMainSlot
                    + " via " + sb);
        }
        if (fullscreenApp != null && !canFocusFullscreenApp(newMainSlot, fullscreenApp)) {
            return;
        }
        if (newMainSlot >= 0 && newMainSlot < MAX_WINDOWS
                && newMainSlot != activeMainSlot && isMainPaneSlot(newMainSlot)) {
            if (activateMainPane(newMainSlot, true) && fullscreenApp != null) {
                applyWindowLayoutWithMainSizeRefresh(
                        needsMainSizeRefreshForCurrentLayout("fullscreen slot switch"));
                refreshFloatingBallSlot();
            }
            return;
        }
        if (newMainSlot < 0 || newMainSlot >= MAX_WINDOWS
                || newMainSlot == activeMainSlot || embeddedSlotClosing[newMainSlot]
                || isWindowAnimationRunning() || mainSlotSwitchPendingSlot >= 0
                || mainContentReplacementPendingSlot >= 0) {
            mainSlotSwitchKeepSideEdge = false;
            return;
        }
        int oldMainSlot = activeMainSlot;
        int sideIndex = sideSlotOrder.indexOf(newMainSlot);
        if (sideIndex < 0) {
            mainSlotSwitchKeepSideEdge = false;
            return;
        }
        if (mainSlotSwitchPendingSlot == newMainSlot
                && mainSlotSwitchPendingOldSlot == oldMainSlot) {
            return;
        }
        beginWindowSwitchAnimationCriticalSection();
        final int switchGeneration = ++mainSlotSwitchGeneration;
        EmbeddedAppHost promotedHost = embeddedHosts[newMainSlot];
        if (windowApps[newMainSlot] != null
                && promotedHost instanceof RootVirtualDisplayHost) {
            mainSlotSwitchPendingSlot = newMainSlot;
            mainSlotSwitchPendingOldSlot = oldMainSlot;
            ((RootVirtualDisplayHost) promotedHost).checkDisplayImeLocalPolicy(
                    "slot promoted to main",
                    () -> {
                        if (switchGeneration != mainSlotSwitchGeneration) {
                            clearPendingMainPromotionContent(newMainSlot);
                            clearPendingMainSlotSwitch();
                            scheduleDeferredWindowSwitchWorkFlush();
                            return;
                        }
                        finishMainSlotSwitchAfterPolicy(switchGeneration, oldMainSlot,
                                newMainSlot, animate, fullscreenApp);
                    },
                    () -> rejectMainSlotSwitch(switchGeneration, oldMainSlot, newMainSlot,
                            fullscreenApp, "IME policy was not confirmed",
                            "输入法显示策略设置失败，请重试"));
            return;
        }
        finishMainSlotSwitchAfterPolicy(switchGeneration, oldMainSlot,
                newMainSlot, animate, fullscreenApp);
    }

    private void clearPendingMainSlotSwitch() {
        mainSlotSwitchPendingSlot = -1;
        mainSlotSwitchPendingOldSlot = -1;
    }

    private void finishMainSlotSwitchAfterPolicy(int switchGeneration, int oldMainSlot,
                                                 int newMainSlot, boolean animate,
                                                 LauncherApp fullscreenApp) {
        if (switchGeneration != mainSlotSwitchGeneration
                || activeMainSlot != oldMainSlot) {
            clearPendingMainPromotionContent(newMainSlot);
            clearPendingMainSlotSwitch();
            scheduleDeferredWindowSwitchWorkFlush();
            return;
        }
        Runnable transferFocus = () -> {
            if (switchGeneration == mainSlotSwitchGeneration
                    && activeMainSlot == newMainSlot) {
                transferMainSlotFocus(switchGeneration, oldMainSlot, newMainSlot);
            }
        };
        Runnable performSwitch = () -> {
            // Consume the one-shot keep-edge flag here so aborted switches
            // can never leak it into a later user-initiated promotion.
            boolean keepSideEdge = consumeMainSlotSwitchKeepSideEdge();
            if (switchGeneration != mainSlotSwitchGeneration
                    || activeMainSlot != oldMainSlot) {
                clearPendingMainPromotionContent(newMainSlot);
                clearPendingMainSlotSwitch();
                scheduleDeferredWindowSwitchWorkFlush();
                return;
            }
            if (!completeMainSlotSwitch(oldMainSlot, newMainSlot, animate, transferFocus,
                    keepSideEdge, fullscreenApp)) {
                clearPendingMainPromotionContent(newMainSlot);
                clearPendingMainSlotSwitch();
                scheduleDeferredWindowSwitchWorkFlush();
            }
        };
        if (animate && shouldWarmUpIdleWindowSwitch()
                && !canUseSurfaceWindowAnimationForCurrentLayout()) {
            warmUpIdleWindowSwitch(switchGeneration, oldMainSlot, newMainSlot, performSwitch);
        } else {
            performSwitch.run();
        }
    }

    private boolean canUseSurfaceWindowAnimationForCurrentLayout() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            return false;
        }
        int liveSurfaceCount = 0;
        for (int slot = 0; slot < MAX_WINDOWS; slot++) {
            if (!isWindowSlotEnabled(slot)) {
                continue;
            }
            if (windowApps[slot] == null
                    || !(embeddedHosts[slot] instanceof RootVirtualDisplayHost)) {
                return false;
            }
            liveSurfaceCount++;
        }
        return liveSurfaceCount >= 2;
    }

    private boolean shouldWarmUpIdleWindowSwitch() {
        return workspace != null && workspace.isAttachedToWindow()
                && SystemClock.uptimeMillis() - windowAnimationController.getLastAnimationEndUptime()
                >= WINDOW_SWITCH_IDLE_WARMUP_THRESHOLD_MS;
    }

    private void warmUpIdleWindowSwitch(int switchGeneration, int oldMainSlot,
                                        int newMainSlot, Runnable performSwitch) {
        OneStepWindowView oldMainView = windowViews[oldMainSlot];
        OneStepWindowView newMainView = windowViews[newMainSlot];
        if (oldMainView != null) {
            oldMainView.invalidate();
        }
        if (newMainView != null) {
            newMainView.invalidate();
        }
        workspace.invalidate();
        workspace.postOnAnimation(() -> {
            if (switchGeneration != mainSlotSwitchGeneration
                    || activeMainSlot != oldMainSlot
                    || newMainSlot < 0 || newMainSlot >= MAX_WINDOWS
                    || embeddedSlotClosing[newMainSlot]) {
                clearPendingMainPromotionContent(newMainSlot);
                clearPendingMainSlotSwitch();
                scheduleDeferredWindowSwitchWorkFlush();
                return;
            }
            workspace.postOnAnimation(performSwitch);
        });
    }

    private void transferMainSlotFocus(int switchGeneration, int oldMainSlot, int newMainSlot) {
        EmbeddedAppHost oldHost = embeddedHosts[oldMainSlot];
        if (oldHost instanceof RootVirtualDisplayHost) {
            RootVirtualDisplayHost oldRootHost = (RootVirtualDisplayHost) oldHost;
            oldRootHost.depriveHostedInputFocus();
        }
        if (windowApps[newMainSlot] == null) {
            clearPendingMainSlotSwitch();
            return;
        }
        EmbeddedAppHost newHost = embeddedHosts[newMainSlot];
        if (newHost instanceof RootVirtualDisplayHost) {
            RootVirtualDisplayHost newRootHost = (RootVirtualDisplayHost) newHost;
            cancelScheduledHostedDisplayFocus();
            newRootHost.focusHostedDisplayAsync("main slot switched", () -> {
                if (switchGeneration == mainSlotSwitchGeneration
                        && activeMainSlot == newMainSlot) {
                    newRootHost.restoreHostedInputFocus();
                    refreshAllHostedSensorLandscapeRotations();
                }
                if (mainSlotSwitchPendingSlot == newMainSlot
                        && mainSlotSwitchPendingOldSlot == oldMainSlot) {
                    clearPendingMainSlotSwitch();
                }
            });
            return;
        }
        clearPendingMainSlotSwitch();
    }

    private void rejectMainSlotSwitch(int switchGeneration, int oldMainSlot, int newMainSlot,
                                      LauncherApp fullscreenApp,
                                      String logReason, String userMessage) {
        if (switchGeneration != mainSlotSwitchGeneration) {
            clearPendingMainPromotionContent(newMainSlot);
            clearPendingMainSlotSwitch();
            scheduleDeferredWindowSwitchWorkFlush();
            return;
        }
        clearPendingMainPromotionContent(newMainSlot);
        clearPendingMainSlotSwitch();
        scheduleDeferredWindowSwitchWorkFlush();
        if (activityDestroyed || exitOneStepPending || activeMainSlot != oldMainSlot
                || (fullscreenApp == null ? suppressEmbeddedStarts
                : !canFocusFullscreenApp(newMainSlot, fullscreenApp))) {
            return;
        }
        if (embeddedSlotClosing[newMainSlot]) {
            return;
        }
        Log.w(TAG, "Keep current main slot because " + logReason + ": slot=" + newMainSlot);
        OneStepToast.makeText(this, userMessage, Toast.LENGTH_SHORT).show();
    }

    private boolean consumeMainSlotSwitchKeepSideEdge() {
        boolean keep = mainSlotSwitchKeepSideEdge;
        mainSlotSwitchKeepSideEdge = false;
        return keep;
    }

    private boolean completeMainSlotSwitch(int oldMainSlot, int newMainSlot, boolean animate,
                                           Runnable onLayoutSettled, boolean keepSideEdge,
                                           LauncherApp fullscreenApp) {
        // A fullscreen selection only promotes an existing app; it must not resume
        // background embedded starts that were suspended when exiting OneStep mode.
        if (activityDestroyed || exitOneStepPending || activeMainSlot != oldMainSlot
                || (fullscreenApp == null ? suppressEmbeddedStarts
                : !canFocusFullscreenApp(newMainSlot, fullscreenApp))
                || newMainSlot < 0 || newMainSlot >= MAX_WINDOWS
                || newMainSlot == oldMainSlot || embeddedSlotClosing[newMainSlot]
                || (windowApps[newMainSlot] == null
                && !isInternalSettingsSlot(newMainSlot)
                && !isDesktopHomeSlot(newMainSlot)
                && !isPendingMainAppStartSlot(newMainSlot)
                && !isPendingInternalSettingsSlot(newMainSlot)
                && !isPendingDesktopHomeSlot(newMainSlot))) {
            return false;
        }
        int sideIndex = sideSlotOrder.indexOf(newMainSlot);
        if (sideIndex < 0) {
            return false;
        }
        sideSlotOrder.set(sideIndex, oldMainSlot);
        if (oldMainSlot == firstMainSlot) {
            firstMainSlot = newMainSlot;
        } else if (oldMainSlot == secondMainSlot) {
            secondMainSlot = newMainSlot;
        } else {
            return false;
        }
        activeMainSlot = newMainSlot;
        EmbeddedAppHost oldHost = embeddedHosts[oldMainSlot];
        if (oldHost instanceof RootVirtualDisplayHost) {
            ((RootVirtualDisplayHost) oldHost).syncLaunchRoutingSource();
        }
        EmbeddedAppHost newHost = embeddedHosts[newMainSlot];
        if (newHost instanceof RootVirtualDisplayHost) {
            ((RootVirtualDisplayHost) newHost).syncLaunchRoutingSource();
        }
        // Whichever promotion path wins the race after a kill, honor the freeze
        // window so the slot list never jumps to the opposite edge.
        boolean keepEdge = fullscreenApp != null || keepSideEdge
                || SystemClock.uptimeMillis() < edgeKillKeepEdgeUntilUptime;
        if (!dualMainLayout && !keepEdge) {
            mainOnLeft = !mainOnLeft;
        }
        updateTopNavigationControls();
        applyWindowLayout(animate, () -> {
            if (fullscreenApp == null) {
                startPendingMainAppAfterPromotion(newMainSlot);
                showPendingInternalSettingsAfterPromotion(newMainSlot);
                showPendingDesktopHomeAfterPromotion(newMainSlot);
            }
            refreshEmbeddedSlotsAfterRoleChange(oldMainSlot, newMainSlot);
            if (fullscreenApp != null) {
                refreshFloatingBallSlot();
            } else if (hasRoutedLaunchIntent(windowApps[newMainSlot])) {
                syncEmbeddedSlot(newMainSlot);
            }
            if (onLayoutSettled != null) {
                onLayoutSettled.run();
            }
        });
        if (!isWindowAnimationRunning() && windowSwitchAnimationCritical) {
            scheduleDeferredWindowSwitchWorkFlush();
        }
        return true;
    }

    private void refreshEmbeddedSlotsAfterRoleChange(int oldMainSlot, int newMainSlot) {
        refreshEmbeddedSlotAfterRoleChange(oldMainSlot);
        if (newMainSlot != oldMainSlot) {
            refreshEmbeddedSlotAfterRoleChange(newMainSlot);
        }
    }

    private void refreshEmbeddedSlotAfterRoleChange(int slot) {
        if (slot < 0 || slot >= MAX_WINDOWS || embeddedSlotClosing[slot]
                || windowApps[slot] == null) {
            return;
        }
        EmbeddedAppHost host = embeddedHosts[slot];
        if (host != null) {
            host.refreshContainerSize();
        }
    }

    private boolean shouldUseDualMainLayout(Configuration configuration) {
        return configuration != null
                && WindowLayoutModePolicy.shouldUseDualMain(
                        configuration.smallestScreenWidthDp,
                        configuration.screenWidthDp,
                        configuration.screenHeightDp);
    }

    private void registerHostedOrientationRequestReceiver() {
        if (hostedOrientationReceiverRegistered) {
            return;
        }
        IntentFilter filter = new IntentFilter(HostedOrientationRequest.ACTION);
        try {
            ContextCompat.registerReceiver(this, hostedOrientationRequestReceiver, filter,
                    ContextCompat.RECEIVER_EXPORTED);
            hostedOrientationReceiverRegistered = true;
        } catch (RuntimeException e) {
            Log.w(TAG, "Unable to register hosted orientation receiver", e);
        }
    }

    private void unregisterHostedOrientationRequestReceiver() {
        if (!hostedOrientationReceiverRegistered) {
            return;
        }
        try {
            unregisterReceiver(hostedOrientationRequestReceiver);
        } catch (RuntimeException e) {
            Log.w(TAG, "Unable to unregister hosted orientation receiver", e);
        }
        hostedOrientationReceiverRegistered = false;
    }

    private void registerImeModeHintReceiver() {
        if (imeModeHintReceiverRegistered) {
            return;
        }
        IntentFilter filter = new IntentFilter(BaiduImeHook.ACTION_MODE_HINT);
        try {
            ContextCompat.registerReceiver(this, imeModeHintReceiver, filter,
                    ContextCompat.RECEIVER_EXPORTED);
            imeModeHintReceiverRegistered = true;
        } catch (RuntimeException e) {
            Log.w(TAG, "Unable to register IME mode hint receiver", e);
        }
    }

    private void unregisterImeModeHintReceiver() {
        if (!imeModeHintReceiverRegistered) {
            return;
        }
        try {
            unregisterReceiver(imeModeHintReceiver);
        } catch (RuntimeException e) {
            Log.w(TAG, "Unable to unregister IME mode hint receiver", e);
        }
        imeModeHintReceiverRegistered = false;
    }

    /** Resolves the floating window that hosts the given virtual display. */
    private int findFloatingSlotForDisplayId(int displayId) {
        for (int i = 0; i < floatingWindowControllers.length; i++) {
            int slot = floatingSlotAt(i);
            if (slot < 0 || slot >= embeddedHosts.length) {
                continue;
            }
            EmbeddedAppHost embeddedHost = embeddedHosts[slot];
            if (embeddedHost instanceof RootVirtualDisplayHost
                    && ((RootVirtualDisplayHost) embeddedHost).getDisplayId() == displayId) {
                return slot;
            }
        }
        return -1;
    }

    /**
     * Reacts to an orientation request from an app hosted in a floating window: entering
     * landscape rotates the floating window (and therefore its virtual display) to
     * landscape; exiting restores the window's previous shape. The host screen is never
     * rotated.
     */
    private void handleHostedFloatingOrientationRequest(int displayId,
                                                        int requestedOrientation) {
        if (activityDestroyed || !fullHomeInitialized || displayId <= 0) {
            return;
        }
        int kind = HostedOrientationRequest.classify(requestedOrientation);
        if (kind == HostedOrientationRequest.KIND_NONE) {
            return;
        }
        int slot = findFloatingSlotForDisplayId(displayId);
        if (slot >= 0) {
            if (kind == HostedOrientationRequest.KIND_LANDSCAPE) {
                enterHostedFloatingLandscape(slot, displayId, requestedOrientation);
            } else if ((kind == HostedOrientationRequest.KIND_PORTRAIT
                    || kind == HostedOrientationRequest.KIND_EXIT_FULLSCREEN)
                    && hostedFloatingFullscreenSlot == slot) {
                exitHostedFloatingFullscreen("hosted app requested portrait");
            }
            return;
        }
        handleHostedSlotContentOrientation(displayId, requestedOrientation, kind);
    }

    /**
     * Handles an in-slot app (main/side slot virtual display) requesting landscape or
     * exiting fullscreen. Only portrait virtual displays (height > width) need content
     * rotation; landscape-addressed displays are left to their natural orientation.
     */
    private void handleHostedSlotContentOrientation(int displayId,
                                                    int requestedOrientation,
                                                    int kind) {
        RootVirtualDisplayHost host = findRootVirtualDisplayHost(displayId);
        if (host == null) {
            return;
        }
        if (host.getDisplayHeight() <= host.getDisplayWidth()) {
            return;
        }
        if (kind == HostedOrientationRequest.KIND_LANDSCAPE) {
            int previous = host.getContentRotation();
            if (!hostedSlotContentRotationRestore.containsKey(displayId)) {
                hostedSlotContentRotationRestore.put(displayId, previous);
            }
            int targetRotation = resolveSlotLandscapeContentRotation(requestedOrientation);
            host.setContentRotation(targetRotation);
            Log.i(TAG, "Hosted slot app requested landscape content: display=" + displayId
                    + ", rotation=" + targetRotation + ", requested=" + requestedOrientation);
        } else if (kind == HostedOrientationRequest.KIND_PORTRAIT
                || kind == HostedOrientationRequest.KIND_EXIT_FULLSCREEN) {
            Integer restore = hostedSlotContentRotationRestore.remove(displayId);
            int targetRotation = restore != null ? restore : Surface.ROTATION_0;
            host.setContentRotation(targetRotation);
            Log.i(TAG, "Hosted slot app exited landscape content: display=" + displayId
                    + ", rotation=" + targetRotation + ", requested=" + requestedOrientation);
        }
    }

    private int resolveSlotLandscapeContentRotation(int requestedOrientation) {
        if (requestedOrientation == ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE) {
            return Surface.ROTATION_270;
        }
        if (requestedOrientation == ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                || requestedOrientation == ActivityInfo.SCREEN_ORIENTATION_USER_LANDSCAPE) {
            int sensorRotation = getLatestPhysicalLandscapeRotation();
            if (sensorRotation == Surface.ROTATION_90 || sensorRotation == Surface.ROTATION_270) {
                return sensorRotation;
            }
        }
        return Surface.ROTATION_90;
    }

    private void enterHostedFloatingLandscape(int slot, int displayId,
                                              int requestedOrientation) {
        if (slot < FLOATING_SLOT) {
            return;
        }
        int index = slot - FLOATING_SLOT;
        if (index < 0 || index >= floatingWindowControllers.length) {
            return;
        }
        VirtualWindowController controller = floatingWindowControllers[index];
        if (controller == null || !controller.isShowing() || controller.isMinimized()) {
            return;
        }
        if (hostedFloatingFullscreenSlot >= 0 && hostedFloatingFullscreenSlot != slot) {
            exitHostedFloatingFullscreen("another floating window requested landscape");
        }
        if (!controller.enterHostedLandscapeFullscreen()) {
            return;
        }
        hostedFloatingFullscreenSlot = slot;
        Log.i(TAG, "Hosted app requested landscape: display=" + displayId
                + ", slot=" + slot + ", orientation=" + requestedOrientation);
    }

    private void exitHostedFloatingFullscreen(String reason) {
        int slot = hostedFloatingFullscreenSlot;
        hostedFloatingFullscreenSlot = -1;
        if (slot >= FLOATING_SLOT) {
            int index = slot - FLOATING_SLOT;
            if (index >= 0 && index < floatingWindowControllers.length) {
                VirtualWindowController controller = floatingWindowControllers[index];
                if (controller != null) {
                    controller.exitHostedLandscapeFullscreen();
                }
            }
        }
        Log.i(TAG, "Exited hosted landscape rotation: slot=" + slot
                + ", reason=" + reason);
    }

    private void applyOneStepRotationPolicy(Configuration configuration) {
        boolean largeScreen = configuration != null
                && WindowLayoutModePolicy.isLargeScreen(
                        configuration.smallestScreenWidthDp);
        int requestedOrientation = largeScreen
                ? ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR
                : ActivityInfo.SCREEN_ORIENTATION_NOSENSOR;
        if (getRequestedOrientation() != requestedOrientation) {
            setRequestedOrientation(requestedOrientation);
        }
    }

    private boolean reconcileMainPaneCount(Configuration configuration) {
        boolean shouldUseDualMain = shouldUseDualMainLayout(configuration);
        if (shouldUseDualMain == dualMainLayout) {
            return false;
        }
        dualMainLayout = shouldUseDualMain;
        mainPanesSwapped = false;
        if (shouldUseDualMain) {
            firstMainSlot = activeMainSlot;
            secondMainSlot = chooseSecondMainSlot();
            sideSlotOrder.remove(Integer.valueOf(secondMainSlot));
        } else {
            int demotedMainSlot = activeMainSlot == firstMainSlot
                    ? secondMainSlot : firstMainSlot;
            firstMainSlot = activeMainSlot;
            secondMainSlot = -1;
            if (demotedMainSlot >= 0) {
                sideSlotOrder.remove(Integer.valueOf(demotedMainSlot));
                sideSlotOrder.add(0, demotedMainSlot);
            }
        }
        normalizeSideSlotOrder();
        for (int slot = 0; slot < windowViews.length; slot++) {
            if (windowViews[slot] != null) {
                windowViews[slot].setMainWindowMode(isMainPaneSlot(slot));
            }
        }
        scheduleSideInputProtectionSync();
        return true;
    }

    private int chooseSecondMainSlot() {
        int visibleSideCount = Math.min(sideWindowCount, sideSlotOrder.size());
        for (int index = 0; index < visibleSideCount; index++) {
            int slot = sideSlotOrder.get(index);
            if (hasWindowContent(slot)) {
                return slot;
            }
        }
        for (int slot : sideSlotOrder) {
            if (hasWindowContent(slot)) {
                return slot;
            }
        }
        return sideSlotOrder.isEmpty() ? -1 : sideSlotOrder.get(0);
    }

    private boolean hasWindowContent(int slot) {
        return slot >= 0 && slot < MAX_WINDOWS
                && (windowApps[slot] != null || isInternalSettingsSlot(slot)
                || isDesktopHomeSlot(slot) || isPendingMainAppStartSlot(slot)
                || isPendingInternalSettingsSlot(slot) || isPendingDesktopHomeSlot(slot));
    }

    private void normalizeSideSlotOrder() {
        LinkedHashSet<Integer> normalized = new LinkedHashSet<>();
        for (int slot : sideSlotOrder) {
            if (slot >= 0 && slot < MAX_WINDOWS && !isMainPaneSlot(slot)) {
                normalized.add(slot);
            }
        }
        for (int slot = 0; slot < MAX_WINDOWS; slot++) {
            if (!isMainPaneSlot(slot)) {
                normalized.add(slot);
            }
        }
        sideSlotOrder.clear();
        sideSlotOrder.addAll(normalized);
    }

    private void configureMainPaneImePolicies() {
        for (int slot = 0; slot < MAX_WINDOWS; slot++) {
            if (!isMainPaneSlot(slot) || windowApps[slot] == null
                    || !(embeddedHosts[slot] instanceof RootVirtualDisplayHost)) {
                continue;
            }
            ((RootVirtualDisplayHost) embeddedHosts[slot]).checkDisplayImeLocalPolicy(
                    "slot assigned to large-screen main pane", () -> { }, () -> { });
        }
    }

    private boolean activateMainPane(int slot, boolean requestHostedFocus) {
        if (activityDestroyed || !isMainPaneSlot(slot)) {
            return false;
        }
        if (slot == activeMainSlot) {
            if (requestHostedFocus) {
                scheduleHostedDisplayFocus("active main pane selected");
            }
            return true;
        }
        if (isWindowAnimationRunning() || mainSlotSwitchPendingSlot >= 0
                || mainContentReplacementPendingSlot >= 0) {
            return false;
        }
        setActiveMainPane(slot, requestHostedFocus);
        return true;
    }

    private void setActiveMainPane(int slot, boolean requestHostedFocus) {
        int oldMainSlot = activeMainSlot;
        EmbeddedAppHost oldHost = embeddedHosts[oldMainSlot];
        if (oldHost instanceof RootVirtualDisplayHost) {
            ((RootVirtualDisplayHost) oldHost).depriveHostedInputFocus();
        }
        activeMainSlot = slot;
        EmbeddedAppHost newHost = embeddedHosts[slot];
        if (newHost instanceof RootVirtualDisplayHost) {
            ((RootVirtualDisplayHost) newHost).restoreHostedInputFocus();
        }
        syncLaunchRoutingSource(oldMainSlot);
        syncLaunchRoutingSource(slot);
        if (workspace != null) {
            applyWindowZOrder();
        }
        updateTopNavigationControls();
        scheduleSideInputProtectionSync();
        LauncherApp activeApp = windowApps[slot];
        if (hasRoutedLaunchIntent(activeApp)) {
            syncEmbeddedSlot(slot);
        }
        if (requestHostedFocus) {
            scheduleHostedDisplayFocus("main pane selected");
        }
        refreshAllHostedSensorLandscapeRotations();
    }

    private void activateEdgeMainPaneForFullscreen() {
        int edgeMainSlot = getEdgeMainSlot();
        if (edgeMainSlot == activeMainSlot || !isMainPaneSlot(edgeMainSlot)) {
            return;
        }
        cancelWindowSurfaceAnimation();
        setActiveMainPane(edgeMainSlot, false);
    }

    private void syncLaunchRoutingSource(int slot) {
        if (slot >= 0 && slot < embeddedHosts.length
                && embeddedHosts[slot] instanceof RootVirtualDisplayHost) {
            ((RootVirtualDisplayHost) embeddedHosts[slot]).syncLaunchRoutingSource();
        }
    }

    private int getOtherMainSlot(int slot) {
        if (secondMainSlot < 0) {
            return -1;
        }
        if (slot == firstMainSlot) {
            return secondMainSlot;
        }
        if (slot == secondMainSlot) {
            return firstMainSlot;
        }
        return -1;
    }

    private int getMiddleMainSlot() {
        if (!dualMainLayout || secondMainSlot < 0) {
            return activeMainSlot;
        }
        return mainPanesSwapped ? firstMainSlot : secondMainSlot;
    }

    private int getEdgeMainSlot() {
        if (!dualMainLayout || secondMainSlot < 0 || workspace == null
                || workspace.getWidth() <= 0) {
            return activeMainSlot;
        }
        Rect[] rects = calculateWindowRects();
        Rect firstRect = rects[firstMainSlot];
        Rect secondRect = rects[secondMainSlot];
        return MainPaneFullscreenPolicy.selectEdgeMainSlot(
                workspace.getWidth(),
                firstMainSlot, firstRect.left, firstRect.right,
                secondMainSlot, secondRect.left, secondRect.right,
                activeMainSlot);
    }

    private boolean isMainPaneSlot(int slot) {
        return slot >= 0 && (slot == firstMainSlot || slot == secondMainSlot);
    }

    private boolean isMainDisplaySlot(int slot) {
        return slot == activeMainSlot;
    }

    private void syncEmbeddedSlot(int slot) {
        if (slot < 0 || slot >= MAX_WINDOWS || windowViews[slot] == null) {
            return;
        }
        LauncherApp app = windowApps[slot];
        int generation = ++embeddedSyncGenerations[slot];
        if (app == null || embeddedSlotClosing[slot]) {
            clearHostedAppRevealState(slot);
            windowViews[slot].setLiveAppVisible(false);
            return;
        }
        EmbeddedAppHost host = embeddedHosts[slot];
        RootVirtualDisplayHost rootHost = host instanceof RootVirtualDisplayHost
                ? (RootVirtualDisplayHost) host : null;
        boolean resolvedRootTask = rootHost != null && rootHost.hasResolvedHostedTask(app);
        boolean keepHostedSurfaceVisible = rootHost != null
                && rootHost.shouldKeepHostedSurfaceVisibleDuringValidation(app);
        if (rootHost != null && !resolvedRootTask && !keepHostedSurfaceVisible) {
            clearHostedAppRevealState(slot);
            windowViews[slot].setLiveAppVisible(false);
        } else {
            setHostedSurfaceAlpha(slot, 1f);
            windowViews[slot].setLiveAppVisible(true);
        }
        windowViews[slot].requestLayout();
        int startEpoch = embeddedStartEpoch;
        windowViews[slot].post(() -> startEmbeddedSlotWhenReady(slot, generation, startEpoch, app,
                EMBEDDED_START_MAX_RETRIES));
    }

    private void startEmbeddedSlotWhenReady(int slot, int generation, int startEpoch,
                                            LauncherApp expectedApp, int retriesLeft) {
        if (slot < 0 || slot >= MAX_WINDOWS || generation != embeddedSyncGenerations[slot]
                || embeddedSlotClosing[slot]) {
            return;
        }
        if (!shouldRunEmbeddedStart(startEpoch)) {
            return;
        }
        LauncherApp currentApp = windowApps[slot];
        if (currentApp == null || !currentApp.isSameInstance(expectedApp)) {
            return;
        }

        OneStepWindowView windowView = windowViews[slot];
        EmbeddedAppHost host = embeddedHosts[slot];
        if (windowView == null || host == null) {
            String reason = host == null ? "未创建嵌入宿主" : host.getUnavailableReason();
            Log.w(TAG, "Cannot embed " + currentApp.packageName + " in slot " + slot
                    + ": " + reason);
            showEmbeddingHintIfNeeded(reason);
            if (windowView != null) {
                windowView.setLiveAppVisible(false);
            }
            return;
        }

        View hostView = host.getView();
        boolean ready = windowView.getEmbeddedContentWidth() > 0
                && windowView.getEmbeddedContentHeight() > 0
                && hostView != null
                && hostView.getWidth() > 0
                && hostView.getHeight() > 0;
        boolean canStartBeforeLayout = host.canStartBeforeLayout();
        if (!ready && !canStartBeforeLayout && retriesLeft > 0) {
            windowView.postDelayed(() -> startEmbeddedSlotWhenReady(slot, generation,
                    startEpoch, expectedApp, retriesLeft - 1), EMBEDDED_START_RETRY_MS);
            return;
        }

        Rect frame = getWindowFrame(windowView);
        String hostSize = hostView == null ? "0x0"
                : hostView.getWidth() + "x" + hostView.getHeight();
        Log.i(TAG, "Start embedded slot " + slot
                + " main=" + isMainDisplaySlot(slot)
                + " app=" + currentApp.packageName
                + " frame=" + frame.width() + "x" + frame.height()
                + "@" + frame.left + "," + frame.top
                + " content=" + windowView.getEmbeddedContentWidth()
                + "x" + windowView.getEmbeddedContentHeight()
                + " host=" + hostSize
                + " type=" + host.getClass().getSimpleName());

        boolean live = (ready || canStartBeforeLayout) && host.start(currentApp);
        boolean revealPending = host instanceof RootVirtualDisplayHost
                && ((RootVirtualDisplayHost) host).isHostedSurfaceRevealPending(currentApp);
        windowView.setLiveAppVisible(live && !revealPending);
        if (!live) {
            String reason = ready ? host.getUnavailableReason() : "嵌入容器未完成布局";
            Log.w(TAG, "Cannot embed " + currentApp.packageName + " in slot " + slot
                    + ": " + reason);
            showEmbeddingHintIfNeeded(reason);
        }
    }

    private void clearHostedAppRevealState(int slot) {
        if (slot < 0 || slot >= MAX_WINDOWS) {
            return;
        }
        setHostedSurfaceAlpha(slot, 0f);
    }

    private void setHostedSurfaceAlpha(int slot, float alpha) {
        if (slot < 0 || slot >= MAX_WINDOWS) {
            return;
        }
        EmbeddedAppHost host = embeddedHosts[slot];
        if (host instanceof RootVirtualDisplayHost) {
            ((RootVirtualDisplayHost) host).setHostedSurfaceAlpha(alpha);
        }
    }

    private void logSystemPermissionState() {
        for (String permission : REQUIRED_EMBEDDING_PERMISSIONS) {
            int state = checkSelfPermission(permission);
            Log.i(TAG, permission + "="
                    + (state == PackageManager.PERMISSION_GRANTED ? "granted" : "denied"));
        }
        Log.i(TAG, "installMode=" + (isSystemAppInstall() ? "system" : "data"));
    }

    private boolean hasGrantedSystemEmbeddingPermission() {
        for (String permission : REQUIRED_EMBEDDING_PERMISSIONS) {
            if (checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED) {
                return true;
            }
        }
        return false;
    }

    private boolean isSystemAppInstall() {
        int flags = getApplicationInfo().flags;
        return (flags & ApplicationInfo.FLAG_SYSTEM) != 0
                || (flags & ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0;
    }

    private void showEmbeddingHintIfNeeded(String reason) {
        if (embeddingHintShown) {
            return;
        }
        embeddingHintShown = true;
        String detail = TextUtils.isEmpty(reason) ? "" : "：" + reason;
        OneStepToast.makeText(this, "当前环境未开放固定容器内活 App 嵌入" + detail, Toast.LENGTH_LONG).show();
    }

    private void showRootAuthorizationHintIfNeeded() {
        if (rootAuthorizationHintShown || activityDestroyed) {
            return;
        }
        rootAuthorizationHintShown = true;
        OneStepToast.makeText(this, "请授权root权限，如已授权请重启OneStep重试",
                Toast.LENGTH_LONG).show();
    }

    private void startRunningTaskMonitoring() {
        if (activityDestroyed || runningTaskMonitoringActive) {
            return;
        }
        runningTaskMonitoringActive = true;
        runningTaskRefreshPending = false;
        runningTaskMonitorGeneration++;
        mainHandler.removeCallbacks(runningTaskMonitorRunnable);
        mainHandler.post(runningTaskMonitorRunnable);
    }

    private void stopRunningTaskMonitoring() {
        runningTaskMonitoringActive = false;
        runningTaskQueryInFlight = false;
        runningTaskRefreshPending = false;
        runningTaskMonitorGeneration++;
        mainHandler.removeCallbacks(runningTaskMonitorRunnable);
    }

    private void requestRunningTaskStatusRefresh() {
        if (!runningTaskMonitoringActive || activityDestroyed) {
            return;
        }
        if (runningTaskQueryInFlight) {
            runningTaskRefreshPending = true;
            return;
        }
        mainHandler.removeCallbacks(runningTaskMonitorRunnable);
        mainHandler.postDelayed(
                runningTaskMonitorRunnable, RUNNING_TASK_EVENT_REFRESH_DELAY_MS);
    }

    private void queryRunningTaskStatusesAsync() {
        if (!runningTaskMonitoringActive || activityDestroyed || runningTaskQueryInFlight) {
            return;
        }
        final int generation = runningTaskMonitorGeneration;
        final List<LauncherApp> apps = new ArrayList<>(launcherApps);
        runningTaskQueryInFlight = true;
        try {
            runningTaskExecutor.execute(() -> {
                Set<String> snapshot = queryTaskBackedAppInstances(apps);
                mainHandler.post(() -> finishRunningTaskStatusQuery(generation, snapshot));
            });
        } catch (RuntimeException e) {
            runningTaskQueryInFlight = false;
            scheduleNextRunningTaskStatusQuery(RUNNING_TASK_MONITOR_RETRY_INTERVAL_MS);
        }
    }

    private void finishRunningTaskStatusQuery(int generation, Set<String> snapshot) {
        if (!runningTaskMonitoringActive || activityDestroyed
                || generation != runningTaskMonitorGeneration) {
            return;
        }
        runningTaskQueryInFlight = false;
        if (snapshot != null && !taskBackedAppInstances.equals(snapshot)) {
            taskBackedAppInstances.clear();
            taskBackedAppInstances.addAll(snapshot);
            updateShortcutAppStatuses();
        }
        boolean refreshAgain = runningTaskRefreshPending;
        runningTaskRefreshPending = false;
        scheduleNextRunningTaskStatusQuery(refreshAgain
                ? RUNNING_TASK_EVENT_REFRESH_DELAY_MS
                : snapshot == null
                ? RUNNING_TASK_MONITOR_RETRY_INTERVAL_MS
                : RUNNING_TASK_MONITOR_INTERVAL_MS);
    }

    private void scheduleNextRunningTaskStatusQuery(long delayMs) {
        if (!runningTaskMonitoringActive || activityDestroyed) {
            return;
        }
        mainHandler.removeCallbacks(runningTaskMonitorRunnable);
        mainHandler.postDelayed(runningTaskMonitorRunnable, delayMs);
    }

    @SuppressWarnings("deprecation")
    private Set<String> queryTaskBackedAppInstances(List<LauncherApp> apps) {
        ActivityManager activityManager = getSystemService(ActivityManager.class);
        if (activityManager == null) {
            return null;
        }
        List<RunningTaskAppResolver.TaskIdentity> tasks = new ArrayList<>();
        Set<Integer> recentTaskIds = new HashSet<>();
        boolean querySucceeded = false;
        RuntimeException lastFailure = null;
        try {
            List<ActivityManager.RecentTaskInfo> recentTasks = activityManager.getRecentTasks(
                    RUNNING_TASK_QUERY_LIMIT, ActivityManager.RECENT_WITH_EXCLUDED);
            if (recentTasks != null) {
                for (ActivityManager.RecentTaskInfo task : recentTasks) {
                    if (task != null) {
                        tasks.add(toTaskIdentity(task));
                        int taskId = readTaskId(task);
                        if (taskId > 0) {
                            recentTaskIds.add(taskId);
                        }
                    }
                }
            }
            querySucceeded = true;
        } catch (RuntimeException e) {
            lastFailure = e;
        }
        try {
            List<ActivityManager.RunningTaskInfo> runningTasks =
                    activityManager.getRunningTasks(RUNNING_TASK_QUERY_LIMIT);
            if (runningTasks != null) {
                for (ActivityManager.RunningTaskInfo task : runningTasks) {
                    if (task != null && !recentTaskIds.contains(readTaskId(task))) {
                        tasks.add(toTaskIdentity(task));
                    }
                }
            }
            querySucceeded = true;
        } catch (RuntimeException e) {
            lastFailure = e;
        }
        if (!querySucceeded) {
            if (!runningTaskQueryFailureLogged) {
                runningTaskQueryFailureLogged = true;
                Log.w(TAG, "Unable to query system tasks for app status", lastFailure);
            }
            return null;
        }
        runningTaskQueryFailureLogged = false;
        List<RunningTaskAppResolver.AppIdentity> appIdentities =
                new ArrayList<>(apps.size());
        for (LauncherApp app : apps) {
            appIdentities.add(new RunningTaskAppResolver.AppIdentity(
                    app.instanceKey(), app.componentKey(), app.packageName, app.userId()));
        }
        return RunningTaskAppResolver.resolve(appIdentities, tasks);
    }

    private RunningTaskAppResolver.TaskIdentity toTaskIdentity(
            ActivityManager.RecentTaskInfo task) {
        return new RunningTaskAppResolver.TaskIdentity(
                readTaskUserId(task),
                componentKey(task.baseIntent == null ? null : task.baseIntent.getComponent()),
                componentKey(task.origActivity),
                componentKey(task.baseActivity),
                componentKey(task.topActivity));
    }

    private RunningTaskAppResolver.TaskIdentity toTaskIdentity(
            ActivityManager.RunningTaskInfo task) {
        return new RunningTaskAppResolver.TaskIdentity(
                readTaskUserId(task),
                componentKey(task.baseIntent == null ? null : task.baseIntent.getComponent()),
                "",
                componentKey(task.baseActivity),
                componentKey(task.topActivity));
    }

    private int readTaskUserId(Object taskInfo) {
        try {
            return taskInfo.getClass().getField("userId").getInt(taskInfo);
        } catch (ReflectiveOperationException | RuntimeException e) {
            return android.os.Process.myUserHandle().hashCode();
        }
    }

    private int readTaskId(Object taskInfo) {
        for (String fieldName : new String[]{"taskId", "id"}) {
            try {
                int taskId = taskInfo.getClass().getField(fieldName).getInt(taskInfo);
                if (taskId > 0) {
                    return taskId;
                }
            } catch (ReflectiveOperationException | RuntimeException ignored) {
                // Android releases renamed this field; try the next compatible name.
            }
        }
        return -1;
    }

    private String componentKey(ComponentName componentName) {
        return componentName == null ? "" : componentName.flattenToString();
    }

    private void renderWindows() {
        for (int i = 0; i < MAX_WINDOWS; i++) {
            windowViews[i].bind(windowApps[i], i);
        }
        updateShortcutAppStatuses();
        requestRunningTaskStatusRefresh();
        scheduleSideInputProtectionSync();
        if (floatingBallController != null) {
            floatingBallController.refresh();
        }
    }

    private void updateShortcutAppStatuses() {
        updateTopAppStripOrder();
        for (AppShortcutView shortcutView : shortcutViews) {
            String instanceKey = shortcutView.getInstanceKeyValue();
            boolean taskPresent = taskBackedAppInstances.contains(instanceKey);
            boolean foreground = findSlot(instanceKey) >= 0;
            shortcutView.setActive(foreground);
            shortcutView.setAppStatus(foreground
                    ? AppShortcutView.AppStatus.FOREGROUND
                    : taskPresent
                    ? AppShortcutView.AppStatus.BACKGROUND
                    : AppShortcutView.AppStatus.NONE);
        }
    }

    private boolean shouldShieldSideInput(int slot) {
        return activityResumed && !activityDestroyed
                && slot >= 0 && slot < MAX_WINDOWS
                && !isMainPaneSlot(slot)
                && isWindowSlotEnabled(slot)
                && !embeddedSlotClosing[slot]
                && (windowApps[slot] != null
                || isInternalSettingsSlot(slot)
                || isDesktopHomeSlot(slot));
    }

    private void suspendWindowInputRouting() {
        mainHandler.removeCallbacks(syncSideInputProtectionRunnable);
        if (sideInputShieldController != null) {
            sideInputShieldController.hideAll();
        }
    }

    private void restoreWindowInputRoutingAfterLayout() {
        scheduleSideInputProtectionSync();
    }

    private void scheduleSideInputProtectionSync() {
        if (workspace == null || activityDestroyed) {
            return;
        }
        mainHandler.removeCallbacks(syncSideInputProtectionRunnable);
        workspace.postOnAnimation(syncSideInputProtectionRunnable);
    }

    private void syncSideInputProtection() {
        if (activityDestroyed || isWindowAnimationRunning()) {
            return;
        }
        if (sideInputShieldController != null) {
            sideInputShieldController.update();
            raiseFloatingBallAboveShields();
        }
    }

    private int findSlot(LauncherApp target) {
        if (target == null) {
            return -1;
        }
        int exact = findSlot(target.instanceKey());
        if (exact >= 0 || target.isShortcutEntry() || target.isUnlistedEntry()) {
            return exact;
        }
        for (int i = 0; i < MAX_WINDOWS; i++) {
            LauncherApp app = windowApps[i];
            if (app != null && !app.isShortcutEntry() && !app.isUnlistedEntry()
                    && app.userId() == target.userId()
                    && TextUtils.equals(app.packageName, target.packageName)) {
                return i;
            }
        }
        return -1;
    }

    private int findSlot(String instanceKey) {
        for (int i = 0; i < MAX_WINDOWS; i++) {
            LauncherApp app = windowApps[i];
            if (app != null && TextUtils.equals(app.instanceKey(), instanceKey)) {
                return i;
            }
        }
        return -1;
    }

    private int findSlotByComponent(ComponentName componentName) {
        if (componentName == null) {
            return -1;
        }
        for (int slot = 0; slot < MAX_WINDOWS; slot++) {
            LauncherApp app = windowApps[slot];
            if (app != null && componentName.equals(app.componentName)) {
                return slot;
            }
        }
        return -1;
    }

    private int findEmptySideSlot() {
        for (int slot : sideSlotOrder) {
            if (isWindowSlotEnabled(slot) && windowApps[slot] == null
                    && !isInternalSettingsSlot(slot)
                    && !isDesktopHomeSlot(slot)
                    && !isPendingInternalSettingsSlot(slot)
                    && !isPendingDesktopHomeSlot(slot)
                    && !embeddedSlotClosing[slot]) {
                return slot;
            }
        }
        return -1;
    }

    private int findEmptyInactiveMainSlot() {
        int otherMainSlot = getOtherMainSlot(activeMainSlot);
        if (otherMainSlot < 0 || embeddedSlotClosing[otherMainSlot]
                || hasWindowContent(otherMainSlot)) {
            return -1;
        }
        return otherMainSlot;
    }

    private FrameLayout.LayoutParams matchFrame() {
        return new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
    }

    private GradientDrawable makePanelBackground(int fillColor, int strokeColor, float radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(fillColor);
        drawable.setCornerRadius(radius);
        drawable.setStroke(dp(1), strokeColor);
        return drawable;
    }

    private GradientDrawable makeRoundedBackground(int fillColor, float radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(fillColor);
        drawable.setCornerRadius(radius);
        return drawable;
    }

    private GradientDrawable makeWindowPlaceholderBorder() {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(Color.TRANSPARENT);
        drawable.setCornerRadius(0f);
        drawable.setStroke(Math.max(1, dp(0.5f)), 0x40ffffff);
        return drawable;
    }

    private GradientDrawable makeWallpaperFallback() {
        return new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{
                0xff9bb68a,
                0xff78b089,
                0xff49a6a1
        });
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private int getTopMediaAreaHeight() {
        if (!shouldShowTopComponentArea()) {
            return 0;
        }
        if (!pipActive) {
            return dp(TOP_MEDIA_AREA_MIN_HEIGHT_DP);
        }
        int pipHeight = pipRestoreBounds.height() > 0
                ? pipRestoreBounds.height() : dp(TOP_MEDIA_PLAYER_HEIGHT_DP);
        return Math.max(dp(TOP_MEDIA_AREA_MIN_HEIGHT_DP),
                getPipDockTopInset() + pipHeight + dp(8));
    }

    private int getPipDockTopInset() {
        return (statusBarSpacingEnabled ? 0 : getStatusBarHeight()) + dp(16);
    }

    private int getStatusBarSpacingHeight() {
        return statusBarSpacingEnabled ? getStatusBarSafeInsetHeight() : 0;
    }

    private int getStatusBarSafeInsetHeight() {
        int safeInsetHeight = Math.max(dp(24), getStatusBarHeight());
        WindowInsets windowInsets = getWindow().getDecorView().getRootWindowInsets();
        if (windowInsets == null) {
            return safeInsetHeight;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            android.graphics.Insets topInsets = windowInsets.getInsetsIgnoringVisibility(
                    WindowInsets.Type.statusBars() | WindowInsets.Type.displayCutout());
            return Math.max(safeInsetHeight, topInsets.top);
        }
        safeInsetHeight = Math.max(safeInsetHeight, windowInsets.getStableInsetTop());
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
                && windowInsets.getDisplayCutout() != null) {
            safeInsetHeight = Math.max(safeInsetHeight,
                    windowInsets.getDisplayCutout().getSafeInsetTop());
        }
        return safeInsetHeight;
    }

    private int getTopNavHeight() {
        return dp(getTopNavHeightDp());
    }

    private int getTopNavHeightDp() {
        int verticalSpacingDp = Math.round(TOP_NAV_VERTICAL_SPACING_DEFAULT_DP
                * topNavVerticalMarginScalePct / 100f);
        return TOP_NAV_BUTTON_SIZE_DP + verticalSpacingDp;
    }

    private int getTopAppStripHeight() {
        return dp(getTopAppStripHeightDp());
    }

    private int getTopAppStripHeightDp() {
        return getTopBarHeightDp(topAppStripVerticalPaddingScalePct);
    }

    private int getTopBarHeightDp(int scalePct) {
        int scaledHeightDp = Math.round(TOP_BAR_HEIGHT_DEFAULT_DP * scalePct / 100f);
        int contentBlockDp = Math.max(TOP_NAV_CONTENT_HEIGHT_DP, getTopAppIconSizeDp() + 6);
        int minHeightDp = contentBlockDp + getTopBarVerticalPaddingDp(scalePct) * 2;
        return Math.max(minHeightDp, scaledHeightDp);
    }

    private int getTopAppIconSizeDp() {
        return Math.max(1, Math.round(TOP_APP_ICON_SIZE_DEFAULT_DP * topAppIconScalePct / 100f));
    }

    private int getTopAppStripSidePaddingDp() {
        return Math.max(8, Math.round(16 * topAppStripSpacingScalePct / 100f));
    }

    private int getTopAppStripVerticalPaddingDp() {
        return getTopBarVerticalPaddingDp(topAppStripVerticalPaddingScalePct);
    }

    private int getTopBarVerticalPaddingDp(int scalePct) {
        return Math.max(0, Math.round(4 * scalePct / 100f));
    }

    private int getTopAppStripCellWidthDp(int iconSizeDp) {
        int baseWidthDp = iconSizeDp + 28;
        return Math.max(iconSizeDp + 12,
                Math.round(baseWidthDp * topAppStripSpacingScalePct / 100f));
    }

    private int getTopMediaPlayerTopMargin() {
        int centeredTop = (getTopMediaAreaHeight() - dp(TOP_MEDIA_PLAYER_HEIGHT_DP)) / 2;
        return centeredTop;
    }

    private int getStatusBarHeight() {
        int resourceId = getResources().getIdentifier("status_bar_height", "dimen", "android");
        if (resourceId <= 0) {
            return dp(24);
        }
        return getResources().getDimensionPixelSize(resourceId);
    }

    private ShellCommandResult runMainPrivilegedCommand(String command, String description,
                                                       boolean logOutput) {
        long startedAt = System.currentTimeMillis();
        ShellCommandResult result = runMainRootCommand(command);
        logMainShellResult(result, description, startedAt, logOutput);
        return result;
    }

    private void loadZygiskHookSettings(
            SettingsPanelController.HookSettingsResultCallback callback) {
        hookSettingsExecutor.execute(() -> {
            ShellCommandResult result = runMainPrivilegedCommand(
                    ZygiskHookConfig.readCommand(), "read Zygisk hook settings", false);
            ZygiskHookConfig.State state = result.isSuccess()
                    ? ZygiskHookConfig.parse(result.output) : null;
            String error = result.isSuccess() ? "Hook 设置数据无效" : "无法读取 Hook 设置";
            mainHandler.post(() -> {
                if (!activityDestroyed) {
                    callback.onResult(state, state == null ? error : null);
                }
            });
        });
    }

    private void requestRootAuthorization(
            SettingsPanelController.RootAuthorizationResultCallback callback) {
        hookSettingsExecutor.execute(() -> {
            ShellCommandResult result = runMainPrivilegedCommand(
                    "id -u", "request ROOT authorization", false);
            boolean granted = result.isSuccess()
                    && outputContainsLine(result.output, "0");
            SettingsPanelController.RootAuthorizationResult authorizationResult = granted
                    ? SettingsPanelController.RootAuthorizationResult.GRANTED
                    : findKernelSuManagerLaunchIntent() != null
                    ? SettingsPanelController.RootAuthorizationResult.KERNEL_SU_ACTION_REQUIRED
                    : SettingsPanelController.RootAuthorizationResult.FAILED;
            mainHandler.post(() -> {
                if (!activityDestroyed) {
                    callback.onResult(authorizationResult);
                }
            });
        });
    }

    private static boolean outputContainsLine(String output, String expected) {
        if (output == null) {
            return false;
        }
        for (String line : output.split("\\n")) {
            if (expected.equals(line.trim())) {
                return true;
            }
        }
        return false;
    }

    private void saveZygiskHookSettings(
            boolean secureWindowEnabled,
            boolean statusBarOverlayEnabled,
            boolean primaryHomeEnhancementEnabled,
            boolean imageDragSharingEnabled,
            SettingsPanelController.HookSettingsResultCallback callback) {
        hookSettingsExecutor.execute(() -> {
            ShellCommandResult result = runMainPrivilegedCommand(
                    ZygiskHookConfig.writeCommand(
                            secureWindowEnabled, statusBarOverlayEnabled,
                            primaryHomeEnhancementEnabled,
                            imageDragSharingEnabled),
                    "save Zygisk hook settings", false);
            ZygiskHookConfig.State state = result.isSuccess()
                    ? ZygiskHookConfig.parse(result.output) : null;
            String error = result.isSuccess() ? "Hook 设置数据无效" : "无法保存 Hook 设置";
            mainHandler.post(() -> {
                if (!activityDestroyed) {
                    callback.onResult(state, state == null ? error : null);
                }
            });
        });
    }

    private void rebootDeviceForHookSettings() {
        hookSettingsExecutor.execute(() -> runMainPrivilegedCommand(
                "svc power reboot || reboot", "reboot for Zygisk hook settings", false));
    }

    private ShellCommandResult runMainRootCommand(String command) {
        return persistentRootShell.run(command, MEDIA_ROOT_COMMAND_TIMEOUT_SECONDS);
    }

    private Intent findKernelSuManagerLaunchIntent() {
        PackageManager packageManager = getPackageManager();
        for (String packageName : KERNEL_SU_MANAGER_PACKAGES) {
            Intent launchIntent = packageManager.getLaunchIntentForPackage(packageName);
            if (launchIntent != null) {
                return launchIntent;
            }
        }
        return null;
    }

    private boolean openKernelSuManager() {
        Intent launchIntent = findKernelSuManagerLaunchIntent();
        if (launchIntent == null) {
            return false;
        }
        // The existing su process may still reflect the pre-authorization state. The pending
        // return path will close it on the ROOT worker before creating a fresh shell.
        kernelSuAuthorizationReturnPending = true;
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(launchIntent);
            return true;
        } catch (ActivityNotFoundException | SecurityException e) {
            kernelSuAuthorizationReturnPending = false;
            Log.w(TAG, "Unable to open KernelSU manager", e);
            return false;
        }
    }

    private void logMainShellResult(ShellCommandResult result, String description, long startedAt,
                                    boolean logOutput) {
        long elapsedMs = System.currentTimeMillis() - startedAt;
        String output = TextUtils.isEmpty(result.output) ? ""
                : logOutput ? " " + result.output : " <" + result.output.length() + " chars>";
        if (result.exitCode == 0) {
            Log.i(TAG, "Media root command ok(" + elapsedMs + "ms): " + description + output);
        } else {
            Log.w(TAG, "Media root command failed(" + result.exitCode + ", "
                    + elapsedMs + "ms): " + description + output);
        }
    }

    private String mainShellQuote(String value) {
        return "'" + value.replace("'", "'\"'\"'") + "'";
    }

    private static void setDpTextSize(TextView view, float value) {
        view.setTextSize(TypedValue.COMPLEX_UNIT_DIP, value);
    }

    private static final class RoutedAppLaunch {
        final int sourceSlot;
        final String sourcePackage;
        final LauncherApp targetApp;
        final Intent intent;
        final File sharedImageFile;

        RoutedAppLaunch(int sourceSlot, String sourcePackage,
                        LauncherApp targetApp, Intent intent, File sharedImageFile) {
            this.sourceSlot = sourceSlot;
            this.sourcePackage = sourcePackage;
            this.targetApp = targetApp;
            this.intent = intent;
            this.sharedImageFile = sharedImageFile;
        }
    }

    private static final class PendingImageSharePromotion {
        final int targetSlot;
        final String packageName;
        final String instanceKey;
        final int displayId;
        final ComponentName shareComponent;

        PendingImageSharePromotion(
                int targetSlot, String packageName, String instanceKey,
                int displayId, ComponentName shareComponent) {
            this.targetSlot = targetSlot;
            this.packageName = packageName;
            this.instanceKey = instanceKey;
            this.displayId = displayId;
            this.shareComponent = shareComponent;
        }
    }

    private static final class ImageDragShareEntry {
        final ImageDragShareTarget target;
        final LauncherApp app;

        ImageDragShareEntry(ImageDragShareTarget target, LauncherApp app) {
            this.target = target;
            this.app = app;
        }
    }

    // -------------------------------------------------------------- floating ball

    /**
     * The floating ball stays above apps that cover OneStep's display, which needs the
     * SYSTEM_ALERT_WINDOW app-op. Privileged installs get it automatically; for any other
     * install fall back to the root shell so the overlay window is actually permitted.
     */
    private void ensureFloatingBallOverlayAppOp() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O
                || Settings.canDrawOverlays(this)
                || ShizukuServiceUtil.getShizukuCommonService() == null) {
            return;
        }
        try {
            ShellCommandResult result = persistentRootShell.run(
                    "appops set " + getPackageName() + " SYSTEM_ALERT_WINDOW allow");
            Log.i(TAG, "Grant floating ball overlay app-op: exit=" + result.exitCode
                    + (TextUtils.isEmpty(result.output) ? "" : ", output=" + result.output));
        } catch (RuntimeException e) {
            Log.w(TAG, "Unable to grant floating ball overlay app-op", e);
        }
    }

    // ============================================================== 高效布局

    /** Shortcut / floating-ball entry: captures a backdrop, then opens the layout home. */
    private void toggleEfficientLayoutHome() {
        if (activityDestroyed) {
            return;
        }
        if (efficientLayoutController != null && efficientLayoutController.isShowing()) {
            efficientLayoutController.dismissPage();
            return;
        }
        captureEfficientLayoutBackdrop(bitmap -> {
            if (activityDestroyed) {
                return;
            }
            hideLayoutOverlaysForHostedPage();
            efficientLayoutController().showHome(bitmap);
            focusLayoutPage();
        });
    }

    /** Shortcut: opens a fresh editor without going through the list first. */
    private void openEfficientLayoutEditor() {
        if (activityDestroyed) {
            return;
        }
        captureEfficientLayoutBackdrop(bitmap -> {
            if (activityDestroyed) {
                return;
            }
            hideLayoutOverlaysForHostedPage();
            efficientLayoutController().openEditor(null, bitmap);
            focusLayoutPage();
        });
    }

    /**
     * Snapshots the OneStep window for the layout canvas backdrop. Copying this window
     * also works while another display is focused and leaves no temporary screenshot
     * files behind.
     */
    private void captureEfficientLayoutBackdrop(java.util.function.Consumer<Bitmap> consumer) {
        if (floatingBallController != null) {
            floatingBallController.hideForScreenshot();
        }
        final View decor = getWindow().getDecorView();
        decor.postOnAnimation(() -> decor.postOnAnimation(() -> {
            if (activityDestroyed) {
                return;
            }
            int width = decor.getWidth();
            int height = decor.getHeight();
            if (width <= 0 || height <= 0 || Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
                finishEfficientLayoutBackdrop(null, consumer);
                return;
            }
            final Bitmap bitmap;
            try {
                bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
            } catch (RuntimeException | OutOfMemoryError e) {
                finishEfficientLayoutBackdrop(null, consumer);
                return;
            }
            try {
                PixelCopy.request(getWindow(), bitmap, result -> {
                    Bitmap captured = result == PixelCopy.SUCCESS ? bitmap : null;
                    if (captured == null && !bitmap.isRecycled()) {
                        bitmap.recycle();
                    }
                    finishEfficientLayoutBackdrop(captured, consumer);
                }, mainHandler);
            } catch (RuntimeException e) {
                Log.w(TAG, "Efficient layout backdrop copy failed", e);
                if (!bitmap.isRecycled()) {
                    bitmap.recycle();
                }
                finishEfficientLayoutBackdrop(null, consumer);
            }
        }));
    }

    private void finishEfficientLayoutBackdrop(Bitmap captured,
                                               java.util.function.Consumer<Bitmap> consumer) {
        if (!activityDestroyed && floatingBallController != null) {
            floatingBallController.restoreAfterScreenshot();
        }
        if (!activityDestroyed) {
            consumer.accept(captured);
        } else if (captured != null) {
            captured.recycle();
        }
    }

    private EfficientLayoutController efficientLayoutController() {
        if (efficientLayoutController == null) {
            installEfficientLayoutContentFactory();
            efficientLayoutController = new EfficientLayoutController(
                    new EfficientLayoutController.Host() {
                        @Override
                        public Context context() {
                            return MainActivity.this;
                        }

                        @Override
                        public WindowManager windowManager() {
                            return getWindowManager();
                        }

                        @Override
                        public IBinder windowToken() {
                            View decor = getWindow().getDecorView();
                            return decor == null ? null : decor.getWindowToken();
                        }

                        @Override
                        public int displayWidth() {
                            return getResources().getDisplayMetrics().widthPixels;
                        }

                        @Override
                        public int displayHeight() {
                            return getResources().getDisplayMetrics().heightPixels;
                        }

                        @Override
                        public int displayLeft() {
                            return 0;
                        }

                        @Override
                        public int displayTop() {
                            return 0;
                        }

                        @Override
                        public String displayKey() {
                            return virtualWindowDisplayKey();
                        }

                        @Override
                        public int dp(float value) {
                            return MainActivity.this.dp(value);
                        }

                        @Override
                        public OneStepSettingsStore settingsStore() {
                            if (settingsStore == null) {
                                settingsStore = new OneStepSettingsStore(MainActivity.this);
                            }
                            return settingsStore;
                        }

                        @Override
                        public LauncherAppRepository launcherAppRepository() {
                            return launcherAppRepository;
                        }

                        @Override
                        public List<String> runningPackages() {
                            return new ArrayList<>(taskBackedAppInstances);
                        }

                        @Override
                        public List<LauncherApp> pickerApps() {
                            loadShortcutEntryAppsBlocking();
                            List<LauncherApp> candidates = new ArrayList<>(
                                    launcherApps.size() + unlistedEntryApps.size()
                                            + shortcutEntryApps.size());
                            candidates.addAll(launcherApps);
                            candidates.addAll(shortcutEntryApps);
                            candidates.addAll(unlistedEntryApps);
                            candidates.sort((first, second) ->
                                    String.CASE_INSENSITIVE_ORDER.compare(
                                            first.label == null ? "" : first.label,
                                            second.label == null ? "" : second.label));
                            return candidates;
                        }

                        @Override
                        public LauncherApp resolveApp(EfficientLayout.AppWindow window) {
                            return findLauncherAppForLayoutWindow(window);
                        }

                        @Override
                        public void onLayoutSaved(EfficientLayout layout) {
                            OneStepToast.makeText(MainActivity.this,
                                    "布局已保存：" + layout.displayNote(),
                                    Toast.LENGTH_SHORT).show();
                        }

                        @Override
                        public void onOpenLayout(String layoutId) {
                            openEfficientLayoutInSlot(layoutId);
                        }

                        @Override
                        public void onOpenSlotLayout(String layoutId) {
                            openSlotLayoutInWorkspace(layoutId);
                        }

                        @Override
                        public void onSlotLayoutSaved(SlotLayout layout) {
                            OneStepToast.makeText(MainActivity.this,
                                    "slot布局已保存：" + layout.displayNote(),
                                    Toast.LENGTH_SHORT).show();
                        }

                        @Override
                        public String describeSlotOccupants() {
                            return describeSlotOccupantConflicts();
                        }

                        @Override
                        public void onPageDismissed() {
                            restoreFloatingBallAfterLayoutPage();
                            showLayoutOverlaysAfterHostedPage();
                            scheduleLayoutLayerRestack();
                        }

                        @Override
                        public void onEditorAppFocused(String instanceKey) {
                        }

                        @Override
                        public void onLayoutLayersChanged() {
                            scheduleLayoutLayerRestack();
                        }

                        @Override
                        public void onEditorWindowRaised() {
                            scheduleRaiseBallAboveLayoutLayers();
                        }

                        @Override
                        public void showToast(String message) {
                            OneStepToast.makeText(MainActivity.this, message,
                                    Toast.LENGTH_SHORT).show();
                        }

                        @Override
                        public void showAppPicker(String title, List<LauncherApp> candidates,
                                                  int maxCount,
                                                  EfficientLayoutController.AppPickerCallback callback) {
                            if (floatingBallController != null) {
                                floatingBallController.setSuppressed(true);
                            }
                            final List<LauncherApp> pickerCandidates = new ArrayList<>(candidates);
                            final List<LauncherApp> picked = new ArrayList<>();
                            AppSearchPickerDialog.show(MainActivity.this,
                                    TextUtils.isEmpty(title) ? "添加应用到布局（可多选）" : title,
                                    pickerCandidates,
                                    Collections.emptyList(), Math.max(1, maxCount),
                                    keys -> {
                                        picked.clear();
                                        if (keys == null) {
                                            return;
                                        }
                                        for (String key : keys) {
                                            for (LauncherApp app : pickerCandidates) {
                                                if (app.instanceKey().equals(key)) {
                                                    picked.add(app);
                                                    break;
                                                }
                                            }
                                        }
                                    },
                                    refreshCallback -> refreshAppPickerCatalogsAsync(fresh -> {
                                        pickerCandidates.clear();
                                        pickerCandidates.addAll(fresh);
                                        refreshCallback.onRefreshed(fresh);
                                    }),
                                    () -> {
                                        // Resume only after the dialog is really gone:
                                        // the layout page is an overlay above it.
                                        if (!activityDestroyed && floatingBallController != null) {
                                            floatingBallController.setSuppressed(false);
                                        }
                                        callback.onPicked(new ArrayList<>(picked));
                                    });
                        }

                        @Override
                        public void showSlotSourceDialog(boolean hasLayouts,
                                                         EfficientLayoutController.SlotSourceCallback callback) {
                            final String[] items = hasLayouts
                                    ? new String[]{"选择应用", "选择高效布局"}
                                    : new String[]{"选择应用"};
                            final int[] choice = {-1};
                            android.app.AlertDialog dialog = new android.app.AlertDialog.Builder(
                                    MainActivity.this)
                                    .setTitle("添加到此 slot")
                                    .setItems(items, (d, which) -> {
                                        choice[0] = which;
                                        d.dismiss();
                                    })
                                    .setNegativeButton("取消", null)
                                    .create();
                            dialog.setOnDismissListener(d -> {
                                if (callback == null) {
                                    return;
                                }
                                if (choice[0] == 0) {
                                    callback.onApp();
                                } else if (choice[0] == 1 && hasLayouts) {
                                    callback.onLayout();
                                } else {
                                    callback.onCancel();
                                }
                            });
                            dialog.show();
                        }

                        @Override
                        public void showEfficientLayoutPicker(List<EfficientLayout> layouts,
                                                              EfficientLayoutController.LayoutPickCallback callback) {
                            final List<EfficientLayout> available = layouts == null
                                    ? new ArrayList<EfficientLayout>() : new ArrayList<>(layouts);
                            final EfficientLayout[] chosen = {null};
                            final String[] labels = new String[available.size()];
                            for (int index = 0; index < available.size(); index++) {
                                labels[index] = available.get(index) == null
                                        ? "未命名布局" : available.get(index).displayNote();
                            }
                            android.app.AlertDialog dialog = new android.app.AlertDialog.Builder(
                                    MainActivity.this)
                                    .setTitle("选择高效布局")
                                    .setItems(labels, (d, which) -> {
                                        if (which >= 0 && which < available.size()) {
                                            chosen[0] = available.get(which);
                                        }
                                        d.dismiss();
                                    })
                                    .setNegativeButton("取消", null)
                                    .create();
                            dialog.setOnDismissListener(d -> {
                                if (callback != null) {
                                    callback.onPicked(chosen[0]);
                                }
                            });
                            dialog.show();
                        }

                        @Override
                        public void showSlotLayoutOpenConfirm(String message, Runnable onConfirm,
                                                              Runnable onCancel) {
                            final boolean[] confirmed = {false};
                            android.app.AlertDialog dialog = new android.app.AlertDialog.Builder(
                                    MainActivity.this)
                                    .setTitle("打开 slot 布局")
                                    .setMessage((message == null ? "" : message)
                                            + "\n\n是否关闭这些应用并继续打开？")
                                    .setPositiveButton("继续打开",
                                            (d, which) -> confirmed[0] = true)
                                    .setNegativeButton("取消", null)
                                    .create();
                            dialog.setOnDismissListener(d -> {
                                if (confirmed[0]) {
                                    if (onConfirm != null) {
                                        onConfirm.run();
                                    }
                                } else if (onCancel != null) {
                                    onCancel.run();
                                }
                            });
                            dialog.show();
                        }

                        @Override
                        public void showNoteDialog(String currentNote,
                                                   EfficientLayoutController.NoteCallback callback) {
                            android.widget.EditText input = new OneStepEditText(
                                    MainActivity.this);
                            input.setText(currentNote == null ? "" : currentNote);
                            input.setSingleLine(true);
                            input.setSelection(input.getText().length());
                            final String[] result = {currentNote};
                            android.app.AlertDialog dialog = new android.app.AlertDialog.Builder(
                                    MainActivity.this)
                                    .setTitle("布局备注")
                                    .setView(input)
                                    .setPositiveButton("确定", (d, which) ->
                                            result[0] = input.getText().toString())
                                    .setNegativeButton("取消", null)
                                    .create();
                            dialog.setOnDismissListener(d -> callback.onNote(result[0]));
                            dialog.show();
                        }

                        @Override
                        public void showNewLayoutResolutionDialog(int defaultWidth,
                                                                  int defaultHeight,
                                                                  EfficientLayoutController.ResolutionCallback callback) {
                            final android.widget.EditText widthInput =
                                    new OneStepEditText(MainActivity.this);
                            widthInput.setSingleLine(true);
                            widthInput.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
                            widthInput.setText(String.valueOf(Math.max(1, defaultWidth)));
                            widthInput.setSelectAllOnFocus(true);
                            final android.widget.EditText heightInput =
                                    new OneStepEditText(MainActivity.this);
                            heightInput.setSingleLine(true);
                            heightInput.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
                            heightInput.setText(String.valueOf(Math.max(1, defaultHeight)));
                            heightInput.setSelectAllOnFocus(true);

                            LinearLayout content = new LinearLayout(MainActivity.this);
                            content.setOrientation(LinearLayout.VERTICAL);
                            content.setPadding(dp(24), dp(8), dp(24), 0);
                            android.widget.TextView widthLabel =
                                    new android.widget.TextView(MainActivity.this);
                            widthLabel.setText("宽度（像素）");
                            content.addView(widthLabel);
                            content.addView(widthInput);
                            android.widget.TextView heightLabel =
                                    new android.widget.TextView(MainActivity.this);
                            heightLabel.setText("高度（像素）");
                            content.addView(heightLabel);
                            content.addView(heightInput);
                            android.widget.Button displaySizeButton =
                                    new android.widget.Button(MainActivity.this);
                            displaySizeButton.setAllCaps(false);
                            displaySizeButton.setText("获取当前显示宽高");
                            displaySizeButton.setOnClickListener(v -> {
                                android.util.DisplayMetrics metrics =
                                        getResources().getDisplayMetrics();
                                widthInput.setText(String.valueOf(metrics.widthPixels));
                                heightInput.setText(String.valueOf(metrics.heightPixels));
                            });
                            content.addView(displaySizeButton);

                            final int[] result = {0, 0};
                            final android.app.AlertDialog dialog =
                                    new android.app.AlertDialog.Builder(MainActivity.this)
                                            .setTitle("新建布局分辨率")
                                            .setMessage("输入布局设计分辨率，布局内小窗按此分辨率运行，放入 slot 时仅等比缩放显示")
                                            .setView(content)
                                            .setPositiveButton("确定", null)
                                            .setNegativeButton("取消", null)
                                            .create();
                            dialog.setOnShowListener(ignored -> {
                                dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE)
                                        .setOnClickListener(view -> {
                                            int width = parseLayoutResolutionInput(
                                                    widthInput.getText().toString());
                                            int height = parseLayoutResolutionInput(
                                                    heightInput.getText().toString());
                                            if (width < 160 || width > 7680
                                                    || height < 160 || height > 7680) {
                                                OneStepToast.makeText(MainActivity.this,
                                                        "请输入 160–7680 之间的宽度和高度",
                                                        Toast.LENGTH_SHORT).show();
                                                return;
                                            }
                                            result[0] = width;
                                            result[1] = height;
                                            dialog.dismiss();
                                        });
                            });
                            dialog.setOnDismissListener(ignored ->
                                    callback.onResolution(result[0], result[1]));
                            dialog.show();
                        }

                        private int parseLayoutResolutionInput(String text) {
                            if (TextUtils.isEmpty(text)) {
                                return -1;
                            }
                            try {
                                return Integer.parseInt(text.trim());
                            } catch (NumberFormatException e) {
                                return -1;
                            }
                        }

                        @Override
                        public void showDeleteLayoutConfirm(String layoutNote,
                                                            Runnable onConfirm,
                                                            Runnable onCancel) {
                            final boolean[] confirmed = {false};
                            android.app.AlertDialog dialog = new android.app.AlertDialog.Builder(
                                    MainActivity.this)
                                    .setTitle("删除布局")
                                    .setMessage("确定删除「"
                                            + (layoutNote == null ? "" : layoutNote)
                                            + "」吗？删除后无法恢复。")
                                    .setPositiveButton("删除", (d, which) ->
                                            confirmed[0] = true)
                                    .setNegativeButton("取消", null)
                                    .create();
                            dialog.setOnDismissListener(d -> {
                                if (confirmed[0]) {
                                    if (onConfirm != null) {
                                        onConfirm.run();
                                    }
                                } else if (onCancel != null) {
                                    onCancel.run();
                                }
                            });
                            dialog.show();
                            android.widget.Button positive = dialog.getButton(
                                    android.app.AlertDialog.BUTTON_POSITIVE);
                            if (positive != null) {
                                positive.setTextColor(0xffe5484d);
                            }
                        }

                        @Override
                        public void forceStopPackages(java.util.Collection<String> packages,
                                                      Runnable onFinished) {
                            forceStopLayoutPackages(packages, onFinished);
                        }
                    });
        }
        return efficientLayoutController;
    }

    private void installEfficientLayoutContentFactory() {
        EfficientLayoutController.setLayoutContentFactory((context, app) -> {
            final int pseudoSlot = allocateLayoutAppSlot();
            if (pseudoSlot < 0) {
                return null;
            }
            bindLayoutAppSlot(pseudoSlot, app);
            RootVirtualDisplayHost host = new RootVirtualDisplayHost(
                    MainActivity.this, context, pseudoSlot, rootVirtualDisplayCallbacks,
                    false, true, true, true);
            return new VirtualDisplayContent(host,
                    () -> releaseLayoutAppSlot(pseudoSlot));
        });
    }

    private void forceStopLayoutPackages(java.util.Collection<String> packages,
                                         Runnable onFinished) {
        final List<String> targets = new ArrayList<>();
        if (packages != null) {
            for (String packageName : packages) {
                if (!TextUtils.isEmpty(packageName)
                        && !TextUtils.equals(packageName, getPackageName())
                        && !targets.contains(packageName)) {
                    targets.add(packageName);
                }
            }
        }
        if (targets.isEmpty()) {
            if (onFinished != null) {
                mainHandler.post(onFinished);
            }
            return;
        }
        mediaRootExecutor.execute(() -> {
            for (String packageName : targets) {
                try {
                    runMainPrivilegedCommand(
                            "am force-stop " + mainShellQuote(packageName),
                            "force-stop layout app " + packageName, false);
                } catch (RuntimeException e) {
                    Log.w(TAG, "Force-stop layout app failed: " + packageName, e);
                }
            }
            if (onFinished != null) {
                mainHandler.post(onFinished);
            }
        });
    }

    private boolean layoutRestackPosted;
    private boolean layoutRestackRunning;
    private boolean layoutBallRaisePosted;

    /**
     * Keeps the generated layout layers (page + layout-slot chrome/dock) above ordinary
     * floating windows and the floating ball above those layers. Every same-uid overlay
     * is ordered by insertion, so pages/windows are raised first and the ball last.
     */
    private void focusLayoutPage() {
        if (efficientLayoutController == null || !efficientLayoutController.isShowing()) {
            return;
        }
        suspendWindowInputRouting();
        if (floatingBallController != null) {
            floatingBallController.collapse();
        }
        mainHandler.postDelayed(() -> {
            if (activityDestroyed) {
                return;
            }
            if (efficientLayoutController != null && efficientLayoutController.isShowing()) {
                restackLayoutLayersBelowBall(true);
            }
        }, 60L);
    }

    private void scheduleLayoutLayerRestack() {
        if (activityDestroyed || layoutRestackPosted) {
            return;
        }
        layoutRestackPosted = true;
        mainHandler.post(() -> {
            layoutRestackPosted = false;
            if (!activityDestroyed) {
                restackLayoutLayersBelowBall(true);
            }
        });
    }

    private void scheduleRaiseBallAboveLayoutLayers() {
        if (activityDestroyed || layoutRestackRunning || layoutBallRaisePosted) {
            return;
        }
        layoutBallRaisePosted = true;
        mainHandler.post(() -> {
            layoutBallRaisePosted = false;
            if (!activityDestroyed && floatingBallController != null) {
                floatingBallController.raise(true);
            }
        });
    }

    private void restackLayoutLayersBelowBall(boolean forceBallRaise) {
        if (activityDestroyed) {
            return;
        }
        boolean previousRunning = layoutRestackRunning;
        layoutRestackRunning = true;
        try {
            if (efficientLayoutController != null && efficientLayoutController.isShowing()) {
                efficientLayoutController.raise();
            }
            for (LayoutSlotSession session : layoutSessions.values()) {
                if (session != null && session.host != null) {
                    session.host.raiseOverlays();
                }
            }
            if (floatingBallController != null) {
                floatingBallController.raise(forceBallRaise);
            }
        } finally {
            layoutRestackRunning = previousRunning;
        }
    }

    private void restoreFloatingBallAfterLayoutPage() {
        if (floatingBallController != null && !activityDestroyed) {
            floatingBallController.setSuppressed(false);
        }
        scheduleSideInputProtectionSync();
    }

    /**
     * Opens a saved layout inside one slot region using the layout's own design
     * resolution; the slot only scales the rendered canvas for display.
     */
    private void openEfficientLayoutInSlot(String layoutId) {
        if (activityDestroyed || TextUtils.isEmpty(layoutId)) {
            return;
        }
        EfficientLayout layout = efficientLayoutStore == null ? null
                : efficientLayoutStore.loadLayout(layoutId);
        if (layout == null || layout.isEmpty()) {
            OneStepToast.makeText(this, "布局为空或不存在", Toast.LENGTH_SHORT).show();
            return;
        }
        String conflicts = describeLayoutOpenConflicts(layout);
        if (!TextUtils.isEmpty(conflicts)) {
            OneStepToast.makeText(this, "无法打开布局：" + conflicts,
                    Toast.LENGTH_LONG).show();
            return;
        }
        // Keep the layout's design resolution even when the slot display has another
        // resolution; the slot view scales the canvas uniformly for display only.
        final int targetWidth = Math.max(1, layout.resolutionWidth);
        final int targetHeight = Math.max(1, layout.resolutionHeight);
        List<EfficientLayoutGeometry.Rect> targetRects =
                EfficientLayoutGeometry.savedWindowRects(layout);

        int slot = chooseLayoutSlot();
        if (slot < 0) {
            OneStepToast.makeText(this, "没有可用的 slot 打开布局", Toast.LENGTH_SHORT).show();
            return;
        }
        // Give the layout a short window in which user app launches still open as
        // floating windows even when 小窗启动 is off.
        floatingWindowsAllowedUntilUptime = SystemClock.uptimeMillis() + 1500L;
        if (efficientLayoutController != null) {
            efficientLayoutController.dismissPage();
        }
        restoreFloatingBallAfterLayoutPage();
        openLayoutInSlot(slot, layout, targetRects, targetWidth, targetHeight);
    }

    // ------------------------------------------------------------ slot布局

    /**
     * Lists apps that currently occupy a slot (built-in desktop excluded) so opening a
     * slot layout can prompt before replacing them. Returns an empty string when free.
     */
    private String describeSlotOccupantConflicts() {
        List<String> labels = new ArrayList<>();
        for (int slot = 0; slot < MAX_WINDOWS; slot++) {
            if (embeddedSlotClosing[slot]) {
                continue;
            }
            if (isLayoutSlot(slot)) {
                LayoutSlotSession session = layoutSessions.get(slot);
                String label = session != null && session.layout != null
                        ? "高效布局「" + session.layout.displayNote() + "」"
                        : "高效布局";
                if (!labels.contains(label)) {
                    labels.add(label);
                }
                continue;
            }
            LauncherApp app = windowApps[slot];
            if (app == null) {
                continue;
            }
            if (app.isHomeEntry() || isSelectedBuiltInDesktop(app)) {
                continue;
            }
            String label = TextUtils.isEmpty(app.label) ? app.packageName : app.label;
            if (!labels.contains(label)) {
                labels.add(label);
            }
        }
        if (labels.isEmpty()) {
            return "";
        }
        return "当前 slot 中已有打开的应用：" + TextUtils.join("、", labels) + "。";
    }

    /**
     * Opens a saved slot layout in the workspace: each configured slot gets its app or
     * 高效布局, the main slot defaults to the built-in desktop when empty, and the
     * layout's floating windows open with their slot-layout-scoped configurations.
     */
    private void openSlotLayoutInWorkspace(String layoutId) {
        if (activityDestroyed || TextUtils.isEmpty(layoutId)) {
            return;
        }
        SlotLayout layout = slotLayoutStore == null ? null
                : slotLayoutStore.loadLayout(layoutId);
        if (layout == null) {
            OneStepToast.makeText(this, "slot布局不存在", Toast.LENGTH_SHORT).show();
            return;
        }
        if (isWindowAnimationRunning() || mainSlotSwitchPendingSlot >= 0
                || mainContentReplacementPendingSlot >= 0 || pendingMainAppStartSlot >= 0
                || pendingInternalSettingsSlot >= 0 || pendingDesktopHomeSlot >= 0) {
            OneStepToast.makeText(this, "正在切换窗口，请稍后再试", Toast.LENGTH_SHORT).show();
            return;
        }
        if (efficientLayoutController != null) {
            efficientLayoutController.dismissPage();
        }
        restoreFloatingBallAfterLayoutPage();
        applySlotLayoutToWorkspace(layout);
    }

    private void applySlotLayoutToWorkspace(final SlotLayout layout) {
        normalizeSideSlotOrder();
        final int mainSlot = activeMainSlot >= 0 && activeMainSlot < MAX_WINDOWS
                ? activeMainSlot : 0;
        final List<Integer> sideTargets = new ArrayList<>();
        for (int slot : sideSlotOrder) {
            if (!isMainPaneSlot(slot) && slot != mainSlot) {
                sideTargets.add(slot);
            }
        }
        final Map<Integer, SlotLayout.SlotContent> plan = new LinkedHashMap<>();
        for (int index = 0; index < layout.sideSlotCount(); index++) {
            SlotLayout.SlotContent content = layout.contentAt(index);
            if (content == null || !content.isValid()) {
                continue;
            }
            if (index < sideTargets.size()) {
                plan.put(sideTargets.get(index), content.copy());
            } else {
                Log.w(TAG, "Slot layout side slot " + index + " has no workspace slot");
            }
        }
        if (layout.mainSlot != null && layout.mainSlot.isValid()) {
            plan.put(mainSlot, layout.mainSlot.copy());
        }
        clearSlotsForSlotLayout(0, () -> mainHandler.post(
                () -> applySlotLayoutPlan(layout, mainSlot, plan)));
    }

    /**
     * Clears every workspace slot without animations or main-pane promotion so the
     * slot layout's own mapping stays deterministic.
     */
    private void clearSlotsForSlotLayout(final int slot, final Runnable onFinished) {
        if (activityDestroyed) {
            return;
        }
        if (slot >= MAX_WINDOWS) {
            renderWindows();
            applyWindowLayout(false);
            onFinished.run();
            return;
        }
        if (isLayoutSlot(slot)) {
            final LayoutSlotSession session = layoutSessions.remove(slot);
            if (session == null) {
                mainHandler.post(() -> clearSlotsForSlotLayout(slot + 1, onFinished));
                return;
            }
            if (embeddedHosts[slot] == session.host) {
                embeddedHosts[slot] = null;
            }
            if (windowApps[slot] == session.syntheticApp) {
                windowApps[slot] = null;
            }
            clearHostedAppRevealState(slot);
            if (windowViews[slot] != null) {
                windowViews[slot].setLiveAppVisible(false);
                windowViews[slot].animate().cancel();
                windowViews[slot].setTranslationX(0f);
                windowViews[slot].setTranslationY(0f);
                windowViews[slot].setScaleX(1f);
                windowViews[slot].setScaleY(1f);
                windowViews[slot].setAlpha(1f);
            }
            Runnable release = () -> mainHandler.post(() -> {
                if (activityDestroyed) {
                    return;
                }
                embeddedSlotClosing[slot] = false;
                installFreshEmbeddedHost(slot);
                renderWindows();
                mainHandler.post(() -> clearSlotsForSlotLayout(slot + 1, onFinished));
            });
            try {
                session.host.closeAll(release);
            } catch (RuntimeException e) {
                session.host.release();
                release.run();
            }
            return;
        }
        if (isInternalSettingsSlot(slot)) {
            hideInternalSettingsPage();
            mainHandler.post(() -> clearSlotsForSlotLayout(slot + 1, onFinished));
            return;
        }
        if (isDesktopHomeSlot(slot)) {
            windowViews[slot].hideDesktopHome();
            mainHandler.post(() -> clearSlotsForSlotLayout(slot + 1, onFinished));
            return;
        }
        final LauncherApp app = windowApps[slot];
        final EmbeddedAppHost host = embeddedHosts[slot];
        if (app != null && host != null) {
            embeddedSlotClosing[slot] = true;
            embeddedSyncGenerations[slot]++;
            if (host instanceof RootVirtualDisplayHost) {
                ((RootVirtualDisplayHost) host).invalidateTaskResolution();
            }
            windowViews[slot].setLiveAppVisible(false);
            Runnable finish = () -> mainHandler.post(() -> {
                if (activityDestroyed) {
                    return;
                }
                embeddedSlotClosing[slot] = false;
                if (windowApps[slot] == app) {
                    windowApps[slot] = null;
                }
                if (embeddedHosts[slot] == host) {
                    embeddedHosts[slot] = null;
                }
                installFreshEmbeddedHost(slot);
                if (windowViews[slot] != null) {
                    windowViews[slot].animate().cancel();
                    windowViews[slot].setTranslationX(0f);
                    windowViews[slot].setTranslationY(0f);
                    windowViews[slot].setScaleX(1f);
                    windowViews[slot].setScaleY(1f);
                    windowViews[slot].setAlpha(1f);
                }
                renderWindows();
                mainHandler.post(() -> clearSlotsForSlotLayout(slot + 1, onFinished));
            });
            try {
                host.closeApp(app, finish);
            } catch (RuntimeException e) {
                host.release();
                finish.run();
            }
            return;
        }
        if (app != null) {
            windowApps[slot] = null;
        }
        mainHandler.post(() -> clearSlotsForSlotLayout(slot + 1, onFinished));
    }

    private void applySlotLayoutPlan(SlotLayout layout, int mainSlot,
                                     Map<Integer, SlotLayout.SlotContent> plan) {
        if (activityDestroyed) {
            return;
        }
        final Set<String> floatingKeys = new HashSet<>();
        for (SlotLayout.FloatingWindow floating : layout.floatingWindows) {
            if (floating != null && floating.isValid()) {
                floatingKeys.add(floatingIdentity(floating.instanceKey,
                        floating.packageName));
            }
        }
        for (Map.Entry<Integer, SlotLayout.SlotContent> item : plan.entrySet()) {
            int slot = item.getKey();
            SlotLayout.SlotContent content = item.getValue();
            if (content == null || !content.isValid()) {
                continue;
            }
            if (content.isApp()) {
                if (floatingKeys.contains(floatingIdentity(content.instanceKey,
                        content.packageName))) {
                    // A configured floating window wins over the same app placed in a slot.
                    continue;
                }
                LauncherApp app = resolveSlotContentApp(content);
                if (app == null) {
                    OneStepToast.makeText(this,
                            "应用未安装：" + content.packageName,
                            Toast.LENGTH_SHORT).show();
                    continue;
                }
                if (checkSlotOpenConflict(app)) {
                    continue;
                }
                windowViews[slot].hideDesktopHome();
                startAppInSlot(slot, app);
            } else if (content.isLayout()) {
                EfficientLayout efficientLayout = efficientLayoutStore == null ? null
                        : efficientLayoutStore.loadLayout(content.layoutId);
                if (efficientLayout == null || efficientLayout.isEmpty()) {
                    OneStepToast.makeText(this,
                            "高效布局为空或不存在："
                                    + (TextUtils.isEmpty(content.label)
                                    ? content.layoutId : content.label),
                            Toast.LENGTH_SHORT).show();
                    continue;
                }
                if (!floatingKeys.isEmpty()
                        && removeFloatingApps(efficientLayout, floatingKeys)) {
                    if (efficientLayout.isEmpty()) {
                        continue;
                    }
                }
                String conflicts = describeLayoutOpenConflicts(efficientLayout);
                if (!TextUtils.isEmpty(conflicts)) {
                    OneStepToast.makeText(this, "无法打开高效布局：" + conflicts,
                            Toast.LENGTH_LONG).show();
                    continue;
                }
                int targetWidth = Math.max(1, efficientLayout.resolutionWidth);
                int targetHeight = Math.max(1, efficientLayout.resolutionHeight);
                List<EfficientLayoutGeometry.Rect> targetRects =
                        EfficientLayoutGeometry.savedWindowRects(efficientLayout);
                installLayoutSession(slot, efficientLayout, targetRects,
                        targetWidth, targetHeight, false);
            }
        }
        SlotLayout.SlotContent mainContent = plan.get(mainSlot);
        if (mainContent == null || !mainContent.isValid()
                || !hasWindowContent(mainSlot)) {
            showDefaultDesktopInSlot(mainSlot);
        }
        applyWindowLayout(false);
        scheduleHostedDisplayFocus("slot layout opened");
        openSlotLayoutFloatingWindows(layout);
        OneStepToast.makeText(this, "已打开slot布局：" + layout.displayNote(),
                Toast.LENGTH_SHORT).show();
        Log.i(TAG, "Slot layout opened: id=" + layout.id
                + " main=" + mainSlot + " placed=" + plan.size()
                + " floats=" + layout.floatingWindowCount());
    }

    private void showDefaultDesktopInSlot(int slot) {
        if (slot < 0 || slot >= MAX_WINDOWS || windowViews[slot] == null) {
            return;
        }
        LauncherApp desktopApp = resolveBuiltInDesktopApp();
        if (desktopApp != null) {
            windowViews[slot].hideDesktopHome();
            startAppInSlot(slot, desktopApp);
            return;
        }
        windowViews[slot].hideDesktopHome();
        windowViews[slot].showDesktopHome();
        renderWindows();
    }

    private LauncherApp resolveSlotContentApp(SlotLayout.SlotContent content) {
        if (content == null || !content.isApp()) {
            return null;
        }
        EfficientLayout.AppWindow temp = new EfficientLayout.AppWindow();
        temp.instanceKey = content.instanceKey;
        temp.componentKey = content.componentKey;
        temp.packageName = content.packageName;
        temp.label = content.label;
        temp.userId = content.userId;
        return findLauncherAppForLayoutWindow(temp);
    }

    private LauncherApp resolveSlotFloatingWindowApp(SlotLayout.FloatingWindow window) {
        if (window == null) {
            return null;
        }
        EfficientLayout.AppWindow temp = new EfficientLayout.AppWindow();
        temp.instanceKey = window.instanceKey;
        temp.componentKey = window.componentKey;
        temp.packageName = window.packageName;
        temp.label = window.label;
        temp.userId = window.userId;
        return findLauncherAppForLayoutWindow(temp);
    }

    private static String floatingIdentity(String instanceKey, String packageName) {
        return !TextUtils.isEmpty(instanceKey) ? instanceKey
                : (packageName == null ? "" : packageName);
    }

    /** Removes apps that open as this layout's floating windows from a layout copy. */
    private static boolean removeFloatingApps(EfficientLayout layout,
                                              Set<String> floatingKeys) {
        if (layout == null || floatingKeys == null || floatingKeys.isEmpty()) {
            return false;
        }
        boolean removedAny = false;
        for (int index = layout.apps.size() - 1; index >= 0; index--) {
            EfficientLayout.AppWindow window = layout.apps.get(index);
            if (window != null && floatingKeys.contains(
                    floatingIdentity(window.instanceKey, window.packageName))) {
                layout.apps.remove(index);
                removedAny = true;
            }
        }
        return removedAny;
    }

    private void openSlotLayoutFloatingWindows(SlotLayout layout) {
        if (layout == null || layout.floatingWindows.isEmpty()) {
            return;
        }
        for (SlotLayout.FloatingWindow floating : layout.floatingWindows) {
            if (floating == null || !floating.isValid()) {
                continue;
            }
            LauncherApp app = resolveSlotFloatingWindowApp(floating);
            if (app == null) {
                OneStepToast.makeText(this, "浮窗应用未安装：" + floating.packageName,
                        Toast.LENGTH_SHORT).show();
                continue;
            }
            String label = TextUtils.isEmpty(app.label) ? app.packageName : app.label;
            VirtualWindowController existing = findFloatingWindow(app);
            if (existing != null) {
                existing.activate();
                continue;
            }
            List<String> locations = openLocationsForApp(app);
            if (!locations.isEmpty()) {
                String conflict = formatOpenConflict(label, app.packageName, locations);
                OneStepToast.makeText(this,
                        "无法打开浮窗：" + conflict + "，请先关闭后再打开",
                        Toast.LENGTH_LONG).show();
                continue;
            }
            int floatSlot = findFreeFloatingWindowSlot();
            if (floatSlot < 0) {
                OneStepToast.makeText(this,
                        "最多同时打开 " + floatingWindowLimit() + " 个浮窗",
                        Toast.LENGTH_SHORT).show();
                continue;
            }
            VirtualWindowController controller = controllerForFloatingSlot(floatSlot);
            if (controller == null) {
                continue;
            }
            android.util.DisplayMetrics metrics = getResources().getDisplayMetrics();
            VirtualWindowState initial = VirtualWindowController.prepareLoadedState(
                    floating.state, metrics.widthPixels, metrics.heightPixels,
                    floatSlot - FLOATING_SLOT);
            final boolean openMinimized = floating.state != null && floating.state.minimized;
            final String layoutId = layout.id;
            final String instanceKey = floating.instanceKey;
            final String packageName = floating.packageName;
            controller.clearWindowStateScope();
            controller.setWindowStateScope(initial, state -> {
                if (slotLayoutStore != null) {
                    slotLayoutStore.saveFloatingWindowState(layoutId, instanceKey,
                            packageName, state);
                }
            });
            boolean shown = controller.showApp(app, true);
            if (!shown) {
                controller.clearWindowStateScope();
                continue;
            }
            noteFloatingWindowUsed(app.instanceKey());
            if (openMinimized) {
                controller.minimize();
            }
        }
    }

    /** Where a package is currently open: 浮窗, slot, or 高效布局「note」. */
    private List<String> openLocationsForPackage(String packageName) {
        List<String> locations = new ArrayList<>();
        if (TextUtils.isEmpty(packageName)) {
            return locations;
        }
        if (findFloatingWindow(packageName) != null) {
            locations.add("浮窗");
        }
        if (isPackageInWindowSlot(packageName)) {
            locations.add("slot");
        }
        String layoutNote = findLayoutContainingPackage(packageName);
        if (layoutNote != null) {
            locations.add(TextUtils.isEmpty(layoutNote)
                    ? "高效布局" : "高效布局「" + layoutNote + "」");
        }
        return locations;
    }

    /** Instance-aware variant: clone and primary-user apps do not conflict. */
    private List<String> openLocationsForApp(LauncherApp app) {
        List<String> locations = new ArrayList<>();
        if (app == null || TextUtils.isEmpty(app.packageName)) {
            return locations;
        }
        if (findFloatingWindow(app) != null) {
            locations.add("浮窗");
        }
        if (isInstanceInWindowSlot(app)) {
            locations.add("slot");
        }
        String layoutNote = findLayoutContainingApp(app);
        if (layoutNote != null) {
            locations.add(TextUtils.isEmpty(layoutNote)
                    ? "高效布局" : "高效布局「" + layoutNote + "」");
        }
        return locations;
    }

    private static boolean containsLayoutLocation(List<String> locations) {
        if (locations == null) {
            return false;
        }
        for (String location : locations) {
            if (location != null && location.startsWith("高效布局")) {
                return true;
            }
        }
        return false;
    }

    /** 「应用名」已在浮窗、slot中打开 */
    private static String formatOpenConflict(String label, String packageName,
                                             List<String> locations) {
        if (locations == null || locations.isEmpty()) {
            return "";
        }
        String name = TextUtils.isEmpty(label) ? packageName : label;
        StringBuilder message = new StringBuilder();
        message.append("「").append(name).append("」已在");
        for (int index = 0; index < locations.size(); index++) {
            if (index > 0) {
                message.append("、");
            }
            message.append(locations.get(index));
        }
        message.append("中打开");
        return message.toString();
    }

    private String describeOpenConflictForPackage(String label, String packageName) {
        return formatOpenConflict(label, packageName,
                openLocationsForPackage(packageName));
    }

    /**
     * Lists layout apps that are already open in a floating window, a slot or another
     * 高效布局. Returns an empty string when every app is free to open.
     */
    private String describeLayoutOpenConflicts(EfficientLayout layout) {
        if (layout == null) {
            return "";
        }
        StringBuilder message = new StringBuilder();
        List<String> checked = new ArrayList<>();
        for (EfficientLayout.AppWindow window : layout.apps) {
            if (window == null || !window.isValid()
                    || TextUtils.isEmpty(window.packageName)
                    || checked.contains(window.packageName)) {
                continue;
            }
            String packageName = window.packageName;
            checked.add(packageName);
            String conflict = describeOpenConflictForPackage(
                    window.label, packageName);
            if (TextUtils.isEmpty(conflict)) {
                continue;
            }
            if (message.length() > 0) {
                message.append("；");
            }
            message.append(conflict);
        }
        if (message.length() == 0) {
            return "";
        }
        return message + "，请先关闭后再打开";
    }

    /**
     * Slot-open validation: an app already in a slot passes (its slot is focused);
     * an app open in a floating window or efficient layout is rejected with a prompt.
     */
    private boolean checkSlotOpenConflict(LauncherApp app) {
        if (app == null) {
            return false;
        }
        List<String> blocking = new ArrayList<>();
        for (String location : openLocationsForApp(app)) {
            if (!"slot".equals(location)) {
                blocking.add(location);
            }
        }
        if (blocking.isEmpty()) {
            return false;
        }
        String conflict = formatOpenConflict(app.label, app.packageName, blocking);
        OneStepToast.makeText(this,
                "无法打开：" + conflict + "，请先关闭后再打开",
                Toast.LENGTH_LONG).show();
        return true;
    }

    private boolean isPackageInWindowSlot(String packageName) {
        if (TextUtils.isEmpty(packageName)) {
            return false;
        }
        for (int slot = 0; slot < MAX_WINDOWS; slot++) {
            if (isLayoutSlot(slot) || embeddedSlotClosing[slot]) {
                continue;
            }
            LauncherApp app = windowApps[slot];
            if (app == null) {
                continue;
            }
            if (packageName.equals(app.packageName)) {
                return true;
            }
            if (app.componentName != null
                    && packageName.equals(app.componentName.getPackageName())) {
                return true;
            }
        }
        return false;
    }

    private boolean isInstanceInWindowSlot(LauncherApp target) {
        if (target == null) {
            return false;
        }
        for (int slot = 0; slot < MAX_WINDOWS; slot++) {
            if (isLayoutSlot(slot) || embeddedSlotClosing[slot]) {
                continue;
            }
            LauncherApp app = windowApps[slot];
            if (app == null) {
                continue;
            }
            if (app.isSameInstance(target)) {
                return true;
            }
            if (!app.isShortcutEntry() && !target.isShortcutEntry()
                    && !app.isUnlistedEntry() && !target.isUnlistedEntry()
                    && app.userId() == target.userId()
                    && TextUtils.equals(app.packageName, target.packageName)) {
                return true;
            }
        }
        return false;
    }

    private String findLayoutContainingPackage(String packageName) {
        for (LayoutSlotSession session : layoutSessions.values()) {
            if (session == null) {
                continue;
            }
            boolean running = session.host != null
                    ? session.host.containsPackage(packageName)
                    : false;
            if (!running && session.layout != null) {
                for (EfficientLayout.AppWindow window : session.layout.apps) {
                    if (window != null && packageName.equals(window.packageName)) {
                        running = true;
                        break;
                    }
                }
            }
            if (running) {
                return session.layout == null ? "" : session.layout.displayNote();
            }
        }
        return null;
    }

    private String findLayoutContainingApp(LauncherApp app) {
        if (app == null) {
            return null;
        }
        for (LayoutSlotSession session : layoutSessions.values()) {
            if (session == null) {
                continue;
            }
            boolean running = session.host != null
                    ? session.host.containsInstance(app)
                    : false;
            if (!running && session.layout != null) {
                for (EfficientLayout.AppWindow window : session.layout.apps) {
                    if (window != null && app.packageName.equals(window.packageName)
                            && app.instanceKey().equals(window.instanceKey)) {
                        running = true;
                        break;
                    }
                }
            }
            if (running) {
                return session.layout == null ? "" : session.layout.displayNote();
            }
        }
        return null;
    }

    private int chooseLayoutSlot() {
        int mainSlot = activeMainSlot;
        boolean mainShowsDesktop = isDisplayedMainDesktopSlot(mainSlot)
                || isDesktopHomeSlot(mainSlot);
        if (!mainShowsDesktop) {
            int desktopSlot = findDesktopAppSlot();
            if (desktopSlot >= 0) {
                return desktopSlot;
            }
            int desktopHomeSlot = findDesktopHomeSlot();
            if (desktopHomeSlot >= 0) {
                return desktopHomeSlot;
            }
        }
        int emptySide = findEmptySideSlot();
        if (emptySide >= 0) {
            return emptySide;
        }
        int emptyMain = findEmptyInactiveMainSlot();
        if (emptyMain >= 0) {
            return emptyMain;
        }
        // Every slot is busy: the active main slot is the remaining whole region.
        return mainSlot;
    }

    private void openLayoutInSlot(int slot, EfficientLayout layout,
                                  List<EfficientLayoutGeometry.Rect> targetRects,
                                  int targetWidth, int targetHeight) {
        if (activityDestroyed || slot < 0 || slot >= MAX_WINDOWS) {
            return;
        }
        closeLayoutSession(slot, false, () -> {
            if (activityDestroyed) {
                return;
            }
            if (embeddedSlotClosing[slot]) {
                return;
            }
            releaseSlotContentForLayout(slot, () -> installLayoutSession(slot, layout,
                    targetRects, targetWidth, targetHeight));
        });
    }

    /** Frees whatever a regular slot held before its layout region is installed. */
    private void releaseSlotContentForLayout(int slot, Runnable onReleased) {
        if (isDesktopHomeSlot(slot)) {
            windowViews[slot].hideDesktopHome();
            onReleased.run();
            return;
        }
        if (isInternalSettingsSlot(slot)) {
            hideInternalSettingsPage();
            onReleased.run();
            return;
        }
        LauncherApp previousApp = windowApps[slot];
        EmbeddedAppHost previousHost = embeddedHosts[slot];
        if (previousApp == null || previousHost == null) {
            onReleased.run();
            return;
        }
        embeddedSlotClosing[slot] = true;
        embeddedSyncGenerations[slot]++;
        previousHost.invalidateTaskResolution();
        windowViews[slot].setLiveAppVisible(false);
        Runnable finish = () -> mainHandler.post(() -> {
            if (slot >= 0 && slot < MAX_WINDOWS) {
                embeddedSlotClosing[slot] = false;
                if (windowApps[slot] == previousApp) {
                    windowApps[slot] = null;
                }
                if (embeddedHosts[slot] == previousHost) {
                    embeddedHosts[slot] = null;
                }
                installFreshEmbeddedHost(slot);
                renderWindows();
            }
            onReleased.run();
        });
        try {
            previousHost.closeApp(previousApp, finish);
        } catch (RuntimeException e) {
            previousHost.release();
            finish.run();
        }
    }

    private void installLayoutSession(int slot, EfficientLayout layout,
                                      List<EfficientLayoutGeometry.Rect> targetRects,
                                      int targetWidth, int targetHeight) {
        installLayoutSession(slot, layout, targetRects, targetWidth, targetHeight, true);
    }

    private void installLayoutSession(int slot, EfficientLayout layout,
                                      List<EfficientLayoutGeometry.Rect> targetRects,
                                      int targetWidth, int targetHeight,
                                      boolean promoteToMain) {
        {
            final LayoutSlotSession session = new LayoutSlotSession();
            session.layoutId = layout.id;
            session.layout = layout.copy();
            session.syntheticApp = createLayoutSyntheticApp(layout);
            session.host = new EmbeddedLayoutHost(this, new EmbeddedLayoutHost.Callbacks() {
                @Override
                public Context context() {
                    return MainActivity.this;
                }

                @Override
                public RootVirtualDisplayHost.Callbacks rootCallbacks() {
                    return rootVirtualDisplayCallbacks;
                }

                @Override
                public int dp(float value) {
                    return MainActivity.this.dp(value);
                }

                @Override
                public void onLayoutAppFocused(String instanceKey) {
                    session.focusedInstanceKey = instanceKey == null ? "" : instanceKey;
                }

                @Override
                public void onLayoutAllClosed() {
                }

                @Override
                public int allocateLayoutSlot(LauncherApp app) {
                    int pseudoSlot = allocateLayoutAppSlot();
                    if (pseudoSlot >= 0) {
                        bindLayoutAppSlot(pseudoSlot, app);
                    }
                    return pseudoSlot;
                }

                @Override
                public void releaseLayoutSlot(int slot) {
                    releaseLayoutAppSlot(slot);
                }

                @Override
                public boolean isSlotMinimized() {
                    // A layout slot moved to the side rail is only a preview: its
                    // chrome toolbars and minimised-app dock stay hidden.
                    return !isMainPaneSlot(slot);
                }

                @Override
                public int layoutSlotScreenEdge() {
                    View slotView = windowViews[slot];
                    int screenWidth = getResources().getDisplayMetrics().widthPixels;
                    if (slotView == null || screenWidth <= 0) {
                        return -1;
                    }
                    int[] location = new int[2];
                    slotView.getLocationOnScreen(location);
                    int width = slotView.getWidth() > 0
                            ? slotView.getWidth() : screenWidth;
                    int centerX = location[0] + width / 2;
                    return centerX <= screenWidth / 2 ? -1 : 1;
                }

                @Override
                public void onLayoutOverlayLayerChanged() {
                    scheduleLayoutLayerRestack();
                }
            });
            layoutSessions.put(slot, session);
            windowApps[slot] = session.syntheticApp;
            embeddedHosts[slot] = session.host;
            windowViews[slot].hideDesktopHome();
            windowViews[slot].attachEmbeddedHost(session.host.getView());
            windowViews[slot].setLiveAppVisible(true);
            renderWindows();
            boolean started = session.host.startLayout(layout, targetRects,
                    targetWidth, targetHeight);
            if (!started) {
                closeLayoutSession(slot, false, null);
                OneStepToast.makeText(this, "布局打开失败", Toast.LENGTH_SHORT).show();
                return;
            }
            session.host.refreshContainerSize(true);
            windowViews[slot].post(() -> {
                if (layoutSessions.get(slot) == session) {
                    session.host.refreshContainerSize(true);
                }
            });
            if (promoteToMain && slot != activeMainSlot) {
                switchMainSlot(slot, true);
            } else {
                applyWindowLayout(promoteToMain);
            }
            scheduleHostedDisplayFocus("efficient layout opened");
            if (promoteToMain) {
                OneStepToast.makeText(this, "已打开布局：" + layout.displayNote(),
                        Toast.LENGTH_SHORT).show();
            }
            Log.i(TAG, "Efficient layout opened: id=" + layout.id + " slot=" + slot
                    + " apps=" + layout.appCount()
                    + " target=" + targetWidth + "x" + targetHeight);
        }
    }

    /** Placeholder app bound to a layout slot; it is never launched by a host. */
    private LauncherApp createLayoutSyntheticApp(EfficientLayout layout) {
        String name = "layout://" + layout.id;
        String label = "高效布局 · " + layout.displayNote();
        return new LauncherApp(label, new ComponentName(name, "layout"), null);
    }

    private boolean isLayoutSlot(int slot) {
        return layoutSessions.containsKey(slot);
    }

    /** Reserves one pseudo slot for an app rendered inside a layout region. */
    int allocateLayoutAppSlot() {
        for (int index = 0; index < layoutAppSlotUsed.length; index++) {
            if (!layoutAppSlotUsed[index]) {
                layoutAppSlotUsed[index] = true;
                int slot = LAYOUT_APP_SLOT_BASE + index;
                embeddedSlotClosing[slot] = false;
                windowApps[slot] = null;
                return slot;
            }
        }
        return -1;
    }

    void bindLayoutAppSlot(int slot, LauncherApp app) {
        if (slot >= LAYOUT_APP_SLOT_BASE && slot < SLOT_CAPACITY) {
            windowApps[slot] = app;
        }
    }

    void releaseLayoutAppSlot(int slot) {
        if (slot < LAYOUT_APP_SLOT_BASE || slot >= SLOT_CAPACITY) {
            return;
        }
        windowApps[slot] = null;
        embeddedSlotClosing[slot] = false;
        layoutAppSlotUsed[slot - LAYOUT_APP_SLOT_BASE] = false;
    }

    private LayoutSlotSession layoutSession(int slot) {
        return layoutSessions.get(slot);
    }

    /** Kills every app in the slot's layout, then releases the slot region. */
    private void closeLayoutSession(int slot, boolean kill, Runnable onFinished) {
        final LayoutSlotSession session = layoutSessions.remove(slot);
        if (session == null) {
            if (onFinished != null) {
                mainHandler.post(onFinished);
            }
            return;
        }
        if (embeddedHosts[slot] == session.host) {
            embeddedHosts[slot] = null;
        }
        if (windowApps[slot] == session.syntheticApp) {
            windowApps[slot] = null;
        }
        clearHostedAppRevealState(slot);
        if (windowViews[slot] != null) {
            windowViews[slot].setLiveAppVisible(false);
            windowViews[slot].animate().cancel();
            windowViews[slot].setTranslationX(0f);
            windowViews[slot].setTranslationY(0f);
            windowViews[slot].setScaleX(1f);
            windowViews[slot].setScaleY(1f);
            windowViews[slot].setAlpha(1f);
        }
        renderWindows();
        applyWindowLayout(false);
        Runnable finish = () -> {
            if (embeddedHosts[slot] == null) {
                installFreshEmbeddedHost(slot);
            }
            renderWindows();
            applyWindowLayout(false);
            if (kill) {
                settleClosedLayoutSlot(slot);
            }
            if (onFinished != null) {
                onFinished.run();
            }
        };
        if (kill) {
            session.host.closeAll(() -> {
                if (efficientLayoutStore != null) {
                    // layout window configurations stay with the saved layout
                }
                finish.run();
            });
        } else {
            session.host.release();
            finish.run();
        }
    }

    /**
     * A layout in a main pane ended (kill / dismiss): the emptied slot goes back to the
     * side rail and the main pane shows the built-in desktop. If the desktop is already
     * hosted in another slot, that slot is promoted instead; when there is no free side
     * slot to swap with, the desktop is shown directly in the main slot.
     */
    private void settleClosedLayoutSlot(int slot) {
        if (activityDestroyed || slot < 0 || slot >= MAX_WINDOWS) {
            return;
        }
        if (activeMainSlot != slot || !isMainPaneSlot(slot)
                || hasWindowContent(slot) || embeddedSlotClosing[slot]) {
            return;
        }
        int otherMain = getOtherMainSlot(slot);
        if (otherMain >= 0 && !embeddedSlotClosing[otherMain]
                && hasWindowContent(otherMain)) {
            activateMainPane(otherMain, true);
            return;
        }
        // Promote an existing built-in desktop slot; the emptied slot slides to the side.
        int desktopSlot = findDesktopAppSlot();
        if (desktopSlot < 0) {
            desktopSlot = findDesktopHomeSlot();
        }
        if (desktopSlot >= 0 && desktopSlot != slot && !embeddedSlotClosing[desktopSlot]
                && hasWindowContent(desktopSlot)) {
            switchMainSlot(desktopSlot, true);
            return;
        }
        // Move the empty main slot to the side by promoting an empty side slot and
        // putting the built-in desktop there.
        int emptySide = findEmptySideSlot();
        if (emptySide >= 0) {
            showBuiltInDesktopInEmptySideSlot(emptySide);
            if (activeMainSlot == emptySide
                    || pendingDesktopHomeSlot == emptySide
                    || pendingMainAppStartSlot == emptySide) {
                return;
            }
        }
        // No free side slot (or promotion was blocked): show the built-in desktop in
        // the main slot itself.
        LauncherApp desktopApp = resolveBuiltInDesktopApp();
        if (desktopApp != null) {
            int existing = findSlotByComponent(desktopApp.componentName);
            if (existing >= 0 && existing != slot && !embeddedSlotClosing[existing]) {
                switchMainSlot(existing, true);
                return;
            }
            if (!isDesktopHeldInOtherSlot(desktopApp, slot)) {
                startAppInSlot(slot, desktopApp);
            }
            return;
        }
        windowViews[slot].hideDesktopHome();
        windowViews[slot].showDesktopHome();
        renderWindows();
        animateDesktopHomeAppear(slot);
        Log.i(TAG, "Layout slot closed in main: empty slot moved to side, "
                + "desktop shown in main slot " + slot);
    }

    /** Back gesture target: the focused app inside the layout, or the layout's first app. */
    private boolean sendBackToLayoutSlot(int slot) {
        LayoutSlotSession session = layoutSession(slot);
        if (session == null || session.host == null) {
            return false;
        }
        session.host.sendBack();
        return true;
    }

    /** 杀死应用 / opposite side swipe: kill every app in the layout and free the slot. */
    private void killLayoutSlot(int slot) {
        closeLayoutSession(slot, true, () -> OneStepToast.makeText(this,
                "已关闭布局并结束全部应用", Toast.LENGTH_SHORT).show());
    }

    /** Floating windows are allowed briefly while a layout is being opened. */
    private boolean isLayoutLaunching() {
        return SystemClock.uptimeMillis() < floatingWindowsAllowedUntilUptime;
    }

    private FloatingBallController createFloatingBallController() {
        rebindNotificationListenerIfEnabled();
        return new FloatingBallController(this, new FloatingBallController.Callbacks() {
            @Override
            public boolean isEnabled() {
                return floatingBallEnabled && !activityDestroyed;
            }

            @Override
            public boolean isDockingEnabled() {
                return floatingBallDockingEnabled;
            }

            @Override
            public int ballOpacityPercent() {
                return floatingBallOpacity;
            }

            @Override
            public List<FloatingBallItem> openedAppItems() {
                return collectOpenedAppItems();
            }

            @Override
            public List<LauncherApp> pinnedApps() {
                return floatingBallApps;
            }

            @Override
            public Drawable collapsedIcon() {
                LauncherApp mainApp = currentMainApp();
                return mainApp == null ? null : mainApp.icon;
            }

            @Override
            public String collapsedLabel() {
                LauncherApp mainApp = currentMainApp();
                return mainApp == null ? "OneStep" : mainApp.label;
            }

            @Override
            public boolean isInteractionBlocked() {
                return activityDestroyed || exitOneStepPending || isWindowAnimationRunning()
                        || mainSlotSwitchPendingSlot >= 0
                        || mainContentReplacementPendingSlot >= 0
                        || isCrossAppRouteUiBusy();
            }

            @Override
            public void onFocusSlot(int slot, LauncherApp app) {
                focusSlotFromBall(slot, app);
            }

            @Override
            public void onBackSwipe() {
                sendBackFromFloatingBall();
            }

            @Override
            public void onOpenApp(LauncherApp app) {
                openAppFromUser(app);
            }

            @Override
            public void onOpenPicker() {
                showFloatingBallAppPicker();
            }

            @Override
            public void onScreenOcr() {
                triggerScreenOcr();
            }

            @Override
            public void onKillApp() {
                killFloatingBallTarget();
            }

            @Override
            public void onScreenshot() {
                startScreenshotCapture();
            }

            @Override
            public void onScreenRecord() {
                showScreenRecordingDisplayPicker();
            }

            @Override
            public void onOpenNotification(
                    MediaNotificationListenerService.NotificationSnapshot notification) {
                openNotificationFromPanel(notification);
            }

            @Override
            public void onBackgroundApp() {
                backgroundFloatingBallTarget();
            }

            @Override
            public void onShowTaskManager() {
                showTaskManager();
            }

            @Override
            public void onTakeNote() {
                if (showFloatingApp(NOTE_APP_PACKAGE, true)) {
                    return;
                }
                openNoteAppFloatingWindow();
            }

            @Override
            public void onTranslate() {
                triggerScreenTranslate();
            }

            @Override
            public void onToggleWindowLaunch() {
                toggleWindowLaunch();
            }

            @Override
            public void onEfficientLayout() {
                toggleEfficientLayoutHome();
            }

            @Override
            public boolean hasNotificationAccess() {
                return MediaNotificationListenerService.isAccessGranted(MainActivity.this);
            }

            @Override
            public void onRequestNotificationAccess() {
                requestNotificationAccessForPanel();
            }

            @Override
            public void onNotificationPanelChanged(boolean shown) {
                // The panel is a full-screen window of its own; keep the side-slot input
                // shields from being recreated above it while it is open.
                if (shown) {
                    suspendWindowInputRouting();
                } else {
                    scheduleSideInputProtectionSync();
                }
            }

            @Override
            public void onExpandedChanged(boolean expanded) {
                // The expanded ring must sit above the side-slot input shields, otherwise
                // taps on the ring would be swallowed by the shield windows.
                if (expanded) {
                    suspendWindowInputRouting();
                } else {
                    scheduleSideInputProtectionSync();
                }
            }

            @Override
            public float[] savedPosition() {
                return settingsStore == null ? null : settingsStore.loadFloatingBallPosition();
            }

            @Override
            public void onPositionChanged(float xRatio, float yRatio) {
                if (settingsStore != null) {
                    settingsStore.saveFloatingBallPosition(xRatio, yRatio);
                }
                refreshMinimizedWindowDock();
                mainHandler.post(MainActivity.this::raiseFloatingBallAboveShields);
            }
        });
    }

    /** Floating-ball 任务管理: live background apps plus apps currently hosted in slots. */
    private void showTaskManager() {
        if (activityDestroyed || exitOneStepPending) {
            return;
        }
        final List<LauncherApp> launcherSnapshot = new ArrayList<>(launcherApps);
        final Set<String> excludedPackages = new HashSet<>();
        excludedPackages.add(getPackageName());
        final List<LauncherApp> slotApps = new ArrayList<>();
        final Set<String> slotPackages = new HashSet<>();
        for (LauncherApp app : windowApps) {
            if (app == null || app.isHomeEntry() || app.isUnlistedEntry()
                    || app.isShortcutEntry()
                    || excludedPackages.contains(app.packageName)) {
                continue;
            }
            slotApps.add(app);
            slotPackages.add(app.packageName);
        }
        if (floatingBallController != null) {
            floatingBallController.setSuppressed(true);
        }
        TaskManagerDialog dialog = TaskManagerDialog.show(this,
                new TaskManagerDialog.Listener() {
                    @Override
                    public void onOpen(TaskManagerDialog.Entry entry) {
                        openTaskManagerApp(entry);
                    }

                    @Override
                    public void onOpenActivity(TaskManagerDialog.Entry entry,
                                               TaskManagerDialog.ActivityEntry activity) {
                        openTaskManagerActivity(entry, activity);
                    }

                    @Override
                    public void onKill(TaskManagerDialog.Entry entry,
                                       TaskManagerDialog.KillCallback callback) {
                        killTaskManagerApp(entry, callback);
                    }
                }, () -> {
                    taskManagerDialog = null;
                    if (!activityDestroyed && floatingBallController != null) {
                        floatingBallController.setSuppressed(false);
                    }
                });
        taskManagerDialog = dialog;
        mediaRootExecutor.execute(() -> {
            // The full recents dump is large enough to hit the root shell timeout;
            // keep only the task header and liveness lines the catalog needs.
            ShellCommandResult result = runMainPrivilegedCommand(
                    "dumpsys activity recents | grep -E 'Recent #|mRootProcess|affinity='",
                    "query running apps", false);
            boolean queryFailed = !result.isSuccess();
            ShellCommandResult activitiesResult = runMainPrivilegedCommand(
                    "dumpsys activity activities | grep -E 'Display #|ActivityRecord\\{'",
                    "query running activities", false);
            Map<String, List<RunningActivityCatalog.ActivityEntry>> activitiesByPackage =
                    activitiesResult.isSuccess()
                            ? RunningActivityCatalog.activitiesByPackage(
                                    activitiesResult.output)
                            : Collections.<String, List<RunningActivityCatalog.ActivityEntry>>
                                    emptyMap();
            List<TaskManagerDialog.Entry> entries = queryFailed
                    ? new ArrayList<TaskManagerDialog.Entry>()
                    : resolveRunningTaskEntries(
                    RunningTaskCatalog.packagesFromRecentsDump(result.output),
                    launcherSnapshot, excludedPackages, slotApps, slotPackages,
                    activitiesByPackage);
            final List<TaskManagerDialog.Entry> ready = entries;
            final boolean failed = queryFailed;
            mainHandler.post(() -> {
                if (activityDestroyed) {
                    return;
                }
                if (failed) {
                    OneStepToast.makeText(this, "无法读取运行中的应用", Toast.LENGTH_SHORT).show();
                }
                if (dialog != null) {
                    dialog.setEntries(ready);
                }
            });
        });
    }

    /** Lazily builds the controller that owns one floating-window slot. */
    private VirtualWindowController controllerForFloatingSlot(int slot) {
        int index = slot - FLOATING_SLOT;
        if (index < 0 || index >= FLOATING_SLOT_COUNT) {
            return null;
        }
        if (floatingWindowControllers[index] == null) {
            floatingWindowControllers[index] = new VirtualWindowController(
                    new VirtualWindowController.Host() {
                        @Override
                        public Context context() {
                            return MainActivity.this;
                        }

                        @Override
                        public WindowManager windowManager() {
                            return getWindowManager();
                        }

                        @Override
                        public android.os.IBinder windowToken() {
                            View decor = getWindow().getDecorView();
                            return decor == null ? null : decor.getWindowToken();
                        }

                        @Override
                        public int areaWidth() {
                            return getResources().getDisplayMetrics().widthPixels;
                        }

                        @Override
                        public int areaHeight() {
                            return getResources().getDisplayMetrics().heightPixels;
                        }

                        @Override
                        public String displayKey() {
                            return virtualWindowDisplayKey();
                        }

                        @Override
                        public OneStepSettingsStore settingsStore() {
                            return settingsStore;
                        }

                        @Override
                        public LauncherAppRepository launcherAppRepository() {
                            return launcherAppRepository;
                        }

                        @Override
                        public int dp(float value) {
                            return MainActivity.this.dp(value);
                        }

                        @Override
                        public void onWindowVisibilityChanged(boolean visible) {
                            if (visible) {
                                visibleFloatingWindows++;
                                topFloatingSlot = slot;
                                suspendWindowInputRouting();
                                // New windows are added above the layout layers and ball;
                                // put the layout layers and then the ball back.
                                scheduleLayoutLayerRestack();
                                raiseMinimizedWindowDock();
                            } else {
                                visibleFloatingWindows =
                                        Math.max(0, visibleFloatingWindows - 1);
                                if (topFloatingSlot == slot) {
                                    topFloatingSlot = -1;
                                }
                                if (visibleFloatingWindows == 0) {
                                    scheduleSideInputProtectionSync();
                                }
                                mainHandler.post(MainActivity.this::updateTopNavigationControls);
                            }
                        }

                        @Override
                        public void onWindowFocused() {
                            focusedFloatingSlot = slot;
                            syncLaunchRoutingSource(slot);
                        }

                        @Override
                        public void onWindowStateChanged() {
                            // A restore can start from the dock's own tap: update it after
                            // the touch dispatch instead of detaching it mid-gesture.
                            mainHandler.post(MainActivity.this::refreshMinimizedWindowDock);
                        }

                        @Override
                        public void onHostedLandscapeFullscreenEnded() {
                            if (hostedFloatingFullscreenSlot == slot) {
                                hostedFloatingFullscreenSlot = -1;
                            }
                        }

                        @Override
                        public boolean isTopFloatingWindow() {
                            return topFloatingSlot == slot;
                        }

                        @Override
                        public void onWindowRaised() {
                            topFloatingSlot = slot;
                            focusedFloatingSlot = slot;
                            syncLaunchRoutingSource(slot);
                            scheduleLayoutLayerRestack();
                            raiseMinimizedWindowDock();
                            LauncherApp raised = windowApps[slot];
                            if (raised != null) {
                                noteFloatingWindowUsed(raised.instanceKey());
                            }
                        }

                        @Override
                        public int floatingWindowIndex() {
                            return slot - FLOATING_SLOT;
                        }

                        @Override
                        public void onOpenFailed(String packageName, String reason) {
                            Log.w(TAG, "Virtual window unavailable for " + packageName
                                    + ": " + reason);
                        }

                        @Override
                        public void onMoveToSideSlot(LauncherApp app) {
                            placeFloatingWindowInSideSlot(app);
                        }
                    },
                    (context, app, restartApp) -> {
                        windowApps[slot] = app;
                        embeddedSyncGenerations[slot] = 0;
                        embeddedSlotClosing[slot] = false;
                        RootVirtualDisplayHost floatingHost = new RootVirtualDisplayHost(
                                MainActivity.this, context, slot,
                                rootVirtualDisplayCallbacks, false, true, restartApp);
                        embeddedHosts[slot] = floatingHost;
                        return new VirtualDisplayContent(floatingHost, () -> {
                            windowApps[slot] = null;
                            embeddedHosts[slot] = null;
                        });
                    });
        }
        return floatingWindowControllers[index];
    }

    /** Slot index backing the i-th Windows-style floating window. */
    static int floatingSlotAt(int index) {
        return FLOATING_SLOT + index;
    }

    private static boolean isFloatingWindowSlot(int slot) {
        return slot >= FLOATING_SLOT && slot < FLOATING_SLOT + FLOATING_SLOT_COUNT;
    }

    /** The open floating window that already runs the app, if any. */
    private VirtualWindowController findFloatingWindow(String packageName) {
        if (TextUtils.isEmpty(packageName)) {
            return null;
        }
        for (VirtualWindowController controller : floatingWindowControllers) {
            if (controller != null && controller.isShowing()
                    && packageName.equals(controller.currentPackage())) {
                return controller;
            }
        }
        return null;
    }

    /** The open floating window running this exact instance, if any. */
    private VirtualWindowController findFloatingWindow(LauncherApp target) {
        if (target == null) {
            return null;
        }
        String instanceKey = target.instanceKey();
        for (VirtualWindowController controller : floatingWindowControllers) {
            if (controller != null && controller.isShowing()
                    && instanceKey.equals(controller.currentInstanceKey())) {
                return controller;
            }
        }
        return null;
    }

    /** Slot backing the open floating window that runs the app, or -1. */
    private int findFloatingWindowSlot(String packageName) {
        if (TextUtils.isEmpty(packageName)) {
            return -1;
        }
        for (int i = 0; i < floatingWindowControllers.length; i++) {
            VirtualWindowController controller = floatingWindowControllers[i];
            if (controller != null && controller.isShowing()
                    && packageName.equals(controller.currentPackage())) {
                return floatingSlotAt(i);
            }
        }
        return -1;
    }

    private int findFloatingWindowSlot(LauncherApp target) {
        if (target == null) {
            return -1;
        }
        String instanceKey = target.instanceKey();
        for (int i = 0; i < floatingWindowControllers.length; i++) {
            VirtualWindowController controller = floatingWindowControllers[i];
            if (controller != null && controller.isShowing()
                    && instanceKey.equals(controller.currentInstanceKey())) {
                return floatingSlotAt(i);
            }
        }
        return -1;
    }

    /** Number of floating windows allowed right now (never above the slot capacity). */
    private int floatingWindowLimit() {
        return Math.max(1, Math.min(floatingWindowCount, FLOATING_SLOT_COUNT));
    }

    private int findFreeFloatingWindowSlot() {
        int limit = floatingWindowLimit();
        for (int i = 0; i < limit; i++) {
            VirtualWindowController controller = floatingWindowControllers[i];
            if (controller == null || !controller.isShowing()) {
                return floatingSlotAt(i);
            }
        }
        return -1;
    }

    /**
     * Opens the app in a Windows-style floating window: reuses the window that already
     * runs it, otherwise takes a free floating slot. One window per app instance.
     */
    private boolean showFloatingApp(String packageName, boolean restartApp) {
        if (activityDestroyed || TextUtils.isEmpty(packageName)) {
            return false;
        }
        LauncherApp resolved = launcherAppRepository == null ? null
                : launcherAppRepository.loadLauncherApp(packageName);
        if (resolved == null) {
            Log.w(TAG, "Floating window target unavailable: " + packageName);
            return false;
        }
        return showFloatingApp(resolved, restartApp);
    }

    private boolean showFloatingApp(LauncherApp target, boolean restartApp) {
        return showFloatingApp(target, restartApp, 0, -1f);
    }

    private boolean showFloatingApp(LauncherApp target, boolean restartApp,
                                    int forcedWidthPx, float forcedHeightRatio) {
        if (activityDestroyed || target == null
                || TextUtils.isEmpty(target.packageName)) {
            return false;
        }
        String packageName = target.packageName;
        String instanceKey = target.instanceKey();
        VirtualWindowController existing = findFloatingWindow(target);
        if (existing != null) {
            boolean shown = existing.showApp(target, restartApp,
                    forcedWidthPx, forcedHeightRatio);
            if (shown) {
                noteFloatingWindowUsed(instanceKey);
            }
            return shown;
        }
        // Validate that the app instance is not already hosted elsewhere before creating
        // a new single-app floating window (openAppFromUser checks too; this covers
        // slot-to-floating conversions).
        List<String> locations = openLocationsForApp(target);
        if (!locations.isEmpty()) {
            String label = !TextUtils.isEmpty(target.label) ? target.label : packageName;
            String conflict = formatOpenConflict(label, packageName, locations);
            OneStepToast.makeText(this,
                    "无法打开浮窗：" + conflict + "，请先关闭后再打开",
                    Toast.LENGTH_LONG).show();
            Log.i(TAG, "Floating window open blocked: " + conflict);
            return false;
        }
        int slot = findFreeFloatingWindowSlot();
        if (slot < 0) {
            OneStepToast.makeText(this,
                    "最多同时打开 " + floatingWindowLimit() + " 个浮窗",
                    Toast.LENGTH_SHORT).show();
            return false;
        }
        VirtualWindowController controller = controllerForFloatingSlot(slot);
        if (controller != null) {
            controller.clearWindowStateScope();
        }
        boolean shown = controller != null && controller.showApp(target, restartApp,
                forcedWidthPx, forcedHeightRatio);
        if (shown) {
            noteFloatingWindowUsed(instanceKey);
        }
        return shown;
    }

    /** Moves a floating-window app instance to the front of the Alt-Tab order. */
    private void noteFloatingWindowUsed(String instanceKey) {
        if (TextUtils.isEmpty(instanceKey)) {
            return;
        }
        floatingWindowMru.remove(instanceKey);
        floatingWindowMru.add(0, instanceKey);
        while (floatingWindowMru.size() > FLOATING_SLOT_COUNT) {
            floatingWindowMru.remove(floatingWindowMru.size() - 1);
        }
    }

    private int floatingWindowMruPosition(String instanceKey) {
        int index = floatingWindowMru.indexOf(instanceKey);
        return index < 0 ? Integer.MAX_VALUE : index;
    }

    /** Re-attaches the floating ball so it sorts above the floating windows. */
    private void raiseFloatingBallAboveFloatingWindows(boolean force) {
        if (floatingBallController != null) {
            floatingBallController.raise(force);
        }
    }

    private boolean hasShowingFloatingWindow() {
        for (VirtualWindowController controller : floatingWindowControllers) {
            if (controller != null && controller.isShowing()) {
                return true;
            }
        }
        return false;
    }

    /**
     * Full-screen OneStep pages (screenshot editor, screen OCR) are ordinary activity
     * windows, so the floating windows' system overlays would sit above them. Detach
     * the windows while such a page is up; the hosted apps keep running.
     */
    private void hideFloatingWindowsForHostedPage() {
        for (VirtualWindowController controller : floatingWindowControllers) {
            if (controller != null) {
                controller.hideForHostedPage();
            }
        }
        if (minimizedWindowDock != null) {
            minimizedWindowDock.suspend();
        }
        hideLayoutOverlaysForHostedPage();
    }

    private void showFloatingWindowsAfterHostedPage() {
        for (VirtualWindowController controller : floatingWindowControllers) {
            if (controller != null) {
                controller.showAfterHostedPage();
            }
        }
        if (minimizedWindowDock != null) {
            minimizedWindowDock.resume();
        }
        showLayoutOverlaysAfterHostedPage();
        scheduleLayoutLayerRestack();
    }

    /** Layout child chrome/dock are system overlays: hide them with full-screen pages. */
    private void hideLayoutOverlaysForHostedPage() {
        for (LayoutSlotSession session : layoutSessions.values()) {
            if (session != null && session.host != null) {
                session.host.hideOverlaysForHostedPage();
            }
        }
    }

    private void showLayoutOverlaysAfterHostedPage() {
        if (efficientLayoutController != null && efficientLayoutController.isShowing()) {
            // The 高效布局 page is itself a system overlay; keep slot chrome hidden.
            return;
        }
        for (LayoutSlotSession session : layoutSessions.values()) {
            if (session != null && session.host != null) {
                session.host.showOverlaysAfterHostedPage();
            }
        }
    }

    /**
     * Rebuilds the minimised-window dock: one icon per minimised floating window,
     * stacked on the screen edge opposite the floating ball and vertically centred.
     * The icons are removed from the dock when their window is restored or closed.
     */
    private void refreshMinimizedWindowDock() {
        if (activityDestroyed) {
            return;
        }
        minimizedWindowDockControllers.clear();
        List<MinimizedWindowDock.Item> items = new ArrayList<>();
        for (VirtualWindowController controller : floatingWindowControllers) {
            if (controller == null || !controller.isShowing() || !controller.isMinimized()) {
                continue;
            }
            LauncherApp app = controller.currentApp();
            if (app == null) {
                continue;
            }
            items.add(new MinimizedWindowDock.Item(app.packageName, app.icon));
            minimizedWindowDockControllers.add(controller);
        }
        if (minimizedWindowDock == null) {
            if (items.isEmpty()) {
                return;
            }
            minimizedWindowDock = new MinimizedWindowDock(new MinimizedWindowDock.Host() {
                @Override
                public Context context() {
                    return MainActivity.this;
                }

                @Override
                public WindowManager windowManager() {
                    return getWindowManager();
                }

                @Override
                public IBinder windowToken() {
                    View decor = getWindow().getDecorView();
                    return decor == null ? null : decor.getWindowToken();
                }

                @Override
                public int areaWidth() {
                    return getResources().getDisplayMetrics().widthPixels;
                }

                @Override
                public int areaHeight() {
                    return getResources().getDisplayMetrics().heightPixels;
                }

                @Override
                public int dp(float value) {
                    return MainActivity.this.dp(value);
                }

                @Override
                public boolean floatingBallOnRight() {
                    return isFloatingBallOnRightSide();
                }

                @Override
                public void onRestore(int index) {
                    VirtualWindowController controller =
                            index >= 0 && index < minimizedWindowDockControllers.size()
                                    ? minimizedWindowDockControllers.get(index) : null;
                    if (controller != null) {
                        controller.restoreFromMinimized();
                    }
                }
            });
        }
        minimizedWindowDock.setItems(items);
    }

    /**
     * Re-fits every floating window after the host display rotates or resizes, so a
     * maximised window keeps filling the new orientation instead of keeping the old
     * pixel rectangle.
     */
    private void refreshFloatingWindowBounds() {
        for (VirtualWindowController controller : floatingWindowControllers) {
            if (controller != null) {
                controller.onHostAreaChanged();
            }
        }
    }

    private void raiseMinimizedWindowDock() {
        MinimizedWindowDock dock = minimizedWindowDock;
        if (dock != null) {
            // Never detach the dock from inside its own tap handling.
            mainHandler.post(dock::raise);
        }
    }

    /** True while the floating ball sits on the right half of the screen. */
    private boolean isFloatingBallOnRightSide() {
        if (floatingBallController != null && floatingBallEnabled) {
            Rect ball = floatingBallController.ballScreenRect();
            if (ball != null && !ball.isEmpty()) {
                return ball.centerX() >= getResources().getDisplayMetrics().widthPixels / 2;
            }
        }
        float[] saved = settingsStore == null ? null : settingsStore.loadFloatingBallPosition();
        return saved == null || saved[0] >= 0.5f;
    }

    // -------------------------------------------------------- window switcher

    /** Alt-Tab: the first press opens the page, later presses cycle the selection. */
    private void onWindowSwitcherShortcut() {
        if (windowSwitcherShown) {
            advanceWindowSwitcher();
        } else {
            showWindowSwitcher();
        }
    }

    private void showWindowSwitcher() {
        if (activityDestroyed || windowSwitcherShown) {
            return;
        }
        List<FloatingWindowSwitcherView.Item> items = collectWindowSwitcherItems();
        if (items.isEmpty()) {
            OneStepToast.makeText(this, "没有运行中的小窗", Toast.LENGTH_SHORT).show();
            return;
        }
        windowSwitcherHoldKey = firstKeyOf(lastShortcutKeySpec);
        windowSwitcherSelection = initialWindowSwitcherSelection();
        if (windowSwitcherView == null) {
            windowSwitcherView = new FloatingWindowSwitcherView(this);
            windowSwitcherView.setCallbacks(new FloatingWindowSwitcherView.Callbacks() {
                @Override
                public void onSelect(int index) {
                    commitWindowSwitcher(index);
                }

                @Override
                public void onCloseWindow(int index) {
                    closeWindowFromSwitcher(index);
                }
            });
        }
        windowSwitcherView.setItems(items, windowSwitcherSelection);
        windowSwitcherView.setVisibility(View.VISIBLE);
        if (!attachWindowSwitcher()) {
            windowSwitcherWindows.clear();
            return;
        }
        windowSwitcherShown = true;
        captureWindowSwitcherPreviews();
        scheduleWindowSwitcherTimeout();
        Log.d(TAG, "show window switcher windows=" + items.size()
                + " hold=" + windowSwitcherHoldKey);
    }

    private boolean attachWindowSwitcher() {
        int width = getResources().getDisplayMetrics().widthPixels;
        int height = getResources().getDisplayMetrics().heightPixels;
        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                width, height,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                        | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.START;
        params.setTitle("OneStep window switcher");
        WindowManager manager = getWindowManager();
        try {
            manager.addView(windowSwitcherView, params);
            return true;
        } catch (RuntimeException e) {
            Log.w(TAG, "Window switcher overlay failed: "
                    + e.getClass().getSimpleName());
        }
        params.token = getWindow().getDecorView().getWindowToken();
        params.type = WindowManager.LayoutParams.TYPE_APPLICATION_PANEL;
        try {
            manager.addView(windowSwitcherView, params);
            return true;
        } catch (RuntimeException e) {
            Log.w(TAG, "Window switcher panel failed: "
                    + e.getClass().getSimpleName());
            return false;
        }
    }

    private void hideWindowSwitcher() {
        if (windowSwitcherTimeout != null) {
            mainHandler.removeCallbacks(windowSwitcherTimeout);
            windowSwitcherTimeout = null;
        }
        windowSwitcherShown = false;
        windowSwitcherGeneration++;
        windowSwitcherWindows.clear();
        windowSwitcherHoldKey = null;
        if (windowSwitcherView == null) {
            return;
        }
        try {
            getWindowManager().removeViewImmediate(windowSwitcherView);
        } catch (RuntimeException e) {
            Log.w(TAG, "Remove window switcher failed: "
                    + e.getClass().getSimpleName());
        }
        windowSwitcherView.releaseBitmaps();
        windowSwitcherView.setVisibility(View.GONE);
    }

    private void advanceWindowSwitcher() {
        if (windowSwitcherWindows.isEmpty()) {
            hideWindowSwitcher();
            return;
        }
        windowSwitcherSelection =
                (windowSwitcherSelection + 1) % windowSwitcherWindows.size();
        if (windowSwitcherView != null) {
            windowSwitcherView.setSelected(windowSwitcherSelection);
        }
        scheduleWindowSwitcherTimeout();
    }

    /** Opens the selected window on top and closes the page (key release or tap). */
    private void commitWindowSwitcher(int index) {
        VirtualWindowController target = index >= 0 && index < windowSwitcherWindows.size()
                ? windowSwitcherWindows.get(index) : null;
        hideWindowSwitcher();
        if (target != null && target.isShowing()) {
            noteFloatingWindowUsed(target.currentInstanceKey());
            target.activate();
            scheduleLayoutLayerRestack();
        }
    }

    /** The close button on a card: closes that floating window, page stays open. */
    private void closeWindowFromSwitcher(int index) {
        if (index < 0 || index >= windowSwitcherWindows.size()) {
            return;
        }
        VirtualWindowController controller = windowSwitcherWindows.get(index);
        String closingInstance = controller.currentInstanceKey();
        if (!TextUtils.isEmpty(closingInstance)) {
            floatingWindowMru.remove(closingInstance);
        }
        controller.closeWindow(true, true);
        if (!windowSwitcherShown) {
            return;
        }
        List<FloatingWindowSwitcherView.Item> items = collectWindowSwitcherItems();
        if (items.isEmpty()) {
            hideWindowSwitcher();
            return;
        }
        if (windowSwitcherSelection >= items.size()) {
            windowSwitcherSelection = items.size() - 1;
        }
        windowSwitcherView.setItems(items, windowSwitcherSelection);
        captureWindowSwitcherPreviews();
        scheduleWindowSwitcherTimeout();
    }

    private List<FloatingWindowSwitcherView.Item> collectWindowSwitcherItems() {
        windowSwitcherWindows.clear();
        List<VirtualWindowController> controllers = new ArrayList<>();
        for (VirtualWindowController controller : floatingWindowControllers) {
            if (controller != null && controller.isShowing()
                    && controller.currentApp() != null) {
                controllers.add(controller);
            }
        }
        // The window picked last time comes first; the stable sort keeps slot order for
        // windows that were never switched to.
        Collections.sort(controllers, (first, second) -> Integer.compare(
                floatingWindowMruPosition(first.currentInstanceKey()),
                floatingWindowMruPosition(second.currentInstanceKey())));
        List<FloatingWindowSwitcherView.Item> items = new ArrayList<>();
        for (VirtualWindowController controller : controllers) {
            LauncherApp app = controller.currentApp();
            String label = TextUtils.isEmpty(app.label) ? app.packageName : app.label;
            items.add(new FloatingWindowSwitcherView.Item(app.icon, label,
                    controller.isMinimized()));
            windowSwitcherWindows.add(controller);
        }
        return items;
    }

    private int initialWindowSwitcherSelection() {
        // Card 0 is where the last switch landed; start on the window before it so a
        // single Alt-Tab flips between the two most recent windows.
        return windowSwitcherWindows.size() > 1 ? 1 : 0;
    }

    private void captureWindowSwitcherPreviews() {
        final int generation = ++windowSwitcherGeneration;
        for (int i = 0; i < windowSwitcherWindows.size(); i++) {
            final int index = i;
            windowSwitcherWindows.get(i).capturePreview(mainHandler, bitmap -> {
                if (windowSwitcherShown && generation == windowSwitcherGeneration
                        && windowSwitcherView != null
                        && index < windowSwitcherView.itemCount()) {
                    windowSwitcherView.setPreview(index, bitmap);
                } else if (bitmap != null && !bitmap.isRecycled()) {
                    bitmap.recycle();
                }
            });
        }
    }

    private void scheduleWindowSwitcherTimeout() {
        if (windowSwitcherTimeout != null) {
            mainHandler.removeCallbacks(windowSwitcherTimeout);
        }
        windowSwitcherTimeout = () -> {
            windowSwitcherTimeout = null;
            // A lost key release must not leave the page stuck on screen.
            if (windowSwitcherShown) {
                hideWindowSwitcher();
            }
        };
        mainHandler.postDelayed(windowSwitcherTimeout, 20000L);
    }

    /** Any key release reaches here; the page commits when its first key is released. */
    private void onShortcutKeyReleased(String keySpec) {
        if (!windowSwitcherShown || windowSwitcherHoldKey == null) {
            return;
        }
        if (windowSwitcherHoldKey.equals(keySpec)) {
            commitWindowSwitcher(windowSwitcherSelection);
        }
    }

    /** First token of a normalized key spec: the key the user holds down. */
    private static String firstKeyOf(String keySpec) {
        String normalized = KeyShortcut.normalizeKey(keySpec);
        if (TextUtils.isEmpty(normalized)) {
            return null;
        }
        int separator = normalized.indexOf('+');
        return separator < 0 ? normalized : normalized.substring(0, separator);
    }

    private static boolean isScreenOcrPagePackage(String packageName) {
        return "com.coloros.colordirectservice".equals(packageName)
                || "com.coloros.smartsidebar".equals(packageName);
    }

    private void lowerFloatingWindowsForOcrPage() {
        if (floatingWindowsLoweredForOcr || !hasShowingFloatingWindow()) {
            return;
        }
        floatingWindowsLoweredForOcr = true;
        hideFloatingWindowsForHostedPage();
    }

    private void restoreFloatingWindowsAfterOcrPage() {
        screenOcrTriggerPending = false;
        mainHandler.removeCallbacks(screenOcrPageHideRunnable);
        if (!floatingWindowsLoweredForOcr) {
            return;
        }
        floatingWindowsLoweredForOcr = false;
        showFloatingWindowsAfterHostedPage();
    }

    /**
     * After OCR is requested the page opens shortly; OneStep pausing means it took over.
     * Hiding here keeps the windows in the OCR capture but off the result page.
     */
    private final Runnable screenOcrPageHideRunnable = () -> {
        if (screenOcrTriggerPending && !activityResumed) {
            lowerFloatingWindowsForOcrPage();
        }
    };

    /** Routes Back to the last-touched floating window, then to any other one. */
    private boolean sendBackToFloatingWindow() {
        VirtualWindowController focused = null;
        int focusedIndex = focusedFloatingSlot - FLOATING_SLOT;
        if (focusedIndex >= 0 && focusedIndex < floatingWindowControllers.length) {
            focused = floatingWindowControllers[focusedIndex];
        }
        if (focused != null && focused.isShowing() && !focused.isMinimized()
                && focused.sendBackToHostedApp()) {
            return true;
        }
        for (VirtualWindowController controller : floatingWindowControllers) {
            if (controller != null && controller != focused && controller.isShowing()
                    && !controller.isMinimized() && controller.sendBackToHostedApp()) {
                return true;
            }
        }
        return false;
    }

    /**
     * Minimised floating-window action: hand the app over to an empty side slot. The
     * existing task is moved to the slot display so the app keeps its current page state.
     */
    private void placeFloatingWindowInSideSlot(LauncherApp targetApp) {
        if (activityDestroyed || targetApp == null) {
            return;
        }
        VirtualWindowController controller = findFloatingWindow(targetApp);
        if (controller == null) {
            return;
        }
        int floatingSlot = findFloatingWindowSlot(targetApp);
        LauncherApp app = floatingSlot >= 0 ? windowApps[floatingSlot] : null;
        if (app == null) {
            app = controller.currentApp();
        }
        if (app == null) {
            app = targetApp;
        }
        int slot = findEmptySideSlot();
        if (app == null || slot < 0) {
            OneStepToast.makeText(this, "没有空闲的侧边窗口", Toast.LENGTH_SHORT).show();
            return;
        }
        final LauncherApp movedApp = app;
        final int targetSlot = slot;
        EmbeddedAppHost floatingHost = floatingSlot >= 0 && floatingSlot < SLOT_CAPACITY
                ? embeddedHosts[floatingSlot] : null;
        if (floatingHost instanceof RootVirtualDisplayHost) {
            ((RootVirtualDisplayHost) floatingHost).requestHostedTaskId(taskId -> {
                if (activityDestroyed) {
                    return;
                }
                if (taskId > 0 && canMoveFloatingIntoSideSlot(targetSlot, movedApp)
                        && embeddedHosts[targetSlot] instanceof RootVirtualDisplayHost) {
                    moveFloatingIntoSideSlotWithTask(controller, movedApp, targetSlot, taskId);
                } else {
                    legacyPlaceFloatingWindowInSideSlot(controller, movedApp, targetSlot);
                }
            });
            return;
        }
        legacyPlaceFloatingWindowInSideSlot(controller, movedApp, targetSlot);
    }

    private boolean canMoveFloatingIntoSideSlot(int slot, LauncherApp app) {
        return app != null && slot >= 0 && slot < MAX_WINDOWS
                && windowApps[slot] == null && !embeddedSlotClosing[slot]
                && !isMainPaneSlot(slot) && !isLayoutSlot(slot);
    }

    private void moveFloatingIntoSideSlotWithTask(VirtualWindowController controller,
                                                  LauncherApp movedApp, int targetSlot,
                                                  int taskId) {
        if (activityDestroyed || controller == null || movedApp == null) {
            return;
        }
        routedLaunchIntents.put(movedApp.instanceKey(),
                createAdoptTaskIntent(taskId, false));
        pendingTaskAdoption = new PendingTaskAdoption(movedApp.instanceKey(), targetSlot,
                () -> {
                    if (activityDestroyed) {
                        return;
                    }
                    controller.closeWindow(true);
                    applyWindowLayout(false);
                    scheduleHostedDisplayFocus("floating window moved to side slot");
                },
                () -> {
                    if (activityDestroyed) {
                        return;
                    }
                    routedLaunchIntents.remove(movedApp.instanceKey());
                    clearSlotAfterFailedAdopt(targetSlot, movedApp);
                });
        startAppInSlot(targetSlot, movedApp);
        applyWindowLayout(false);
    }

    private void legacyPlaceFloatingWindowInSideSlot(VirtualWindowController controller,
                                                     LauncherApp movedApp, int targetSlot) {
        controller.closeWindowForMove(() -> {
            if (activityDestroyed) {
                return;
            }
            startAppInSlot(targetSlot, movedApp);
            applyWindowLayout(false);
            scheduleHostedDisplayFocus("floating window moved to side slot");
        });
    }

    private void clearSlotAfterFailedAdopt(int slot, LauncherApp app) {
        if (activityDestroyed || slot < 0 || slot >= MAX_WINDOWS || app == null
                || windowApps[slot] != app || embeddedSlotClosing[slot]) {
            return;
        }
        windowApps[slot] = null;
        embeddedSyncGenerations[slot]++;
        EmbeddedAppHost host = embeddedHosts[slot];
        if (host instanceof RootVirtualDisplayHost) {
            ((RootVirtualDisplayHost) host).invalidateTaskResolution();
        }
        if (windowViews[slot] != null) {
            windowViews[slot].setLiveAppVisible(false);
        }
        renderWindows();
        applyWindowLayout(false);
    }

    private void restoreSlotAfterTaskMoveFailure(int slot, LauncherApp app) {
        if (activityDestroyed || app == null || slot < 0 || slot >= MAX_WINDOWS) {
            return;
        }
        routedLaunchIntents.remove(app.instanceKey());
        if (windowApps[slot] == null && !embeddedSlotClosing[slot]) {
            startAppInSlot(slot, app);
            applyWindowLayout(false);
            scheduleHostedDisplayFocus("restored app after failed transfer");
        }
    }

    private void onHostedTaskAdopted(int slot, LauncherApp app, int taskId, boolean success) {
        PendingTaskAdoption pending = pendingTaskAdoption;
        if (pending == null || app == null
                || !TextUtils.equals(pending.instanceKey, app.instanceKey())
                || pending.targetSlot != slot) {
            return;
        }
        pendingTaskAdoption = null;
        Runnable action = success ? pending.onSuccess : pending.onFailure;
        if (action != null) {
            action.run();
        }
    }

    /**
     * Releases the slot window's UI without removing its task: the task is about to be
     * adopted by another host (the floating window) so it must stay alive on this
     * display until the move completes.
     */
    private void detachSlotForTaskMove(int slot, LauncherApp app, Runnable completion) {
        if (activityDestroyed || slot < 0 || slot >= MAX_WINDOWS || app == null
                || windowApps[slot] != app || embeddedSlotClosing[slot]) {
            if (completion != null && !activityDestroyed) {
                completion.run();
            }
            return;
        }
        embeddedSlotClosing[slot] = true;
        embeddedSyncGenerations[slot]++;
        EmbeddedAppHost host = embeddedHosts[slot];
        OneStepWindowView windowView = windowViews[slot];
        int direction = getSideDismissDirection();
        windowView.animate().cancel();
        windowView.setElevation(0f);
        windowView.setTranslationZ(0f);
        windowView.setZ(0f);
        if (activeMainSlot >= 0 && activeMainSlot < MAX_WINDOWS
                && windowViews[activeMainSlot] != null) {
            windowViews[activeMainSlot].bringToFront();
        }
        ViewPropertyAnimator animator = windowView.animate()
                .alpha(0.18f)
                .setDuration(SIDE_DISMISS_SETTLE_MS)
                .setInterpolator(new AccelerateDecelerateInterpolator());
        if (verticalWindowLayout) {
            animator.translationY(windowView.getHeight() + dp(24));
        } else {
            animator.translationX(direction * (windowView.getWidth() + dp(24)));
        }
        animator.start();
        long dismissStartedUptime = SystemClock.uptimeMillis();
        finishDismissedSlotAfterAnimation(slot, app, host, windowView,
                dismissStartedUptime, true, completion);
    }

    private void convertSlotToFloatingWithTask(int slot, LauncherApp app, int taskId,
                                               boolean mainSlot) {
        if (activityDestroyed || slot < 0 || slot >= MAX_WINDOWS || app == null
                || windowApps[slot] != app || embeddedSlotClosing[slot]) {
            return;
        }
        detachSlotForTaskMove(slot, app, () -> {
            if (activityDestroyed) {
                return;
            }
            routedLaunchIntents.put(app.instanceKey(),
                    createAdoptTaskIntent(taskId, false));
            if (!showFloatingApp(app, false)) {
                routedLaunchIntents.remove(app.instanceKey());
                restoreSlotAfterTaskMoveFailure(slot, app);
                return;
            }
            int targetFloatingSlot = findFloatingWindowSlot(app);
            pendingTaskAdoption = new PendingTaskAdoption(app.instanceKey(), targetFloatingSlot,
                    () -> {
                        if (activityDestroyed) {
                            return;
                        }
                        if (mainSlot) {
                            placeDesktopAfterMainWindowized(slot);
                        }
                    },
                    () -> {
                        if (activityDestroyed) {
                            return;
                        }
                        routedLaunchIntents.remove(app.instanceKey());
                        VirtualWindowController floating = findFloatingWindow(app);
                        if (floating != null) {
                            floating.closeWindow(false);
                        }
                        restoreSlotAfterTaskMoveFailure(slot, app);
                    });
        });
    }

    /** Swipe opposite to the dismiss direction on a side window. */
    private boolean movedPastSideFloatingThreshold(float dx, float dy) {
        int threshold = dp(SIDE_DISMISS_DISTANCE_DP);
        if (verticalWindowLayout) {
            return dy < 0 && Math.abs(dy) >= threshold && Math.abs(dy) > Math.abs(dx) * 0.85f;
        }
        int direction = -getSideDismissDirection();
        return dx * direction > 0 && Math.abs(dx) >= threshold
                && Math.abs(dx) > Math.abs(dy) * 0.85f;
    }

    /**
     * Opposing swipe on a side window: release the slot and move its app into the
     * Windows-style floating window while keeping the same task alive.
     */
    private void openSideWindowAsFloating(int slot) {
        if (activityDestroyed || slot < 0 || slot >= MAX_WINDOWS || isMainPaneSlot(slot)
                || embeddedSlotClosing[slot]) {
            return;
        }
        if (isLayoutSlot(slot)) {
            // 反方向划出: layouts do not support re-opening as floating windows.
            OneStepToast.makeText(this, "高效布局不支持此操作", Toast.LENGTH_SHORT).show();
            if (windowViews[slot] != null) {
                settleSideWindowBack(windowViews[slot]);
            }
            return;
        }
        LauncherApp app = windowApps[slot];
        if (app == null || isDesktopHomeSlot(slot) || isInternalSettingsSlot(slot)
                || !(embeddedHosts[slot] instanceof RootVirtualDisplayHost)) {
            return;
        }
        RootVirtualDisplayHost sourceHost =
                (RootVirtualDisplayHost) embeddedHosts[slot];
        sourceHost.requestHostedTaskId(taskId -> {
            if (activityDestroyed || windowApps[slot] != app || embeddedSlotClosing[slot]) {
                return;
            }
            if (taskId > 0) {
                convertSlotToFloatingWithTask(slot, app, taskId, false);
            } else {
                legacyOpenSideWindowAsFloating(slot, app);
            }
        });
    }

    private void legacyOpenSideWindowAsFloating(int slot, LauncherApp app) {
        dismissAppWindow(slot, false, false, true, () -> {
            if (activityDestroyed) {
                return;
            }
            if (!showFloatingApp(app, false)) {
                int fallbackSlot = findEmptySideSlot();
                if (fallbackSlot >= 0) {
                    startAppInSlot(fallbackSlot, app);
                }
            }
        });
    }

    /**
     * Shortcut 右Ctrl+W: hand the main slot's app over to the Windows-style floating
     * window while moving its existing task to the floating display.
     */
    private void openMainSlotAsFloating() {
        final int slot = activeMainSlot;
        if (isLayoutSlot(slot)) {
            OneStepToast.makeText(this, "高效布局不支持此操作", Toast.LENGTH_SHORT).show();
            return;
        }
        if (activityDestroyed || slot < 0 || slot >= MAX_WINDOWS || embeddedSlotClosing[slot]
                || isDisplayedMainDesktopSlot(slot) || isInternalSettingsSlot(slot)) {
            OneStepToast.makeText(this, "主窗口没有可窗口化的应用",
                    Toast.LENGTH_SHORT).show();
            return;
        }
        final LauncherApp app = windowApps[slot];
        if (app == null || isSelectedBuiltInDesktop(app)
                || !(embeddedHosts[slot] instanceof RootVirtualDisplayHost)) {
            OneStepToast.makeText(this, "主窗口没有可窗口化的应用",
                    Toast.LENGTH_SHORT).show();
            return;
        }
        RootVirtualDisplayHost sourceHost =
                (RootVirtualDisplayHost) embeddedHosts[slot];
        sourceHost.requestHostedTaskId(taskId -> {
            if (activityDestroyed || activeMainSlot != slot || windowApps[slot] != app
                    || embeddedSlotClosing[slot]) {
                return;
            }
            if (taskId > 0) {
                convertSlotToFloatingWithTask(slot, app, taskId, true);
            } else {
                legacyOpenMainSlotAsFloating(slot, app);
            }
        });
    }

    private void legacyOpenMainSlotAsFloating(int slot, LauncherApp app) {
        dismissAppWindow(slot, true, false, true, () -> {
            if (activityDestroyed) {
                return;
            }
            if (!showFloatingApp(app, false)) {
                int fallbackSlot = findEmptySideSlot();
                if (fallbackSlot >= 0) {
                    startAppInSlot(fallbackSlot, app);
                }
            }
            placeDesktopAfterMainWindowized(slot);
        });
    }

    /**
     * After the main slot's app moved into the floating window, the freed slot becomes
     * a side slot and a slot that already runs the built-in desktop is swapped into the
     * main pane. When no slot holds the desktop, it is started in the freed slot.
     */
    private void placeDesktopAfterMainWindowized(int freedSlot) {
        if (activityDestroyed || freedSlot < 0 || freedSlot >= MAX_WINDOWS
                || windowApps[freedSlot] != null || embeddedSlotClosing[freedSlot]) {
            return;
        }
        int desktopSlot = findDesktopAppSlot();
        if (desktopSlot >= 0 && desktopSlot != freedSlot) {
            mainSlotSwitchKeepSideEdge = true;
            switchMainSlot(desktopSlot, true);
            return;
        }
        ensureDesktopAfterKill(freedSlot);
    }

    /** True when the app is the built-in desktop chosen in the OneStep settings. */
    private boolean isSelectedBuiltInDesktop(LauncherApp app) {
        return !oneStepDesktopSelected && builtInDesktopApp != null
                && builtInDesktopApp.isSameInstance(app);
    }

    /**
     * Shortcut 右Ctrl+Enter: opens the note window, or toggles it between the full window
     * and the minimised edge chip.
     */
    private void toggleNoteWindow() {
        if (activityDestroyed) {
            return;
        }
        VirtualWindowController controller = findFloatingWindow(NOTE_APP_PACKAGE);
        if (controller != null) {
            if (controller.isMinimized()) {
                controller.restoreFromMinimized();
            } else {
                controller.minimize();
            }
            return;
        }
        if (showFloatingApp(NOTE_APP_PACKAGE, true)) {
            return;
        }
        openNoteAppFloatingWindow();
    }

    /**
     * Floating-ball 记笔记: starts the note app as a freeform window on the HDMI
     * display, mirroring {@code am start ... --windowingMode 100} from a shell.
     */
    private void openNoteAppFloatingWindow() {
        if (activityDestroyed || exitOneStepPending) {
            return;
        }
        ComponentName launchComponent = resolveNoteAppComponent();
        if (launchComponent == null) {
            OneStepToast.makeText(this, "未安装 Obsidian，无法记笔记",
                    Toast.LENGTH_SHORT).show();
            return;
        }
        Integer hdmiDisplayId = ExtDisplayUtil.getHdmiDisplayId(getApplicationContext());
        int displayId = hdmiDisplayId != null ? hdmiDisplayId : Display.DEFAULT_DISPLAY;
        if (launchNoteAppWithBounds(launchComponent, displayId,
                resolveNoteWindowBounds(displayId))) {
            return;
        }
        // Fall back to the shell launch: the OEM freeform window then gets its
        // default size instead of the configured bounds.
        String command = "am start -W -n " + launchComponent.flattenToShortString()
                + " -c android.intent.category.LAUNCHER"
                + " -a android.intent.action.MAIN"
                + " -p " + NOTE_APP_PACKAGE
                + " -f 0x10000000"
                + " --display " + displayId
                + " --windowingMode " + NOTE_FLOATING_WINDOWING_MODE;
        mediaRootExecutor.execute(() -> {
            ShellCommandResult result = runMainPrivilegedCommand(
                    command, "open note app floating window", false);
            if (!result.isSuccess()) {
                // The persistent su shell can be mid-restart (or have just exited)
                // when the control is tapped; am start is idempotent, so retry once.
                result = runMainPrivilegedCommand(
                        command, "retry open note app floating window", true);
            }
            if (result.isSuccess()) {
                return;
            }
            int exitCode = result.exitCode;
            mainHandler.post(() -> {
                if (!activityDestroyed) {
                    Log.w(TAG, "open note app floating window failed: exit=" + exitCode);
                    OneStepToast.makeText(MainActivity.this, "打开 Obsidian 浮窗失败",
                            Toast.LENGTH_SHORT).show();
                }
            });
        });
    }

    /** 记笔记 window bounds in display pixels, derived from the configured ratios. */
    private Rect resolveNoteWindowBounds(int displayId) {
        Display display = ExtDisplayUtil.getDisplayObj(getApplicationContext(), displayId);
        Point size = new Point();
        if (display != null) {
            display.getRealSize(size);
        }
        if (size.x <= 0 || size.y <= 0) {
            size.set(getResources().getDisplayMetrics().widthPixels,
                    getResources().getDisplayMetrics().heightPixels);
        }
        int width = Math.max(1, Math.round(size.x * NOTE_WINDOW_WIDTH_RATIO));
        int height = Math.max(1, Math.round(size.y * NOTE_WINDOW_HEIGHT_RATIO));
        int left = Math.round(size.x * NOTE_WINDOW_CENTER_X_RATIO - width / 2f);
        int top = Math.round(size.y * NOTE_WINDOW_CENTER_Y_RATIO - height / 2f);
        left = Math.max(0, Math.min(size.x - width, left));
        top = Math.max(0, Math.min(size.y - height, top));
        return new Rect(left, top, left + width, top + height);
    }

    /**
     * Launches the note app into a freeform window of the given bounds. Returns false
     * when the platform refuses the hidden freeform windowing mode, in which case the
     * caller falls back to the shell launch.
     */
    private boolean launchNoteAppWithBounds(ComponentName component, int displayId,
                                            Rect bounds) {
        try {
            Intent intent = new Intent(Intent.ACTION_MAIN)
                    .addCategory(Intent.CATEGORY_LAUNCHER)
                    .setComponent(component)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ActivityOptions options = ActivityOptions.makeBasic();
            options.setLaunchDisplayId(displayId);
            options.setLaunchBounds(bounds);
            try {
                java.lang.reflect.Method setWindowingMode = ActivityOptions.class
                        .getMethod("setLaunchWindowingMode", int.class);
                setWindowingMode.invoke(options, NOTE_FLOATING_WINDOWING_MODE);
            } catch (ReflectiveOperationException | SecurityException e) {
                Log.w(TAG, "Freeform windowing mode unavailable for note launch", e);
                return false;
            }
            startActivity(intent, options.toBundle());
            Log.i(TAG, "Note floating window launched: display=" + displayId
                    + " bounds=" + bounds.toShortString());
            return true;
        } catch (RuntimeException e) {
            Log.w(TAG, "In-app note launch rejected, falling back to shell", e);
            return false;
        }
    }

    /** Obsidian's launcher component, or null when the app is not installed. */
    private ComponentName resolveNoteAppComponent() {
        PackageManager packageManager = getPackageManager();
        try {
            packageManager.getApplicationInfo(
                    NOTE_APP_PACKAGE, PackageManager.MATCH_DISABLED_COMPONENTS);
        } catch (PackageManager.NameNotFoundException | RuntimeException e) {
            return null;
        }
        Intent launchIntent = packageManager.getLaunchIntentForPackage(NOTE_APP_PACKAGE);
        ComponentName component = launchIntent == null ? null : launchIntent.getComponent();
        return component != null
                ? component : new ComponentName(NOTE_APP_PACKAGE, NOTE_APP_ACTIVITY);
    }

    private List<TaskManagerDialog.Entry> resolveRunningTaskEntries(
            List<String> packages, List<LauncherApp> launcherSnapshot,
            Set<String> excludedPackages, List<LauncherApp> slotApps,
            Set<String> slotPackages,
            Map<String, List<RunningActivityCatalog.ActivityEntry>> activitiesByPackage) {
        List<TaskManagerDialog.Entry> entries = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (String packageName : packages) {
            if (TextUtils.isEmpty(packageName) || excludedPackages.contains(packageName)
                    || !seen.add(packageName)) {
                continue;
            }
            LauncherApp app = findLauncherAppByPackage(packageName, launcherSnapshot);
            if (app == null || app.isHomeEntry() || app.isUnlistedEntry()) {
                continue;
            }
            entries.add(new TaskManagerDialog.Entry(app,
                    resolveTaskManagerActivities(packageName, activitiesByPackage),
                    slotPackages.contains(packageName), true));
        }
        for (LauncherApp slotApp : slotApps) {
            if (slotApp == null || TextUtils.isEmpty(slotApp.packageName)
                    || excludedPackages.contains(slotApp.packageName)
                    || !seen.add(slotApp.packageName)) {
                continue;
            }
            entries.add(new TaskManagerDialog.Entry(slotApp,
                    resolveTaskManagerActivities(slotApp.packageName, activitiesByPackage),
                    true, false));
        }
        return entries;
    }

    private List<TaskManagerDialog.ActivityEntry> resolveTaskManagerActivities(
            String packageName,
            Map<String, List<RunningActivityCatalog.ActivityEntry>> activitiesByPackage) {
        List<TaskManagerDialog.ActivityEntry> result = new ArrayList<>();
        if (TextUtils.isEmpty(packageName) || activitiesByPackage == null
                || activitiesByPackage.isEmpty()) {
            return result;
        }
        List<RunningActivityCatalog.ActivityEntry> activities =
                activitiesByPackage.get(packageName);
        if (activities == null) {
            return result;
        }
        PackageManager packageManager = getPackageManager();
        for (RunningActivityCatalog.ActivityEntry activity : activities) {
            String label = "";
            try {
                ActivityInfo info = packageManager.getActivityInfo(
                        new ComponentName(packageName, activity.className),
                        PackageManager.MATCH_DISABLED_COMPONENTS);
                CharSequence loaded = info.loadLabel(packageManager);
                if (loaded != null) {
                    label = loaded.toString().trim();
                }
            } catch (PackageManager.NameNotFoundException | RuntimeException e) {
                // Fall back to the class name in the dialog.
            }
            result.add(new TaskManagerDialog.ActivityEntry(activity.className, label,
                    activity.taskId, activity.displayId));
        }
        return result;
    }

    private LauncherApp findLauncherAppByPackage(String packageName,
                                                 List<LauncherApp> launcherSnapshot) {
        LauncherApp fallback = null;
        for (LauncherApp app : launcherSnapshot) {
            if (app == null || !TextUtils.equals(packageName, app.packageName)) {
                continue;
            }
            if (app.isCurrentUser()) {
                return app;
            }
            if (fallback == null) {
                fallback = app;
            }
        }
        if (fallback != null) {
            return fallback;
        }
        if (launcherAppRepository == null) {
            return null;
        }
        LauncherApp resolved = launcherAppRepository.loadLauncherApp(packageName);
        if (resolved != null) {
            return resolved;
        }
        List<LauncherApp> apps = launcherAppRepository.loadLauncherAppsForPackage(packageName);
        return apps.isEmpty() ? null : apps.get(0);
    }

    private void openTaskManagerApp(TaskManagerDialog.Entry entry) {
        if (activityDestroyed || entry == null) {
            return;
        }
        LauncherApp app = entry.app;
        int existingSlot = findSlot(app);
        if (existingSlot >= 0 && !embeddedSlotClosing[existingSlot]) {
            if (existingSlot != activeMainSlot) {
                switchMainSlot(existingSlot, true);
            } else {
                renderWindows();
                if (embeddedHosts[existingSlot] instanceof RootVirtualDisplayHost) {
                    syncEmbeddedSlot(existingSlot);
                }
            }
            return;
        }
        openAppFromUser(app);
    }

    /**
     * Opens one activity of a running app inside a OneStep slot. Apps already hosted in a
     * slot reuse that slot and start the requested activity there; other apps go through
     * normal slot placement with the activity routed to the embedded host.
     */
    private void openTaskManagerActivity(TaskManagerDialog.Entry entry,
                                         TaskManagerDialog.ActivityEntry activity) {
        if (activityDestroyed || entry == null || activity == null || entry.app == null
                || TextUtils.isEmpty(activity.className)) {
            return;
        }
        LauncherApp app = entry.app;
        if (!hasRootAccessForAppLaunch()) {
            showRootAuthorizationHintIfNeeded();
            return;
        }
        int existingSlot = findSlot(app);
        if (existingSlot >= 0) {
            if (embeddedSlotClosing[existingSlot]) {
                return;
            }
            // The activity already lives in this slot's own task; just bring the slot
            // forward instead of relaunching it standalone (which can make inner
            // activities finish immediately when their parent task is missing).
            int hostDisplayId = taskManagerSlotDisplayId(existingSlot);
            if (activity.displayId > 0 && hostDisplayId > 0
                    && activity.displayId == hostDisplayId) {
                if (existingSlot != activeMainSlot) {
                    switchMainSlot(existingSlot, true);
                } else {
                    renderWindows();
                }
                return;
            }
            if (isWindowAnimationRunning() || mainSlotSwitchPendingSlot >= 0
                    || mainContentReplacementPendingSlot >= 0
                    || pendingMainAppStartSlot >= 0 || pendingInternalSettingsSlot >= 0
                    || pendingDesktopHomeSlot >= 0) {
                return;
            }
            routedLaunchIntents.put(app.instanceKey(),
                    createTaskManagerActivityIntent(app, activity));
            if (existingSlot != activeMainSlot) {
                switchMainSlot(existingSlot, true);
            }
            startAppInSlot(existingSlot, app);
            return;
        }
        if (checkSlotOpenConflict(app)) {
            return;
        }
        routedLaunchIntents.put(app.instanceKey(),
                createTaskManagerActivityIntent(app, activity));
        addOrFocusApp(app);
    }

    private int taskManagerSlotDisplayId(int slot) {
        if (slot < 0 || slot >= MAX_WINDOWS) {
            return -1;
        }
        EmbeddedAppHost host = embeddedHosts[slot];
        return host instanceof RootVirtualDisplayHost
                ? ((RootVirtualDisplayHost) host).getDisplayId() : -1;
    }

    /**
     * Adopts the activity's existing task when its id is known so the whole back stack
     * moves into the slot intact. Launching a non-launcher activity directly starts it
     * without its parent state and many inner activities finish immediately; only fall
     * back to an explicit component launch when no task id is available.
     */
    private Intent createTaskManagerActivityIntent(LauncherApp app,
                                                   TaskManagerDialog.ActivityEntry activity) {
        if (activity.taskId > 0) {
            Intent adoptIntent = new Intent();
            adoptIntent.putExtra(CrossAppLaunchRoutingPolicy.EXTRA_ADOPT_EXISTING_TASK,
                    activity.taskId);
            return adoptIntent;
        }
        return new Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LAUNCHER)
                .setComponent(new ComponentName(app.packageName, activity.className))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                        | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
    }

    private static Intent createAdoptTaskIntent(int taskId, boolean fallbackLaunch) {
        Intent intent = new Intent();
        intent.putExtra(CrossAppLaunchRoutingPolicy.EXTRA_ADOPT_EXISTING_TASK, taskId);
        if (fallbackLaunch) {
            intent.putExtra(CrossAppLaunchRoutingPolicy.EXTRA_ADOPT_FALLBACK_LAUNCH, true);
        }
        return intent;
    }

    /** Queues a task-adopting launch for an app that still has a live background task. */
    private boolean queueExistingTaskAdoption(LauncherApp app) {
        if (app == null || app.isHomeEntry() || app.isUnlistedEntry() || app.isShortcutEntry()) {
            return false;
        }
        if (routedLaunchIntents.containsKey(app.instanceKey())) {
            return false;
        }
        int taskId = findExistingTaskIdForApp(app);
        if (taskId <= 0) {
            return false;
        }
        routedLaunchIntents.put(app.instanceKey(), createAdoptTaskIntent(taskId, true));
        Log.i(TAG, "Adopt existing task on app open: package=" + app.packageName
                + ", task=" + taskId);
        return true;
    }

    private int findExistingTaskIdForApp(LauncherApp app) {
        if (app == null || TextUtils.isEmpty(app.packageName)) {
            return -1;
        }
        ActivityManager activityManager = getSystemService(ActivityManager.class);
        if (activityManager == null) {
            return -1;
        }
        try {
            List<ActivityManager.RunningTaskInfo> runningTasks =
                    activityManager.getRunningTasks(RUNNING_TASK_QUERY_LIMIT);
            if (runningTasks != null) {
                for (ActivityManager.RunningTaskInfo task : runningTasks) {
                    int taskId = matchAppTaskId(app, task, true);
                    if (taskId > 0) {
                        return taskId;
                    }
                }
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "Query running tasks for open failed", e);
        }
        try {
            List<ActivityManager.RecentTaskInfo> recentTasks = activityManager.getRecentTasks(
                    RUNNING_TASK_QUERY_LIMIT, ActivityManager.RECENT_WITH_EXCLUDED);
            if (recentTasks != null) {
                for (ActivityManager.RecentTaskInfo task : recentTasks) {
                    int taskId = matchAppTaskId(app, task, false);
                    if (taskId > 0) {
                        return taskId;
                    }
                }
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "Query recent tasks for open failed", e);
        }
        return -1;
    }

    private int matchAppTaskId(LauncherApp app, Object taskInfo, boolean runningTask) {
        int taskId = readTaskId(taskInfo);
        if (taskId <= 0 || readTaskUserId(taskInfo) != app.userId()) {
            return -1;
        }
        if (taskInfo instanceof ActivityManager.RunningTaskInfo) {
            ActivityManager.RunningTaskInfo task = (ActivityManager.RunningTaskInfo) taskInfo;
            if (matchesAppPackage(app, task.baseIntent == null
                    ? null : task.baseIntent.getComponent())
                    || matchesAppPackage(app, task.baseActivity)
                    || matchesAppPackage(app, task.topActivity)) {
                return taskId;
            }
        } else if (taskInfo instanceof ActivityManager.RecentTaskInfo) {
            ActivityManager.RecentTaskInfo task = (ActivityManager.RecentTaskInfo) taskInfo;
            if (matchesAppPackage(app, task.baseIntent == null
                    ? null : task.baseIntent.getComponent())
                    || matchesAppPackage(app, task.origActivity)
                    || matchesAppPackage(app, task.baseActivity)
                    || matchesAppPackage(app, task.topActivity)) {
                return taskId;
            }
        }
        return -1;
    }

    private static boolean matchesAppPackage(LauncherApp app, ComponentName component) {
        return app != null && component != null
                && TextUtils.equals(app.packageName, component.getPackageName());
    }

    private void killTaskManagerApp(TaskManagerDialog.Entry entry,
                                    TaskManagerDialog.KillCallback callback) {
        if (entry == null || activityDestroyed) {
            callback.onFinished(false);
            return;
        }
        final String packageName = entry.app.packageName;
        final String label = entry.app.label;
        mediaRootExecutor.execute(() -> {
            ShellCommandResult result = runMainPrivilegedCommand(
                    "am force-stop " + mainShellQuote(packageName),
                    "force-stop running app " + packageName, true);
            mainHandler.post(() -> {
                boolean success = result.isSuccess();
                if (!activityDestroyed) {
                    OneStepToast.makeText(this, success ? "已杀死 " + label : "杀死失败：" + label,
                            Toast.LENGTH_SHORT).show();
                }
                callback.onFinished(success);
            });
        });
    }

    /**
     * Floating-ball 放入后台: send the active main app HOME so its task keeps running in
     * the background, then clear the slot and refill the main pane like a normal exit.
     */
    private void backgroundFloatingBallTarget() {
        if (activityDestroyed || exitOneStepPending || isWindowAnimationRunning()) {
            return;
        }
        final int slot = activeMainSlot;
        if (slot < 0 || slot >= MAX_WINDOWS) {
            return;
        }
        if (isLayoutSlot(slot)) {
            OneStepToast.makeText(this, "高效布局不支持放入后台", Toast.LENGTH_SHORT).show();
            return;
        }
        if (isDisplayedMainDesktopSlot(slot) || isInternalSettingsSlot(slot)) {
            OneStepToast.makeText(this, "当前主屏没有可放入后台的应用", Toast.LENGTH_SHORT).show();
            return;
        }
        LauncherApp app = windowApps[slot];
        if (app == null || app.isHomeEntry()) {
            OneStepToast.makeText(this, "当前主屏没有可放入后台的应用", Toast.LENGTH_SHORT).show();
            return;
        }
        Log.i(TAG, "background app: slot=" + slot + " app=" + app.packageName);
        backgroundAppWindow(slot, true, () -> {
            if (activityDestroyed) {
                return;
            }
            OneStepToast.makeText(this, "已放入后台", Toast.LENGTH_SHORT).show();
            if (activeMainSlot != slot) {
                return;
            }
            int desktopSlot = findDesktopAppSlot();
            if (desktopSlot >= 0 && desktopSlot != slot) {
                mainSlotSwitchKeepSideEdge = true;
                switchMainSlot(desktopSlot, true);
                return;
            }
            ensureDesktopAfterKill(slot);
        });
    }

    private void openNotificationFromPanel(
            MediaNotificationListenerService.NotificationSnapshot notification) {
        if (activityDestroyed || notification == null) {
            return;
        }
        // Tapping a notification consumes it, like the system notification shade.
        MediaNotificationListenerService.dismissNotification(notification.key);
        final String packageName = notification.packageName;
        final String appLabel = notification.appLabel;
        mediaRootExecutor.execute(() -> {
            LauncherApp app = findLauncherAppForPackage(packageName);
            mainHandler.post(() -> {
                if (activityDestroyed) {
                    return;
                }
                if (app == null) {
                    OneStepToast.makeText(MainActivity.this,
                            "无法在 OneStep 打开该应用：" + appLabel, Toast.LENGTH_SHORT).show();
                    return;
                }
                openAppFromUser(app);
            });
        });
    }

    /** Layout hosts resolve app entries through the same catalog as slots. */
    LauncherAppRepository launcherAppRepositoryForLayout() {
        return launcherAppRepository;
    }

    /** Resolves the exact app instance saved in an 高效布局 window (clone aware). */
    LauncherApp findLauncherAppForLayoutWindow(EfficientLayout.AppWindow window) {
        if (window == null || TextUtils.isEmpty(window.packageName)) {
            return null;
        }
        if (!TextUtils.isEmpty(window.instanceKey)) {
            LauncherApp found = findAppByInstanceKey(shortcutEntryApps, window.instanceKey);
            if (found != null) {
                return found;
            }
            found = findAppByInstanceKey(launcherApps, window.instanceKey);
            if (found != null) {
                return found;
            }
            found = findAppByInstanceKey(unlistedEntryApps, window.instanceKey);
            if (found != null) {
                return found;
            }
        }
        boolean shortcutComponent = window.componentKey != null
                && window.componentKey.contains(LauncherApp.SHORTCUT_ENTRY_CLASS_PREFIX);
        if (shortcutComponent) {
            loadShortcutEntryAppsBlocking();
            LauncherApp found = findAppByInstanceKey(shortcutEntryApps, window.instanceKey);
            if (found != null) {
                return found;
            }
            // Do not fall back to the host app's launcher activity: a stale shortcut
            // must not silently open the primary app instead.
            return null;
        }
        if (launcherAppRepository == null) {
            return null;
        }
        ComponentName component = null;
        if (!TextUtils.isEmpty(window.componentKey)) {
            component = ComponentName.unflattenFromString(window.componentKey);
        }
        return launcherAppRepository.loadLauncherApp(
                window.packageName, window.userId, component);
    }

    private static LauncherApp findAppByInstanceKey(List<LauncherApp> apps,
                                                    String instanceKey) {
        if (apps == null || TextUtils.isEmpty(instanceKey)) {
            return null;
        }
        for (LauncherApp app : apps) {
            if (app != null && instanceKey.equals(app.instanceKey())) {
                return app;
            }
        }
        return null;
    }

    private LauncherApp findLauncherAppForPackage(String packageName) {
        if (launcherAppRepository == null || TextUtils.isEmpty(packageName)) {
            return null;
        }
        LauncherApp app = launcherAppRepository.loadLauncherApp(packageName);
        if (app != null) {
            return app;
        }
        List<LauncherApp> apps = launcherAppRepository.loadLauncherAppsForPackage(packageName);
        return apps.isEmpty() ? null : apps.get(0);
    }

    /** Re-allows notification listener access after a swipe-away full exit. */
    private void restoreNotificationListenerAfterTaskExit() {
        if (!MediaNotificationListenerService.isRestoreListenerPending(this)) {
            return;
        }
        ComponentName component = MediaNotificationListenerService.getComponentName(this);
        mediaRootExecutor.execute(() -> {
            boolean restored = enableNotificationListenerWithShell(component);
            if (restored) {
                MediaNotificationListenerService.setRestoreListenerOnLaunch(this, false);
            }
            final boolean result = restored;
            mainHandler.post(() -> {
                if (!activityDestroyed && result) {
                    rebindNotificationListener(component);
                }
            });
        });
    }

    private void requestNotificationAccessForPanel() {
        if (activityDestroyed) {
            return;
        }
        ComponentName component = MediaNotificationListenerService.getComponentName(this);
        if (isNotificationListenerEnabled(component)) {
            if (MediaNotificationListenerService.isConnected()) {
                rebindNotificationListener(component);
            } else {
                forceBindNotificationListener(component);
            }
            return;
        }
        OneStepToast.makeText(this, "正在开启通知访问…", Toast.LENGTH_SHORT).show();
        mediaRootExecutor.execute(() -> {
            boolean enabled = enableNotificationListenerWithShell(component);
            mainHandler.post(() -> {
                if (activityDestroyed) {
                    return;
                }
                if (!enabled && !isNotificationListenerEnabled(component)) {
                    OneStepToast.makeText(this, "无法自动开启通知访问，请在系统设置中手动开启",
                            Toast.LENGTH_LONG).show();
                    try {
                        startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
                    } catch (RuntimeException ignored) {
                    }
                    return;
                }
                OneStepToast.makeText(this, "已开启通知访问", Toast.LENGTH_SHORT).show();
                rebindNotificationListener(component);
            });
        });
    }

    private void rebindNotificationListener(ComponentName component) {
        try {
            NotificationListenerService.requestRebind(component);
        } catch (RuntimeException ignored) {
        }
        if (floatingBallController != null) {
            floatingBallController.refreshNotificationPanel();
        }
        mainHandler.postDelayed(() -> {
            if (!activityDestroyed && floatingBallController != null) {
                floatingBallController.refreshNotificationPanel();
            }
        }, 800L);
    }

    private void rebindNotificationListenerIfEnabled() {
        ComponentName component = MediaNotificationListenerService.getComponentName(this);
        if (!isNotificationListenerEnabled(component)) {
            return;
        }
        if (!MediaNotificationListenerService.isConnected()) {
            // After a reboot or package update the listener can stay enabled yet
            // unbound. requestRebind() alone is ignored in that state, so force the
            // system to run its listener-enable pass once.
            if (!notificationListenerBindForcePending) {
                forceBindNotificationListener(component);
            }
            return;
        }
        try {
            NotificationListenerService.requestRebind(component);
        } catch (RuntimeException ignored) {
        }
    }

    private void forceBindNotificationListener(ComponentName component) {
        if (notificationListenerBindForcePending || activityDestroyed) {
            return;
        }
        notificationListenerBindForcePending = true;
        mediaRootExecutor.execute(() -> {
            enableNotificationListenerWithShell(component);
            mainHandler.post(() -> {
                notificationListenerBindForcePending = false;
                if (activityDestroyed) {
                    return;
                }
                rebindNotificationListener(component);
            });
        });
    }

    private boolean isNotificationListenerEnabled(ComponentName componentName) {
        String enabledListeners = Settings.Secure.getString(getContentResolver(),
                "enabled_notification_listeners");
        return isNotificationComponentListed(enabledListeners,
                componentName.flattenToString())
                || isNotificationComponentListed(enabledListeners,
                        componentName.flattenToShortString());
    }

    private boolean isNotificationComponentListed(String enabledListeners, String component) {
        if (TextUtils.isEmpty(enabledListeners) || TextUtils.isEmpty(component)) {
            return false;
        }
        String normalized = ":" + enabledListeners + ":";
        return normalized.contains(":" + component + ":");
    }

    private boolean enableNotificationListenerWithShell(ComponentName componentName) {
        String component = componentName.flattenToString();
        ShellCommandResult allowResult = runMainPrivilegedCommand(
                "cmd notification allow_listener " + mainShellQuote(component),
                "allow notification listener", true);
        if (allowResult.exitCode == 0) {
            return true;
        }
        ShellCommandResult currentResult = runMainPrivilegedCommand(
                "settings get secure enabled_notification_listeners",
                "read notification listeners", false);
        String current = currentResult.output == null ? "" : currentResult.output.trim();
        if (TextUtils.equals(current, "null")) {
            current = "";
        }
        if (isNotificationComponentListed(current, component)
                || isNotificationComponentListed(current,
                        componentName.flattenToShortString())) {
            return true;
        }
        String next = TextUtils.isEmpty(current) ? component : current + ":" + component;
        ShellCommandResult putResult = runMainPrivilegedCommand(
                "settings put secure enabled_notification_listeners " + mainShellQuote(next),
                "write notification listeners", true);
        return putResult.exitCode == 0;
    }

    /** Fires the ColorOS smart-sidebar 识屏 service through the Shizuku user service. */
    private void triggerScreenOcr() {
        // The OCR service captures the screen itself, so the floating windows must stay
        // visible until the result page takes over. Hide them once OneStep pauses (the
        // page is up by then) or when the OCR task moves to front.
        screenOcrTriggerPending = true;
        // Fallback only: the task-front event normally hides the windows right after the
        // service has captured the screen, so the capture still contains them.
        mainHandler.postDelayed(screenOcrPageHideRunnable, 2000L);
        new Thread(() -> {
            IShizukuCommonService service = ShizukuServiceUtil.getShizukuCommonService();
            if (service == null) {
                Log.w(TAG, "识屏：Shizuku 服务未连接");
                mainHandler.post(() -> screenOcrTriggerPending = false);
                return;
            }
            try {
                ShellCommandResult result = service.run(
                        "am start-foreground-service -a oplus.intent.action.DIRECT_SIDEBAR_SERVICE"
                                + " -e extra_entrance_function full_screen_ocr"
                                + " -e triggered_app com.coloros.smartsidebar",
                        10);
                Log.d(TAG, "识屏 exit=" + result.exitCode + " out=" + result.output);
            } catch (RemoteException e) {
                Log.e(TAG, "识屏命令执行失败", e);
                mainHandler.post(() -> screenOcrTriggerPending = false);
            }
        }, "onestep-screen-ocr").start();
    }

    /**
     * Floating-ball / shortcut 翻译: toggles the full-screen translation service of the
     * 翻译 app on OneStep's display. A second trigger while it is running stops the
     * service, which also removes its floating windows. The LSPosed hooks pin the
     * service's floating windows and its screen capture to the display hosting OneStep,
     * so the translated overlay follows this screen instead of the default display.
     */
    private void triggerScreenTranslate() {
        if (activityDestroyed) {
            return;
        }
        final String component = resolveTranslateServiceComponent();
        if (component == null) {
            OneStepToast.makeText(this, "未安装翻译应用，无法翻译", Toast.LENGTH_SHORT).show();
            return;
        }
        new Thread(() -> {
            if (isScreenTranslateRunning(component)) {
                ScreenTranslateRefresh.setCaptureDoneAction(null);
                runTranslateShellCommand("am stop-service -n " + component
                        + " -a oplus.intent.action.GLOBAL_TRANSLATION");
                // This ROM's am exits with 255 even when the service stops cleanly, so
                // confirm from the service state instead of the command exit code.
                boolean stopped = waitUntilTranslateStopped(component);
                Log.d(TAG, "翻译状态 stopped=" + stopped);
                if (!stopped && !activityDestroyed) {
                    mainHandler.post(() -> OneStepToast.makeText(this,
                            "关闭翻译失败", Toast.LENGTH_SHORT).show());
                }
                return;
            }
            mainHandler.post(() -> startScreenTranslate(component));
        }, "onestep-screen-translate-check").start();
    }

    /** Starts translation; the ball is taken out of the frame because the service captures at once. */
    private void startScreenTranslate(String component) {
        if (activityDestroyed) {
            return;
        }
        if (floatingBallController != null) {
            floatingBallController.hideForScreenshot();
        }
        final Runnable restoreBall = () -> {
            if (!activityDestroyed && floatingBallController != null) {
                floatingBallController.restoreAfterScreenshot();
            }
        };
        ScreenTranslateRefresh.setCaptureDoneAction(restoreBall);
        new Thread(() -> {
            boolean started = runTranslateShellCommand("am start-foreground-service -n " + component
                    + " -a oplus.intent.action.GLOBAL_TRANSLATION"
                    + " --es extra_from_package com.coloros.colordirectservice");
            if (!started) {
                mainHandler.post(() -> {
                    ScreenTranslateRefresh.clearCaptureDoneAction(restoreBall);
                    restoreBall.run();
                    if (!activityDestroyed) {
                        OneStepToast.makeText(this, "启动翻译失败", Toast.LENGTH_SHORT).show();
                    }
                });
                return;
            }
            // Fallback for an older translate process that predates the capture notice.
            mainHandler.postDelayed(() -> {
                ScreenTranslateRefresh.clearCaptureDoneAction(restoreBall);
                restoreBall.run();
            }, TRANSLATE_BALL_RESTORE_DELAY_MS);
        }, "onestep-screen-translate").start();
    }

    /** Whether the 翻译 app's screen-translation service is running right now. */
    private boolean isScreenTranslateRunning(String component) {
        try {
            IShizukuCommonService service = ShizukuServiceUtil.getShizukuCommonService();
            if (service == null) {
                return false;
            }
            ShellCommandResult result = service.run(
                    "dumpsys activity services " + component, 10);
            // dumpsys prints the component in its short form
            // (com.coloros.translate/.screen.ScreenTranslationService), so match the
            // ServiceRecord entry rather than the fully qualified class name.
            boolean running = result.exitCode == 0 && result.output != null
                    && result.output.contains("ServiceRecord");
            Log.d(TAG, "翻译状态 running=" + running);
            return running;
        } catch (RemoteException e) {
            Log.e(TAG, "翻译状态查询失败", e);
            return false;
        }
    }

    /** Polls the service state for a short while after asking it to stop. */
    private boolean waitUntilTranslateStopped(String component) {
        for (int attempt = 0; attempt < 5; attempt++) {
            if (!isScreenTranslateRunning(component)) {
                return true;
            }
            try {
                Thread.sleep(300L);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
        }
        return !isScreenTranslateRunning(component);
    }

    /** Runs one privileged 翻译 command; returns whether the shell reported success. */
    private boolean runTranslateShellCommand(String command) {
        try {
            IShizukuCommonService service = ShizukuServiceUtil.getShizukuCommonService();
            if (service == null) {
                Log.w(TAG, "翻译：Shizuku 服务未连接");
                return false;
            }
            ShellCommandResult result = service.run(command, 10);
            Log.d(TAG, "翻译命令 exit=" + result.exitCode + " out=" + result.output);
            return result.exitCode == 0;
        } catch (RemoteException e) {
            Log.e(TAG, "翻译命令执行失败", e);
            return false;
        }
    }

    /** 翻译 app's screen-translation service component, or null when the app is absent. */
    private String resolveTranslateServiceComponent() {
        String[] packages = {TRANSLATE_APP_PACKAGE, TRANSLATE_APP_PACKAGE_ALT};
        for (String packageName : packages) {
            try {
                getPackageManager().getPackageInfo(packageName, 0);
                return packageName + "/" + TRANSLATE_SERVICE_CLASS;
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    /**
     * Floating-ball 杀死应用: when an app opened on top of OneStep's own display owns the
     * foreground task, force-stop it; otherwise fall back to the edge-back kill, which
     * dismisses the app in the active main slot.
     */
    private void killFloatingBallTarget() {
        if (isLayoutSlot(activeMainSlot)) {
            killLayoutSlot(activeMainSlot);
            return;
        }
        if (isInternalSettingsSlot(activeMainSlot)) {
            Log.i(TAG, "杀死应用：当前主 slot 是设置页面，忽略");
            return;
        }
        final int displayId = getActivityDisplayId();
        final String ownPackage = getPackageName();
        try {
            mediaRootExecutor.execute(() -> {
                ShellCommandResult stackList = runMainPrivilegedCommand(
                        TASK_STACK_LIST_COMMAND,
                        "check top app before floating-ball kill", false);
                if (!stackList.isSuccess() || TextUtils.isEmpty(stackList.output)) {
                    Log.w(TAG, "杀死应用：无法读取 display " + displayId + " 的顶层任务");
                    return;
                }
                String topActivity = HostedTaskParser.findTopVisibleActivity(
                        stackList.output, displayId);
                String packageName = componentPackageName(topActivity);
                Log.i(TAG, "杀死应用：display=" + displayId + " top=" + topActivity);
                if (!TextUtils.isEmpty(packageName)
                        && !TextUtils.equals(packageName, ownPackage)) {
                    ShellCommandResult result = runMainPrivilegedCommand(
                            "am force-stop " + mainShellQuote(packageName),
                            "force-stop top app on display " + displayId, true);
                    if (!result.isSuccess()) {
                        Log.e(TAG, "杀死应用失败: " + packageName + " exit=" + result.exitCode);
                    }
                    return;
                }
                mainHandler.post(() -> {
                    if (!activityDestroyed) {
                        dispatchKillEdgeBackToMainPane();
                    }
                });
            });
        } catch (RuntimeException e) {
            Log.w(TAG, "Queue floating-ball kill failed", e);
        }
    }

    private static String componentPackageName(String component) {
        if (TextUtils.isEmpty(component)) {
            return "";
        }
        int slash = component.indexOf('/');
        return slash > 0 ? component.substring(0, slash) : "";
    }

    private void updateScreenRecordingOverlayVisibility() {
        boolean recording = screenRecordingController != null
                && screenRecordingController.isRecording();
        if (topNavTitleView != null) {
            topNavTitleView.setVisibility(recording ? View.GONE : View.VISIBLE);
        }
        if (screenRecordingFloatingView != null) {
            screenRecordingFloatingView.setVisibility(recording ? View.VISIBLE : View.GONE);
        }
        mainHandler.removeCallbacks(screenRecordingOverlayTicker);
        if (recording) {
            updateScreenRecordingOverlayTime();
            mainHandler.post(screenRecordingOverlayTicker);
        }
    }

    private void updateScreenRecordingOverlayTime() {
        if (screenRecordingFloatingTimeView == null || screenRecordingController == null) {
            return;
        }
        screenRecordingFloatingTimeView.setText(DurationFormatter.formatDuration(
                screenRecordingController.elapsedMs()));
    }

    private void toggleScreenRecordingShortcut() {
        if (screenRecordingController == null) {
            return;
        }
        if (screenRecordingController.isRecording()) {
            stopScreenRecording();
            return;
        }
        if (screenRecordingController.isBusy()) {
            return;
        }
        showScreenRecordingDisplayPicker();
    }

    private void stopScreenRecording() {
        if (screenRecordingController != null) {
            screenRecordingController.stop();
        }
    }

    private void showScreenRecordingDisplayPicker() {
        if (activityDestroyed || exitOneStepPending || screenRecordingController == null) {
            return;
        }
        if (screenRecordingController.isRecording()) {
            OneStepToast.makeText(this, "正在录屏中，点击顶部红点或按录屏快捷键停止",
                    Toast.LENGTH_SHORT).show();
            return;
        }
        if (screenRecordingController.isBusy()) {
            return;
        }
        List<RecordingDisplayOption> options = buildRecordingDisplayOptions();
        ScreenRecordingPickerDialog.show(this, options, persistentRootShell::run,
                option -> {
                    if (screenRecordingController == null || option == null) {
                        return;
                    }
                    if (!screenRecordingController.start(option.displayId)) {
                        OneStepToast.makeText(this, "正在启动录屏",
                                Toast.LENGTH_SHORT).show();
                    }
                });
    }

    private List<RecordingDisplayOption> buildRecordingDisplayOptions() {
        List<RecordingDisplayOption> options = new ArrayList<>();
        Set<Integer> addedDisplayIds = new HashSet<>();
        DisplayManager displayManager =
                (DisplayManager) getSystemService(Context.DISPLAY_SERVICE);
        for (int slot = 0; slot < SLOT_CAPACITY; slot++) {
            EmbeddedAppHost host = embeddedHosts[slot];
            if (!(host instanceof RootVirtualDisplayHost)) {
                continue;
            }
            int displayId = ((RootVirtualDisplayHost) host).getDisplayId();
            if (displayId <= Display.DEFAULT_DISPLAY || addedDisplayIds.contains(displayId)) {
                continue;
            }
            LauncherApp app = windowApps[slot];
            if (app == null || embeddedSlotClosing[slot]) {
                continue;
            }
            Display display = displayManager == null ? null : displayManager.getDisplay(displayId);
            if (display == null || !display.isValid()) {
                continue;
            }
            options.add(new RecordingDisplayOption(displayId, app.label,
                    "应用显示 · " + displaySizeText(display), app.icon));
            addedDisplayIds.add(displayId);
        }
        for (LayoutSlotSession session : layoutSessions.values()) {
            if (session == null || session.host == null) {
                continue;
            }
            for (EmbeddedLayoutHost.HostedAppDisplay hosted
                    : session.host.activeAppDisplays()) {
                int displayId = hosted.displayId;
                if (!addedDisplayIds.add(displayId)) {
                    continue;
                }
                Display display = displayManager == null ? null
                        : displayManager.getDisplay(displayId);
                if (display == null || !display.isValid()) {
                    continue;
                }
                options.add(new RecordingDisplayOption(displayId, hosted.app.label,
                        "高效布局 · " + displaySizeText(display), hosted.app.icon));
            }
        }
        int activityDisplayId = getActivityDisplayId();
        Display activityDisplay = displayManager == null ? null
                : displayManager.getDisplay(activityDisplayId);
        if (activityDisplay != null && activityDisplay.isValid()
                && addedDisplayIds.add(activityDisplayId)) {
            options.add(new RecordingDisplayOption(activityDisplayId, "OneStep",
                    "当前屏幕 · " + displaySizeText(activityDisplay), null));
        }
        if (displayManager != null) {
            for (Display display : displayManager.getDisplays()) {
                if (display == null || !display.isValid()
                        || display.getState() == Display.STATE_OFF
                        || !isPhysicalDisplay(display)) {
                    continue;
                }
                int displayId = display.getDisplayId();
                if (!addedDisplayIds.add(displayId)) {
                    continue;
                }
                String label = displayId == Display.DEFAULT_DISPLAY
                        ? "手机屏幕" : display.getName();
                if (TextUtils.isEmpty(label)) {
                    label = "外接屏幕";
                }
                options.add(new RecordingDisplayOption(displayId, label,
                        "系统屏幕 · " + displaySizeText(display), null));
            }
        }
        return options;
    }

    private static boolean isPhysicalDisplay(Display display) {
        try {
            Object type = ReflectUtil.invokeMethodVal(Display.class, "getType", display);
            if (type instanceof Integer) {
                int value = (Integer) type;
                return value == ExtDisplayUtil.TYPE_INTERNAL
                        || value == ExtDisplayUtil.TYPE_EXTERNAL;
            }
        } catch (RuntimeException error) {
            Log.w(TAG, "Cannot resolve display type", error);
        }
        return display.getDisplayId() == Display.DEFAULT_DISPLAY;
    }

    private static String displaySizeText(Display display) {
        Point size = new Point();
        try {
            display.getRealSize(size);
        } catch (RuntimeException ignored) {
        }
        return size.x > 0 && size.y > 0 ? size.x + "×" + size.y : "未知分辨率";
    }

    private void startScreenshotCapture() {
        if (activityDestroyed || screenshotEditorOpen || screenshotCaptureInFlight) {
            return;
        }
        screenshotCaptureInFlight = true;
        final int displayId = getActivityDisplayId();
        final float[] mainSlotBounds = mainSlotBoundsForScreenshot();
        if (floatingBallController != null) {
            floatingBallController.hideForScreenshot();
        }
        // The floating windows stay on screen so the capture includes them; they are
        // detached afterwards, before the editor page is shown.
        final Runnable capture = () -> {
            if (activityDestroyed) {
                screenshotCaptureInFlight = false;
                restoreFloatingBallAfterScreenshot();
                return;
            }
            mediaRootExecutor.execute(() -> {
                Bitmap bitmap = ScreenshotCaptureClient.capture(
                        this, displayId, persistentRootShell::run);
                mainHandler.post(() ->
                        finishScreenshotCapture(bitmap, displayId, mainSlotBounds));
            });
        };
        // Two frames let the ball and ring disappear from the composition.
        View decor = getWindow().getDecorView();
        decor.postOnAnimation(() -> decor.postOnAnimation(
                () -> decor.postDelayed(capture, SCREENSHOT_SETTLE_DELAY_MS)));
    }

    private void finishScreenshotCapture(Bitmap bitmap, int displayId,
                                         float[] mainSlotBounds) {
        screenshotCaptureInFlight = false;
        if (activityDestroyed) {
            if (bitmap != null) {
                bitmap.recycle();
            }
            restoreFloatingBallAfterScreenshot();
            return;
        }
        if (bitmap == null) {
            OneStepToast.makeText(this, "截图失败，请重试", Toast.LENGTH_SHORT).show();
            restoreFloatingBallAfterScreenshot();
            return;
        }
        // The bitmap already contains the floating windows; now get them out of the
        // way of the full-screen editor page.
        hideFloatingWindowsForHostedPage();
        screenshotEditorOpen = true;
        final long requestUptime = ScreenshotEditorActivity.start(
                this, bitmap, displayId, mainSlotBounds, () -> {
            screenshotEditorOpen = false;
            restoreFloatingBallAfterScreenshot();
        }, persistentRootShell::run);
        mainHandler.postDelayed(() -> {
            if (!screenshotEditorOpen
                    || ScreenshotEditorActivity.wasCreatedSince(requestUptime)) {
                return;
            }
            screenshotEditorOpen = false;
            ScreenshotEditorActivity.cancelPending();
            OneStepToast.makeText(this, "无法显示截图编辑器", Toast.LENGTH_SHORT).show();
            restoreFloatingBallAfterScreenshot();
        }, SCREENSHOT_EDITOR_LAUNCH_TIMEOUT_MS);
    }

    /** Active main slot bounds in display pixels, consumed by the 主slot capture mode. */
    private float[] mainSlotBoundsForScreenshot() {
        Rect pane = getMainPaneScreenRect();
        if (pane == null || pane.width() <= 0 || pane.height() <= 0) {
            return null;
        }
        return new float[]{pane.left, pane.top, pane.right, pane.bottom};
    }

    private void restoreFloatingBallAfterScreenshot() {
        if (!activityDestroyed && floatingBallController != null) {
            floatingBallController.restoreAfterScreenshot();
        }
        showFloatingWindowsAfterHostedPage();
    }

    private LauncherApp currentMainApp() {
        if (activeMainSlot < 0 || activeMainSlot >= MAX_WINDOWS) {
            return null;
        }
        return windowApps[activeMainSlot];
    }

    /** Apps hosted in slots right now, ordered like they appear on screen. */
    private List<FloatingBallItem> collectOpenedAppItems() {
        List<FloatingBallItem> items = new ArrayList<>();
        for (int slot : getVisualSlotOrder()) {
            if (!isWindowSlotEnabled(slot) || embeddedSlotClosing[slot]
                    || isLayoutSlot(slot)) {
                continue;
            }
            LauncherApp app = windowApps[slot];
            if (app == null || app.isHomeEntry()) {
                continue;
            }
            items.add(FloatingBallItem.openedApp(app, slot, slot == activeMainSlot));
        }
        return items;
    }

    private List<Integer> getVisualSlotOrder() {
        List<Integer> order = new ArrayList<>(MAX_WINDOWS);
        List<Integer> mainSlots = new ArrayList<>(2);
        for (int slot = 0; slot < MAX_WINDOWS; slot++) {
            if (isMainPaneSlot(slot)) {
                mainSlots.add(slot);
            }
        }
        mainSlots.sort((first, second) -> {
            OneStepWindowView firstView = windowViews[first];
            OneStepWindowView secondView = windowViews[second];
            int firstPosition = firstView == null ? 0
                    : (verticalWindowLayout ? firstView.getTop() : firstView.getLeft());
            int secondPosition = secondView == null ? 0
                    : (verticalWindowLayout ? secondView.getTop() : secondView.getLeft());
            return Integer.compare(firstPosition, secondPosition);
        });
        order.addAll(mainSlots);
        for (int slot : sideSlotOrder) {
            if (!isMainPaneSlot(slot)) {
                order.add(slot);
            }
        }
        return order;
    }

    /**
     * The side-slot touch shields are sub-windows created after the floating ball, so they
     * cover it whenever it overlaps an occupied slot. Re-attaching the ball puts it back on
     * top; the shields only call {@code updateViewLayout} afterwards, which keeps the order.
     */
    private void raiseFloatingBallAboveShields() {
        if (sideInputShieldController == null) {
            return;
        }
        if (floatingBallController != null) {
            Rect ballRect = floatingBallController.ballScreenRect();
            if (ballRect != null && sideInputShieldController.overlaps(
                    ballRect.left, ballRect.top, ballRect.right, ballRect.bottom)) {
                floatingBallController.raise();
            }
        }
        MinimizedWindowDock dock = minimizedWindowDock;
        if (dock != null) {
            Rect dockRect = dock.screenRect();
            if (dockRect != null && sideInputShieldController.overlaps(
                    dockRect.left, dockRect.top, dockRect.right, dockRect.bottom)) {
                dock.raise();
            }
        }
    }

    private void focusSlotFromBall(int slot, LauncherApp app) {
        if (activityDestroyed || !matchesBallSlot(slot, app)) {
            return;
        }
        if (exitOneStepPending || isCrossAppRouteUiBusy()) {
            OneStepToast.makeText(this, "正在切换窗口，请稍后再试", Toast.LENGTH_SHORT).show();
            return;
        }
        if (isMainPaneSlot(slot) && (multiWindowMode || slot == activeMainSlot)) {
            activateMainPane(slot, true);
        } else if (!multiWindowMode) {
            switchMainSlot(slot, true, app);
        } else {
            swapWithMain(slot);
        }
    }

    private boolean matchesBallSlot(int slot, LauncherApp app) {
        return slot >= 0 && slot < MAX_WINDOWS && app != null
                && !embeddedSlotClosing[slot] && isWindowSlotEnabled(slot)
                && app.isSameInstance(windowApps[slot]);
    }

    private boolean canFocusFullscreenApp(int slot, LauncherApp app) {
        return !multiWindowMode && !exitOneStepPending && matchesBallSlot(slot, app)
                && embeddedHosts[slot] != null;
    }

    private void refreshFloatingBallSlot() {
        if (floatingBallController != null) {
            floatingBallController.refresh();
        }
    }

    private void reconcileFloatingBallApps() {
        if (settingsStore == null) {
            return;
        }
        List<String> savedKeys = settingsStore.loadFloatingBallAppKeys();
        List<String> availableKeys = new ArrayList<>(
                launcherApps.size() + unlistedEntryApps.size() + shortcutEntryApps.size());
        Map<String, LauncherApp> appsByKey = new HashMap<>();
        for (LauncherApp app : launcherApps) {
            availableKeys.add(app.instanceKey());
            appsByKey.put(app.instanceKey(), app);
        }
        // Entries without a launcher icon are selectable from the ball, so their saved keys
        // must survive reconciliation as well.
        for (LauncherApp app : unlistedEntryApps) {
            availableKeys.add(app.instanceKey());
            appsByKey.put(app.instanceKey(), app);
        }
        for (LauncherApp app : shortcutEntryApps) {
            availableKeys.add(app.instanceKey());
            appsByKey.put(app.instanceKey(), app);
        }
        List<String> reconciled = FloatingBallAppListPolicy.reconcile(
                availableKeys, savedKeys, OneStepSettings.MAX_FLOATING_BALL_APPS);
        floatingBallAppKeys = reconciled;
        List<LauncherApp> apps = new ArrayList<>(reconciled.size());
        for (String key : reconciled) {
            LauncherApp app = appsByKey.get(key);
            if (app != null) {
                apps.add(app);
            }
        }
        floatingBallApps = apps;
    }

    private void saveFloatingBallAppKeys(List<String> keys) {
        if (settingsStore == null) {
            return;
        }
        settingsStore.saveFloatingBallAppKeys(keys);
        reconcileFloatingBallApps();
        if (floatingBallController != null) {
            floatingBallController.refresh();
        }
    }

    private void showFloatingBallAppPicker() {
        loadUnlistedEntryAppsBlocking();
        loadShortcutEntryAppsBlocking();
        List<LauncherApp> candidates = new ArrayList<>(
                launcherApps.size() + unlistedEntryApps.size() + shortcutEntryApps.size());
        candidates.addAll(launcherApps);
        candidates.addAll(shortcutEntryApps);
        candidates.addAll(unlistedEntryApps);
        if (candidates.isEmpty()) {
            OneStepToast.makeText(this, "未找到可添加的应用", Toast.LENGTH_SHORT).show();
            return;
        }
        candidates.sort((first, second) -> String.CASE_INSENSITIVE_ORDER.compare(
                first.label == null ? "" : first.label,
                second.label == null ? "" : second.label));
        if (floatingBallController != null) {
            floatingBallController.setSuppressed(true);
        }
        AppSearchPickerDialog.show(this,
                "悬浮球应用（最多 " + OneStepSettings.MAX_FLOATING_BALL_APPS + " 个）",
                candidates, floatingBallAppKeys, OneStepSettings.MAX_FLOATING_BALL_APPS,
                this::saveFloatingBallAppKeys,
                refreshCallback -> refreshAppPickerCatalogsAsync(fresh -> {
                    candidates.clear();
                    candidates.addAll(fresh);
                    refreshCallback.onRefreshed(fresh);
                }),
                () -> {
                    if (floatingBallController != null) {
                        floatingBallController.setSuppressed(false);
                    }
                });
    }

    private List<LauncherApp> buildMouseToTouchAppCandidates() {
        loadUnlistedEntryAppsBlocking();
        loadShortcutEntryAppsBlocking();
        return buildPickerCandidates();
    }

    private List<LauncherApp> buildPickerCandidates() {
        List<LauncherApp> candidates = new ArrayList<>(
                launcherApps.size() + unlistedEntryApps.size() + shortcutEntryApps.size());
        candidates.addAll(launcherApps);
        candidates.addAll(shortcutEntryApps);
        candidates.addAll(unlistedEntryApps);
        candidates.sort((first, second) -> String.CASE_INSENSITIVE_ORDER.compare(
                first.label == null ? "" : first.label,
                second.label == null ? "" : second.label));
        return candidates;
    }

    /**
     * Refreshes the installed app, hidden-entry and shortcut catalogs in the background
     * and delivers the merged picker rows on the main thread. Pickers call this when
     * opened and from their 刷新 action so newly installed apps and new shortcuts show up
     * without restarting OneStep.
     */
    private void refreshAppPickerCatalogsAsync(
            java.util.function.Consumer<List<LauncherApp>> callback) {
        if (activityDestroyed) {
            if (callback != null) {
                callback.accept(buildPickerCandidates());
            }
            return;
        }
        final LauncherAppRepository repository = launcherAppRepository;
        final List<LauncherApp> fallbackLauncher = new ArrayList<>(launcherApps);
        final String bridgeToken = shortcutBridgeToken();
        try {
            launcherIconExecutor.execute(() -> {
                List<LauncherApp> freshLauncher = null;
                List<LauncherApp> freshUnlisted = null;
                List<LauncherApp> freshShortcuts = null;
                if (repository != null) {
                    try {
                        freshLauncher = repository.reloadLauncherAppsReusingIcons();
                    } catch (RuntimeException e) {
                        Log.w(TAG, "Refreshing launcher apps for picker failed", e);
                    }
                    try {
                        freshUnlisted = repository.loadUnlistedEntryApps(true);
                    } catch (RuntimeException e) {
                        Log.w(TAG, "Refreshing unlisted apps for picker failed", e);
                    }
                }
                try {
                    freshShortcuts = queryShortcutEntryApps(bridgeToken,
                            freshLauncher != null ? freshLauncher : fallbackLauncher);
                } catch (RuntimeException e) {
                    Log.w(TAG, "Refreshing shortcuts for picker failed", e);
                }
                final List<LauncherApp> resultLauncher = freshLauncher;
                final List<LauncherApp> resultUnlisted = freshUnlisted;
                final List<LauncherApp> resultShortcuts = freshShortcuts;
                mainHandler.post(() -> finishAppPickerRefresh(resultLauncher,
                        resultUnlisted, resultShortcuts, callback));
            });
        } catch (RuntimeException e) {
            Log.w(TAG, "Unable to schedule picker catalog refresh", e);
            if (callback != null) {
                callback.accept(buildPickerCandidates());
            }
        }
    }

    private void finishAppPickerRefresh(List<LauncherApp> freshLauncher,
                                        List<LauncherApp> freshUnlisted,
                                        List<LauncherApp> freshShortcuts,
                                        java.util.function.Consumer<List<LauncherApp>> callback) {
        if (activityDestroyed) {
            return;
        }
        if (freshLauncher != null) {
            applyRefreshedLauncherApps(freshLauncher);
        }
        if (freshUnlisted != null) {
            unlistedEntryApps = freshUnlisted;
        }
        if (freshShortcuts != null) {
            shortcutEntryApps = freshShortcuts;
            shortcutEntryAppsLoaded = true;
        }
        if (freshUnlisted != null || freshShortcuts != null) {
            reconcileFloatingBallApps();
            refreshFloatingBallSlot();
        }
        if (callback != null) {
            callback.accept(buildPickerCandidates());
        }
    }

    /**
     * Warms the picker-only catalog in the background; the picker blocks only when the user
     * opens it before the scan finished.
     */
    private void loadUnlistedEntryAppsAsync(boolean invalidateCache) {
        if (activityDestroyed || launcherAppRepository == null) {
            return;
        }
        if (unlistedEntryAppsLoading) {
            // The running scan may predate a package change; repeat it once it finishes.
            unlistedEntryAppsPendingReload |= invalidateCache;
            return;
        }
        unlistedEntryAppsLoading = true;
        final LauncherAppRepository repository = launcherAppRepository;
        try {
            launcherIconExecutor.execute(() -> {
                List<LauncherApp> loaded;
                try {
                    loaded = repository.loadUnlistedEntryApps(invalidateCache);
                } catch (RuntimeException e) {
                    Log.w(TAG, "Loading picker-only app pages failed", e);
                    loaded = Collections.emptyList();
                }
                List<LauncherApp> result = loaded;
                mainHandler.post(() -> finishUnlistedEntryAppLoad(result));
            });
        } catch (RuntimeException e) {
            unlistedEntryAppsLoading = false;
            Log.w(TAG, "Unable to schedule picker-only app page load", e);
        }
    }

    private void finishUnlistedEntryAppLoad(List<LauncherApp> loaded) {
        unlistedEntryAppsLoading = false;
        if (activityDestroyed) {
            return;
        }
        unlistedEntryApps = loaded == null ? Collections.emptyList() : loaded;
        reconcileFloatingBallApps();
        refreshFloatingBallSlot();
        if (unlistedEntryAppsPendingReload) {
            unlistedEntryAppsPendingReload = false;
            loadUnlistedEntryAppsAsync(true);
        }
    }

    /** App-published launcher shortcuts for the app search pickers. */
    private String shortcutBridgeToken() {
        try {
            android.content.pm.PackageInfo packageInfo = getPackageManager()
                    .getPackageInfo(getPackageName(), 0);
            long versionCode = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
                    ? packageInfo.getLongVersionCode() : packageInfo.versionCode;
            return versionCode + ":" + packageInfo.lastUpdateTime + ":"
                    + getApplicationInfo().sourceDir;
        } catch (android.content.pm.PackageManager.NameNotFoundException | RuntimeException e) {
            return "unknown";
        }
    }

    private void loadShortcutEntryAppsAsync(boolean invalidateCache) {
        if (activityDestroyed) {
            return;
        }
        if (shortcutEntryAppsLoading) {
            shortcutEntryAppsPendingReload |= invalidateCache;
            return;
        }
        shortcutEntryAppsLoading = true;
        final String bridgeToken = shortcutBridgeToken();
        final List<LauncherApp> launcherSnapshot = new ArrayList<>(launcherApps);
        try {
            launcherIconExecutor.execute(() -> {
                List<LauncherApp> loaded;
                try {
                    loaded = queryShortcutEntryApps(bridgeToken, launcherSnapshot);
                } catch (RuntimeException e) {
                    Log.w(TAG, "Loading app shortcuts failed", e);
                    loaded = Collections.emptyList();
                }
                List<LauncherApp> result = loaded;
                mainHandler.post(() -> finishShortcutEntryAppLoad(result));
            });
        } catch (RuntimeException e) {
            shortcutEntryAppsLoading = false;
            Log.w(TAG, "Unable to schedule app shortcut load", e);
        }
    }

    private void finishShortcutEntryAppLoad(List<LauncherApp> loaded) {
        shortcutEntryAppsLoading = false;
        if (activityDestroyed) {
            return;
        }
        shortcutEntryApps = loaded == null ? Collections.emptyList() : loaded;
        shortcutEntryAppsLoaded = true;
        reconcileFloatingBallApps();
        refreshFloatingBallSlot();
        Log.i(TAG, "Loaded app shortcuts: count=" + shortcutEntryApps.size());
        if (shortcutEntryAppsPendingReload) {
            shortcutEntryAppsPendingReload = false;
            loadShortcutEntryAppsAsync(true);
        }
    }

    private void loadShortcutEntryAppsBlocking() {
        if (shortcutEntryAppsLoaded && !shortcutEntryApps.isEmpty()) {
            return;
        }
        final List<LauncherApp> launcherSnapshot = new ArrayList<>(launcherApps);
        try {
            List<LauncherApp> loaded = queryShortcutEntryApps(
                    shortcutBridgeToken(), launcherSnapshot);
            if (loaded.isEmpty()) {
                return;
            }
            shortcutEntryApps = loaded;
            shortcutEntryAppsLoaded = true;
            reconcileFloatingBallApps();
            refreshFloatingBallSlot();
            Log.i(TAG, "Loaded app shortcuts (blocking): count=" + loaded.size());
        } catch (RuntimeException e) {
            Log.w(TAG, "Loading app shortcuts failed", e);
        }
    }

    private List<LauncherApp> queryShortcutEntryApps(String bridgeToken,
                                                     List<LauncherApp> launcherSnapshot) {
        android.os.UserManager userManager = getSystemService(android.os.UserManager.class);
        List<UserHandle> profiles = userManager == null
                ? Collections.singletonList(android.os.Process.myUserHandle())
                : userManager.getUserProfiles();
        int densityDpi = getResources().getDisplayMetrics().densityDpi;
        int iconSizePx = Math.max(48, Math.round(48f * Math.max(1, densityDpi) / 160f));
        List<LauncherApp> result = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (UserHandle profile : profiles) {
            if (profile == null) {
                continue;
            }
            int userId = profile.hashCode();
            List<com.sangluo.onestep.system.display.RootVirtualDisplayBridgeClient.ShortcutEntry>
                    entries;
            try {
                entries = shortcutBridgeClient.queryShortcuts(
                        bridgeToken, userId, iconSizePx, densityDpi);
            } catch (RuntimeException e) {
                Log.w(TAG, "Querying app shortcuts failed for user " + userId, e);
                continue;
            }
            for (com.sangluo.onestep.system.display.RootVirtualDisplayBridgeClient.ShortcutEntry
                    entry : entries) {
                if (entry == null || TextUtils.isEmpty(entry.id)
                        || TextUtils.isEmpty(entry.packageName)) {
                    continue;
                }
                if (!seen.add(userId + "|" + entry.packageName + "|" + entry.id)) {
                    continue;
                }
                LauncherApp sourceApp = findSnapshotAppForShortcut(
                        launcherSnapshot, entry.packageName, userId);
                String sourceLabel = sourceApp == null || TextUtils.isEmpty(sourceApp.label)
                        ? "" : sourceApp.label;
                String label = !TextUtils.isEmpty(entry.label)
                        ? entry.label : sourceLabel;
                if (TextUtils.isEmpty(label)) {
                    label = entry.packageName;
                }
                Drawable icon;
                if (entry.icon != null) {
                    icon = new android.graphics.drawable.BitmapDrawable(
                            getResources(), entry.icon);
                } else if (sourceApp != null && sourceApp.icon != null) {
                    icon = sourceApp.icon;
                } else {
                    icon = getPackageManager().getDefaultActivityIcon();
                }
                result.add(LauncherApp.createShortcutEntry(label, entry.packageName,
                        entry.id, sourceLabel, icon, profile, entry.launchIntent));
            }
        }
        result.sort((first, second) -> {
            int labelCompare = String.CASE_INSENSITIVE_ORDER.compare(
                    first.label == null ? "" : first.label,
                    second.label == null ? "" : second.label);
            if (labelCompare != 0) {
                return labelCompare;
            }
            return first.instanceKey().compareTo(second.instanceKey());
        });
        return result;
    }

    private static LauncherApp findSnapshotAppForShortcut(List<LauncherApp> apps,
                                                          String packageName, int userId) {
        if (apps == null || TextUtils.isEmpty(packageName)) {
            return null;
        }
        for (LauncherApp app : apps) {
            if (app != null && packageName.equals(app.packageName)
                    && app.userId() == userId
                    && !app.isUnlistedEntry() && !app.isShortcutEntry()) {
                return app;
            }
        }
        return null;
    }

    /** Last-resort synchronous scan so the picker never silently drops these rows. */
    private void loadUnlistedEntryAppsBlocking() {
        if (!unlistedEntryApps.isEmpty() || launcherAppRepository == null) {
            return;
        }
        try {
            unlistedEntryApps = launcherAppRepository.loadUnlistedEntryApps(false);
        } catch (RuntimeException e) {
            Log.w(TAG, "Loading picker-only app pages failed", e);
            return;
        }
        reconcileFloatingBallApps();
    }

    /**
     * Pages gated behind a permission OneStep does not hold cannot be embedded; send the user
     * to the app's info screen instead of failing inside a slot.
     */
    private void openUnlistedEntryAppInfo(LauncherApp app) {
        Intent intent = app.createLaunchIntent();
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(intent);
        } catch (ActivityNotFoundException | SecurityException e) {
            Log.w(TAG, "Unable to open app info for " + app.packageName, e);
            OneStepToast.makeText(this, "无法打开该应用详情", Toast.LENGTH_SHORT).show();
        }
    }

}
