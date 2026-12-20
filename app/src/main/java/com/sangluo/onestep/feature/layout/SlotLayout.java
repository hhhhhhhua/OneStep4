package com.sangluo.onestep.feature.layout;

import com.sangluo.onestep.ui.virtualwindow.VirtualWindowState;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * One saved slot layout: a workspace preset that places an app or an 高效布局 into
 * each OneStep slot (side slots on the left, one main slot on the right), plus any
 * floating windows that should open together with it. Slot layouts have no design
 * resolution; slots always use the workspace's own frames.
 */
public final class SlotLayout {
    public static final String KIND_EMPTY = "";
    public static final String KIND_APP = "app";
    public static final String KIND_LAYOUT = "layout";

    public static final int DEFAULT_SIDE_SLOTS = 6;
    public static final int MAX_SIDE_SLOTS = 12;

    /** One slot's selection: an app, a saved 高效布局, or nothing. */
    public static final class SlotContent {
        public String kind = KIND_EMPTY;
        public String instanceKey = "";
        public String componentKey = "";
        public String packageName = "";
        public String label = "";
        public int userId;
        public String layoutId = "";

        public boolean isEmpty() {
            return !isValid();
        }

        public boolean isValid() {
            if (KIND_APP.equals(kind)) {
                return !packageName.isEmpty();
            }
            if (KIND_LAYOUT.equals(kind)) {
                return !layoutId.isEmpty();
            }
            return false;
        }

        public boolean isLayout() {
            return KIND_LAYOUT.equals(kind);
        }

        public boolean isApp() {
            return KIND_APP.equals(kind);
        }

        public SlotContent copy() {
            SlotContent copy = new SlotContent();
            copy.kind = kind;
            copy.instanceKey = instanceKey;
            copy.componentKey = componentKey;
            copy.packageName = packageName;
            copy.label = label;
            copy.userId = userId;
            copy.layoutId = layoutId;
            return copy;
        }
    }

    /**
     * One floating window opened with the slot layout. Its configuration lives only
     * inside this slot layout; the app's normal floating-window configuration is not
     * written or replaced.
     */
    public static final class FloatingWindow {
        public String instanceKey = "";
        public String componentKey = "";
        public String packageName = "";
        public String label = "";
        public int userId;
        public VirtualWindowState state;

        public boolean isValid() {
            return !packageName.isEmpty();
        }

        public String displayLabel() {
            return label == null || label.isEmpty() ? packageName : label;
        }

        public FloatingWindow copy() {
            FloatingWindow copy = new FloatingWindow();
            copy.instanceKey = instanceKey;
            copy.componentKey = componentKey;
            copy.packageName = packageName;
            copy.label = label;
            copy.userId = userId;
            copy.state = state == null ? null : state.copy();
            return copy;
        }
    }

    public String id = "";
    public String note = "";
    public long updatedAt;
    /** Side slot contents, top to bottom. Always has at least one entry. */
    public final List<SlotContent> sideSlots = new ArrayList<>();
    public SlotContent mainSlot = new SlotContent();
    public final List<FloatingWindow> floatingWindows = new ArrayList<>();

    public static SlotLayout create() {
        SlotLayout layout = new SlotLayout();
        layout.id = UUID.randomUUID().toString();
        layout.updatedAt = System.currentTimeMillis();
        layout.ensureSideSlotCount(DEFAULT_SIDE_SLOTS);
        return layout;
    }

    public void ensureSideSlotCount(int count) {
        int target = Math.max(1, Math.min(MAX_SIDE_SLOTS, count));
        while (sideSlots.size() < target) {
            sideSlots.add(new SlotContent());
        }
        while (sideSlots.size() > target) {
            sideSlots.remove(sideSlots.size() - 1);
        }
    }

    public int sideSlotCount() {
        return sideSlots.size();
    }

    public int contentCount() {
        int count = 0;
        for (SlotContent slot : sideSlots) {
            if (slot != null && slot.isValid()) {
                count++;
            }
        }
        if (mainSlot != null && mainSlot.isValid()) {
            count++;
        }
        return count;
    }

    public int floatingWindowCount() {
        return floatingWindows.size();
    }

    public SlotContent contentAt(String key) {
        if ("main".equals(key)) {
            return mainSlot;
        }
        if (key != null && key.startsWith("side:")) {
            try {
                int index = Integer.parseInt(key.substring(5));
                if (index >= 0 && index < sideSlots.size()) {
                    return sideSlots.get(index);
                }
            } catch (NumberFormatException ignored) {
            }
        }
        return null;
    }

    public SlotContent contentAt(int sideIndex) {
        return sideIndex >= 0 && sideIndex < sideSlots.size()
                ? sideSlots.get(sideIndex) : null;
    }

    public int indexOfFloatingWindow(String instanceKey, String packageName) {
        for (int index = 0; index < floatingWindows.size(); index++) {
            FloatingWindow window = floatingWindows.get(index);
            if (window == null) {
                continue;
            }
            if (instanceKey != null && !instanceKey.isEmpty()
                    && instanceKey.equals(window.instanceKey)) {
                return index;
            }
            if ((instanceKey == null || instanceKey.isEmpty())
                    && packageName != null && packageName.equals(window.packageName)) {
                return index;
            }
        }
        return -1;
    }

    public SlotLayout copy() {
        SlotLayout copy = new SlotLayout();
        copy.id = id;
        copy.note = note;
        copy.updatedAt = updatedAt;
        for (SlotContent slot : sideSlots) {
            copy.sideSlots.add(slot == null ? new SlotContent() : slot.copy());
        }
        copy.mainSlot = mainSlot == null ? new SlotContent() : mainSlot.copy();
        for (FloatingWindow window : floatingWindows) {
            if (window != null) {
                copy.floatingWindows.add(window.copy());
            }
        }
        return copy;
    }

    public String displayNote() {
        return note == null || note.trim().isEmpty() ? "未命名slot布局" : note.trim();
    }
}
