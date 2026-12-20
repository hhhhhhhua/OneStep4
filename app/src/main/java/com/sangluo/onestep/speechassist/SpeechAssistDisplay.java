package com.sangluo.onestep.speechassist;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.ActivityOptions;
import android.app.Application;
import android.content.ComponentName;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.hardware.display.DisplayManager;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.util.Log;
import android.view.Display;

import com.sangluo.onestep.constant.CommonConstant;
import com.sangluo.onestep.hook.config.SharedConfig;

import java.io.File;
import java.io.FileWriter;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Locale;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;

/**
 * Routes 小布助手 (com.heytap.speechassist) UI launches onto the display that currently
 * hosts OneStep.
 *
 * <p>Analysis of the installed 小布助手 13.5.2 APK shows the home activity
 * {@code com.heytap.speechassist.launcher.SpeechAssistMainActivity} is declared with
 * MAIN/LAUNCHER, {@code heytap.intent.action.main}, {@code heytap.intent.action.NEW_AI_CHAT*}
 * and an {@code aichat://speechassist.heytap.com} deep link. In-app entry points build a
 * component intent (for example {@code cui/floatwindow/helper/f.s(Bundle, String)}) and start
 * it without any ActivityOptions, and {@code core/SpeechService} overrides
 * {@code startActivity(Intent)} / {@code startActivity(Intent, Bundle)} for voice triggered
 * launches. Those code paths fall back to the caller display (usually display 0), so this
 * hook rewrites the launch options before the binder call leaves the app process.
 */
public final class SpeechAssistDisplay {
    public static final String TARGET_PACKAGE = "com.heytap.speechassist";
    public static final String MAIN_ACTIVITY =
            "com.heytap.speechassist.launcher.SpeechAssistMainActivity";
    private static final String ONESTEP_PACKAGE = CommonConstant.APP_PACKAGE_NAME;
    private static final String TAG = "OneStepSpeechAssist";
    private static final long DISPLAY_CACHE_TTL_MS = 3000L;
    private static final long RETRY_MOVE_DELAY_MS = 600L;

    private static volatile Application application;
    private static volatile boolean installed;
    private static volatile boolean configLoaded;
    private static volatile long configLoadedAt;
    private static final long CONFIG_REFRESH_MS = 5000L;
    private static volatile int cachedDisplayId = -1;
    private static volatile String cachedDisplayName = "";
    private static volatile long cachedAt;
    private static volatile boolean runtimeEnabled;
    private static volatile boolean lastEnabled;
    private static volatile String declaredShareMime;
    private static final Object LOG_LOCK = new Object();

    private SpeechAssistDisplay() {
    }

    public static void install(Application app) {
        if (installed || app == null) {
            return;
        }
        installed = true;
        application = app;
        // The OneStep process may start after 小布助手, so install unconditionally and
        // evaluate the module switch / target display lazily on every launch.
        try {
            hookLaunchDisplayOptions(app.getClassLoader());
            hookContextStartActivity(app.getClassLoader());
            hookContextImplStartActivity(app.getClassLoader());
            hookActivityStartForResult(app.getClassLoader());
            hookMainActivityLifecycle(app.getClassLoader());
            hookShareData(app.getClassLoader());
            runtimeEnabled = true;
            diag("hooks installed process=" + app.getPackageName()
                    + " pid=" + android.os.Process.myPid());
        } catch (Throwable error) {
            Log.e(TAG, "speech assist display hooks failed", error);
            diag("install failed " + error);
        }
    }

    // ------------------------------------------------------------------ hooks

    /** Covers launches that pass explicit ActivityOptions with display 0. */
    private static void hookContextStartActivity(ClassLoader loader) {
        try {
            XposedBridge.hookAllMethods(ContextWrapper.class, "startActivity",
                    new XC_MethodHook() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam hook) {
                            if (!(hook.thisObject instanceof Context)) {
                                return;
                            }
                            Context context = (Context) hook.thisObject;
                            if (hook.args.length != 2 || !(hook.args[0] instanceof Intent)) {
                                return;
                            }
                            redirect(context, (Intent) hook.args[0], hook, 1);
                        }
                    });
        } catch (Throwable error) {
            Log.w(TAG, "ContextWrapper.startActivity hook unavailable", error);
        }
        // Context.startActivityAsUser(Intent, Bundle, UserHandle) on newer releases.
        try {
            XposedBridge.hookAllMethods(ContextWrapper.class, "startActivityAsUser",
                    new XC_MethodHook() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam hook) {
                            if (!(hook.thisObject instanceof Context)) {
                                return;
                            }
                            Context context = (Context) hook.thisObject;
                            if (hook.args.length < 2 || !(hook.args[0] instanceof Intent)) {
                                return;
                            }
                            redirect(context, (Intent) hook.args[0], hook, 1);
                        }
                    });
        } catch (Throwable error) {
            Log.w(TAG, "ContextWrapper.startActivityAsUser hook unavailable", error);
        }
    }

    /**
     * ContextWrapper delegates to ContextImpl (mBase), so SpeechService#startActivity calls
     * never reach the ContextWrapper overload. Hook ContextImpl itself as well.
     */
    private static void hookContextImplStartActivity(ClassLoader loader) {
        try {
            Class<?> contextImpl = XposedHelpers.findClass("android.app.ContextImpl", loader);
            XposedBridge.hookAllMethods(contextImpl, "startActivity", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam hook) {
                    if (!(hook.thisObject instanceof Context)) {
                        return;
                    }
                    Context context = (Context) hook.thisObject;
                    if (hook.args.length < 2 || !(hook.args[0] instanceof Intent)) {
                        return;
                    }
                    redirect(context, (Intent) hook.args[0], hook, 1);
                }
            });
            XposedBridge.hookAllMethods(contextImpl, "startActivityAsUser", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam hook) {
                    if (!(hook.thisObject instanceof Context)) {
                        return;
                    }
                    Context context = (Context) hook.thisObject;
                    if (hook.args.length < 2 || !(hook.args[0] instanceof Intent)) {
                        return;
                    }
                    redirect(context, (Intent) hook.args[0], hook, 1);
                }
            });
            diag("ContextImpl hooks installed");
        } catch (Throwable error) {
            diag("ContextImpl hook failed " + error);
        }
    }

    /** Covers Activity#startActivity(...) which funnels through startActivityForResult. */
    private static void hookActivityStartForResult(ClassLoader loader) {
        try {
            XposedBridge.hookAllMethods(Activity.class, "startActivityForResult",
                    new XC_MethodHook() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam hook) {
                            if (hook.args.length < 2 || !(hook.args[0] instanceof Intent)) {
                                return;
                            }
                            Activity activity = (Activity) hook.thisObject;
                            int optionsIndex = hook.args.length >= 3 ? 2 : -1;
                            redirect(activity, (Intent) hook.args[0], hook, optionsIndex);
                        }
                    });
        } catch (Throwable error) {
            Log.w(TAG, "Activity.startActivityForResult hook unavailable", error);
        }
    }

    /**
     * Keeps explicit launch display choices of the assistant aligned with OneStep. The app
     * sets display 0 in several places (for example the Dragonfly route activities); when the
     * assistant is being shown inside OneStep we prefer the OneStep display for those as well.
     */
    private static void hookLaunchDisplayOptions(ClassLoader loader) {
        try {
            XposedHelpers.findAndHookMethod(ActivityOptions.class, "setLaunchDisplayId",
                    int.class, new XC_MethodHook() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam hook) {
                            if (!isEnabled()) {
                                return;
                            }
                            int requested = (Integer) hook.args[0];
                            if (requested != Display.DEFAULT_DISPLAY) {
                                return;
                            }
                            int target = targetDisplayId();
                            if (target > Display.DEFAULT_DISPLAY) {
                                hook.args[0] = target;
                            }
                        }
                    });
        } catch (Throwable error) {
            Log.w(TAG, "ActivityOptions.setLaunchDisplayId hook unavailable", error);
        }
    }

    /**
     * Diagnostics for the 识屏 share hand-off. The share receiver resolves the item type via
     * {@code ShareDataHelper.r(ClipData.Item)}; when {@code ContentResolver.getType(Uri)}
     * returns null (cold 识屏 provider) and the URI has no file extension, the assistant
     * shows "不支持此类文件". Log both values so the failure can be confirmed.
     */
    private static void hookShareData(ClassLoader loader) {
        Class<?> helper = XposedHelpers.findClassIfExists(
                "com.heytap.speechassist.sharereceive.ShareDataHelper", loader);
        if (helper == null) {
            diag("ShareDataHelper not found");
            return;
        }
        Class<?> receive = XposedHelpers.findClassIfExists(
                "com.heytap.speechassist.sharereceive.AIChatShareReceiveActivity", loader);
        if (receive != null) {
            try {
                XposedBridge.hookAllMethods(receive, "onCreate", new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam hook) {
                        try {
                            android.app.Activity activity =
                                    (android.app.Activity) hook.thisObject;
                            android.content.Intent intent = activity.getIntent();
                            android.content.ClipData clip = intent == null
                                    ? null : intent.getClipData();
                            declaredShareMime = clip == null
                                    ? null : clip.getDescription().getMimeType(0);
                            String keys = null;
                            try {
                                android.os.Bundle extras = intent == null
                                        ? null : intent.getExtras();
                                keys = extras == null ? "none" : extras.keySet().toString();
                            } catch (Throwable error) {
                                keys = "err:" + error;
                            }
                            diag("share declared mime=" + declaredShareMime
                                    + " type=" + (intent == null ? null : intent.getType())
                                    + " extras=" + keys);
                        } catch (Throwable error) {
                            diag("share mime log failed " + error);
                        }
                    }
                });
            } catch (Throwable error) {
                diag("receive activity hook failed " + error);
            }
        }
        try {
            XposedBridge.hookAllMethods(helper, "r", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam hook) {
                    try {
                        Object item = hook.args[0];
                        Object uri = XposedHelpers.callMethod(item, "getUri");
                        String type = null;
                        Throwable failure = null;
                        if (uri instanceof android.net.Uri && application != null) {
                            try {
                                type = application.getContentResolver().getType(
                                        (android.net.Uri) uri);
                                if (type == null) {
                                    // The share receiver runs right after 小布识屏 captured
                                    // the image; the provider can still be starting.
                                    Thread.sleep(120L);
                                    type = application.getContentResolver().getType(
                                            (android.net.Uri) uri);
                                }
                            } catch (Throwable error) {
                                failure = error;
                            }
                        }
                        diag("share item uri=" + uri + " type=" + type
                                + " declared=" + declaredShareMime
                                + (failure == null ? "" : " typeError=" + failure));
                        String declared = declaredShareMime;
                        if (type == null && declared != null && declared.startsWith("image/")
                                && uri instanceof android.net.Uri) {
                            // Without a resolvable type and without a file extension the
                            // assistant reports "不支持此类文件"; use its image path directly.
                            Object result = XposedHelpers.callMethod(
                                    hook.thisObject, "b", uri);
                            diag("share fallback image path result=" + result);
                            hook.setResult(result);
                        }
                    } catch (Throwable error) {
                        diag("share item hook failed " + error);
                    }
                }
            });
            // The 识屏 share arrives here with no ClipData and no EXTRA_TEXT: the image is
            // only in EXTRA_STREAM, which the original method ignores, so it toasts
            // "不支持此类文件". Feed that stream into its own image path instead.
            XposedBridge.hookAllMethods(helper, "l", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam hook) {
                    try {
                        Object first = hook.args.length > 0 ? hook.args[0] : null;
                        android.content.Intent intent = first instanceof android.content.Intent
                                ? (android.content.Intent) first : null;
                        String action = hook.args.length > 1 && hook.args[1] instanceof String
                                ? (String) hook.args[1] : null;
                        android.content.ClipData clip = intent == null
                                ? null : intent.getClipData();
                        Object stream = null;
                        String streamError = null;
                        try {
                            stream = intent == null ? null : intent.getParcelableExtra(
                                    android.content.Intent.EXTRA_STREAM);
                        } catch (Throwable error) {
                            streamError = String.valueOf(error);
                        }
                        String extraKeys = null;
                        try {
                            android.os.Bundle extras = intent == null ? null : intent.getExtras();
                            extraKeys = extras == null ? "none" : extras.keySet().toString();
                        } catch (Throwable error) {
                            extraKeys = "err:" + error;
                        }
                        diag("share l action=" + action + " clip=" + (clip != null)
                                + " type=" + (intent == null ? null : intent.getType())
                                + " stream=" + stream
                                + (streamError == null ? "" : " streamError=" + streamError)
                                + " extras=" + extraKeys);
                        if (clip == null && stream instanceof android.net.Uri
                                && isImageShare(intent, (android.net.Uri) stream)) {
                            XposedHelpers.callMethod(hook.thisObject, "b", stream);
                            diag("share l fallback image uri=" + stream);
                            hook.setResult(null);
                        }
                    } catch (Throwable error) {
                        diag("share l hook failed " + error);
                    }
                }
            });
            for (String name : new String[]{"a", "b", "i", "s"}) {
                XposedBridge.hookAllMethods(helper, name, new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam hook) {
                        diag("share path=" + name + " args=" + java.util.Arrays.toString(
                                hook.args));
                    }
                });
            }
            diag("ShareDataHelper hooks installed");
        } catch (Throwable error) {
            diag("ShareDataHelper hook failed " + error);
        }
        hookDragHelper(loader);
    }

    private static boolean isImageShare(android.content.Intent intent,
                                        android.net.Uri uri) {
        try {
            String type = intent.getType();
            if (type != null && type.startsWith("image/")) {
                return true;
            }
        } catch (Throwable ignored) {
        }
        try {
            String type = application == null
                    ? null : application.getContentResolver().getType(uri);
            return type != null && type.startsWith("image/");
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * The 识屏 icon can also hand the image over through the drag channel
     * ({@code aichat_drag_not_support_unknown_tips} is shared by both paths). Log it and apply
     * the same image fallback when the URI type cannot be resolved.
     */
    private static void hookDragHelper(ClassLoader loader) {
        Class<?> helper = XposedHelpers.findClassIfExists(
                "com.heytap.speechassist.aichat.drag.DragHelper", loader);
        if (helper == null) {
            diag("DragHelper not found");
            return;
        }
        try {
            XposedBridge.hookAllMethods(helper, "U", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam hook) {
                    try {
                        Object item = hook.args[0];
                        Object clip = hook.args.length > 1 ? hook.args[1] : null;
                        Object uri = XposedHelpers.callMethod(item, "getUri");
                        String type = null;
                        Throwable failure = null;
                        if (uri instanceof android.net.Uri && application != null) {
                            try {
                                type = application.getContentResolver().getType(
                                        (android.net.Uri) uri);
                            } catch (Throwable error) {
                                failure = error;
                            }
                        }
                        String declared = null;
                        try {
                            Object description = XposedHelpers.callMethod(clip, "getDescription");
                            declared = (String) XposedHelpers.callMethod(
                                    description, "getMimeType", 0);
                        } catch (Throwable ignored) {
                        }
                        diag("drag item uri=" + uri + " type=" + type
                                + " declared=" + declared
                                + (failure == null ? "" : " typeError=" + failure));
                        if (type == null && declared != null && declared.startsWith("image/")
                                && uri instanceof android.net.Uri) {
                            XposedHelpers.callMethod(hook.thisObject, "q", uri);
                            diag("drag fallback image path uri=" + uri);
                            hook.setResult(null);
                        }
                    } catch (Throwable error) {
                        diag("drag item hook failed " + error);
                    }
                }
            });
            for (String name : new String[]{"i0", "x"}) {
                XposedBridge.hookAllMethods(helper, name, new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam hook) {
                        diag("drag path=" + name);
                    }
                });
            }
            diag("DragHelper hooks installed");
        } catch (Throwable error) {
            diag("DragHelper hook failed " + error);
        }
    }

    /**
     * Fallback for launches that originate outside the assistant process (launcher icon,
     * assistant key, notifications). The activity is created on the caller display first;
     * move its task right after creation when OneStep lives elsewhere.
     */
    private static void hookMainActivityLifecycle(ClassLoader loader) {
        Class<?> mainActivity = XposedHelpers.findClassIfExists(MAIN_ACTIVITY, loader);
        if (mainActivity == null) {
            Log.w(TAG, "SpeechAssistMainActivity not found");
            return;
        }
        XC_MethodHook moveHook = new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam hook) {
                if (!(hook.thisObject instanceof Activity) || !isEnabled()) {
                    return;
                }
                final Activity activity = (Activity) hook.thisObject;
                activity.getWindow().getDecorView().postDelayed(
                        () -> moveTaskIfNeeded(activity), RETRY_MOVE_DELAY_MS);
            }
        };
        try {
            XposedBridge.hookAllMethods(mainActivity, "onCreate", moveHook);
            XposedBridge.hookAllMethods(mainActivity, "onNewIntent", moveHook);
            XposedBridge.hookAllMethods(mainActivity, "onResume", moveHook);
        } catch (Throwable error) {
            Log.w(TAG, "SpeechAssistMainActivity lifecycle hook unavailable", error);
        }
    }

    // ---------------------------------------------------------------- routing

    private static void redirect(Context context, Intent intent, XC_MethodHook.MethodHookParam hook,
                                 int optionsIndex) {
        if (!isEnabled() || context == null || intent == null) {
            return;
        }
        int target = targetDisplayId();
        boolean matched = targetsSpeechAssist(context, intent);
        diag("startActivity target=" + target + " matched=" + matched
                + " action=" + intent.getAction()
                + " component=" + intent.getComponent()
                + " package=" + intent.getPackage()
                + " optionsIndex=" + optionsIndex
                + " owner=" + context.getClass().getName());
        if (target <= Display.DEFAULT_DISPLAY || !matched) {
            return;
        }
        try {
            if (optionsIndex >= 0) {
                Object value = hook.args[optionsIndex];
                hook.args[optionsIndex] = withDisplay(
                        value instanceof Bundle ? (Bundle) value : null, target);
                diag("rewrote options display=" + target);
            }
        } catch (Throwable error) {
            diag("rewrite options failed " + error);
        }
    }

    private static Bundle withDisplay(Bundle existing, int displayId) {
        ActivityOptions options = null;
        if (existing != null) {
            try {
                options = (ActivityOptions) XposedHelpers.callStaticMethod(
                        ActivityOptions.class, "fromBundle", existing);
            } catch (Throwable ignored) {
                // Older builds may hide fromBundle; rebuild a basic option instead.
            }
        }
        if (options == null) {
            options = ActivityOptions.makeBasic();
        }
        options.setLaunchDisplayId(displayId);
        return options.toBundle();
    }

    private static boolean targetsSpeechAssist(Context context, Intent intent) {
        ComponentName component = intent.getComponent();
        if (component != null) {
            return TARGET_PACKAGE.equals(component.getPackageName());
        }
        String packageName = intent.getPackage();
        if (packageName != null && !TARGET_PACKAGE.equals(packageName)) {
            return false;
        }
        try {
            ResolveInfo info = context.getPackageManager().resolveActivity(
                    intent, PackageManager.MATCH_DEFAULT_ONLY);
            if (info != null && info.activityInfo != null) {
                return TARGET_PACKAGE.equals(info.activityInfo.packageName);
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    private static void moveTaskIfNeeded(Activity activity) {
        if (activity.isFinishing() || activity.isDestroyed()) {
            return;
        }
        int target = targetDisplayId();
        if (target <= Display.DEFAULT_DISPLAY) {
            return;
        }
        try {
            Display display = Build.VERSION.SDK_INT >= 30
                    ? activity.getDisplay()
                    : activity.getWindowManager().getDefaultDisplay();
            if (display != null && display.getDisplayId() == target) {
                return;
            }
        } catch (Throwable ignored) {
        }
        int taskId = activity.getTaskId();
        if (taskId <= 0) {
            return;
        }
        boolean moved = moveRootTaskToDisplay(taskId, target);
        diag("move task=" + taskId + " display=" + target + " moved=" + moved);
    }

    private static boolean moveRootTaskToDisplay(int taskId, int displayId) {
        Throwable last = null;
        for (String serviceClass : new String[]{
                "android.app.ActivityTaskManager", "android.app.ActivityManager"}) {
            try {
                Object service = Class.forName(serviceClass).getMethod("getService").invoke(null);
                if (service == null) {
                    continue;
                }
                for (String methodName : new String[]{"moveRootTaskToDisplay", "moveTaskToDisplay"}) {
                    for (Class<?>[] signature : new Class<?>[][]{
                            {int.class, int.class}, {int.class, int.class, int.class}}) {
                        try {
                            Method method = service.getClass().getMethod(methodName, signature);
                            method.setAccessible(true);
                            Object[] args = signature.length == 2
                                    ? new Object[]{taskId, displayId}
                                    : new Object[]{taskId, displayId, 0};
                            method.invoke(service, args);
                            return true;
                        } catch (NoSuchMethodException ignored) {
                        }
                    }
                }
            } catch (Throwable error) {
                last = error;
            }
        }
        if (last != null) {
            Throwable cause = last;
            while (cause instanceof java.lang.reflect.InvocationTargetException
                    && cause.getCause() != null) {
                cause = cause.getCause();
            }
            diag("move task to display " + displayId + " failed " + cause);
        }
        return false;
    }

    // ---------------------------------------------------------------- display

    private static boolean isEnabled() {
        if (!runtimeEnabled) {
            return false;
        }
        Application app = application;
        if (app == null) {
            return false;
        }
        ensureConfig(app);
        boolean enabled = SharedConfig.ENABLED && SharedConfig.USE_SPEECH_ASSIST_SCREEN;
        if (enabled != lastEnabled) {
            lastEnabled = enabled;
            diag("enabled=" + enabled + " master=" + SharedConfig.ENABLED
                    + " speechAssistSwitch=" + SharedConfig.USE_SPEECH_ASSIST_SCREEN
                    + " configLoaded=" + configLoaded);
        }
        return enabled;
    }

    private static void ensureConfig(Context context) {
        long now = SystemClock.uptimeMillis();
        if (configLoaded && now - configLoadedAt < CONFIG_REFRESH_MS) {
            return;
        }
        configLoadedAt = now;
        try {
            if (SharedConfig.loadConfig(context)) {
                configLoaded = true;
            }
        } catch (Throwable error) {
            Log.w(TAG, "shared config load failed", error);
        }
    }

    /** Display id currently hosting OneStep, or {@link Display#DEFAULT_DISPLAY}. */
    static int targetDisplayId() {
        return resolveDisplay(application);
    }

    /** Shared by the app-process hooks and the system_server hook. */
    public static int resolveDisplay(Context context) {
        if (context == null) {
            return Display.DEFAULT_DISPLAY;
        }
        long now = SystemClock.uptimeMillis();
        int cached = cachedDisplayId;
        DisplayManager manager = (DisplayManager) context.getSystemService(Context.DISPLAY_SERVICE);
        if (manager == null) {
            return Display.DEFAULT_DISPLAY;
        }
        try {
            // 1) OneStep MainActivity 自己发布的实际屏幕 id：外接虚拟屏场景下，其他进程的
            //    DisplayManager/窗口查询可能把「录制镜像屏」之类误判成宿主屏幕。
            int published = SpeechAssistSwitch.readHostDisplayId(context);
            if (published > Display.DEFAULT_DISPLAY) {
                Display display = manager.getDisplay(published);
                if (display != null && display.getState() == Display.STATE_ON) {
                    remember(display);
                    diag("resolved display via published id=" + published
                            + " name=" + display.getName());
                    return published;
                }
                diag("published display unavailable id=" + published);
            }
        } catch (Throwable error) {
            diag("published display lookup failed " + error);
        }
        if (cached > Display.DEFAULT_DISPLAY && now - cachedAt < DISPLAY_CACHE_TTL_MS) {
            Display display = manager.getDisplay(cached);
            if (display != null && (cachedDisplayName.isEmpty()
                    || cachedDisplayName.equals(display.getName()))) {
                return cached;
            }
        }
        try {
            // The display that hosts the OneStep MainActivity is the target: that is where the
            // 识屏 page and the OneStep UI are visible (the "OneStepSlot-*" virtual display is
            // only the inner workspace and may sit on another display).
            int taskDisplay = displayFromRunningTasks(context);
            if (taskDisplay > Display.DEFAULT_DISPLAY) {
                Display display = manager.getDisplay(taskDisplay);
                if (display != null) {
                    remember(display);
                    diag("resolved display via tasks id=" + taskDisplay
                            + " name=" + display.getName());
                    return taskDisplay;
                }
            }
            Display visible = displayHostingOneStep(manager);
            if (visible != null) {
                remember(visible);
                diag("resolved display via windows id=" + visible.getDisplayId()
                        + " name=" + visible.getName());
                return visible.getDisplayId();
            }
            diag("no OneStep display found; displays=" + describeDisplays(manager)
                    + " tasks=" + displayFromRunningTasks(context));
        } catch (Throwable error) {
            diag("display lookup failed " + error);
        }
        return Display.DEFAULT_DISPLAY;
    }

    private static Display displayHostingOneStep(DisplayManager manager) {
        try {
            Display anyWindow = null;
            for (Display display : manager.getDisplays()) {
                if (display == null || display.getDisplayId() == Display.DEFAULT_DISPLAY) {
                    continue;
                }
                // 关闭中的虚拟屏(例如 StarCore 的镜像录制屏)不是宿主屏幕，它上面的窗口查询
                // 还可能串到别的显示内容。
                if (display.getState() != Display.STATE_ON) {
                    continue;
                }
                int match = matchOneStepWindow(display.getDisplayId());
                if (match == 2) {
                    return display;
                }
                if (match == 1 && anyWindow == null) {
                    anyWindow = display;
                }
            }
            return anyWindow;
        } catch (Throwable ignored) {
        }
        return null;
    }

    /** 2 = OneStep MainActivity window, 1 = other OneStep window, 0 = none. */
    private static int matchOneStepWindow(int displayId) {
        try {
            Object manager = Class.forName("android.view.OplusWindowManager")
                    .getConstructor().newInstance();
            Object value = manager.getClass().getMethod("getVisibleWindowInfo", int.class)
                    .invoke(manager, displayId);
            if (!(value instanceof List)) {
                return 0;
            }
            int result = 0;
            for (Object window : (List<?>) value) {
                if (window == null || !ONESTEP_PACKAGE.equals(field(window, "packageName"))) {
                    continue;
                }
                Object component = field(window, "componentName");
                if (component instanceof ComponentName) {
                    String className = ((ComponentName) component).getClassName();
                    if (className != null && className.contains("MainActivity")) {
                        return 2;
                    }
                }
                result = 1;
            }
            return result;
        } catch (Throwable ignored) {
            return 0;
        }
    }

    private static int displayFromRunningTasks(Context context) {
        try {
            ActivityManager manager =
                    (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
            if (manager == null) {
                return Display.DEFAULT_DISPLAY;
            }
            List<ActivityManager.RunningTaskInfo> tasks =
                    manager.getRunningTasks(Integer.MAX_VALUE);
            if (tasks == null) {
                return Display.DEFAULT_DISPLAY;
            }
            int best = Display.DEFAULT_DISPLAY;
            for (ActivityManager.RunningTaskInfo task : tasks) {
                if (task == null || !isOneStepComponent(task.topActivity)
                        && !isOneStepComponent(task.baseActivity)) {
                    continue;
                }
                int display = displayOf(task);
                if (display <= Display.DEFAULT_DISPLAY) {
                    continue;
                }
                if (isOneStepComponent(task.topActivity)) {
                    return display;
                }
                if (best == Display.DEFAULT_DISPLAY) {
                    best = display;
                }
            }
            return best;
        } catch (Throwable ignored) {
            return Display.DEFAULT_DISPLAY;
        }
    }

    private static boolean isOneStepComponent(ComponentName component) {
        return component != null && ONESTEP_PACKAGE.equals(component.getPackageName())
                && component.getClassName() != null
                && component.getClassName().contains("MainActivity");
    }

    private static int displayOf(ActivityManager.RunningTaskInfo task) {
        try {
            Object value = field(task, "displayId");
            return value instanceof Number ? ((Number) value).intValue() : Display.DEFAULT_DISPLAY;
        } catch (Throwable ignored) {
            return Display.DEFAULT_DISPLAY;
        }
    }

    private static void remember(Display display) {
        cachedDisplayId = display.getDisplayId();
        String name = display.getName();
        cachedDisplayName = name == null ? "" : name;
        cachedAt = SystemClock.uptimeMillis();
    }

    private static Object field(Object target, String name) {
        Class<?> type = target.getClass();
        while (type != null) {
            try {
                Field field = type.getDeclaredField(name);
                field.setAccessible(true);
                return field.get(target);
            } catch (NoSuchFieldException ignored) {
                type = type.getSuperclass();
            } catch (Throwable ignored) {
                return null;
            }
        }
        return null;
    }

    private static String describeDisplays(DisplayManager manager) {
        try {
            StringBuilder builder = new StringBuilder();
            for (Display display : manager.getDisplays()) {
                if (display == null) {
                    continue;
                }
                if (builder.length() > 0) {
                    builder.append(',');
                }
                builder.append(display.getDisplayId()).append(':')
                        .append(display.getName());
                try {
                    builder.append("(state=").append(display.getState()).append(')');
                } catch (Throwable ignored) {
                }
            }
            return builder.toString();
        } catch (Throwable ignored) {
            return "?";
        }
    }

    /** Debug log: logcat, LSPosed log and an app-external file readable by MT. */
    private static void diag(String message) {
        Log.i(TAG, message);
        try {
            XposedBridge.log(TAG + ": " + message);
        } catch (Throwable ignored) {
        }
        Application app = application;
        if (app == null) {
            return;
        }
        synchronized (LOG_LOCK) {
            try {
                File dir = app.getExternalFilesDir(null);
                if (dir == null) {
                    return;
                }
                if (!dir.exists()) {
                    dir.mkdirs();
                }
                try (FileWriter writer = new FileWriter(
                        new File(dir, "onestep_speech_assist.log"), true)) {
                    writer.write(String.format(Locale.US, "%d %s%n",
                            System.currentTimeMillis(), message));
                }
            } catch (Throwable ignored) {
            }
        }
    }
}
