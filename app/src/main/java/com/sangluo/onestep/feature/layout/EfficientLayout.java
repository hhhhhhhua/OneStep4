package com.sangluo.onestep.feature.layout;

import com.sangluo.onestep.ui.virtualwindow.VirtualWindowState;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * One saved 高效布局: a note, the resolution its window rectangles were arranged on,
 * and one small-window configuration per app. The window rectangles are stored in
 * design pixels of {@link #resolutionWidth} x {@link #resolutionHeight}; the editor
 * scales that design canvas to fit whatever screen it is shown on.
 */
public final class EfficientLayout {
    /** One app window inside the layout, isolated from every other layout and window. */
    public static final class AppWindow {
        public String instanceKey = "";
        public String componentKey = "";
        public String packageName = "";
        public String label = "";
        public int userId;

        /** Window rectangle in design pixels of the owning layout resolution. */
        public int x;
        public int y;
        public int width;
        public int height;

        /** Per-window virtual-display DPI; 0 follows the configured display DPI. */
        public int densityDpi;
        public int aspectIndex = VirtualWindowState.ASPECT_FREE;
        public boolean landscape = true;
        /** App content rotation inside the unchanged window frame: 0/90/180/270. */
        public int contentRotation;
        /** Grid cell index for a preset layout; -1 in 自由 mode. */
        public int slotIndex = -1;
        /** Pinned windows stay above the other layout windows (z-order). */
        public boolean pinned;
        /** Maximised (full canvas) window state saved with the layout. */
        public boolean maximized;

        public AppWindow copy() {
            AppWindow copy = new AppWindow();
            copy.instanceKey = instanceKey;
            copy.componentKey = componentKey;
            copy.packageName = packageName;
            copy.label = label;
            copy.userId = userId;
            copy.x = x;
            copy.y = y;
            copy.width = width;
            copy.height = height;
            copy.densityDpi = densityDpi;
            copy.aspectIndex = aspectIndex;
            copy.landscape = landscape;
            copy.contentRotation = contentRotation;
            copy.slotIndex = slotIndex;
            copy.pinned = pinned;
            copy.maximized = maximized;
            return copy;
        }

        public boolean isValid() {
            return !packageName.isEmpty() && !componentKey.isEmpty()
                    && width > 0 && height > 0;
        }
    }

    /** User-added empty slot placeholder in 自由 layouts (design pixels). */
    public static final class EmptySlot {
        public int x;
        public int y;
        public int width;
        public int height;

        public EmptySlot copy() {
            EmptySlot copy = new EmptySlot();
            copy.x = x;
            copy.y = y;
            copy.width = width;
            copy.height = height;
            return copy;
        }

        public boolean isValid() {
            return width > 0 && height > 0;
        }
    }

    public String id = "";
    public String note = "";
    public int resolutionWidth;
    public int resolutionHeight;
    /** Built-in arrangement preset id, or {@link EfficientLayoutPatterns#FREE}. */
    public String patternId = EfficientLayoutPatterns.FREE;
    public long updatedAt;
    public final List<AppWindow> apps = new ArrayList<>();
    public final List<EmptySlot> emptySlots = new ArrayList<>();

    public static EfficientLayout create(int resolutionWidth, int resolutionHeight) {
        EfficientLayout layout = new EfficientLayout();
        layout.id = UUID.randomUUID().toString();
        layout.resolutionWidth = Math.max(1, resolutionWidth);
        layout.resolutionHeight = Math.max(1, resolutionHeight);
        layout.updatedAt = System.currentTimeMillis();
        return layout;
    }

    public EfficientLayout copy() {
        EfficientLayout copy = new EfficientLayout();
        copy.id = id;
        copy.note = note;
        copy.resolutionWidth = resolutionWidth;
        copy.resolutionHeight = resolutionHeight;
        copy.patternId = patternId == null ? EfficientLayoutPatterns.FREE : patternId;
        copy.updatedAt = updatedAt;
        for (AppWindow window : apps) {
            if (window != null) {
                copy.apps.add(window.copy());
            }
        }
        for (EmptySlot slot : emptySlots) {
            if (slot != null) {
                copy.emptySlots.add(slot.copy());
            }
        }
        return copy;
    }

    public int appCount() {
        return apps.size();
    }

    public boolean isEmpty() {
        return apps.isEmpty();
    }

    public String displayNote() {
        return note == null || note.trim().isEmpty() ? "未命名布局" : note.trim();
    }

    public String resolutionLabel() {
        return resolutionWidth + " x " + resolutionHeight;
    }

    /** Index of the app already in this layout, or -1. */
    public int indexOfInstance(String instanceKey) {
        if (instanceKey == null) {
            return -1;
        }
        for (int index = 0; index < apps.size(); index++) {
            if (instanceKey.equals(apps.get(index).instanceKey)) {
                return index;
            }
        }
        return -1;
    }

    /** Index of the app with this package, or -1 (used for resolution mapping). */
    public int indexOfPackage(String packageName) {
        if (packageName == null) {
            return -1;
        }
        for (int index = 0; index < apps.size(); index++) {
            if (packageName.equals(apps.get(index).packageName)) {
                return index;
            }
        }
        return -1;
    }
}
