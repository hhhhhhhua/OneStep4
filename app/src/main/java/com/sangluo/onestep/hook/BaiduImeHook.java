package com.sangluo.onestep.hook;

import android.app.Application;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.hardware.input.InputManager;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.Log;
import android.view.InputDevice;
import android.view.KeyEvent;

import com.sangluo.onestep.constant.CommonConstant;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

/**
 * Baidu Input Method (OPPO customized) integration for OneStep slots.
 *
 * <p>Targets exactly version 8.5.303.494 (versionCode 8912). When OneStep is active and an
 * external keyboard is connected, hardware input stays in Baidu's hard-keyboard candidate
 * state ({@code l20.c}): candidates are shown in Baidu's floating hard-keyboard candidate
 * window, the input method defaults to Wubi, and hardware shortcuts are limited to
 * Ctrl+Shift (Wubi/Pinyin toggle, mirrored to OneStep) and Shift tap (Chinese/English).</p>
 */
public final class BaiduImeHook {
    private static final String TAG = "OneStepBaiduIme";

    public static final String PACKAGE = "com.baidu.input_oppo";
    public static final String TARGET_VERSION_NAME = "8.5.303.494";
    public static final int TARGET_VERSION_CODE = 8912;

    /** Mirrored by OneStep MainActivity while it is resumed. */
    public static final String ACTIVE_GLOBAL_KEY = "onestep_baidu_ime_enhance_active";
    /** Host display showing OneStep; phone display 0 stays a normal IME when this is another display. */
    public static final String HOST_DISPLAY_GLOBAL_KEY = "onestep_baidu_ime_host_display";
    /** 1 when OneStep's host display is taller than wide (portrait). */
    public static final String HOST_PORTRAIT_GLOBAL_KEY =
            "onestep_baidu_ime_host_portrait";
    /** Broadcast sent to OneStep to show the current input method hint. */
    public static final String ACTION_MODE_HINT = "com.sangluo.onestep.action.IME_MODE_HINT";
    public static final String EXTRA_MODE = "mode";

    private static final int INDEX_PINYIN = 0;
    private static final int INDEX_ENGLISH = 1;
    private static final int INDEX_WUBI = 3;

    private static boolean installed;
    private static Context appContext;
    private static ClassLoader appClassLoader;
    private static Handler mainHandler;

    private static volatile int currentChineseIndex = INDEX_WUBI;
    private static volatile boolean englishMode;
    private static Boolean savedFloatFlag;
    private static Boolean savedFloatPref;

    private static boolean ctrlDown;
    private static boolean shiftDown;
    private static boolean altDown;
    private static boolean shiftUsedAsModifier;
    private static boolean ctrlShiftTriggered;
    private static final Set<Integer> consumedKeyUps = new HashSet<>();

    private static long lastKeyboardCheckUptime;
    private static boolean lastKeyboardConnected;
    private static long lastReapplyUptime;
    private static long lastHardEnforceUptime;
    private static final int SESSION_MODE_NONE = 0;
    private static final int SESSION_MODE_ONE_STEP = 1;
    private static final int SESSION_MODE_PHONE_FULL = 2;
    private static Object activeService;
    private static volatile boolean sessionEnhanced;
    private static volatile int sessionMode = SESSION_MODE_NONE;
    private static InputManager.InputDeviceListener inputDeviceListener;
    private static final java.util.List<java.lang.ref.WeakReference<Object>>
            hardCandidatePopups = new java.util.ArrayList<>();

    private static final ThreadLocal<Integer> SHOW_MODE = new ThreadLocal<>();

    private BaiduImeHook() {
    }

    public static void handleLoadPackage(XC_LoadPackage.LoadPackageParam lpparam) {
        if (!PACKAGE.equals(lpparam.packageName)) {
            return;
        }
        try {
            XposedHelpers.findAndHookMethod(Application.class, "attach",
                    Context.class, new XC_MethodHook() {
                        @Override
                        protected void afterHookedMethod(MethodHookParam param) {
                            if (!(param.thisObject instanceof Application)
                                    || param.args == null || param.args.length == 0
                                    || !(param.args[0] instanceof Context)) {
                                return;
                            }
                            install((Context) param.args[0], lpparam.classLoader);
                        }
                    });
        } catch (Throwable error) {
            Log.e(TAG, "Baidu IME attach hook failed", error);
        }
    }

    private static synchronized void install(Context context, ClassLoader classLoader) {
        if (installed) {
            return;
        }
        try {
            PackageInfo info = context.getPackageManager().getPackageInfo(PACKAGE, 0);
            if (info.versionCode != TARGET_VERSION_CODE
                    || !TARGET_VERSION_NAME.equals(info.versionName)) {
                XposedBridge.log(TAG + ": unsupported version " + info.versionName
                        + " (" + info.versionCode + "), expected "
                        + TARGET_VERSION_NAME + " (" + TARGET_VERSION_CODE + ")");
                return;
            }
        } catch (Throwable error) {
            XposedBridge.log(TAG + ": version check failed: " + error);
            return;
        }
        appContext = context.getApplicationContext() != null
                ? context.getApplicationContext() : context;
        appClassLoader = classLoader;
        mainHandler = new Handler(Looper.getMainLooper());
        try {
            Class<?> imeService = XposedHelpers.findClass("com.baidu.input_oppo.ImeService",
                    classLoader);
            hookStartInputView(imeService);
            hookKeys(imeService);
            hookFinishInput(imeService);
            hookFullscreenMode(imeService);
            hookEvaluateInputViewShown(imeService);
            hookFloatSetting();
            hookInputViewMutation(imeService);
            hookHardKeyboardEntry(imeService);
            hookHardKeyConfig();
            hookHardCandidatePopup();
            registerInputDeviceListener();
            installed = true;
            XposedBridge.log(TAG + ": hooks installed for " + TARGET_VERSION_NAME
                    + " (" + TARGET_VERSION_CODE + ")");
        } catch (Throwable error) {
            XposedBridge.log(TAG + ": hook install failed: " + error);
            Log.e(TAG, "hook install failed", error);
        }
    }

    private static void registerInputDeviceListener() {
        try {
            InputManager inputManager = (InputManager) appContext.getSystemService(
                    Context.INPUT_SERVICE);
            if (inputManager == null) {
                return;
            }
            inputDeviceListener = new InputManager.InputDeviceListener() {
                @Override
                public void onInputDeviceAdded(int deviceId) {
                    handleInputDeviceEvent();
                }

                @Override
                public void onInputDeviceRemoved(int deviceId) {
                    handleInputDeviceEvent();
                }

                @Override
                public void onInputDeviceChanged(int deviceId) {
                    handleInputDeviceEvent();
                }
            };
            inputManager.registerInputDeviceListener(inputDeviceListener, mainHandler);
        } catch (Throwable error) {
            Log.w(TAG, "register input device listener failed", error);
        }
    }

    private static void handleInputDeviceEvent() {
        lastKeyboardCheckUptime = 0;
        if (mainHandler != null) {
            mainHandler.postDelayed(BaiduImeHook::handleKeyboardModeTransition, 200L);
        }
    }

    private static void handleKeyboardModeTransition() {
        Object service = activeService;
        if (service == null || mainHandler == null) {
            return;
        }
        int mode = refreshSessionMode(service);
        if (mode == SESSION_MODE_NONE || !isInputViewShown(service)) {
            return;
        }
        if (mode == SESSION_MODE_PHONE_FULL) {
            schedulePhoneFullKeyboard(service, 0);
            return;
        }
        if (hasExternalKeyboard(appContext)) {
            dismissFloatPopup();
            restoreFloatPreference();
            setFloatFlag(false);
            if (!isHardState(service)) {
                dismissFloatPopup();
                enforceHardKeyboardState(service);
            }
            try {
                XposedHelpers.callMethod(service, "updateInputViewShown");
            } catch (Throwable ignored) {
            }
            scheduleHardKeyboardReady(service, 0);
        } else {
            scheduleWindowReady(service, 0);
        }
    }

    private static void dismissFloatPopup() {
        try {
            Class<?> uClass = XposedHelpers.findClass("mx.u", appClassLoader);
            Object manager = XposedHelpers.callStaticMethod(uClass, "c");
            if (manager != null) {
                XposedHelpers.callMethod(manager, "a");
            }
        } catch (Throwable ignored) {
        }
    }

    private static void hookHardCandidatePopup() {
        try {
            Class<?> ivA = XposedHelpers.findClass("iv.a", appClassLoader);
            XposedBridge.hookAllConstructors(ivA, new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    synchronized (hardCandidatePopups) {
                        hardCandidatePopups.add(
                                new java.lang.ref.WeakReference<>(param.thisObject));
                    }
                }
            });
            XposedHelpers.findAndHookMethod(ivA, "m", android.view.View.class,
                    new XC_MethodHook() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam param) {
                            if (sessionMode == SESSION_MODE_PHONE_FULL) {
                                dismissHardCandidatePopup(param.thisObject);
                                param.setResult(null);
                            }
                        }
                    });
        } catch (Throwable error) {
            Log.w(TAG, "hook hard candidate popup failed", error);
        }
    }

    private static void dismissHardCandidatePopup(Object manager) {
        if (manager == null) {
            return;
        }
        try {
            XposedHelpers.callMethod(manager, "dismiss");
        } catch (Throwable ignored) {
        }
    }

    private static void dismissAllHardCandidatePopups() {
        java.util.List<java.lang.ref.WeakReference<Object>> snapshot;
        synchronized (hardCandidatePopups) {
            if (hardCandidatePopups.isEmpty()) {
                return;
            }
            snapshot = new java.util.ArrayList<>(hardCandidatePopups);
        }
        for (java.lang.ref.WeakReference<Object> ref : snapshot) {
            Object manager = ref == null ? null : ref.get();
            if (manager != null) {
                dismissHardCandidatePopup(manager);
            }
        }
    }

    private static void hookStartInputView(Class<?> imeService) {
        XposedHelpers.findAndHookMethod(imeService, "onStartInputView",
                android.view.inputmethod.EditorInfo.class, new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        activeService = param.thisObject;
                        resetKeyState();
                        int previousMode = sessionMode;
                        int mode = refreshSessionMode(param.thisObject);
                        SHOW_MODE.set(mode);
                        if (mode == SESSION_MODE_PHONE_FULL
                                || (mode == SESSION_MODE_NONE
                                && previousMode != SESSION_MODE_NONE)) {
                            dismissAllHardCandidatePopups();
                        }
                        if (mode == SESSION_MODE_ONE_STEP) {
                            currentChineseIndex = INDEX_WUBI;
                            englishMode = false;
                            if (hasExternalKeyboard(appContext)) {
                                restoreFloatPreference();
                                setFloatFlag(false);
                            } else {
                                applyFloatPreference(true);
                                setFloatFlag(true);
                            }
                        } else if (mode == SESSION_MODE_PHONE_FULL) {
                            applyFloatPreference(false);
                            setFloatFlag(false);
                        } else {
                            restoreFloatPreference();
                            restoreFloatFlag();
                        }
                    }

                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        final Object service = param.thisObject;
                        activeService = service;
                        Integer modeBox = SHOW_MODE.get();
                        SHOW_MODE.remove();
                        int mode = modeBox == null ? SESSION_MODE_NONE : modeBox;
                        if (mainHandler == null) {
                            return;
                        }
                        if (mode == SESSION_MODE_PHONE_FULL) {
                            dismissAllHardCandidatePopups();
                        }
                        if (mode == SESSION_MODE_ONE_STEP) {
                            if (hasExternalKeyboard(appContext)) {
                                mainHandler.postDelayed(
                                        () -> scheduleHardKeyboardReady(service, 0), 50L);
                            } else {
                                mainHandler.postDelayed(
                                        () -> scheduleWindowReady(service, 0), 50L);
                            }
                        } else if (mode == SESSION_MODE_PHONE_FULL) {
                            applyFloatPreference(false);
                            setFloatFlag(false);
                            mainHandler.postDelayed(
                                    () -> schedulePhoneFullKeyboard(service, 0), 50L);
                        } else {
                            restoreFloatPreference();
                            restoreFloatFlag();
                            mainHandler.postDelayed(
                                    () -> exitFloatIfNeeded(service), 80L);
                        }
                    }
                });
    }

    private static boolean isInputViewShown(Object service) {
        try {
            return Boolean.TRUE.equals(
                    XposedHelpers.callMethod(service, "isInputViewShown"));
        } catch (Throwable error) {
            return false;
        }
    }

    private static boolean isServiceReady(Object service) {
        try {
            if (settingsImpl() == null || currentInputTypeName(service) == null) {
                return false;
            }
            if (!isInputViewShown(service)) {
                return false;
            }
            android.view.View view = actualInputView(service);
            return view != null && view.isAttachedToWindow();
        } catch (Throwable error) {
            return false;
        }
    }

    private static android.view.View actualInputView(Object service) {
        try {
            Object view = XposedHelpers.getObjectField(service, "mInputView");
            if (view instanceof android.view.View) {
                return (android.view.View) view;
            }
        } catch (Throwable ignored) {
        }
        try {
            Object manager = XposedHelpers.callMethod(service, "getKeymapViewManager");
            Object view = manager == null ? null : XposedHelpers.getObjectField(manager, "e");
            if (view instanceof android.view.View) {
                return (android.view.View) view;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static void scheduleHardKeyboardReady(final Object service, final int attempt) {
        if (mainHandler == null || !isEnhanceActive(service)) {
            return;
        }
        if (!isServiceReady(service)) {
            if (attempt < 80) {
                mainHandler.postDelayed(
                        () -> scheduleHardKeyboardReady(service, attempt + 1), 100L);
            }
            return;
        }
        setFloatFlag(false);
        if (!isHardState(service)) {
            dismissFloatPopup();
            enforceHardKeyboardState(service);
            try {
                XposedHelpers.callMethod(service, "updateInputViewShown");
            } catch (Throwable ignored) {
            }
            if (attempt < 80) {
                mainHandler.postDelayed(
                        () -> scheduleHardKeyboardReady(service, attempt + 1), 100L);
                return;
            }
        }
        if (!"五笔".equals(currentInputTypeName(service))) {
            applyHardInputType(service, INDEX_WUBI);
        }
        mainHandler.postDelayed(() -> verifyHardKeyboard(service, 0), 400L);
    }

    private static void verifyHardKeyboard(final Object service, final int attempt) {
        if (mainHandler == null || !isHardKeyboardMode(service)
                || !isInputViewShown(service)) {
            return;
        }
        setFloatFlag(false);
        if (!isHardState(service)) {
            dismissFloatPopup();
            enforceHardKeyboardState(service);
            try {
                XposedHelpers.callMethod(service, "updateInputViewShown");
            } catch (Throwable ignored) {
            }
        }
        if (!"五笔".equals(currentInputTypeName(service))) {
            applyHardInputType(service, INDEX_WUBI);
        }
        if (attempt < 3) {
            mainHandler.postDelayed(() -> verifyHardKeyboard(service, attempt + 1), 400L);
        }
    }

    private static boolean isFloatState(Object service) {
        try {
            Object state = XposedHelpers.callMethod(service, "getCurentState");
            Class<?> floatState = XposedHelpers.findClass("l20.b", appClassLoader);
            return state != null && floatState.isInstance(state);
        } catch (Throwable error) {
            return false;
        }
    }

    private static String stateClassName(Object service) {
        try {
            Object state = XposedHelpers.callMethod(service, "getCurentState");
            return state == null ? "null" : state.getClass().getName();
        } catch (Throwable error) {
            return "err:" + error;
        }
    }

    private static android.view.View floatKeyboardView() {
        try {
            Class<?> uClass = XposedHelpers.findClass("mx.u", appClassLoader);
            Object manager = XposedHelpers.callStaticMethod(uClass, "c");
            if (manager == null) {
                return null;
            }
            Object w = XposedHelpers.getObjectField(manager, "a");
            if (w == null) {
                return null;
            }
            Object view = XposedHelpers.getObjectField(w, "i");
            return view instanceof android.view.View ? (android.view.View) view : null;
        } catch (Throwable error) {
            return null;
        }
    }

    private static boolean isFloatKeyboardActuallyVisible() {
        android.view.View view = floatKeyboardView();
        return view != null && view.getVisibility() == android.view.View.VISIBLE
                && view.getParent() != null && view.getWidth() > 0 && view.getHeight() > 0
                && view.isAttachedToWindow();
    }

    private static void nudgeFloatUi(Object service) {
        try {
            android.view.View iv = actualInputView(service);
            if (iv != null) {
                iv.requestLayout();
                iv.invalidate();
                android.view.ViewParent parent = iv.getParent();
                if (parent instanceof android.view.View) {
                    ((android.view.View) parent).invalidate();
                }
            }
            Object o = XposedHelpers.getObjectField(service, "o");
            if (o instanceof android.view.View) {
                ((android.view.View) o).invalidate();
            }
            Object v = XposedHelpers.getObjectField(service, "v");
            if (v instanceof android.view.View) {
                ((android.view.View) v).invalidate();
            }
        } catch (Throwable ignored) {
        }
    }

    private static void enterFloatIfNeeded(Object service) {
        if (isFloatState(service)) {
            nudgeFloatUi(service);
            return;
        }
        try {
            Object target = XposedHelpers.callMethod(service, "getFloatCandState");
            XposedHelpers.callMethod(service, "changeCandState", target);
            XposedHelpers.callMethod(service, "reloadSkin", (byte) 3);
            XposedHelpers.callMethod(service, "updateInputViewShown");
            nudgeFloatUi(service);
        } catch (Throwable error) {
            Log.w(TAG, "enter float mode failed", error);
        }
    }

    private static void recoverFloatPopup(Object service) {
        try {
            Class<?> uClass = XposedHelpers.findClass("mx.u", appClassLoader);
            Object manager = XposedHelpers.callStaticMethod(uClass, "c");
            if (manager != null) {
                XposedHelpers.callMethod(manager, "a");
            }
            applyFloatPreference(true);
            setFloatFlag(true);
            if (!isFloatState(service)) {
                enterFloatIfNeeded(service);
            } else {
                nudgeFloatUi(service);
                XposedHelpers.callMethod(service, "updateInputViewShown");
            }
            if (mainHandler != null) {
                mainHandler.postDelayed(() -> {
                    if (isEnhanceActive(service)) {
                        nudgeFloatUi(service);
                    }
                }, 100L);
            }
        } catch (Throwable error) {
            Log.w(TAG, "recoverFloatPopup failed", error);
        }
    }

    private static void exitFloatIfNeeded(Object service) {
        restoreFloatPreference();
        restoreFloatFlag();
        if (!isFloatState(service)) {
            return;
        }
        try {
            Object target = XposedHelpers.callMethod(service, "getStandardCandState");
            XposedHelpers.callMethod(service, "changeCandState", target);
            XposedHelpers.callMethod(service, "reloadSkin", (byte) 3);
            XposedHelpers.callMethod(service, "updateInputViewShown");
        } catch (Throwable error) {
            Log.w(TAG, "exit float mode failed", error);
        }
    }

    private static void scheduleWindowReady(final Object service, final int attempt) {
        if (mainHandler == null || !isEnhanceActive(service)
                || hasExternalKeyboard(appContext)) {
            return;
        }
        if (!isServiceReady(service)) {
            if (attempt < 80) {
                mainHandler.postDelayed(
                        () -> scheduleWindowReady(service, attempt + 1), 100L);
            }
            return;
        }
        applyFloatPreference(true);
        setFloatFlag(true);
        String state = stateClassName(service);
        if (isFloatState(service)) {
            scheduleAfterFloatShown(service, 0);
            return;
        }
        if ("l20.c".equals(state)) {
            try {
                XposedHelpers.callMethod(service, "exitPadHardKeyboardToSoft");
            } catch (Throwable error) {
                Log.w(TAG, "exitPadHardKeyboardToSoft failed", error);
            }
            mainHandler.postDelayed(
                    () -> scheduleWindowReady(service, attempt + 1), 120L);
            return;
        }
        android.view.View iv = actualInputView(service);
        boolean standardReady = iv != null && iv.getWidth() > 0 && iv.getHeight() > 0
                && iv.isAttachedToWindow();
        if (standardReady || attempt >= 40) {
            enterFloatIfNeeded(service);
            scheduleAfterFloatShown(service, 0);
            return;
        }
        mainHandler.postDelayed(
                () -> scheduleWindowReady(service, attempt + 1), 100L);
    }

    private static void scheduleAfterFloatShown(final Object service, final int attempt) {
        if (mainHandler == null || !isEnhanceActive(service)
                || hasExternalKeyboard(appContext)) {
            return;
        }
        applyFloatPreference(true);
        setFloatFlag(true);
        if (!isFloatState(service)) {
            enterFloatIfNeeded(service);
        } else {
            nudgeFloatUi(service);
        }
        if (!isFloatKeyboardActuallyVisible()) {
            if (attempt == 10 || attempt == 20) {
                recoverFloatPopup(service);
            }
            if (attempt < 30) {
                mainHandler.postDelayed(
                        () -> scheduleAfterFloatShown(service, attempt + 1), 100L);
                return;
            }
        }
        scheduleWindowWubi(service, 0);
    }

    private static void scheduleWindowWubi(final Object service, final int attempt) {
        if (mainHandler == null || !isEnhanceActive(service)
                || hasExternalKeyboard(appContext)) {
            return;
        }
        setFloatFlag(true);
        if (!isFloatState(service)) {
            enterFloatIfNeeded(service);
        }
        String type = currentInputTypeName(service);
        if (!"五笔".equals(type)) {
            applySoftInputType(service, INDEX_WUBI);
            type = currentInputTypeName(service);
        }
        boolean shown = isFloatKeyboardActuallyVisible();
        if ((!shown || !"五笔".equals(type)) && attempt < 20) {
            if (!shown && (attempt == 5 || attempt == 12)) {
                recoverFloatPopup(service);
            }
            mainHandler.postDelayed(
                    () -> scheduleWindowWubi(service, attempt + 1), 150L);
            return;
        }
        scheduleWindowHealthCheck(service, 0);
    }

    private static void scheduleWindowHealthCheck(final Object service, final int attempt) {
        if (mainHandler == null || !isEnhanceActive(service)
                || hasExternalKeyboard(appContext)
                || attempt > 10 || !isInputViewShown(service)) {
            return;
        }
        setFloatFlag(true);
        if (!isFloatState(service)) {
            enterFloatIfNeeded(service);
        }
        if (!isFloatKeyboardActuallyVisible()) {
            if (attempt < 4) {
                recoverFloatPopup(service);
            }
            mainHandler.postDelayed(
                    () -> scheduleWindowHealthCheck(service, attempt + 1), 350L);
            return;
        }
        if (attempt < 3) {
            mainHandler.postDelayed(
                    () -> scheduleWindowHealthCheck(service, attempt + 1), 350L);
        }
    }

    private static boolean isHardState(Object service) {
        return "l20.c".equals(stateClassName(service));
    }

    private static void enforceHardKeyboardState(Object service) {
        if (!isHardKeyboardMode(service) || isHardState(service)) {
            return;
        }
        try {
            XposedHelpers.callMethod(service, "enterPadHardKeyboard", false);
        } catch (Throwable error) {
            Log.w(TAG, "enterPadHardKeyboard enforce failed", error);
        }
    }

    private static void scheduleHardEnforce(final Object service) {
        if (mainHandler == null || !isHardKeyboardMode(service)) {
            return;
        }
        long now = SystemClock.uptimeMillis();
        if (now - lastHardEnforceUptime < 250L) {
            return;
        }
        lastHardEnforceUptime = now;
        mainHandler.postDelayed(() -> {
            if (!isHardKeyboardMode(service)) {
                return;
            }
            if (!isHardState(service)) {
                enforceHardKeyboardState(service);
            }
            try {
                XposedHelpers.callMethod(service, "updateInputViewShown");
            } catch (Throwable ignored) {
            }
        }, 60L);
    }

    private static void hookInputViewMutation(Class<?> imeService) {
        try {
            XposedHelpers.findAndHookMethod(imeService, "removeViewFromParent",
                    android.view.View.class, new XC_MethodHook() {
                        @Override
                        protected void afterHookedMethod(MethodHookParam param) {
                            Object v = param.args[0];
                            if (v != null && isEnhanceActive(param.thisObject)) {
                                String cn = v.getClass().getName();
                                if ("l30.b".equals(cn) || "l30.a".equals(cn)) {
                                    scheduleReapply(param.thisObject, 300L);
                                }
                            }
                        }
                    });
        } catch (Throwable error) {
            Log.w(TAG, "hook removeViewFromParent failed", error);
        }
        try {
            Class<?> dClass = XposedHelpers.findClass("l20.d", appClassLoader);
            XposedHelpers.findAndHookMethod(imeService, "changeCandState", dClass,
                    new XC_MethodHook() {
                        @Override
                        protected void afterHookedMethod(MethodHookParam param) {
                            int mode = refreshSessionMode(param.thisObject);
                            if (mode == SESSION_MODE_ONE_STEP
                                    && hasExternalKeyboard(appContext)) {
                                scheduleHardEnforce(param.thisObject);
                            } else if (mode == SESSION_MODE_PHONE_FULL
                                    && (isFloatState(param.thisObject)
                                    || !"l20.i".equals(stateClassName(param.thisObject)))) {
                                schedulePhoneFullKeyboard(param.thisObject, 0);
                            }
                        }
                    });
        } catch (Throwable error) {
            Log.w(TAG, "hook changeCandState failed", error);
        }
        try {
            XposedHelpers.findAndHookMethod(imeService, "setInputView",
                    android.view.View.class, new XC_MethodHook() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam param) {
                            if (!isHardKeyboardMode(param.thisObject)) {
                                return;
                            }
                            Object v = param.args[0];
                            if (v != null && "l30.b".equals(v.getClass().getName())) {
                                Object fake = XposedHelpers.getObjectField(
                                        param.thisObject, "o");
                                if (fake instanceof android.view.View) {
                                    param.args[0] = fake;
                                }
                            }
                        }
                    });
        } catch (Throwable error) {
            Log.w(TAG, "hook setInputView guard failed", error);
        }
    }

    private static void scheduleReapply(final Object service, final long delayMs) {
        if (mainHandler == null || service == null || !isEnhanceActive(service)
                || !isInputViewShown(service)) {
            return;
        }
        long now = SystemClock.uptimeMillis();
        if (now - lastReapplyUptime < 500L) {
            return;
        }
        lastReapplyUptime = now;
        final boolean hard = hasExternalKeyboard(appContext);
        mainHandler.postDelayed(() -> {
            if (hard) {
                scheduleHardKeyboardReady(service, 0);
            } else {
                scheduleWindowReady(service, 0);
            }
        }, delayMs);
    }

    private static void hookHardKeyConfig() {
        try {
            Class<?> fvD = XposedHelpers.findClass("fv.d", appClassLoader);
            XposedHelpers.findAndHookMethod(fvD, "a",
                    android.content.res.Resources.class, new XC_MethodHook() {
                        @Override
                        protected void afterHookedMethod(MethodHookParam param) {
                            if (!isOneStepGlobalActive()) {
                                return;
                            }
                            try {
                                java.lang.reflect.Field aField = fvD.getDeclaredField("a");
                                aField.setAccessible(true);
                                if (aField.getByte(param.thisObject) == 0) {
                                    aField.setByte(param.thisObject, (byte) 2);
                                }
                            } catch (Throwable error) {
                                Log.w(TAG, "adjust fv.d.a failed", error);
                            }
                        }
                    });
        } catch (Throwable error) {
            Log.w(TAG, "hook fv.d.a failed", error);
        }
        try {
            Class<?> fvC = XposedHelpers.findClass("fv.c", appClassLoader);
            XposedHelpers.findAndHookMethod(fvC, "o", int.class,
                    KeyEvent.class, new XC_MethodHook() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam param) {
                            if (isOneStepGlobalActive()) {
                                ensureHardKeyAdapter(param.thisObject);
                            }
                        }
                    });
        } catch (Throwable error) {
            Log.w(TAG, "hook fv.c.o failed", error);
        }
    }

    private static void ensureHardKeyAdapter(Object fvC) {
        try {
            Class<?> fvD = XposedHelpers.findClass("fv.d", appClassLoader);
            Class<?> fvB = XposedHelpers.findClass("fv.b", appClassLoader);
            Object config = XposedHelpers.getStaticObjectField(fvB, "h");
            if (config != null) {
                java.lang.reflect.Field aField = fvD.getDeclaredField("a");
                aField.setAccessible(true);
                if (aField.getByte(config) == 0) {
                    aField.setByte(config, (byte) 2);
                }
            }
            Object fvA = XposedHelpers.getObjectField(fvC, "c");
            if (fvA == null) {
                return;
            }
            Object adapter = XposedHelpers.getObjectField(fvA, "b");
            if (adapter != null) {
                return;
            }
            Object p7i = XposedHelpers.getObjectField(fvA, "c");
            if (p7i == null) {
                try {
                    Class<?> p7Class = XposedHelpers.findClass("p7.i", appClassLoader);
                    p7i = XposedHelpers.callStaticMethod(p7Class, "z");
                } catch (Throwable ignored) {
                }
            }
            if (p7i != null) {
                XposedHelpers.callMethod(p7i, "B");
            }
        } catch (Throwable error) {
            Log.w(TAG, "ensureHardKeyAdapter failed", error);
        }
    }

    private static void hookHardKeyboardEntry(Class<?> imeService) {
        try {
            XposedHelpers.findAndHookMethod(imeService, "enterPadHardKeyboard",
                    boolean.class, new XC_MethodHook() {
                        @Override
                        protected void afterHookedMethod(MethodHookParam param) {
                            if (isEnhanceActive(param.thisObject)) {
                                scheduleReapply(param.thisObject, 50L);
                            }
                        }
                    });
        } catch (Throwable error) {
            Log.w(TAG, "hook enterPadHardKeyboard failed", error);
        }
    }

    private static void hookEvaluateInputViewShown(Class<?> imeService) {
        try {
            XposedHelpers.findAndHookMethod(imeService, "onEvaluateInputViewShown",
                    new XC_MethodHook() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam param) {
                            int mode = refreshSessionMode(param.thisObject);
                            if (mode == SESSION_MODE_PHONE_FULL) {
                                param.setResult(true);
                                return;
                            }
                            if (mode != SESSION_MODE_ONE_STEP) {
                                return;
                            }
                            if (hasExternalKeyboard(appContext)) {
                                param.setResult(isHardState(param.thisObject));
                            } else {
                                param.setResult(true);
                            }
                        }
                    });
            XposedHelpers.findAndHookMethod(imeService, "onEvaluateInputViewShownSuper",
                    new XC_MethodHook() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam param) {
                            int mode = refreshSessionMode(param.thisObject);
                            if (mode == SESSION_MODE_PHONE_FULL) {
                                param.setResult(true);
                            } else if (mode == SESSION_MODE_ONE_STEP
                                    && hasExternalKeyboard(appContext)) {
                                param.setResult(false);
                            }
                        }
                    });
        } catch (Throwable error) {
            Log.w(TAG, "hook evaluate input view shown failed", error);
        }
    }

    private static void hookFullscreenMode(Class<?> imeService) {
        try {
            XposedHelpers.findAndHookMethod(imeService, "onEvaluateFullscreenMode",
                    new XC_MethodHook() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam param) {
                            if (isEnhanceActive(param.thisObject)) {
                                param.setResult(false);
                            }
                        }
                    });
        } catch (Throwable error) {
            Log.w(TAG, "hook fullscreen mode failed", error);
        }
    }

    private static void hookFinishInput(Class<?> imeService) {
        try {
            XposedHelpers.findAndHookMethod(imeService, "onFinishInput", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    resetKeyState();
                }
            });
        } catch (Throwable ignored) {
        }
    }

    private static void hookFloatSetting() {
        try {
            Class<?> mxO = XposedHelpers.findClass("mx.o", appClassLoader);
            XposedHelpers.findAndHookMethod(mxO, "l", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    int mode = sessionMode;
                    if (mode == SESSION_MODE_ONE_STEP) {
                        param.setResult(!hasExternalKeyboard(appContext));
                    } else if (mode == SESSION_MODE_PHONE_FULL) {
                        param.setResult(false);
                    }
                }
            });
            XposedHelpers.findAndHookMethod(mxO, "n", boolean.class, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    int mode = sessionMode;
                    if (mode == SESSION_MODE_ONE_STEP) {
                        param.args[0] = !hasExternalKeyboard(appContext);
                    } else if (mode == SESSION_MODE_PHONE_FULL) {
                        param.args[0] = false;
                    }
                }
            });
        } catch (Throwable error) {
            Log.w(TAG, "hook float setting failed", error);
        }
        try {
            Class<?> wClass = XposedHelpers.findClass("mx.w", appClassLoader);
            XposedHelpers.findAndHookMethod(wClass, "setSoftViewVisible", int.class,
                    new XC_MethodHook() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam param) {
                            if (isHardKeyboardMode()) {
                                param.args[0] = android.view.View.GONE;
                            }
                        }
                    });
        } catch (Throwable error) {
            Log.w(TAG, "hook setSoftViewVisible failed", error);
        }
    }

    private static void hookKeys(Class<?> imeService) {
        XposedHelpers.findAndHookMethod(imeService, "onKeyDown", int.class,
                KeyEvent.class, new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        if (!isEnhanceActive(param.thisObject)) {
                            resetKeyState();
                            return;
                        }
                        int keyCode = (Integer) param.args[0];
                        KeyEvent event = (KeyEvent) param.args[1];
                        if (event == null) {
                            return;
                        }
                        if (handleKeyDown(param.thisObject, keyCode, event)) {
                            param.setResult(true);
                        }
                    }
                });
        XposedHelpers.findAndHookMethod(imeService, "onKeyUp", int.class,
                KeyEvent.class, new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        if (!isEnhanceActive(param.thisObject)) {
                            resetKeyState();
                            return;
                        }
                        int keyCode = (Integer) param.args[0];
                        KeyEvent event = (KeyEvent) param.args[1];
                        if (event == null) {
                            return;
                        }
                        if (handleKeyUp(param.thisObject, keyCode, event)) {
                            param.setResult(true);
                        }
                    }
                });
    }

    private static boolean handleKeyDown(Object service, int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_CTRL_LEFT || keyCode == KeyEvent.KEYCODE_CTRL_RIGHT) {
            ctrlDown = true;
            if (shiftDown && !ctrlShiftTriggered) {
                ctrlShiftTriggered = true;
                toggleChineseMethod(service);
            }
            return ctrlShiftTriggered;
        }
        if (keyCode == KeyEvent.KEYCODE_SHIFT_LEFT || keyCode == KeyEvent.KEYCODE_SHIFT_RIGHT) {
            shiftDown = true;
            shiftUsedAsModifier = false;
            if (ctrlDown && !ctrlShiftTriggered) {
                ctrlShiftTriggered = true;
                toggleChineseMethod(service);
            }
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_ALT_LEFT || keyCode == KeyEvent.KEYCODE_ALT_RIGHT) {
            altDown = true;
            return false;
        }
        if (ctrlShiftTriggered) {
            return true;
        }
        if (shiftDown) {
            shiftUsedAsModifier = true;
        }
        if (altDown) {
            markConsumedKeyUp(keyCode);
            return true;
        }
        if (shiftDown && (keyCode == KeyEvent.KEYCODE_ENTER
                || keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER)) {
            markConsumedKeyUp(keyCode);
            return true;
        }
        return false;
    }

    private static boolean handleKeyUp(Object service, int keyCode, KeyEvent event) {
        if (consumedKeyUps.remove(keyCode)) {
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_CTRL_LEFT || keyCode == KeyEvent.KEYCODE_CTRL_RIGHT) {
            ctrlDown = false;
            boolean consume = ctrlShiftTriggered;
            if (!ctrlDown && !shiftDown) {
                ctrlShiftTriggered = false;
            }
            return consume;
        }
        if (keyCode == KeyEvent.KEYCODE_SHIFT_LEFT || keyCode == KeyEvent.KEYCODE_SHIFT_RIGHT) {
            shiftDown = false;
            if (!ctrlShiftTriggered && !altDown && !shiftUsedAsModifier) {
                toggleChineseEnglish(service);
            }
            shiftUsedAsModifier = false;
            if (!ctrlDown && !shiftDown) {
                ctrlShiftTriggered = false;
            }
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_ALT_LEFT || keyCode == KeyEvent.KEYCODE_ALT_RIGHT) {
            altDown = false;
            return false;
        }
        return ctrlShiftTriggered;
    }

    private static void markConsumedKeyUp(int keyCode) {
        if (consumedKeyUps.size() > 32) {
            consumedKeyUps.clear();
        }
        consumedKeyUps.add(keyCode);
    }

    private static void resetKeyState() {
        ctrlDown = false;
        shiftDown = false;
        altDown = false;
        shiftUsedAsModifier = false;
        ctrlShiftTriggered = false;
        consumedKeyUps.clear();
    }

    private static void toggleChineseMethod(Object service) {
        currentChineseIndex = currentChineseIndex == INDEX_WUBI
                ? INDEX_PINYIN : INDEX_WUBI;
        englishMode = false;
        applyInputType(service, currentChineseIndex);
        sendModeHint(currentChineseIndex == INDEX_WUBI ? "五笔" : "拼音");
    }

    private static void toggleChineseEnglish(Object service) {
        englishMode = !englishMode;
        applyInputType(service, englishMode ? INDEX_ENGLISH : currentChineseIndex);
        sendModeHint(englishMode ? "英文" : (currentChineseIndex == INDEX_WUBI ? "五笔" : "拼音"));
    }

    private static void applyInputType(Object service, int index) {
        if (hasExternalKeyboard(appContext)) {
            applyHardInputType(service, index);
        } else {
            applySoftInputType(service, index);
        }
    }

    private static void applySoftInputType(Object service, int index) {
        try {
            XposedHelpers.callMethod(service, "switchKeymapByOptionId", (byte) index);
        } catch (Throwable error) {
            applyHardInputType(service, index);
        }
    }

    private static void applyHardInputType(Object service, int index) {
        try {
            Object y = XposedHelpers.getObjectField(service, "y");
            if (y == null) {
                return;
            }
            XposedHelpers.callMethod(y, "t", (byte) index);
            Object x = XposedHelpers.getObjectField(service, "x");
            if (x != null) {
                XposedHelpers.callMethod(x, "S", 180);
                XposedHelpers.callMethod(x, "g1");
            }
        } catch (Throwable error) {
            Log.w(TAG, "apply hard input type failed index=" + index, error);
        }
    }

    private static String currentInputTypeName(Object service) {
        try {
            Object state = XposedHelpers.getObjectField(service, "y");
            if (state != null) {
                Object typeValue = XposedHelpers.getObjectField(state, "b");
                byte type = typeValue instanceof Number ? ((Number) typeValue).byteValue() : 0;
                if (type != 0) {
                    return inputTypeNameFromOption(type);
                }
            }
        } catch (Throwable ignored) {
        }
        try {
            Class<?> lClass = XposedHelpers.findClass("vv.l", appClassLoader);
            Object active = XposedHelpers.callStaticMethod(lClass, "b");
            if (active == null) {
                return null;
            }
            Object name = XposedHelpers.getObjectField(active, "b");
            return name instanceof String ? (String) name : null;
        } catch (Throwable error) {
            return null;
        }
    }

    private static String inputTypeNameFromOption(byte type) {
        switch (type) {
            case 33: return "拼音";
            case 17: return "英文";
            case 35: return "五笔";
            case 34: return "笔画";
            case 36:
            case 37: return "手写";
            case 38:
            case 40:
            case 53: return "语音";
            case 39: return "注音";
            case 41: return "生僻字";
            default: return "type:" + type;
        }
    }

    private static Object settingsImpl() {
        try {
            Class<?> mxO = XposedHelpers.findClass("mx.o", appClassLoader);
            return XposedHelpers.getStaticObjectField(mxO, "a");
        } catch (Throwable error) {
            return null;
        }
    }

    private static boolean readFloatFlag() {
        try {
            Class<?> lClass = XposedHelpers.findClass("vv.l", appClassLoader);
            java.lang.reflect.Field field = lClass.getDeclaredField("o0");
            field.setAccessible(true);
            return field.getBoolean(null);
        } catch (Throwable error) {
            return false;
        }
    }

    private static void writeFloatFlag(boolean enabled) {
        try {
            Class<?> lClass = XposedHelpers.findClass("vv.l", appClassLoader);
            java.lang.reflect.Field field = lClass.getDeclaredField("o0");
            field.setAccessible(true);
            field.setBoolean(null, enabled);
        } catch (Throwable error) {
            Log.w(TAG, "write float flag failed", error);
        }
    }

    private static synchronized void setFloatFlag(boolean enabled) {
        if (savedFloatFlag == null) {
            savedFloatFlag = readFloatFlag();
        }
        writeFloatFlag(enabled);
    }

    private static synchronized void restoreFloatFlag() {
        if (savedFloatFlag == null) {
            return;
        }
        boolean original = savedFloatFlag;
        writeFloatFlag(original);
        savedFloatFlag = null;
    }

    private static boolean readFloatPref() {
        try {
            Object impl = settingsImpl();
            return impl != null && Boolean.TRUE.equals(XposedHelpers.callMethod(impl, "v"));
        } catch (Throwable error) {
            return false;
        }
    }

    private static boolean writeFloatPref(boolean enabled) {
        try {
            Object impl = settingsImpl();
            if (impl == null) {
                return false;
            }
            XposedHelpers.callMethod(impl, "s", enabled);
            return true;
        } catch (Throwable error) {
            Log.w(TAG, "write float pref failed", error);
            return false;
        }
    }

    private static synchronized void applyFloatPreference(boolean enable) {
        try {
            Object impl = settingsImpl();
            if (impl == null) {
                return;
            }
            if (savedFloatPref == null) {
                savedFloatPref = Boolean.TRUE.equals(XposedHelpers.callMethod(impl, "v"));
            }
            if (!Boolean.valueOf(enable).equals(savedFloatPref)) {
                writeFloatPref(enable);
            }
        } catch (Throwable error) {
            Log.w(TAG, "apply float preference failed", error);
        }
    }

    private static synchronized void restoreFloatPreference() {
        if (savedFloatPref == null) {
            return;
        }
        boolean original = savedFloatPref;
        if (!writeFloatPref(original)) {
            return;
        }
        savedFloatPref = null;
    }

    private static boolean isOneStepGlobalActive() {
        Context context = appContext;
        if (context == null) {
            return false;
        }
        try {
            return Settings.Global.getInt(context.getContentResolver(),
                    ACTIVE_GLOBAL_KEY, 0) == 1;
        } catch (Throwable error) {
            return false;
        }
    }

    private static int readHostDisplayId() {
        Context context = appContext;
        if (context == null) {
            return android.view.Display.DEFAULT_DISPLAY;
        }
        try {
            int id = Settings.Global.getInt(context.getContentResolver(),
                    HOST_DISPLAY_GLOBAL_KEY, android.view.Display.DEFAULT_DISPLAY);
            return id < 0 ? android.view.Display.DEFAULT_DISPLAY : id;
        } catch (Throwable error) {
            return android.view.Display.DEFAULT_DISPLAY;
        }
    }

    private static boolean readHostPortrait() {
        Context context = appContext;
        if (context == null) {
            return false;
        }
        try {
            return Settings.Global.getInt(context.getContentResolver(),
                    HOST_PORTRAIT_GLOBAL_KEY, 0) == 1;
        } catch (Throwable error) {
            return false;
        }
    }

    /**
     * Decides how the current IME session should behave:
     * ONE_STEP for displays owned by OneStep, PHONE_FULL for the phone's display 0
     * while OneStep lives on another display (standard full soft keyboard, even with
     * a hardware keyboard connected), or NONE while OneStep is inactive.
     */
    private static int resolveSessionMode(Object service) {
        if (!isOneStepGlobalActive()) {
            return SESSION_MODE_NONE;
        }
        if (readHostPortrait()) {
            // A portrait OneStep display always uses the standard full soft keyboard,
            // never the floating keyboard window or the hard-keyboard-only state.
            return SESSION_MODE_PHONE_FULL;
        }
        int inputDisplay = resolveInputDisplayId(service);
        if (inputDisplay < 0) {
            return SESSION_MODE_ONE_STEP;
        }
        int hostDisplay = readHostDisplayId();
        if (hostDisplay != android.view.Display.DEFAULT_DISPLAY
                && inputDisplay == android.view.Display.DEFAULT_DISPLAY) {
            return SESSION_MODE_PHONE_FULL;
        }
        return SESSION_MODE_ONE_STEP;
    }

    private static int resolveInputDisplayId(Object service) {
        if (service == null) {
            return -1;
        }
        try {
            android.view.View iv = actualInputView(service);
            if (iv != null) {
                android.view.Display display = iv.getDisplay();
                if (display != null) {
                    return display.getDisplayId();
                }
            }
        } catch (Throwable ignored) {
        }
        try {
            Object window = XposedHelpers.callMethod(service, "getWindow");
            if (window instanceof android.app.Dialog) {
                android.view.Window w = ((android.app.Dialog) window).getWindow();
                if (w != null) {
                    android.view.View decor = w.getDecorView();
                    android.view.Display display = decor == null ? null : decor.getDisplay();
                    if (display != null) {
                        return display.getDisplayId();
                    }
                    try {
                        if (android.os.Build.VERSION.SDK_INT
                                >= android.os.Build.VERSION_CODES.R) {
                            display = w.getContext().getDisplay();
                            if (display != null) {
                                return display.getDisplayId();
                            }
                        }
                    } catch (Throwable ignored) {
                    }
                    display = w.getWindowManager().getDefaultDisplay();
                    if (display != null) {
                        return display.getDisplayId();
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return -1;
    }

    /** Refreshes and caches the session mode for the current input view. */
    private static int refreshSessionMode(Object service) {
        int mode = service == null ? sessionMode : resolveSessionMode(service);
        sessionMode = mode;
        sessionEnhanced = mode == SESSION_MODE_ONE_STEP;
        return mode;
    }

    private static boolean isEnhanceActive(Object service) {
        if (service == null) {
            return sessionMode == SESSION_MODE_ONE_STEP;
        }
        return refreshSessionMode(service) == SESSION_MODE_ONE_STEP;
    }

    private static boolean isHardKeyboardMode() {
        return sessionMode == SESSION_MODE_ONE_STEP && hasExternalKeyboard(appContext);
    }

    private static boolean isHardKeyboardMode(Object service) {
        return service == null ? isHardKeyboardMode()
                : isEnhanceActive(service) && hasExternalKeyboard(appContext);
    }

    private static boolean isEnhanceEnabled() {
        return sessionMode == SESSION_MODE_ONE_STEP;
    }

    /** Forces Baidu back to the standard full-width soft keyboard. */
    private static void schedulePhoneFullKeyboard(final Object service, final int attempt) {
        if (mainHandler == null
                || refreshSessionMode(service) != SESSION_MODE_PHONE_FULL) {
            return;
        }
        if (!isServiceReady(service)) {
            if (attempt < 80) {
                mainHandler.postDelayed(
                        () -> schedulePhoneFullKeyboard(service, attempt + 1), 100L);
            }
            return;
        }
        applyFloatPreference(false);
        setFloatFlag(false);
        dismissAllHardCandidatePopups();
        String state = stateClassName(service);
        if ("l20.c".equals(state)) {
            try {
                XposedHelpers.callMethod(service, "exitPadHardKeyboardToSoft");
            } catch (Throwable error) {
                Log.w(TAG, "phone full exit pad hard failed", error);
            }
        }
        if (isFloatState(service) || !"l20.i".equals(stateClassName(service))) {
            switchToStandardState(service);
        }
        try {
            XposedHelpers.callMethod(service, "updateInputViewShown");
        } catch (Throwable ignored) {
        }
        boolean standard = "l20.i".equals(stateClassName(service))
                && !isFloatState(service);
        if (!standard && attempt < 50) {
            mainHandler.postDelayed(
                    () -> schedulePhoneFullKeyboard(service, attempt + 1), 100L);
        }
    }

    private static void switchToStandardState(Object service) {
        try {
            Object target = XposedHelpers.callMethod(service, "getStandardCandState");
            XposedHelpers.callMethod(service, "changeCandState", target);
            XposedHelpers.callMethod(service, "reloadSkin", (byte) 3);
            XposedHelpers.callMethod(service, "updateInputViewShown");
        } catch (Throwable error) {
            Log.w(TAG, "switch to standard state failed", error);
        }
    }

    private static boolean hasExternalKeyboard(Context context) {
        long now = SystemClock.uptimeMillis();
        if (now - lastKeyboardCheckUptime < 500L) {
            return lastKeyboardConnected;
        }
        lastKeyboardCheckUptime = now;
        boolean connected = false;
        try {
            InputManager inputManager = (InputManager) context.getSystemService(
                    Context.INPUT_SERVICE);
            if (inputManager != null) {
                int[] ids = inputManager.getInputDeviceIds();
                if (ids != null) {
                    for (int id : ids) {
                        InputDevice device = inputManager.getInputDevice(id);
                        if (isExternalKeyboard(device)) {
                            connected = true;
                            break;
                        }
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        lastKeyboardConnected = connected;
        return connected;
    }

    private static boolean isExternalKeyboard(InputDevice device) {
        if (device == null || !device.isExternal()) {
            return false;
        }
        int sources = device.getSources();
        if ((sources & InputDevice.SOURCE_KEYBOARD) == 0) {
            return false;
        }
        String name = device.getName();
        String lower = name == null ? "" : name.toLowerCase(Locale.ROOT);
        if (lower.contains("mouse") || lower.contains("mchose")) {
            return false;
        }
        if (device.getKeyboardType() == InputDevice.KEYBOARD_TYPE_ALPHABETIC) {
            return true;
        }
        return lower.contains("keyboard");
    }

    private static void sendModeHint(String mode) {
        Context context = appContext;
        if (context == null || mode == null) {
            return;
        }
        try {
            Intent intent = new Intent(ACTION_MODE_HINT);
            intent.putExtra(EXTRA_MODE, mode);
            intent.setPackage(CommonConstant.APP_PACKAGE_NAME);
            context.sendBroadcast(intent);
        } catch (Throwable error) {
            Log.w(TAG, "send mode hint failed", error);
        }
    }
}
