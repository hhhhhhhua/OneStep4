package com.sangluo.onestep.ui.virtualwindow;

import android.view.View;

import com.sangluo.onestep.RootVirtualDisplayHost;
import com.sangluo.onestep.model.LauncherApp;

/**
 * Root virtual-display backed content: the app runs on its own trusted virtual display that
 * is rendered into the host {@link android.view.SurfaceView}, which sits inside the floating
 * window. The display follows the window size through {@link #onBoundsChanged()}.
 */
public final class VirtualDisplayContent implements VirtualWindowContent {
    private final RootVirtualDisplayHost host;
    private final Runnable onReleased;

    public VirtualDisplayContent(RootVirtualDisplayHost host, Runnable onReleased) {
        this.host = host;
        this.onReleased = onReleased;
    }

    @Override
    public boolean isAvailable() {
        return host.isAvailable();
    }

    @Override
    public View getView() {
        return host.getView();
    }

    @Override
    public boolean start(LauncherApp app) {
        return host.start(app);
    }

    @Override
    public boolean restart() {
        return host.restartHostedApp();
    }

    @Override
    public void sendBack() {
        host.sendBack();
    }

    @Override
    public void setDensityDpi(int densityDpi) {
        host.setFloatingDensityDpi(densityDpi);
    }

    @Override
    public void setFixedContentSize(int width, int height) {
        host.setFixedDisplaySize(width, height);
    }

    @Override
    public int getDensityDpi() {
        return host.getDensityDpi();
    }

    @Override
    public void setContentRotation(int rotation) {
        host.setContentRotation(rotation);
    }

    @Override
    public void onBoundsChanged() {
        host.refreshContainerSize(true);
    }

    @Override
    public void onBoundsChangeStarted() {
        // Keep the current virtual display while the finger is down: the surface is only
        // scaled by the compositor, so the frame tracks the finger without re-rendering.
        host.suspendContainerResize(true);
    }

    @Override
    public void onBoundsChangeFinished() {
        host.suspendContainerResize(false);
        host.refreshContainerSize(true);
    }

    @Override
    public void release() {
        host.release();
        if (onReleased != null) {
            onReleased.run();
        }
    }

    /**
     * Removes the hosted task, force-stops the app (per the dismissal policy), releases
     * the display and then reports. Used when the floating window is closed outright.
     */
    public void closeTaskAndKill(LauncherApp app, Runnable onClosed) {
        Runnable finish = () -> {
            host.release();
            if (onReleased != null) {
                onReleased.run();
            }
            if (onClosed != null) {
                onClosed.run();
            }
        };
        try {
            host.closeApp(app, finish);
        } catch (RuntimeException e) {
            finish.run();
        }
    }

    /**
     * Removes the hosted task (without force-stopping the process), releases the display
     * and then reports, so the same app can be re-hosted in another slot or window.
     */
    public void closeTaskAndRelease(LauncherApp app, Runnable onClosed) {
        Runnable finish = () -> {
            host.release();
            if (onReleased != null) {
                onReleased.run();
            }
            if (onClosed != null) {
                onClosed.run();
            }
        };
        try {
            host.closeAppKeepingProcess(app, finish);
        } catch (RuntimeException e) {
            finish.run();
        }
    }

    @Override
    public String getUnavailableReason() {
        return host.getUnavailableReason();
    }
}
