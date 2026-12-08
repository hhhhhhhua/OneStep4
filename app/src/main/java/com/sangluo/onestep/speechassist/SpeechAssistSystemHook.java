package com.sangluo.onestep.speechassist;

import android.app.ActivityOptions;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Bundle;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.Log;
import android.view.Display;

import com.sangluo.onestep.hook.config.SharedConfig;
import com.sangluo.onestep.utils.SysServiceObjUtil;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

/**
 * system_server side of the 小布助手 display routing.
 *
 * <p>Two entry points are handled. Normal activity launches go through
 * {@code ActivityTaskManagerService.startActivity*}, where the options bundle is rewritten.
 * ColorOS flexible windows (小窗) instead start the assistant from a PendingIntent sent by
 * system_server itself and skip those methods, so the same rewrite is applied on
 * {@code ActivityStarter}, the single funnel every launch passes through.
 */
public final class SpeechAssistSystemHook {
    private static final String TAG = "OneStepSpeechAssistSys";
    private static final String[] START_METHODS = {
            "startActivityAsUser",
            "startActivity",
            "startActivityAsCaller",
            "startActivityAndWait",
            "startActivityWithConfig",
    };
    private static final String[] STARTER_METHODS = {
            "execute",
            "executeRequest",
            "startActivityUnchecked",
    };
    private static final long CONFIG_RETRY_MS = 2000L;
    private static final String TRANSLATE_PACKAGE = "com.coloros.translate";
    private static final String TRANSLATE_PACKAGE_ALT = "com.oplus.translate";
    private static final String TRANSLATE_PANEL_ACTION =
            "oplus.intent.action.GLOBAL_TRANSLATION_PANEL";

    private static volatile boolean installed;
    private static volatile boolean switchResolved;
    private static volatile long configAttemptAt;
    private static volatile boolean lastEnabled;
    private static volatile String lastSource = "unset";
    private static volatile boolean xiaobuResolved;
    private static volatile boolean lastXiaobuEnabled;
    private static volatile long xiaobuAttemptAt;
    private static volatile boolean fieldsLogged;

    private SpeechAssistSystemHook() {
    }

    public static void hook(XC_LoadPackage.LoadPackageParam lpparam) {
        if (installed) {
            return;
        }
        installed = true;
        try {
            Class<?> activityTaskManager =
                    XposedHelpers.findClass("com.android.server.wm.ActivityTaskManagerService",
                            lpparam.classLoader);
            XC_MethodHook hook = new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    rewriteLaunch(param);
                }
            };
            int count = 0;
            for (String name : START_METHODS) {
                try {
                    XposedBridge.hookAllMethods(activityTaskManager, name, hook);
                    count++;
                } catch (Throwable ignored) {
                }
            }
            diag("system hooks installed on " + count + " methods");
            hookActivityStarter(lpparam.classLoader);
        } catch (Throwable error) {
            diag("system hook install failed " + error);
        }
    }

    // ------------------------------------------------------------ ATMS entry points

    private static void rewriteLaunch(XC_MethodHook.MethodHookParam param) {
        Object[] args = param.args;
        if (args == null) {
            return;
        }
        Intent intent = null;
        int optionsIndex = -1;
        for (int index = 0; index < args.length; index++) {
            Object value = args[index];
            if (intent == null && value instanceof Intent) {
                intent = (Intent) value;
            } else if (value instanceof Bundle) {
                optionsIndex = index;
            }
        }
        if (optionsIndex < 0) {
            // Launches without ActivityOptions pass a null bundle; the slot still exists in
            // the signature, so locate it by parameter type instead of by value.
            optionsIndex = bundleIndex(param);
        }
        if (intent == null || optionsIndex < 0) {
            return;
        }
        boolean translate = isTranslatePanelIntent(intent);
        if (!translate && !isTargetIntent(intent)) {
            return;
        }
        Context context = systemContext();
        boolean enabled = context != null
                && (translate ? isXiaobuEnabled(context) : isEnabled(context));
        diag("candidate action=" + intent.getAction() + " translate=" + translate
                + " component=" + intent.getComponent()
                + " context=" + (context == null ? "null" : "ok")
                + " enabled=" + enabled);
        if (!enabled) {
            return;
        }
        int displayId = SpeechAssistDisplay.resolveDisplay(context);
        diag("candidate resolved display=" + displayId);
        if (displayId <= Display.DEFAULT_DISPLAY) {
            return;
        }
        try {
            Object rawBundle = args[optionsIndex];
            Bundle bundle = rawBundle instanceof Bundle ? (Bundle) rawBundle : null;
            ActivityOptions options = null;
            if (bundle != null) {
                try {
                    options = (ActivityOptions) XposedHelpers.callStaticMethod(
                            ActivityOptions.class, "fromBundle", bundle);
                } catch (Throwable ignored) {
                }
            }
            if (options == null) {
                options = ActivityOptions.makeBasic();
            }
            int requested = -1;
            try {
                Object value = XposedHelpers.callMethod(options, "getLaunchDisplayId");
                if (value instanceof Integer) {
                    requested = (Integer) value;
                }
            } catch (Throwable ignored) {
            }
            if (requested > Display.DEFAULT_DISPLAY) {
                // Keep an explicit secondary-display choice made by the app itself.
                return;
            }
            options.setLaunchDisplayId(displayId);
            args[optionsIndex] = options.toBundle();
            diag("rewrite display=" + displayId + " action=" + intent.getAction()
                    + " component=" + intent.getComponent());
        } catch (Throwable error) {
            diag("rewrite failed " + error);
        }
    }

    // ------------------------------------------------------------ ActivityStarter funnel

    /**
     * ColorOS flexible windows start the activity from system_server through a PendingIntent
     * and never pass the {@code ActivityTaskManagerService.startActivity*} entry points, so
     * the display rewrite is applied on the funnel every launch uses instead.
     */
    private static void hookActivityStarter(ClassLoader loader) {
        Class<?> starter = XposedHelpers.findClassIfExists(
                "com.android.server.wm.ActivityStarter", loader);
        if (starter == null) {
            diag("ActivityStarter class not found");
            return;
        }
        for (String name : STARTER_METHODS) {
            try {
                XposedBridge.hookAllMethods(starter, name, new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        rewriteStarter(param);
                    }
                });
            } catch (Throwable ignored) {
            }
        }
        StringBuilder names = new StringBuilder();
        for (Method declared : starter.getDeclaredMethods()) {
            for (String name : STARTER_METHODS) {
                if (name.equals(declared.getName())) {
                    names.append(name).append('/')
                            .append(declared.getParameterCount()).append(' ');
                }
            }
        }
        diag("ActivityStarter hooks installed: " + names);
    }

    private static void rewriteStarter(XC_MethodHook.MethodHookParam param) {
        Object starter = param.thisObject;
        Object request = field(starter, "mRequest");
        if (request == null) {
            return;
        }
        Intent intent = (Intent) field(request, "intent");
        if (intent == null) {
            return;
        }
        boolean translate = isTranslatePanelIntent(intent);
        if (!translate && !isTargetIntent(intent)) {
            return;
        }
        Context context = systemContext();
        boolean enabled = context != null
                && (translate ? isXiaobuEnabled(context) : isEnabled(context));
        int displayId = enabled
                ? SpeechAssistDisplay.resolveDisplay(context) : Display.DEFAULT_DISPLAY;
        if (!fieldsLogged) {
            fieldsLogged = true;
            diag("starter fields: " + describeFields(starter));
            diag("request fields: " + describeFields(request));
        }
        if (!enabled || displayId <= Display.DEFAULT_DISPLAY) {
            diag("starter action=" + intent.getAction() + " enabled=" + enabled
                    + " target=" + displayId + " skipped");
            return;
        }
        String applied = forceDisplay(starter, request, displayId);
        diag("starter action=" + intent.getAction() + " display=" + displayId
                + " applied=" + applied);
    }

    /**
     * Forces the launch display through whatever field this ROM exposes. Options are only
     * touched when the launch already carries some, so the flexible window parameters are
     * preserved; otherwise the resolved task display area is redirected instead.
     */
    private static String forceDisplay(Object starter, Object request, int displayId) {
        try {
            String viaOptions = redirectOptions(starter, request, displayId);
            if (viaOptions != null) {
                return viaOptions;
            }
            Object area = launchTaskDisplayArea(starter, displayId);
            if (area != null) {
                for (Object owner : new Object[]{starter, request}) {
                    String name = setFieldOfType(owner, "TaskDisplayArea", area);
                    if (name != null) {
                        return "area." + name;
                    }
                }
            }
            for (Object owner : new Object[]{starter, request}) {
                String name = setIntField(owner, displayId, "DisplayId");
                if (name != null) {
                    return "int." + name;
                }
            }
        } catch (Throwable error) {
            diag("force display failed " + error);
        }
        return null;
    }

    private static String redirectOptions(Object starter, Object request, int displayId) {
        for (Object owner : new Object[]{request, starter}) {
            Class<?> type = owner.getClass();
            while (type != null) {
                for (Field field : type.getDeclaredFields()) {
                    String typeName = field.getType().getSimpleName();
                    if (!typeName.contains("SafeActivityOptions")
                            && !"ActivityOptions".equals(typeName)) {
                        continue;
                    }
                    try {
                        field.setAccessible(true);
                        Object value = field.get(owner);
                        ActivityOptions options = extractOptions(value);
                        if (options == null) {
                            continue;
                        }
                        Object requested = XposedHelpers.callMethod(
                                options, "getLaunchDisplayId");
                        if (requested instanceof Integer
                                && (Integer) requested > Display.DEFAULT_DISPLAY) {
                            return "options.keep";
                        }
                        options.setLaunchDisplayId(displayId);
                        Object replacement = buildOptions(field.getType(), options);
                        if (replacement == null) {
                            continue;
                        }
                        field.set(owner, replacement);
                        return "options." + field.getName();
                    } catch (Throwable error) {
                        diag("redirect options " + field.getName() + " failed " + error);
                    }
                }
                type = type.getSuperclass();
            }
        }
        return null;
    }

    private static ActivityOptions extractOptions(Object value) {
        if (value instanceof ActivityOptions) {
            return (ActivityOptions) value;
        }
        if (value == null) {
            return null;
        }
        Object original = field(value, "mOriginalOptions");
        if (original instanceof ActivityOptions) {
            return (ActivityOptions) original;
        }
        try {
            Object options = XposedHelpers.callMethod(value, "getOptions", 0);
            if (options instanceof ActivityOptions) {
                return (ActivityOptions) options;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static Object buildOptions(Class<?> type, ActivityOptions options) {
        if (type == ActivityOptions.class) {
            return options;
        }
        try {
            return type.getConstructor(ActivityOptions.class).newInstance(options);
        } catch (Throwable ignored) {
        }
        try {
            return XposedHelpers.callStaticMethod(type, "fromBundle", options.toBundle());
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static Object launchTaskDisplayArea(Object starter, int displayId) {
        try {
            Object root = field(starter, "mRootWindowContainer");
            if (root == null) {
                return null;
            }
            Object display = XposedHelpers.callMethod(root, "getDisplayContent", displayId);
            if (display == null) {
                return null;
            }
            return XposedHelpers.callMethod(display, "getDefaultTaskDisplayArea");
        } catch (Throwable error) {
            diag("display area lookup failed " + error);
            return null;
        }
    }

    private static String setFieldOfType(Object owner, String typeName, Object value) {
        if (owner == null) {
            return null;
        }
        Class<?> type = owner.getClass();
        while (type != null) {
            for (Field field : type.getDeclaredFields()) {
                if (!typeName.equals(field.getType().getSimpleName())) {
                    continue;
                }
                try {
                    field.setAccessible(true);
                    field.set(owner, value);
                    return field.getName();
                } catch (Throwable ignored) {
                }
            }
            type = type.getSuperclass();
        }
        return null;
    }

    private static String setIntField(Object owner, int value, String nameFilter) {
        if (owner == null) {
            return null;
        }
        Class<?> type = owner.getClass();
        while (type != null) {
            for (Field field : type.getDeclaredFields()) {
                if (field.getType() != int.class
                        || !field.getName().contains(nameFilter)) {
                    continue;
                }
                try {
                    field.setAccessible(true);
                    field.setInt(owner, value);
                    return field.getName();
                } catch (Throwable ignored) {
                }
            }
            type = type.getSuperclass();
        }
        return null;
    }

    private static String describeFields(Object target) {
        if (target == null) {
            return "null";
        }
        StringBuilder builder = new StringBuilder();
        builder.append(target.getClass().getSimpleName()).append(':');
        Class<?> type = target.getClass();
        while (type != null) {
            for (Field field : type.getDeclaredFields()) {
                builder.append(' ').append(field.getName()).append(':')
                        .append(field.getType().getSimpleName());
            }
            type = type.getSuperclass();
        }
        return builder.toString();
    }

    // ------------------------------------------------------------ shared helpers

    private static boolean isTargetIntent(Intent intent) {
        ComponentName component = intent.getComponent();
        if (component != null) {
            return SpeechAssistDisplay.TARGET_PACKAGE.equals(component.getPackageName());
        }
        String packageName = intent.getPackage();
        if (packageName != null) {
            return SpeechAssistDisplay.TARGET_PACKAGE.equals(packageName);
        }
        Context context = systemContext();
        if (context == null) {
            return false;
        }
        try {
            ResolveInfo info = context.getPackageManager().resolveActivity(
                    intent, PackageManager.MATCH_DEFAULT_ONLY);
            return info != null && info.activityInfo != null
                    && SpeechAssistDisplay.TARGET_PACKAGE.equals(info.activityInfo.packageName);
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** 识屏结果页的翻译面板；只在“使用小布识屏”打开时跟随 OneStep 的屏幕。 */
    private static boolean isTranslatePanelIntent(Intent intent) {
        if (!TRANSLATE_PANEL_ACTION.equals(intent.getAction())) {
            return false;
        }
        ComponentName component = intent.getComponent();
        String packageName = component != null
                ? component.getPackageName() : intent.getPackage();
        if (TRANSLATE_PACKAGE.equals(packageName) || TRANSLATE_PACKAGE_ALT.equals(packageName)) {
            return true;
        }
        Context context = systemContext();
        if (context == null) {
            return false;
        }
        try {
            ResolveInfo info = context.getPackageManager().resolveActivity(
                    intent, PackageManager.MATCH_DEFAULT_ONLY);
            if (info == null || info.activityInfo == null) {
                return false;
            }
            String resolved = info.activityInfo.packageName;
            return TRANSLATE_PACKAGE.equals(resolved) || TRANSLATE_PACKAGE_ALT.equals(resolved);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static Context systemContext() {
        try {
            return SysServiceObjUtil.getCurrentContext();
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static boolean isEnabled(Context context) {
        long now = SystemClock.uptimeMillis();
        if (!switchResolved || now - configAttemptAt >= CONFIG_RETRY_MS) {
            configAttemptAt = now;
            boolean enabled = false;
            try {
                enabled = resolveEnabled(context);
            } catch (Throwable error) {
                diag("config load failed " + error);
            }
            if (!switchResolved || enabled != lastEnabled) {
                diag("switch enabled=" + enabled + " master=" + SharedConfig.ENABLED
                        + " source=" + lastSource);
            }
            lastEnabled = enabled;
            switchResolved = true;
        }
        return lastEnabled;
    }

    private static boolean isXiaobuEnabled(Context context) {
        long now = SystemClock.uptimeMillis();
        if (!xiaobuResolved || now - xiaobuAttemptAt >= CONFIG_RETRY_MS) {
            xiaobuAttemptAt = now;
            boolean enabled = false;
            try {
                enabled = resolveXiaobuEnabled(context);
            } catch (Throwable error) {
                diag("xiaobu config load failed " + error);
            }
            lastXiaobuEnabled = enabled;
            xiaobuResolved = true;
        }
        return lastXiaobuEnabled;
    }

    private static boolean resolveXiaobuEnabled(Context context) {
        int published = SpeechAssistSwitch.readXiaobu(context);
        if (published >= 0) {
            return published == 1 && SharedConfig.ENABLED;
        }
        boolean loaded = false;
        try {
            loaded = SharedConfig.loadConfig(context);
        } catch (Throwable ignored) {
        }
        if (loaded) {
            diag("xiaobu switch from prefs enabled=" + SharedConfig.USE_XIAOBU_SCREEN);
        }
        return SharedConfig.ENABLED && SharedConfig.USE_XIAOBU_SCREEN;
    }

    /**
     * Resolution order matters: {@code Settings.Global} is written by the module UI through
     * root/Shizuku and is served in-process by system_server, while the RemotePreferences
     * provider lives in the OneStep app process and cannot be started from system_server.
     */
    private static boolean resolveEnabled(Context context) {
        int published = SpeechAssistSwitch.read(context);
        if (published >= 0) {
            lastSource = "global";
            return published == 1 && SharedConfig.ENABLED;
        }
        boolean loaded = false;
        try {
            loaded = SharedConfig.loadConfig(context);
        } catch (Throwable ignored) {
        }
        lastSource = loaded ? "prefs" : "prefs-cached";
        return SharedConfig.ENABLED && SharedConfig.USE_SPEECH_ASSIST_SCREEN;
    }

    /**
     * The compile-time api-82 stub does not expose {@code MethodHookParam.method}, but the
     * runtime (Aliuhook) class does, so read it reflectively to locate the options bundle in
     * the hooked signature when the caller passed {@code null}.
     */
    private static int bundleIndex(XC_MethodHook.MethodHookParam param) {
        try {
            Field field = param.getClass().getField("method");
            Object value = field.get(param);
            if (!(value instanceof Method)) {
                return -1;
            }
            Class<?>[] types = ((Method) value).getParameterTypes();
            for (int index = 0; index < types.length; index++) {
                if (types[index] == Bundle.class) {
                    return index;
                }
            }
        } catch (Throwable ignored) {
        }
        return -1;
    }

    private static Object field(Object target, String name) {
        if (target == null) {
            return null;
        }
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

    private static void diag(String message) {
        Log.i(TAG, message);
        try {
            XposedBridge.log(TAG + ": " + message);
        } catch (Throwable ignored) {
        }
    }
}
