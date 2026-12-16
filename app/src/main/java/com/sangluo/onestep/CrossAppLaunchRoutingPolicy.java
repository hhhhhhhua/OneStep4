package com.sangluo.onestep;

import android.content.Intent;

/** Keeps common activity-result contracts attached to their original caller task. */
public final class CrossAppLaunchRoutingPolicy {
    /** Ephemeral launch-extra carrying the target profile id into the controller callback. */
    public static final String EXTRA_TARGET_USER = "onestep.cross_app.target_user";
    /**
     * Ephemeral launch-extra stamped by the system_server hook with the package that called
     * startActivityAsUser. The controller callback itself only receives the target package,
     * so without this an unrelated system-driven launch can be mistaken for a cross-app
     * launch from the active slot after any recent input.
     */
    public static final String EXTRA_CALLER_PACKAGE =
            "onestep.cross_app.caller_package";
    private CrossAppLaunchRoutingPolicy() {
    }

    static boolean shouldBypassHomeLaunch(
            String action, boolean hasHomeCategory, boolean hasSecondaryHomeCategory) {
        return Intent.ACTION_MAIN.equals(action)
                && (hasHomeCategory || hasSecondaryHomeCategory);
    }

    static boolean shouldPreserveCallerTask(String action, int flags) {
        if ((flags & Intent.FLAG_ACTIVITY_FORWARD_RESULT) != 0) {
            return true;
        }
        if (action == null) {
            return false;
        }
        switch (action) {
            case Intent.ACTION_GET_CONTENT:
            case Intent.ACTION_OPEN_DOCUMENT:
            case Intent.ACTION_CREATE_DOCUMENT:
            case Intent.ACTION_OPEN_DOCUMENT_TREE:
            case Intent.ACTION_PICK:
            case Intent.ACTION_PICK_ACTIVITY:
            case "android.provider.action.PICK_IMAGES":
            case "android.provider.action.PICK_IMAGES_MAX":
            case "android.media.action.IMAGE_CAPTURE":
            case "android.media.action.IMAGE_CAPTURE_SECURE":
            case "android.media.action.VIDEO_CAPTURE":
            case "android.provider.MediaStore.RECORD_SOUND":
            case "android.intent.action.RINGTONE_PICKER":
            case "android.speech.action.RECOGNIZE_SPEECH":
                return true;
            default:
                return false;
        }
    }
}
