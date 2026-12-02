package com.sangluo.onestep.ui.settings;

/**
 * One-shot bridge between the privileged key monitor and the shortcut editor: while a
 * shortcut editor is open, the next key press is delivered here instead of running a
 * binding. The monitor callback and the editor both live in the app process.
 */
public final class ShortcutKeyCapture {
    public interface Listener {
        void onKeyCaptured(String keySpec);
    }

    private static volatile Listener listener;

    private ShortcutKeyCapture() {
    }

    public static void begin(Listener target) {
        listener = target;
    }

    public static void end() {
        listener = null;
    }

    public static boolean isCapturing() {
        return listener != null;
    }

    /** Returns true when the key was consumed by the open editor. */
    public static boolean dispatch(String keySpec) {
        Listener target = listener;
        if (target == null) {
            return false;
        }
        target.onKeyCaptured(keySpec);
        return true;
    }
}
