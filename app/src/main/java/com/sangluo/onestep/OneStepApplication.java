package com.sangluo.onestep;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.RemoteException;
import android.os.UserManager;
import android.util.Log;

import com.sangluo.onestep.data.apps.LauncherAppRepository;
import com.sangluo.onestep.feature.audio.AudioOutputController;
import com.sangluo.onestep.system.root.PersistentRootShell;
import com.sangluo.onestep.utils.BaiduImeSwitcher;
import com.sangluo.onestep.utils.DeviceUtil;
import com.sangluo.onestep.utils.ShizukuServiceUtil;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

import rikka.shizuku.Shizuku;

/** Warms the shared launcher catalog when another OneStep component starts first. */
public final class OneStepApplication extends Application {
    private static final String TAG = "OneStep40";
    private static final long BACKGROUND_ONLY_EXIT_DELAY_MS = 1000L;
    private static OneStepApplication sInstance;
    private static volatile boolean activityCreatedInProcess;

    private static PersistentRootShell persistentRootShell = new PersistentRootShell();

    @Override
    public void onCreate() {
        super.onCreate();

        if (!Shizuku.pingBinder()) {
            Log.e(TAG + " Shizuku", "Shizuku 未运行");
        }
        if (Shizuku.checkSelfPermission()
                != PackageManager.PERMISSION_GRANTED) {

            Shizuku.requestPermission(100);

            Shizuku.addRequestPermissionResultListener(
                    (requestCode, grantResult) -> {
                        if (requestCode == 100) {
                            if (grantResult == PackageManager.PERMISSION_GRANTED) {
                                Log.d(TAG + " Shizuku", "授权成功");
                            }
                        }
                    });
        }
        ShizukuServiceUtil.bindShizukuService();

        /*try {
            cpFridaJsToDataDir();
        } catch (IOException e) {
            Log.e(TAG, "初始化frida失败：e: " + e.getMessage());
            throw new RuntimeException(e);
        }*/

        UserManager userManager = getSystemService(UserManager.class);
        if (userManager == null || userManager.isUserUnlocked()) {
            LauncherAppRepository.preloadLauncherApps(this);
        }

        this.sInstance = this;
        registerActivityLifecycleCallbacks(new ActivityLifecycleCallbacks() {
            @Override public void onActivityCreated(Activity activity, Bundle state) {
                activityCreatedInProcess = true;
            }
            @Override public void onActivityStarted(Activity activity) {
                activityCreatedInProcess = true;
            }
            @Override public void onActivityResumed(Activity activity) {
            }
            @Override public void onActivityPaused(Activity activity) {
            }
            @Override public void onActivityStopped(Activity activity) {
            }
            @Override public void onActivitySaveInstanceState(Activity activity, Bundle state) {
            }
            @Override public void onActivityDestroyed(Activity activity) {
            }
        });
        if (getPackageName().equals(getProcessName())) {
            new Handler(Looper.getMainLooper()).postDelayed(
                    this::exitIfBackgroundOnlyRestart, BACKGROUND_ONLY_EXIT_DELAY_MS);
        }

        // Re-apply the pinned sound output as soon as OneStep's process starts. Skip
        // Shizuku's user-service processes, which share this class but not the binder.
        if ((userManager == null || userManager.isUserUnlocked())
                && getPackageName().equals(getProcessName())) {
            AudioOutputController.get(this).start();
            // system_server cannot start this app's RemotePreferenceProvider, so mirror the
            // speech-assist switch into Settings.Global for the ATMS hook.
            com.sangluo.onestep.speechassist.SpeechAssistSwitch.publishAsync(this);
        }

        Thread.setDefaultUncaughtExceptionHandler(
                (thread, throwable) -> {

                    Log.e(TAG + "_GlobalCrash",
                            "FATAL EXCEPTION: " + thread.getName(),
                            throwable);

                    // 只有主线程的未捕获异常才代表 UI 已经不可用，需要结束进程。
                    // 外设绑定、焦点切换、显示器回收这类工作线程上的异常只记录并
                    // 结束那一个线程：一个偶发失败不能把整个 OneStep（以及正在其中
                    // 运行的其它应用）一起带走。
                    if (isMainThread(thread)) {
                        DeviceUtil.releaseDevicesToDefaultDisplay();
                        BaiduImeSwitcher.restoreOnExit(sInstance);
                        System.exit(0);
                    }
                }
        );
    }

    /**
     * A process created only for the bound notification listener (for example by the
     * system immediately after a Settings force-stop) has no Activity. Exit it again
     * and detach the listener so force-stop sticks and the app does not restart itself.
     */
    private void exitIfBackgroundOnlyRestart() {
        if (activityCreatedInProcess) {
            return;
        }
        Log.i(TAG, "Background-only process restart; exiting OneStep");
        DeviceUtil.releaseDevicesToDefaultDisplay();
        BaiduImeSwitcher.restoreOnExit(this);
        if (!MediaNotificationListenerService.disallowListenerAccessForExit(this)) {
            Log.w(TAG, "Unable to detach notification listener; keeping process");
            return;
        }
        android.os.Process.killProcess(android.os.Process.myPid());
        System.exit(0);
    }

    private static boolean isMainThread(Thread thread) {
        Looper mainLooper = Looper.getMainLooper();
        return mainLooper != null && thread == mainLooper.getThread();
    }

    private void cpFridaJsToDataDir() throws IOException {
        File dir = new File(getFilesDir(), "frida");

        if (!dir.exists() && !dir.mkdirs()) {
            throw new IOException("Failed to create " + dir);
        }

        File jsFile = new File(dir, "hook_one_step.js");

        try (InputStream in = getAssets().open("hook_one_step.js");
             OutputStream out = new FileOutputStream(jsFile)) {

            byte[] buffer = new byte[8192];
            int len;

            while ((len = in.read(buffer)) != -1) {
                out.write(buffer, 0, len);
            }
        }

        Log.i(TAG + "_Frida", "JS: " + jsFile.getAbsolutePath());
        Log.i(TAG + "_Frida", "JS exists=" + jsFile.exists()
                + ", size=" + jsFile.length());

        try {
            String nativeDir = getApplicationInfo().nativeLibraryDir;
            File configSo = new File(nativeDir, "libasdgd.config.so");
            Log.d(TAG + "_Frida", "配置文件是否存在: " + configSo.exists());

            System.loadLibrary("asdgd");

            Log.d(TAG + "_Frida", "after loadLibrary");
        } catch (Throwable e) {
            Log.e(TAG + "_Frida", "load asdgd FAILED", e);
            throw e;
        }

        Log.e(TAG + "_Frida",
                "nativeLibraryDir = " +
                        getApplicationInfo().nativeLibraryDir);
    }

    /**
     * 获取全局静态 Application Context
     */
    public static Context getContext() {
        return sInstance;
    }

    /**
     * 获取全局 Application 实例
     */
    public static OneStepApplication getInstance() {
        return sInstance;
    }
}
