package com.sangluo.onestep.hook;

import android.content.ComponentName;
import android.content.Intent;
import android.graphics.Rect;
import android.os.Bundle;
import android.os.IBinder;
import android.os.UserHandle;
import android.util.Log;

import com.sangluo.onestep.CrossAppLaunchRoutingPolicy;

import java.util.ArrayDeque;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedHelpers;

/**
 * Carries the target profile of a cross-app launch from system_server to OneStep's
 * IActivityController. The controller callback only receives the Intent and package
 * name, so without this a clone-instance launch from a launcher looks identical to
 * launching the primary-user app and gets re-routed to that instance.
 */
public final class CloneLaunchUserHook {
    private static final String TAG = "OneStepCloneLaunch";
    private static final ThreadLocal<ArrayDeque<Integer>> PENDING_USERS =
            ThreadLocal.withInitial(ArrayDeque::new);
    private static final ThreadLocal<ArrayDeque<String>> PENDING_CALLERS =
            ThreadLocal.withInitial(ArrayDeque::new);
    private static final ThreadLocal<Intent> STAMPED_INTENT = new ThreadLocal<>();
    private static boolean installed;

    private CloneLaunchUserHook() {
    }

    public static synchronized void hook(ClassLoader classLoader) {
        if (installed) {
            return;
        }
        installed = true;
        hookLauncherApps(classLoader);
        hookTaskManagerStarts(classLoader);
        hookControllerProxy(classLoader);
    }

    private static void hookLauncherApps(ClassLoader classLoader) {
        try {
            XposedHelpers.findAndHookMethod(
                    "com.android.server.pm.LauncherAppsService$LauncherAppsImpl",
                    classLoader, "startActivityAsUser",
                    IBinder.class, "android.app.IApplicationThread",
                    String.class, String.class, ComponentName.class,
                    Rect.class, Bundle.class, UserHandle.class,
                    new UserHandleArgHook(7));
        } catch (Throwable t) {
            Log.w(TAG, "LauncherApps startActivityAsUser hook unavailable", t);
        }
    }

    private static void hookTaskManagerStarts(ClassLoader classLoader) {
        try {
            XposedHelpers.findAndHookMethod(
                    "com.android.server.wm.ActivityTaskManagerService$LocalService",
                    classLoader, "startActivityAsUser",
                    "android.app.IApplicationThread", String.class, String.class,
                    Intent.class, IBinder.class, int.class, Bundle.class, int.class,
                    new IntUserArgHook(7));
        } catch (Throwable t) {
            Log.w(TAG, "ActivityTaskManagerInternal startActivityAsUser hook unavailable", t);
        }
        try {
            XposedHelpers.findAndHookMethod(
                    "com.android.server.wm.ActivityTaskManagerService",
                    classLoader, "startActivityAsUser",
                    "android.app.IApplicationThread", String.class, String.class,
                    Intent.class, String.class, IBinder.class, String.class,
                    int.class, int.class, "android.app.ProfilerInfo",
                    Bundle.class, int.class, new IntUserArgHook(11));
        } catch (Throwable t) {
            Log.w(TAG, "ActivityTaskManagerService startActivityAsUser hook unavailable", t);
        }
    }

    private static void hookControllerProxy(ClassLoader classLoader) {
        try {
            XposedHelpers.findAndHookMethod(
                    "android.app.IActivityController$Stub$Proxy",
                    classLoader, "activityStarting", Intent.class, String.class,
                    new XC_MethodHook() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam param) {
                            int userId = currentTargetUserId();
                            String callerPackage = currentCallerPackage();
                            if ((userId < 0 && callerPackage == null)
                                    || !(param.args[0] instanceof Intent)) {
                                return;
                            }
                            Intent intent = (Intent) param.args[0];
                            boolean stamped = false;
                            if (userId >= 0 && !intent.hasExtra(
                                    CrossAppLaunchRoutingPolicy.EXTRA_TARGET_USER)) {
                                intent.putExtra(
                                        CrossAppLaunchRoutingPolicy.EXTRA_TARGET_USER,
                                        userId);
                                stamped = true;
                            }
                            if (callerPackage != null && !intent.hasExtra(
                                    CrossAppLaunchRoutingPolicy.EXTRA_CALLER_PACKAGE)) {
                                intent.putExtra(
                                        CrossAppLaunchRoutingPolicy.EXTRA_CALLER_PACKAGE,
                                        callerPackage);
                                stamped = true;
                            }
                            if (stamped) {
                                STAMPED_INTENT.set(intent);
                            }
                        }

                        @Override
                        protected void afterHookedMethod(MethodHookParam param) {
                            Intent stamped = STAMPED_INTENT.get();
                            if (stamped != null) {
                                stamped.removeExtra(
                                        CrossAppLaunchRoutingPolicy.EXTRA_TARGET_USER);
                                stamped.removeExtra(
                                        CrossAppLaunchRoutingPolicy.EXTRA_CALLER_PACKAGE);
                                STAMPED_INTENT.remove();
                            }
                        }
                    });
        } catch (Throwable t) {
            Log.w(TAG, "IActivityController activityStarting hook unavailable", t);
        }
    }

    private static int currentTargetUserId() {
        Integer userId = PENDING_USERS.get().peek();
        return userId == null ? -1 : userId;
    }

    private static String currentCallerPackage() {
        return PENDING_CALLERS.get().peek();
    }

    private static void pushTargetUser(int userId) {
        PENDING_USERS.get().push(userId);
    }

    private static void popTargetUser() {
        ArrayDeque<Integer> users = PENDING_USERS.get();
        if (!users.isEmpty()) {
            users.pop();
        }
        if (users.isEmpty()) {
            PENDING_USERS.remove();
        }
    }

    private static void pushCallerPackage(String callerPackage) {
        PENDING_CALLERS.get().push(callerPackage == null ? "" : callerPackage);
    }

    private static void popCallerPackage() {
        ArrayDeque<String> callers = PENDING_CALLERS.get();
        if (!callers.isEmpty()) {
            callers.pop();
        }
        if (callers.isEmpty()) {
            PENDING_CALLERS.remove();
        }
    }

    private static String callerPackageArg(Object[] args, int index) {
        if (args == null || args.length <= index || !(args[index] instanceof String)) {
            return "";
        }
        String packageName = (String) args[index];
        return packageName == null ? "" : packageName;
    }

    private static int validUserId(int userId) {
        return userId >= 0 ? userId : -1;
    }

    private static final class IntUserArgHook extends XC_MethodHook {
        private final int argIndex;

        IntUserArgHook(int argIndex) {
            this.argIndex = argIndex;
        }

        @Override
        protected void beforeHookedMethod(MethodHookParam param) {
            pushTargetUser(param.args.length > argIndex && param.args[argIndex] instanceof Integer
                    ? validUserId((Integer) param.args[argIndex]) : -1);
            pushCallerPackage(callerPackageArg(param.args, 1));
        }

        @Override
        protected void afterHookedMethod(MethodHookParam param) {
            popTargetUser();
            popCallerPackage();
        }
    }

    private static final class UserHandleArgHook extends XC_MethodHook {
        private final int argIndex;

        UserHandleArgHook(int argIndex) {
            this.argIndex = argIndex;
        }

        @Override
        protected void beforeHookedMethod(MethodHookParam param) {
            Object arg = param.args.length > argIndex ? param.args[argIndex] : null;
            pushTargetUser(arg instanceof UserHandle
                    ? validUserId(((UserHandle) arg).hashCode()) : -1);
            pushCallerPackage(callerPackageArg(param.args, 2));
        }

        @Override
        protected void afterHookedMethod(MethodHookParam param) {
            popTargetUser();
            popCallerPackage();
        }
    }
}
