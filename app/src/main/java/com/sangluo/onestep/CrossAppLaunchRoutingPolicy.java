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
    /** Internal marker: let the original launch run, then relocate its new task. */
    public static final String EXTRA_PRESERVE_CALLER_ALLOW =
            "onestep.cross_app.preserve_caller_allow";
    /** Internal routed-intent extra telling a host to adopt an already running task. */
    public static final String EXTRA_ADOPT_EXISTING_TASK =
            "onestep.cross_app.adopt_existing_task";
    /**
     * Internal routed-intent extra: when adopting fails, fall back to a fresh launch.
     * Used for reopening apps that may only have a stale recent-task entry.
     */
    public static final String EXTRA_ADOPT_FALLBACK_LAUNCH =
            "onestep.cross_app.adopt_fallback_launch";
    private CrossAppLaunchRoutingPolicy() {
    }

    static boolean shouldBypassHomeLaunch(
            String action, boolean hasHomeCategory, boolean hasSecondaryHomeCategory) {
        return Intent.ACTION_MAIN.equals(action)
                && (hasHomeCategory || hasSecondaryHomeCategory);
    }

    /**
     * Anland (Droidspaces' Wayland display companion) chooses its per-container display
     * socket from the real launching process. Let Droidspaces launch it directly instead
     * of aborting and relaunching as shell, otherwise Anland connects to the fallback
     * display_daemon socket and stays black.
     */
    static boolean shouldPreserveCallerLaunch(String sourcePackage, String targetPackage) {
        return "com.droidspaces.app".equals(sourcePackage)
                && "com.anland.consumer".equals(targetPackage);
    }

    /**
     * Target packages whose tasks must not survive a OneStep session: after OneStep is
     * closed such a task stays on the default display and would capture the next launch
     * there instead of opening on the caller's slot display.
     */
    static String[] preservedCallerTargetPackages() {
        return new String[] {"com.anland.consumer"};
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
