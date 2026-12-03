package com.sangluo.onestep.ui.virtualwindow;

import android.content.Context;
import android.view.View;

import com.sangluo.onestep.feature.embedding.HiddenActivityViewHost;
import com.sangluo.onestep.model.LauncherApp;

/**
 * ActivityView-backed content: the system embeds the app's task inside a plain View,
 * which is exactly what a freely resizable window needs. It is independent of the
 * slot virtual displays used by the main panes.
 */
public final class ActivityViewContent implements VirtualWindowContent {
    private final HiddenActivityViewHost host;

    public ActivityViewContent(Context context) {
        this.host = new HiddenActivityViewHost(
                context, () -> true, (app, onClosed) -> onClosed.run());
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
    public void sendBack() {
        host.sendBack();
    }

    @Override
    public void release() {
        host.release();
    }

    @Override
    public String getUnavailableReason() {
        return host.getUnavailableReason();
    }
}
