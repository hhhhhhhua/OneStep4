package com.sangluo.onestep;

import static com.sangluo.onestep.utils.ExtDisplayUtil.TYPE_VIRTUAL;

import android.content.Intent;
import android.os.Binder;
import android.os.Bundle;
import android.os.IBinder;
import android.os.Parcel;
import android.os.RemoteException;
import android.util.Log;
import android.view.Display;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.sangluo.onestep.shizuku.RootInputBridgeService;
import com.sangluo.onestep.utils.ExtDisplayUtil;
import com.sangluo.onestep.utils.ReflectUtil;
import com.sangluo.onestep.utils.SysServiceObjUtil;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.HashSet;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.zip.DeflaterInputStream;

/** Intercepts cross-package starts while a OneStep virtual display owns focus. */
final class RootCrossAppLaunchController extends Binder {
    private static final String TAG = "OneStepLaunchRouter";
    private static final String DESCRIPTOR = "android.app.IActivityController";

    private final RootVirtualDisplayBridge displayBridge;
    private final int activityStartingTransaction;
    private final int activityResumingTransaction;
    private final int appCrashedTransaction;
    private final int appEarlyNotRespondingTransaction;
    private final int appNotRespondingTransaction;
    private final int systemNotRespondingTransaction;
    private Intent lastIntent = null;
    private String lastTargetPackage = null;
    private final ExecutorService executor =
            Executors.newSingleThreadExecutor();

    private RootCrossAppLaunchController(RootVirtualDisplayBridge displayBridge,
                                         Class<?> controllerStubClass)
            throws ReflectiveOperationException {
        this.displayBridge = displayBridge;
        activityStartingTransaction = readTransaction(
                controllerStubClass, "TRANSACTION_activityStarting");
        activityResumingTransaction = readTransaction(
                controllerStubClass, "TRANSACTION_activityResuming");
        appCrashedTransaction = readTransaction(
                controllerStubClass, "TRANSACTION_appCrashed");
        appEarlyNotRespondingTransaction = readTransaction(
                controllerStubClass, "TRANSACTION_appEarlyNotResponding");
        appNotRespondingTransaction = readTransaction(
                controllerStubClass, "TRANSACTION_appNotResponding");
        systemNotRespondingTransaction = readTransaction(
                controllerStubClass, "TRANSACTION_systemNotResponding");
        attachInterface(null, DESCRIPTOR);
    }

    static RootCrossAppLaunchController install(RootVirtualDisplayBridge displayBridge)
            throws ReflectiveOperationException {
        Object activityTaskManager = RootActivityManagerCompat.getTaskService();

        Class<?> controllerInterface = Class.forName("android.app.IActivityController");
        Class<?> controllerStubClass = Class.forName("android.app.IActivityController$Stub");
        RootCrossAppLaunchController controller = new RootCrossAppLaunchController(
                displayBridge, controllerStubClass);
        Object controllerProxy = Proxy.newProxyInstance(
                controllerInterface.getClassLoader(),
                new Class<?>[] {controllerInterface},
                (proxy, method, args) -> {
                    String name = method.getName();
                    if ("asBinder".equals(name)) {
                        return controller;
                    }
                    if ("toString".equals(name)) {
                        return "OneStepRootCrossAppLaunchController";
                    }
                    if ("hashCode".equals(name)) {
                        return System.identityHashCode(proxy);
                    }
                    if ("equals".equals(name)) {
                        return proxy == (args == null ? null : args[0]);
                    }
                    Class<?> returnType = method.getReturnType();
                    if (returnType == boolean.class) {
                        return true;
                    }
                    if (returnType == int.class) {
                        return 0;
                    }
                    return null;
                });
        Method setActivityController = activityTaskManager.getClass().getMethod(
                "setActivityController", controllerInterface, boolean.class);
        setActivityController.setAccessible(true);
        setActivityController.invoke(activityTaskManager, controllerProxy, false);
        Log.i(TAG, "installed root activity launch controller");
        return controller;
    }

    @Override
    protected boolean onTransact(int code, Parcel data, Parcel reply, int flags)
            throws RemoteException {
//        Log.d(TAG, "onTransact code:"+code + ", data:"+data + ", reply: "+reply + ", flags: "+flags);
        if (code == INTERFACE_TRANSACTION) {
            reply.writeString(DESCRIPTOR);
            return true;
        }
        data.enforceInterface(DESCRIPTOR);
        if (code == activityStartingTransaction) {
            Intent intent = data.readInt() == 0 ? null : Intent.CREATOR.createFromParcel(data);
            String targetPackage = data.readString();
            String routingSourcePackage = displayBridge.getRoutingSourcePackage();
            Log.d(TAG, "activityStartingTransaction targetPackage:"+targetPackage+", thread:" + Thread.currentThread().getName()+", getRoutingSourcePackage:"+displayBridge.getRoutingSourcePackage());
            boolean allow;
            boolean b = RootInputBridgeService.judgetCurrentEventDevEqPhoneTouchDev();
            Integer hdmiDisplayId = ExtDisplayUtil.getHdmiDisplayId(SysServiceObjUtil.getCurrentContext());
            lastTargetPackage = targetPackage;
            lastIntent = intent;
            Integer mType = null;
            if (hdmiDisplayId != null){
                Display displayObj = ExtDisplayUtil.getDisplayObj(SysServiceObjUtil.getCurrentContext(), hdmiDisplayId);
                mType = (int)ReflectUtil.invokeMethodVal(Display.class, "getType", displayObj);
            }
            Log.i(TAG, "activityStartingTransaction hdmiDisplayId: " + hdmiDisplayId + ", b: " + b + ", mType: " + mType);
            if (hdmiDisplayId != null && b && mType != TYPE_VIRTUAL) {
                allow = true;
            } else {
                // Route launches from any OneStep-hosted app (desktop, slot app or
                // floating window), not only from the configured built-in desktop.
                // shouldAllowStart verifies recent virtual input, the source app on
                // that display and the real caller package before intercepting.
                allow = shouldAllowStart(intent, targetPackage);
            }

            reply.writeNoException();
            reply.writeInt(allow ? 1 : 0);
            return true;
        }
        if (code == activityResumingTransaction) {
            data.readString();
            reply.writeNoException();
            reply.writeInt(1);
            return true;
        }
        if (code == appCrashedTransaction) {
            data.readString();
            data.readInt();
            data.readString();
            data.readString();
            data.readLong();
            data.readString();
            reply.writeNoException();
            reply.writeInt(0);
            return true;
        }
        if (code == appEarlyNotRespondingTransaction
                || code == appNotRespondingTransaction) {
            data.readString();
            data.readInt();
            data.readString();
            reply.writeNoException();
            reply.writeInt(0);
            return true;
        }
        if (code == systemNotRespondingTransaction) {
            data.readString();
            reply.writeNoException();
            reply.writeInt(0);
            return true;
        }
        return super.onTransact(code, data, reply, flags);
    }

    private boolean shouldAllowStart(Intent intent, String targetPackage) {
        if (intent == null) {
            return true;
        }
        boolean callerCaptured = intent.hasExtra(
                CrossAppLaunchRoutingPolicy.EXTRA_CALLER_PACKAGE);
        String callerPackage = callerCaptured
                ? intent.getStringExtra(
                CrossAppLaunchRoutingPolicy.EXTRA_CALLER_PACKAGE)
                : null;
        if (callerCaptured) {
            intent.removeExtra(CrossAppLaunchRoutingPolicy.EXTRA_CALLER_PACKAGE);
        }
        if (targetPackage == null || targetPackage.isEmpty()
                || displayBridge.consumeLaunchBypass(targetPackage)) {
            return true;
        }

        Log.d(TAG, "shouldAllowStart three startapp: "+targetPackage);
        try {
            RootVirtualDisplayBridge.RoutingSource source =
                    displayBridge.getArmedRoutingSource(targetPackage);
            if (source == null) {
                return true;
            }
            if (callerCaptured
                    && !source.packageName.equals(callerPackage)) {
                Log.i(TAG, "ignore unrelated launch: target=" + targetPackage
                        + ", caller=" + callerPackage
                        + ", source=" + source.packageName
                        + ", display=" + source.displayId);
                return true;
            }
            if (displayBridge.shouldIgnoreLaunchAfterHardwareKey()) {
                Log.i(TAG, "ignore hardware-key launch: target=" + targetPackage
                        + ", caller=" + callerPackage
                        + ", source=" + source.packageName
                        + ", currentInput=" + RootInputBridgeService.getCurrentEventDevId());
                return true;
            }
            if (CrossAppLaunchRoutingPolicy.shouldBypassHomeLaunch(
                    intent.getAction(), intent.hasCategory(Intent.CATEGORY_HOME),
                    intent.hasCategory(Intent.CATEGORY_SECONDARY_HOME))) {
                displayBridge.consumeArmedRoutingSource(source);
                Log.i(TAG, "bypassed HOME launch routing: display=" + source.displayId
                        + " target=" + targetPackage);
                return true;
            }
            if (CrossAppLaunchRoutingPolicy.shouldPreserveCallerTask(
                    intent.getAction(), intent.getFlags())) {
                displayBridge.consumeArmedRoutingSource(source);
                Log.i(TAG, "preserved activity-result launch on source display: source="
                        + source.packageName + " display=" + source.displayId
                        + " target=" + targetPackage + " action=" + intent.getAction());
                return true;
            }
            if (CrossAppLaunchRoutingPolicy.shouldPreserveCallerLaunch(
                    source.packageName, targetPackage)) {
                Intent preserveIntent = new Intent(intent);
                preserveIntent.putExtra(
                        CrossAppLaunchRoutingPolicy.EXTRA_PRESERVE_CALLER_ALLOW, true);
                boolean accepted = displayBridge.routeCrossAppLaunch(
                        source.displayId, source.packageName, preserveIntent, targetPackage);
                if (accepted) {
                    Log.i(TAG, "allow original caller launch and relocate task: source="
                            + source.packageName + " display=" + source.displayId
                            + " target=" + targetPackage);
                }
                // Let Droidspaces launch Anland itself so the app keeps its real
                // caller identity/Intent parameters; OneStep relocates the new task.
                return true;
            }
            boolean routed = displayBridge.routeCrossAppLaunch(
                    source.displayId, source.packageName, new Intent(intent), targetPackage);
            if (routed) {
                Log.i(TAG, "intercepted cross-app launch: source=" + source.packageName
                        + " display=" + source.displayId + " target=" + targetPackage
                        + " action=" + intent.getAction()
                        + " component=" + intent.getComponent());
            }
            return !routed;
        } catch (RuntimeException e) {
            Log.w(TAG, "cross-app launch inspection failed: "
                    + e.getClass().getSimpleName());
            return true;
        }
    }

    private static int readTransaction(Class<?> stubClass, String fieldName)
            throws ReflectiveOperationException {
        Field field = stubClass.getDeclaredField(fieldName);
        field.setAccessible(true);
        return field.getInt(null);
    }

}
