package com.sangluo.onestep.shizuku;

import android.os.Build;
import android.os.IBinder;
import android.os.SystemClock;
import android.util.Log;

import com.sangluo.onestep.IShizukuCommonService;
import com.sangluo.onestep.RootVirtualDisplayBridge;
import com.sangluo.onestep.system.root.ShellCommandResult;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class ShizukuCommonService extends IShizukuCommonService.Stub{

    private static final String TAG = "OneStep40";
    private final BlockingQueue<String> outputLines = new LinkedBlockingQueue<>();
    private Process process;
    private BufferedWriter inputWriter;
    private Thread readerThread;
    private int commandSequence;
    private volatile boolean rootAccessConfirmed;

    @Override
    public IBinder getService(String serviceName){
        try {
            Class<?> serviceManager = Class.forName("android.os.ServiceManager");
            Method getService = serviceManager.getDeclaredMethod("getService", String.class);
            getService.setAccessible(true);
            Object result = getService.invoke(null, serviceName);
            if (!(result instanceof IBinder)) {
                Log.e(TAG, "root display service unavailable");
                throw new IllegalStateException("root display service unavailable: " + result);
            }
            return (IBinder)result;
        } catch (ClassNotFoundException | NoSuchMethodException | IllegalAccessException
                 | InvocationTargetException e) {
            Log.e(TAG, "cannot resolve root display service", e);
            throw new IllegalStateException("cannot resolve root display service", e);
        }
    }

    private static final int DISPLAY_POWER_OFF = 0;
    private static final int DISPLAY_POWER_ON = 2;
    private Boolean phoneDisplayPowerOn;
    private long internalPhysicalDisplayId = -1L;
    private Class<?> displayControlClass;

    /**
     * Turns the built-in phone display panel on or off while the HDMI/扩展屏 stays lit.
     * Mirrors DisplayServiceHook.powerControl: only the panel is powered down, so the
     * device does not sleep and tasks on display 0 keep running.
     */
    @Override
    public synchronized boolean setPhoneDisplayPower(boolean on) {
        boolean applied = applyDisplayPowerMode(on ? DISPLAY_POWER_ON : DISPLAY_POWER_OFF);
        if (applied) {
            phoneDisplayPowerOn = on;
        }
        Log.i(TAG, "setPhoneDisplayPower on=" + on + " applied=" + applied);
        return applied;
    }

    @Override
    public synchronized boolean isPhoneDisplayPowerOn() {
        Boolean queried = queryPhoneDisplayPowerOn();
        if (queried != null) {
            phoneDisplayPowerOn = queried;
        }
        return phoneDisplayPowerOn == null || phoneDisplayPowerOn;
    }

    private boolean applyDisplayPowerMode(int mode) {
        try {
            IBinder token = findInternalDisplayToken();
            if (token == null) {
                Log.w(TAG, "无法获取内置屏幕 display token");
                return false;
            }
            Class<?> surfaceControl = Class.forName("android.view.SurfaceControl");
            Method setDisplayPowerMode = surfaceControl.getDeclaredMethod(
                    "setDisplayPowerMode", IBinder.class, int.class);
            setDisplayPowerMode.setAccessible(true);
            setDisplayPowerMode.invoke(null, token, mode);
            Log.w(TAG, "手机屏幕："+mode);
            return true;
        } catch (Throwable e) {
            Log.w(TAG, "SurfaceControl.setDisplayPowerMode 失败", e);
            return false;
        }
    }

    /**
     * Android 14+ removed the display-token helpers from SurfaceControl. The system
     * server DisplayControl still provides them, so load services.jar through
     * ClassLoaderFactory (same approach as the standalone Control.dex helper) and bind
     * the android_servers native library to that loader.
     */
    private synchronized Class<?> displayControlClass() throws Exception {
        if (displayControlClass != null) {
            return displayControlClass;
        }
        Class<?> factory = Class.forName("com.android.internal.os.ClassLoaderFactory");
        Method createClassLoader = factory.getDeclaredMethod("createClassLoader",
                String.class, String.class, String.class, ClassLoader.class,
                int.class, boolean.class, String.class);
        createClassLoader.setAccessible(true);
        ClassLoader loader = (ClassLoader) createClassLoader.invoke(null,
                "/system/framework/services.jar", null, null,
                ClassLoader.getSystemClassLoader(), 0, true, null);
        Class<?> control = loader.loadClass("com.android.server.display.DisplayControl");
        try {
            Method loadLibrary0 = Runtime.class.getDeclaredMethod(
                    "loadLibrary0", Class.class, String.class);
            loadLibrary0.setAccessible(true);
            loadLibrary0.invoke(Runtime.getRuntime(), control, "android_servers");
        } catch (Throwable e) {
            Log.w(TAG, "加载 android_servers 失败", e);
        }
        displayControlClass = control;
        return control;
    }

    private IBinder findInternalDisplayToken() throws ReflectiveOperationException {
        if (Build.VERSION.SDK_INT >= 34) {
            try {
                Class<?> control = displayControlClass();
                Method idsMethod = control.getMethod("getPhysicalDisplayIds");
                long[] ids = (long[]) idsMethod.invoke(null);
                if (ids != null && ids.length > 0) {
                    internalPhysicalDisplayId = ids[0];
                    Method tokenMethod = control.getMethod(
                            "getPhysicalDisplayToken", long.class);
                    Object token = tokenMethod.invoke(null, ids[0]);
                    if (token instanceof IBinder) {
                        return (IBinder) token;
                    }
                }
            } catch (Throwable e) {
                Log.w(TAG, "DisplayControl 获取 display token 失败", e);
            }
        }
        Class<?> surfaceControl = Class.forName("android.view.SurfaceControl");
        long[] ids = physicalDisplayIds(surfaceControl);
        if (ids != null && ids.length > 0) {
            Method tokenMethod = surfaceControl.getDeclaredMethod(
                    "getPhysicalDisplayToken", long.class);
            tokenMethod.setAccessible(true);
            Object token = tokenMethod.invoke(null, ids[0]);
            if (token instanceof IBinder) {
                return (IBinder) token;
            }
        }
        try {
            Method internalToken = surfaceControl.getDeclaredMethod("getInternalDisplayToken");
            internalToken.setAccessible(true);
            Object token = internalToken.invoke(null);
            if (token instanceof IBinder) {
                return (IBinder) token;
            }
        } catch (NoSuchMethodException ignored) {
            // Older Android versions without getInternalDisplayToken.
        }
        return null;
    }

    private long[] physicalDisplayIds(Class<?> surfaceControl) {
        try {
            Method idsMethod = surfaceControl.getDeclaredMethod("getPhysicalDisplayIds");
            idsMethod.setAccessible(true);
            long[] ids = (long[]) idsMethod.invoke(null);
            if (ids != null && ids.length > 0) {
                internalPhysicalDisplayId = ids[0];
            }
            return ids;
        } catch (Throwable e) {
            Log.w(TAG, "getPhysicalDisplayIds 失败", e);
            return null;
        }
    }

    private void resolveInternalPhysicalDisplayId() {
        if (internalPhysicalDisplayId >= 0) {
            return;
        }
        if (Build.VERSION.SDK_INT >= 34) {
            try {
                Class<?> control = displayControlClass();
                Method idsMethod = control.getMethod("getPhysicalDisplayIds");
                long[] ids = (long[]) idsMethod.invoke(null);
                if (ids != null && ids.length > 0) {
                    internalPhysicalDisplayId = ids[0];
                    return;
                }
            } catch (Throwable e) {
                Log.w(TAG, "DisplayControl 获取 display id 失败", e);
            }
        }
        try {
            physicalDisplayIds(Class.forName("android.view.SurfaceControl"));
        } catch (Throwable e) {
            Log.w(TAG, "解析物理屏幕 id 失败", e);
        }
    }

    private Boolean queryPhoneDisplayPowerOn() {
        resolveInternalPhysicalDisplayId();
        if (internalPhysicalDisplayId >= 0) {
            ShellCommandResult dump = execShell("dumpsys SurfaceFlinger", 6);
            if (dump.isSuccess()) {
                Boolean state = parseSurfaceFlingerPower(dump.output,
                        internalPhysicalDisplayId);
                if (state != null) {
                    return state;
                }
            }
        }
        ShellCommandResult result = execShell("dumpsys power", 4);
        if (!result.isSuccess()) {
            return null;
        }
        String output = result.output;
        Matcher displayPower = Pattern.compile(
                "Display Power: *state=(ON|OFF)").matcher(output);
        if (displayPower.find()) {
            return "ON".equals(displayPower.group(1));
        }
        Matcher wakefulness = Pattern.compile(
                "mWakefulness=(Awake|Asleep|Dozing)").matcher(output);
        if (wakefulness.find()) {
            return "Awake".equals(wakefulness.group(1));
        }
        return null;
    }

    /** Reads the {@code powerMode} line of a physical display from SurfaceFlinger. */
    private Boolean parseSurfaceFlingerPower(String output, long displayId) {
        String header = "Display " + displayId;
        int searchFrom = 0;
        while (searchFrom < output.length()) {
            int headerIndex = output.indexOf(header, searchFrom);
            if (headerIndex < 0) {
                return null;
            }
            int afterHeader = headerIndex + header.length();
            int powerIndex = output.indexOf("powerMode=", afterHeader);
            int nextHeaderIndex = output.indexOf("Display ", afterHeader);
            if (powerIndex >= 0
                    && (nextHeaderIndex < 0 || powerIndex < nextHeaderIndex)) {
                int lineEnd = output.indexOf((char) 10, powerIndex);
                String value = output.substring(powerIndex,
                        lineEnd < 0 ? output.length() : lineEnd).trim();
                return "powerMode=On".equals(value);
            }
            int newline = output.indexOf((char) 10, afterHeader);
            if (newline < 0) {
                return null;
            }
            searchFrom = newline + 1;
        }
        return null;
    }

    /** Runs a command in this Shizuku (shell uid) process without su. */
    @Override
    public boolean runShellCommand(String command, int timeoutSeconds) {
        return execShell(command, timeoutSeconds).isSuccess();
    }

    private ShellCommandResult execShell(String command, int timeoutSeconds) {
        final StringBuilder output = new StringBuilder();
        Process exec = null;
        try {
            exec = new ProcessBuilder("/system/bin/sh", "-c", command)
                    .redirectErrorStream(true)
                    .start();
            final Process readerProcess = exec;
            Thread reader = new Thread(() -> {
                try (BufferedReader bufferedReader = new BufferedReader(
                        new InputStreamReader(readerProcess.getInputStream()))) {
                    String line;
                    while ((line = bufferedReader.readLine()) != null) {
                        synchronized (output) {
                            output.append(line).append((char) 10);
                        }
                    }
                } catch (IOException ignored) {
                }
            }, "OneStepCommandReader");
            reader.start();
            if (!exec.waitFor(Math.max(1, timeoutSeconds), TimeUnit.SECONDS)) {
                exec.destroy();
                return new ShellCommandResult(-1, "timeout");
            }
            reader.join(1000);
            synchronized (output) {
                return new ShellCommandResult(exec.exitValue(), output.toString());
            }
        } catch (Exception e) {
            if (exec != null) {
                exec.destroy();
            }
            Log.w(TAG, "执行命令失败: " + command, e);
            return new ShellCommandResult(-1, e.getClass().getSimpleName());
        }
    }

    private boolean ensureStarted() {
        if (isProcessRunning(process) && inputWriter != null) {
            return true;
        }
        closeLocked();
        try {
            process = new ProcessBuilder("su")
                    .redirectErrorStream(true)
                    .start();
            inputWriter = new BufferedWriter(new OutputStreamWriter(process.getOutputStream()));
            Process readerProcess = process;
            readerThread = new Thread(() -> readOutputLoop(readerProcess), "OneStepRootShell");
            readerThread.start();
            return true;
        } catch (IOException | RuntimeException e) {
            closeLocked();
            return false;
        }
    }

    private void readOutputLoop(Process readerProcess) {
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(readerProcess.getInputStream()))) {
            String line;
            while ((line = reader.readLine()) != null) {
                outputLines.offer(line);
            }
        } catch (IOException ignored) {
        }
    }

    private boolean isProcessRunning(Process target) {
        if (target == null) {
            return false;
        }
        try {
            target.exitValue();
            return false;
        } catch (IllegalThreadStateException running) {
            return true;
        }
    }

    private void drainOutputLines() {
        while (outputLines.poll() != null) {
            // Drop stale output from a previously failed command.
        }
    }


    @Override
    public synchronized boolean hasConfirmedRootAccess() {
        if (rootAccessConfirmed && !isProcessRunning(process)) {
            closeLocked();
        }
        return rootAccessConfirmed;
    }

    @Override
    public synchronized ShellCommandResult run(String command, int timeoutSeconds){
        Log.d(TAG + "SHIZUKU_TEST",
                "D: ShellCommandResult run |" + command + "| " + SystemClock.uptimeMillis());
        if (!ensureStarted()) {
            return new ShellCommandResult(-1, "start su failed");
        }
        drainOutputLines();

        String marker = "__ONESTEP_ROOT_DONE_" + SystemClock.uptimeMillis()
                + "_" + (++commandSequence) + "__";
        try {
            inputWriter.write("(\n");
            inputWriter.write(command);
            inputWriter.write('\n');
            inputWriter.write(")\n");
            inputWriter.write("__onestep_exit=$?\n");
            inputWriter.write("echo " + marker + ":$__onestep_exit\n");
            inputWriter.flush();
        } catch (IOException | RuntimeException e) {
            closeLocked();
            return new ShellCommandResult(-1, e.getClass().getSimpleName());
        }

        long deadline = SystemClock.uptimeMillis() + Math.max(1, timeoutSeconds) * 1000L;
        StringBuilder output = new StringBuilder();
        while (SystemClock.uptimeMillis() < deadline) {
            long waitMs = Math.min(250L,
                    Math.max(1L, deadline - SystemClock.uptimeMillis()));
            String line;
            try {
                line = outputLines.poll(waitMs, TimeUnit.MILLISECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                closeLocked();
                return new ShellCommandResult(-1, "interrupted");
            }

            if (line == null) {
                if (!isProcessRunning(process)) {
                    closeLocked();
                    return new ShellCommandResult(-1, trimOutput(output, "shell exited"));
                }
                continue;
            }

            String markerPrefix = marker + ":";
            if (line.startsWith(markerPrefix)) {
                rootAccessConfirmed = true;
                return new ShellCommandResult(
                        parseExitCode(line.substring(markerPrefix.length())), output.toString());
            }
            if (output.length() > 0) {
                output.append('\n');
            }
            output.append(line);
        }

        closeLocked();
        return new ShellCommandResult(-1, trimOutput(output, "timeout"));
    }

    private int parseExitCode(String value) {
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private String trimOutput(StringBuilder output, String fallback) {
        return output.length() == 0 ? fallback : output.toString();
    }

    private void closeLocked() {
        rootAccessConfirmed = false;
        if (inputWriter != null) {
            try {
                inputWriter.write("exit\n");
                inputWriter.flush();
            } catch (IOException | RuntimeException ignored) {
            }
            try {
                inputWriter.close();
            } catch (IOException ignored) {
            }
            inputWriter = null;
        }
        if (process != null) {
            process.destroy();
            process = null;
        }
        if (readerThread != null) {
            readerThread.interrupt();
            readerThread = null;
        }
        drainOutputLines();
    }

    @Override
    public void destroy() {
        System.exit(0);
    }
}
