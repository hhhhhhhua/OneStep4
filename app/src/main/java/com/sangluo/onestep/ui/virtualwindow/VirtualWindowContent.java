package com.sangluo.onestep.ui.virtualwindow;

import android.view.View;

import com.sangluo.onestep.model.LauncherApp;

/** Backend that renders one app inside a {@link VirtualWindowView}. */
public interface VirtualWindowContent {
    boolean isAvailable();

    View getView();

    boolean start(LauncherApp app);

    /** Restarts the currently hosted app inside this backend. */
    default boolean restart() {
        return false;
    }

    void sendBack();

    /** Overrides the virtual-display density; 0 restores the backend default. */
    default void setDensityDpi(int densityDpi) {
    }

    /**
     * Pins the backend's actual display resolution for a layout editor window while the
     * view itself is only scaled to the editor canvas.
     */
    default void setFixedContentSize(int width, int height) {
    }

    /** Current virtual-display density, or 0 when unknown. */
    default int getDensityDpi() {
        return 0;
    }

    /** Rotates the app content inside the unchanged window: 0, 1, 2, 3 (x90°). */
    default void setContentRotation(int rotation) {
    }

    /** The window frame changed; virtual-display backends resize their display here. */
    default void onBoundsChanged() {
    }

    /** A drag/resize gesture started: backends may defer expensive updates until it ends. */
    default void onBoundsChangeStarted() {
    }

    /** The gesture ended: apply the final frame to the content (rebuild/resize the display). */
    default void onBoundsChangeFinished() {
    }

    void release();

    String getUnavailableReason();
}
