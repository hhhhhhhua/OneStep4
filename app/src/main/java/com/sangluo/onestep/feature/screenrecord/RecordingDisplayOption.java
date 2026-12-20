package com.sangluo.onestep.feature.screenrecord;

import android.graphics.drawable.Drawable;

/** One selectable display entry in the screen-recording display picker. */
public final class RecordingDisplayOption {
    public final int displayId;
    public final String label;
    public final String detail;
    public final Drawable icon;

    public RecordingDisplayOption(int displayId, String label, String detail,
                                  Drawable icon) {
        this.displayId = displayId;
        this.label = label == null ? "" : label;
        this.detail = detail == null ? "" : detail;
        this.icon = icon;
    }
}
