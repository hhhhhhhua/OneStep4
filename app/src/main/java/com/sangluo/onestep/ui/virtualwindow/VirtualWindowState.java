package com.sangluo.onestep.ui.virtualwindow;

/** Persisted geometry and state of one floating window on one display. */
public final class VirtualWindowState {
    public static final int ASPECT_FREE = 0;
    public static final int ASPECT_16_9 = 1;
    public static final int ASPECT_4_3 = 2;
    public static final int ASPECT_16_10 = 3;

    public static final int EDGE_LEFT = 0;
    public static final int EDGE_RIGHT = 1;

    /** Window rectangle as fractions of the content area. */
    public float xRatio;
    public float yRatio;
    public float widthRatio;
    public float heightRatio;

    /** Selected aspect menu entry and orientation. */
    public int aspectIndex = ASPECT_FREE;
    public boolean landscape = true;
    /** App content rotation inside the unchanged window frame: 0/90/180/270. */
    public int contentRotation;

    public boolean maximized;
    public boolean minimized;

    /** Per-window virtual-display DPI override; 0 keeps the configured display DPI. */
    public int densityDpi;

    /** Where the minimised chip docks and its vertical position as a screen ratio. */
    public int dockedEdge = EDGE_RIGHT;
    public float dockedYRatio = 0.5f;
    /** Free horizontal chip centre as a screen ratio while dragging; negative docks to edge. */
    public float dockedXRatio = -1f;

    /** Geometry to restore from the maximised/minimised state. */
    public float restoreXRatio;
    public float restoreYRatio;
    public float restoreWidthRatio;
    public float restoreHeightRatio;
    public boolean restoreMaximized;

    public VirtualWindowState() {
    }

    public void setBoundsRatios(float xRatio, float yRatio, float widthRatio,
                                float heightRatio) {
        this.xRatio = xRatio;
        this.yRatio = yRatio;
        this.widthRatio = widthRatio;
        this.heightRatio = heightRatio;
    }

    public void captureRestore(VirtualWindowState other) {
        restoreXRatio = other.xRatio;
        restoreYRatio = other.yRatio;
        restoreWidthRatio = other.widthRatio;
        restoreHeightRatio = other.heightRatio;
        restoreMaximized = other.maximized;
    }

    public static int normalizeRotation(int rotation) {
        return ((rotation % 4) + 4) % 4;
    }

    public VirtualWindowState copy() {
        VirtualWindowState copy = new VirtualWindowState();
        copy.xRatio = xRatio;
        copy.yRatio = yRatio;
        copy.widthRatio = widthRatio;
        copy.heightRatio = heightRatio;
        copy.aspectIndex = aspectIndex;
        copy.landscape = landscape;
        copy.contentRotation = contentRotation;
        copy.maximized = maximized;
        copy.minimized = minimized;
        copy.densityDpi = densityDpi;
        copy.dockedEdge = dockedEdge;
        copy.dockedYRatio = dockedYRatio;
        copy.dockedXRatio = dockedXRatio;
        copy.restoreXRatio = restoreXRatio;
        copy.restoreYRatio = restoreYRatio;
        copy.restoreWidthRatio = restoreWidthRatio;
        copy.restoreHeightRatio = restoreHeightRatio;
        copy.restoreMaximized = restoreMaximized;
        return copy;
    }

    /** Label shown on the title-bar aspect button. */
    /** Copies every field of {@code other} into this state (restores a snapshot). */
    public void copyFrom(VirtualWindowState other) {
        if (other == null) {
            return;
        }
        xRatio = other.xRatio;
        yRatio = other.yRatio;
        widthRatio = other.widthRatio;
        heightRatio = other.heightRatio;
        aspectIndex = other.aspectIndex;
        landscape = other.landscape;
        contentRotation = other.contentRotation;
        maximized = other.maximized;
        minimized = other.minimized;
        densityDpi = other.densityDpi;
        dockedEdge = other.dockedEdge;
        dockedYRatio = other.dockedYRatio;
        dockedXRatio = other.dockedXRatio;
        restoreXRatio = other.restoreXRatio;
        restoreYRatio = other.restoreYRatio;
        restoreWidthRatio = other.restoreWidthRatio;
        restoreHeightRatio = other.restoreHeightRatio;
        restoreMaximized = other.restoreMaximized;
    }

    public String aspectLabel() {
        switch (aspectIndex) {
            case ASPECT_16_9:
                return landscape ? "16:9" : "9:16";
            case ASPECT_4_3:
                return landscape ? "4:3" : "3:4";
            case ASPECT_16_10:
                return landscape ? "16:10" : "10:16";
            default:
                return "自由";
        }
    }
}
