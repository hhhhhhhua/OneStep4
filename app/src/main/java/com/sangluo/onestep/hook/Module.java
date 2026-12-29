package com.sangluo.onestep.hook;


import android.app.Application;
import android.content.Context;
import android.util.Log;

import com.sangluo.onestep.hook.displayhooks.DisplayServiceHook;
import com.sangluo.onestep.xiaobu.XiaobuDisplay;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.IXposedHookZygoteInit;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

public class Module implements IXposedHookLoadPackage, IXposedHookZygoteInit {

    private static final String TAG = "OneStep4 EnhanceMirror";

    @Override
    public void initZygote(StartupParam startupParam) throws Throwable {
        Log.d(TAG, "Module initialized at: " + startupParam.modulePath);
    }

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lpparam) throws Throwable {
        if (com.sangluo.onestep.speechassist.SpeechAssistDisplay.TARGET_PACKAGE
                .equals(lpparam.packageName)) {
            Log.d(TAG, "Hooking speech assist display process");
            XposedHelpers.findAndHookMethod(Application.class, "attach", Context.class,
                    new XC_MethodHook() {
                        @Override protected void afterHookedMethod(MethodHookParam hook) {
                            if (hook.thisObject instanceof Application) {
                                com.sangluo.onestep.speechassist.SpeechAssistDisplay.install(
                                        (Application) hook.thisObject);
                            }
                        }
                    });
            return;
        }
        if (XiaobuDisplay.TARGET_PACKAGE.equals(lpparam.packageName)) {
            Log.d(TAG, "Hooking xiaobu display process");
            XposedHelpers.findAndHookMethod(Application.class, "attach", Context.class,
                    new XC_MethodHook() {
                        @Override protected void afterHookedMethod(MethodHookParam hook) {
                            if (hook.thisObject instanceof Application) {
                                XiaobuDisplay.install((Application) hook.thisObject);
                            }
                        }
                    });
            return;
        }
        if (com.sangluo.onestep.xiaobu.ScreenTranslateDisplay.isTarget(lpparam.packageName)) {
            Log.d(TAG, "Hooking screen translate display process");
            XposedHelpers.findAndHookMethod(Application.class, "attach", Context.class,
                    new XC_MethodHook() {
                        @Override protected void afterHookedMethod(MethodHookParam hook) {
                            if (hook.thisObject instanceof Application) {
                                com.sangluo.onestep.xiaobu.ScreenTranslateDisplay.install(
                                        (Application) hook.thisObject);
                            }
                        }
                    });
            return;
        }
        if (BaiduImeHook.PACKAGE.equals(lpparam.packageName)) {
            BaiduImeHook.handleLoadPackage(lpparam);
            return;
        }
        if (!lpparam.packageName.equals("android")) {
            return;
        }

        Log.d(TAG, "Hooking system_server process");
        try {
            CloneLaunchUserHook.hook(lpparam.classLoader);
            Log.d(TAG, "CloneLaunchUserHook loaded");
        } catch (Throwable t) {
            Log.e(TAG, "CloneLaunchUserHook failed", t);
        }

        try {
            DisplayServiceHook.hook(lpparam);
            Log.d(TAG, "DisplayServiceHook loaded");
        } catch (Throwable t) {
            Log.e(TAG, "DisplayServiceHook failed", t);
        }
        try {
            com.sangluo.onestep.speechassist.SpeechAssistSystemHook.hook(lpparam);
        } catch (Throwable t) {
            Log.e(TAG, "SpeechAssistSystemHook failed", t);
        }
        try {
            OneStepSecureWindowHook.bootstrap(lpparam.classLoader);
            Log.d(TAG, "OneStepSecureWindowHook loaded");
        } catch (Throwable t) {
            Log.e(TAG, "OneStepSecureWindowHook failed", t);
        }
        try {
            HostedOrientationRequestHook.hook(lpparam.classLoader);
        } catch (Throwable t) {
            Log.e(TAG, "HostedOrientationRequestHook failed", t);
        }
        try {
            OplusVirtualDisplayCaptureHook.hook(lpparam.classLoader);
            Log.d(TAG, "OplusVirtualDisplayCaptureHook loaded");
        } catch (Throwable t) {
            Log.e(TAG, "OplusVirtualDisplayCaptureHook failed", t);
        }

    }
}
