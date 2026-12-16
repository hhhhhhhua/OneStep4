package com.sangluo.onestep.data.settings;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;

import com.sangluo.onestep.feature.layout.EfficientLayout;
import com.sangluo.onestep.ui.virtualwindow.VirtualWindowState;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Persists the 高效布局 list and each layout's isolated per-app window configuration.
 * Nothing here shares a key with the independent floating-window state
 * ({@code virtual_window_<display>_<package>}); layouts are addressed through
 * {@code virtual_window_layout_<id>_<package>} instead.
 */
public final class EfficientLayoutStore {
    private static final String PREFS_NAME = "onestep_efficient_layouts";
    private static final String PREF_LAYOUTS = "layouts";
    private static final String PREF_WINDOW_PREFIX = "window_";
    private static final String PREF_LAYOUT_WINDOW_PREFIX = "layout_window_";

    private final SharedPreferences preferences;

    public EfficientLayoutStore(Context context) {
        preferences = context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    /** All saved layouts, in list order. */
    public List<EfficientLayout> loadLayouts() {
        String raw = preferences.getString(PREF_LAYOUTS, "");
        List<EfficientLayout> layouts = new ArrayList<>();
        if (TextUtils.isEmpty(raw)) {
            return layouts;
        }
        try {
            JSONArray array = new JSONArray(raw);
            for (int index = 0; index < array.length(); index++) {
                JSONObject item = array.optJSONObject(index);
                EfficientLayout layout = readLayout(item);
                if (layout != null) {
                    layouts.add(layout);
                }
            }
        } catch (Exception ignored) {
            layouts.clear();
        }
        return layouts;
    }

    public EfficientLayout loadLayout(String id) {
        if (TextUtils.isEmpty(id)) {
            return null;
        }
        for (EfficientLayout layout : loadLayouts()) {
            if (id.equals(layout.id)) {
                return layout;
            }
        }
        return null;
    }

    public void saveLayouts(List<EfficientLayout> layouts) {
        JSONArray array = new JSONArray();
        if (layouts != null) {
            for (EfficientLayout layout : layouts) {
                if (layout != null && !TextUtils.isEmpty(layout.id)) {
                    try {
                        array.put(writeLayout(layout));
                    } catch (Exception ignored) {
                    }
                }
            }
        }
        preferences.edit().putString(PREF_LAYOUTS, array.toString()).apply();
    }

    public void saveLayout(EfficientLayout layout) {
        if (layout == null || TextUtils.isEmpty(layout.id)) {
            return;
        }
        List<EfficientLayout> layouts = loadLayouts();
        boolean replaced = false;
        for (int index = 0; index < layouts.size(); index++) {
            if (layout.id.equals(layouts.get(index).id)) {
                layouts.set(index, layout);
                replaced = true;
                break;
            }
        }
        if (!replaced) {
            layouts.add(layout);
        }
        saveLayouts(layouts);
    }

    /**
     * Copies a whole layout to a new id. Window state keys are per layout id, so the
     * copy starts with clean per-app configurations rather than sharing the source's.
     */
    public EfficientLayout duplicate(EfficientLayout source) {
        if (source == null) {
            return null;
        }
        EfficientLayout copy = source.copy();
        copy.id = EfficientLayout.create(1, 1).id;
        copy.updatedAt = System.currentTimeMillis();
        saveLayout(copy);
        return copy;
    }

    public void delete(String id) {
        if (TextUtils.isEmpty(id)) {
            return;
        }
        List<EfficientLayout> layouts = loadLayouts();
        for (int index = layouts.size() - 1; index >= 0; index--) {
            if (id.equals(layouts.get(index).id)) {
                layouts.remove(index);
            }
        }
        saveLayouts(layouts);
        for (String key : new ArrayList<>(preferences.getAll().keySet())) {
            if (key.startsWith(PREF_LAYOUT_WINDOW_PREFIX + id + "_")) {
                preferences.edit().remove(key).apply();
            }
        }
    }

    public void move(int from, int to) {
        List<EfficientLayout> layouts = loadLayouts();
        if (from < 0 || from >= layouts.size() || to < 0 || to >= layouts.size()
                || from == to) {
            return;
        }
        EfficientLayout moved = layouts.remove(from);
        layouts.add(to, moved);
        saveLayouts(layouts);
    }

    // ------------------------------------------------------- per-layout windows

    /** One app's small-window state inside a layout, or null when never adjusted. */
    public VirtualWindowState loadLayoutWindowState(String layoutId, String packageKey) {
        return decode(preferences.getString(
                layoutWindowKey(layoutId, packageKey), null));
    }

    public void saveLayoutWindowState(String layoutId, String packageKey,
                                      VirtualWindowState state) {
        if (TextUtils.isEmpty(layoutId) || state == null) {
            return;
        }
        String encoded = encode(state);
        if (encoded == null) {
            return;
        }
        preferences.edit()
                .putString(layoutWindowKey(layoutId, packageKey), encoded)
                .apply();
    }

    public void removeLayoutWindowState(String layoutId, String packageKey) {
        if (TextUtils.isEmpty(layoutId)) {
            return;
        }
        preferences.edit()
                .remove(layoutWindowKey(layoutId, packageKey))
                .apply();
    }

    /** Independent floating window state of the active editor layout. */
    public VirtualWindowState loadEditorWindowState(String packageKey) {
        return decode(preferences.getString(PREF_WINDOW_PREFIX + packageKey, null));
    }

    public void saveEditorWindowState(String packageKey, VirtualWindowState state) {
        String encoded = encode(state);
        if (encoded == null) {
            return;
        }
        preferences.edit().putString(PREF_WINDOW_PREFIX + packageKey, encoded).apply();
    }

    public void removeEditorWindowState(String packageKey) {
        preferences.edit().remove(PREF_WINDOW_PREFIX + packageKey).apply();
    }

    private String layoutWindowKey(String layoutId, String packageKey) {
        String id = TextUtils.isEmpty(layoutId) ? "default" : layoutId;
        String key = TextUtils.isEmpty(packageKey) ? "default" : packageKey;
        return PREF_LAYOUT_WINDOW_PREFIX + id + "_" + key;
    }

    // ------------------------------------------------------------- encoding

    private static EfficientLayout readLayout(JSONObject root) {
        if (root == null) {
            return null;
        }
        String id = root.optString("id", "");
        if (TextUtils.isEmpty(id)) {
            return null;
        }
        EfficientLayout layout = new EfficientLayout();
        layout.id = id;
        layout.note = root.optString("note", "");
        layout.resolutionWidth = Math.max(1, root.optInt("resolutionWidth", 1));
        layout.resolutionHeight = Math.max(1, root.optInt("resolutionHeight", 1));
        layout.patternId = root.optString("patternId",
                com.sangluo.onestep.feature.layout.EfficientLayoutPatterns.FREE);
        layout.updatedAt = root.optLong("updatedAt", 0L);
        JSONArray apps = root.optJSONArray("apps");
        if (apps != null) {
            for (int index = 0; index < apps.length(); index++) {
                JSONObject item = apps.optJSONObject(index);
                if (item == null) {
                    continue;
                }
                EfficientLayout.AppWindow window = new EfficientLayout.AppWindow();
                window.instanceKey = item.optString("instanceKey", "");
                window.componentKey = item.optString("componentKey", "");
                window.packageName = item.optString("packageName", "");
                window.label = item.optString("label", "");
                window.userId = item.optInt("userId", 0);
                window.x = item.optInt("x", 0);
                window.y = item.optInt("y", 0);
                window.width = item.optInt("w", 0);
                window.height = item.optInt("h", 0);
                window.densityDpi = item.optInt("dpi", 0);
                window.aspectIndex = item.optInt("aspect", VirtualWindowState.ASPECT_FREE);
                window.landscape = item.optBoolean("landscape", true);
                window.contentRotation = VirtualWindowState.normalizeRotation(
                        item.optInt("rotation", 0));
                window.slotIndex = item.optInt("slotIndex", -1);
                window.pinned = item.optBoolean("pinned", false);
                window.maximized = item.optBoolean("maximized", false);
                if (window.isValid()) {
                    layout.apps.add(window);
                }
            }
        }
        JSONArray slots = root.optJSONArray("emptySlots");
        if (slots != null) {
            for (int index = 0; index < slots.length(); index++) {
                JSONObject item = slots.optJSONObject(index);
                if (item == null) {
                    continue;
                }
                EfficientLayout.EmptySlot slot = new EfficientLayout.EmptySlot();
                slot.x = item.optInt("x", 0);
                slot.y = item.optInt("y", 0);
                slot.width = item.optInt("w", 0);
                slot.height = item.optInt("h", 0);
                if (slot.isValid()) {
                    layout.emptySlots.add(slot);
                }
            }
        }
        // Presets always tile their cells edge-to-edge; refresh older saved
        // coordinates that were created with the previous inset cell geometry.
        com.sangluo.onestep.feature.layout.EfficientLayoutPatterns
                .applyCellsToLayout(layout);
        return layout;
    }

    private static JSONObject writeLayout(EfficientLayout layout) throws Exception {
        JSONObject root = new JSONObject()
                .put("id", layout.id)
                .put("note", layout.note == null ? "" : layout.note)
                .put("resolutionWidth", layout.resolutionWidth)
                .put("resolutionHeight", layout.resolutionHeight)
                .put("patternId", layout.patternId == null
                        ? com.sangluo.onestep.feature.layout.EfficientLayoutPatterns.FREE
                        : layout.patternId)
                .put("updatedAt", layout.updatedAt);
        JSONArray apps = new JSONArray();
        for (EfficientLayout.AppWindow window : layout.apps) {
            if (window == null || !window.isValid()) {
                continue;
            }
            apps.put(new JSONObject()
                    .put("instanceKey", window.instanceKey)
                    .put("componentKey", window.componentKey)
                    .put("packageName", window.packageName)
                    .put("label", window.label)
                    .put("userId", window.userId)
                    .put("x", window.x)
                    .put("y", window.y)
                    .put("w", window.width)
                    .put("h", window.height)
                    .put("dpi", window.densityDpi)
                    .put("aspect", window.aspectIndex)
                    .put("landscape", window.landscape)
                    .put("rotation", VirtualWindowState.normalizeRotation(
                            window.contentRotation))
                    .put("slotIndex", window.slotIndex)
                    .put("pinned", window.pinned)
                    .put("maximized", window.maximized));
        }
        root.put("apps", apps);
        JSONArray slots = new JSONArray();
        for (EfficientLayout.EmptySlot slot : layout.emptySlots) {
            if (slot == null || !slot.isValid()) {
                continue;
            }
            slots.put(new JSONObject()
                    .put("x", slot.x)
                    .put("y", slot.y)
                    .put("w", slot.width)
                    .put("h", slot.height));
        }
        root.put("emptySlots", slots);
        return root;
    }

    private static String encode(VirtualWindowState state) {
        try {
            JSONObject root = new JSONObject()
                    .put("version", 1)
                    .put("x", clampRatio(state.xRatio))
                    .put("y", clampRatio(state.yRatio))
                    .put("w", clampSize(state.widthRatio))
                    .put("h", clampSize(state.heightRatio))
                    .put("aspect", state.aspectIndex)
                    .put("landscape", state.landscape)
                    .put("rotation", VirtualWindowState.normalizeRotation(
                            state.contentRotation))
                    .put("dpi", state.densityDpi);
            return root.toString();
        } catch (Exception e) {
            return null;
        }
    }

    private static VirtualWindowState decode(String raw) {
        if (TextUtils.isEmpty(raw)) {
            return null;
        }
        try {
            JSONObject root = new JSONObject(raw);
            VirtualWindowState state = new VirtualWindowState();
            state.xRatio = clampRatio((float) root.optDouble("x", 0f));
            state.yRatio = clampRatio((float) root.optDouble("y", 0f));
            state.widthRatio = clampSize((float) root.optDouble("w", 0f));
            state.heightRatio = clampSize((float) root.optDouble("h", 0f));
            state.aspectIndex = root.optInt("aspect", VirtualWindowState.ASPECT_FREE);
            state.landscape = root.optBoolean("landscape", true);
            state.contentRotation = VirtualWindowState.normalizeRotation(
                    root.optInt("rotation", 0));
            state.densityDpi = root.optInt("dpi", 0);
            return state;
        } catch (Exception e) {
            return null;
        }
    }

    private static float clampRatio(float value) {
        if (Float.isNaN(value) || Float.isInfinite(value)) {
            return 0f;
        }
        return Math.max(0f, Math.min(1f, value));
    }

    private static float clampSize(float value) {
        if (Float.isNaN(value) || Float.isInfinite(value)) {
            return 0f;
        }
        // Ratios may exceed 1 in a design canvas; the app only needs the shape.
        return Math.max(0f, Math.min(4f, value));
    }

    /** Layouts currently opened in a slot are not persisted; the editor list is. */
    public List<EfficientLayout> snapshot() {
        return Collections.unmodifiableList(loadLayouts());
    }
}
