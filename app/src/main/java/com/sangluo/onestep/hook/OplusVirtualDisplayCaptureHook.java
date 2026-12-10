package com.sangluo.onestep.hook;

import android.os.Binder;
import android.util.Log;

import java.lang.reflect.Method;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;

/**
 * 让 {@code OplusScreenCapture.captureDisplay} 支持虚拟屏幕。
 *
 * <p>OPPO 的 WindowManager 增强实现只处理物理屏幕：它从 DisplayInfo 里取
 * PhysicalDisplayId，虚拟屏幕的 address 为 null，于是直接返回 -1。OneStep 换到
 * 外接虚拟屏幕后，翻译（以及任何 OplusScreenCapture 调用方）都截不到图。
 *
 * <p>这里在失败后改用该显示在 DisplayDevice 上保存的 display token 重新发起截图。
 * token 是系统创建虚拟显示时拿到的 SurfaceControl 显示句柄，物理/虚拟显示通用。
 */
public final class OplusVirtualDisplayCaptureHook {
    private static final String TAG = "OneStepVirtualCapture";
    private static final String ENHANCE_CLASS =
            "com.android.server.wm.OplusWindowManagerServiceEnhance";
    private static final String SCREEN_CAPTURE_CLASS = "android.window.ScreenCaptureInternal";

    private OplusVirtualDisplayCaptureHook() {
    }

    public static void hook(ClassLoader loader) {
        try {
            Class<?> enhance = XposedHelpers.findClass(ENHANCE_CLASS, loader);
            XposedBridge.hookAllMethods(enhance, "captureDisplay", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    Object result = param.getResult();
                    if (!(result instanceof Integer) || ((Integer) result) == 0) {
                        return;
                    }
                    if (param.args == null || param.args.length != 2 || param.args[0] == null) {
                        return;
                    }
                    int displayId;
                    try {
                        displayId = ((Number) XposedHelpers.callMethod(
                                param.args[0], "getDisplayId")).intValue();
                    } catch (Throwable error) {
                        return;
                    }
                    Object token = displayToken(param.thisObject, displayId);
                    if (token == null) {
                        Log.w(TAG, "no display token for display " + displayId);
                        return;
                    }
                    try {
                        Object internalArgs = XposedHelpers.callMethod(
                                param.args[0], "getDisplayCaptureArgs", token);
                        Class<?> argsClass = Class.forName(
                                "android.window.ScreenCaptureInternal$DisplayCaptureArgs");
                        Class<?> listenerClass = Class.forName(
                                "android.window.ScreenCaptureInternal$ScreenCaptureListener");
                        Class<?> captureClass = Class.forName(SCREEN_CAPTURE_CLASS);
                        Method capture = captureClass.getDeclaredMethod(
                                "captureDisplay", argsClass, listenerClass);
                        capture.setAccessible(true);
                        long identity = Binder.clearCallingIdentity();
                        try {
                            capture.invoke(null, internalArgs, param.args[1]);
                        } finally {
                            Binder.restoreCallingIdentity(identity);
                        }
                        param.setResult(0);
                        Log.i(TAG, "captured virtual display " + displayId);
                    } catch (Throwable error) {
                        Throwable cause = error.getCause() != null ? error.getCause() : error;
                        Log.w(TAG, "virtual capture failed display=" + displayId, cause);
                    }
                }
            });
            Log.i(TAG, "virtual display capture hook installed");
        } catch (Throwable error) {
            Log.e(TAG, "virtual display capture hook failed", error);
        }
    }

    /** 从 DisplayManagerService 的 LogicalDisplay 取出主显示设备的 display token。 */
    private static Object displayToken(Object enhance, int displayId) {
        try {
            Object wms = XposedHelpers.getObjectField(enhance, "mWms");
            Object displayManagerInternal = XposedHelpers.getObjectField(
                    wms, "mDisplayManagerInternal");
            Object service = XposedHelpers.getObjectField(displayManagerInternal, "this$0");
            Object mapper = XposedHelpers.getObjectField(service, "mLogicalDisplayMapper");
            Object syncRoot = XposedHelpers.getObjectField(service, "mSyncRoot");
            synchronized (syncRoot) {
                Object logical = XposedHelpers.callMethod(mapper, "getDisplayLocked", displayId);
                if (logical == null) {
                    return null;
                }
                Object device = XposedHelpers.callMethod(
                        logical, "getPrimaryDisplayDeviceLocked");
                if (device == null) {
                    return null;
                }
                return XposedHelpers.callMethod(device, "getDisplayTokenLocked");
            }
        } catch (Throwable error) {
            Log.w(TAG, "display token lookup failed display=" + displayId, error);
            return null;
        }
    }
}
