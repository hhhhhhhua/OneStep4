package com.sangluo.onestep.data.settings;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Persists keyboard shortcut bindings. The first launch seeds the default bindings below,
 * so the shortcuts exist even before the user configures anything.
 */
public final class KeyShortcutStore {
    private static final String PREFS_NAME = "onestep_key_shortcuts";
    private static final String PREF_BINDINGS = "bindings";
    private static final String PREF_SHORTCUTS_ENABLED = "shortcuts_enabled";
    private static final String PREF_TOGGLE_KEY_MIGRATED = "toggle_key_migrated";
    private static final String PREF_FLOATING_WINDOW_KEYS_MIGRATED = "floating_window_keys_migrated";
    private static final String PREF_TRANSLATE_KEY_MIGRATED = "translate_key_migrated";
    private static final String PREF_WINDOW_LAUNCH_KEY_MIGRATED = "window_launch_key_migrated";
    private static final String PREF_WINDOW_SWITCHER_KEY_MIGRATED =
            "window_switcher_key_migrated";
    private static final String PREF_LAYOUT_KEYS_MIGRATED = "layout_keys_migrated";
    private static final String PREF_SCREEN_RECORD_KEY_MIGRATED =
            "screen_record_key_migrated";

    private final SharedPreferences preferences;

    public KeyShortcutStore(Context context) {
        preferences = context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    public List<KeyShortcut> load() {
        String raw = preferences.getString(PREF_BINDINGS, null);
        if (raw == null) {
            List<KeyShortcut> defaults = createDefaultShortcuts();
            save(defaults);
            return defaults;
        }
        List<KeyShortcut> shortcuts = new ArrayList<>();
        try {
            JSONArray array = new JSONArray(raw);
            for (int i = 0; i < array.length(); i++) {
                JSONObject item = array.optJSONObject(i);
                if (item == null) {
                    continue;
                }
                KeyShortcut shortcut = new KeyShortcut(item.optString("key", ""),
                        KeyShortcutAction.fromId(item.optString("action", "")));
                if (shortcut.isValid()) {
                    shortcuts.add(shortcut);
                }
            }
        } catch (Exception ignored) {
            shortcuts.clear();
        }
        migrateToggleShortcut(shortcuts);
        migrateFloatingWindowShortcuts(shortcuts);
        migrateTranslateShortcut(shortcuts);
        migrateWindowLaunchShortcut(shortcuts);
        migrateWindowSwitcherShortcut(shortcuts);
        migrateLayoutShortcuts(shortcuts);
        migrateScreenRecordShortcut(shortcuts);
        return shortcuts;
    }

    /**
     * Older installs saved their list before the 禁用/启用快捷键 binding existed; add the
     * default RCTRL+F1 once so the toggle is available immediately after upgrading.
     */
    private void migrateToggleShortcut(List<KeyShortcut> shortcuts) {
        if (preferences.getBoolean(PREF_TOGGLE_KEY_MIGRATED, false)) {
            return;
        }
        boolean hasToggle = false;
        boolean keyTaken = false;
        for (KeyShortcut shortcut : shortcuts) {
            if (shortcut.action == KeyShortcutAction.TOGGLE_SHORTCUTS) {
                hasToggle = true;
            }
            if ("RCTRL+KEY_F1".equals(shortcut.keySpec)) {
                keyTaken = true;
            }
        }
        if (!hasToggle && !keyTaken) {
            shortcuts.add(Math.min(1, shortcuts.size()),
                    new KeyShortcut("RCTRL+KEY_F1", KeyShortcutAction.TOGGLE_SHORTCUTS));
            save(shortcuts);
        }
        preferences.edit().putBoolean(PREF_TOGGLE_KEY_MIGRATED, true).apply();
    }

    /**
     * Existing installs saved their bindings before the floating-window actions existed;
     * add the default RCTRL+W / RCTRL+ENTER bindings once so the shortcuts work right after
     * upgrading. A binding the user already assigned is never overwritten.
     */
    private void migrateFloatingWindowShortcuts(List<KeyShortcut> shortcuts) {
        if (preferences.getBoolean(PREF_FLOATING_WINDOW_KEYS_MIGRATED, false)) {
            return;
        }
        boolean changed = addMissingShortcut(shortcuts,
                KeyShortcutAction.WINDOW_MAIN_SLOT, "RCTRL+KEY_W");
        changed |= addMissingShortcut(shortcuts,
                KeyShortcutAction.TOGGLE_NOTE, "RCTRL+KEY_ENTER");
        if (changed) {
            save(shortcuts);
        }
        preferences.edit().putBoolean(PREF_FLOATING_WINDOW_KEYS_MIGRATED, true).apply();
    }

    /**
     * Existing installs saved their bindings before the 翻译 shortcut existed; add the
     * default RCTRL+= binding once so screen translation is reachable right after upgrading.
     */
    private void migrateTranslateShortcut(List<KeyShortcut> shortcuts) {
        if (preferences.getBoolean(PREF_TRANSLATE_KEY_MIGRATED, false)) {
            return;
        }
        if (addMissingShortcut(shortcuts,
                KeyShortcutAction.SCREEN_TRANSLATE, "RCTRL+KEY_EQUAL")) {
            save(shortcuts);
        }
        preferences.edit().putBoolean(PREF_TRANSLATE_KEY_MIGRATED, true).apply();
    }

    /**
     * Existing installs saved their bindings before the 小窗启动 shortcut existed; add the
     * default RightCtrl+- binding once so it works right after upgrading.
     */
    private void migrateWindowLaunchShortcut(List<KeyShortcut> shortcuts) {
        if (preferences.getBoolean(PREF_WINDOW_LAUNCH_KEY_MIGRATED, false)) {
            return;
        }
        if (addMissingShortcut(shortcuts,
                KeyShortcutAction.TOGGLE_WINDOW_LAUNCH, "RCTRL+KEY_MINUS")) {
            save(shortcuts);
        }
        preferences.edit().putBoolean(PREF_WINDOW_LAUNCH_KEY_MIGRATED, true).apply();
    }

    /**
     * Existing installs saved their bindings before the 小窗切换 shortcut existed; add the
     * default Alt+Tab binding once so the switcher works right after upgrading.
     */
    private void migrateWindowSwitcherShortcut(List<KeyShortcut> shortcuts) {
        if (preferences.getBoolean(PREF_WINDOW_SWITCHER_KEY_MIGRATED, false)) {
            return;
        }
        if (addMissingShortcut(shortcuts,
                KeyShortcutAction.WINDOW_SWITCHER, "LALT+KEY_TAB")) {
            save(shortcuts);
        }
        preferences.edit().putBoolean(PREF_WINDOW_SWITCHER_KEY_MIGRATED, true).apply();
    }

    /**
     * Existing installs gain the 高效布局 defaults: RightCtrl+Tab opens the layout home,
     * RightCtrl+Shift+Tab opens a fresh editor.
     */
    private void migrateLayoutShortcuts(List<KeyShortcut> shortcuts) {
        if (preferences.getBoolean(PREF_LAYOUT_KEYS_MIGRATED, false)) {
            return;
        }
        boolean changed = addMissingShortcut(shortcuts,
                KeyShortcutAction.LAYOUT_HOME, "RCTRL+KEY_TAB");
        changed |= addMissingShortcut(shortcuts,
                KeyShortcutAction.LAYOUT_EDITOR, "RCTRL+RSHIFT+KEY_TAB");
        if (changed) {
            save(shortcuts);
        }
        preferences.edit().putBoolean(PREF_LAYOUT_KEYS_MIGRATED, true).apply();
    }

    /** Existing installs gain the 录屏 default RightCtrl+0 binding once. */
    private void migrateScreenRecordShortcut(List<KeyShortcut> shortcuts) {
        if (preferences.getBoolean(PREF_SCREEN_RECORD_KEY_MIGRATED, false)) {
            return;
        }
        if (addMissingShortcut(shortcuts,
                KeyShortcutAction.SCREEN_RECORD, "RCTRL+KEY_0")) {
            save(shortcuts);
        }
        preferences.edit().putBoolean(PREF_SCREEN_RECORD_KEY_MIGRATED, true).apply();
    }

    private static boolean addMissingShortcut(List<KeyShortcut> shortcuts,
                                              KeyShortcutAction action, String keySpec) {
        boolean hasAction = false;
        boolean keyTaken = false;
        for (KeyShortcut shortcut : shortcuts) {
            if (shortcut.action == action) {
                hasAction = true;
            }
            if (keySpec.equals(shortcut.keySpec)) {
                keyTaken = true;
            }
        }
        if (hasAction || keyTaken) {
            return false;
        }
        shortcuts.add(new KeyShortcut(keySpec, action));
        return true;
    }

    /** Factory bindings, present when nothing has been configured yet. */
    private static List<KeyShortcut> createDefaultShortcuts() {
        List<KeyShortcut> defaults = new ArrayList<>();
        defaults.add(new KeyShortcut("KEY_F1", KeyShortcutAction.BIND_DEVICE));
        defaults.add(new KeyShortcut("RCTRL+KEY_F1", KeyShortcutAction.TOGGLE_SHORTCUTS));
        defaults.add(new KeyShortcut("RCTRL+KEY_T", KeyShortcutAction.NOTIFICATIONS));
        defaults.add(new KeyShortcut("RCTRL+KEY_P", KeyShortcutAction.TASK_MANAGER));
        defaults.add(new KeyShortcut("RCTRL+KEY_K", KeyShortcutAction.KILL_APP));
        defaults.add(new KeyShortcut("RCTRL+KEY_LEFTBRACE", KeyShortcutAction.SCREEN_OCR));
        defaults.add(new KeyShortcut("RCTRL+KEY_M", KeyShortcutAction.BACKGROUND_APP));
        defaults.add(new KeyShortcut("RCTRL+KEY_RIGHTBRACE", KeyShortcutAction.SCREENSHOT));
        defaults.add(new KeyShortcut("RCTRL+KEY_0", KeyShortcutAction.SCREEN_RECORD));
        defaults.add(new KeyShortcut("RCTRL+KEY_BACKSLASH", KeyShortcutAction.MUTE));
        defaults.add(new KeyShortcut("RCTRL+KEY_F3", KeyShortcutAction.SCREEN_POWER));
        defaults.add(new KeyShortcut("RCTRL+KEY_BACKSPACE", KeyShortcutAction.BACK));
        defaults.add(new KeyShortcut("RCTRL+KEY_W", KeyShortcutAction.WINDOW_MAIN_SLOT));
        defaults.add(new KeyShortcut("RCTRL+KEY_ENTER", KeyShortcutAction.TOGGLE_NOTE));
        defaults.add(new KeyShortcut("RCTRL+KEY_EQUAL", KeyShortcutAction.SCREEN_TRANSLATE));
        defaults.add(new KeyShortcut("RCTRL+KEY_MINUS", KeyShortcutAction.TOGGLE_WINDOW_LAUNCH));
        defaults.add(new KeyShortcut("LALT+KEY_TAB", KeyShortcutAction.WINDOW_SWITCHER));
        defaults.add(new KeyShortcut("RCTRL+KEY_TAB", KeyShortcutAction.LAYOUT_HOME));
        defaults.add(new KeyShortcut("RCTRL+RSHIFT+KEY_TAB",
                KeyShortcutAction.LAYOUT_EDITOR));
        return defaults;
    }

    public void save(List<KeyShortcut> shortcuts) {
        JSONArray array = new JSONArray();
        if (shortcuts != null) {
            for (KeyShortcut shortcut : shortcuts) {
                if (shortcut == null || !shortcut.isValid()) {
                    continue;
                }
                JSONObject item = new JSONObject();
                try {
                    item.put("key", shortcut.keySpec);
                    item.put("action", shortcut.action.name());
                    array.put(item);
                } catch (Exception ignored) {
                }
            }
        }
        preferences.edit().putString(PREF_BINDINGS, array.toString()).apply();
    }

    /** Whether the non-toggle shortcuts are currently active. */
    public boolean areShortcutsEnabled() {
        return preferences.getBoolean(PREF_SHORTCUTS_ENABLED, true);
    }

    public void setShortcutsEnabled(boolean enabled) {
        preferences.edit().putBoolean(PREF_SHORTCUTS_ENABLED, enabled).apply();
    }

    public KeyShortcutAction findAction(String keySpec) {
        String normalized = KeyShortcut.normalizeKey(keySpec);
        if (normalized.isEmpty()) {
            return null;
        }
        List<KeyShortcut> shortcuts = load();
        for (KeyShortcut shortcut : shortcuts) {
            if (normalized.equals(shortcut.keySpec)) {
                return shortcut.action;
            }
        }
        String alias = aliasKeySpec(normalized);
        if (!alias.equals(normalized)) {
            for (KeyShortcut shortcut : shortcuts) {
                if (alias.equals(shortcut.keySpec)) {
                    return shortcut.action;
                }
            }
        }
        return null;
    }

    /**
     * Folds the different ways of pressing the "+" key onto the main =/+ key: a numeric
     * keypad plus (KEY_KPPLUS) and Shift+= (KEY_EQUAL with Shift held) are the same key
     * to the user, so a binding on one should fire for all of them.
     */
    private static String aliasKeySpec(String normalized) {
        if (normalized.endsWith("KEY_KPPLUS") || normalized.endsWith("KEY_PLUS")) {
            return normalized.substring(0, normalized.lastIndexOf("KEY_")) + "KEY_EQUAL";
        }
        if (normalized.endsWith("KEY_EQUAL")) {
            return normalized.replace("LSHIFT+", "").replace("RSHIFT+", "");
        }
        return normalized;
    }

    /** Index of an existing binding for the key, ignoring one row while editing it. */
    public int indexOfKey(String keySpec, int excludingIndex) {
        String normalized = KeyShortcut.normalizeKey(keySpec);
        if (normalized.isEmpty()) {
            return -1;
        }
        List<KeyShortcut> shortcuts = load();
        for (int i = 0; i < shortcuts.size(); i++) {
            if (i != excludingIndex && normalized.equals(shortcuts.get(i).keySpec)) {
                return i;
            }
        }
        return -1;
    }

    public List<KeyShortcut> snapshot() {
        return Collections.unmodifiableList(load());
    }
}
