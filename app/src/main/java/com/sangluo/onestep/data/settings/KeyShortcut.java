package com.sangluo.onestep.data.settings;

import android.text.TextUtils;

import java.util.Locale;

/** A single key or key combination bound to a OneStep action. */
public final class KeyShortcut {
    /** Canonical form, for example {@code KEY_F1} or {@code LCTRL+KEY_H}. */
    public final String keySpec;
    public final KeyShortcutAction action;

    public KeyShortcut(String keySpec, KeyShortcutAction action) {
        this.keySpec = normalizeKey(keySpec);
        this.action = action;
    }

    public boolean isValid() {
        return !TextUtils.isEmpty(keySpec) && action != null;
    }

    /**
     * Canonicalizes a key description: upper case, modifiers sorted as
     * LCTRL+RCTRL+LALT+RALT+LSHIFT+RSHIFT+LMETA+RMETA and exactly one base key.
     * Legacy CTRL/ALT/SHIFT/META tokens map to the left-hand modifiers. Returns an
     * empty string when the description is not usable.
     */
    public static String normalizeKey(String keySpec) {
        if (TextUtils.isEmpty(keySpec)) {
            return "";
        }
        boolean lctrl = false;
        boolean rctrl = false;
        boolean lalt = false;
        boolean ralt = false;
        boolean lshift = false;
        boolean rshift = false;
        boolean lmeta = false;
        boolean rmeta = false;
        String base = null;
        for (String part : keySpec.trim().toUpperCase(Locale.US).split("\\+")) {
            switch (part) {
                case "CTRL":
                case "LCTRL":
                    lctrl = true;
                    break;
                case "RCTRL":
                    rctrl = true;
                    break;
                case "ALT":
                case "LALT":
                    lalt = true;
                    break;
                case "RALT":
                    ralt = true;
                    break;
                case "SHIFT":
                case "LSHIFT":
                    lshift = true;
                    break;
                case "RSHIFT":
                    rshift = true;
                    break;
                case "META":
                case "WIN":
                case "LMETA":
                    lmeta = true;
                    break;
                case "RMETA":
                    rmeta = true;
                    break;
                default:
                    if (!TextUtils.isEmpty(part)) {
                        base = part;
                    }
                    break;
            }
        }
        if (TextUtils.isEmpty(base)) {
            return "";
        }
        StringBuilder normalized = new StringBuilder();
        if (lctrl) {
            normalized.append("LCTRL+");
        }
        if (rctrl) {
            normalized.append("RCTRL+");
        }
        if (lalt) {
            normalized.append("LALT+");
        }
        if (ralt) {
            normalized.append("RALT+");
        }
        if (lshift) {
            normalized.append("LSHIFT+");
        }
        if (rshift) {
            normalized.append("RSHIFT+");
        }
        if (lmeta) {
            normalized.append("LMETA+");
        }
        if (rmeta) {
            normalized.append("RMETA+");
        }
        return normalized.append(base).toString();
    }

    /** User-facing key text, for example {@code 左Ctrl + F1}. */
    public static String displayKey(String keySpec) {
        String normalized = normalizeKey(keySpec);
        if (TextUtils.isEmpty(normalized)) {
            return "未设置";
        }
        String[] parts = normalized.split("\\+");
        StringBuilder label = new StringBuilder();
        for (String part : parts) {
            if (label.length() > 0) {
                label.append(" + ");
            }
            switch (part) {
                case "LCTRL":
                    label.append("左Ctrl");
                    break;
                case "RCTRL":
                    label.append("右Ctrl");
                    break;
                case "LALT":
                    label.append("左Alt");
                    break;
                case "RALT":
                    label.append("右Alt");
                    break;
                case "LSHIFT":
                    label.append("左Shift");
                    break;
                case "RSHIFT":
                    label.append("右Shift");
                    break;
                case "LMETA":
                    label.append("左Win");
                    break;
                case "RMETA":
                    label.append("右Win");
                    break;
                default:
                    label.append(displayBaseKey(part));
                    break;
            }
        }
        return label.toString();
    }

    private static String displayBaseKey(String key) {
        switch (key) {
            case "KEY_ESC":
                return "Esc";
            case "KEY_ENTER":
                return "Enter";
            case "KEY_SPACE":
                return "Space";
            case "KEY_TAB":
                return "Tab";
            case "KEY_BACKSPACE":
                return "Backspace";
            case "KEY_DELETE":
                return "Delete";
            case "KEY_INSERT":
                return "Insert";
            case "KEY_HOME":
                return "Home";
            case "KEY_END":
                return "End";
            case "KEY_PAGEUP":
                return "PgUp";
            case "KEY_PAGEDOWN":
                return "PgDn";
            case "KEY_UP":
                return "↑";
            case "KEY_DOWN":
                return "↓";
            case "KEY_LEFT":
                return "←";
            case "KEY_RIGHT":
                return "→";
            case "KEY_CAPSLOCK":
                return "CapsLock";
            case "KEY_EQUAL":
                return "+";
            case "KEY_MINUS":
                return "-";
            case "KEY_LEFTMETA":
            case "KEY_RIGHTMETA":
                return "Win";
            default:
                return key.startsWith("KEY_") ? key.substring(4) : key;
        }
    }
}
