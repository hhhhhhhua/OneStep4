package com.sangluo.onestep;

/** Keeps phones at a stable logical width while adapting panes on large screens. */
public final class VirtualDisplayDensityPolicy {
    private static final int MIN_PHONE_DENSITY_DPI = 120;
    private static final int MIN_DENSITY_DPI = 300;
    private static final int MIN_FLOATING_DENSITY_DPI = 72;
    /** Range offered by the floating window title-bar DPI slider. */
    public static final int MIN_WINDOW_DENSITY_DPI = 100;
    public static final int MAX_WINDOW_DENSITY_DPI = 600;
    private static final int PHONE_LOGICAL_WIDTH_DP = 393;
    private static final int TABLET_MIN_LOGICAL_SHORT_EDGE_DP = 600;
    private static final int TABLET_TARGET_LOGICAL_SHORT_EDGE_DP = 800;

    private VirtualDisplayDensityPolicy() {
    }

    public static int calculateDensityDpi(
            int referenceWidth, int referenceHeight,
            int virtualWidth, int virtualHeight,
            int hostDensityDpi, boolean largeScreenDevice, boolean useTabletDensity) {
        if (!largeScreenDevice) {
            return Math.max(MIN_PHONE_DENSITY_DPI,
                    Math.round(virtualWidth * 160f / PHONE_LOGICAL_WIDTH_DP));
        }

        float qualityScale = Math.min(
                virtualWidth / (float) Math.max(1, referenceWidth),
                virtualHeight / (float) Math.max(1, referenceHeight));
        int scaledHostDensityDpi = Math.max(MIN_DENSITY_DPI,
                Math.round(Math.max(MIN_DENSITY_DPI, hostDensityDpi) * qualityScale));
        if (!useTabletDensity) {
            return scaledHostDensityDpi;
        }

        int virtualShortEdge = Math.min(virtualWidth, virtualHeight);
        int maxTabletDensityDpi = Math.max(MIN_DENSITY_DPI,
                (int) Math.floor(virtualShortEdge * 160f
                        / TABLET_MIN_LOGICAL_SHORT_EDGE_DP));
        return Math.min(scaledHostDensityDpi, maxTabletDensityDpi);
    }

    /**
     * Density for the floating window's virtual display: the configured "设置dpi" is used
     * as-is, so text stays exactly as large as full-screen no matter how small the window
     * is. The window shows a smaller logical viewport and the hosted app reflows into it.
     */
    public static int calculateFloatingDensityDpi(int screenDensityDpi) {
        return Math.max(MIN_FLOATING_DENSITY_DPI, screenDensityDpi);
    }

    /** Clamps a per-window DPI override to the range the slider offers. */
    public static int clampWindowDensityDpi(int densityDpi) {
        return Math.max(MIN_WINDOW_DENSITY_DPI,
                Math.min(MAX_WINDOW_DENSITY_DPI, densityDpi));
    }

    public static float calculateTabletPixelScale(
            int virtualWidth, int virtualHeight,
            int densityDpi, boolean useTabletDensity) {
        if (!useTabletDensity) {
            return 1f;
        }
        int virtualShortEdge = Math.min(virtualWidth, virtualHeight);
        float logicalShortEdgeDp = virtualShortEdge * 160f
                / Math.max(MIN_DENSITY_DPI, densityDpi);
        return Math.max(1f, TABLET_TARGET_LOGICAL_SHORT_EDGE_DP
                / Math.max(1f, logicalShortEdgeDp));
    }
}
