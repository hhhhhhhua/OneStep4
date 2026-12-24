package com.sangluo.onestep.feature.audio;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioDeviceCallback;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.RemoteException;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.Log;

import com.sangluo.onestep.IRootInputBridgeService;
import com.sangluo.onestep.data.settings.OneStepSettingsStore;
import com.sangluo.onestep.system.root.PersistentRootShell;
import com.sangluo.onestep.system.root.ShellCommandResult;
import com.sangluo.onestep.utils.ShizukuServiceUtil;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Lists the phone's audio outputs, switches the media strategy through the privileged
 * {@code cmd audio} command and keeps a pinned choice in force.
 *
 * <p>Pinning is enforced on device add/remove and by a light poll of the routed device:
 * while the pinned output is connected it is re-applied whenever the system picks
 * something else. When the pinned output disappears the preference is released so the
 * system default takes over; reconnecting it pins it again.</p>
 */
public final class AudioOutputController {
    private static final String TAG = "OneStep40_AudioOutput";
    private static final long ENFORCE_INTERVAL_MS = 4000L;
    private static final long ADDRESS_REFRESH_INTERVAL_MS = 10_000L;
    private static final int COMMAND_TIMEOUT_SECONDS = 8;
    private static final long COMMAND_RETRY_DELAY_MS = 30_000L;
    private static final int MEDIA_API_LEVEL = 33;

    public interface CommandRunner {
        ShellCommandResult run(String command, int timeoutSeconds);
    }

    public interface Listener {
        void onAudioOutputStateChanged();
    }

    public interface ResultCallback {
        void onResult(boolean success, String message);
    }

    private static AudioOutputController instance;

    public static synchronized AudioOutputController get(Context context) {
        if (instance == null) {
            Context appContext = context == null ? null : context.getApplicationContext();
            if (appContext == null) {
                appContext = context;
            }
            instance = new AudioOutputController(appContext,
                    new PersistentRootShell()::run);
        }
        return instance;
    }

    private final Context context;
    private final AudioManager audioManager;
    private final OneStepSettingsStore settingsStore;
    private final CommandRunner runner;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final List<Listener> listeners = new CopyOnWriteArrayList<>();
    private final AudioAttributes mediaAttributes = new AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .build();
    private final Runnable enforceRunnable = this::enforceTick;

    private boolean started;
    private volatile Boolean commandSupported;
    private volatile String lastAppliedKey;
    private boolean autoReleasedForMissingPin;
    private long nextCommandRetryUptime;
    /** Real hardware addresses keyed by platform port id, from the privileged dump. */
    private volatile Map<Integer, String> resolvedAddresses = Collections.emptyMap();
    private long lastAddressRefreshUptime;

    private final AudioDeviceCallback deviceCallback = new AudioDeviceCallback() {
        @Override
        public void onAudioDevicesAdded(AudioDeviceInfo[] addedDevices) {
            handleDeviceListChanged();
        }

        @Override
        public void onAudioDevicesRemoved(AudioDeviceInfo[] removedDevices) {
            handleDeviceListChanged();
        }
    };

    private AudioOutputController(Context context, CommandRunner runner) {
        this.context = context;
        this.audioManager = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
        this.settingsStore = new OneStepSettingsStore(context);
        this.runner = runner;
    }

    /** Registers the device callback and re-applies the pinned output at process start. */
    public void start() {
        if (started) {
            return;
        }
        started = true;
        if (audioManager != null) {
            try {
                audioManager.registerAudioDeviceCallback(deviceCallback, mainHandler);
            } catch (RuntimeException error) {
                Log.w(TAG, "Unable to register audio device callback", error);
            }
        }
        refreshOutputAddresses();
        refreshPinnedAsync(true);
        if (getPinnedOutput() != null) {
            startEnforcement();
        }
    }

    public void addListener(Listener listener) {
        if (listener != null && !listeners.contains(listener)) {
            listeners.add(listener);
        }
    }

    public void removeListener(Listener listener) {
        listeners.remove(listener);
    }

    /** Connected and selectable outputs, de-duplicated by type/address. */
    public List<AudioOutputDevice> connectedOutputs() {
        List<AudioOutputDevice> result = new ArrayList<>();
        if (audioManager == null) {
            return result;
        }
        AudioDeviceInfo[] infos;
        try {
            infos = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS);
        } catch (RuntimeException error) {
            Log.w(TAG, "Unable to list audio outputs", error);
            return result;
        }
        LinkedHashMap<String, AudioOutputDevice> unique = new LinkedHashMap<>();
        for (AudioDeviceInfo info : infos) {
            if (AudioOutputTypes.isHiddenOutput(info.getType())) {
                continue;
            }
            AudioOutputDevice device = deviceFrom(info);
            if (device != null) {
                unique.putIfAbsent(device.key(), device);
            }
        }
        result.addAll(unique.values());
        return result;
    }

    /** The output the media strategy is routed to right now, or {@code null}. */
    public AudioOutputDevice currentOutput() {
        if (audioManager == null || Build.VERSION.SDK_INT < MEDIA_API_LEVEL) {
            return null;
        }
        try {
            List<AudioDeviceInfo> devices =
                    audioManager.getAudioDevicesForAttributes(mediaAttributes);
            for (AudioDeviceInfo info : devices) {
                if (AudioOutputTypes.isHiddenOutput(info.getType())) {
                    continue;
                }
                AudioOutputDevice device = deviceFrom(info);
                if (device != null) {
                    return device;
                }
            }
        } catch (RuntimeException error) {
            Log.w(TAG, "Unable to read current media output", error);
        }
        return null;
    }

    public AudioOutputDevice getPinnedOutput() {
        int type = settingsStore.loadPinnedAudioOutputType();
        String typeName = settingsStore.loadPinnedAudioOutputTypeName();
        if (type <= 0 || AudioOutputTypes.isHiddenOutput(type)
                || TextUtils.isEmpty(typeName)) {
            return null;
        }
        return new AudioOutputDevice(settingsStore.loadPinnedAudioOutputId(),
                type, typeName, AudioOutputTypes.label(type),
                settingsStore.loadPinnedAudioOutputAddress(),
                settingsStore.loadPinnedAudioOutputName());
    }

    public boolean isCommandSupported() {
        return commandSupported == null || commandSupported;
    }

    /** Switches now without keeping the choice pinned. */
    public void selectOnce(AudioOutputDevice device, ResultCallback callback) {
        if (device == null) {
            postResult(callback, false, "未选择音频设备");
            return;
        }
        settingsStore.clearPinnedAudioOutput();
        stopEnforcement();
        notifyStateChanged();
        executor.execute(() -> {
            AudioOutputDevice effective = withResolvedAddress(device);
            CommandOutcome outcome = applyPreferred(effective, true);
            notifyStateChangedOnMain();
            postResult(callback, outcome.success,
                    outcome.success ? "已切换到 " + effective.name : outcome.message);
        });
    }

    /** Switches and pins the device, moving any previous pin. */
    public void pin(AudioOutputDevice device, ResultCallback callback) {
        if (device == null) {
            postResult(callback, false, "未选择音频设备");
            return;
        }
        settingsStore.savePinnedAudioOutput(device.id, device.type, device.typeName,
                device.address, device.name);
        autoReleasedForMissingPin = false;
        notifyStateChanged();
        startEnforcement();
        executor.execute(() -> {
            AudioOutputDevice effective = withResolvedAddress(device);
            if (!TextUtils.equals(effective.address, device.address)) {
                settingsStore.savePinnedAudioOutput(effective.id, effective.type,
                        effective.typeName, effective.address, effective.name);
            }
            CommandOutcome outcome = applyPreferred(effective, true);
            if (outcome.success) {
                lastAppliedKey = effective.key();
            }
            notifyStateChangedOnMain();
            postResult(callback, outcome.success,
                    outcome.success ? "已固定 " + effective.name : outcome.message);
        });
    }

    /** Releases the pin and lets the system choose the output again. */
    public void unpin(ResultCallback callback) {
        settingsStore.clearPinnedAudioOutput();
        lastAppliedKey = null;
        autoReleasedForMissingPin = false;
        stopEnforcement();
        notifyStateChanged();
        executor.execute(() -> {
            CommandOutcome outcome = releasePreference(true);
            notifyStateChangedOnMain();
            postResult(callback, outcome.success,
                    outcome.success ? "已取消固定，恢复系统默认输出" : outcome.message);
        });
    }

    /** Non-forced re-apply; cheap when the pinned output is already active. */
    public void refreshPinned() {
        refreshPinnedAsync(false);
    }

    // -------------------------------------------------------------- enforcement

    private void handleDeviceListChanged() {
        // Called on the main thread by the callback's handler.
        notifyStateChanged();
        refreshOutputAddresses();
        refreshPinnedAsync(true);
    }

    /** Re-reads unredacted hardware addresses; the picker calls this before showing. */
    public void refreshOutputAddresses() {
        executor.execute(() -> refreshOutputAddressesNow(true));
    }

    private void refreshOutputAddressesNow(boolean force) {
        long now = SystemClock.uptimeMillis();
        if (!force && now < lastAddressRefreshUptime + ADDRESS_REFRESH_INTERVAL_MS) {
            return;
        }
        lastAddressRefreshUptime = now;
        String dump;
        try {
            ShellCommandResult result = runner.run(
                    AudioOutputAddressParser.dumpCommand(), COMMAND_TIMEOUT_SECONDS);
            dump = result == null ? null : result.output;
        } catch (RuntimeException error) {
            Log.w(TAG, "Unable to read the audio policy dump", error);
            return;
        }
        Map<Integer, String> addresses = AudioOutputAddressParser.parse(dump);
        if (addresses.equals(resolvedAddresses)) {
            return;
        }
        resolvedAddresses = addresses;
        notifyStateChangedOnMain();
        // The pin may have been saved without its address; apply it again now that the
        // exact hardware address is known.
        refreshPinnedAsync(true);
    }

    private AudioOutputDevice deviceFrom(AudioDeviceInfo info) {
        if (info == null) {
            return null;
        }
        return AudioOutputDevice.from(info, resolvedAddresses.get(info.getId()));
    }

    /**
     * Attaches the real hardware address to an output whose address was redacted. The
     * routing command then targets this unit instead of the first connected device of
     * the same type.
     */
    private AudioOutputDevice withResolvedAddress(AudioOutputDevice device) {
        if (device == null || !TextUtils.isEmpty(device.address)
                || !device.typeName.startsWith("BLUETOOTH")) {
            return device;
        }
        int portId = device.id > 0 ? device.id : findConnectedPortId(device);
        String address = portId > 0 ? resolvedAddresses.get(portId) : null;
        if (TextUtils.isEmpty(address)) {
            refreshOutputAddressesNow(false);
            address = portId > 0 ? resolvedAddresses.get(portId) : null;
        }
        if (TextUtils.isEmpty(address)) {
            return device;
        }
        return new AudioOutputDevice(portId, device.type, device.typeName,
                device.typeLabel, address, device.name);
    }

    /** Re-locates the live port of a legacy pin that was stored without an id. */
    private int findConnectedPortId(AudioOutputDevice target) {
        if (audioManager == null) {
            return -1;
        }
        try {
            for (AudioDeviceInfo info : audioManager.getDevices(
                    AudioManager.GET_DEVICES_OUTPUTS)) {
                if (info.getType() != target.type) {
                    continue;
                }
                AudioOutputDevice candidate = AudioOutputDevice.from(info, null);
                if (candidate != null && !TextUtils.isEmpty(target.name)
                        && target.name.equalsIgnoreCase(candidate.name)) {
                    return info.getId();
                }
            }
        } catch (RuntimeException error) {
            Log.w(TAG, "Unable to match the pinned output to a live port", error);
        }
        return -1;
    }

    private void refreshPinnedAsync(boolean force) {
        executor.execute(() -> {
            AudioOutputDevice pinned = getPinnedOutput();
            if (pinned == null) {
                lastAppliedKey = null;
                autoReleasedForMissingPin = false;
                return;
            }
            AudioOutputDevice connected = findConnected(pinned);
            if (connected == null) {
                if (!autoReleasedForMissingPin) {
                    releasePreference(false);
                    autoReleasedForMissingPin = true;
                }
                lastAppliedKey = null;
                return;
            }
            autoReleasedForMissingPin = false;
            if (!force && pinned.key().equalsIgnoreCase(lastAppliedKey)) {
                return;
            }
            CommandOutcome outcome = applyPreferred(connected, false);
            if (outcome.success) {
                lastAppliedKey = pinned.key();
            }
        });
    }

    private void startEnforcement() {
        mainHandler.removeCallbacks(enforceRunnable);
        mainHandler.postDelayed(enforceRunnable, ENFORCE_INTERVAL_MS);
    }

    private void stopEnforcement() {
        mainHandler.removeCallbacks(enforceRunnable);
    }

    /**
     * Rejects a system-side switch: when the routed device stops matching the pin it is
     * re-applied. Device additions/removals already trigger an immediate reconcile.
     */
    private void enforceTick() {
        AudioOutputDevice pinned = getPinnedOutput();
        if (pinned == null) {
            return;
        }
        if (Boolean.FALSE.equals(commandSupported)
                || SystemClock.uptimeMillis() < nextCommandRetryUptime) {
            mainHandler.postDelayed(enforceRunnable, ENFORCE_INTERVAL_MS);
            return;
        }
        AudioOutputDevice current = currentOutput();
        // Before API 33 there is no public routed-device query; device add/remove
        // callbacks still keep the pin applied.
        if (current != null && !pinned.matchesKey(current.key())) {
            refreshPinnedAsync(true);
        }
        mainHandler.postDelayed(enforceRunnable, ENFORCE_INTERVAL_MS);
    }

    private AudioOutputDevice findConnected(AudioOutputDevice pinned) {
        for (AudioOutputDevice device : connectedOutputs()) {
            if (sameDevice(pinned, device)) {
                return device;
            }
        }
        return null;
    }

    /**
     * Compares by hardware address when both sides know it, then by live port id (the
     * same device while it stays connected), then by product name.
     */
    private static boolean sameDevice(AudioOutputDevice pinned, AudioOutputDevice connected) {
        if (pinned == null || connected == null || pinned.type != connected.type) {
            return false;
        }
        if (!TextUtils.isEmpty(pinned.address) && !TextUtils.isEmpty(connected.address)) {
            return pinned.address.equalsIgnoreCase(connected.address);
        }
        if (pinned.id > 0 && pinned.id == connected.id) {
            return true;
        }
        return !TextUtils.isEmpty(pinned.name) && pinned.name.equalsIgnoreCase(connected.name);
    }

    // ---------------------------------------------------------------- commands

    private CommandOutcome applyPreferred(AudioOutputDevice device, boolean bypassRetry) {
        if (Boolean.FALSE.equals(commandSupported)) {
            return new CommandOutcome(false, "当前系统不支持声音输出切换");
        }
        AudioOutputDevice effective = withResolvedAddress(device);
        ShellCommandResult result = execute(AudioOutputRoutingClient.preferredCommand(
                effective.typeName, effective.address), bypassRetry);
        boolean success = AudioOutputRoutingClient.preferredApplied(result);
        commandSupported = success ? Boolean.TRUE : commandSupported;
        if (!success && isUnsupportedResult(result)) {
            commandSupported = Boolean.FALSE;
        }
        return new CommandOutcome(success, success ? "" : failureText(result));
    }

    private CommandOutcome releasePreference(boolean bypassRetry) {
        ShellCommandResult result = execute(AudioOutputRoutingClient.autoCommand(),
                bypassRetry);
        boolean success = AudioOutputRoutingClient.preferredCleared(result);
        if (!success && isUnsupportedResult(result)) {
            commandSupported = Boolean.FALSE;
        }
        return new CommandOutcome(success, success ? "" : failureText(result));
    }

    private ShellCommandResult execute(String command, boolean bypassRetry) {
        if (!bypassRetry && SystemClock.uptimeMillis() < nextCommandRetryUptime) {
            return null;
        }
        try {
            ShellCommandResult result = runner.run(command, COMMAND_TIMEOUT_SECONDS);
            updateCommandRetry(result);
            return result;
        } catch (RuntimeException first) {
            // The Shizuku user service may still be binding right after process start.
            ShizukuServiceUtil.waitServiceInitOver();
            try {
                ShellCommandResult result = runner.run(command, COMMAND_TIMEOUT_SECONDS);
                updateCommandRetry(result);
                return result;
            } catch (RuntimeException second) {
                Log.w(TAG, "Audio route command failed", second);
                deferCommandRetry();
                return null;
            }
        }
    }

    private void updateCommandRetry(ShellCommandResult result) {
        if (isTransportFailure(result)) {
            nextCommandRetryUptime = SystemClock.uptimeMillis() + COMMAND_RETRY_DELAY_MS;
        } else {
            nextCommandRetryUptime = 0L;
        }
    }

    /**
     * A non-zero exit from {@code cmd audio} usually means the requested device is not
     * usable right now, which the user can retry immediately. Only shell-level failures
     * (root/Shizuku unavailable, timeouts) get the retry cooldown.
     */
    private boolean isTransportFailure(ShellCommandResult result) {
        if (result == null) {
            return true;
        }
        if (result.isSuccess()) {
            return false;
        }
        String output = result.output == null ? "" : result.output.toLowerCase();
        return output.isEmpty() || output.contains("start su failed")
                || output.contains("shell exited") || output.contains("timeout")
                || output.contains("interrupted") || output.contains("permission denied");
    }

    private void deferCommandRetry() {
        nextCommandRetryUptime = SystemClock.uptimeMillis() + COMMAND_RETRY_DELAY_MS;
    }

    private boolean isUnsupportedResult(ShellCommandResult result) {
        if (result == null) {
            return false;
        }
        String output = result.output == null ? "" : result.output.toLowerCase();
        // Device-specific errors (for example an invalid address) must not disable the
        // whole feature; only a missing/unsupported cmd audio service does.
        return output.contains("can't find service") || output.contains("unknown command")
                || output.contains("is not a shell command")
                || output.contains("inaccessible");
    }

    private String failureText(ShellCommandResult result) {
        if (Boolean.FALSE.equals(commandSupported)) {
            return "当前系统不支持声音输出切换";
        }
        String detail = AudioOutputRoutingClient.failureMessage(result);
        return "切换失败：" + detail;
    }

    // ----------------------------------------------------------------- helpers

    private void notifyStateChanged() {
        for (Listener listener : listeners) {
            try {
                listener.onAudioOutputStateChanged();
            } catch (RuntimeException error) {
                Log.w(TAG, "Audio output listener failed", error);
            }
        }
    }

    // ------------------------------------------------------- per-app volumes

    public static final class ActiveMediaApp {
        public final int uid;
        public final int pid;

        ActiveMediaApp(int uid, int pid) {
            this.uid = uid;
            this.pid = pid;
        }
    }

    public interface ActiveMediaAppsCallback {
        void onResult(List<ActiveMediaApp> apps);
    }

    private static final Pattern PLAYER_UID_PID_PATTERN =
            Pattern.compile("u/pid:(\\d+)/(\\d+)");

    /**
     * Lists apps currently playing media/game audio. The public AudioManager API
     * redacts uid/pid for non-system callers, so ask the privileged shell instead.
     */
    public void queryActiveMediaApps(ActiveMediaAppsCallback callback) {
        if (callback == null) {
            return;
        }
        executor.execute(() -> {
            List<ActiveMediaApp> apps = new ArrayList<>();
            try {
                ShellCommandResult result = runner.run(
                        "dumpsys audio | grep 'state:started'", 4);
                if (result != null && result.output != null) {
                    java.util.Set<Integer> seenUids = new java.util.HashSet<>();
                    for (String line : result.output.split("\n")) {
                        if (!line.contains("AudioPlaybackConfiguration")
                                || !(line.contains("usage=USAGE_MEDIA")
                                || line.contains("usage=USAGE_GAME"))) {
                            continue;
                        }
                        Matcher matcher = PLAYER_UID_PID_PATTERN.matcher(line);
                        if (!matcher.find()) {
                            continue;
                        }
                        try {
                            int uid = Integer.parseInt(matcher.group(1));
                            int pid = Integer.parseInt(matcher.group(2));
                            if (uid > 0 && seenUids.add(uid)) {
                                apps.add(new ActiveMediaApp(uid, pid));
                            }
                        } catch (NumberFormatException ignored) {
                        }
                    }
                }
            } catch (RuntimeException error) {
                Log.w(TAG, "Unable to query active media players", error);
            }
            final List<ActiveMediaApp> snapshot = apps;
            mainHandler.post(() -> callback.onResult(snapshot));
        });
    }

    /** ColorOS app-volume switch (Settings.System) must be on for per-app gains. */
    public void ensureAppVolumeFeatureEnabledAsync() {
        try {
            int enabled = Settings.System.getInt(context.getContentResolver(),
                    "multi_app_volume_switch", 0);
            if (enabled == 1) {
                return;
            }
        } catch (RuntimeException ignored) {
        }
        executor.execute(() -> {
            try {
                runner.run("settings put system multi_app_volume_switch 1",
                        COMMAND_TIMEOUT_SECONDS);
            } catch (RuntimeException error) {
                Log.w(TAG, "Unable to enable per-app volume switch", error);
            }
        });
    }

    /** Stored gain (0..1) for one app, defaulting to full volume. */
    public float loadAppVolumeGain(String packageName) {
        if (TextUtils.isEmpty(packageName)) {
            return 1f;
        }
        try {
            float gain = Settings.Global.getFloat(context.getContentResolver(),
                    appVolumeKey(packageName), 1f);
            return clampGain(gain);
        } catch (RuntimeException error) {
            return 1f;
        }
    }

    /** Applies a per-app gain immediately through the ColorOS audio parameter. */
    public void applyAppVolumeGain(String packageName, int uid, float gain) {
        if (audioManager == null || uid <= 0 || TextUtils.isEmpty(packageName)) {
            return;
        }
        float clamped = clampGain(gain);
        final String parameter = String.format(Locale.US,
                "OPLUS_AUDIO_SET_TRACKVOLUME:%.4f:%d", clamped, uid);
        // ColorOS rejects this parameter from ordinary app UIDs; route it through the
        // root input bridge (uid 0) instead, falling back to the local manager.
        executor.execute(() -> {
            try {
                IRootInputBridgeService service =
                        ShizukuServiceUtil.getRootInputBridgeService();
                if (service != null) {
                    String response = service.handleCommand("",
                            "audioParam " + parameter);
                    if (response != null && response.startsWith("audioParam true")) {
                        return;
                    }
                } else {
                    Log.w(TAG, "Root input bridge unavailable for app volume");
                }
            } catch (RemoteException | RuntimeException error) {
                Log.w(TAG, "Root app volume apply failed for " + packageName, error);
            }
            try {
                audioManager.setParameters(parameter);
            } catch (Throwable error) {
                Log.w(TAG, "Unable to apply app volume for " + packageName, error);
            }
        });
    }

    /** Persists the app gain so the system panel and our page agree. */
    public void persistAppVolumeGain(String packageName, float gain) {
        if (TextUtils.isEmpty(packageName)) {
            return;
        }
        final float clamped = clampGain(gain);
        final String key = appVolumeKey(packageName);
        try {
            if (Settings.Global.putFloat(context.getContentResolver(), key, clamped)) {
                return;
            }
        } catch (RuntimeException ignored) {
            // WRITE_SECURE_SETTINGS is not held by the app; write it as root below.
        }
        final String value = String.format(Locale.US, "%.4f", clamped);
        executor.execute(() -> {
            try {
                runner.run("settings put global " + shellQuote(key) + " " + value,
                        COMMAND_TIMEOUT_SECONDS);
            } catch (RuntimeException error) {
                Log.w(TAG, "Unable to persist app volume for " + packageName, error);
            }
        });
    }

    private static String appVolumeKey(String packageName) {
        return packageName + "_volume";
    }

    private static float clampGain(float gain) {
        if (Float.isNaN(gain) || Float.isInfinite(gain)) {
            return 1f;
        }
        return Math.max(0f, Math.min(1f, gain));
    }

    private static String shellQuote(String value) {
        return "'" + value.replace("'", "'\''") + "'";
    }

    private void notifyStateChangedOnMain() {
        mainHandler.post(this::notifyStateChanged);
    }

    private void postResult(ResultCallback callback, boolean success, String message) {
        if (callback == null) {
            return;
        }
        mainHandler.post(() -> callback.onResult(success, message));
    }

    private static final class CommandOutcome {
        final boolean success;
        final String message;

        CommandOutcome(boolean success, String message) {
            this.success = success;
            this.message = message;
        }
    }
}
