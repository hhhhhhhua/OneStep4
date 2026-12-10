package com.sangluo.onestep.speechassist;

import android.content.Context;
import android.content.SharedPreferences;
import android.provider.Settings;
import android.util.Log;

import com.sangluo.onestep.IShizukuCommonService;
import com.sangluo.onestep.constant.CommonConstant;
import com.sangluo.onestep.hook.DisPlayStringConst;
import com.sangluo.onestep.utils.ShizukuServiceUtil;

/**
 * Carries the "小布助手显示在副屏" switch into system_server.
 *
 * <p>system_server cannot start the module's {@code RemotePreferenceProvider} (the provider
 * lives in the OneStep app process, so the query from the system process either fails or
 * has to wait for a process start that it is not allowed to trigger). Publishing the value
 * into {@code Settings.Global} gives the ATMS hook a channel that is served by the settings
 * provider inside system_server itself, so it is readable before the app process exists.
 */
public final class SpeechAssistSwitch {
    public static final String GLOBAL_KEY = "onestep_speech_assist_display";
    /** 使用小布识屏的镜像键，识屏翻译页面读取它决定是否跟随 OneStep 的屏幕。 */
    public static final String XIAOBU_GLOBAL_KEY = "onestep_xiaobu_display";
    /** OneStep 当前所在屏幕的 displayId，副屏可能是虚拟屏幕，别的进程不一定能自行找到。 */
    public static final String HOST_DISPLAY_KEY = "onestep_xiaobu_display_id";
    private static final String TAG = "OneStepSpeechAssist";
    private static volatile int publishedHostDisplayId = -1;

    private SpeechAssistSwitch() {
    }

    /** Shell fragment that mirrors the saved preference into Settings.Global. */
    public static String settingsCommand(boolean enabled) {
        return "settings put global " + GLOBAL_KEY + " " + (enabled ? 1 : 0);
    }

    /** Same mirror for the 识屏 switch (use_xiaobu_screen). */
    public static String xiaobuSettingsCommand(boolean enabled) {
        return "settings put global " + XIAOBU_GLOBAL_KEY + " " + (enabled ? 1 : 0);
    }

    /** Reads the mirrored switch; -1 means "never published". */
    public static int read(Context context) {
        if (context == null) {
            return -1;
        }
        try {
            return Settings.Global.getInt(context.getContentResolver(), GLOBAL_KEY, -1);
        } catch (Throwable error) {
            Log.w(TAG, "read speech assist switch failed", error);
            return -1;
        }
    }

    /** Reads the mirrored 识屏 switch; -1 means "never published". */
    public static int readXiaobu(Context context) {
        if (context == null) {
            return -1;
        }
        try {
            return Settings.Global.getInt(context.getContentResolver(), XIAOBU_GLOBAL_KEY, -1);
        } catch (Throwable error) {
            Log.w(TAG, "read xiaobu switch failed", error);
            return -1;
        }
    }

    /** 读取 OneStep 广播的屏幕 id；-1 表示还没发布过。 */
    public static int readHostDisplayId(Context context) {
        if (context == null) {
            return -1;
        }
        try {
            return Settings.Global.getInt(context.getContentResolver(), HOST_DISPLAY_KEY, -1);
        } catch (Throwable error) {
            Log.w(TAG, "read host display id failed", error);
            return -1;
        }
    }

    /**
     * 把 MainActivity 实际所在的 displayId 写进 Settings.Global。
     *
     * <p>外接屏幕换成虚拟屏幕时，Translation 进程用 DisplayManager/任务列表找不到
     * OneStep 的屏幕（私有虚拟屏幕对其他进程不可见、任务查询受限），只能退回默认屏幕。
     * OneStep 自己知道答案，发布出来即可。
     */
    public static void setHostDisplayId(Context context, int displayId) {
        if (context == null || displayId <= 0 || displayId == publishedHostDisplayId) {
            return;
        }
        publishedHostDisplayId = displayId;
        final String command = "settings put global " + HOST_DISPLAY_KEY + " " + displayId;
        Thread thread = new Thread(() -> publishCommand(context, command, HOST_DISPLAY_KEY),
                "onestep-host-display");
        thread.setDaemon(true);
        thread.start();
    }

    /**
     * Publishes the persisted preference so system_server sees it before the OneStep
     * process (and therefore its preference provider) is running.
     */
    public static void publishAsync(Context context) {
        if (context == null) {
            return;
        }
        final String command;
        try {
            SharedPreferences prefs = context.getSharedPreferences(
                    CommonConstant.MODULE_PREFS_NAME, Context.MODE_PRIVATE);
            boolean speechAssist = prefs.getBoolean(
                    DisPlayStringConst.USE_SPEECH_ASSIST_SCREEN_CONST, false);
            boolean xiaobu = prefs.getBoolean(
                    DisPlayStringConst.USE_XIAOBU_SCREEN_CONST, false);
            command = settingsCommand(speechAssist) + "; " + xiaobuSettingsCommand(xiaobu);
        } catch (Throwable error) {
            Log.w(TAG, "speech assist pref read failed", error);
            return;
        }
        Thread thread = new Thread(() -> publish(context, command), "onestep-speech-assist-switch");
        thread.setDaemon(true);
        thread.start();
    }

    private static void publishCommand(Context context, String command, String tag) {
        try {
            IShizukuCommonService service = awaitService(20000L);
            if (service != null) {
                int code = service.run(command, 5).exitCode;
                diag(context, tag + " via service command=[" + command + "] exit=" + code);
                if (code == 0) {
                    return;
                }
            } else {
                diag(context, tag + " skipped service=null command=[" + command + "]");
            }
        } catch (Throwable error) {
            Log.w(TAG, tag + " publish via service failed", error);
            diag(context, tag + " service failed " + error);
        }
        try {
            Process process = new ProcessBuilder("su", "-c", command)
                    .redirectErrorStream(true).start();
            int code = process.waitFor();
            Log.i(TAG, tag + " published via su exit=" + code + " command=" + command);
            diag(context, tag + " via su command=[" + command + "] exit=" + code);
        } catch (Throwable error) {
            Log.w(TAG, tag + " publish via su failed", error);
            diag(context, tag + " su failed " + error);
        }
    }

    private static void publish(Context context, String command) {
        try {
            // Shizuku binds its user service asynchronously from Application.onCreate.
            IShizukuCommonService service = awaitService(20000L);
            if (service != null) {
                int code = service.run(command, 5).exitCode;
                diag(context, "publish via service command=[" + command + "] exit=" + code);
                if (code == 0) {
                    return;
                }
            } else {
                diag(context, "publish skipped service=null command=[" + command + "]");
            }
        } catch (Throwable error) {
            Log.w(TAG, "publish speech assist switch via service failed", error);
            diag(context, "publish service failed " + error);
        }
        try {
            Process process = new ProcessBuilder("su", "-c", command)
                    .redirectErrorStream(true).start();
            int code = process.waitFor();
            Log.i(TAG, "published switches via su exit=" + code + " command=" + command);
            diag(context, "publish via su command=[" + command + "] exit=" + code);
        } catch (Throwable error) {
            Log.w(TAG, "publish speech assist switch via su failed", error);
            diag(context, "publish su failed " + error);
        }
    }

    private static IShizukuCommonService awaitService(long timeoutMs) {
        long deadline = android.os.SystemClock.uptimeMillis() + timeoutMs;
        while (android.os.SystemClock.uptimeMillis() < deadline) {
            try {
                IShizukuCommonService service = ShizukuServiceUtil.getShizukuCommonService();
                if (service != null) {
                    return service;
                }
            } catch (Throwable ignored) {
            }
            try {
                Thread.sleep(300L);
            } catch (InterruptedException interrupted) {
                return null;
            }
        }
        return null;
    }

    /** App-external log file shared with the hook diagnostics, readable via MT/adb. */
    private static void diag(Context context, String message) {
        try {
            java.io.File dir = context == null ? null : context.getExternalFilesDir(null);
            if (dir == null) {
                return;
            }
            if (!dir.exists()) {
                dir.mkdirs();
            }
            try (java.io.FileWriter writer = new java.io.FileWriter(
                    new java.io.File(dir, "onestep_speech_assist.log"), true)) {
                writer.write(String.format(java.util.Locale.US, "%d %s%n",
                        System.currentTimeMillis(), message));
            }
        } catch (Throwable ignored) {
        }
    }
}
