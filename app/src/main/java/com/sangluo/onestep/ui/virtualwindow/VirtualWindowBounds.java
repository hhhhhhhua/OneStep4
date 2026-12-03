package com.sangluo.onestep.ui.virtualwindow;

/** Immutable integer window rectangle used by {@link VirtualWindowGeometryPolicy}. */
public final class VirtualWindowBounds {
    public final int left;
    public final int top;
    public final int right;
    public final int bottom;

    public VirtualWindowBounds(int left, int top, int right, int bottom) {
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

    public int centerX() {
        return (left + right) / 2;
    }

    public int centerY() {
        return (top + bottom) / 2;
    }

    public VirtualWindowBounds offsetBy(int dx, int dy) {
        return new VirtualWindowBounds(left + dx, top + dy, right + dx, bottom + dy);
    }

    public VirtualWindowBounds withLeft(int newLeft) {
        return new VirtualWindowBounds(newLeft, top, newLeft + width(), bottom);
    }

    public VirtualWindowBounds withTop(int newTop) {
        return new VirtualWindowBounds(left, newTop, right, newTop + height());
    }

    public VirtualWindowBounds withWidth(int newWidth) {
        return new VirtualWindowBounds(left, top, left + newWidth, bottom);
    }

    public VirtualWindowBounds withHeight(int newHeight) {
        return new VirtualWindowBounds(left, top, right, top + newHeight);
    }

    @Override
    public String toString() {
        return "[" + left + "," + top + "][" + right + "," + bottom + "]";
    }
}
