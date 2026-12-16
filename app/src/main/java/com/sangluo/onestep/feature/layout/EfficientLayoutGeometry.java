package com.sangluo.onestep.feature.layout;

import java.util.ArrayList;
import java.util.List;

/**
 * Pure geometry for the 高效布局 canvas: uniform design-to-screen scaling, default
 * small-window placement, drag/resize clamping and the temporary configuration built
 * when a layout is opened on a display with another resolution.
 *
 * <p>The design canvas always keeps its saved resolution. When another screen is
 * smaller, larger, or shaped differently, the whole arrangement scales uniformly and
 * is centred; app rectangles are never stretched independently.</p>
 */
public final class EfficientLayoutGeometry {
    public static final int MIN_WINDOW_WIDTH_PX = 240;
    public static final int MIN_WINDOW_HEIGHT_PX = 320;

    private EfficientLayoutGeometry() {
    }

    /** A plain integer rectangle, kept free of Android types for JVM tests. */
    public static final class Rect {
        public final int left;
        public final int top;
        public final int right;
        public final int bottom;

        public Rect(int left, int top, int right, int bottom) {
            this.left = left;
            this.top = top;
            this.right = right;
            this.bottom = bottom;
        }

        public int width() {
            return right - left;
        }

        public int height() {
            return bottom - top;
        }

        public boolean contains(int x, int y) {
            return x >= left && x < right && y >= top && y < bottom;
        }

        @Override
        public String toString() {
            return "[" + left + "," + top + "," + right + "," + bottom + "]";
        }
    }

    /** Uniform scale and centring offset that fit a design canvas into a view. */
    public static final class Fit {
        public final float scale;
        public final float offsetX;
        public final float offsetY;
        public final int canvasWidth;
        public final int canvasHeight;

        Fit(float scale, float offsetX, float offsetY, int canvasWidth, int canvasHeight) {
            this.scale = scale;
            this.offsetX = offsetX;
            this.offsetY = offsetY;
            this.canvasWidth = canvasWidth;
            this.canvasHeight = canvasHeight;
        }

        /** Maps a design-space rectangle into view pixels. */
        public Rect map(int left, int top, int right, int bottom) {
            return new Rect(
                    Math.round(offsetX + left * scale),
                    Math.round(offsetY + top * scale),
                    Math.round(offsetX + right * scale),
                    Math.round(offsetY + bottom * scale));
        }

        public int viewX(int designX) {
            return Math.round(offsetX + designX * scale);
        }

        public int viewY(int designY) {
            return Math.round(offsetY + designY * scale);
        }

        public int designX(float viewX) {
            return Math.round((viewX - offsetX) / scale);
        }

        public int designY(float viewY) {
            return Math.round((viewY - offsetY) / scale);
        }
    }

    public static Fit fit(int designWidth, int designHeight, int viewWidth, int viewHeight) {
        int designW = Math.max(1, designWidth);
        int designH = Math.max(1, designHeight);
        int viewW = Math.max(1, viewWidth);
        int viewH = Math.max(1, viewHeight);
        float scale = Math.min(viewW / (float) designW, viewH / (float) designH);
        if (!(scale > 0f) || Float.isInfinite(scale) || Float.isNaN(scale)) {
            scale = 1f;
        }
        int canvasW = Math.max(1, Math.round(designW * scale));
        int canvasH = Math.max(1, Math.round(designH * scale));
        float offsetX = (viewW - canvasW) / 2f;
        float offsetY = (viewH - canvasH) / 2f;
        return new Fit(scale, offsetX, offsetY, canvasW, canvasH);
    }

    /**
     * Default small-window rectangle for a newly added app, in design pixels: the
     * standard 625-wide 16:9 portrait window, cascaded so several apps stay reachable.
     */
    public static Rect defaultWindowBounds(int designWidth, int designHeight, int index) {
        int canvasW = Math.max(1, designWidth);
        int canvasH = Math.max(1, designHeight);
        int width = Math.min(canvasW, 625);
        int height = Math.min(canvasH, Math.max(1, Math.round(width * 16f / 9f)));
        if (width == canvasW) {
            width = Math.max(1, Math.round(canvasW * 0.62f));
            height = Math.min(canvasH, Math.max(1, Math.round(width * 16f / 9f)));
        }
        float shift = 0.035f * Math.max(0, index);
        int left = Math.min(Math.max(0, canvasW - width),
                Math.round((canvasW - width) / 2f + shift * canvasW));
        int top = Math.min(Math.max(0, canvasH - height),
                Math.round((canvasH - height) / 2f + shift * canvasH));
        return new Rect(left, top, left + width, top + height);
    }


    /**
     * Finds a free rectangle for a newly added app that does not overlap any existing
     * window. The default 16:9 portrait size is tiled in a centred grid; when the
     * canvas has no free cell at that size the window shrinks step by step down to the
     * minimum size. Returns null when even the minimum size cannot fit.
     */
    public static Rect placeWithoutOverlap(int designWidth, int designHeight,
                                           List<Rect> occupied) {
        int canvasW = Math.max(1, designWidth);
        int canvasH = Math.max(1, designHeight);
        int baseWidth = Math.min(canvasW, 625);
        int baseHeight = Math.min(canvasH, Math.max(1, Math.round(baseWidth * 16f / 9f)));
        if (baseHeight == canvasH && baseWidth > canvasW) {
            baseWidth = canvasW;
        }
        int gap = Math.max(8, Math.round(canvasW * 0.015f));
        int[] scales = {100, 88, 76, 64, 54, 46, 38};
        for (int percent : scales) {
            int width = Math.max(1, Math.round(baseWidth * percent / 100f));
            int height = Math.max(1, Math.round(baseHeight * percent / 100f));
            if (width < MIN_WINDOW_WIDTH_PX || height < MIN_WINDOW_HEIGHT_PX) {
                width = Math.min(canvasW, MIN_WINDOW_WIDTH_PX);
                height = Math.min(canvasH, MIN_WINDOW_HEIGHT_PX);
            }
            width = Math.min(canvasW, width);
            height = Math.min(canvasH, height);
            Rect placed = findFreePosition(canvasW, canvasH, width, height, gap,
                    occupied);
            if (placed != null) {
                return placed;
            }
        }
        return null;
    }

    /**
     * Finds a free position inside the canvas: the centred default first, then a scan
     * from the top-left so the next window lands in any remaining gap without overlap.
     */
    private static Rect findFreePosition(int canvasW, int canvasH, int width, int height,
                                         int gap, List<Rect> occupied) {
        List<Rect> existing = occupied == null ? new ArrayList<Rect>() : occupied;
        int spacing = gap / 2;
        int maxX = Math.max(0, canvasW - width);
        int maxY = Math.max(0, canvasH - height);
        Rect ideal = new Rect((canvasW - width) / 2, (canvasH - height) / 2,
                (canvasW - width) / 2 + width, (canvasH - height) / 2 + height);
        if (!overlapsAny(ideal, existing, spacing)) {
            return ideal;
        }
        int stepX = Math.max(8, width / 8);
        int stepY = Math.max(8, height / 8);
        for (int top = 0; top <= maxY; top += stepY) {
            for (int left = 0; left <= maxX; left += stepX) {
                Rect candidate = new Rect(left, top, left + width, top + height);
                if (!overlapsAny(candidate, existing, spacing)) {
                    return candidate;
                }
            }
        }
        // The steps can skip the final row/column; try them explicitly.
        for (int top = 0; top <= maxY; top += stepY) {
            Rect candidate = new Rect(maxX, top, maxX + width, top + height);
            if (!overlapsAny(candidate, existing, spacing)) {
                return candidate;
            }
        }
        for (int left = 0; left <= maxX; left += stepX) {
            Rect candidate = new Rect(left, maxY, left + width, maxY + height);
            if (!overlapsAny(candidate, existing, spacing)) {
                return candidate;
            }
        }
        Rect corner = new Rect(maxX, maxY, maxX + width, maxY + height);
        return overlapsAny(corner, existing, spacing) ? null : corner;
    }

    private static boolean overlapsAny(Rect candidate, List<Rect> occupied, int spacing) {
        for (Rect other : occupied) {
            if (other == null) {
                continue;
            }
            if (candidate.left < other.right + spacing
                    && candidate.right + spacing > other.left
                    && candidate.top < other.bottom + spacing
                    && candidate.bottom + spacing > other.top) {
                return true;
            }
        }
        return false;
    }

    /** Moves a window rectangle without changing its size, keeping it fully visible. */
    public static Rect move(int left, int top, int width, int height,
                            int canvasWidth, int canvasHeight) {
        int maxWidth = Math.max(1, canvasWidth);
        int maxHeight = Math.max(1, canvasHeight);
        int clampedWidth = clamp(width, 1, maxWidth);
        int clampedHeight = clamp(height, 1, maxHeight);
        int x = clamp(left, 0, Math.max(0, maxWidth - clampedWidth));
        int y = clamp(top, 0, Math.max(0, maxHeight - clampedHeight));
        return new Rect(x, y, x + clampedWidth, y + clampedHeight);
    }

    /** Resizes from the bottom-right corner inside the canvas and the minimum size. */
    public static Rect resize(int left, int top, int width, int height,
                              int canvasWidth, int canvasHeight) {
        int maxWidth = Math.max(1, canvasWidth - left);
        int maxHeight = Math.max(1, canvasHeight - top);
        int minWidth = Math.min(MIN_WINDOW_WIDTH_PX, maxWidth);
        int minHeight = Math.min(MIN_WINDOW_HEIGHT_PX, maxHeight);
        int clampedWidth = clamp(width, minWidth, maxWidth);
        int clampedHeight = clamp(height, minHeight, maxHeight);
        return new Rect(left, top, left + clampedWidth, top + clampedHeight);
    }

    /**
     * The layout's own window rectangles in its design resolution, with maximized
     * windows covering the full layout canvas. Opening a layout in a slot uses these
     * directly; the slot view scales the whole canvas for display only.
     */
    public static List<Rect> savedWindowRects(EfficientLayout layout) {
        List<Rect> result = new ArrayList<>();
        if (layout == null) {
            return result;
        }
        int canvasW = Math.max(1, layout.resolutionWidth);
        int canvasH = Math.max(1, layout.resolutionHeight);
        for (EfficientLayout.AppWindow window : layout.apps) {
            if (window == null || !window.isValid()) {
                continue;
            }
            if (window.maximized) {
                result.add(new Rect(0, 0, canvasW, canvasH));
            } else {
                result.add(new Rect(window.x, window.y,
                        window.x + window.width, window.y + window.height));
            }
        }
        return result;
    }

    /**
     * Temporary configuration for opening the layout on {@code targetWidth} x
     * {@code targetHeight}. Same resolution returns the saved rectangles unchanged;
     * a different one scales the whole arrangement uniformly and centres it.
     */
    public static List<Rect> windowsForResolution(EfficientLayout layout,
                                                  int targetWidth, int targetHeight) {
        List<Rect> result = new ArrayList<>();
        if (layout == null) {
            return result;
        }
        Rect canvas = canvasRect(layout, targetWidth, targetHeight);
        for (EfficientLayout.AppWindow window : layout.apps) {
            if (window == null || !window.isValid()) {
                continue;
            }
            if (window.maximized) {
                // A fullscreen app covers the whole layout canvas wherever it opens.
                result.add(canvas);
                continue;
            }
            result.add(restoreRect(layout, window, targetWidth, targetHeight));
        }
        return result;
    }

    /** The whole layout canvas mapped (uniformly scaled and centred) into the target. */
    public static Rect canvasRect(EfficientLayout layout,
                                  int targetWidth, int targetHeight) {
        int targetW = Math.max(1, targetWidth);
        int targetH = Math.max(1, targetHeight);
        int sourceW = layout == null ? targetW : Math.max(1, layout.resolutionWidth);
        int sourceH = layout == null ? targetH : Math.max(1, layout.resolutionHeight);
        float scale = fitScale(sourceW, sourceH, targetW, targetH);
        int offsetX = Math.round((targetW - sourceW * scale) / 2f);
        int offsetY = Math.round((targetH - sourceH * scale) / 2f);
        int width = Math.max(1, Math.round(sourceW * scale));
        int height = Math.max(1, Math.round(sourceH * scale));
        return new Rect(offsetX, offsetY, offsetX + width, offsetY + height);
    }

    /**
     * Toggles a window rectangle between landscape and portrait around its centre:
     * width and height are swapped, the result is uniformly scaled down when the
     * rotated shape is larger than the canvas, then clamped inside the canvas.
     */
    public static Rect rotate(Rect bounds, Rect canvas) {
        if (bounds == null) {
            return null;
        }
        int areaLeft = canvas == null ? 0 : canvas.left;
        int areaTop = canvas == null ? 0 : canvas.top;
        int areaWidth = Math.max(1, canvas == null ? bounds.width() : canvas.width());
        int areaHeight = Math.max(1, canvas == null ? bounds.height() : canvas.height());
        int rotatedWidth = Math.max(1, bounds.height());
        int rotatedHeight = Math.max(1, bounds.width());
        if (rotatedWidth > areaWidth || rotatedHeight > areaHeight) {
            float fit = Math.min(areaWidth / (float) rotatedWidth,
                    areaHeight / (float) rotatedHeight);
            rotatedWidth = Math.max(1, Math.round(rotatedWidth * fit));
            rotatedHeight = Math.max(1, Math.round(rotatedHeight * fit));
        }
        int centerX = bounds.left + bounds.width() / 2;
        int centerY = bounds.top + bounds.height() / 2;
        int left = centerX - rotatedWidth / 2;
        int top = centerY - rotatedHeight / 2;
        left = Math.max(areaLeft,
                Math.min(left, areaLeft + Math.max(0, areaWidth - rotatedWidth)));
        top = Math.max(areaTop,
                Math.min(top, areaTop + Math.max(0, areaHeight - rotatedHeight)));
        return new Rect(left, top, left + rotatedWidth, top + rotatedHeight);
    }

    /**
     * The saved (non-maximised) window rectangle mapped into the target resolution.
     * Runtime maximize/unmaximize uses this to restore the layout's own configuration.
     */
    public static Rect restoreRect(EfficientLayout layout, EfficientLayout.AppWindow window,
                                   int targetWidth, int targetHeight) {
        if (window == null) {
            return canvasRect(layout, targetWidth, targetHeight);
        }
        int targetW = Math.max(1, targetWidth);
        int targetH = Math.max(1, targetHeight);
        int sourceW = layout == null ? targetW : Math.max(1, layout.resolutionWidth);
        int sourceH = layout == null ? targetH : Math.max(1, layout.resolutionHeight);
        float scale = fitScale(sourceW, sourceH, targetW, targetH);
        int offsetX = Math.round((targetW - sourceW * scale) / 2f);
        int offsetY = Math.round((targetH - sourceH * scale) / 2f);
        int left = offsetX + Math.round(window.x * scale);
        int top = offsetY + Math.round(window.y * scale);
        int width = Math.max(1, Math.round(window.width * scale));
        int height = Math.max(1, Math.round(window.height * scale));
        return new Rect(left, top, left + width, top + height);
    }

    private static float fitScale(int sourceW, int sourceH, int targetW, int targetH) {
        float scale = Math.min(targetW / (float) sourceW, targetH / (float) sourceH);
        if (!(scale > 0f) || Float.isInfinite(scale) || Float.isNaN(scale)) {
            return 1f;
        }
        return scale;
    }

    public static boolean matchesResolution(EfficientLayout layout,
                                            int width, int height) {
        return layout != null && layout.resolutionWidth == width
                && layout.resolutionHeight == height;
    }

    private static int clamp(int value, int min, int max) {
        if (max < min) {
            return min;
        }
        return Math.max(min, Math.min(max, value));
    }
}
