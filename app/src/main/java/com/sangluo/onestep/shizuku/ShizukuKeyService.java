package com.sangluo.onestep.shizuku;

import android.os.RemoteException;
import android.util.Log;

import com.sangluo.onestep.IEscCallback;
import com.sangluo.onestep.IShizukuKeyService;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class ShizukuKeyService extends IShizukuKeyService.Stub {

    private static final String TAG = "OneStep40";
    /** Linux key name plus DOWN/UP/REPEAT from {@code getevent -l}. */
    private static final Pattern KEY_EVENT_PATTERN =
            Pattern.compile("(KEY_[A-Z0-9_]+)\\s+(DOWN|UP|REPEAT)");
    private static final String[] MODIFIER_ORDER = {
            "LCTRL", "RCTRL", "LALT", "RALT", "LSHIFT", "RSHIFT", "LMETA", "RMETA"};
    private IEscCallback mCallback;

    // 防抖机制：记录上一次触发的时间戳
    private long mLastTriggerTime = 0;
    private static final long DEBOUNCE_INTERVAL_MS = 300; // 300毫秒防抖间隔

    public ShizukuKeyService() {
        // 启动前清理旧的 getevent 进程，防止重复监听
        killOldGeteventProcess();
        startKernelInputListener();
    }

    private void killOldGeteventProcess() {
        try {
            // 杀掉当前用户下残留的 getevent 进程
            Runtime.getRuntime().exec("pkill -f getevent");
            Thread.sleep(100); // 稍微等待 100ms 确保旧进程完全退出
        } catch (Exception ignored) {}
    }

    private void startKernelInputListener() {
        new Thread(() -> {
            Log.d(TAG, "正在启动内核级 input 事件监听器 (getevent)...");
            Process process = null;
            BufferedReader reader = null;
            try {
                // -l 参数输出文字格式，-q 参数去除多余的前缀打印
                process = Runtime.getRuntime().exec("getevent -l -q");
                reader = new BufferedReader(new InputStreamReader(process.getInputStream()));

                // Tracks the modifiers held right now so a combination such as Ctrl+H is
                // reported as one canonical key instead of two independent presses.
                Set<String> pressedModifiers = new HashSet<>();
                String line;
                while ((line = reader.readLine()) != null) {
                    if (!line.contains("EV_KEY")) {
                        continue;
                    }
                    Matcher matcher = KEY_EVENT_PATTERN.matcher(line);
                    if (!matcher.find()) {
                        continue;
                    }
                    String linuxKey = matcher.group(1);
                    String state = matcher.group(2);
                    String modifier = modifierName(linuxKey);
                    if (modifier != null) {
                        if ("DOWN".equals(state)) {
                            pressedModifiers.add(modifier);
                        } else if ("UP".equals(state)) {
                            pressedModifiers.remove(modifier);
                            // The window switcher stays open while its first key is
                            // held, so releases must reach the app.
                            dispatchKeyReleased(modifier);
                        }
                        continue;
                    }
                    if (!"DOWN".equals(state)) {
                        if ("UP".equals(state)) {
                            dispatchKeyReleased(linuxKey);
                        }
                        continue;
                    }
                    StringBuilder keySpec = new StringBuilder();
                    for (String modifierKey : MODIFIER_ORDER) {
                        if (pressedModifiers.contains(modifierKey)) {
                            keySpec.append(modifierKey).append('+');
                        }
                    }
                    keySpec.append(linuxKey);
                    dispatchKeyEvent(keySpec.toString());
                }
            } catch (Throwable e) {
                Log.e(TAG, "getevent 监听异常: ", e);
                e.printStackTrace();
            } finally {
                if (reader != null) {
                    try { reader.close(); } catch (Exception ignored) {}
                }
                if (process != null) {
                    process.destroy();
                }
            }
        }, "KernelInputMonitorThread").start();
    }

    /** Maps a modifier key to its canonical prefix, or {@code null} for normal keys. */
    private static String modifierName(String linuxKey) {
        switch (linuxKey) {
            case "KEY_LEFTCTRL":
                return "LCTRL";
            case "KEY_RIGHTCTRL":
                return "RCTRL";
            case "KEY_LEFTALT":
                return "LALT";
            case "KEY_RIGHTALT":
                return "RALT";
            case "KEY_LEFTSHIFT":
                return "LSHIFT";
            case "KEY_RIGHTSHIFT":
                return "RSHIFT";
            case "KEY_LEFTMETA":
                return "LMETA";
            case "KEY_RIGHTMETA":
                return "RMETA";
            default:
                return null;
        }
    }

    /**
     * 统一控制事件分发（带防抖逻辑）
     */
    private synchronized void dispatchKeyEvent(String key_type) {
        long currentTime = System.currentTimeMillis();
        // The window switcher cycles on repeated Tab presses, which must not be
        // swallowed by the duplicate-event debounce.
        boolean repeatable = key_type.endsWith("KEY_TAB");
        if (!repeatable && currentTime - mLastTriggerTime <= DEBOUNCE_INTERVAL_MS) {
            return;
        }
        mLastTriggerTime = currentTime;
        Log.d(TAG, "【全局按键触发成功！】 " + key_type);
        if (mCallback != null) {
            try {
                mCallback.onEscPressed(key_type);
            } catch (RemoteException e) {
                Log.e(TAG, "回调主 App 失败", e);
            }
        }
    }

    private void dispatchKeyReleased(String key_type) {
        if (mCallback == null) {
            return;
        }
        try {
            mCallback.onKeyReleased(key_type);
        } catch (RemoteException e) {
            Log.e(TAG, "回调主 App 失败", e);
        }
    }

    @Override
    public void setCallback(IEscCallback callback) throws RemoteException {
        this.mCallback = callback;
        Log.d(TAG, "主 App 回调接口绑定成功！");
    }

    @Override
    public void destroy() {
        System.exit(0);
    }
}