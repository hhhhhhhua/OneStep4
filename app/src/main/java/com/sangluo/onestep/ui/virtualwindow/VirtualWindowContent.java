package com.sangluo.onestep.ui.virtualwindow;

import android.view.View;

import com.sangluo.onestep.model.LauncherApp;

/** Backend that renders one app inside a {@link VirtualWindowView}. */
public interface VirtualWindowContent {
    boolean isAvailable();

    View getView();

    boolean start(LauncherApp app);

    void sendBack();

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
