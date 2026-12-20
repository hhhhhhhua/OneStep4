package com.sangluo.onestep.data.settings;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;

import com.sangluo.onestep.feature.layout.SlotLayout;
import com.sangluo.onestep.ui.virtualwindow.VirtualWindowState;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Persists slot layouts. Floating-window configurations are stored inside their
 * slot layout (and never share a key with the independent floating-window state
 * {@code virtual_window_<display>_<package>}), so a configuration adjusted for one
 * slot layout only applies when that slot layout opens.
 */
public final class SlotLayoutStore {
    private static final String PREFS_NAME = "onestep_slot_layouts";
    private static final String PREF_LAYOUTS = "layouts";

    private final SharedPreferences preferences;

    public SlotLayoutStore(Context context) {
        preferences = context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    public List<SlotLayout> loadLayouts() {
        String raw = preferences.getString(PREF_LAYOUTS, "");
        List<SlotLayout> layouts = new ArrayList<>();
        if (TextUtils.isEmpty(raw)) {
            return layouts;
        }
        try {
            JSONArray array = new JSONArray(raw);
            for (int index = 0; index < array.length(); index++) {
                SlotLayout layout = readLayout(array.optJSONObject(index));
                if (layout != null) {
                    layouts.add(layout);
                }
            }
        } catch (Exception ignored) {
            layouts.clear();
        }
        return layouts;
    }

    public SlotLayout loadLayout(String id) {
        if (TextUtils.isEmpty(id)) {
            return null;
        }
        for (SlotLayout layout : loadLayouts()) {
            if (id.equals(layout.id)) {
                return layout;
            }
        }
        return null;
    }

    public void saveLayouts(List<SlotLayout> layouts) {
        JSONArray array = new JSONArray();
        if (layouts != null) {
            for (SlotLayout layout : layouts) {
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

    public void saveLayout(SlotLayout layout) {
        if (layout == null || TextUtils.isEmpty(layout.id)) {
            return;
        }
        List<SlotLayout> layouts = loadLayouts();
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

    public void delete(String id) {
        if (TextUtils.isEmpty(id)) {
            return;
        }
        List<SlotLayout> layouts = loadLayouts();
        for (int index = layouts.size() - 1; index >= 0; index--) {
            if (id.equals(layouts.get(index).id)) {
                layouts.remove(index);
            }
        }
        saveLayouts(layouts);
    }

    /**
     * Updates one floating window's state inside a saved slot layout. Used while a
     * slot layout's floating window is open so its geometry/minimize configuration is
     * kept with the slot layout instead of the app's normal floating config.
     */
    public void saveFloatingWindowState(String layoutId, String instanceKey,
                                        String packageName, VirtualWindowState state) {
        if (TextUtils.isEmpty(layoutId) || state == null) {
            return;
        }
        SlotLayout layout = loadLayout(layoutId);
        if (layout == null) {
            return;
        }
        int index = layout.indexOfFloatingWindow(instanceKey, packageName);
        if (index < 0 || index >= layout.floatingWindows.size()) {
            return;
        }
        SlotLayout.FloatingWindow window = layout.floatingWindows.get(index);
        if (window == null) {
            return;
        }
        window.state = state.copy();
        saveLayout(layout);
    }

    // ------------------------------------------------------------- encoding

    private static SlotLayout readLayout(JSONObject root) {
        if (root == null) {
            return null;
        }
        String id = root.optString("id", "");
        if (TextUtils.isEmpty(id)) {
            return null;
        }
        SlotLayout layout = new SlotLayout();
        layout.id = id;
        layout.note = root.optString("note", "");
        layout.updatedAt = root.optLong("updatedAt", 0L);
        layout.sideSlots.clear();
        JSONArray sides = root.optJSONArray("sideSlots");
        if (sides != null) {
            for (int index = 0; index < sides.length(); index++) {
                layout.sideSlots.add(readContent(sides.optJSONObject(index)));
            }
        }
        if (layout.sideSlots.isEmpty()) {
            layout.ensureSideSlotCount(SlotLayout.DEFAULT_SIDE_SLOTS);
        }
        while (layout.sideSlots.size() > SlotLayout.MAX_SIDE_SLOTS) {
            layout.sideSlots.remove(layout.sideSlots.size() - 1);
        }
        layout.mainSlot = readContent(root.optJSONObject("mainSlot"));
        JSONArray floats = root.optJSONArray("floatingWindows");
        if (floats != null) {
            for (int index = 0; index < floats.length(); index++) {
                JSONObject item = floats.optJSONObject(index);
                if (item == null) {
                    continue;
                }
                SlotLayout.FloatingWindow window = new SlotLayout.FloatingWindow();
                window.instanceKey = item.optString("instanceKey", "");
                window.componentKey = item.optString("componentKey", "");
                window.packageName = item.optString("packageName", "");
                window.label = item.optString("label", "");
                window.userId = item.optInt("userId", 0);
                JSONObject stateObject = item.optJSONObject("state");
                if (stateObject != null) {
                    window.state = decodeState(stateObject);
                }
                if (window.isValid()) {
                    layout.floatingWindows.add(window);
                }
            }
        }
        return layout;
    }

    private static SlotLayout.SlotContent readContent(JSONObject item) {
        SlotLayout.SlotContent content = new SlotLayout.SlotContent();
        if (item == null) {
            return content;
        }
        content.kind = item.optString("kind", "");
        content.instanceKey = item.optString("instanceKey", "");
        content.componentKey = item.optString("componentKey", "");
        content.packageName = item.optString("packageName", "");
        content.label = item.optString("label", "");
        content.userId = item.optInt("userId", 0);
        content.layoutId = item.optString("layoutId", "");
        if (!content.isValid()) {
            return new SlotLayout.SlotContent();
        }
        return content;
    }

    private static JSONObject writeLayout(SlotLayout layout) throws Exception {
        JSONObject root = new JSONObject()
                .put("id", layout.id)
                .put("note", layout.note == null ? "" : layout.note)
                .put("updatedAt", layout.updatedAt);
        JSONArray sides = new JSONArray();
        for (SlotLayout.SlotContent content : layout.sideSlots) {
            sides.put(writeContent(content));
        }
        root.put("sideSlots", sides);
        root.put("mainSlot", writeContent(layout.mainSlot));
        JSONArray floats = new JSONArray();
        for (SlotLayout.FloatingWindow window : layout.floatingWindows) {
            if (window == null || !window.isValid()) {
                continue;
            }
            JSONObject item = new JSONObject()
                    .put("instanceKey", window.instanceKey)
                    .put("componentKey", window.componentKey)
                    .put("packageName", window.packageName)
                    .put("label", window.label)
                    .put("userId", window.userId);
            if (window.state != null) {
                item.put("state", encodeState(window.state));
            }
            floats.put(item);
        }
        root.put("floatingWindows", floats);
        return root;
    }

    private static JSONObject writeContent(SlotLayout.SlotContent content) throws Exception {
        JSONObject item = new JSONObject();
        if (content == null || !content.isValid()) {
            return item;
        }
        item.put("kind", content.kind);
        item.put("instanceKey", content.instanceKey);
        item.put("componentKey", content.componentKey);
        item.put("packageName", content.packageName);
        item.put("label", content.label);
        item.put("userId", content.userId);
        item.put("layoutId", content.layoutId);
        return item;
    }

    /** Saves every window-state field, including minimized/dock/restore geometry. */
    private static JSONObject encodeState(VirtualWindowState state) throws Exception {
        return new JSONObject()
                .put("version", 1)
                .put("x", clampRatio(state.xRatio))
                .put("y", clampRatio(state.yRatio))
                .put("w", clampSize(state.widthRatio))
                .put("h", clampSize(state.heightRatio))
                .put("aspect", state.aspectIndex)
                .put("landscape", state.landscape)
                .put("rotation", VirtualWindowState.normalizeRotation(
                        state.contentRotation))
                .put("dpi", state.densityDpi)
                .put("maximized", state.maximized)
                .put("minimized", state.minimized)
                .put("edge", state.dockedEdge)
                .put("dockY", clampRatio(state.dockedYRatio))
                .put("dockX", state.dockedXRatio)
                .put("restoreX", clampRatio(state.restoreXRatio))
                .put("restoreY", clampRatio(state.restoreYRatio))
                .put("restoreW", clampSize(state.restoreWidthRatio))
                .put("restoreH", clampSize(state.restoreHeightRatio))
                .put("restoreMaximized", state.restoreMaximized);
    }

    private static VirtualWindowState decodeState(JSONObject root) {
        if (root == null) {
            return null;
        }
        try {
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
            state.maximized = root.optBoolean("maximized", false);
            state.minimized = root.optBoolean("minimized", false);
            state.dockedEdge = root.optInt("edge", VirtualWindowState.EDGE_RIGHT)
                    == VirtualWindowState.EDGE_LEFT
                    ? VirtualWindowState.EDGE_LEFT : VirtualWindowState.EDGE_RIGHT;
            state.dockedYRatio = clampRatio((float) root.optDouble("dockY", 0.5));
            state.dockedXRatio = (float) root.optDouble("dockX", -1f);
            state.restoreXRatio = clampRatio((float) root.optDouble("restoreX", 0f));
            state.restoreYRatio = clampRatio((float) root.optDouble("restoreY", 0f));
            state.restoreWidthRatio = clampSize(
                    (float) root.optDouble("restoreW", 0f));
            state.restoreHeightRatio = clampSize(
                    (float) root.optDouble("restoreH", 0f));
            state.restoreMaximized = root.optBoolean("restoreMaximized", false);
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
        return Math.max(0f, Math.min(4f, value));
    }

    public List<SlotLayout> snapshot() {
        return Collections.unmodifiableList(loadLayouts());
    }
}
