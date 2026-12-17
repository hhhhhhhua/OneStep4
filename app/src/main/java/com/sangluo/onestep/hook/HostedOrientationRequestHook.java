package com.sangluo.onestep.hook;

import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.os.UserHandle;
import android.util.Log;

import com.sangluo.onestep.constant.CommonConstant;
import com.sangluo.onestep.feature.embedding.HostedOrientationRequest;
import com.sangluo.onestep.utils.AweSomeUtil;

import java.lang.reflect.Method;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;

/**
 * Observes orientation requests made by apps hosted on OneStep's virtual displays and
 * forwards them to the OneStep process. Floating displays ignore application orientation
 * requests (their surface has a fixed shape), so without this signal an in-app
 * fullscreen / exit-fullscreen button would have no effect.
 */
public final class HostedOrientationRequestHook {
    private static final String TAG = "OneStepHostedOrientation";
    private static final long DUPLICATE_SUPPRESS_MS = 150L;

    private static boolean installed;
    private static long lastDisplayId = -1;
    private static int lastOrientation = Integer.MIN_VALUE;
    private static long lastDispatchUptime;
    private static Handler mainHandler;

    private HostedOrientationRequestHook() {
    }

    public static synchronized void hook(ClassLoader classLoader) {
        if (installed) {
            return;
        }
        installed = true;
        boolean hookedRecord = hookActivityRecord(classLoader);
        if (!hookedRecord) {
            hookActivityTaskManager(classLoader);
        }
    }

    private static boolean hookActivityRecord(ClassLoader classLoader) {
        Class<?> recordClass;
        try {
            recordClass = XposedHelpers.findClass("com.android.server.wm.ActivityRecord",
                    classLoader);
        } catch (Throwable t) {
            Log.w(TAG, "ActivityRecord class unavailable", t);
            return false;
        }
        int count = 0;
        for (Method method : recordClass.getDeclaredMethods()) {
            if (!"setRequestedOrientation".equals(method.getName())) {
                continue;
            }
            Class<?>[] params = method.getParameterTypes();
            if (params.length < 1 || params[0] != int.class) {
                continue;
            }
            try {
                XposedBridge.hookMethod(method, new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        if (param.hasThrowable()
                                || param.args == null
                                || !(param.args[0] instanceof Integer)) {
                            return;
                        }
                        try {
                            handleRecordRequest(param.thisObject, (Integer) param.args[0]);
                        } catch (Throwable t) {
                            Log.w(TAG, "forward ActivityRecord orientation failed: " + t);
                        }
                    }
                });
                count++;
            } catch (Throwable t) {
                Log.w(TAG, "hook ActivityRecord#setRequestedOrientation failed", t);
            }
        }
        if (count > 0) {
            Log.i(TAG, "ActivityRecord orientation hooks installed: " + count);
        }
        return count > 0;
    }

    private static void hookActivityTaskManager(ClassLoader classLoader) {
        try {
            Class<?> atms = XposedHelpers.findClass(
                    "com.android.server.wm.ActivityTaskManagerService", classLoader);
            XposedBridge.hookAllMethods(atms, "setRequestedOrientation",
                    new XC_MethodHook() {
                        @Override
                        protected void afterHookedMethod(MethodHookParam param) {
                            if (param.hasThrowable() || param.args == null) {
                                return;
                            }
                            Object token = null;
                            int orientation = Integer.MIN_VALUE;
                            for (Object arg : param.args) {
                                if (token == null && arg instanceof android.os.IBinder) {
                                    token = arg;
                                } else if (orientation == Integer.MIN_VALUE
                                        && arg instanceof Integer) {
                                    orientation = (Integer) arg;
                                }
                            }
                            if (token == null || orientation == Integer.MIN_VALUE) {
                                return;
                            }
                            try {
                                Object record = resolveRecordFromToken(classLoader, token);
                                if (record != null) {
                                    handleRecordRequest(record, orientation);
                                }
                            } catch (Throwable t) {
                                Log.w(TAG, "forward ATMS orientation failed: " + t);
                            }
                        }
                    });
            Log.i(TAG, "ActivityTaskManagerService orientation fallback hook installed");
        } catch (Throwable t) {
            Log.w(TAG, "hook ActivityTaskManagerService#setRequestedOrientation failed", t);
        }
    }

    private static Object resolveRecordFromToken(ClassLoader classLoader, Object token) {
        String[] classes = {
                "com.android.server.wm.ActivityRecord",
                "com.android.server.wm.ActivityTaskManagerService$Token"
        };
        String[] methods = {"isInAnyTask", "isInStackLocked", "isInTask"};
        for (String className : classes) {
            Class<?> cls;
            try {
                cls = XposedHelpers.findClass(className, classLoader);
            } catch (Throwable ignored) {
                continue;
            }
            for (String method : methods) {
                try {
                    Object record = XposedHelpers.callStaticMethod(cls, method, token);
                    if (record != null) {
                        return record;
                    }
                } catch (Throwable ignored) {
                }
            }
        }
        return null;
    }

    private static void handleRecordRequest(Object record, int requestedOrientation) {
        int displayId = resolveDisplayId(record);
        if (displayId <= 0) {
            return;
        }
        long now = SystemClock.uptimeMillis();
        if (displayId == lastDisplayId
                && requestedOrientation == lastOrientation
                && now - lastDispatchUptime < DUPLICATE_SUPPRESS_MS) {
            return;
        }
        lastDisplayId = displayId;
        lastOrientation = requestedOrientation;
        lastDispatchUptime = now;
        String packageName = resolvePackageName(record);
        dispatch(displayId, requestedOrientation, packageName);
    }

    private static int resolveDisplayId(Object record) {
        try {
            Object value = XposedHelpers.callMethod(record, "getDisplayId");
            if (value instanceof Integer) {
                return (Integer) value;
            }
        } catch (Throwable ignored) {
        }
        try {
            Object displayContent = XposedHelpers.getObjectField(record, "mDisplayContent");
            if (displayContent != null) {
                Object value = XposedHelpers.callMethod(displayContent, "getDisplayId");
                if (value instanceof Integer) {
                    return (Integer) value;
                }
            }
        } catch (Throwable ignored) {
        }
        try {
            Object taskDisplayArea = XposedHelpers.callMethod(record, "getTaskDisplayArea");
            if (taskDisplayArea != null) {
                Object value = XposedHelpers.callMethod(taskDisplayArea, "getDisplayId");
                if (value instanceof Integer) {
                    return (Integer) value;
                }
            }
        } catch (Throwable ignored) {
        }
        return -1;
    }

    private static String resolvePackageName(Object record) {
        try {
            Object value = XposedHelpers.getObjectField(record, "packageName");
            if (value instanceof String) {
                return (String) value;
            }
        } catch (Throwable ignored) {
        }
        try {
            Object info = XposedHelpers.getObjectField(record, "info");
            Object value = XposedHelpers.getObjectField(info, "packageName");
            if (value instanceof String) {
                return (String) value;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static void dispatch(int displayId, int orientation, String packageName) {
        Context context = AweSomeUtil.getAnyContext();
        if (context == null) {
            Log.w(TAG, "system context unavailable; orientation display=" + displayId
                    + " orientation=" + orientation + " package=" + packageName);
            return;
        }
        if (mainHandler == null) {
            mainHandler = new Handler(Looper.getMainLooper());
        }
        // ActivityRecord calls run while WindowManager's lock is held; broadcasting
        // synchronously from there can stall the binder queue, so post it.
        mainHandler.post(() -> {
            try {
                Intent intent = new Intent(HostedOrientationRequest.ACTION);
                intent.setPackage(CommonConstant.APP_PACKAGE_NAME);
                intent.putExtra(HostedOrientationRequest.EXTRA_DISPLAY_ID, displayId);
                intent.putExtra(HostedOrientationRequest.EXTRA_REQUESTED_ORIENTATION,
                        orientation);
                if (packageName != null) {
                    intent.putExtra(HostedOrientationRequest.EXTRA_PACKAGE, packageName);
                }
                intent.addFlags(Intent.FLAG_RECEIVER_FOREGROUND);
                context.sendBroadcastAsUser(intent,
                        UserHandle.getUserHandleForUid(android.os.Process.SYSTEM_UID));
                Log.i(TAG, "Forwarded hosted orientation: display=" + displayId
                        + " orientation=" + orientation + " package=" + packageName);
            } catch (Throwable t) {
                Log.w(TAG, "send hosted orientation broadcast failed: " + t);
            }
        });
    }
}
