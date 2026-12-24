package com.sangluo.onestep.xiaobu;

import android.app.Application;
import android.app.Service;
import android.content.ComponentName;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Point;
import android.graphics.Rect;
import android.hardware.display.DisplayManager;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.view.Display;
import android.view.InputEvent;
import android.view.MotionEvent;
import android.view.SurfaceControl;

import java.lang.reflect.Constructor;
import java.util.ArrayList;
import java.util.List;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;

/**
 * 识屏「翻译」的副屏适配。
 *
 * <p>识屏结果页的翻译按钮会启动 {@code com.coloros.translate} 的
 * {@code ScreenTranslationService}。该 Service 用自身的 Context 添加
 * {@code TYPE_APPLICATION_OVERLAY} 悬浮窗，并通过
 * {@code OplusScreenCapture.captureDisplay} 截取默认屏幕(display 0)，所以整个全屏翻译
 * (截图 + 悬浮窗)都落在主屏上。
 *
 * <p>这里把该 Service 的基础 Context 换成 OneStep MainActivity 所在 display 的
 * Context：悬浮窗、布局尺寸和资源都跟随那块屏幕的分辨率；截图调用再把 displayId
 * 指向同一块屏幕，保证翻译的是这块屏幕上显示的内容。
 *
 * <p>翻译页本身只在默认屏幕收到触摸时重新整屏翻译(输入监听固定为 display 0)，
 * 而且重新截图会把翻译自己的冻结画面截进去。因此这里另外做两件事：
 * 截图时排除本进程自己的窗口(看到下层实时内容)；并定时采样目标屏幕，内容变化
 * (滚动、切页)后走应用自己的整屏重翻路径刷新译文。
 */
public final class ScreenTranslateDisplay {
    public static final String PACKAGE = "com.coloros.translate";
    public static final String PACKAGE_ALT = "com.oplus.translate";

    private static final String SERVICE_CLASS =
            "com.coloros.translate.screen.ScreenTranslationService";
    /** 该版本中截图工具的混淆名，方法签名 (Rect, int w, int h, int displayId, int rotation)。 */
    private static final String CAPTURE_CLASS = "d3.a";
    private static final String CAPTURE_METHOD = "c";
    private static final String SCREEN_CAPTURE_CLASS =
            "com.oplus.screenshot.OplusScreenCapture";
    private static final String CAPTURE_ARGS_BUILDER =
            "com.oplus.screenshot.OplusScreenCapture$DisplayCaptureArgs$Builder";
    private static final String TAG = "OneStepScreenTranslate";
    private static final String VIEW_CLASS =
            "com.coloros.translate.screen.widget.ScreenTranslationTranslationView";

    /** 当前翻译会话所在的屏幕；0 表示没有会话或本来就在主屏。 */
    private static volatile int sessionDisplayId = Display.DEFAULT_DISPLAY;
    private static volatile boolean installed;
    private static volatile Application application;
    private static volatile int sessionWidth;
    private static volatile int sessionHeight;
    private static volatile Object viewInstance;
    private static Handler mainHandler;
    private static volatile long touchDownTime;
    private static volatile boolean captureNotified;
    /** OneStep 发来的「开始交互 / 交互结束」通知。 */
    private static final long REFRESH_DEBOUNCE_MS = 80L;
    /** 全屏翻译页在 view 上保存输入回调的字段（IOplusExInputCallBack）。 */
    private static final String INPUT_CALLBACK_FIELD = "s";

    private ScreenTranslateDisplay() {
    }

    public static boolean isTarget(String packageName) {
        return PACKAGE.equals(packageName) || PACKAGE_ALT.equals(packageName);
    }

    public static void install(Application app) {
        if (installed || app == null) {
            return;
        }
        installed = true;
        application = app;
        ClassLoader loader = app.getClassLoader();
        hookServiceAttach();
        hookServiceContext();
        hookServiceLifecycle(loader);
        hookView(loader);
        hookCapture(loader);
        hookMetrics(loader);
        hookFullParams(loader);
        hookSupportCheck(loader);
        registerRefreshReceiver(app);
    }

    /** OneStep 侧检测到滚动结束/触摸抬起后广播过来，这里触发一次整屏重翻。 */
    private static void registerRefreshReceiver(Application app) {
        try {
            android.content.BroadcastReceiver receiver = new android.content.BroadcastReceiver() {
                @Override
                public void onReceive(Context context, android.content.Intent intent) {
                    if (!ScreenTranslateRefresh.ACTION.equals(intent.getAction())) {
                        return;
                    }
                    String kind = intent.getStringExtra(ScreenTranslateRefresh.EXTRA_KIND);
                    if (ScreenTranslateRefresh.KIND_START.equals(kind)) {
                        log("input start received");
                        handleInputStart();
                    } else if (ScreenTranslateRefresh.KIND_END.equals(kind)) {
                        handleInputEnd();
                    }
                }
            };
            android.content.IntentFilter filter =
                    new android.content.IntentFilter(ScreenTranslateRefresh.ACTION);
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                app.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED);
            } else {
                app.registerReceiver(receiver, filter);
            }
            log("refresh receiver registered");
        } catch (Throwable error) {
            log("refresh receiver failed: " + error);
        }
    }

    /**
     * 开始滚动/按下：让翻译页执行它自己的「手指按下」逻辑——隐藏译文、中止正在
     * 进行的翻译，用户能立刻看到实时页面。
     */
    private static void handleInputStart() {
        if (sessionDisplayId <= Display.DEFAULT_DISPLAY) {
            return;
        }
        mainHandler().removeCallbacks(refreshRunnable);
        injectTouch(MotionEvent.ACTION_DOWN);
    }

    /** 滚动停止/抬起：稍等片刻再走应用自己的「抬起后重新翻译」路径。 */
    private static void handleInputEnd() {
        if (sessionDisplayId <= Display.DEFAULT_DISPLAY) {
            return;
        }
        Handler handler = mainHandler();
        handler.removeCallbacks(refreshRunnable);
        handler.postDelayed(refreshRunnable, REFRESH_DEBOUNCE_MS);
    }

    private static final Runnable refreshRunnable =
            () -> injectTouch(MotionEvent.ACTION_UP);

    /** 把合成的按下/抬起事件交给翻译页注册的全屏输入回调。 */
    private static void injectTouch(int action) {
        Object view = viewInstance;
        if (view == null || sessionDisplayId <= Display.DEFAULT_DISPLAY) {
            return;
        }
        long now = SystemClock.uptimeMillis();
        if (action == MotionEvent.ACTION_DOWN || touchDownTime == 0L) {
            touchDownTime = now;
        }
        try {
            Object callback = XposedHelpers.getObjectField(view, INPUT_CALLBACK_FIELD);
            if (callback == null) {
                log("input callback missing");
                if (action == MotionEvent.ACTION_UP) {
                    triggerRefresh();
                }
                return;
            }
            float x = Math.max(1f, sessionWidth / 2f);
            float y = Math.max(1f, sessionHeight / 2f);
            MotionEvent event = MotionEvent.obtain(touchDownTime, now, action, x, y, 0);
            try {
                callback.getClass().getMethod("onInputEvent", InputEvent.class)
                        .invoke(callback, event);
            } finally {
                event.recycle();
            }
            log("touch injected action=" + action);
        } catch (Throwable error) {
            log("touch inject failed: " + error);
            if (action == MotionEvent.ACTION_UP) {
                triggerRefresh();
            }
        }
    }

    private static Handler mainHandler() {
        Handler handler = mainHandler;
        if (handler == null) {
            handler = new Handler(Looper.getMainLooper());
            mainHandler = handler;
        }
        return handler;
    }

    /**
     * Service 的悬浮窗全部通过 {@code context.getSystemService("window")} 创建，基础
     * Context 一旦绑定到 OneStep 所在的屏幕，窗口和尺寸计算就都在那块屏幕上进行。
     *
     * <p>{@code Service.attach} 是框架创建 Service 实例时注入 Context 的位置；
     * {@code attachBaseContext} 作为兼容路径一并处理。两边都可能被调用，所以替换前会
     * 检查 Context 是否已经指向目标屏幕，避免重复包装。
     */
    private static void hookServiceAttach() {
        XC_MethodHook hook = new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                Object self = param.thisObject;
                if (!(self instanceof Service)
                        || !SERVICE_CLASS.equals(self.getClass().getName())) {
                    return;
                }
                log("service attach via " + methodName(param) + " args=" + describeArgs(param.args));
                rewriteContextArgs(param);
            }
        };
        try {
            XposedBridge.hookAllMethods(Service.class, "attach", hook);
            log("Service.attach hook installed");
        } catch (Throwable error) {
            log("Service.attach hook failed: " + error);
        }
        try {
            XposedBridge.hookAllMethods(Service.class, "attachBaseContext", hook);
            log("Service.attachBaseContext hook installed");
        } catch (Throwable error) {
            log("Service.attachBaseContext hook failed: " + error);
        }
    }

    /** 兼容路径：部分 ROM 只调用 ContextWrapper.attachBaseContext。 */
    private static void hookServiceContext() {
        XC_MethodHook hook = new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                Object self = param.thisObject;
                if (!(self instanceof Service)
                        || !SERVICE_CLASS.equals(self.getClass().getName())) {
                    return;
                }
                log("service attach via ContextWrapper.attachBaseContext");
                rewriteContextArgs(param);
            }
        };
        try {
            XposedHelpers.findAndHookMethod(ContextWrapper.class, "attachBaseContext",
                    Context.class, hook);
            log("ContextWrapper.attachBaseContext hook installed");
        } catch (Throwable error) {
            log("ContextWrapper.attachBaseContext hook failed: " + error);
        }
    }

    private static void rewriteContextArgs(XC_MethodHook.MethodHookParam param) {
        Object[] args = param.args;
        if (args == null) {
            return;
        }
        Class<?>[] types = parameterTypes(param);
        for (int index = 0; index < args.length; index++) {
            if (!(args[index] instanceof Context)) {
                continue;
            }
            // Service.attach 还带一个 Application 参数（同样属于 Context），只替换真正声明为
            // Context 的位置，否则会触发参数类型校验异常。
            if (types != null && index < types.length && types[index] != Context.class) {
                continue;
            }
            args[index] = displayContext((Context) args[index]);
        }
    }

    private static Class<?>[] parameterTypes(XC_MethodHook.MethodHookParam param) {
        try {
            java.lang.reflect.Field field = param.getClass().getField("method");
            Object value = field.get(param);
            if (value instanceof java.lang.reflect.Method) {
                return ((java.lang.reflect.Method) value).getParameterTypes();
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static Context displayContext(Context base) {
        Context app = base.getApplicationContext();
        if (app == null) {
            app = base;
        }
        if (!XiaobuDisplay.enabled(app)) {
            log("service context kept: 使用小布识屏未开启");
            return base;
        }
        int displayId = XiaobuDisplay.displayId(app);
        if (displayId <= Display.DEFAULT_DISPLAY) {
            log("service context kept: 未找到 OneStep 屏幕 id=" + displayId);
            return base;
        }
        try {
            Display current = base.getDisplay();
            if (current != null && current.getDisplayId() == displayId) {
                return base;
            }
        } catch (Throwable ignored) {
        }
        try {
            DisplayManager manager =
                    (DisplayManager) app.getSystemService(Context.DISPLAY_SERVICE);
            Display display = manager == null ? null : manager.getDisplay(displayId);
            if (display == null) {
                log("service context kept: display " + displayId + " 不可用");
                return base;
            }
            Context wrapped = base.createDisplayContext(display);
            Point real = new Point();
            display.getRealSize(real);
            sessionWidth = real.x;
            sessionHeight = real.y;
            sessionDisplayId = displayId;
            captureNotified = false;
            log("service context -> display=" + displayId + " name=" + display.getName()
                    + " size=" + real.x + "x" + real.y);
            return wrapped;
        } catch (Throwable error) {
            log("service context rewrite failed: " + error);
            return base;
        }
    }

    private static void hookServiceLifecycle(ClassLoader loader) {
        try {
            Class<?> service = XposedHelpers.findClass(SERVICE_CLASS, loader);
            XposedHelpers.findAndHookMethod(service, "onCreate", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    Object self = param.thisObject;
                    if (self instanceof Service) {
                        Context base = ((Service) self).getBaseContext();
                        int displayId = -1;
                        try {
                            displayId = base.getDisplay().getDisplayId();
                        } catch (Throwable ignored) {
                        }
                        log("service onCreate base display=" + displayId
                                + " session=" + sessionDisplayId);
                    }
                }
            });
            XposedHelpers.findAndHookMethod(service, "onDestroy", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    sessionDisplayId = Display.DEFAULT_DISPLAY;
                    viewInstance = null;
                    captureNotified = false;
                    log("service destroyed, session display reset");
                }
            });
        } catch (Throwable error) {
            log("service lifecycle hook failed: " + error);
        }
    }

    /**
     * 应用用 {@code utils.k} 取屏幕尺寸/系统栏高度，但这些 API 总是读默认屏幕，
     * 重新翻译时会按手机分辨率构造截图区域。会话进行中改为目标屏幕的尺寸和 0 边距。
     */
    private static void hookMetrics(ClassLoader loader) {
        try {
            Class<?> utils = XposedHelpers.findClass(
                    "com.coloros.translate.screen.utils.k", loader);
            XposedBridge.hookAllMethods(utils, "f", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (sessionDisplayId > Display.DEFAULT_DISPLAY
                            && sessionWidth > 0 && sessionHeight > 0) {
                        param.setResult(new int[]{sessionWidth, sessionHeight});
                    }
                }

            });
            for (String name : new String[]{"g", "c"}) {
                XposedBridge.hookAllMethods(utils, name, new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        if (sessionDisplayId > Display.DEFAULT_DISPLAY) {
                            param.setResult(0);
                        }
                    }
                });
            }
            // 整屏参数里还会加上「分屏间隔」：它按应用(手机)的 density 算出来是几百像素，
            // 副屏上会把截图区域撑出屏幕导致截屏失败。会话期间按 0 处理。
            Class<?> fullParamsCompanion = XposedHelpers.findClass(
                    "com.coloros.translate.screen.widget.ScreenTranslationFullParams$a", loader);
            XposedBridge.hookAllMethods(fullParamsCompanion, "i", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (sessionDisplayId > Display.DEFAULT_DISPLAY) {
                        param.setResult(0);
                    }
                }
            });
        } catch (Throwable error) {
            log("metrics hook failed: " + error);
        }
    }

    /**
     * {@code d3.a.c} 内部固定用 {@code Builder(0)} 截默认屏幕。会话存在时改为构造
     * 指向 OneStep 屏幕的截图请求，其余参数(裁剪区、尺寸、旋转)保持原样。
     */
    /**
     * 全屏翻译启动前会检查「当前顶层应用是否支持」：黑名单应用
     * ({@code utils.j.b()}，含 com.android.launcher)、zoom 小窗 ({@code d0.h()})、
     * 权限框/通话等界面 ({@code ScreenTranslationService.m()}) 都会判定为不支持。
     * 这些查询固定看默认/聚焦屏幕，OneStep 在 HDMI 或虚拟屏上时读到的是手机桌面的
     * 顶层应用，于是误报「当前应用暂不支持全屏翻译」。会话已经重定向到 OneStep 屏幕
     * 时按支持处理。
     */
    private static void hookSupportCheck(ClassLoader loader) {
        hookFalseWhenSession(loader,
                "com.coloros.translate.screen.utils.d0", "h", "d0.h");
        hookFalseWhenSession(loader,
                "com.coloros.translate.utils.j", "b", "j.b");
        hookFalseWhenSession(loader,
                "com.coloros.translate.screen.ScreenTranslationService", "m", "m");
    }

    private static void hookFalseWhenSession(ClassLoader loader, String className,
                                             String methodName, String label) {
        try {
            Class<?> clazz = XposedHelpers.findClass(className, loader);
            XposedBridge.hookAllMethods(clazz, methodName, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (sessionDisplayId > Display.DEFAULT_DISPLAY) {
                        param.setResult(false);
                    }
                }
            });
            log("support check hook installed: " + label);
        } catch (Throwable error) {
            log("support check hook " + label + " failed: " + error);
        }
    }

    private static void hookCapture(ClassLoader loader) {
        try {
            Class<?> capture = XposedHelpers.findClass(CAPTURE_CLASS, loader);
            XposedBridge.hookAllMethods(capture, CAPTURE_METHOD, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (param.args == null || param.args.length != 5
                            || !(param.args[0] instanceof Rect)) {
                        return;
                    }
                    int displayId = sessionDisplayId;
                    if (displayId <= Display.DEFAULT_DISPLAY) {
                        log("capture skipped: no session");
                        return;
                    }
                    Rect crop = (Rect) param.args[0];
                    int width = (Integer) param.args[1];
                    int height = (Integer) param.args[2];
                    log("capture request display=" + displayId + " crop=" + crop
                            + " size=" + width + "x" + height);
                    // 整屏翻译只需要目标屏幕本身。虚拟屏上应用可能按手机分辨率构造
                    // 截图区域（高 2376 而屏幕只有 1680），截图服务会直接返回失败。
                    if (crop.width() != sessionWidth || crop.height() != sessionHeight
                            || width != sessionWidth || height != sessionHeight) {
                        log("capture rect adjusted to " + sessionWidth + "x" + sessionHeight);
                        crop = new Rect(0, 0, sessionWidth, sessionHeight);
                        width = sessionWidth;
                        height = sessionHeight;
                    }
                    Bitmap bitmap = captureDisplay(crop, width, height, displayId);
                    if (bitmap != null) {
                        param.setResult(bitmap);
                        log("capture display=" + displayId + " "
                                + bitmap.getWidth() + "x" + bitmap.getHeight());
                        if (!captureNotified) {
                            captureNotified = true;
                            notifyOnestepCaptured();
                        }
                    }
                }
            });
            log("capture hook installed on " + CAPTURE_CLASS + "." + CAPTURE_METHOD);
        } catch (Throwable error) {
            log("capture hook failed: " + error);
        }
    }

    /** The ball was hidden only for this capture; let OneStep restore it right away. */
    private static void notifyOnestepCaptured() {
        Application app = application;
        if (app == null) {
            return;
        }
        try {
            Intent intent = new Intent(ScreenTranslateRefresh.ACTION_CAPTURED);
            intent.setComponent(new ComponentName(XiaobuDisplay.ONESTEP_PACKAGE,
                    "com.sangluo.onestep.xiaobu.ScreenTranslateCaptureReceiver"));
            intent.addFlags(Intent.FLAG_RECEIVER_FOREGROUND);
            app.sendBroadcast(intent);
        } catch (Throwable error) {
            log("capture notice failed: " + error);
        }
    }

    private static Bitmap captureDisplay(Rect crop, int width, int height, int displayId) {
        try {
            Class<?> captureClass = Class.forName(SCREEN_CAPTURE_CLASS);
            Class<?> builderClass = Class.forName(CAPTURE_ARGS_BUILDER);
            Class<?> argsClass = builderClass.getEnclosingClass();
            Constructor<?> builderCtor = builderClass.getDeclaredConstructor(int.class);
            builderCtor.setAccessible(true);
            Object builder = builderCtor.newInstance(displayId);
            builderClass.getMethod("setSourceCrop", Rect.class)
                    .invoke(builder, crop);
            builderClass.getMethod("setSize", int.class, int.class)
                    .invoke(builder, width, height);
            // 翻译自己的悬浮窗覆盖在整块屏幕上；截图时排除它们，才能看到下层实时内容。
            SurfaceControl[] exclude = ownSurfaceControls(displayId);
            if (exclude.length > 0) {
                builderClass.getMethod("setExcludeLayers", SurfaceControl[].class)
                        .invoke(builder, (Object) exclude);
            }
            Object args = builderClass.getMethod("build").invoke(builder);
            Object instance = captureClass.getMethod("getInstance").invoke(null);
            Object buffer = captureClass.getMethod("captureDisplay", argsClass)
                    .invoke(instance, args);
            if (buffer == null && exclude.length > 0) {
                // 排除层被截图服务拒绝时退回普通截屏，至少保证翻译本身可用。
                StringBuilder names = new StringBuilder();
                for (SurfaceControl control : exclude) {
                    if (names.length() > 0) {
                        names.append(',');
                    }
                    names.append(control);
                }
                log("capture with " + exclude.length
                        + " excluded layers returned null, layers=" + names);
                Object plainBuilder = builderCtor.newInstance(displayId);
                builderClass.getMethod("setSourceCrop", Rect.class)
                        .invoke(plainBuilder, crop);
                builderClass.getMethod("setSize", int.class, int.class)
                        .invoke(plainBuilder, width, height);
                Object plainArgs = builderClass.getMethod("build").invoke(plainBuilder);
                buffer = captureClass.getMethod("captureDisplay", argsClass)
                        .invoke(instance, plainArgs);
            }
            if (buffer == null) {
                log("capture display=" + displayId + " returned null");
                return null;
            }
            Object bitmap = buffer.getClass().getMethod("asBitmap").invoke(buffer);
            return bitmap instanceof Bitmap ? (Bitmap) bitmap : null;
        } catch (Throwable error) {
            Throwable cause = error.getCause() != null ? error.getCause() : error;
            log("capture display=" + displayId + " failed: " + cause);
            return null;
        }
    }

    /**
     * 翻译页只在收到触摸事件时重新整屏翻译，而那个输入回调只挂在默认屏幕上。
     * 这里保存当前翻译页实例，供滚动结束后的刷新请求使用。
     */
    private static void hookView(ClassLoader loader) {
        try {
            Class<?> viewClass = XposedHelpers.findClass(VIEW_CLASS, loader);
            XposedBridge.hookAllConstructors(viewClass, new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    viewInstance = param.thisObject;
                    log("translation view created");
                }
            });
        } catch (Throwable error) {
            log("view hook failed: " + error);
        }
    }


    /**
     * {@code ScreenTranslationFullParams$a.a(FocusedPosition)} 负责给出整屏区域，
     * 它按应用自己的窗口尺寸算出来（宽是外接屏、高还是手机屏），会让截图区域和
     * 悬浮窗尺寸都不对。会话期间直接使用目标屏幕的完整区域。
     */
    private static void hookFullParams(ClassLoader loader) {
        try {
            Class<?> companion = XposedHelpers.findClass(
                    "com.coloros.translate.screen.widget.ScreenTranslationFullParams$a", loader);
            XposedBridge.hookAllMethods(companion, "a", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (sessionDisplayId > Display.DEFAULT_DISPLAY
                            && sessionWidth > 0 && sessionHeight > 0) {
                        param.setResult(new Rect(0, 0, sessionWidth, sessionHeight));
                    }
                }
            });
        } catch (Throwable error) {
            log("full params hook failed: " + error);
        }
    }

    /** 走应用自己的整屏重翻路径：view.e0 只做一次 startFullScreenRequest。 */
    private static boolean triggerRefresh() {
        Object view = viewInstance;
        if (view == null) {
            log("refresh skipped: view not created");
            return false;
        }
        try {
            Object action = XposedHelpers.getObjectField(view, "e0");
            if (!(action instanceof Runnable)) {
                log("refresh skipped: runnable missing");
                return false;
            }
            final Runnable runnable = (Runnable) action;
            mainHandler().post(() -> {
                if (sessionDisplayId <= Display.DEFAULT_DISPLAY) {
                    return;
                }
                try {
                    runnable.run();
                    log("refresh request posted");
                } catch (Throwable error) {
                    log("refresh run failed: " + error);
                }
            });
            return true;
        } catch (Throwable error) {
            log("refresh trigger failed: " + error);
            return false;
        }
    }

    /** 本进程(翻译应用)自己窗口的 SurfaceControl，用于截图时排除。 */
    private static SurfaceControl[] ownSurfaceControls(int displayId) {
        List<SurfaceControl> controls = new ArrayList<>();
        try {
            Object global = Class.forName("android.view.WindowManagerGlobal")
                    .getMethod("getInstance").invoke(null);
            Object roots = XposedHelpers.getObjectField(global, "mRoots");
            if (roots instanceof List) {
                for (Object root : (List<?>) roots) {
                    Object surface = XposedHelpers.getObjectField(root, "mSurfaceControl");
                    if (surface instanceof SurfaceControl && ((SurfaceControl) surface).isValid()) {
                        controls.add((SurfaceControl) surface);
                    }
                }
            }
        } catch (Throwable error) {
            log("window roots lookup failed: " + error);
        }
        return controls.toArray(new SurfaceControl[0]);
    }

    private static Object field(Object target, String name) {
        try {
            java.lang.reflect.Field field = target.getClass().getDeclaredField(name);
            field.setAccessible(true);
            return field.get(target);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static String methodName(XC_MethodHook.MethodHookParam param) {
        try {
            java.lang.reflect.Field field = param.getClass().getField("method");
            Object value = field.get(param);
            if (value instanceof java.lang.reflect.Method) {
                java.lang.reflect.Method method = (java.lang.reflect.Method) value;
                return method.getName() + "/" + method.getParameterCount();
            }
        } catch (Throwable ignored) {
        }
        return "?";
    }

    private static String describeArgs(Object[] args) {
        if (args == null) {
            return "null";
        }
        StringBuilder builder = new StringBuilder();
        for (Object arg : args) {
            if (builder.length() > 0) {
                builder.append(',');
            }
            builder.append(arg == null ? "null" : arg.getClass().getSimpleName());
        }
        return builder.toString();
    }

    private static void log(String message) {
        Log.i(TAG, message);
        try {
            XposedBridge.log(TAG + ": " + message);
        } catch (Throwable ignored) {
        }
    }
}
