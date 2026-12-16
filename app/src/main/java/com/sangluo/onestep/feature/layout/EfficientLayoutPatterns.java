package com.sangluo.onestep.feature.layout;

import java.util.ArrayList;
import java.util.List;

/**
 * Built-in 高效布局 arrangement presets. Every preset is a rectangular split of the
 * design canvas into the same number of equal cells, where {@code rows * cols} equals
 * the window count. Counts 2..8 enumerate all factor pairs, so e.g. 4 windows offers
 * 4横 (1×4), 2×2 and 4竖 (4×1). {@link #FREE} leaves the canvas unrestricted.
 */
public final class EfficientLayoutPatterns {
    public static final String FREE = "free";

    public static final class Pattern {
        public final String id;
        public final String label;
        public final int count;
        public final int rows;
        public final int cols;

        Pattern(String id, String label, int count, int rows, int cols) {
            this.id = id;
            this.label = label;
            this.count = count;
            this.rows = rows;
            this.cols = cols;
        }
    }

    private static final List<Pattern> ALL = new ArrayList<>();

    static {
        for (int count = 2; count <= 8; count++) {
            for (int rows = 1; rows <= count; rows++) {
                if (count % rows != 0) {
                    continue;
                }
                int cols = count / rows;
                String label;
                if (rows == 1) {
                    label = count + "横";
                } else if (cols == 1) {
                    label = count + "竖";
                } else {
                    label = rows + "行" + cols + "列";
                }
                ALL.add(new Pattern("grid_" + count + "_" + rows + "x" + cols,
                        label, count, rows, cols));
            }
        }
    }

    private EfficientLayoutPatterns() {
    }

    public static List<Pattern> all() {
        return ALL;
    }

    public static List<Pattern> forCount(int count) {
        List<Pattern> result = new ArrayList<>();
        for (Pattern pattern : ALL) {
            if (pattern.count == count) {
                result.add(pattern);
            }
        }
        return result;
    }

    public static Pattern byId(String id) {
        if (id == null) {
            return null;
        }
        for (Pattern pattern : ALL) {
            if (pattern.id.equals(id)) {
                return pattern;
            }
        }
        return null;
    }

    public static String labelFor(String id) {
        Pattern pattern = byId(id);
        return pattern == null ? "自由" : pattern.label;
    }

    public static int countFor(String id) {
        Pattern pattern = byId(id);
        return pattern == null ? 0 : pattern.count;
    }

    /**
     * Cell rectangles for a pattern in design pixels. Cells tile the whole canvas
     * edge-to-edge with no outer margin or gaps between them; any indivisible pixel
     * remainder is distributed across the cell boundaries. Cells are ordered
     * left-to-right, top-to-bottom.
     */
    public static List<EfficientLayoutGeometry.Rect> cells(Pattern pattern,
                                                           int designWidth,
                                                           int designHeight) {
        List<EfficientLayoutGeometry.Rect> result = new ArrayList<>();
        if (pattern == null) {
            return result;
        }
        int width = Math.max(1, designWidth);
        int height = Math.max(1, designHeight);
        for (int row = 0; row < pattern.rows; row++) {
            int top = (int) ((long) height * row / pattern.rows);
            int bottom = (int) ((long) height * (row + 1) / pattern.rows);
            if (bottom <= top) {
                bottom = Math.min(height, top + 1);
            }
            for (int col = 0; col < pattern.cols; col++) {
                int left = (int) ((long) width * col / pattern.cols);
                int right = (int) ((long) width * (col + 1) / pattern.cols);
                if (right <= left) {
                    right = Math.min(width, left + 1);
                }
                result.add(new EfficientLayoutGeometry.Rect(left, top, right, bottom));
            }
        }
        return result;
    }

    /**
     * Refreshes a saved preset layout's window rectangles from its pattern cells.
     * Returns false when the layout is free-form or its slot indexes are invalid.
     */
    public static boolean applyCellsToLayout(EfficientLayout layout) {
        if (layout == null) {
            return false;
        }
        Pattern pattern = byId(layout.patternId);
        if (pattern == null) {
            return false;
        }
        boolean[] used = new boolean[pattern.count];
        for (EfficientLayout.AppWindow window : layout.apps) {
            if (window == null) {
                continue;
            }
            int slot = window.slotIndex;
            if (slot < 0 || slot >= pattern.count || used[slot]) {
                return false;
            }
            used[slot] = true;
        }
        List<EfficientLayoutGeometry.Rect> cells = cells(pattern,
                layout.resolutionWidth, layout.resolutionHeight);
        if (cells.size() != pattern.count) {
            return false;
        }
        for (EfficientLayout.AppWindow window : layout.apps) {
            if (window == null) {
                continue;
            }
            EfficientLayoutGeometry.Rect cell = cells.get(window.slotIndex);
            window.x = cell.left;
            window.y = cell.top;
            window.width = cell.width();
            window.height = cell.height();
            window.landscape = cell.width() >= cell.height();
        }
        layout.emptySlots.clear();
        return true;
    }
}
