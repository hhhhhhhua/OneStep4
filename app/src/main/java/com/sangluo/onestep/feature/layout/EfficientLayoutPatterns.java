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
     * Cell rectangles for a pattern in design pixels, with an even gap around and
     * between every cell. Cells are ordered left-to-right, top-to-bottom.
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
        int gap = Math.max(8, Math.round(Math.min(width, height) * 0.012f));
        int cellWidth = Math.max(1, (width - gap * (pattern.cols + 1)) / pattern.cols);
        int cellHeight = Math.max(1, (height - gap * (pattern.rows + 1)) / pattern.rows);
        for (int row = 0; row < pattern.rows; row++) {
            for (int col = 0; col < pattern.cols; col++) {
                int left = gap + col * (cellWidth + gap);
                int top = gap + row * (cellHeight + gap);
                result.add(new EfficientLayoutGeometry.Rect(
                        left, top, left + cellWidth, top + cellHeight));
            }
        }
        return result;
    }
}
