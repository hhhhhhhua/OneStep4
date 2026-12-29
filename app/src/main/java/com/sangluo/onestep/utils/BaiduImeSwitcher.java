package com.sangluo.onestep.utils;

import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.provider.Settings;
import android.util.Log;

import com.sangluo.onestep.IShizukuCommonService;
import com.sangluo.onestep.hook.BaiduImeHook;

import java.util.concurrent.TimeUnit;

/**
 * Switches the system default input method to the matching Baidu IME while OneStep is
 * active, and restores the previous input method when OneStep exits or is killed.
 *
 * <p>Only the customized Baidu IME version 8.5.303.494 (versionCode 8912) is eligible.
 * A detached root watchdog restores the saved IME if the OneStep process dies without
 * going through the normal Activity/Service lifecycle callbacks.</p>
 */
public final class BaiduImeSwitcher {
    private static final String TAG = "OneStepBaiduImeSwitch";

    public static final String TARGET_PACKAGE = "com.baidu.input_oppo";
    public static final String TARGET_VERSION_NAME = "8.5.303.494";
    public static final int TARGET_VERSION_CODE = 8912;
    public static final String TARGET_IME_ID = "com.baidu.input_oppo/.ImeService";

    private static final String PREFS_NAME = "onestep_baidu_ime_switch";
    private static final String KEY_ORIGINAL_IME = "original_ime";
    private static final String WATCHDOG_SESSION_FILE =
            "/data/local/tmp/onestep_ime_watchdog_session";
    private static final Object LOCK = new Object();

    private BaiduImeSwitcher() {
    }

    public static boolean isTargetAvailable(Context context) {
        if (context == null) {
            return false;
        }
        try {
            PackageManager pm = context.getPackageManager();
            PackageInfo info = pm.getPackageInfo(TARGET_PACKAGE, PackageManager.GET_SERVICES);
            if (info.versionCode != TARGET_VERSION_CODE
                    || !TARGET_VERSION_NAME.equals(info.versionName)) {
                return false;
            }
            ServiceInfo[] services = info.services;
            if (services == null) {
                return false;
            }
            String serviceName = TARGET_IME_ID.substring(0, TARGET_IME_ID.indexOf('/'))
                    + "." + "ImeService";
            for (ServiceInfo service : services) {
                if (service != null && (service.name.equals(serviceName)
                        || service.name.equals("com.baidu.input_oppo.ImeService"))) {
                    return true;
                }
            }
        } catch (Throwable error) {
            Log.w(TAG, "check Baidu IME availability failed: " + error.getMessage());
        }
        return false;
    }

    public static String currentInputMethod(Context context) {
        if (context == null) {
            return null;
        }
        try {
            return Settings.Secure.getString(context.getContentResolver(),
                    Settings.Secure.DEFAULT_INPUT_METHOD);
        } catch (Throwable error) {
            return null;
        }
    }

    /** Called when OneStep starts/resumes. Switches to Baidu only when it matches. */
    public static void activateOnStart(Context context) {
        if (context == null || !isTargetAvailable(context)) {
            return;
        }
        final Context app = context.getApplicationContext() != null
                ? context.getApplicationContext() : context;
        final SharedPreferences prefs = app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        final String current = currentInputMethod(app);
        if (TARGET_IME_ID.equals(current)) {
            return;
        }
        if (current == null || current.isEmpty()) {
            return;
        }
        prefs.edit().putString(KEY_ORIGINAL_IME, current).commit();
        Thread thread = new Thread(() -> {
            synchronized (LOCK) {
                if (!isTargetAvailable(app)) {
                    return;
                }
                String original = prefs.getString(KEY_ORIGINAL_IME, null);
                if (original == null || original.isEmpty() || TARGET_IME_ID.equals(original)) {
                    return;
                }
                String now = currentInputMethod(app);
                if (TARGET_IME_ID.equals(now)) {
                    return;
                }
                if (now != null && !now.isEmpty() && !now.equals(original)) {
                    original = now;
                    prefs.edit().putString(KEY_ORIGINAL_IME, original).commit();
                }
                startWatchdog(app, original);
                boolean switched = runRootCommand(app,
                        "ime enable " + TARGET_IME_ID + "; ime set " + TARGET_IME_ID);
                if (!switched) {
                    runRootCommand(app,
                            "settings put secure default_input_method " + TARGET_IME_ID);
                }
                Log.i(TAG, "switch to Baidu IME requested, original=" + original);
            }
        }, "onestep-baidu-ime-activate");
        thread.setDaemon(true);
        thread.start();
    }

    /** Called when OneStep exits, is removed from recents, crashes, or is killed. */
    public static void restoreOnExit(Context context) {
        if (context == null) {
            return;
        }
        final Context app = context.getApplicationContext() != null
                ? context.getApplicationContext() : context;
        final SharedPreferences prefs = app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        synchronized (LOCK) {
            String original = prefs.getString(KEY_ORIGINAL_IME, null);
            if (original == null || original.isEmpty()) {
                clearWatchdogSession(app);
                disableEnhanceFlag(app);
                return;
            }
            prefs.edit().remove(KEY_ORIGINAL_IME).commit();
            clearWatchdogSession(app);
            if (TARGET_IME_ID.equals(original)) {
                disableEnhanceFlag(app);
                return;
            }
            String current = currentInputMethod(app);
            if (!TARGET_IME_ID.equals(current)) {
                disableEnhanceFlag(app);
                return;
            }
            String flagCommand = "settings put global "
                    + BaiduImeHook.ACTIVE_GLOBAL_KEY + " 0; settings put global "
                    + BaiduImeHook.HOST_DISPLAY_GLOBAL_KEY + " -1; settings put global "
                    + BaiduImeHook.HOST_PORTRAIT_GLOBAL_KEY + " 0";
            boolean restored = runRootCommand(app,
                    "settings put secure default_input_method " + original
                            + "; ime set " + original + "; " + flagCommand);
            if (!restored) {
                runRootCommand(app, "settings put secure default_input_method "
                        + original + "; " + flagCommand);
            }
            Log.i(TAG, "restore input method requested, original=" + original);
        }
    }

    private static void disableEnhanceFlag(Context app) {
        runRootCommand(app, "settings put global "
                + BaiduImeHook.ACTIVE_GLOBAL_KEY + " 0; settings put global "
                + BaiduImeHook.HOST_DISPLAY_GLOBAL_KEY + " -1");
    }

    private static void startWatchdog(Context app, String original) {
        if (original == null || original.isEmpty() || TARGET_IME_ID.equals(original)) {
            return;
        }
        String token = System.currentTimeMillis() + "-" + android.os.Process.myPid();
        int pid = android.os.Process.myPid();
        String script = "pid=" + pid + ";\n"
                + "orig=" + shellQuote(original) + ";\n"
                + "target=" + shellQuote(TARGET_IME_ID) + ";\n"
                + "token=" + shellQuote(token) + ";\n"
                + "session=" + WATCHDOG_SESSION_FILE + ";\n"
                + "while kill -0 $pid 2>/dev/null; do sleep 1; done;\n"
                + "if [ \"$(cat $session 2>/dev/null)\" = \"$token\" ]; then\n"
                + "  cur=$(settings get secure default_input_method 2>/dev/null);\n"
                + "  if [ \"$cur\" = \"$target\" ]; then\n"
                + "    settings put secure default_input_method \"$orig\" >/dev/null 2>&1;\n"
                + "    ime set \"$orig\" >/dev/null 2>&1;\n"
                + "  fi;\n"
                + "  settings put global " + BaiduImeHook.ACTIVE_GLOBAL_KEY
                + " 0 >/dev/null 2>&1;\n"
                + "  settings put global " + BaiduImeHook.HOST_DISPLAY_GLOBAL_KEY
                + " -1 >/dev/null 2>&1;\n"
                + "  settings put global " + BaiduImeHook.HOST_PORTRAIT_GLOBAL_KEY
                + " 0 >/dev/null 2>&1;\n"
                + "  rm -f $session;\n"
                + "fi\n";
        String command = "echo " + shellQuote(token) + " > " + WATCHDOG_SESSION_FILE + "; "
                + "setsid sh -c " + shellQuote(script) + " </dev/null >/dev/null 2>&1 &";
        Log.i(TAG, "start Baidu IME exit watchdog pid=" + pid + " token=" + token);
        runRootCommand(app, command);
    }

    private static void clearWatchdogSession(Context app) {
        runRootCommand(app, "rm -f " + WATCHDOG_SESSION_FILE);
    }

    private static String shellQuote(String value) {
        if (value == null) {
            return "''";
        }
        return "'" + value.replace("'", "'\\''") + "'";
    }

    private static boolean runRootCommand(Context context, String command) {
        try {
            IShizukuCommonService service = ShizukuServiceUtil.getShizukuCommonService();
            if (service != null) {
                int exitCode = service.run(command, 5).exitCode;
                if (exitCode == 0) {
                    return true;
                }
            }
        } catch (Throwable error) {
            Log.w(TAG, "root command via Shizuku failed: " + error.getMessage());
        }
        Process process = null;
        try {
            process = new ProcessBuilder("su", "-c", command)
                    .redirectErrorStream(true).start();
            if (!process.waitFor(4, TimeUnit.SECONDS)) {
                process.destroy();
                return false;
            }
            return process.exitValue() == 0;
        } catch (Throwable error) {
            Log.w(TAG, "root command via su failed: " + error.getMessage());
            return false;
        } finally {
            if (process != null) {
                try {
                    process.destroy();
                } catch (Throwable ignored) {
                }
            }
        }
    }
}
