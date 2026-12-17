package com.sangluo.onestep.feature.embedding;

import android.content.pm.ActivityInfo;

/**
 * Carries an orientation request made by an app hosted on a virtual display from the
 * system_server hook to OneStep, so floating windows can react to in-app fullscreen or
 * exit-fullscreen buttons even though their display ignores application orientation
 * requests.
 */
public final class HostedOrientationRequest {
    public static final String ACTION =
            "com.sangluo.onestep.action.HOSTED_ORIENTATION_REQUEST";
    public static final String EXTRA_DISPLAY_ID =
            "com.sangluo.onestep.extra.HOSTED_DISPLAY_ID";
    public static final String EXTRA_REQUESTED_ORIENTATION =
            "com.sangluo.onestep.extra.HOSTED_REQUESTED_ORIENTATION";
    public static final String EXTRA_PACKAGE =
            "com.sangluo.onestep.extra.HOSTED_PACKAGE";

    public static final int KIND_NONE = 0;
    public static final int KIND_LANDSCAPE = 1;
    public static final int KIND_PORTRAIT = 2;
    public static final int KIND_EXIT_FULLSCREEN = 3;

    private HostedOrientationRequest() {
    }

    /** Maps an ActivityInfo requested orientation to how a floating window should respond. */
    public static int classify(int requestedOrientation) {
        switch (requestedOrientation) {
            case ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE:
            case ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE:
            case ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE:
            case ActivityInfo.SCREEN_ORIENTATION_USER_LANDSCAPE:
                return KIND_LANDSCAPE;
            case ActivityInfo.SCREEN_ORIENTATION_PORTRAIT:
            case ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT:
            case ActivityInfo.SCREEN_ORIENTATION_REVERSE_PORTRAIT:
            case ActivityInfo.SCREEN_ORIENTATION_USER_PORTRAIT:
                return KIND_PORTRAIT;
            case ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED:
            case ActivityInfo.SCREEN_ORIENTATION_SENSOR:
            case ActivityInfo.SCREEN_ORIENTATION_USER:
            case ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR:
            case ActivityInfo.SCREEN_ORIENTATION_FULL_USER:
            case ActivityInfo.SCREEN_ORIENTATION_NOSENSOR:
                return KIND_EXIT_FULLSCREEN;
            default:
                return KIND_NONE;
        }
    }
}
