package com.sangluo.onestep.data.settings;

/** OneStep abilities that can be triggered by a keyboard shortcut. */
public enum KeyShortcutAction {
    TOGGLE_ONE_STEP("进入/退出 OneStep"),
    NOTIFICATIONS("通知"),
    TASK_MANAGER("任务管理"),
    KILL_APP("杀死应用"),
    BACKGROUND_APP("放入后台"),
    SCREEN_OCR("识屏"),
    SCREENSHOT("截图"),
    SCREEN_RECORD("录屏"),
    BACK("返回"),
    MUTE("静音"),
    SCREEN_POWER("手机息屏/亮屏"),
    TOGGLE_SHORTCUTS("禁用/启用快捷键"),
    BIND_DEVICE("绑定/解绑外设到主 slot"),
    WINDOW_MAIN_SLOT("主 slot 窗口化运行"),
    TOGGLE_NOTE("打开/小化记笔记"),
    SCREEN_TRANSLATE("翻译"),
    TOGGLE_WINDOW_LAUNCH("开启/关闭小窗启动"),
    WINDOW_SWITCHER("小窗切换"),
    LAYOUT_HOME("高效布局首页"),
    LAYOUT_EDITOR("新建/编辑高效布局");

    public final String label;

    KeyShortcutAction(String label) {
        this.label = label;
    }

    public static KeyShortcutAction fromId(String id) {
        if (id == null) {
            return null;
        }
        // Legacy bindings from the split enter/exit actions.
        if ("ENTER_ONE_STEP".equals(id) || "EXIT_ONE_STEP".equals(id)) {
            return TOGGLE_ONE_STEP;
        }
        try {
            return valueOf(id);
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }
}
