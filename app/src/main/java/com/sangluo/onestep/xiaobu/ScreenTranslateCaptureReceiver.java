package com.sangluo.onestep.xiaobu;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Receives the translate app's first-capture notice so the floating ball can return early. */
public final class ScreenTranslateCaptureReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null
                || !ScreenTranslateRefresh.ACTION_CAPTURED.equals(intent.getAction())) {
            return;
        }
        ScreenTranslateRefresh.notifyCaptureDone();
    }
}
