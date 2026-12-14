package com.sangluo.onestep.ui.virtualwindow;

/**
 * Pure geometry for the Windows-style floating window: aspect locking, corner/edge
 * resizing, screen clamping, maximising and the minimised edge chip. Kept free of
 * Android types so it is unit-testable on the JVM.
 */
public final class VirtualWindowGeometryPolicy {
    public static final int HANDLE_RIGHT = 1;
    public static final int HANDLE_BOTTOM = 2;
    public static final int HANDLE_BOTTOM_RIGHT = 3;
    public static final int HANDLE_TOP_LEFT = 4;
    public static final int HANDLE_TOP_RIGHT = 5;
    public static final int HANDLE_BOTTOM_LEFT = 6;

    public static final int EDGE_LEFT = 0;
    public static final int EDGE_RIGHT = 1;

    private VirtualWindowGeometryPolicy() {
    }

    /** Width/height ratio for an aspect menu entry; 0 means "free". */
    public static float aspectRatio(int aspectIndex, boolean landscape) {
        float ratio;
        switch (aspectIndex) {
            case VirtualWindowState.ASPECT_16_9:
                ratio = 16f / 9f;
                break;
            case VirtualWindowState.ASPECT_4_3:
                ratio = 4f / 3f;
                break;
            case VirtualWindowState.ASPECT_16_10:
                ratio = 16f / 10f;
                break;
            default:
                return 0f;
        }
        return landscape ? ratio : 1f / ratio;
    }

    /** Keeps the window inside the area, shrinking it when it no longer fits. */
    public static VirtualWindowBounds clampToArea(VirtualWindowBounds bounds,
                                                  int areaWidth, int areaHeight,
                                                  int minWidth, int minHeight) {
        int maxWidth = Math.max(1, areaWidth);
        int maxHeight = Math.max(1, areaHeight);
        int width = clamp(bounds.width(), Math.min(minWidth, maxWidth), maxWidth);
        int height = clamp(bounds.height(), Math.min(minHeight, maxHeight), maxHeight);
        int left = clamp(bounds.left, 0, Math.max(0, areaWidth - width));
        int top = clamp(bounds.top, 0, Math.max(0, areaHeight - height));
        return new VirtualWindowBounds(left, top, left + width, top + height);
    }

    /** Moves the window without changing its size, keeping it fully visible. */
    public static VirtualWindowBounds constrainPosition(VirtualWindowBounds bounds,
                                                        int areaWidth, int areaHeight) {
        int left = clamp(bounds.left, 0, Math.max(0, areaWidth - bounds.width()));
        int top = clamp(bounds.top, 0, Math.max(0, areaHeight - bounds.height()));
        return new VirtualWindowBounds(left, top, left + bounds.width(), top + bounds.height());
    }

    /**
     * Resizes the anchor corner for a new aspect ratio. When {@code aspect} is positive
     * the window keeps that width/height ratio, otherwise both dimensions are free.
     */
    public static VirtualWindowBounds applyAspect(VirtualWindowBounds bounds, float aspect,
                                                  boolean keepWidth,
                                                  int areaWidth, int areaHeight,
                                                  int minWidth, int minHeight) {
        if (aspect <= 0f) {
            return clampToArea(bounds, areaWidth, areaHeight, minWidth, minHeight);
        }
        int maxWidth = Math.max(1, areaWidth - bounds.left);
        int maxHeight = Math.max(1, areaHeight - bounds.top);
        int minW = Math.min(minWidth, maxWidth);
        int minH = Math.min(minHeight, maxHeight);
        int width;
        int height;
        if (keepWidth) {
            width = clamp(bounds.width(), minW, maxWidth);
            height = Math.max(1, Math.round(width / aspect));
        } else {
            height = clamp(bounds.height(), minH, maxHeight);
            width = Math.max(1, Math.round(height * aspect));
        }
        // Keep the locked ratio while honouring the minimum and maximum sizes.
        if (width < minW) {
            width = minW;
            height = Math.max(1, Math.round(width / aspect));
        }
        if (height < minH) {
            height = minH;
            width = Math.max(1, Math.round(height * aspect));
        }
        if (width > maxWidth) {
            width = maxWidth;
            height = Math.max(1, Math.round(width / aspect));
        }
        if (height > maxHeight) {
            height = maxHeight;
            width = Math.max(1, Math.round(height * aspect));
        }
        return new VirtualWindowBounds(bounds.left, bounds.top,
                bounds.left + Math.max(1, width), bounds.top + Math.max(1, height));
    }

    /**
     * Drag-resizes the window from an edge or one of the four corners. The corner or
     * edge opposite the dragged one stays anchored, so dragging a top or left corner
     * grows the window towards the screen origin as well.
     */
    public static VirtualWindowBounds resizeBy(int handle, VirtualWindowBounds start,
                                               int dx, int dy, float aspect,
                                               int areaWidth, int areaHeight,
                                               int minWidth, int minHeight) {
        boolean resizeLeft = handle == HANDLE_TOP_LEFT || handle == HANDLE_BOTTOM_LEFT;
        boolean resizeRight = handle == HANDLE_RIGHT || handle == HANDLE_TOP_RIGHT
                || handle == HANDLE_BOTTOM_RIGHT;
        boolean resizeTop = handle == HANDLE_TOP_LEFT || handle == HANDLE_TOP_RIGHT;
        boolean resizeBottom = handle == HANDLE_BOTTOM || handle == HANDLE_BOTTOM_LEFT
                || handle == HANDLE_BOTTOM_RIGHT;
        boolean horizontal = resizeLeft || resizeRight;
        boolean vertical = resizeTop || resizeBottom;

        int maxWidth = resizeLeft
                ? Math.max(1, start.right) : Math.max(1, areaWidth - start.left);
        int maxHeight = resizeTop
                ? Math.max(1, start.bottom) : Math.max(1, areaHeight - start.top);
        int minW = Math.min(minWidth, maxWidth);
        int minH = Math.min(minHeight, maxHeight);

        int width = start.width();
        int height = start.height();
        if (resizeRight) {
            width = clamp(width + dx, minW, maxWidth);
        } else if (resizeLeft) {
            width = clamp(width - dx, minW, maxWidth);
        }
        if (resizeBottom) {
            height = clamp(height + dy, minH, maxHeight);
        } else if (resizeTop) {
            height = clamp(height - dy, minH, maxHeight);
        }
        if (aspect > 0f) {
            if (vertical && !horizontal) {
                width = clamp(Math.round(height * aspect), minW, maxWidth);
                height = Math.max(1, Math.min(Math.round(width / aspect), maxHeight));
            } else {
                height = clamp(Math.round(width / aspect), minH, maxHeight);
                width = Math.max(1, Math.min(Math.round(height * aspect), maxWidth));
            }
        }
        int left = resizeLeft ? start.right - width : start.left;
        int top = resizeTop ? start.bottom - height : start.top;
        return new VirtualWindowBounds(left, top,
                left + Math.max(1, width), top + Math.max(1, height));
    }

    /** Full working area, inset so the window frame stays clear of the screen edge. */
    public static VirtualWindowBounds maximize(int areaWidth, int areaHeight, int inset) {
        return maximize(areaWidth, areaHeight, inset, 0f);
    }

    /**
     * Maximises inside the working area while keeping the locked aspect ratio: the
     * rectangle grows until at least one pair of edges touches the area bounds (so there
     * is no gap there) and centres itself in the leftover space. A non-positive aspect
     * fills the whole area.
     */
    public static VirtualWindowBounds maximize(int areaWidth, int areaHeight, int inset,
                                               float aspect) {
        VirtualWindowBounds full = maximizeUnconstrained(areaWidth, areaHeight, inset);
        if (aspect <= 0f) {
            return full;
        }
        int availableWidth = Math.max(1, full.width());
        int availableHeight = Math.max(1, full.height());
        int width = availableWidth;
        int height = Math.max(1, Math.round(width / aspect));
        if (height > availableHeight) {
            height = availableHeight;
            width = Math.max(1, Math.round(height * aspect));
        }
        int left = full.left + Math.max(0, (availableWidth - width) / 2);
        int top = full.top + Math.max(0, (availableHeight - height) / 2);
        return new VirtualWindowBounds(left, top, left + width, top + height);
    }

    private static VirtualWindowBounds maximizeUnconstrained(int areaWidth, int areaHeight,
                                                             int inset) {
        int safeInset = Math.max(0, inset);
        int left = Math.min(safeInset, Math.max(0, areaWidth / 2 - 1));
        int top = Math.min(safeInset, Math.max(0, areaHeight / 2 - 1));
        return new VirtualWindowBounds(left, top,
                Math.max(left + 1, areaWidth - safeInset),
                Math.max(top + 1, areaHeight - safeInset));
    }

    /**
     * Rotates the window by exchanging its width and height around its centre. The size
     * is scaled evenly when the swap drops below the minimum window size or no longer
     * fits the area in either direction, so the window's aspect is always preserved,
     * and the result is kept inside the area.
     */
    public static VirtualWindowBounds rotate(VirtualWindowBounds bounds,
                                             int areaWidth, int areaHeight,
                                             int minWidth, int minHeight) {
        int areaW = Math.max(1, areaWidth);
        int areaH = Math.max(1, areaHeight);
        int width = Math.max(1, bounds.height());
        int height = Math.max(1, bounds.width());
        int minW = Math.min(Math.max(1, minWidth), areaW);
        int minH = Math.min(Math.max(1, minHeight), areaH);
        float grow = Math.max(1f, Math.max(minW / (float) width, minH / (float) height));
        if (grow > 1f) {
            width = Math.max(1, Math.round(width * grow));
            height = Math.max(1, Math.round(height * grow));
        }
        if (width > areaW || height > areaH) {
            float shrink = Math.min(areaW / (float) width, areaH / (float) height);
            width = Math.max(1, Math.min(areaW, Math.round(width * shrink)));
            height = Math.max(1, Math.min(areaH, Math.round(height * shrink)));
        }
        int left = clamp(bounds.centerX() - width / 2, 0, Math.max(0, areaW - width));
        int top = clamp(bounds.centerY() - height / 2, 0, Math.max(0, areaH - height));
        return new VirtualWindowBounds(left, top, left + width, top + height);
    }

    /** Screen edge the minimised chip should dock to, based on the window centre. */
    public static int nearestEdge(VirtualWindowBounds bounds, int areaWidth) {
        return bounds.centerX() <= areaWidth / 2 ? EDGE_LEFT : EDGE_RIGHT;
    }

    /**
     * Bounds of the minimised unit (action icon + chip) for the given edge. A negative
     * {@code xRatio} docks the unit to {@code edge}; otherwise the unit centre follows
     * {@code xRatio} while dragging.
     */
    public static VirtualWindowBounds minimizedUnitBounds(int edge, float xRatio, int centerY,
                                                          int unitWidth, int unitHeight,
                                                          int areaWidth, int areaHeight,
                                                          int margin) {
        int width = Math.max(1, unitWidth);
        int height = Math.max(1, unitHeight);
        int safeMargin = Math.max(0, margin);
        int top = clamp(centerY - height / 2, safeMargin,
                Math.max(safeMargin, areaHeight - height - safeMargin));
        int centerX = xRatio < 0f
                ? (edge == EDGE_LEFT ? safeMargin + width / 2
                : areaWidth - width / 2 - safeMargin)
                : Math.round(xRatio * areaWidth);
        int left = clamp(centerX - width / 2, safeMargin,
                Math.max(safeMargin, areaWidth - width - safeMargin));
        return new VirtualWindowBounds(left, top, left + width, top + height);
    }

    private static int clamp(int value, int min, int max) {
        if (max < min) {
            return min;
        }
        return Math.max(min, Math.min(max, value));
    }
}
