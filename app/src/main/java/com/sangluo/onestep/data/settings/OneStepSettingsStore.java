package com.sangluo.onestep.data.settings;

import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.text.TextUtils;

import com.sangluo.onestep.feature.screenshot.ScreenshotTextColorHistory;
import com.sangluo.onestep.ui.virtualwindow.VirtualWindowState;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Owns preference keys, legacy migrations, validation, and persistence. */
public final class OneStepSettingsStore {
    private static final String PREFS_NAME = "onestep_settings";
    private static final String DIRECT_BOOT_PREFS_NAME = "onestep_direct_boot";
    private static final String PREF_BACKGROUND_URI = "background_uri";
    private static final String PREF_GRID_ROWS = "grid_rows";
    private static final String PREF_GRID_COLUMNS = "grid_columns";
    private static final String PREF_TOP_APP_ICON_SCALE = "top_app_icon_scale";
    private static final String PREF_TOP_APP_ICON_SIZE_LEGACY = "top_app_icon_size";
    private static final String PREF_TOP_APP_STRIP_SPACING_SCALE =
            "top_app_strip_spacing_scale";
    private static final String PREF_TOP_APP_STRIP_VERTICAL_PADDING_SCALE =
            "top_app_strip_vertical_padding_scale";
    private static final String PREF_TOP_APP_LIST_CONFIG = "top_app_list_config";
    private static final String PREF_TOP_APP_LIST_VISIBLE = "top_app_list_visible";
    private static final String PREF_TOP_COMPONENTS_VISIBLE = "top_components_visible";
    private static final String PREF_STATUS_BAR_SPACING_ENABLED =
            "status_bar_spacing_enabled";
    private static final String PREF_MEDIA_PLAYER_VISIBLE_LEGACY = "media_player_visible";
    private static final String PREF_SENSOR_UID_OVERRIDES = "sensor_uid_overrides";
    private static final String PREF_ONE_STEP_TRIGGER_AREA_SCALE =
            "one_step_trigger_area_scale";
    private static final String PREF_CORNER_TRIGGER_SIZE_DP = "corner_trigger_size_dp";
    private static final String PREF_CORNER_TRIGGER_SENSITIVITY =
            "corner_trigger_sensitivity";
    private static final String PREF_MEDIA_PLAYER_DEFAULT_APPLIED_LEGACY =
            "media_player_default_applied";
    private static final String PREF_VERTICAL_WINDOW_LAYOUT = "vertical_window_layout";
    private static final String PREF_FLOATING_WINDOW_COUNT = "floating_window_count";
    private static final String PREF_WINDOW_LAUNCH_ENABLED = "window_launch_enabled";
    private static final String PREF_TOP_NAV_VERTICAL_MARGIN_SCALE =
            "top_nav_vertical_margin_scale";
    private static final String PREF_TOP_NAV_SHOW_SECONDS = "top_nav_show_seconds";
    private static final String PREF_TOP_NAV_HEIGHT_SCALE = "top_nav_height_scale";
    private static final String PREF_TOP_NAV_HEIGHT_LEGACY = "top_nav_height";
    private static final String PREF_LOG_RECORDING_ENABLED = "log_recording_enabled";
    private static final String PREF_HDMI_DENSITY = "hdmi_density";
    private static final String PREF_BUILT_IN_DESKTOP_COMPONENT =
            "built_in_desktop_component";
    private static final String BUILT_IN_DESKTOP_ONE_STEP = "onestep";
    private static final String PREF_FLOATING_BALL_ENABLED = "floating_ball_enabled";
    private static final String PREF_FLOATING_BALL_DOCKING_ENABLED =
            "floating_ball_docking_enabled";
    private static final String PREF_FLOATING_BALL_OPACITY = "floating_ball_opacity";
    private static final String PREF_FLOATING_BALL_APPS = "floating_ball_apps";
    private static final String PREF_FLOATING_BALL_POSITION = "floating_ball_position";
    private static final String PREF_MOUSE_TO_TOUCH_WHITELIST =
            "mouse_to_touch_whitelist";
    private static final String PREF_AUDIO_OUTPUT_PIN_TYPE = "audio_output_pin_type";
    private static final String PREF_AUDIO_OUTPUT_PIN_ID = "audio_output_pin_id";
    private static final String PREF_AUDIO_OUTPUT_PIN_TYPE_NAME = "audio_output_pin_type_name";
    private static final String PREF_AUDIO_OUTPUT_PIN_ADDRESS = "audio_output_pin_address";
    private static final String PREF_AUDIO_OUTPUT_PIN_NAME = "audio_output_pin_name";
    private static final String PREF_SCREENSHOT_TEXT_COLORS = "screenshot_text_colors";

    private final SharedPreferences preferences;
    private final SharedPreferences directBootPreferences;
    private Set<String> mouseToTouchWhitelistCacheSource;
    private Set<String> mouseToTouchWhitelistCache = Collections.emptySet();

    public OneStepSettingsStore(Context context) {
        preferences = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        directBootPreferences = context.createDeviceProtectedStorageContext()
                .getSharedPreferences(DIRECT_BOOT_PREFS_NAME, Context.MODE_PRIVATE);
    }

    public OneStepSettings load() {
        int rows = OneStepSettings.sanitizeGridRows(preferences.getInt(
                PREF_GRID_ROWS, OneStepSettings.DESKTOP_PAGE_ROWS));
        int columns = OneStepSettings.sanitizeGridColumns(preferences.getInt(
                PREF_GRID_COLUMNS, OneStepSettings.DESKTOP_PAGE_COLUMNS));
        if (!OneStepSettings.isSupportedGridLayout(rows, columns)) {
            rows = OneStepSettings.DESKTOP_PAGE_ROWS;
            columns = OneStepSettings.DESKTOP_PAGE_COLUMNS;
        }

        boolean topComponentsVisible = loadTopComponentsVisible();
        boolean verticalWindowLayout = preferences.getBoolean(
                PREF_VERTICAL_WINDOW_LAYOUT, false);

        return new OneStepSettings(
                rows,
                columns,
                OneStepSettings.sanitizeTopAppIconScale(loadTopAppIconScale()),
                OneStepSettings.sanitizeTopAppStripSpacingScale(preferences.getInt(
                        PREF_TOP_APP_STRIP_SPACING_SCALE,
                        OneStepSettings.TOP_APP_STRIP_SPACING_SCALE_DEFAULT)),
                OneStepSettings.sanitizeTopAppStripVerticalPaddingScale(preferences.getInt(
                        PREF_TOP_APP_STRIP_VERTICAL_PADDING_SCALE,
                        OneStepSettings.TOP_APP_STRIP_VERTICAL_PADDING_SCALE_DEFAULT)),
                topComponentsVisible,
                preferences.getBoolean(PREF_STATUS_BAR_SPACING_ENABLED, false),
                verticalWindowLayout,
                OneStepSettings.sanitizeFloatingWindowCount(preferences.getInt(
                        PREF_FLOATING_WINDOW_COUNT,
                        OneStepSettings.DEFAULT_FLOATING_WINDOWS)),
                OneStepSettings.sanitizeTopNavVerticalMarginScale(
                        loadTopNavVerticalMarginScale()),
                OneStepSettings.sanitizeOneStepTriggerAreaScale(
                        loadOneStepTriggerAreaScale()),
                OneStepSettings.sanitizeCornerTriggerSensitivity(preferences.getInt(
                        PREF_CORNER_TRIGGER_SENSITIVITY,
                        OneStepSettings.CORNER_TRIGGER_SENSITIVITY_DEFAULT)),
                preferences.getBoolean(PREF_LOG_RECORDING_ENABLED, false),
                OneStepSettings.sanitizeHdmiDensity(preferences.getInt(
                        PREF_HDMI_DENSITY, OneStepSettings.HDMI_DENSITY_DEFAULT)));
    }

    public int loadHdmiDensity() {
        return OneStepSettings.sanitizeHdmiDensity(preferences.getInt(
                PREF_HDMI_DENSITY, OneStepSettings.HDMI_DENSITY_DEFAULT));
    }

    public void saveHdmiDensity(int density) {
        preferences.edit().putInt(
                PREF_HDMI_DENSITY, OneStepSettings.sanitizeHdmiDensity(density)).apply();
    }

    public Uri getBackgroundUri() {
        String value = preferences.getString(PREF_BACKGROUND_URI, "");
        return TextUtils.isEmpty(value) ? null : Uri.parse(value);
    }

    public void saveBackgroundUri(Uri uri) {
        preferences.edit().putString(PREF_BACKGROUND_URI, uri.toString()).apply();
    }

    public void saveGridLayout(int rows, int columns) {
        preferences.edit()
                .putInt(PREF_GRID_ROWS, rows)
                .putInt(PREF_GRID_COLUMNS, columns)
                .apply();
    }

    public void saveOneStepTriggerAreaScale(int scalePct) {
        preferences.edit()
                .putInt(PREF_ONE_STEP_TRIGGER_AREA_SCALE, scalePct)
                .remove(PREF_CORNER_TRIGGER_SIZE_DP)
                .apply();
    }

    public void saveCornerTriggerSensitivity(int sensitivityPct) {
        preferences.edit().putInt(PREF_CORNER_TRIGGER_SENSITIVITY, sensitivityPct).apply();
    }

    public void saveTopAppIconScale(int scalePct) {
        preferences.edit().putInt(PREF_TOP_APP_ICON_SCALE, scalePct)
                .remove(PREF_TOP_APP_ICON_SIZE_LEGACY)
                .apply();
    }

    public void saveTopAppStripSpacingScale(int scalePct) {
        preferences.edit().putInt(PREF_TOP_APP_STRIP_SPACING_SCALE, scalePct).apply();
    }

    public void saveTopAppStripVerticalPaddingScale(int scalePct) {
        preferences.edit().putInt(PREF_TOP_APP_STRIP_VERTICAL_PADDING_SCALE, scalePct).apply();
    }

    public TopAppListConfig loadTopAppListConfig() {
        String encoded = preferences.getString(PREF_TOP_APP_LIST_CONFIG, null);
        if (TextUtils.isEmpty(encoded)) {
            return TopAppListConfig.unconfigured();
        }
        try {
            JSONObject root = new JSONObject(encoded);
            return new TopAppListConfig(
                    true,
                    readStringArray(root.optJSONArray("order")),
                    new LinkedHashSet<>(readStringArray(root.optJSONArray("selected"))));
        } catch (JSONException | RuntimeException e) {
            return TopAppListConfig.unconfigured();
        }
    }

    public void saveTopAppListConfig(List<String> orderedKeys, Set<String> selectedKeys) {
        JSONArray order = new JSONArray();
        if (orderedKeys != null) {
            for (String key : orderedKeys) {
                if (!TextUtils.isEmpty(key)) {
                    order.put(key);
                }
            }
        }
        JSONArray selected = new JSONArray();
        if (selectedKeys != null) {
            for (String key : selectedKeys) {
                if (!TextUtils.isEmpty(key)) {
                    selected.put(key);
                }
            }
        }
        try {
            JSONObject root = new JSONObject()
                    .put("version", 1)
                    .put("order", order)
                    .put("selected", selected);
            preferences.edit().putString(PREF_TOP_APP_LIST_CONFIG, root.toString()).apply();
        } catch (JSONException e) {
            throw new IllegalStateException("Unable to encode top app list", e);
        }
    }

    public boolean isTopAppListVisible() {
        return preferences.getBoolean(PREF_TOP_APP_LIST_VISIBLE, true);
    }

    public void saveTopAppListVisible(boolean visible) {
        preferences.edit().putBoolean(PREF_TOP_APP_LIST_VISIBLE, visible).apply();
    }

    public void saveTopComponentsVisible(boolean visible) {
        preferences.edit().putBoolean(PREF_TOP_COMPONENTS_VISIBLE, visible).apply();
    }

    public void saveStatusBarSpacingEnabled(boolean enabled) {
        preferences.edit().putBoolean(PREF_STATUS_BAR_SPACING_ENABLED, enabled).apply();
    }

    public void saveVerticalWindowLayout(boolean vertical) {
        preferences.edit().putBoolean(PREF_VERTICAL_WINDOW_LAYOUT, vertical).apply();
    }

    public void saveFloatingWindowCount(int count) {
        preferences.edit().putInt(PREF_FLOATING_WINDOW_COUNT,
                OneStepSettings.sanitizeFloatingWindowCount(count)).apply();
    }

    public boolean isTopNavShowSeconds() {
        return preferences.getBoolean(PREF_TOP_NAV_SHOW_SECONDS, false);
    }

    public void saveTopNavShowSeconds(boolean showSeconds) {
        preferences.edit().putBoolean(PREF_TOP_NAV_SHOW_SECONDS, showSeconds).apply();
    }

    public void saveTopNavVerticalMarginScale(int scalePct) {
        preferences.edit().putInt(PREF_TOP_NAV_VERTICAL_MARGIN_SCALE, scalePct)
                .remove(PREF_TOP_NAV_HEIGHT_SCALE)
                .remove(PREF_TOP_NAV_HEIGHT_LEGACY)
                .apply();
    }

    public void saveLogRecordingEnabled(boolean enabled) {
        preferences.edit().putBoolean(PREF_LOG_RECORDING_ENABLED, enabled).apply();
    }

    public boolean isFloatingBallEnabled() {
        return preferences.getBoolean(PREF_FLOATING_BALL_ENABLED, true);
    }

    public void saveFloatingBallEnabled(boolean enabled) {
        preferences.edit().putBoolean(PREF_FLOATING_BALL_ENABLED, enabled).apply();
    }

    /** When on, every app launch opens as a floating window instead of a slot. */
    public boolean isWindowLaunchEnabled() {
        return preferences.getBoolean(PREF_WINDOW_LAUNCH_ENABLED, false);
    }

    public void saveWindowLaunchEnabled(boolean enabled) {
        preferences.edit().putBoolean(PREF_WINDOW_LAUNCH_ENABLED, enabled).apply();
    }

    public boolean isFloatingBallDockingEnabled() {
        return preferences.getBoolean(PREF_FLOATING_BALL_DOCKING_ENABLED, true);
    }

    public void saveFloatingBallDockingEnabled(boolean enabled) {
        preferences.edit().putBoolean(PREF_FLOATING_BALL_DOCKING_ENABLED, enabled).apply();
    }

    public int getFloatingBallOpacity() {
        return Math.max(20, Math.min(100, preferences.getInt(PREF_FLOATING_BALL_OPACITY, 100)));
    }

    public void saveFloatingBallOpacity(int opacityPct) {
        preferences.edit().putInt(PREF_FLOATING_BALL_OPACITY,
                Math.max(20, Math.min(100, opacityPct))).apply();
    }

    /**
     * Raw instance keys of the floating ball's second layer. Uninstalled apps are
     * filtered later by {@link FloatingBallAppListPolicy} against the live launcher list.
     */
    public List<String> loadFloatingBallAppKeys() {
        String encoded = preferences.getString(PREF_FLOATING_BALL_APPS, null);
        if (TextUtils.isEmpty(encoded)) {
            return Collections.emptyList();
        }
        try {
            JSONObject root = new JSONObject(encoded);
            return readStringArray(root.optJSONArray("apps"));
        } catch (JSONException | RuntimeException e) {
            return Collections.emptyList();
        }
    }

    public void saveFloatingBallAppKeys(List<String> keys) {
        JSONArray apps = new JSONArray();
        if (keys != null) {
            for (String key : keys) {
                if (!TextUtils.isEmpty(key)) {
                    apps.put(key);
                }
            }
        }
        try {
            JSONObject root = new JSONObject().put("version", 1).put("apps", apps);
            preferences.edit().putString(PREF_FLOATING_BALL_APPS, root.toString()).apply();
        } catch (JSONException e) {
            throw new IllegalStateException("Unable to encode floating ball apps", e);
        }
    }

    /** Saved ball position as screen ratios, or {@code null} when never dragged. */
    public float[] loadFloatingBallPosition() {
        String encoded = preferences.getString(PREF_FLOATING_BALL_POSITION, "");
        if (TextUtils.isEmpty(encoded)) {
            return null;
        }
        String[] parts = encoded.split(",");
        if (parts.length != 2) {
            return null;
        }
        try {
            float x = Float.parseFloat(parts[0].trim());
            float y = Float.parseFloat(parts[1].trim());
            if (Float.isNaN(x) || Float.isNaN(y) || Float.isInfinite(x) || Float.isInfinite(y)) {
                return null;
            }
            return new float[]{clampRatio(x), clampRatio(y)};
        } catch (NumberFormatException e) {
            return null;
        }
    }

    public void saveFloatingBallPosition(float xRatio, float yRatio) {
        preferences.edit()
                .putString(PREF_FLOATING_BALL_POSITION,
                        clampRatio(xRatio) + "," + clampRatio(yRatio))
                .apply();
    }

    /** Saved floating-window state for one app on one display, or null when never adjusted. */
    public VirtualWindowState loadVirtualWindowState(String displayKey, String packageKey) {
        String encoded = preferences.getString(virtualWindowKey(displayKey, packageKey), null);
        if (TextUtils.isEmpty(encoded)) {
            return null;
        }
        try {
            JSONObject root = new JSONObject(encoded);
            VirtualWindowState state = new VirtualWindowState();
            state.xRatio = clampRatio((float) root.optDouble("x", 0.1));
            state.yRatio = clampRatio((float) root.optDouble("y", 0.1));
            state.widthRatio = clampSizeRatio((float) root.optDouble("w", 0.5));
            state.heightRatio = clampSizeRatio((float) root.optDouble("h", 0.5));
            state.aspectIndex = clampAspectIndex(root.optInt("aspect", 0));
            state.landscape = root.optBoolean("landscape", true);
            state.maximized = root.optBoolean("maximized", false);
            state.minimized = root.optBoolean("minimized", false);
            state.densityDpi = root.optInt("dpi", 0);
            state.dockedEdge = root.optInt("edge", VirtualWindowState.EDGE_RIGHT)
                    == VirtualWindowState.EDGE_LEFT
                    ? VirtualWindowState.EDGE_LEFT : VirtualWindowState.EDGE_RIGHT;
            state.dockedYRatio = clampRatio((float) root.optDouble("dockY", 0.5));
            state.dockedXRatio = (float) root.optDouble("dockX", -1);
            state.restoreXRatio = clampRatio((float) root.optDouble("restoreX", 0.1));
            state.restoreYRatio = clampRatio((float) root.optDouble("restoreY", 0.1));
            state.restoreWidthRatio = clampSizeRatio((float) root.optDouble("restoreW", 0.5));
            state.restoreHeightRatio = clampSizeRatio((float) root.optDouble("restoreH", 0.5));
            state.restoreMaximized = root.optBoolean("restoreMaximized", false);
            return state;
        } catch (JSONException | RuntimeException e) {
            return null;
        }
    }

    public void saveVirtualWindowState(String displayKey, String packageKey,
                                       VirtualWindowState state) {
        if (state == null) {
            return;
        }
        try {
            JSONObject root = new JSONObject()
                    .put("version", 1)
                    .put("x", clampRatio(state.xRatio))
                    .put("y", clampRatio(state.yRatio))
                    .put("w", clampSizeRatio(state.widthRatio))
                    .put("h", clampSizeRatio(state.heightRatio))
                    .put("aspect", clampAspectIndex(state.aspectIndex))
                    .put("landscape", state.landscape)
                    .put("maximized", state.maximized)
                    .put("minimized", state.minimized)
                    .put("dpi", state.densityDpi)
                    .put("edge", state.dockedEdge)
                    .put("dockY", clampRatio(state.dockedYRatio))
                    .put("dockX", state.dockedXRatio)
                    .put("restoreX", clampRatio(state.restoreXRatio))
                    .put("restoreY", clampRatio(state.restoreYRatio))
                    .put("restoreW", clampSizeRatio(state.restoreWidthRatio))
                    .put("restoreH", clampSizeRatio(state.restoreHeightRatio))
                    .put("restoreMaximized", state.restoreMaximized);
            preferences.edit()
                    .putString(virtualWindowKey(displayKey, packageKey), root.toString())
                    .apply();
        } catch (JSONException e) {
            throw new IllegalStateException("Unable to encode virtual window state", e);
        }
    }

    private String virtualWindowKey(String displayKey, String packageKey) {
        String display = TextUtils.isEmpty(displayKey) ? "unknown" : displayKey;
        String key = TextUtils.isEmpty(packageKey) ? "default" : packageKey;
        return "virtual_window_" + display + "_" + key;
    }

    private static int clampAspectIndex(int index) {
        return index < VirtualWindowState.ASPECT_FREE || index > VirtualWindowState.ASPECT_16_10
                ? VirtualWindowState.ASPECT_FREE : index;
    }

    private static float clampSizeRatio(float value) {
        if (Float.isNaN(value) || Float.isInfinite(value)) {
            return 0.5f;
        }
        return Math.max(0.1f, Math.min(1f, value));
    }

    public int loadPinnedAudioOutputType() {
        return preferences.getInt(PREF_AUDIO_OUTPUT_PIN_TYPE, -1);
    }

    public int loadPinnedAudioOutputId() {
        return preferences.getInt(PREF_AUDIO_OUTPUT_PIN_ID, -1);
    }

    public String loadPinnedAudioOutputTypeName() {
        return preferences.getString(PREF_AUDIO_OUTPUT_PIN_TYPE_NAME, "");
    }

    public String loadPinnedAudioOutputAddress() {
        return preferences.getString(PREF_AUDIO_OUTPUT_PIN_ADDRESS, "");
    }

    public String loadPinnedAudioOutputName() {
        return preferences.getString(PREF_AUDIO_OUTPUT_PIN_NAME, "");
    }

    public void savePinnedAudioOutput(int id, int type, String typeName, String address,
                                      String name) {
        preferences.edit()
                .putInt(PREF_AUDIO_OUTPUT_PIN_ID, id)
                .putInt(PREF_AUDIO_OUTPUT_PIN_TYPE, type)
                .putString(PREF_AUDIO_OUTPUT_PIN_TYPE_NAME, typeName == null ? "" : typeName)
                .putString(PREF_AUDIO_OUTPUT_PIN_ADDRESS, address == null ? "" : address)
                .putString(PREF_AUDIO_OUTPUT_PIN_NAME, name == null ? "" : name)
                .apply();
    }

    public void clearPinnedAudioOutput() {
        preferences.edit()
                .remove(PREF_AUDIO_OUTPUT_PIN_TYPE)
                .remove(PREF_AUDIO_OUTPUT_PIN_ID)
                .remove(PREF_AUDIO_OUTPUT_PIN_TYPE_NAME)
                .remove(PREF_AUDIO_OUTPUT_PIN_ADDRESS)
                .remove(PREF_AUDIO_OUTPUT_PIN_NAME)
                .apply();
    }

    public List<Integer> loadScreenshotTextColors() {
        return ScreenshotTextColorHistory.decode(
                preferences.getString(PREF_SCREENSHOT_TEXT_COLORS, ""),
                ScreenshotTextColorHistory.MAX_RECENT_COLORS);
    }

    public void saveScreenshotTextColors(List<Integer> colors) {
        preferences.edit()
                .putString(PREF_SCREENSHOT_TEXT_COLORS,
                        ScreenshotTextColorHistory.encode(colors))
                .apply();
    }

    private static float clampRatio(float value) {
        if (Float.isNaN(value)) {
            return 0.5f;
        }
        return Math.max(0f, Math.min(1f, value));
    }

    public ComponentName getBuiltInDesktopComponent() {
        String value = preferences.getString(PREF_BUILT_IN_DESKTOP_COMPONENT, "");
        mirrorDirectBootDesktopSelection(value);
        return TextUtils.isEmpty(value) || BUILT_IN_DESKTOP_ONE_STEP.equals(value)
                ? null : ComponentName.unflattenFromString(value);
    }

    public boolean isOneStepDesktopSelected() {
        String value = preferences.getString(PREF_BUILT_IN_DESKTOP_COMPONENT, "");
        mirrorDirectBootDesktopSelection(value);
        return TextUtils.isEmpty(value) || BUILT_IN_DESKTOP_ONE_STEP.equals(value);
    }

    public void saveOneStepDesktop() {
        preferences.edit()
                .putString(PREF_BUILT_IN_DESKTOP_COMPONENT, BUILT_IN_DESKTOP_ONE_STEP)
                .apply();
        mirrorDirectBootDesktopSelection(BUILT_IN_DESKTOP_ONE_STEP);
    }

    public void saveBuiltInDesktopComponent(ComponentName componentName) {
        SharedPreferences.Editor editor = preferences.edit();
        if (componentName == null) {
            editor.remove(PREF_BUILT_IN_DESKTOP_COMPONENT);
        } else {
            editor.putString(PREF_BUILT_IN_DESKTOP_COMPONENT,
                    componentName.flattenToString());
        }
        editor.apply();
        mirrorDirectBootDesktopSelection(componentName == null
                ? "" : componentName.flattenToString());
    }

    public static ComponentName getDirectBootBuiltInDesktopComponent(Context context) {
        SharedPreferences directBootPreferences = context.createDeviceProtectedStorageContext()
                .getSharedPreferences(DIRECT_BOOT_PREFS_NAME, Context.MODE_PRIVATE);
        String value = directBootPreferences.getString(
                PREF_BUILT_IN_DESKTOP_COMPONENT, "");
        return TextUtils.isEmpty(value) || BUILT_IN_DESKTOP_ONE_STEP.equals(value)
                ? null : ComponentName.unflattenFromString(value);
    }

    private void mirrorDirectBootDesktopSelection(String value) {
        directBootPreferences.edit()
                .putString(PREF_BUILT_IN_DESKTOP_COMPONENT,
                        TextUtils.isEmpty(value) ? BUILT_IN_DESKTOP_ONE_STEP : value)
                .commit();
    }

    /**
     * Packages whose primary mouse click is converted to a touchscreen sequence.
     * The returned set is read-only and cached until the stored value changes.
     */
    public synchronized Set<String> loadMouseToTouchWhitelistPackages() {
        Set<String> stored = preferences.getStringSet(
                PREF_MOUSE_TO_TOUCH_WHITELIST, null);
        if (stored == mouseToTouchWhitelistCacheSource) {
            return mouseToTouchWhitelistCache;
        }
        mouseToTouchWhitelistCacheSource = stored;
        if (stored == null || stored.isEmpty()) {
            mouseToTouchWhitelistCache = Collections.emptySet();
        } else {
            Set<String> copy = new LinkedHashSet<>();
            for (String packageName : stored) {
                if (!TextUtils.isEmpty(packageName)) {
                    copy.add(packageName);
                }
            }
            mouseToTouchWhitelistCache = Collections.unmodifiableSet(copy);
        }
        return mouseToTouchWhitelistCache;
    }

    public synchronized void saveMouseToTouchWhitelistPackages(Set<String> packages) {
        Set<String> clean = new LinkedHashSet<>();
        if (packages != null) {
            for (String packageName : packages) {
                if (!TextUtils.isEmpty(packageName)) {
                    clean.add(packageName);
                }
            }
        }
        if (clean.isEmpty()) {
            preferences.edit().remove(PREF_MOUSE_TO_TOUCH_WHITELIST).apply();
        } else {
            preferences.edit().putStringSet(PREF_MOUSE_TO_TOUCH_WHITELIST, clean).apply();
        }
    }

    public synchronized Set<String> getSensorUidOverrides() {
        Set<String> packages = preferences.getStringSet(
                PREF_SENSOR_UID_OVERRIDES, Collections.emptySet());
        return packages == null ? new HashSet<>() : new HashSet<>(packages);
    }

    public synchronized void recordSensorUidOverride(String packageName) {
        if (TextUtils.isEmpty(packageName)) {
            return;
        }
        Set<String> packages = getSensorUidOverrides();
        if (packages.add(packageName)) {
            preferences.edit().putStringSet(PREF_SENSOR_UID_OVERRIDES, packages).commit();
        }
    }

    public synchronized void clearSensorUidOverride(String packageName) {
        if (TextUtils.isEmpty(packageName)) {
            return;
        }
        Set<String> packages = getSensorUidOverrides();
        if (!packages.remove(packageName)) {
            return;
        }
        SharedPreferences.Editor editor = preferences.edit();
        if (packages.isEmpty()) {
            editor.remove(PREF_SENSOR_UID_OVERRIDES);
        } else {
            editor.putStringSet(PREF_SENSOR_UID_OVERRIDES, packages);
        }
        editor.commit();
    }

    private boolean loadTopComponentsVisible() {
        if (preferences.contains(PREF_TOP_COMPONENTS_VISIBLE)) {
            return preferences.getBoolean(PREF_TOP_COMPONENTS_VISIBLE, false);
        }
        boolean visible = preferences.getBoolean(PREF_MEDIA_PLAYER_VISIBLE_LEGACY, false);
        preferences.edit()
                .putBoolean(PREF_TOP_COMPONENTS_VISIBLE, visible)
                .remove(PREF_MEDIA_PLAYER_VISIBLE_LEGACY)
                .remove(PREF_MEDIA_PLAYER_DEFAULT_APPLIED_LEGACY)
                .apply();
        return visible;
    }

    private int loadTopAppIconScale() {
        int scale = preferences.getInt(PREF_TOP_APP_ICON_SCALE, Integer.MIN_VALUE);
        if (scale != Integer.MIN_VALUE) {
            return scale;
        }
        int legacyDp = preferences.getInt(PREF_TOP_APP_ICON_SIZE_LEGACY,
                OneStepSettings.TOP_APP_ICON_SIZE_DEFAULT_DP);
        return legacyDp <= 0 ? OneStepSettings.TOP_APP_ICON_SCALE_DEFAULT
                : Math.round(legacyDp * 100f / OneStepSettings.TOP_APP_ICON_SIZE_DEFAULT_DP);
    }

    private int loadTopNavVerticalMarginScale() {
        int scale = preferences.getInt(PREF_TOP_NAV_VERTICAL_MARGIN_SCALE,
                Integer.MIN_VALUE);
        if (scale != Integer.MIN_VALUE) {
            return scale;
        }
        scale = preferences.getInt(PREF_TOP_NAV_HEIGHT_SCALE, Integer.MIN_VALUE);
        if (scale != Integer.MIN_VALUE) {
            return scale;
        }
        int legacyDp = preferences.getInt(PREF_TOP_NAV_HEIGHT_LEGACY,
                OneStepSettings.TOP_NAV_HEIGHT_DEFAULT_DP);
        int combinedMarginDp = Math.max(0,
                legacyDp - OneStepSettings.TOP_NAV_CONTENT_HEIGHT_DP);
        return Math.round(combinedMarginDp * 100f
                / (OneStepSettings.TOP_NAV_VERTICAL_MARGIN_DEFAULT_DP * 2));
    }

    private int loadOneStepTriggerAreaScale() {
        int scale = preferences.getInt(PREF_ONE_STEP_TRIGGER_AREA_SCALE,
                Integer.MIN_VALUE);
        return scale != Integer.MIN_VALUE ? scale
                : OneStepSettings.oneStepTriggerAreaScaleForSizeDp(preferences.getInt(
                        PREF_CORNER_TRIGGER_SIZE_DP,
                        OneStepSettings.CORNER_TRIGGER_SIZE_DEFAULT_DP));
    }

    private static List<String> readStringArray(JSONArray array) {
        if (array == null || array.length() == 0) {
            return Collections.emptyList();
        }
        List<String> values = new ArrayList<>(array.length());
        for (int index = 0; index < array.length(); index++) {
            String value = array.optString(index, "");
            if (!TextUtils.isEmpty(value)) {
                values.add(value);
            }
        }
        return values;
    }

    public static final class TopAppListConfig {
        public final boolean configured;
        public final List<String> orderedKeys;
        public final Set<String> selectedKeys;

        TopAppListConfig(boolean configured, List<String> orderedKeys,
                         Set<String> selectedKeys) {
            this.configured = configured;
            this.orderedKeys = Collections.unmodifiableList(
                    new ArrayList<>(orderedKeys));
            this.selectedKeys = Collections.unmodifiableSet(
                    new LinkedHashSet<>(selectedKeys));
        }

        private static TopAppListConfig unconfigured() {
            return new TopAppListConfig(
                    false, Collections.emptyList(), Collections.emptySet());
        }
    }
}
