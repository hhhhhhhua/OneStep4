package com.sangluo.onestep.ui.settings;

import com.sangluo.onestep.ui.widget.OneStepEditText;
import static android.content.Context.MODE_PRIVATE;
import static com.sangluo.onestep.data.settings.OneStepSettings.CORNER_TRIGGER_SENSITIVITY_MAX;
import static com.sangluo.onestep.data.settings.OneStepSettings.CORNER_TRIGGER_SENSITIVITY_MIN;
import static com.sangluo.onestep.data.settings.OneStepSettings.HDMI_DENSITY_DEFAULT;
import static com.sangluo.onestep.data.settings.OneStepSettings.HDMI_DENSITY_MAX;
import static com.sangluo.onestep.data.settings.OneStepSettings.HDMI_DENSITY_MIN;
import static com.sangluo.onestep.data.settings.OneStepSettings.DEFAULT_FLOATING_WINDOWS;
import static com.sangluo.onestep.data.settings.OneStepSettings.MAX_FLOATING_WINDOWS;
import static com.sangluo.onestep.data.settings.OneStepSettings.MIN_FLOATING_WINDOWS;
import static com.sangluo.onestep.data.settings.OneStepSettings.ONE_STEP_TRIGGER_AREA_SCALE_MAX;
import static com.sangluo.onestep.data.settings.OneStepSettings.ONE_STEP_TRIGGER_AREA_SCALE_MIN;
import static com.sangluo.onestep.data.settings.OneStepSettings.TOP_APP_ICON_SCALE_MAX;
import static com.sangluo.onestep.data.settings.OneStepSettings.TOP_APP_ICON_SCALE_MIN;
import static com.sangluo.onestep.data.settings.OneStepSettings.TOP_APP_STRIP_SPACING_SCALE_MAX;
import static com.sangluo.onestep.data.settings.OneStepSettings.TOP_APP_STRIP_SPACING_SCALE_MIN;
import static com.sangluo.onestep.data.settings.OneStepSettings.TOP_APP_STRIP_VERTICAL_PADDING_SCALE_MAX;
import static com.sangluo.onestep.data.settings.OneStepSettings.TOP_APP_STRIP_VERTICAL_PADDING_SCALE_MIN;
import static com.sangluo.onestep.data.settings.OneStepSettings.TOP_NAV_VERTICAL_MARGIN_SCALE_MAX;
import static com.sangluo.onestep.data.settings.OneStepSettings.TOP_NAV_VERTICAL_MARGIN_SCALE_MIN;
import static com.sangluo.onestep.data.settings.OneStepSettings.clamp;
import static com.sangluo.onestep.data.settings.OneStepSettings.sanitizeFloatingWindowCount;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ProviderInfo;
import android.content.pm.ResolveInfo;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.RemoteException;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.InputType;
import android.text.TextUtils;
import android.text.method.LinkMovementMethod;
import android.text.method.ScrollingMovementMethod;
import android.text.util.Linkify;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.Window;
import android.widget.ArrayAdapter;
import android.widget.CheckBox;
import android.widget.CheckedTextView;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.sangluo.onestep.IRootInputBridgeService;
import com.sangluo.onestep.ui.OneStepToast;
import com.sangluo.onestep.OneStepApplication;
import com.sangluo.onestep.R;
import com.sangluo.onestep.constant.CommonConstant;
import com.sangluo.onestep.feature.embedding.DefaultHomeRoutingPolicy;
import com.sangluo.onestep.hook.DisPlayStringConst;
import com.sangluo.onestep.data.settings.KeyShortcut;
import com.sangluo.onestep.data.settings.KeyShortcutAction;
import com.sangluo.onestep.data.settings.KeyShortcutStore;
import com.sangluo.onestep.model.LauncherApp;
import com.sangluo.onestep.system.root.ZygiskHookConfig;
import com.sangluo.onestep.ui.widget.AspectRatioImageView;
import com.sangluo.onestep.ui.widget.FixedViewportFrameLayout;
import com.sangluo.onestep.ui.window.OneStepWindowView;
import com.sangluo.onestep.utils.DeviceUtil;
import com.sangluo.onestep.utils.ShizukuServiceUtil;
import com.sangluo.onestep.utils.SysServiceObjUtil;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public final class SettingsPanelController {
    private static final String TAG = "OneStep40_SettingsPanelController";
    private static final long SLIDER_LIVE_UPDATE_INTERVAL_MS = 100L;
    private static final int TOP_APP_LIST_DIALOG_HEIGHT_DP = 600;
    private static final ColorStateList DIALOG_CHOICE_TINT = new ColorStateList(
            new int[][]{
                    new int[]{android.R.attr.state_checked},
                    new int[]{-android.R.attr.state_checked}
            },
            new int[]{0xff2f7df6, 0xff737373});

    public interface Callbacks {
        OneStepWindowView activeMainWindowView();
        GradientDrawable panelBackground(int fillColor, int strokeColor, float radius);
        ImageView navigationIcon(int drawableResId, String description);
        void applyBackground(ImageView target);
        void pickBackground();
        void closeInternalSettings();
        void previewCornerTrigger();
        int oneStepTriggerAreaScalePct();
        int cornerTriggerSensitivityPct();
        int topNavVerticalMarginScalePct();
        int topAppIconScalePct();
        int topAppStripSpacingScalePct();
        int topAppStripVerticalPaddingScalePct();
        boolean topComponentsVisible();
        boolean topAppListVisible();
        boolean statusBarSpacingEnabled();
        boolean topNavShowSeconds();
        boolean verticalWindowLayout();
        boolean floatingBallEnabled();
        boolean floatingBallDockingEnabled();
        int floatingBallOpacity();
        boolean logRecordingEnabled();
        int hdmiDensity();
        int floatingWindowCount();
        List<LauncherApp> topAppCandidates();
        Set<String> selectedTopAppInstanceKeys();
        void saveTopAppList(List<String> orderedKeys, Set<String> selectedKeys);
        List<LauncherApp> builtInDesktopApps();
        String builtInDesktopComponentKey();
        boolean oneStepDesktopSelected();
        void refreshBuiltInDesktopApps();
        void saveOneStepDesktop();
        void saveBuiltInDesktop(LauncherApp app);
        List<LauncherApp> defaultHomeCandidates();
        List<LauncherApp> mouseToTouchAppCandidates();
        void refreshMouseToTouchAppCandidates(
                java.util.function.Consumer<List<LauncherApp>> callback);
        Set<String> mouseToTouchWhitelistPackages();
        void saveMouseToTouchWhitelistPackages(Set<String> packages);
        void setDefaultHome(LauncherApp app, DefaultHomeResultCallback callback);
        void enableHyperOsGestureNavigation(DefaultHomeResultCallback callback);
        void saveOneStepTriggerAreaScale(int value);
        void saveCornerTriggerSensitivity(int value);
        void saveTopNavVerticalMarginScale(int value);
        void saveTopAppIconScale(int value);
        void saveTopAppStripSpacingScale(int value);
        void saveTopAppStripVerticalPaddingScale(int value);
        void saveTopComponentsVisible(boolean visible);
        void saveTopAppListVisible(boolean visible);
        void saveStatusBarSpacingEnabled(boolean enabled);
        void saveTopNavShowSeconds(boolean showSeconds);
        void saveVerticalWindowLayout(boolean enabled);
        void saveFloatingBallEnabled(boolean enabled);
        void saveFloatingBallDockingEnabled(boolean enabled);
        void saveFloatingBallOpacity(int opacityPct);
        void saveLogRecordingEnabled(boolean enabled);
        void saveHdmiDensity(int density);
        void saveFloatingWindowCount(int count);
        void exportSessionLog();
        boolean rootAuthorizationGranted();
        void requestRootAuthorization(RootAuthorizationResultCallback callback);
        boolean openKernelSuManager();
        void loadZygiskHookSettings(HookSettingsResultCallback callback);
        void saveZygiskHookSettings(boolean secureWindowEnabled,
                                    boolean statusBarOverlayEnabled,
                                    boolean primaryHomeEnhancementEnabled,
                                    boolean imageDragSharingEnabled,
                                    HookSettingsResultCallback callback);
        void rebootDevice();
    }

    public interface HookSettingsResultCallback {
        void onResult(ZygiskHookConfig.State state, String error);
    }

    public interface RootAuthorizationResultCallback {
        void onResult(RootAuthorizationResult result);
    }

    public interface DefaultHomeResultCallback {
        void onResult(boolean success, String message);
    }

    public enum RootAuthorizationResult {
        GRANTED,
        KERNEL_SU_ACTION_REQUIRED,
        FAILED
    }

    private static final String BILIBILI_PROFILE_URL = "https://space.bilibili.com/1037274194";
    private static final String DOUYIN_PROFILE_URL = "https://v.douyin.com/L4Kz8rINTrU";
    private static final String GITHUB_PROFILE_URL = "https://github.com/SangLuoCN";

    private final Activity activity;
    private final Callbacks callbacks;
    private FrameLayout internalSettingsPage;
    private FrameLayout legalNoticesPage;
    private LinearLayout rootAuthorizationItem;
    private ImageView settingsBackgroundPreview;
    private TextView builtInDesktopValueView;
    private TextView topAppIconSizeValueView;
    private TextView topAppStripSpacingValueView;
    private TextView topAppStripVerticalPaddingValueView;
    private TextView topAppListValueView;
    private TextView topComponentsVisibleValueView;
    private TextView topAppListVisibleValueView;
    private TextView statusBarSpacingValueView;
    private TextView topNavShowSecondsValueView;
    private TextView verticalWindowLayoutValueView;
    private TextView floatingBallSettingsValueView;
    private TextView mouseToTouchWhitelistValueView;
    private TextView topNavVerticalMarginValueView;
    private TextView oneStepTriggerAreaValueView;
    private TextView cornerTriggerSensitivityValueView;
    private TextView logRecordingEnabledValueView;
    private TextView hdmiDensityValueView;
    private Switch topComponentsVisibleSwitch;
    private Switch topAppListVisibleSwitch;
    private Switch statusBarSpacingSwitch;
    private Switch topNavShowSecondsSwitch;
    private Switch verticalWindowLayoutSwitch;
    private Switch logRecordingEnabledSwitch;
    private TextView rootAuthorizationValueView;
    private TextView zygiskHookStatusValueView;
    private TextView secureWindowHookValueView;
    private TextView statusBarOverlayHookValueView;
    private TextView primaryHomeEnhancementValueView;
    private TextView imageDragSharingValueView;
    private Switch secureWindowHookSwitch;
    private Switch statusBarOverlayHookSwitch;
    private Switch primaryHomeEnhancementSwitch;
    private Switch imageDragSharingSwitch;
    private LinearLayout applyHookSettingsItem;
    private LinearLayout exportLogItem;
    private int oneStepTriggerAreaScalePct;
    private int hdmiDensity = HDMI_DENSITY_DEFAULT;
    private int cornerTriggerSensitivityPct;
    private int topNavVerticalMarginScalePct;
    private int topAppIconScalePct;
    private int topAppStripSpacingScalePct;
    private int topAppStripVerticalPaddingScalePct;
    private boolean topComponentsVisible;
    private boolean topAppListVisible = true;
    private boolean statusBarSpacingEnabled;
    private boolean topNavShowSeconds;
    private boolean verticalWindowLayout;
    private boolean floatingBallEnabled = true;
    private boolean floatingBallDockingEnabled = true;
    private int floatingBallOpacity = 100;
    private boolean logRecordingEnabled;
    private boolean secureWindowHookEnabled = true;
    private boolean statusBarOverlayHookEnabled;
    private boolean primaryHomeEnhancementEnabled = true;
    private boolean imageDragSharingEnabled;
    private boolean zygiskModuleInstalled;
    private boolean zygiskPayloadActive;
    private boolean lsposedInstalled;
    private boolean lsposedBackendActive;
    private boolean standaloneBackendActive;
    private boolean hookSettingsLoaded;
    private boolean hookSettingsSaving;
    private boolean updatingHookSwitches;
    private boolean hookSettingsReadFailed;
    private boolean hookSettingsNeedsRoot;
    private boolean rootAuthorizationGranted;
    private boolean rootAuthorizationRequestInFlight;
    private int hookSettingsRequestGeneration;
    private int floatingWindowCount = DEFAULT_FLOATING_WINDOWS;
    private TextView floatingWindowCountValueView;
    private List<LauncherApp> builtInDesktopApps = Collections.emptyList();
    private List<LauncherApp> topAppCandidates = Collections.emptyList();
    private Set<String> selectedTopAppInstanceKeys = Collections.emptySet();
    private String builtInDesktopComponentKey = "";
    private boolean oneStepDesktopSelected = true;

    public SettingsPanelController(Activity activity, Callbacks callbacks) {
        this.activity = activity;
        this.callbacks = callbacks;
//        loadAppLaunchWhiteSet();
    }

    private void loadAppLaunchWhiteSet(){
        IRootInputBridgeService rootInputBridgeService = ShizukuServiceUtil.getRootInputBridgeService();
        String text = OneStepApplication.getContext().getSharedPreferences("settings", MODE_PRIVATE)
                .getString(PREF_WHITE_LIST, null);
        if (text == null){
            return;
        }

        ArrayList<String> strings = new ArrayList<>();
        for (String line : text.split("\\r?\\n")) {
            String packageName = line.trim();

            if (!packageName.isEmpty()) {
                strings.add(packageName);
            }
        }
        try {
            rootInputBridgeService.sendAppLaunchWhiteSet(strings);
        } catch (RemoteException e) {
            Log.e(TAG, "loadAppLaunchWhiteSet error: ", e);
            throw new RuntimeException(e);
        }
    }

    public void show() {
        showInWindow(getActiveMainWindowView());
    }

    public void showInWindow(OneStepWindowView targetWindowView) {
        syncState();
        if (targetWindowView == null) {
            return;
        }
        hideOverlay(legalNoticesPage);
        if (internalSettingsPage == null) {
            internalSettingsPage = createInternalSettingsPage();
        }
        ViewParent currentParent = internalSettingsPage.getParent();
        if (currentParent != targetWindowView) {
            if (currentParent instanceof OneStepWindowView) {
                ((OneStepWindowView) currentParent).hideInternalOverlay(internalSettingsPage);
            } else if (currentParent instanceof ViewGroup) {
                ((ViewGroup) currentParent).removeView(internalSettingsPage);
            }
            targetWindowView.showInternalOverlay(internalSettingsPage);
        }
        refresh();
        prepareZygiskHookSettings();
        internalSettingsPage.bringToFront();
    }

    public void hide() {
        hideOverlay(internalSettingsPage);
        hideOverlay(legalNoticesPage);
    }

    public boolean isVisible() {
        return isOverlayAttached(internalSettingsPage) || isOverlayAttached(legalNoticesPage);
    }

    public boolean isShownInWindow(OneStepWindowView windowView) {
        return windowView != null && (isOverlayInWindow(internalSettingsPage, windowView)
                || isOverlayInWindow(legalNoticesPage, windowView));
    }

    private OneStepWindowView getActiveMainWindowView() {
        return callbacks.activeMainWindowView();
    }

    private void showWhiteListDialog() {
        final EditText editText = new OneStepEditText(activity);

        editText.setGravity(Gravity.TOP | Gravity.START);
        editText.setTextSize(14);
        editText.setSingleLine(false);
        editText.setInputType(
                InputType.TYPE_CLASS_TEXT |
                        InputType.TYPE_TEXT_FLAG_MULTI_LINE |
                        InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        );

        // 一行一个
        String text = activity.getSharedPreferences("settings", MODE_PRIVATE)
                .getString(PREF_WHITE_LIST, null);

        editText.setText(text != null ? text : "");
        editText.setSelection(editText.length());

        // 可以上下滚动
        editText.setVerticalScrollBarEnabled(true);
        editText.setMovementMethod(new ScrollingMovementMethod());

        // 外层容器，控制高度 50%
        FrameLayout container = new FrameLayout(activity);

        int padding = dp(16);
        container.setPadding(padding, 0, padding, 0);

        FrameLayout.LayoutParams editLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                (int) (activity.getResources().getDisplayMetrics().heightPixels * 0.5f)
        );

        container.addView(editText, editLp);

        AlertDialog dialog = new AlertDialog.Builder(activity)
                .setTitle("白名单")
                .setView(container)
                .setNegativeButton("取消", null)
                .setPositiveButton("保存", null)
                .create();

        dialog.setOnShowListener(d -> {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                // 保存
                saveWhiteList(editText.getText().toString());
                loadAppLaunchWhiteSet();

                dialog.dismiss();
            });
        });

        dialog.show();
    }

    private static final String PREF_WHITE_LIST = "white_list";

    private void showModuleSettingsDialog() {
        final String[] keys = {
                DisPlayStringConst.POWER_OFF_CONST,
                DisPlayStringConst.DISABLE_AUDIO_CONST,
                DisPlayStringConst.DISABLE_KEY_CONST,
                DisPlayStringConst.RE_LAUNCH_FLAG_CONST,
                DisPlayStringConst.USE_XIAOBU_SCREEN_CONST,
                DisPlayStringConst.USE_SPEECH_ASSIST_SCREEN_CONST,
        };
        final String[] labels = {
                "投屏时手机息屏",
                "禁用 HDMI 音频",
                "禁用系统快捷键",
                "禁用配置更新app重新布局",
                "使用小布识屏",
                "小布助手显示在副屏",
        };
        SharedPreferences prefs = activity.getSharedPreferences(CommonConstant.MODULE_PREFS_NAME, MODE_PRIVATE);
        final boolean[] checked = new boolean[keys.length];
        for (int index = 0; index < keys.length; index++) {
            checked[index] = prefs.getBoolean(keys[index], false);
        }
        new AlertDialog.Builder(activity)
                .setTitle("模块设置")
                .setMultiChoiceItems(labels, checked,
                        (dialog, which, isChecked) -> checked[which] = isChecked)
                .setNegativeButton("取消", null)
                .setPositiveButton("保存", (dialog, which) -> {
                    SharedPreferences.Editor editor = prefs.edit();
                    for (int index = 0; index < keys.length; index++) {
                        editor.putBoolean(keys[index], checked[index]);
                    }
                    editor.apply();
                    applyXiaobuSetting();
                })
                .show();
    }

    /** Restarts the target processes so they reload the saved module preference. */
    private void applyXiaobuSetting() {
        boolean speechAssistOn = activity
                .getSharedPreferences(CommonConstant.MODULE_PREFS_NAME, MODE_PRIVATE)
                .getBoolean(DisPlayStringConst.USE_SPEECH_ASSIST_SCREEN_CONST, false);
        boolean xiaobuOn = activity
                .getSharedPreferences(CommonConstant.MODULE_PREFS_NAME, MODE_PRIVATE)
                .getBoolean(DisPlayStringConst.USE_XIAOBU_SCREEN_CONST, false);
        final String command = "am force-stop com.coloros.colordirectservice"
                + "; am force-stop com.heytap.speechassist"
                + "; am force-stop com.coloros.translate"
                + "; " + com.sangluo.onestep.speechassist.SpeechAssistSwitch
                        .settingsCommand(speechAssistOn)
                + "; " + com.sangluo.onestep.speechassist.SpeechAssistSwitch
                        .xiaobuSettingsCommand(xiaobuOn);
        new Thread(() -> {
            boolean ok = false;
            try {
                com.sangluo.onestep.IShizukuCommonService service =
                        com.sangluo.onestep.utils.ShizukuServiceUtil.getShizukuCommonService();
                if (service != null) {
                    ok = service.run(command, 10).exitCode == 0;
                }
            } catch (Throwable ignored) { }
            if (!ok) {
                try {
                    Process process = new ProcessBuilder("su", "-c", command)
                            .redirectErrorStream(true).start();
                    ok = process.waitFor() == 0;
                } catch (Throwable ignored) { }
            }
            final boolean applied = ok;
            activity.runOnUiThread(() -> OneStepToast.makeText(activity,
                    applied ? "已更新，重新触发小布生效" : "写入失败，请确认模块有 Root/Shizuku 权限",
                    Toast.LENGTH_SHORT).show());
        }, "onestep-xiaobu-setting").start();
    }

    private void showFloatingBallSettingsDialog() {
        boolean enabled = callbacks.floatingBallEnabled();
        boolean docking = callbacks.floatingBallDockingEnabled();
        int opacity = Math.max(20, Math.min(100, callbacks.floatingBallOpacity()));

        LinearLayout content = new LinearLayout(activity);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(20), dp(8), dp(20), dp(12));

        Switch enabledSwitch = new Switch(activity);
        enabledSwitch.setText("启用悬浮球");
        enabledSwitch.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        enabledSwitch.setChecked(enabled);
        content.addView(enabledSwitch, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(56)));

        Switch dockingSwitch = new Switch(activity);
        dockingSwitch.setText("闲置后贴边并显示半球");
        dockingSwitch.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        dockingSwitch.setChecked(docking);
        content.addView(dockingSwitch, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(56)));

        LinearLayout opacityHeader = new LinearLayout(activity);
        opacityHeader.setGravity(Gravity.CENTER_VERTICAL);
        TextView opacityLabel = new TextView(activity);
        opacityLabel.setText("悬浮球透明度");
        opacityLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        opacityHeader.addView(opacityLabel, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView opacityValue = new TextView(activity);
        opacityValue.setText(opacity + "%");
        opacityValue.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        opacityHeader.addView(opacityValue);
        content.addView(opacityHeader, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(40)));

        SeekBar opacitySeekBar = new SeekBar(activity);
        opacitySeekBar.setMax(80);
        opacitySeekBar.setProgress(opacity - 20);
        content.addView(opacitySeekBar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(44)));

        AlertDialog dialog = showRoundedDialog(new AlertDialog.Builder(activity)
                .setTitle("悬浮球设置")
                .setView(content)
                .setPositiveButton("完成", null));
        enabledSwitch.setOnCheckedChangeListener((button, checked) -> {
            callbacks.saveFloatingBallEnabled(checked);
            floatingBallEnabled = checked;
            refreshFloatingBallSummary();
            dockingSwitch.setEnabled(checked);
            opacitySeekBar.setEnabled(checked);
        });
        dockingSwitch.setOnCheckedChangeListener((button, checked) -> {
            callbacks.saveFloatingBallDockingEnabled(checked);
            floatingBallDockingEnabled = checked;
            refreshFloatingBallSummary();
        });
        opacitySeekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (!fromUser) return;
                int value = progress + 20;
                opacityValue.setText(value + "%");
                floatingBallOpacity = value;
                callbacks.saveFloatingBallOpacity(value);
                refreshFloatingBallSummary();
            }

            @Override public void onStartTrackingTouch(SeekBar seekBar) { }
            @Override public void onStopTrackingTouch(SeekBar seekBar) { }
        });
        dockingSwitch.setEnabled(enabled);
        opacitySeekBar.setEnabled(enabled);
    }

    private String getFloatingBallSummary() {
        return (floatingBallEnabled ? "开启" : "关闭") + " · "
                + (floatingBallDockingEnabled ? "自动贴边" : "不贴边") + " · "
                + floatingBallOpacity + "%";
    }

    private void refreshFloatingBallSummary() {
        if (floatingBallSettingsValueView != null) {
            floatingBallSettingsValueView.setText(getFloatingBallSummary());
        }
    }

    private String getMouseToTouchWhitelistSummary() {
        Set<String> packages = callbacks.mouseToTouchWhitelistPackages();
        int count = packages == null ? 0 : packages.size();
        return count <= 0 ? "点击设置" : "已设 " + count + " 个";
    }

    private void refreshMouseToTouchWhitelistSummary() {
        if (mouseToTouchWhitelistValueView != null) {
            mouseToTouchWhitelistValueView.setText(getMouseToTouchWhitelistSummary());
        }
    }

    private void showMouseToTouchWhitelistDialog() {
        final List<LauncherApp> pickerCandidates =
                new ArrayList<>(callbacks.mouseToTouchAppCandidates());
        if (pickerCandidates.isEmpty()) {
            OneStepToast.makeText(activity, "未找到可添加的应用", Toast.LENGTH_SHORT).show();
            return;
        }
        final Set<String> selectedPackages = new LinkedHashSet<>(
                callbacks.mouseToTouchWhitelistPackages());
        final List<String> selectedKeys = new ArrayList<>();
        for (LauncherApp app : pickerCandidates) {
            if (app != null && selectedPackages.contains(app.packageName)) {
                selectedKeys.add(app.instanceKey());
            }
        }
        AppSearchPickerDialog.show(activity,
                "鼠标左键点击转触摸白名单（可多选）",
                pickerCandidates, selectedKeys, AppSearchPickerDialog.UNLIMITED,
                keys -> {
                    Set<String> packages = new LinkedHashSet<>();
                    if (keys != null) {
                        for (String key : keys) {
                            for (LauncherApp app : pickerCandidates) {
                                if (app != null && app.instanceKey().equals(key)) {
                                    packages.add(app.packageName);
                                    break;
                                }
                            }
                        }
                    }
                    callbacks.saveMouseToTouchWhitelistPackages(packages);
                    refreshMouseToTouchWhitelistSummary();
                },
                refreshCallback -> callbacks.refreshMouseToTouchAppCandidates(fresh -> {
                    pickerCandidates.clear();
                    pickerCandidates.addAll(fresh);
                    refreshCallback.onRefreshed(fresh);
                }),
                null);
    }

    // ------------------------------------------------------------- key shortcuts

    private void showKeyShortcutsDialog() {
        KeyShortcutStore store = new KeyShortcutStore(activity);

        LinearLayout content = new LinearLayout(activity);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(20), dp(12), dp(20), dp(4));

        LinearLayout header = new LinearLayout(activity);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = new TextView(activity);
        title.setText("快捷键");
        title.setTextColor(0xff222222);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        setDpTextSize(title, 18);
        header.addView(title, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView addButton = createShortcutActionButton("＋ 添加", true, 0xff2f7df6);
        header.addView(addButton, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(34)));
        content.addView(header, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView hint = new TextView(activity);
        hint.setText("按键或组合键触发 OneStep 功能；按键监听依赖 Shizuku/ROOT。");
        hint.setTextColor(0xff888888);
        setDpTextSize(hint, 12);
        LinearLayout.LayoutParams hintLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hintLp.topMargin = dp(6);
        content.addView(hint, hintLp);

        ScrollView scroll = new ScrollView(activity);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout listContainer = new LinearLayout(activity);
        listContainer.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(listContainer, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams scrollLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(330));
        scrollLp.topMargin = dp(10);
        content.addView(scroll, scrollLp);

        final Runnable[] refresh = new Runnable[1];
        refresh[0] = () -> renderKeyShortcutRows(listContainer, store, refresh[0]);
        addButton.setOnClickListener(v -> showKeyShortcutEditor(store, -1, refresh[0]));
        refresh[0].run();

        AlertDialog dialog = showRoundedDialog(new AlertDialog.Builder(activity)
                .setView(content)
                .setNegativeButton("关闭", null));
        Window window = dialog.getWindow();
        if (window != null) {
            int width = Math.min(Math.round(
                    activity.getResources().getDisplayMetrics().widthPixels * 0.92f),
                    dp(520));
            window.setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        dialog.setOnDismissListener(d -> ShortcutKeyCapture.end());
    }

    private void renderKeyShortcutRows(LinearLayout container, KeyShortcutStore store,
                                       Runnable refresh) {
        container.removeAllViews();
        List<KeyShortcut> shortcuts = store.load();
        if (shortcuts.isEmpty()) {
            TextView empty = new TextView(activity);
            empty.setText("还没有快捷键，点击右上角“添加”");
            empty.setTextColor(0xff999999);
            setDpTextSize(empty, 13);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(0, dp(24), 0, dp(24));
            container.addView(empty, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
            return;
        }
        for (int index = 0; index < shortcuts.size(); index++) {
            KeyShortcut shortcut = shortcuts.get(index);
            final int editIndex = index;
            LinearLayout row = new LinearLayout(activity);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(12), dp(9), dp(10), dp(9));
            row.setBackground(makePanelBackground(0xffffffff, 0x1a000000, dp(8)));

            TextView key = new TextView(activity);
            key.setText(KeyShortcut.displayKey(shortcut.keySpec));
            key.setTextColor(0xff2f7df6);
            key.setTypeface(Typeface.DEFAULT_BOLD);
            key.setSingleLine(true);
            key.setGravity(Gravity.CENTER);
            key.setPadding(dp(8), dp(4), dp(8), dp(4));
            key.setBackground(makePanelBackground(0x142f7df6, 0x332f7df6, dp(8)));
            row.addView(key, new LinearLayout.LayoutParams(dp(110),
                    ViewGroup.LayoutParams.WRAP_CONTENT));

            TextView action = new TextView(activity);
            action.setText(shortcut.action.label);
            action.setTextColor(0xff444444);
            action.setSingleLine(false);
            action.setMaxLines(2);
            action.setEllipsize(TextUtils.TruncateAt.END);
            setDpTextSize(action, 13);
            LinearLayout.LayoutParams actionLp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            actionLp.leftMargin = dp(10);
            row.addView(action, actionLp);

            TextView edit = createShortcutActionButton("编辑", false, 0xff2f7df6);
            edit.setOnClickListener(v -> showKeyShortcutEditor(store, editIndex, refresh));
            row.addView(edit, new LinearLayout.LayoutParams(dp(52), dp(30)));

            TextView delete = createShortcutActionButton("删除", false, 0xffd04545);
            delete.setOnClickListener(v -> {
                List<KeyShortcut> current = store.load();
                if (editIndex >= 0 && editIndex < current.size()) {
                    current.remove(editIndex);
                    store.save(current);
                    refresh.run();
                }
            });
            LinearLayout.LayoutParams deleteLp = new LinearLayout.LayoutParams(
                    dp(52), dp(30));
            deleteLp.leftMargin = dp(6);
            row.addView(delete, deleteLp);

            LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            rowLp.bottomMargin = dp(8);
            container.addView(row, rowLp);
        }
    }

    private TextView createShortcutActionButton(String text, boolean primary, int color) {
        TextView button = new TextView(activity);
        button.setText(text);
        button.setTextColor(primary ? Color.WHITE : color);
        button.setTypeface(Typeface.DEFAULT_BOLD);
        setDpTextSize(button, 12);
        button.setGravity(Gravity.CENTER);
        button.setPadding(dp(10), dp(5), dp(10), dp(5));
        button.setBackground(primary
                ? makePanelBackground(0xff2f7df6, 0, dp(16))
                : makePanelBackground(0x0a000000, 0, dp(16)));
        button.setClickable(true);
        button.setFocusable(true);
        return button;
    }

    private void showKeyShortcutEditor(KeyShortcutStore store, int editIndex,
                                       Runnable onChanged) {
        List<KeyShortcut> shortcuts = store.load();
        KeyShortcut existing = editIndex >= 0 && editIndex < shortcuts.size()
                ? shortcuts.get(editIndex) : null;
        final String[] capturedKey = {existing == null ? "" : existing.keySpec};
        final KeyShortcutAction[] selectedAction = {
                existing == null ? null : existing.action};

        LinearLayout content = new LinearLayout(activity);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(20), dp(14), dp(20), dp(14));

        TextView title = new TextView(activity);
        title.setText(existing == null ? "添加快捷键" : "编辑快捷键");
        title.setTextColor(0xff222222);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        setDpTextSize(title, 17);
        content.addView(title, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView hint = new TextView(activity);
        hint.setText("点击左侧区域后按下按键或组合键，右侧选择要触发的能力。");
        hint.setTextColor(0xff888888);
        setDpTextSize(hint, 12);
        LinearLayout.LayoutParams hintLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hintLp.topMargin = dp(4);
        content.addView(hint, hintLp);

        LinearLayout columns = new LinearLayout(activity);
        columns.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams columnsLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(250));
        columnsLp.topMargin = dp(12);
        content.addView(columns, columnsLp);

        LinearLayout keyColumn = new LinearLayout(activity);
        keyColumn.setOrientation(LinearLayout.VERTICAL);
        keyColumn.setFocusable(true);
        keyColumn.setFocusableInTouchMode(true);
        keyColumn.setPadding(dp(12), dp(10), dp(12), dp(10));
        keyColumn.setBackground(makePanelBackground(0xffffffff, 0x662f7df6, dp(10)));

        LinearLayout keyHeader = new LinearLayout(activity);
        keyHeader.setGravity(Gravity.CENTER_VERTICAL);
        TextView keyTitle = new TextView(activity);
        keyTitle.setText("按键");
        keyTitle.setTextColor(0xff777777);
        keyTitle.setTypeface(Typeface.DEFAULT_BOLD);
        setDpTextSize(keyTitle, 12);
        keyHeader.addView(keyTitle, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView clearKey = new TextView(activity);
        clearKey.setText("×");
        clearKey.setTextColor(0xff888888);
        clearKey.setGravity(Gravity.CENTER);
        setDpTextSize(clearKey, 18);
        clearKey.setPadding(dp(8), 0, dp(8), 0);
        clearKey.setClickable(true);
        keyHeader.addView(clearKey, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        keyColumn.addView(keyHeader, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView keyValue = new TextView(activity);
        keyValue.setGravity(Gravity.CENTER);
        keyValue.setTypeface(Typeface.DEFAULT_BOLD);
        setDpTextSize(keyValue, 20);
        keyColumn.addView(keyValue, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        TextView keyTip = new TextView(activity);
        keyTip.setGravity(Gravity.CENTER);
        keyTip.setTextColor(0xff999999);
        setDpTextSize(keyTip, 11);
        keyColumn.addView(keyTip, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        final Runnable[] updateKey = new Runnable[1];
        updateKey[0] = () -> {
            boolean hasKey = !TextUtils.isEmpty(capturedKey[0]);
            keyValue.setText(hasKey ? KeyShortcut.displayKey(capturedKey[0]) : "未设置");
            keyValue.setTextColor(hasKey ? 0xff222222 : 0xffaaaaaa);
            keyTip.setText(hasKey ? "再次按键可重新绑定" : "请按下按键或组合键");
            clearKey.setVisibility(hasKey ? View.VISIBLE : View.INVISIBLE);
        };
        clearKey.setOnClickListener(v -> {
            capturedKey[0] = "";
            updateKey[0].run();
        });
        updateKey[0].run();
        columns.addView(keyColumn, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));

        LinearLayout actionColumn = new LinearLayout(activity);
        actionColumn.setOrientation(LinearLayout.VERTICAL);
        actionColumn.setPadding(dp(12), dp(10), dp(12), dp(10));
        actionColumn.setBackground(makePanelBackground(0xffffffff, 0x1a000000, dp(10)));
        TextView actionTitle = new TextView(activity);
        actionTitle.setText("功能");
        actionTitle.setTextColor(0xff777777);
        actionTitle.setTypeface(Typeface.DEFAULT_BOLD);
        setDpTextSize(actionTitle, 12);
        actionColumn.addView(actionTitle, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        ScrollView actionScroll = new ScrollView(activity);
        actionScroll.setVerticalScrollBarEnabled(false);
        LinearLayout actionList = new LinearLayout(activity);
        actionList.setOrientation(LinearLayout.VERTICAL);
        actionScroll.addView(actionList, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams actionScrollLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        actionScrollLp.topMargin = dp(6);
        actionColumn.addView(actionScroll, actionScrollLp);

        final KeyShortcutAction[] actions = KeyShortcutAction.values();
        final TextView[] actionItems = new TextView[actions.length];
        final Runnable[] updateActions = new Runnable[1];
        for (int i = 0; i < actions.length; i++) {
            KeyShortcutAction action = actions[i];
            TextView item = new TextView(activity);
            item.setText(action.label);
            item.setSingleLine(false);
            item.setMaxLines(2);
            item.setEllipsize(TextUtils.TruncateAt.END);
            item.setGravity(Gravity.CENTER_VERTICAL);
            item.setPadding(dp(8), dp(8), dp(8), dp(8));
            setDpTextSize(item, 13);
            item.setClickable(true);
            item.setOnClickListener(v -> {
                selectedAction[0] = action;
                updateActions[0].run();
            });
            LinearLayout.LayoutParams itemLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            itemLp.bottomMargin = dp(4);
            actionList.addView(item, itemLp);
            actionItems[i] = item;
        }
        updateActions[0] = () -> {
            for (int i = 0; i < actions.length; i++) {
                boolean selected = selectedAction[0] == actions[i];
                actionItems[i].setTextColor(selected ? 0xff2f7df6 : 0xff444444);
                actionItems[i].setTypeface(selected
                        ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
                actionItems[i].setBackground(selected
                        ? makePanelBackground(0x142f7df6, 0x552f7df6, dp(8))
                        : makePanelBackground(0x00000000, 0, dp(8)));
            }
        };
        updateActions[0].run();
        LinearLayout.LayoutParams actionColumnLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        actionColumnLp.leftMargin = dp(10);
        columns.addView(actionColumn, actionColumnLp);

        LinearLayout buttons = new LinearLayout(activity);
        buttons.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams buttonsLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        buttonsLp.topMargin = dp(12);
        content.addView(buttons, buttonsLp);

        TextView cancel = createShortcutActionButton("取消", false, 0xff777777);
        buttons.addView(cancel, new LinearLayout.LayoutParams(dp(64), dp(34)));
        TextView confirm = createShortcutActionButton("确定", true, 0xff2f7df6);
        LinearLayout.LayoutParams confirmLp = new LinearLayout.LayoutParams(dp(64), dp(34));
        confirmLp.leftMargin = dp(8);
        buttons.addView(confirm, confirmLp);

        final AlertDialog[] dialogRef = new AlertDialog[1];
        cancel.setOnClickListener(v -> {
            if (dialogRef[0] != null) {
                dialogRef[0].dismiss();
            }
        });
        confirm.setOnClickListener(v -> {
            if (TextUtils.isEmpty(capturedKey[0])) {
                OneStepToast.makeText(activity, "请先按下要绑定的按键",
                        Toast.LENGTH_SHORT).show();
                return;
            }
            if (selectedAction[0] == null) {
                OneStepToast.makeText(activity, "请选择要执行的功能",
                        Toast.LENGTH_SHORT).show();
                return;
            }
            if (store.indexOfKey(capturedKey[0], editIndex) >= 0) {
                OneStepToast.makeText(activity, "该按键已被绑定，请重新绑定",
                        Toast.LENGTH_SHORT).show();
                return;
            }
            List<KeyShortcut> current = store.load();
            KeyShortcut created = new KeyShortcut(capturedKey[0], selectedAction[0]);
            if (editIndex >= 0 && editIndex < current.size()) {
                current.set(editIndex, created);
            } else {
                current.add(created);
            }
            store.save(current);
            if (onChanged != null) {
                onChanged.run();
            }
            if (dialogRef[0] != null) {
                dialogRef[0].dismiss();
            }
        });

        ShortcutKeyCapture.begin(keySpec -> {
            String normalized = KeyShortcut.normalizeKey(keySpec);
            if (TextUtils.isEmpty(normalized)) {
                return;
            }
            int conflict = store.indexOfKey(normalized, editIndex);
            if (conflict >= 0) {
                List<KeyShortcut> current = store.load();
                String boundTo = conflict < current.size()
                        ? current.get(conflict).action.label : "其他功能";
                OneStepToast.makeText(activity,
                        "「" + KeyShortcut.displayKey(normalized) + "」已绑定到「"
                                + boundTo + "」，请重新绑定",
                        Toast.LENGTH_LONG).show();
                return;
            }
            capturedKey[0] = normalized;
            updateKey[0].run();
        });

        AlertDialog dialog = showRoundedDialog(new AlertDialog.Builder(activity)
                .setView(content));
        dialogRef[0] = dialog;
        dialog.setOnDismissListener(d -> ShortcutKeyCapture.end());
        Window window = dialog.getWindow();
        if (window != null) {
            int width = Math.min(Math.round(
                    activity.getResources().getDisplayMetrics().widthPixels * 0.94f),
                    dp(560));
            window.setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        keyColumn.requestFocus();
    }

    private void showHdmiDensityDialog() {
        final EditText editText = new OneStepEditText(activity);
        editText.setSingleLine(true);
        editText.setInputType(InputType.TYPE_CLASS_NUMBER);
        editText.setText(String.valueOf(hdmiDensity));
        editText.setSelection(editText.length());
        editText.setGravity(Gravity.CENTER);
        editText.setHint(HDMI_DENSITY_MIN + " - " + HDMI_DENSITY_MAX);
        LinearLayout container = new LinearLayout(activity);
        container.setOrientation(LinearLayout.VERTICAL);
        int padding = dp(20);
        container.setPadding(padding, dp(8), padding, 0);
        container.addView(editText, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        AlertDialog dialog = showRoundedDialog(new AlertDialog.Builder(activity)
                .setTitle("设置dpi")
                .setMessage("请输入 " + HDMI_DENSITY_MIN + " - " + HDMI_DENSITY_MAX
                        + " 之间的数值，仅作用于 HDMI/扩展屏，默认 "
                        + HDMI_DENSITY_DEFAULT + "。")
                .setView(container)
                .setNegativeButton("取消", null)
                .setPositiveButton("保存", null));
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            int value;
            try {
                value = Integer.parseInt(editText.getText().toString().trim());
            } catch (NumberFormatException e) {
                OneStepToast.makeText(activity, "请输入 " + HDMI_DENSITY_MIN + " - "
                        + HDMI_DENSITY_MAX + " 之间的整数", Toast.LENGTH_SHORT).show();
                return;
            }
            if (value < HDMI_DENSITY_MIN || value > HDMI_DENSITY_MAX) {
                OneStepToast.makeText(activity, "数值必须在 " + HDMI_DENSITY_MIN + " - "
                        + HDMI_DENSITY_MAX + " 之间", Toast.LENGTH_SHORT).show();
                return;
            }
            saveHdmiDensity(value);
            dialog.dismiss();
        });
    }

    private void saveHdmiDensity(int density) {
        hdmiDensity = density;
        callbacks.saveHdmiDensity(density);
        refresh();
    }

    private void saveWhiteList(String text) {

        OneStepApplication.getContext().getSharedPreferences("settings", MODE_PRIVATE)
                .edit()
                .putString(PREF_WHITE_LIST, text)
                .apply();
    }

    private FrameLayout createInternalSettingsPage() {
        FixedViewportFrameLayout page = new FixedViewportFrameLayout(activity);
        page.setBackgroundColor(0xffeeeeee);
        page.setClickable(true);
        FrameLayout viewport = page.getViewport();

        View background = new View(activity);
        background.setBackgroundColor(0xffeeeeee);
        viewport.addView(background, matchFrame());

        View wash = new View(activity);
        wash.setBackgroundColor(0x00ffffff);
        viewport.addView(wash, matchFrame());

        LinearLayout content = new LinearLayout(activity);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(0, 0, 0, dp(24));
        viewport.addView(content, matchFrame());

        FrameLayout header = new FrameLayout(activity);
        header.setBackgroundColor(Color.WHITE);
        content.addView(header, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(44)));

        ImageView close = createTopNavImageControl(
                R.drawable.top_nav_page_left, "关闭设置");
        close.setColorFilter(0xff333333);
        close.setOnClickListener(v -> callbacks.closeInternalSettings());
        header.addView(close, new FrameLayout.LayoutParams(dp(40), dp(40),
                Gravity.START | Gravity.CENTER_VERTICAL));

        TextView title = new TextView(activity);
        title.setText("一步设置");
        title.setGravity(Gravity.CENTER);
        title.setTextColor(0xff222222);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setSingleLine(true);
        setDpTextSize(title, 16);
        header.addView(title, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        ScrollView settingsScroll = new ScrollView(activity);
        settingsScroll.setFillViewport(true);
        settingsScroll.setClipChildren(false);
        settingsScroll.setClipToPadding(false);
        content.addView(settingsScroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout list = new LinearLayout(activity);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setClipChildren(false);
        list.setClipToPadding(false);
        list.setPadding(dp(14), dp(12), dp(14), dp(12));
        settingsScroll.addView(list, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout backgroundItem = createBackgroundSettingsItem();
        settingsBackgroundPreview = new AspectRatioImageView(activity);
        settingsBackgroundPreview.setScaleType(ImageView.ScaleType.CENTER_CROP);
        settingsBackgroundPreview.setBackground(makePanelBackground(Color.WHITE, 0x14000000, dp(4)));
        settingsBackgroundPreview.setOnClickListener(v -> pickBackgroundFromGallery());
        LinearLayout.LayoutParams previewLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        previewLp.topMargin = dp(12);
        backgroundItem.addView(settingsBackgroundPreview, previewLp);
        list.addView(backgroundItem, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout builtInDesktopItem = createSettingsItem(
                "内置桌面", "选择工作区中显示的桌面", getBuiltInDesktopLabel());
        builtInDesktopValueView = (TextView) builtInDesktopItem.getTag();
        builtInDesktopValueView.setEllipsize(TextUtils.TruncateAt.END);
        builtInDesktopItem.setOnClickListener(v -> showBuiltInDesktopDialog());
        LinearLayout.LayoutParams builtInDesktopLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(88));
        builtInDesktopLp.topMargin = dp(12);
        list.addView(builtInDesktopItem, builtInDesktopLp);

        LinearLayout moduleSettingsItem = createSettingsItem(
                "模块设置", "配置增强模块功能开关", "点击设置");
        moduleSettingsItem.setOnClickListener(v -> showModuleSettingsDialog());
        LinearLayout.LayoutParams moduleSettingsLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(68));
        moduleSettingsLp.topMargin = dp(12);
        list.addView(moduleSettingsItem, moduleSettingsLp);

        LinearLayout hdmiDensityItem = createSettingsItem(
                "设置dpi", "仅对 HDMI/扩展屏生效（100-999）", hdmiDensity + " dpi");
        hdmiDensityValueView = (TextView) hdmiDensityItem.getTag();
        hdmiDensityItem.setOnClickListener(v -> showHdmiDensityDialog());
        LinearLayout.LayoutParams hdmiDensityLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(88));
        hdmiDensityLp.topMargin = dp(12);
        list.addView(hdmiDensityItem, hdmiDensityLp);

        LinearLayout systemHomeItem = createSettingsItem(
                "系统默认桌面", "点击设置");
        systemHomeItem.setOnClickListener(v -> openSystemHomeSettings());
        LinearLayout.LayoutParams systemHomeLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(68));
        systemHomeLp.topMargin = dp(12);
//        list.addView(systemHomeItem, systemHomeLp);

        if (isHyperOs()) {
            LinearLayout gestureNavigationItem = createSettingsItem(
                    "全面屏手势", "点击设置");
            gestureNavigationItem.setOnClickListener(v -> enableHyperOsGestureNavigation());
            LinearLayout.LayoutParams gestureNavigationLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(68));
            gestureNavigationLp.topMargin = dp(12);
            list.addView(gestureNavigationItem, gestureNavigationLp);
        }

        LinearLayout primaryHomeEnhancementItem = createSwitchSettingsItem(
                "主屏桌面增强",
                "开启且Hook生效时增强主屏及壁纸，否则按普通应用打开桌面",
                primaryHomeEnhancementEnabled,
                enabled -> updateZygiskHookSettings(
                        secureWindowHookEnabled, statusBarOverlayHookEnabled,
                        enabled, imageDragSharingEnabled));
        primaryHomeEnhancementValueView = (TextView) primaryHomeEnhancementItem.getTag();
        primaryHomeEnhancementSwitch = findSwitchInItem(primaryHomeEnhancementItem);
        LinearLayout.LayoutParams primaryHomeEnhancementLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(104));
        primaryHomeEnhancementLp.topMargin = dp(12);
//        list.addView(primaryHomeEnhancementItem, primaryHomeEnhancementLp);

        LinearLayout topAppListItem = createSettingsItem(
                "应用列表显示", getTopAppListLabel());
        topAppListValueView = (TextView) topAppListItem.getTag();
        topAppListItem.setOnClickListener(v -> showTopAppListDialog());
        LinearLayout.LayoutParams topAppListLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(68));
        topAppListLp.topMargin = dp(12);
        list.addView(topAppListItem, topAppListLp);

        LinearLayout topAppListVisibleItem = createSwitchSettingsItem(
                "顶部应用列表", "显示顶部已配置应用快捷栏", topAppListVisible,
                this::saveTopAppListVisible);
        topAppListVisibleValueView = (TextView) topAppListVisibleItem.getTag();
        topAppListVisibleSwitch = findSwitchInItem(topAppListVisibleItem);
        LinearLayout.LayoutParams topAppListVisibleLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(88));
        topAppListVisibleLp.topMargin = dp(12);
        list.addView(topAppListVisibleItem, topAppListVisibleLp);

        LinearLayout floatingBallItem = createSettingsItem(
                "悬浮球", getFloatingBallSummary(), "配置");
        floatingBallSettingsValueView = (TextView) floatingBallItem.getTag();
        floatingBallItem.setOnClickListener(v -> showFloatingBallSettingsDialog());
        LinearLayout.LayoutParams floatingBallLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(68));
        floatingBallLp.topMargin = dp(12);
        list.addView(floatingBallItem, floatingBallLp);

        LinearLayout keyShortcutsItem = createSettingsItem(
                "快捷键", "按键或组合键触发 OneStep 功能", "点击设置");
        keyShortcutsItem.setOnClickListener(v -> showKeyShortcutsDialog());
        LinearLayout.LayoutParams keyShortcutsLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(78));
        keyShortcutsLp.topMargin = dp(12);
        list.addView(keyShortcutsItem, keyShortcutsLp);

        LinearLayout mouseToTouchWhitelistItem = createSettingsItem(
                "鼠标左键点击转触摸白名单",
                "仅白名单内的应用将鼠标左键点击转为触摸",
                getMouseToTouchWhitelistSummary());
        mouseToTouchWhitelistValueView =
                (TextView) mouseToTouchWhitelistItem.getTag();
        mouseToTouchWhitelistItem.setOnClickListener(
                v -> showMouseToTouchWhitelistDialog());
        LinearLayout.LayoutParams mouseToTouchWhitelistLp =
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, dp(78));
        mouseToTouchWhitelistLp.topMargin = dp(12);
        list.addView(mouseToTouchWhitelistItem, mouseToTouchWhitelistLp);

        LinearLayout lauchAppWhiteLayout = createSettingsItem("launchApp白名单", "第三方桌面launchApp拦截白名单", "点击设置");
        topAppStripSpacingValueView = (TextView) lauchAppWhiteLayout.getTag();
        LinearLayout.LayoutParams systemHomeLp2 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(78));
        systemHomeLp2.topMargin = dp(12);
//        list.addView(lauchAppWhiteLayout, systemHomeLp2);
        // 点击编辑白名单
        lauchAppWhiteLayout.setOnClickListener(v -> showWhiteListDialog());

        LinearLayout floatingWindowCountItem = createSettingsItem("浮窗数量",
                getFloatingWindowCountLabel());
        floatingWindowCountValueView = (TextView) floatingWindowCountItem.getTag();
        floatingWindowCountItem.setOnClickListener(v -> showFloatingWindowCountDialog());
        LinearLayout.LayoutParams floatingWindowCountLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(68));
        floatingWindowCountLp.topMargin = dp(12);
        list.addView(floatingWindowCountItem, floatingWindowCountLp);

        LinearLayout cornerSizeItem = createSliderSettingsItem("一步触发区域",
                ONE_STEP_TRIGGER_AREA_SCALE_MIN, ONE_STEP_TRIGGER_AREA_SCALE_MAX,
                oneStepTriggerAreaScalePct,
                value -> saveOneStepTriggerAreaScale(value),
                this::formatPercentValue, this::showCornerTriggerPreview);
        oneStepTriggerAreaValueView = (TextView) cornerSizeItem.getTag();
        LinearLayout.LayoutParams cornerSizeLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(86));
        cornerSizeLp.topMargin = dp(12);
        list.addView(cornerSizeItem, cornerSizeLp);

        LinearLayout cornerSensitivityItem = createSliderSettingsItem("角落触发灵敏度",
                CORNER_TRIGGER_SENSITIVITY_MIN, CORNER_TRIGGER_SENSITIVITY_MAX,
                cornerTriggerSensitivityPct,
                value -> saveCornerTriggerSensitivity(value));
        cornerTriggerSensitivityValueView = (TextView) cornerSensitivityItem.getTag();
        LinearLayout.LayoutParams cornerSensitivityLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(86));
        cornerSensitivityLp.topMargin = dp(12);
        list.addView(cornerSensitivityItem, cornerSensitivityLp);

        LinearLayout navVerticalMarginItem = createSliderSettingsItem("导航栏高度",
                TOP_NAV_VERTICAL_MARGIN_SCALE_MIN, TOP_NAV_VERTICAL_MARGIN_SCALE_MAX,
                topNavVerticalMarginScalePct,
                value -> saveTopNavVerticalMarginScale(value));
        topNavVerticalMarginValueView = (TextView) navVerticalMarginItem.getTag();
        LinearLayout.LayoutParams navVerticalMarginLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(86));
        navVerticalMarginLp.topMargin = dp(12);
        list.addView(navVerticalMarginItem, navVerticalMarginLp);

        LinearLayout topIconSizeItem = createSliderSettingsItem("图标栏图标大小",
                TOP_APP_ICON_SCALE_MIN, TOP_APP_ICON_SCALE_MAX, topAppIconScalePct,
                value -> saveTopAppIconScale(value));
        topAppIconSizeValueView = (TextView) topIconSizeItem.getTag();
        LinearLayout.LayoutParams topIconLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(86));
        topIconLp.topMargin = dp(12);
        list.addView(topIconSizeItem, topIconLp);

        LinearLayout topSpacingItem = createSliderSettingsItem("图标栏间距",
                TOP_APP_STRIP_SPACING_SCALE_MIN, TOP_APP_STRIP_SPACING_SCALE_MAX,
                topAppStripSpacingScalePct, value -> saveTopAppStripSpacingScale(value));
        topAppStripSpacingValueView = (TextView) topSpacingItem.getTag();
        LinearLayout.LayoutParams topSpacingLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(86));
        topSpacingLp.topMargin = dp(12);
        list.addView(topSpacingItem, topSpacingLp);

        LinearLayout topVerticalPaddingItem = createSliderSettingsItem("图标栏高度",
                TOP_APP_STRIP_VERTICAL_PADDING_SCALE_MIN,
                TOP_APP_STRIP_VERTICAL_PADDING_SCALE_MAX,
                topAppStripVerticalPaddingScalePct,
                value -> saveTopAppStripVerticalPaddingScale(value));
        topAppStripVerticalPaddingValueView = (TextView) topVerticalPaddingItem.getTag();
        LinearLayout.LayoutParams topVerticalPaddingLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(86));
        topVerticalPaddingLp.topMargin = dp(12);
        list.addView(topVerticalPaddingItem, topVerticalPaddingLp);

        LinearLayout topComponentsVisibleItem = createSwitchSettingsItem(
                "顶部组件显示", topComponentsVisible, this::saveTopComponentsVisible);
        topComponentsVisibleValueView = (TextView) topComponentsVisibleItem.getTag();
        topComponentsVisibleSwitch = findSwitchInItem(topComponentsVisibleItem);
        LinearLayout.LayoutParams topComponentsVisibleLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(68));
        topComponentsVisibleLp.topMargin = dp(12);
        list.addView(topComponentsVisibleItem, topComponentsVisibleLp);

        list.addView(createSettingsSectionHeader("状态栏设置"));

        LinearLayout statusBarSpacingItem = createSwitchSettingsItem(
                "状态栏显示", statusBarSpacingEnabled, this::saveStatusBarSpacingEnabled);
        statusBarSpacingValueView = (TextView) statusBarSpacingItem.getTag();
        statusBarSpacingSwitch = findSwitchInItem(statusBarSpacingItem);
        LinearLayout.LayoutParams statusBarSpacingLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(68));
        statusBarSpacingLp.topMargin = dp(12);
        list.addView(statusBarSpacingItem, statusBarSpacingLp);

        LinearLayout topNavShowSecondsItem = createSwitchSettingsItem(
                "时钟显示秒", "顶部时钟使用 24 小时制并显示秒", topNavShowSeconds,
                this::saveTopNavShowSeconds);
        topNavShowSecondsValueView = (TextView) topNavShowSecondsItem.getTag();
        topNavShowSecondsSwitch = findSwitchInItem(topNavShowSecondsItem);
        LinearLayout.LayoutParams topNavShowSecondsLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(88));
        topNavShowSecondsLp.topMargin = dp(12);
        list.addView(topNavShowSecondsItem, topNavShowSecondsLp);

        rootAuthorizationItem = createSettingsItem(
                "ROOT 权限", "必需授权才可正常使用", "未授权");
        rootAuthorizationValueView = (TextView) rootAuthorizationItem.getTag();
        rootAuthorizationItem.setOnClickListener(v -> requestRootAuthorization());
        LinearLayout.LayoutParams rootAuthorizationLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(88));
        rootAuthorizationLp.topMargin = dp(12);
//        list.addView(rootAuthorizationItem, rootAuthorizationLp);

        LinearLayout zygiskHookStatusItem = createSettingsItem(
                "Zygisk状态", "开启后才可使用增强功能", "未启用");
        zygiskHookStatusValueView = (TextView) zygiskHookStatusItem.getTag();
        LinearLayout.LayoutParams zygiskStatusLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(88));
        zygiskStatusLp.topMargin = dp(12);
//        list.addView(zygiskHookStatusItem, zygiskStatusLp);

        LinearLayout imageDragSharingItem = createSwitchSettingsItem(
                "拖拽分享",
                "开启后支持相册、QQ、微信等应用长按媒体拖拽分享（必需开启Zygisk）",
                imageDragSharingEnabled,
                enabled -> updateZygiskHookSettings(
                        secureWindowHookEnabled, statusBarOverlayHookEnabled,
                        primaryHomeEnhancementEnabled, enabled));
        imageDragSharingValueView = (TextView) imageDragSharingItem.getTag();
        imageDragSharingSwitch = findSwitchInItem(imageDragSharingItem);
        LinearLayout.LayoutParams imageDragSharingLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(104));
        imageDragSharingLp.topMargin = dp(12);
//        list.addView(imageDragSharingItem, imageDragSharingLp);

        LinearLayout secureWindowHookItem = createSwitchSettingsItem(
                "隐私窗口显示",
                "开启可正常显示隐私窗口（必需开启Zygisk）",
                secureWindowHookEnabled,
                enabled -> updateZygiskHookSettings(
                        enabled, statusBarOverlayHookEnabled,
                        primaryHomeEnhancementEnabled, imageDragSharingEnabled));
        secureWindowHookValueView = (TextView) secureWindowHookItem.getTag();
        secureWindowHookSwitch = findSwitchInItem(secureWindowHookItem);
        LinearLayout.LayoutParams secureWindowHookLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(104));
        secureWindowHookLp.topMargin = dp(12);
//        list.addView(secureWindowHookItem, secureWindowHookLp);

        LinearLayout statusBarOverlayHookItem = createSwitchSettingsItem(
                "顶部间距去除",
                "开启可去除应用界面顶部的间距（必需开启Zygisk），部分应用无效",
                statusBarOverlayHookEnabled,
                enabled -> updateZygiskHookSettings(
                        secureWindowHookEnabled, enabled,
                        primaryHomeEnhancementEnabled, imageDragSharingEnabled));
        statusBarOverlayHookValueView = (TextView) statusBarOverlayHookItem.getTag();
        statusBarOverlayHookSwitch = findSwitchInItem(statusBarOverlayHookItem);
        LinearLayout.LayoutParams statusBarOverlayHookLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(104));
        statusBarOverlayHookLp.topMargin = dp(12);
//        list.addView(statusBarOverlayHookItem, statusBarOverlayHookLp);

        applyHookSettingsItem = createSettingsItem("应用 Hook 设置", "重启");
        applyHookSettingsItem.setOnClickListener(v -> showHookSettingsRebootDialog());
        LinearLayout.LayoutParams applyHookSettingsLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(68));
        applyHookSettingsLp.topMargin = dp(12);
//        list.addView(applyHookSettingsItem, applyHookSettingsLp);
        refreshRootAuthorizationView();
        refreshZygiskHookSettingsViews();

        LinearLayout legalNoticesItem = createSettingsItem("开源许可与第三方声明", "查看");
        TextView legalNoticesValue = (TextView) legalNoticesItem.getTag();
        legalNoticesValue.setLayoutParams(new LinearLayout.LayoutParams(dp(64),
                ViewGroup.LayoutParams.WRAP_CONTENT));
        legalNoticesItem.setOnClickListener(v -> showLegalNoticesPage());
        LinearLayout.LayoutParams legalNoticesLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(68));
        legalNoticesLp.topMargin = dp(12);
        list.addView(legalNoticesItem, legalNoticesLp);

        LinearLayout logRecordingItem = createSwitchSettingsItem(
                "记录日志", logRecordingEnabled, this::saveLogRecordingEnabled);
        logRecordingEnabledValueView = (TextView) logRecordingItem.getTag();
        logRecordingEnabledSwitch = findSwitchInItem(logRecordingItem);
        LinearLayout.LayoutParams logRecordingLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(68));
        logRecordingLp.topMargin = dp(12);
        list.addView(logRecordingItem, logRecordingLp);

        exportLogItem = createSettingsItem("导出日志", "导出");
        exportLogItem.setOnClickListener(v -> callbacks.exportSessionLog());
        exportLogItem.setVisibility(logRecordingEnabled ? View.VISIBLE : View.GONE);
        LinearLayout.LayoutParams exportLogLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(68));
        exportLogLp.topMargin = dp(12);
        list.addView(exportLogItem, exportLogLp);

        LinearLayout footer = new LinearLayout(activity);
        footer.setOrientation(LinearLayout.VERTICAL);
        footer.setGravity(Gravity.CENTER_HORIZONTAL);
        footer.setBackgroundColor(Color.TRANSPARENT);
        footer.setPadding(0, dp(16), 0, dp(12));

        LinearLayout socialRow = new LinearLayout(activity);
        socialRow.setOrientation(LinearLayout.HORIZONTAL);
        socialRow.setGravity(Gravity.CENTER);
        socialRow.setBackgroundColor(Color.TRANSPARENT);
        footer.addView(socialRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(48)));

        addSettingsSocialIcon(socialRow, R.drawable.settings_social_bilibili, "哔哩哔哩主页",
                BILIBILI_PROFILE_URL);
        addSettingsSocialIcon(socialRow, R.drawable.settings_social_douyin, "抖音主页",
                DOUYIN_PROFILE_URL);
        addSettingsSocialIcon(socialRow, R.drawable.settings_social_github, "GitHub 主页",
                GITHUB_PROFILE_URL);

        TextView designer = createSettingsFooterText(
                "Designed By SangLuo", 12, 0xff555555, true);
        LinearLayout.LayoutParams designerLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        designerLp.topMargin = dp(14);
        footer.addView(designer, designerLp);

        TextView version = createSettingsFooterText(
                getAppVersionLabel(), 10, 0xff777777, false);
        LinearLayout.LayoutParams versionLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        versionLp.topMargin = dp(5);
        footer.addView(version, versionLp);

        TextView copyright = createSettingsFooterText(
                "© 2026 SangLuo · Apache-2.0", 10, 0xff888888, false);
        LinearLayout.LayoutParams copyrightLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        copyrightLp.topMargin = dp(5);
        footer.addView(copyright, copyrightLp);

        TextView attribution = createSettingsFooterText(
                "One Step resources © 2016 The Smartisan Open Source Project.",
                9, 0xffaaaaaa, false);
        LinearLayout.LayoutParams attributionLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        attributionLp.topMargin = dp(3);
        footer.addView(attribution, attributionLp);

        LinearLayout.LayoutParams footerLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        footerLp.topMargin = dp(12);
        list.addView(footer, footerLp);
        return page;
    }

    private FrameLayout createLegalNoticesPage() {
        FixedViewportFrameLayout page = new FixedViewportFrameLayout(activity);
        page.setBackgroundColor(0xffeeeeee);
        page.setClickable(true);
        FrameLayout viewport = page.getViewport();

        LinearLayout content = new LinearLayout(activity);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setBackgroundColor(0xffeeeeee);
        viewport.addView(content, matchFrame());

        FrameLayout header = new FrameLayout(activity);
        header.setBackgroundColor(Color.WHITE);
        content.addView(header, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(44)));

        ImageView back = createTopNavImageControl(
                R.drawable.top_nav_page_left, "返回设置");
        back.setColorFilter(0xff333333);
        back.setOnClickListener(v -> showSettingsFromLegalNotices());
        header.addView(back, new FrameLayout.LayoutParams(dp(40), dp(40),
                Gravity.START | Gravity.CENTER_VERTICAL));

        TextView title = new TextView(activity);
        title.setText("开源许可与第三方声明");
        title.setGravity(Gravity.CENTER);
        title.setTextColor(0xff222222);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setSingleLine(true);
        setDpTextSize(title, 15);
        header.addView(title, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        ScrollView scrollView = new ScrollView(activity);
        scrollView.setFillViewport(true);
        scrollView.setClipToPadding(false);
        content.addView(scrollView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout sections = new LinearLayout(activity);
        sections.setOrientation(LinearLayout.VERTICAL);
        sections.setPadding(dp(14), dp(12), dp(14), dp(24));
        scrollView.addView(sections, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        addLegalSection(sections, "OneStep4.0",
                getAppVersionLabel() + "\nCopyright 2026 SangLuo\nApache License 2.0",
                false);
        addLegalSection(sections, "项目声明",
                readLegalAsset("legal/NOTICE"), false);
        addLegalSection(sections, "第三方软件及资源",
                formatLegalMarkdown(readLegalAsset("legal/THIRD_PARTY_NOTICES.md")), false);
        addLegalSection(sections, "Apache License 2.0",
                readLegalAsset("legal/LICENSE"), true);
        return page;
    }

    private void showLegalNoticesPage() {
        if (internalSettingsPage == null
                || !(internalSettingsPage.getParent() instanceof OneStepWindowView)) {
            return;
        }
        OneStepWindowView host = (OneStepWindowView) internalSettingsPage.getParent();
        if (legalNoticesPage == null) {
            legalNoticesPage = createLegalNoticesPage();
        }
        host.hideInternalOverlay(internalSettingsPage);
        host.showInternalOverlay(legalNoticesPage);
    }

    private void showSettingsFromLegalNotices() {
        if (legalNoticesPage == null
                || !(legalNoticesPage.getParent() instanceof OneStepWindowView)) {
            return;
        }
        OneStepWindowView host = (OneStepWindowView) legalNoticesPage.getParent();
        host.hideInternalOverlay(legalNoticesPage);
        showInWindow(host);
    }

    private void addLegalSection(LinearLayout parent, String titleText, String bodyText,
                                 boolean monospace) {
        LinearLayout section = new LinearLayout(activity);
        section.setOrientation(LinearLayout.VERTICAL);
        section.setPadding(dp(16), dp(14), dp(16), dp(16));
        section.setBackground(makePanelBackground(Color.WHITE, 0x10000000, dp(4)));

        TextView title = new TextView(activity);
        title.setText(titleText);
        title.setTextColor(0xff222222);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        setDpTextSize(title, 15);
        section.addView(title, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView body = new TextView(activity);
        body.setText(bodyText);
        body.setTextColor(0xff555555);
        body.setLineSpacing(0f, 1.18f);
        body.setTextIsSelectable(true);
        body.setAutoLinkMask(Linkify.WEB_URLS);
        body.setLinkTextColor(0xff2f6fcb);
        body.setMovementMethod(LinkMovementMethod.getInstance());
        if (monospace) {
            body.setTypeface(Typeface.MONOSPACE);
            setDpTextSize(body, 9.5f);
        } else {
            setDpTextSize(body, 11);
        }
        LinearLayout.LayoutParams bodyLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bodyLp.topMargin = dp(8);
        section.addView(body, bodyLp);

        LinearLayout.LayoutParams sectionLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        if (parent.getChildCount() > 0) {
            sectionLp.topMargin = dp(12);
        }
        parent.addView(section, sectionLp);
    }

    private String readLegalAsset(String path) {
        StringBuilder text = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                activity.getAssets().open(path), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (text.length() > 0) {
                    text.append('\n');
                }
                text.append(line);
            }
        } catch (IOException e) {
            return "许可文件未随应用打包，请查看项目源代码仓库。";
        }
        return text.toString();
    }

    private String formatLegalMarkdown(String markdown) {
        StringBuilder text = new StringBuilder();
        String[] lines = markdown.split("\\n", -1);
        for (String line : lines) {
            String formatted = line.trim();
            while (formatted.startsWith("#")) {
                formatted = formatted.substring(1).trim();
            }
            if (formatted.startsWith("- ")) {
                formatted = "• " + formatted.substring(2);
            }
            formatted = formatted.replace("`", "");
            if (text.length() > 0) {
                text.append('\n');
            }
            text.append(formatted);
        }
        return text.toString().trim();
    }

    private void hideOverlay(FrameLayout overlay) {
        if (overlay == null) {
            return;
        }
        ViewParent parent = overlay.getParent();
        if (parent instanceof OneStepWindowView) {
            ((OneStepWindowView) parent).hideInternalOverlay(overlay);
        } else if (parent instanceof ViewGroup) {
            ((ViewGroup) parent).removeView(overlay);
        }
    }

    private boolean isOverlayAttached(FrameLayout overlay) {
        return overlay != null && overlay.getParent() != null;
    }

    private boolean isOverlayInWindow(FrameLayout overlay, OneStepWindowView windowView) {
        return overlay != null && overlay.getParent() == windowView;
    }

    private void addSettingsSocialIcon(LinearLayout row, int iconResId,
                                       String description, String url) {
        ImageView iconView = new ImageView(activity);
        iconView.setScaleType(ImageView.ScaleType.CENTER_CROP);
        GradientDrawable circleBackground = new GradientDrawable();
        circleBackground.setShape(GradientDrawable.OVAL);
        circleBackground.setColor(Color.WHITE);
        iconView.setBackground(circleBackground);
        iconView.setClipToOutline(true);
        iconView.setContentDescription(description);
        iconView.setClickable(true);
        iconView.setFocusable(true);
        iconView.setImageResource(iconResId);
        iconView.setOnClickListener(v -> openExternalLink(url));
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(dp(40), dp(40));
        iconLp.leftMargin = dp(10);
        iconLp.rightMargin = dp(10);
        row.addView(iconView, iconLp);
    }

    private TextView createSettingsFooterText(String text, float sizeDp, int color,
                                              boolean bold) {
        TextView view = new TextView(activity);
        view.setText(text);
        view.setGravity(Gravity.CENTER);
        view.setTextColor(color);
        view.setSingleLine(true);
        if (bold) {
            view.setTypeface(Typeface.DEFAULT_BOLD);
        }
        setDpTextSize(view, sizeDp);
        return view;
    }

    private String getAppVersionLabel() {
        String versionName = "1.0.5";
        try {
            String configuredVersion = activity.getPackageManager()
                    .getPackageInfo(activity.getPackageName(), 0).versionName;
            if (!TextUtils.isEmpty(configuredVersion)) {
                versionName = configuredVersion;
            }
        } catch (PackageManager.NameNotFoundException ignored) {
        }
        return "OneStep4 · V" + versionName;
    }

    private void openExternalLink(String url) {
        if (TextUtils.isEmpty(url)) {
            OneStepToast.makeText(activity, "链接暂未设置", Toast.LENGTH_SHORT).show();
            return;
        }
        Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
        intent.addCategory(Intent.CATEGORY_BROWSABLE);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            activity.startActivity(intent);
        } catch (ActivityNotFoundException | SecurityException e) {
            OneStepToast.makeText(activity, "找不到可打开此链接的应用", Toast.LENGTH_SHORT).show();
        }
    }

    private LinearLayout createBackgroundSettingsItem() {
        LinearLayout item = new LinearLayout(activity);
        item.setOrientation(LinearLayout.VERTICAL);
        item.setPadding(dp(16), dp(14), dp(16), dp(16));
        item.setBackground(makePanelBackground(Color.WHITE, 0x00000000, dp(6)));

        TextView title = new TextView(activity);
        title.setText("背景设置");
        title.setTextColor(0xff222222);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setSingleLine(true);
        setDpTextSize(title, 15);
        item.addView(title, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return item;
    }

    private LinearLayout createSettingsSectionHeader(String titleText) {
        LinearLayout header = new LinearLayout(activity);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(20), dp(4), dp(20), 0);
        header.setBackgroundColor(Color.TRANSPARENT);

        TextView title = new TextView(activity);
        title.setText(titleText);
        title.setTextColor(0xff888888);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setSingleLine(true);
        setDpTextSize(title, 13);
        header.addView(title, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return header;
    }

    private LinearLayout createSettingsItem(String titleText, String valueText) {
        return createSettingsItem(titleText, null, valueText);
    }

    private LinearLayout createSettingsItem(String titleText, String subtitleText,
                                            String valueText) {
        LinearLayout item = new LinearLayout(activity);
        item.setOrientation(LinearLayout.HORIZONTAL);
        item.setGravity(Gravity.CENTER_VERTICAL);
        item.setPadding(dp(16), dp(12), dp(16), dp(12));
        item.setBackground(makePanelBackground(Color.WHITE, 0x00000000, dp(6)));

        item.addView(createSettingsLabel(titleText, subtitleText),
                new LinearLayout.LayoutParams(0,
                        ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView value = new TextView(activity);
        value.setText(valueText);
        value.setTextColor(0xff777777);
        value.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        value.setSingleLine(true);
        setDpTextSize(value, 13);
        item.addView(value, new LinearLayout.LayoutParams(dp(84),
                ViewGroup.LayoutParams.WRAP_CONTENT));
        item.setTag(value);
        return item;
    }

    private LinearLayout createSliderSettingsItem(String titleText, int min, int max, int current,
                                                  SliderSettingChangeListener listener) {
        return createSliderSettingsItem(titleText, min, max, current, listener,
                this::formatPercentValue, null);
    }

    private LinearLayout createSliderSettingsItem(String titleText, int min, int max, int current,
                                                  SliderSettingChangeListener listener,
                                                  SliderSettingValueFormatter formatter,
                                                  Runnable interactionListener) {
        LinearLayout item = new LinearLayout(activity);
        item.setOrientation(LinearLayout.VERTICAL);
        item.setClipChildren(false);
        item.setClipToPadding(false);
        item.setPadding(dp(18), dp(10), dp(18), dp(8));
        item.setBackground(makePanelBackground(Color.WHITE, 0x00000000, dp(6)));

        LinearLayout header = new LinearLayout(activity);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setClipChildren(false);
        header.setClipToPadding(false);
        item.addView(header, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        TextView title = new TextView(activity);
        title.setText(titleText);
        title.setTextColor(0xff222222);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setSingleLine(true);
        setDpTextSize(title, 15);
        header.addView(title, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView value = new TextView(activity);
        value.setText(formatter.format(current));
        value.setTextColor(0xff777777);
        value.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        value.setSingleLine(true);
        setDpTextSize(value, 13);
        header.addView(value, new LinearLayout.LayoutParams(dp(72),
                ViewGroup.LayoutParams.WRAP_CONTENT));

        SeekBar seekBar = new SeekBar(activity);
        seekBar.setMax(Math.max(0, max - min));
        seekBar.setProgress(clamp(current, min, max) - min);
        seekBar.setPadding(dp(10), 0, dp(10), 0);
        applyBlueSeekBarTint(seekBar);
        SliderUpdateThrottler updateThrottler = new SliderUpdateThrottler(listener,
                interactionListener);
        seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                int valueDp = min + progress;
                value.setText(formatter.format(valueDp));
                if (fromUser) {
                    updateThrottler.schedule(seekBar, valueDp);
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
                if (interactionListener != null) {
                    interactionListener.run();
                }
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
                updateThrottler.flush(seekBar, min + seekBar.getProgress());
            }
        });
        item.addView(seekBar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(34)));
        item.setTag(value);
        return item;
    }

    private LinearLayout createSwitchSettingsItem(String titleText, boolean checked,
                                                  SwitchSettingChangeListener listener) {
        return createSwitchSettingsItem(titleText, null, checked, listener);
    }

    private LinearLayout createSwitchSettingsItem(String titleText, String subtitleText,
                                                  boolean checked,
                                                  SwitchSettingChangeListener listener) {
        LinearLayout item = new LinearLayout(activity);
        item.setOrientation(LinearLayout.HORIZONTAL);
        item.setGravity(Gravity.CENTER_VERTICAL);
        item.setPadding(dp(16), dp(12), dp(16), dp(12));
        item.setBackground(makePanelBackground(Color.WHITE, 0x00000000, dp(6)));

        item.addView(createSettingsLabel(titleText, subtitleText),
                new LinearLayout.LayoutParams(0,
                        ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView value = new TextView(activity);
        value.setText(formatSwitchValue(checked));
        value.setTextColor(0xff777777);
        value.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        value.setSingleLine(true);
        setDpTextSize(value, 13);
        item.addView(value, new LinearLayout.LayoutParams(dp(64),
                ViewGroup.LayoutParams.WRAP_CONTENT));

        Switch toggle = new Switch(activity);
        toggle.setChecked(checked);
        applyBlueSwitchTint(toggle);
        toggle.setOnCheckedChangeListener((buttonView, isChecked) -> listener.onChanged(isChecked));
        item.addView(toggle, new LinearLayout.LayoutParams(dp(58),
                ViewGroup.LayoutParams.WRAP_CONTENT));
        item.setTag(value);
        return item;
    }

    private LinearLayout createSettingsLabel(String titleText, String subtitleText) {
        LinearLayout label = new LinearLayout(activity);
        label.setOrientation(LinearLayout.VERTICAL);
        label.setGravity(Gravity.CENTER_VERTICAL);

        TextView title = new TextView(activity);
        title.setText(titleText);
        title.setTextColor(0xff222222);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setSingleLine(true);
        setDpTextSize(title, 15);
        label.addView(title, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        if (!TextUtils.isEmpty(subtitleText)) {
            TextView subtitle = new TextView(activity);
            subtitle.setText(subtitleText);
            subtitle.setTextColor(0xff888888);
            subtitle.setMaxLines(3);
            subtitle.setLineSpacing(0f, 1.08f);
            setDpTextSize(subtitle, 10.5f);
            LinearLayout.LayoutParams subtitleLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            subtitleLp.topMargin = dp(3);
            label.addView(subtitle, subtitleLp);
        }
        return label;
    }

    private Switch findSwitchInItem(LinearLayout item) {
        for (int index = 0; index < item.getChildCount(); index++) {
            View child = item.getChildAt(index);
            if (child instanceof Switch) {
                return (Switch) child;
            }
        }
        return null;
    }

    private String formatPercentValue(int valuePct) {
        return valuePct + "%";
    }

    private String formatSwitchValue(boolean enabled) {
        return enabled ? "已开启" : "已关闭";
    }

    private void applyBlueSeekBarTint(SeekBar seekBar) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.LOLLIPOP) {
            return;
        }
        seekBar.setProgressTintList(ColorStateList.valueOf(0xff2f80ff));
        seekBar.setThumbTintList(ColorStateList.valueOf(0xff2f80ff));
        seekBar.setProgressBackgroundTintList(ColorStateList.valueOf(0xffd6dde8));
        seekBar.setSecondaryProgressTintList(ColorStateList.valueOf(0xffd6dde8));
    }

    private void applyBlueSwitchTint(Switch toggle) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.LOLLIPOP) {
            return;
        }
        int[][] states = new int[][]{
                new int[]{android.R.attr.state_checked},
                new int[]{-android.R.attr.state_checked}
        };
        toggle.setTrackTintList(new ColorStateList(states, new int[]{
                0xff6aa7ff,
                0xffcfd5df
        }));
        toggle.setThumbTintList(new ColorStateList(states, new int[]{
                Color.WHITE,
                Color.WHITE
        }));
    }

    private interface SliderSettingChangeListener {
        void onChanged(int value);
    }

    private interface SliderSettingValueFormatter {
        String format(int value);
    }

    /** Coalesces costly setting updates while keeping slider changes visible during a drag. */
    private static final class SliderUpdateThrottler {
        private final SliderSettingChangeListener listener;
        private final Runnable interactionListener;
        private final Runnable dispatchRunnable = this::dispatchPendingValue;
        private int pendingValue;
        private int lastDispatchedValue = Integer.MIN_VALUE;
        private long lastDispatchUptimeMillis;
        private boolean dispatchScheduled;

        SliderUpdateThrottler(SliderSettingChangeListener listener,
                              Runnable interactionListener) {
            this.listener = listener;
            this.interactionListener = interactionListener;
        }

        void schedule(SeekBar seekBar, int value) {
            pendingValue = value;
            if (dispatchScheduled) {
                return;
            }
            long elapsed = SystemClock.uptimeMillis() - lastDispatchUptimeMillis;
            long delay = Math.max(0L, SLIDER_LIVE_UPDATE_INTERVAL_MS - elapsed);
            dispatchScheduled = true;
            seekBar.postDelayed(dispatchRunnable, delay);
        }

        void flush(SeekBar seekBar, int value) {
            pendingValue = value;
            if (dispatchScheduled) {
                seekBar.removeCallbacks(dispatchRunnable);
                dispatchScheduled = false;
            }
            dispatchPendingValue();
        }

        private void dispatchPendingValue() {
            dispatchScheduled = false;
            if (pendingValue == lastDispatchedValue) {
                return;
            }
            lastDispatchedValue = pendingValue;
            lastDispatchUptimeMillis = SystemClock.uptimeMillis();
            listener.onChanged(pendingValue);
            if (interactionListener != null) {
                interactionListener.run();
            }
        }
    }

    private interface SwitchSettingChangeListener {
        void onChanged(boolean checked);
    }

    public void refresh() {
        syncState();
        if (settingsBackgroundPreview != null) {
            applyCurrentListBackground(settingsBackgroundPreview);
        }
        if (builtInDesktopValueView != null) {
            builtInDesktopValueView.setText(getBuiltInDesktopLabel());
        }
        if (oneStepTriggerAreaValueView != null) {
            oneStepTriggerAreaValueView.setText(
                    formatPercentValue(oneStepTriggerAreaScalePct));
        }
        if (cornerTriggerSensitivityValueView != null) {
            cornerTriggerSensitivityValueView.setText(
                    formatPercentValue(cornerTriggerSensitivityPct));
        }
        if (topAppListValueView != null) {
            topAppListValueView.setText(getTopAppListLabel());
        }
        if (topAppIconSizeValueView != null) {
            topAppIconSizeValueView.setText(formatPercentValue(topAppIconScalePct));
        }
        if (topAppStripSpacingValueView != null) {
            topAppStripSpacingValueView.setText(formatPercentValue(topAppStripSpacingScalePct));
        }
        if (topAppStripVerticalPaddingValueView != null) {
            topAppStripVerticalPaddingValueView.setText(
                    formatPercentValue(topAppStripVerticalPaddingScalePct));
        }
        if (topAppListVisibleValueView != null) {
            topAppListVisibleValueView.setText(formatSwitchValue(topAppListVisible));
        }
        if (topAppListVisibleSwitch != null
                && topAppListVisibleSwitch.isChecked() != topAppListVisible) {
            topAppListVisibleSwitch.setChecked(topAppListVisible);
        }
        if (topComponentsVisibleValueView != null) {
            topComponentsVisibleValueView.setText(formatSwitchValue(topComponentsVisible));
        }
        if (topComponentsVisibleSwitch != null
                && topComponentsVisibleSwitch.isChecked() != topComponentsVisible) {
            topComponentsVisibleSwitch.setChecked(topComponentsVisible);
        }
        if (statusBarSpacingValueView != null) {
            statusBarSpacingValueView.setText(formatSwitchValue(statusBarSpacingEnabled));
        }
        if (statusBarSpacingSwitch != null
                && statusBarSpacingSwitch.isChecked() != statusBarSpacingEnabled) {
            statusBarSpacingSwitch.setChecked(statusBarSpacingEnabled);
        }
        if (topNavShowSecondsValueView != null) {
            topNavShowSecondsValueView.setText(formatSwitchValue(topNavShowSeconds));
        }
        if (topNavShowSecondsSwitch != null
                && topNavShowSecondsSwitch.isChecked() != topNavShowSeconds) {
            topNavShowSecondsSwitch.setChecked(topNavShowSeconds);
        }
        if (verticalWindowLayoutValueView != null) {
            verticalWindowLayoutValueView.setText(formatSwitchValue(verticalWindowLayout));
        }
        if (verticalWindowLayoutSwitch != null
                && verticalWindowLayoutSwitch.isChecked() != verticalWindowLayout) {
            verticalWindowLayoutSwitch.setChecked(verticalWindowLayout);
        }
        refreshFloatingBallSummary();
        refreshMouseToTouchWhitelistSummary();
        if (logRecordingEnabledValueView != null) {
            logRecordingEnabledValueView.setText(formatSwitchValue(logRecordingEnabled));
        }
        if (logRecordingEnabledSwitch != null
                && logRecordingEnabledSwitch.isChecked() != logRecordingEnabled) {
            logRecordingEnabledSwitch.setChecked(logRecordingEnabled);
        }
        if (exportLogItem != null) {
            exportLogItem.setVisibility(logRecordingEnabled ? View.VISIBLE : View.GONE);
        }
        if (hdmiDensityValueView != null) {
            hdmiDensityValueView.setText(hdmiDensity + " dpi");
        }
        if (floatingWindowCountValueView != null) {
            floatingWindowCountValueView.setText(getFloatingWindowCountLabel());
        }
        if (topNavVerticalMarginValueView != null) {
            topNavVerticalMarginValueView.setText(
                    formatPercentValue(topNavVerticalMarginScalePct));
        }
        refreshRootAuthorizationView();
        refreshZygiskHookSettingsViews();
    }

    public void onRootAuthorizationGranted() {
        rootAuthorizationRequestInFlight = false;
        rootAuthorizationGranted = true;
        refreshRootAuthorizationView();
        loadZygiskHookSettings();
    }

    private void prepareZygiskHookSettings() {
        rootAuthorizationGranted = callbacks.rootAuthorizationGranted();
        refreshRootAuthorizationView();
        if (rootAuthorizationGranted) {
            loadZygiskHookSettings();
            return;
        }
        ++hookSettingsRequestGeneration;
        hookSettingsLoaded = false;
        hookSettingsSaving = false;
        hookSettingsReadFailed = false;
        hookSettingsNeedsRoot = true;
        refreshZygiskHookSettingsViews();
    }

    private void requestRootAuthorization() {
        if (rootAuthorizationRequestInFlight) {
            return;
        }
        if (callbacks.rootAuthorizationGranted()) {
            rootAuthorizationGranted = true;
            refreshRootAuthorizationView();
            OneStepToast.makeText(activity, "ROOT 权限已授权，无需重复授权",
                    Toast.LENGTH_SHORT).show();
            return;
        }
        rootAuthorizationGranted = false;
        rootAuthorizationRequestInFlight = true;
        refreshRootAuthorizationView();
        callbacks.requestRootAuthorization(result -> activity.runOnUiThread(() -> {
            rootAuthorizationRequestInFlight = false;
            rootAuthorizationGranted = result == RootAuthorizationResult.GRANTED;
            refreshRootAuthorizationView();
            if (rootAuthorizationGranted) {
                OneStepToast.makeText(activity, "ROOT 权限已授权", Toast.LENGTH_SHORT).show();
                loadZygiskHookSettings();
            } else if (result == RootAuthorizationResult.KERNEL_SU_ACTION_REQUIRED) {
                hookSettingsNeedsRoot = true;
                refreshZygiskHookSettingsViews();
                showKernelSuAuthorizationDialog();
            } else {
                hookSettingsNeedsRoot = true;
                refreshZygiskHookSettingsViews();
                OneStepToast.makeText(activity, "ROOT 权限请求失败", Toast.LENGTH_SHORT).show();
            }
        }));
    }

    private void showKernelSuAuthorizationDialog() {
        showRoundedDialog(new AlertDialog.Builder(activity)
                .setTitle("在 KernelSU 中授权")
                .setMessage("KernelSU 不支持弹窗授权。请打开 KernelSU 后进入“超级用户”，"
                        + "搜索“One Step”并打开“超级用户”开关。授权后返回 OneStep，"
                        + "应用会自动恢复 ROOT 功能。若仍失败，请确认 KernelSU 设置中的"
                        + "“传统 SU 命令支持”已启用。")
                .setNegativeButton("取消", null)
                .setPositiveButton("打开 KernelSU", (dialog, which) -> {
                    if (!callbacks.openKernelSuManager()) {
                        OneStepToast.makeText(activity, "无法打开 KernelSU 管理器",
                                Toast.LENGTH_SHORT).show();
                    }
                }));
    }

    private void refreshRootAuthorizationView() {
        if (rootAuthorizationValueView != null) {
            rootAuthorizationValueView.setText(rootAuthorizationRequestInFlight
                    ? "请求中" : rootAuthorizationGranted ? "已授权" : "未授权");
        }
        if (rootAuthorizationItem != null) {
            rootAuthorizationItem.setEnabled(!rootAuthorizationRequestInFlight);
            rootAuthorizationItem.setAlpha(rootAuthorizationRequestInFlight ? 0.5f : 1f);
        }
    }

    private void loadZygiskHookSettings() {
        int requestGeneration = ++hookSettingsRequestGeneration;
        hookSettingsLoaded = false;
        hookSettingsSaving = false;
        hookSettingsReadFailed = false;
        hookSettingsNeedsRoot = false;
        refreshZygiskHookSettingsViews();
        callbacks.loadZygiskHookSettings((state, error) -> activity.runOnUiThread(() -> {
            if (requestGeneration != hookSettingsRequestGeneration) {
                return;
            }
            if (state == null) {
                hookSettingsLoaded = false;
                hookSettingsSaving = false;
                hookSettingsReadFailed = true;
                rootAuthorizationGranted = callbacks.rootAuthorizationGranted();
                hookSettingsNeedsRoot = !rootAuthorizationGranted;
                refreshRootAuthorizationView();
                refreshZygiskHookSettingsViews();
                OneStepToast.makeText(activity, TextUtils.isEmpty(error)
                                ? "读取 Hook 设置失败" : error,
                        Toast.LENGTH_SHORT).show();
                return;
            }
            applyZygiskHookState(state);
            hookSettingsLoaded = true;
            hookSettingsSaving = false;
            hookSettingsReadFailed = false;
            hookSettingsNeedsRoot = false;
            refreshZygiskHookSettingsViews();
        }));
    }

    private void updateZygiskHookSettings(boolean secureWindowEnabled,
                                          boolean statusBarOverlayEnabled,
                                          boolean primaryHomeEnhancementEnabled,
                                          boolean imageDragSharingEnabled) {
        if (updatingHookSwitches || !hookSettingsLoaded || hookSettingsSaving) {
            return;
        }
        boolean previousSecureWindowEnabled = this.secureWindowHookEnabled;
        boolean previousStatusBarOverlayEnabled = this.statusBarOverlayHookEnabled;
        boolean previousPrimaryHomeEnhancementEnabled =
                this.primaryHomeEnhancementEnabled;
        boolean previousImageDragSharingEnabled = this.imageDragSharingEnabled;
        this.secureWindowHookEnabled = secureWindowEnabled;
        this.statusBarOverlayHookEnabled = statusBarOverlayEnabled;
        this.primaryHomeEnhancementEnabled = primaryHomeEnhancementEnabled;
        this.imageDragSharingEnabled = imageDragSharingEnabled;
        hookSettingsSaving = true;
        int requestGeneration = ++hookSettingsRequestGeneration;
        refreshZygiskHookSettingsViews();
        callbacks.saveZygiskHookSettings(
                secureWindowEnabled,
                statusBarOverlayEnabled,
                primaryHomeEnhancementEnabled,
                imageDragSharingEnabled,
                (state, error) -> activity.runOnUiThread(() -> {
                    if (requestGeneration != hookSettingsRequestGeneration) {
                        return;
                    }
                    hookSettingsSaving = false;
                    if (state == null) {
                        this.secureWindowHookEnabled = previousSecureWindowEnabled;
                        this.statusBarOverlayHookEnabled = previousStatusBarOverlayEnabled;
                        this.primaryHomeEnhancementEnabled =
                                previousPrimaryHomeEnhancementEnabled;
                        this.imageDragSharingEnabled = previousImageDragSharingEnabled;
                        rootAuthorizationGranted = callbacks.rootAuthorizationGranted();
                        hookSettingsNeedsRoot = !rootAuthorizationGranted;
                        refreshRootAuthorizationView();
                        refreshZygiskHookSettingsViews();
                        OneStepToast.makeText(activity, TextUtils.isEmpty(error)
                                        ? "保存 Hook 设置失败" : error,
                                Toast.LENGTH_SHORT).show();
                        return;
                    }
                    applyZygiskHookState(state);
                    hookSettingsLoaded = true;
                    hookSettingsReadFailed = false;
                    hookSettingsNeedsRoot = false;
                    refreshZygiskHookSettingsViews();
                    OneStepToast.makeText(activity, "已保存，重启后生效",
                            Toast.LENGTH_SHORT).show();
                }));
    }

    private void applyZygiskHookState(ZygiskHookConfig.State state) {
        secureWindowHookEnabled = state.secureWindowEnabled;
        statusBarOverlayHookEnabled = state.statusBarOverlayEnabled;
        primaryHomeEnhancementEnabled = state.primaryHomeEnhancementEnabled;
        imageDragSharingEnabled = state.imageDragSharingEnabled;
        zygiskModuleInstalled = state.moduleInstalled;
        zygiskPayloadActive = state.zygiskPayloadActive;
        lsposedInstalled = state.lsposedInstalled;
        lsposedBackendActive = state.lsposedBackendActive;
        standaloneBackendActive = state.standaloneBackendActive;
    }

    private void refreshZygiskHookSettingsViews() {
        if (zygiskHookStatusValueView != null) {
            boolean hookBackendActive = hookSettingsLoaded && zygiskModuleInstalled
                    && (lsposedBackendActive || standaloneBackendActive);
            zygiskHookStatusValueView.setText(hookBackendActive ? "已启用" : "未启用");
        }
        if (secureWindowHookValueView != null) {
            secureWindowHookValueView.setText(formatSwitchValue(secureWindowHookEnabled));
        }
        if (statusBarOverlayHookValueView != null) {
            statusBarOverlayHookValueView.setText(
                    formatSwitchValue(statusBarOverlayHookEnabled));
        }
        if (primaryHomeEnhancementValueView != null) {
            primaryHomeEnhancementValueView.setText(
                    formatSwitchValue(primaryHomeEnhancementEnabled));
        }
        if (imageDragSharingValueView != null) {
            imageDragSharingValueView.setText(formatSwitchValue(imageDragSharingEnabled));
        }
        boolean controlsEnabled = hookSettingsLoaded
                && zygiskModuleInstalled && !hookSettingsSaving;
        updatingHookSwitches = true;
        try {
            updateHookSwitch(secureWindowHookSwitch, secureWindowHookEnabled, controlsEnabled);
            updateHookSwitch(statusBarOverlayHookSwitch,
                    statusBarOverlayHookEnabled, controlsEnabled);
            updateHookSwitch(primaryHomeEnhancementSwitch,
                    primaryHomeEnhancementEnabled, controlsEnabled);
            updateHookSwitch(imageDragSharingSwitch,
                    imageDragSharingEnabled, controlsEnabled);
        } finally {
            updatingHookSwitches = false;
        }
        if (applyHookSettingsItem != null) {
            applyHookSettingsItem.setEnabled(controlsEnabled);
            applyHookSettingsItem.setAlpha(controlsEnabled ? 1f : 0.5f);
        }
    }

    private void updateHookSwitch(Switch toggle, boolean checked, boolean enabled) {
        if (toggle == null) {
            return;
        }
        if (toggle.isChecked() != checked) {
            toggle.setChecked(checked);
        }
        toggle.setEnabled(enabled);
    }

    private void showHookSettingsRebootDialog() {
        if (!hookSettingsLoaded || hookSettingsSaving) {
            return;
        }
        showRoundedDialog(new AlertDialog.Builder(activity)
                .setTitle("重启设备")
                .setMessage("Hook 设置将在重启后生效。")
                .setNegativeButton("稍后", null)
                .setPositiveButton("立即重启", (dialog, which) -> {
                    OneStepToast.makeText(activity, "正在重启", Toast.LENGTH_SHORT).show();
                    callbacks.rebootDevice();
                }));
    }

    private String getFloatingWindowCountLabel() {
        return sanitizeFloatingWindowCount(floatingWindowCount) + "个";
    }

    private String getTopAppListLabel() {
        if (topAppCandidates.isEmpty()) {
            return "无应用";
        }
        return selectedTopAppInstanceKeys.size() + "/" + topAppCandidates.size();
    }

    private String getBuiltInDesktopLabel() {
        if (oneStepDesktopSelected) {
            return "OneStep桌面";
        }
        for (LauncherApp app : builtInDesktopApps) {
            if (TextUtils.equals(app.componentKey(), builtInDesktopComponentKey)) {
                return app.label;
            }
        }
        return builtInDesktopApps.isEmpty() ? "未找到" : "未设置";
    }

    private void showBuiltInDesktopDialog() {
        callbacks.refreshBuiltInDesktopApps();
        syncState();
        int checkedItem = oneStepDesktopSelected ? 0 : -1;
        for (int index = 0; index < builtInDesktopApps.size(); index++) {
            if (TextUtils.equals(builtInDesktopApps.get(index).componentKey(),
                    builtInDesktopComponentKey)) {
                checkedItem = index + 1;
                break;
            }
        }
        final int currentCheckedItem = checkedItem;
        List<BuiltInDesktopOption> options = new ArrayList<>();
        options.add(BuiltInDesktopOption.oneStep());
        for (LauncherApp app : builtInDesktopApps) {
            options.add(BuiltInDesktopOption.system(app));
        }
        ArrayAdapter<BuiltInDesktopOption> adapter =
                new ArrayAdapter<BuiltInDesktopOption>(activity,
                android.R.layout.select_dialog_singlechoice,
                options) {
            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                CheckedTextView row = (CheckedTextView) super.getView(
                        position, convertView, parent);
                styleSingleChoiceRow(row);
                BuiltInDesktopOption option = getItem(position);
                if (option == null) {
                    return row;
                }
                LauncherApp app = option.app;
                row.setText(app == null
                        ? "OneStep桌面"
                        : TextUtils.concat(app.label, "\n", app.packageName));
                row.setTextColor(0xff222222);
                row.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
                row.setMaxLines(2);
                row.setCompoundDrawablePadding(dp(12));
                Drawable icon = app == null
                        ? activity.getDrawable(R.mipmap.ic_launcher)
                        : copyDrawable(app.icon);
                if (icon != null) {
                    int iconSize = dp(36);
                    icon.setBounds(0, 0, iconSize, iconSize);
                }
                row.setCompoundDrawables(icon, null, null, null);
                row.setMinHeight(dp(64));
                return row;
            }
        };
        showRoundedDialog(new AlertDialog.Builder(activity)
                .setTitle("选择内置桌面")
                .setSingleChoiceItems(adapter, currentCheckedItem, (dialog, which) -> {
                    BuiltInDesktopOption option = adapter.getItem(which);
                    if (option != null && option.app == null) {
                        callbacks.saveOneStepDesktop();
                        oneStepDesktopSelected = true;
                        builtInDesktopComponentKey = "";
                        refresh();
                    } else if (option != null) {
                        if (option.app.isSystemHome() && !isOneStepDefaultHome()) {
                            if (dialog instanceof AlertDialog) {
                                ((AlertDialog) dialog).getListView().setItemChecked(
                                        currentCheckedItem, true);
                            }
                            OneStepToast.makeText(activity,
                                    "不允许选择系统桌面，请选择其它桌面软件",
                                    Toast.LENGTH_SHORT).show();
                            return;
                        }
                        callbacks.saveBuiltInDesktop(option.app);
                        oneStepDesktopSelected = false;
                        builtInDesktopComponentKey = option.app.componentKey();
                        refresh();
                    }
                    dialog.dismiss();
                })
                .setNegativeButton("取消", null));
    }

    private static final class BuiltInDesktopOption {
        final LauncherApp app;

        private BuiltInDesktopOption(LauncherApp app) {
            this.app = app;
        }

        static BuiltInDesktopOption oneStep() {
            return new BuiltInDesktopOption(null);
        }

        static BuiltInDesktopOption system(LauncherApp app) {
            return new BuiltInDesktopOption(app);
        }

        @Override
        public String toString() {
            return app == null ? "OneStep桌面" : app.label;
        }
    }

    private void showTopAppListDialog() {
        if (topAppCandidates.isEmpty()) {
            OneStepToast.makeText(activity, "未找到可显示的系统桌面应用", Toast.LENGTH_SHORT).show();
            return;
        }
        TopAppListAdapter adapter = new TopAppListAdapter(
                topAppCandidates, selectedTopAppInstanceKeys);
        RecyclerView recyclerView = new RecyclerView(activity);
        recyclerView.setLayoutManager(new LinearLayoutManager(activity));
        recyclerView.setAdapter(adapter);
        recyclerView.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        recyclerView.setClipToPadding(false);
        recyclerView.setPadding(0, dp(4), 0, dp(4));
        recyclerView.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        ItemTouchHelper touchHelper = new ItemTouchHelper(new ItemTouchHelper.Callback() {
            @Override
            public boolean isLongPressDragEnabled() {
                return true;
            }

            @Override
            public boolean isItemViewSwipeEnabled() {
                return false;
            }

            @Override
            public int getMovementFlags(RecyclerView recyclerView,
                                        RecyclerView.ViewHolder viewHolder) {
                return makeMovementFlags(ItemTouchHelper.UP | ItemTouchHelper.DOWN, 0);
            }

            @Override
            public boolean onMove(RecyclerView recyclerView,
                                  RecyclerView.ViewHolder viewHolder,
                                  RecyclerView.ViewHolder target) {
                return adapter.moveItem(viewHolder.getBindingAdapterPosition(),
                        target.getBindingAdapterPosition());
            }

            @Override
            public void onSwiped(RecyclerView.ViewHolder viewHolder, int direction) {
            }

            @Override
            public void onSelectedChanged(RecyclerView.ViewHolder viewHolder, int actionState) {
                super.onSelectedChanged(viewHolder, actionState);
                if (viewHolder != null && actionState == ItemTouchHelper.ACTION_STATE_DRAG) {
                    viewHolder.itemView.setAlpha(0.72f);
                    viewHolder.itemView.setElevation(dp(4));
                }
            }

            @Override
            public void clearView(RecyclerView recyclerView,
                                  RecyclerView.ViewHolder viewHolder) {
                super.clearView(recyclerView, viewHolder);
                viewHolder.itemView.setAlpha(1f);
                viewHolder.itemView.setElevation(0f);
            }
        });
        touchHelper.attachToRecyclerView(recyclerView);

        AlertDialog dialog = showRoundedDialog(new AlertDialog.Builder(activity)
                .setTitle("应用列表显示")
                .setView(recyclerView)
                .setNegativeButton("取消", null)
                .setPositiveButton("保存", (dialogInterface, which) -> {
                    callbacks.saveTopAppList(adapter.orderedKeys(), adapter.selectedKeys());
                    syncState();
                    refresh();
                }));
        Window window = dialog.getWindow();
        if (window != null) {
            window.setLayout(window.getAttributes().width,
                    dp(TOP_APP_LIST_DIALOG_HEIGHT_DP));
        }
    }

    private final class TopAppListAdapter
            extends RecyclerView.Adapter<TopAppListAdapter.ViewHolder> {
        private final List<LauncherApp> apps;
        private final Set<String> selectedKeys;

        TopAppListAdapter(List<LauncherApp> source, Set<String> selected) {
            apps = new ArrayList<>(source);
            selectedKeys = selected == null
                    ? new LinkedHashSet<>() : new LinkedHashSet<>(selected);
        }

        @Override
        public ViewHolder onCreateViewHolder(ViewGroup parent, int viewType) {
            LinearLayout row = new LinearLayout(activity);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(12), dp(6), dp(8), dp(6));
            row.setBackground(makePanelBackground(Color.WHITE, 0x12000000, dp(4)));
            row.setLayoutParams(new RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            CheckBox checkBox = new CheckBox(activity);
            checkBox.setClickable(false);
            checkBox.setFocusable(false);
            checkBox.setButtonTintList(DIALOG_CHOICE_TINT);
            row.addView(checkBox, new LinearLayout.LayoutParams(dp(40), dp(52)));

            ImageView icon = new ImageView(activity);
            icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
            row.addView(icon, new LinearLayout.LayoutParams(dp(40), dp(52)));

            LinearLayout labels = new LinearLayout(activity);
            labels.setOrientation(LinearLayout.VERTICAL);
            labels.setGravity(Gravity.CENTER_VERTICAL);
            TextView title = new TextView(activity);
            title.setTextColor(0xff222222);
            title.setTypeface(Typeface.DEFAULT_BOLD);
            title.setSingleLine(true);
            setDpTextSize(title, 14);
            labels.addView(title, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            TextView packageName = new TextView(activity);
            packageName.setTextColor(0xff888888);
            packageName.setSingleLine(true);
            packageName.setEllipsize(TextUtils.TruncateAt.END);
            setDpTextSize(packageName, 10);
            labels.addView(packageName, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            LinearLayout.LayoutParams labelsLp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            labelsLp.leftMargin = dp(10);
            row.addView(labels, labelsLp);

            TextView dragHandle = new TextView(activity);
            dragHandle.setText("≡");
            dragHandle.setTextColor(0xff888888);
            dragHandle.setGravity(Gravity.CENTER);
            dragHandle.setContentDescription("长按拖动排序");
            setDpTextSize(dragHandle, 24);
            row.addView(dragHandle, new LinearLayout.LayoutParams(dp(32), dp(52)));

            return new ViewHolder(row, icon, title, packageName, checkBox);
        }

        @Override
        public void onBindViewHolder(ViewHolder holder, int position) {
            LauncherApp app = apps.get(position);
            holder.icon.setImageDrawable(copyDrawable(app.icon));
            holder.title.setText(app.label);
            holder.packageName.setText(app.packageName);
            holder.checkBox.setChecked(selectedKeys.contains(app.instanceKey()));
            holder.itemView.setContentDescription(app.label + "，"
                    + (selectedKeys.contains(app.instanceKey()) ? "已勾选" : "未勾选"));
            holder.itemView.setOnClickListener(v -> {
                String key = app.instanceKey();
                if (!selectedKeys.add(key)) {
                    selectedKeys.remove(key);
                }
                int adapterPosition = holder.getBindingAdapterPosition();
                if (adapterPosition != RecyclerView.NO_POSITION) {
                    notifyItemChanged(adapterPosition);
                }
            });
        }

        @Override
        public int getItemCount() {
            return apps.size();
        }

        boolean moveItem(int fromPosition, int toPosition) {
            if (fromPosition < 0 || toPosition < 0
                    || fromPosition >= apps.size() || toPosition >= apps.size()
                    || fromPosition == toPosition) {
                return false;
            }
            LauncherApp moved = apps.remove(fromPosition);
            apps.add(toPosition, moved);
            notifyItemMoved(fromPosition, toPosition);
            return true;
        }

        List<String> orderedKeys() {
            List<String> result = new ArrayList<>(apps.size());
            for (LauncherApp app : apps) {
                result.add(app.instanceKey());
            }
            return result;
        }

        Set<String> selectedKeys() {
            Set<String> result = new LinkedHashSet<>();
            for (LauncherApp app : apps) {
                if (selectedKeys.contains(app.instanceKey())) {
                    result.add(app.instanceKey());
                }
            }
            return result;
        }

        final class ViewHolder extends RecyclerView.ViewHolder {
            final ImageView icon;
            final TextView title;
            final TextView packageName;
            final CheckBox checkBox;

            ViewHolder(View itemView, ImageView icon, TextView title,
                       TextView packageName, CheckBox checkBox) {
                super(itemView);
                this.icon = icon;
                this.title = title;
                this.packageName = packageName;
                this.checkBox = checkBox;
            }
        }
    }

    private Drawable copyDrawable(Drawable source) {
        if (source == null) {
            return null;
        }
        Drawable.ConstantState state = source.getConstantState();
        return state == null ? null : state.newDrawable(activity.getResources()).mutate();
    }

    private void openSystemHomeSettings() {
        if (hasHyperOsThirdPartyHomeRestriction()) {
            openHyperOsDefaultHomeChooser();
            return;
        }
        if (tryOpenSettings(Settings.ACTION_HOME_SETTINGS)
                || tryOpenSettings(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)
                || tryOpenSettings(Settings.ACTION_SETTINGS)) {
            return;
        }
        OneStepToast.makeText(activity, "无法打开系统桌面设置", Toast.LENGTH_SHORT).show();
    }

    private boolean hasHyperOsThirdPartyHomeRestriction() {
        try {
            ProviderInfo provider = activity.getPackageManager().resolveContentProvider(
                    "com.miui.sec.THIRD_DESKTOP", 0);
            return provider != null
                    && "com.miui.securitycenter".equals(provider.packageName);
        } catch (RuntimeException e) {
            return false;
        }
    }

    private boolean isHyperOs() {
        try {
            Class<?> properties = Class.forName("android.os.SystemProperties");
            Method get = properties.getDeclaredMethod("get", String.class, String.class);
            get.setAccessible(true);
            Object value = get.invoke(null, "ro.mi.os.version.name", "");
            return value instanceof String && ((String) value).startsWith("OS");
        } catch (ReflectiveOperationException | RuntimeException e) {
            return false;
        }
    }

    private void openHyperOsDefaultHomeChooser() {
        if (callbacks.rootAuthorizationGranted()) {
            rootAuthorizationGranted = true;
            refreshRootAuthorizationView();
            showDefaultHomeDialog();
            return;
        }
        if (rootAuthorizationRequestInFlight) {
            return;
        }
        rootAuthorizationRequestInFlight = true;
        refreshRootAuthorizationView();
        callbacks.requestRootAuthorization(result -> activity.runOnUiThread(() -> {
            rootAuthorizationRequestInFlight = false;
            rootAuthorizationGranted = result == RootAuthorizationResult.GRANTED;
            refreshRootAuthorizationView();
            if (rootAuthorizationGranted) {
                showDefaultHomeDialog();
            } else if (result == RootAuthorizationResult.KERNEL_SU_ACTION_REQUIRED) {
                showKernelSuAuthorizationDialog();
            } else {
                OneStepToast.makeText(activity, "需要 ROOT 权限才能绕过 HyperOS 桌面限制",
                        Toast.LENGTH_SHORT).show();
            }
        }));
    }

    private void enableHyperOsGestureNavigation() {
        if (callbacks.rootAuthorizationGranted()) {
            rootAuthorizationGranted = true;
            refreshRootAuthorizationView();
            runHyperOsGestureNavigationEnable();
            return;
        }
        if (rootAuthorizationRequestInFlight) {
            return;
        }
        rootAuthorizationRequestInFlight = true;
        refreshRootAuthorizationView();
        callbacks.requestRootAuthorization(result -> activity.runOnUiThread(() -> {
            rootAuthorizationRequestInFlight = false;
            rootAuthorizationGranted = result == RootAuthorizationResult.GRANTED;
            refreshRootAuthorizationView();
            if (rootAuthorizationGranted) {
                runHyperOsGestureNavigationEnable();
            } else if (result == RootAuthorizationResult.KERNEL_SU_ACTION_REQUIRED) {
                showKernelSuAuthorizationDialog();
            } else {
                OneStepToast.makeText(activity, "需要 ROOT 权限才能启用 HyperOS 第三方桌面手势",
                        Toast.LENGTH_SHORT).show();
            }
        }));
    }

    private void runHyperOsGestureNavigationEnable() {
        callbacks.enableHyperOsGestureNavigation((success, message) ->
                activity.runOnUiThread(() -> OneStepToast.makeText(
                        activity,
                        TextUtils.isEmpty(message)
                                ? success ? "已启用全面屏手势" : "全面屏手势启用失败"
                                : message,
                        Toast.LENGTH_SHORT).show()));
    }

    private void showDefaultHomeDialog() {
        syncState();
        List<LauncherApp> candidates = callbacks.defaultHomeCandidates();
        if (candidates == null || candidates.isEmpty()) {
            OneStepToast.makeText(activity, "未找到可用的桌面应用", Toast.LENGTH_SHORT).show();
            return;
        }
        ComponentName currentHome = resolveCurrentHome();
        int checkedItem = -1;
        for (int index = 0; index < candidates.size(); index++) {
            if (candidates.get(index).componentName.equals(currentHome)) {
                checkedItem = index;
                break;
            }
        }
        final int currentCheckedItem = checkedItem;
        ArrayAdapter<LauncherApp> adapter = createHomeAppAdapter(candidates);
        showRoundedDialog(new AlertDialog.Builder(activity)
                .setTitle("选择系统默认桌面")
                .setSingleChoiceItems(adapter, currentCheckedItem, (dialog, which) -> {
                    LauncherApp app = adapter.getItem(which);
                    if (app == null) {
                        dialog.dismiss();
                        return;
                    }
                    boolean oneStepHome = TextUtils.equals(
                            app.packageName, activity.getPackageName());
                    if (!oneStepDesktopSelected && !oneStepHome) {
                        if (dialog instanceof AlertDialog) {
                            ((AlertDialog) dialog).getListView().clearChoices();
                            if (currentCheckedItem >= 0) {
                                ((AlertDialog) dialog).getListView().setItemChecked(
                                        currentCheckedItem, true);
                            }
                        }
                        adapter.notifyDataSetChanged();
                        OneStepToast.makeText(activity,
                                "请先将内置桌面设置为OneStep桌面",
                                Toast.LENGTH_SHORT).show();
                        return;
                    }
                    dialog.dismiss();
                    callbacks.setDefaultHome(app, (success, message) ->
                            activity.runOnUiThread(() -> OneStepToast.makeText(
                                    activity,
                                    TextUtils.isEmpty(message)
                                            ? success ? "已设置默认桌面" : "设置默认桌面失败"
                                            : message,
                                    Toast.LENGTH_SHORT).show()));
                })
                .setNegativeButton("取消", null));
    }

    private ComponentName resolveCurrentHome() {
        try {
            Intent homeIntent = new Intent(Intent.ACTION_MAIN)
                    .addCategory(Intent.CATEGORY_HOME);
            ResolveInfo resolveInfo = activity.getPackageManager().resolveActivity(
                    homeIntent, PackageManager.MATCH_DEFAULT_ONLY);
            return resolveInfo == null || resolveInfo.activityInfo == null
                    ? null : new ComponentName(
                    resolveInfo.activityInfo.packageName, resolveInfo.activityInfo.name);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private boolean isOneStepDefaultHome() {
        ComponentName currentHome = resolveCurrentHome();
        return DefaultHomeRoutingPolicy.shouldInterceptSystemHome(
                activity.getPackageName(),
                currentHome == null ? null : currentHome.getPackageName());
    }

    private ArrayAdapter<LauncherApp> createHomeAppAdapter(List<LauncherApp> apps) {
        return new ArrayAdapter<LauncherApp>(activity,
                android.R.layout.select_dialog_singlechoice, new ArrayList<>(apps)) {
            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                CheckedTextView row = (CheckedTextView) super.getView(
                        position, convertView, parent);
                styleSingleChoiceRow(row);
                LauncherApp app = getItem(position);
                if (app == null) {
                    return row;
                }
                row.setText(TextUtils.concat(app.label, "\n", app.packageName));
                row.setTextColor(0xff222222);
                row.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
                row.setMaxLines(2);
                row.setCompoundDrawablePadding(dp(12));
                Drawable icon = copyDrawable(app.icon);
                if (icon != null) {
                    int iconSize = dp(36);
                    icon.setBounds(0, 0, iconSize, iconSize);
                }
                row.setCompoundDrawables(icon, null, null, null);
                row.setMinHeight(dp(64));
                return row;
            }
        };
    }

    private boolean tryOpenSettings(String action) {
        try {
            activity.startActivity(new Intent(action));
            return true;
        } catch (ActivityNotFoundException | SecurityException e) {
            return false;
        }
    }

    private void showFloatingWindowCountDialog() {
        int span = MAX_FLOATING_WINDOWS - MIN_FLOATING_WINDOWS + 1;
        String[] labels = new String[span];
        for (int i = 0; i < span; i++) {
            labels[i] = (MIN_FLOATING_WINDOWS + i) + "个";
        }
        int checked = sanitizeFloatingWindowCount(floatingWindowCount) - MIN_FLOATING_WINDOWS;
        ArrayAdapter<String> adapter = new ArrayAdapter<String>(activity,
                android.R.layout.select_dialog_singlechoice, labels) {
            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                CheckedTextView row = (CheckedTextView) super.getView(
                        position, convertView, parent);
                styleSingleChoiceRow(row);
                return row;
            }
        };
        showRoundedDialog(new AlertDialog.Builder(activity)
                .setTitle("浮窗数量")
                .setSingleChoiceItems(adapter, checked, (dialog, which) -> {
                    saveFloatingWindowCount(MIN_FLOATING_WINDOWS + which);
                    dialog.dismiss();
                }));
    }

    private void styleSingleChoiceRow(CheckedTextView row) {
        row.setCheckMarkTintList(DIALOG_CHOICE_TINT);
    }

    private AlertDialog showRoundedDialog(AlertDialog.Builder builder) {
        AlertDialog dialog = builder.create();
        dialog.show();
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            View decorView = window.getDecorView();
            decorView.setBackground(makePanelBackground(
                    Color.WHITE, 0x1a000000, dp(12)));
            decorView.setClipToOutline(true);
            decorView.setElevation(dp(8));
        }
        return dialog;
    }


    private void syncState() {
        oneStepTriggerAreaScalePct = callbacks.oneStepTriggerAreaScalePct();
        cornerTriggerSensitivityPct = callbacks.cornerTriggerSensitivityPct();
        topNavVerticalMarginScalePct = callbacks.topNavVerticalMarginScalePct();
        topAppIconScalePct = callbacks.topAppIconScalePct();
        topAppStripSpacingScalePct = callbacks.topAppStripSpacingScalePct();
        topAppStripVerticalPaddingScalePct = callbacks.topAppStripVerticalPaddingScalePct();
        topComponentsVisible = callbacks.topComponentsVisible();
        topAppListVisible = callbacks.topAppListVisible();
        statusBarSpacingEnabled = callbacks.statusBarSpacingEnabled();
        topNavShowSeconds = callbacks.topNavShowSeconds();
        verticalWindowLayout = callbacks.verticalWindowLayout();
        floatingBallEnabled = callbacks.floatingBallEnabled();
        floatingBallDockingEnabled = callbacks.floatingBallDockingEnabled();
        floatingBallOpacity = callbacks.floatingBallOpacity();
        logRecordingEnabled = callbacks.logRecordingEnabled();
        hdmiDensity = callbacks.hdmiDensity();
        floatingWindowCount = callbacks.floatingWindowCount();
        List<LauncherApp> candidates = callbacks.topAppCandidates();
        topAppCandidates = candidates == null
                ? Collections.emptyList() : new ArrayList<>(candidates);
        Set<String> selectedKeys = callbacks.selectedTopAppInstanceKeys();
        selectedTopAppInstanceKeys = selectedKeys == null
                ? Collections.emptySet() : new LinkedHashSet<>(selectedKeys);
        List<LauncherApp> desktopApps = callbacks.builtInDesktopApps();
        builtInDesktopApps = desktopApps == null
                ? Collections.emptyList() : new ArrayList<>(desktopApps);
        builtInDesktopComponentKey = callbacks.builtInDesktopComponentKey();
        oneStepDesktopSelected = callbacks.oneStepDesktopSelected();
        rootAuthorizationGranted = callbacks.rootAuthorizationGranted();
    }
    private void saveOneStepTriggerAreaScale(int v){callbacks.saveOneStepTriggerAreaScale(v);}
    private void saveCornerTriggerSensitivity(int v){callbacks.saveCornerTriggerSensitivity(v);}
    private void saveTopNavVerticalMarginScale(int v){callbacks.saveTopNavVerticalMarginScale(v);}
    private void saveTopAppIconScale(int v){callbacks.saveTopAppIconScale(v);}
    private void saveTopAppStripSpacingScale(int v){callbacks.saveTopAppStripSpacingScale(v);}
    private void saveTopAppStripVerticalPaddingScale(int v){callbacks.saveTopAppStripVerticalPaddingScale(v);}
    private void saveTopComponentsVisible(boolean v){callbacks.saveTopComponentsVisible(v);}
    private void saveTopAppListVisible(boolean v){
        topAppListVisible = v;
        callbacks.saveTopAppListVisible(v);
        refresh();
    }
    private void saveStatusBarSpacingEnabled(boolean v){callbacks.saveStatusBarSpacingEnabled(v);}
    private void saveTopNavShowSeconds(boolean v){
        topNavShowSeconds = v;
        callbacks.saveTopNavShowSeconds(v);
        refresh();
    }
    private void saveVerticalWindowLayout(boolean v){callbacks.saveVerticalWindowLayout(v);}
    private void saveLogRecordingEnabled(boolean v){callbacks.saveLogRecordingEnabled(v);}
    private void saveFloatingBallEnabled(boolean v){
        floatingBallEnabled = v;
        callbacks.saveFloatingBallEnabled(v);
        refresh();
    }
    private void saveFloatingBallDockingEnabled(boolean v){
        floatingBallDockingEnabled = v;
        callbacks.saveFloatingBallDockingEnabled(v);
        refreshFloatingBallSummary();
    }
    private void saveFloatingBallOpacity(int v){
        floatingBallOpacity = Math.max(20, Math.min(100, v));
        callbacks.saveFloatingBallOpacity(floatingBallOpacity);
        refreshFloatingBallSummary();
    }
    private void saveFloatingWindowCount(int v){
        floatingWindowCount = sanitizeFloatingWindowCount(v);
        callbacks.saveFloatingWindowCount(floatingWindowCount);
        refresh();
    }
    private void pickBackgroundFromGallery(){callbacks.pickBackground();}
    private void applyCurrentListBackground(ImageView target){callbacks.applyBackground(target);}
    private void showCornerTriggerPreview(){callbacks.previewCornerTrigger();}
    private ImageView createTopNavImageControl(int res,String description){return callbacks.navigationIcon(res,description);}
    private GradientDrawable makePanelBackground(int fill,int stroke,float radius){return callbacks.panelBackground(fill,stroke,radius);}
    private int dp(float value){return Math.round(value*activity.getResources().getDisplayMetrics().density);}
    private static FrameLayout.LayoutParams matchFrame(){return new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,ViewGroup.LayoutParams.MATCH_PARENT);}
    private static void setDpTextSize(TextView view,float value){view.setTextSize(TypedValue.COMPLEX_UNIT_DIP,value);}
}
