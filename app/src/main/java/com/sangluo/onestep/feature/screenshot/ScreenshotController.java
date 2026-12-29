package com.sangluo.onestep.feature.screenshot;

import com.sangluo.onestep.ui.widget.OneStepEditText;
import android.app.Activity;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.hardware.display.DisplayManager;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.DisplayMetrics;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.sangluo.onestep.OneStepApplication;
import com.sangluo.onestep.ui.OneStepToast;
import com.sangluo.onestep.data.settings.OneStepSettingsStore;
import com.sangluo.onestep.ui.color.ColorPickerDialog;
import com.sangluo.onestep.utils.DeviceUtil;
import com.sangluo.onestep.utils.ExtDisplayUtil;

import java.util.ArrayList;
import java.util.List;

/**
 * Hosts the screenshot editor window, owns the text input panel and hands finished images
 * to the clipboard or gallery. The host Activity keeps the floating ball hidden until
 * {@link Listener#onClosed()} fires.
 */
public final class ScreenshotController implements ScreenshotEditorView.Listener {
    public interface Listener {
        void onClosed();
    }

    private static final String TAG = "OneStepScreenshot";
    private static final float INPUT_PANEL_WIDTH_DP = 300f;
    private static final float INPUT_PANEL_TOP_DP = 32f;
    private static final int[] TEXT_COLORS = {
            0xffffffff, 0xff000000, 0xffff3b30, 0xffff9500, 0xffffd60a,
            0xff34c759, 0xff32d0d0, 0xff0a84ff, 0xffaf52de, 0xffff2d55
    };

    private final Activity activity;
    private final Bitmap source;
    private final int displayId;
    private final Listener listener;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final DisplayManager displayManager;
    private final DisplayManager.DisplayListener displayListener;

    private final EditorRootLayout root;
    private final ScreenshotEditorView editorView;
    private final float displayScale;
    private final int initialWidth;
    private final int initialHeight;

    private boolean showing;
    private boolean closed;
    private volatile boolean exportInFlight;

    private LinearLayout inputPanel;
    private EditText inputField;
    private final List<View> colorSwatchViews = new ArrayList<>();
    private TextView customColorButton;
    private int pendingTextColor = Color.WHITE;
    private final OneStepSettingsStore settingsStore;
    private final List<Integer> recentTextColors = new ArrayList<>();

    public ScreenshotController(Activity activity, Bitmap source, int displayId,
                                float[] mainSlotBounds, Listener listener) {
        this.activity = activity;
        this.source = source;
        this.displayId = displayId;
        this.listener = listener;
        this.settingsStore = new OneStepSettingsStore(activity);
        DisplayMetrics metrics = screenMetrics();
        this.initialWidth = metrics.widthPixels;
        this.initialHeight = metrics.heightPixels;
        this.displayScale = source.getWidth() <= 0 || initialWidth <= 0
                ? 1f : source.getWidth() / (float) initialWidth;
        this.root = new EditorRootLayout(activity);
        this.root.setBackHandler(this::handleBack);
        this.root.setFocusableInTouchMode(true);
        this.root.setLayoutParams(new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));
        this.editorView = new ScreenshotEditorView(activity, source, displayScale);
        this.editorView.setListener(this);
        this.editorView.setMainSlotBounds(mainSlotBounds);
        root.addView(editorView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        this.displayManager =
                (DisplayManager) activity.getSystemService(Context.DISPLAY_SERVICE);
        this.displayListener = new DisplayManager.DisplayListener() {
            @Override
            public void onDisplayAdded(int addedDisplayId) {
            }

            @Override
            public void onDisplayRemoved(int removedDisplayId) {
            }

            @Override
            public void onDisplayChanged(int changedDisplayId) {
                if (changedDisplayId == ScreenshotController.this.displayId) {
                    mainHandler.post(ScreenshotController.this::closeOnDisplayChange);
                }
            }
        };
    }

    /**
     * Installs the editor as the hosting activity's content view. A real activity window
     * (instead of a system overlay) is required for the IME to attach reliably on
     * secondary displays.
     */
    public boolean show() {
        if (closed || showing) {
            return false;
        }
        try {
            activity.setContentView(root);
        } catch (RuntimeException error) {
            Log.w(TAG, "Unable to install screenshot editor content view", error);
            return false;
        }
        showing = true;
        if (displayManager != null) {
            displayManager.registerDisplayListener(displayListener, mainHandler);
        }
        root.requestFocus();
        return true;
    }

    public boolean isShowing() {
        return !closed && showing;
    }

    private DisplayMetrics screenMetrics() {
        DisplayMetrics metrics = new DisplayMetrics();
        activity.getWindowManager().getDefaultDisplay().getRealMetrics(metrics);
        return metrics;
    }

    private void closeOnDisplayChange() {
        if (closed) {
            return;
        }
        DisplayMetrics metrics = screenMetrics();
        if (metrics.widthPixels != initialWidth || metrics.heightPixels != initialHeight) {
            OneStepToast.makeText(activity, "屏幕尺寸已变化，已退出截图", Toast.LENGTH_SHORT).show();
            close();
        }
    }

    public boolean handleBack() {
        if (inputPanel != null) {
            hideTextPanel();
            return true;
        }
        close();
        return true;
    }

    @Override
    public void onCloseRequested() {
        close();
    }

    @Override
    public void onCopyRequested() {
        export(false);
    }

    @Override
    public void onSaveRequested() {
        export(true);
    }

    @Override
    public void onTextRequested(float x, float y) {
        if (closed) {
            return;
        }
        // Text input appears on this window's display; in fallback mode the IME would
        // be drawn on the phone instead (HDMI and extended displays).
//        Boolean b = ExtDisplayUtil.judgeIsExternal(OneStepApplication.getContext(), displayId);
//        DeviceUtil.ensureLocalImePolicy(b ? displayId : 0);
        DeviceUtil.ensureLocalImePolicy(displayId);
        editorView.beginTextInput(x, y, pendingTextColor);
        showTextPanel();
    }

    // -------------------------------------------------------------- text input

    private void showTextPanel() {
        dismissTextPanel(false);
        editorView.setInputBlocked(true);
        colorSwatchViews.clear();
        customColorButton = null;
        recentTextColors.clear();
        recentTextColors.addAll(settingsStore.loadScreenshotTextColors());
        inputPanel = new LinearLayout(activity);
        inputPanel.setOrientation(LinearLayout.VERTICAL);
        inputPanel.setPadding(dp(14), dp(10), dp(14), dp(10));
        GradientDrawable background = new GradientDrawable();
        background.setColor(0xe61f2328);
        background.setCornerRadius(dp(14));
        background.setStroke(Math.round(dp(1)), 0x33ffffff);
        inputPanel.setBackground(background);

        inputField = new OneStepEditText(activity);
        inputField.setHint("输入文字");
        inputField.setHintTextColor(0x80ffffff);
        inputField.setTextColor(Color.WHITE);
        inputField.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        inputField.setBackground(null);
        inputField.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        inputField.setMaxLines(4);
        inputField.setMinLines(1);
        inputField.setPadding(0, 0, 0, 0);
        inputPanel.addView(inputField, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        inputField.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence text, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence text, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable text) {
                editorView.updatePendingText(text == null ? "" : text.toString());
            }
        });

        LinearLayout.LayoutParams colorsLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        colorsLp.topMargin = dp(8);
        inputPanel.addView(createColorRow(), colorsLp);

        LinearLayout actions = new LinearLayout(activity);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.END);
        TextView cancel = actionButton("取消", 0xccffffff);
        TextView confirm = actionButton("确定", 0xff4f8cff);
        cancel.setOnClickListener(view -> hideTextPanel());
        confirm.setOnClickListener(view -> commitText());
        actions.addView(cancel, actionParams());
        actions.addView(confirm, actionParams());
        inputPanel.addView(actions, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        DisplayMetrics metrics = screenMetrics();
        int width = Math.min(Math.round(dp(INPUT_PANEL_WIDTH_DP)), metrics.widthPixels - dp(32));
        FrameLayout.LayoutParams layout = new FrameLayout.LayoutParams(
                width, ViewGroup.LayoutParams.WRAP_CONTENT);
        layout.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        layout.topMargin = Math.max(dp(INPUT_PANEL_TOP_DP), dp(16));
        root.addView(inputPanel, layout);

        inputField.requestFocus();
        InputMethodManager imm =
                (InputMethodManager) activity.getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) {
            inputField.postDelayed(() -> imm.showSoftInput(inputField,
                    InputMethodManager.SHOW_IMPLICIT), 120L);
            // Some secondary displays ignore the first implicit request.
            inputField.postDelayed(() -> {
                if (inputField != null && !imm.isActive(inputField)) {
                    imm.showSoftInput(inputField, InputMethodManager.SHOW_FORCED);
                }
            }, 420L);
        }
    }

    private TextView actionButton(String text, int color) {
        TextView button = new TextView(activity);
        button.setText(text);
        button.setTextColor(color);
        button.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        button.setPadding(dp(12), dp(8), dp(12), dp(8));
        button.setGravity(Gravity.CENTER);
        return button;
    }

    private LinearLayout.LayoutParams actionParams() {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.leftMargin = dp(4);
        return params;
    }

    private void commitText() {
        if (inputField == null) {
            return;
        }
        String text = inputField.getText().toString();
        if (text.trim().isEmpty()) {
            dismissTextPanel(true);
            return;
        }
        rememberTextColor(pendingTextColor);
        editorView.commitPendingText(text);
        dismissTextPanel(false);
    }

    private void hideTextPanel() {
        dismissTextPanel(true);
    }

    private void dismissTextPanel(boolean cancel) {
        if (inputField != null) {
            InputMethodManager imm =
                    (InputMethodManager) activity.getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) {
                imm.hideSoftInputFromWindow(inputField.getWindowToken(), 0);
            }
        }
        if (inputPanel != null) {
            root.removeView(inputPanel);
        }
        inputPanel = null;
        inputField = null;
        customColorButton = null;
        colorSwatchViews.clear();
        editorView.setInputBlocked(false);
        if (cancel) {
            editorView.cancelPendingText();
        }
        root.requestFocus();
    }

    // --------------------------------------------------------------- text colors

    private View createColorRow() {
        LinearLayout container = new LinearLayout(activity);
        container.setOrientation(LinearLayout.VERTICAL);
        LinearLayout firstRow = new LinearLayout(activity);
        firstRow.setOrientation(LinearLayout.HORIZONTAL);
        firstRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout secondRow = new LinearLayout(activity);
        secondRow.setOrientation(LinearLayout.HORIZONTAL);
        secondRow.setGravity(Gravity.CENTER_VERTICAL);

        if (!recentTextColors.isEmpty()) {
            LinearLayout recentRow = new LinearLayout(activity);
            recentRow.setOrientation(LinearLayout.HORIZONTAL);
            recentRow.setGravity(Gravity.CENTER_VERTICAL);
            TextView recentLabel = new TextView(activity);
            recentLabel.setText("最近");
            recentLabel.setTextColor(0x99ffffff);
            recentLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            labelParams.rightMargin = dp(6);
            recentRow.addView(recentLabel, labelParams);
            for (int color : recentTextColors) {
                recentRow.addView(createColorSwatch(color), recentColorSwatchParams());
            }
            LinearLayout.LayoutParams recentParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            recentParams.bottomMargin = dp(6);
            container.addView(recentRow, recentParams);
        }

        for (int index = 0; index < TEXT_COLORS.length; index++) {
            View swatch = createColorSwatch(TEXT_COLORS[index]);
            if (index < 5) {
                firstRow.addView(swatch, colorSwatchParams());
            } else {
                secondRow.addView(swatch, colorSwatchParams());
            }
        }

        customColorButton = new TextView(activity);
        customColorButton.setText("调色板");
        customColorButton.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        customColorButton.setGravity(Gravity.CENTER);
        customColorButton.setPadding(dp(6), 0, dp(6), 0);
        customColorButton.setOnClickListener(view -> openColorPicker());
        LinearLayout.LayoutParams customParams = new LinearLayout.LayoutParams(
                0, dp(26), 1f);
        customParams.leftMargin = dp(6);
        firstRow.addView(customColorButton, customParams);

        container.addView(firstRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams secondParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        secondParams.topMargin = dp(6);
        container.addView(secondRow, secondParams);
        updateColorSelection();
        return container;
    }

    private View createColorSwatch(int color) {
        View swatch = new View(activity);
        swatch.setTag(color);
        swatch.setOnClickListener(view -> selectTextColor(color));
        colorSwatchViews.add(swatch);
        return swatch;
    }

    private LinearLayout.LayoutParams colorSwatchParams() {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(26), dp(26));
        params.rightMargin = dp(8);
        return params;
    }

    private LinearLayout.LayoutParams recentColorSwatchParams() {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(24), dp(24));
        params.rightMargin = dp(4);
        return params;
    }

    private void rememberTextColor(int color) {
        List<Integer> updated = ScreenshotTextColorHistory.push(recentTextColors, color,
                ScreenshotTextColorHistory.MAX_RECENT_COLORS);
        recentTextColors.clear();
        recentTextColors.addAll(updated);
        settingsStore.saveScreenshotTextColors(recentTextColors);
    }

    private void openColorPicker() {
        if (inputField != null) {
            InputMethodManager imm = (InputMethodManager) activity.getSystemService(
                    Context.INPUT_METHOD_SERVICE);
            if (imm != null) {
                imm.hideSoftInputFromWindow(inputField.getWindowToken(), 0);
            }
        }
        ColorPickerDialog.show(activity, pendingTextColor, this::selectTextColor);
    }

    private void selectTextColor(int color) {
        pendingTextColor = color | 0xff000000;
        editorView.setPendingTextColor(pendingTextColor);
        updateColorSelection();
    }

    private void updateColorSelection() {
        for (View swatch : colorSwatchViews) {
            Object tag = swatch.getTag();
            int color = tag instanceof Integer ? (Integer) tag : Color.WHITE;
            GradientDrawable background = new GradientDrawable();
            background.setShape(GradientDrawable.OVAL);
            background.setColor(color);
            boolean selected = (color | 0xff000000) == pendingTextColor;
            background.setStroke(selected ? dp(2) : dp(1),
                    selected ? 0xffffffff : 0x44ffffff);
            swatch.setBackground(background);
        }
        if (customColorButton != null) {
            boolean custom = !isCommonColor(pendingTextColor);
            GradientDrawable background = new GradientDrawable();
            background.setColor(custom ? 0x334f8cff : 0x1affffff);
            background.setCornerRadius(dp(13));
            background.setStroke(custom ? dp(2) : dp(1),
                    custom ? 0xff4f8cff : 0x44ffffff);
            customColorButton.setBackground(background);
            customColorButton.setTextColor(custom ? 0xffffffff : 0xccffffff);
        }
    }

    private boolean isCommonColor(int color) {
        for (int common : TEXT_COLORS) {
            if ((common | 0xff000000) == color) {
                return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------------ export

    private void export(boolean toGallery) {
        if (closed || exportInFlight) {
            return;
        }
        hideTextPanel();
        exportInFlight = true;
        editorView.setExporting(true);
        final float[] selection = editorView.getSelection();
        final List<ScreenshotAnnotation> annotations =
                new ArrayList<>(editorView.getAnnotations());
        final float scale = editorView.getDisplayScale();
        final Bitmap capture = source;
        new Thread(() -> {
            Bitmap output = ScreenshotCompositor.render(capture, selection, annotations, scale);
            boolean success = false;
            if (output != null) {
                success = toGallery
                        ? ScreenshotExportClient.saveToGallery(activity, output)
                        : ScreenshotExportClient.copyToClipboard(activity, output);
                output.recycle();
            }
            final boolean result = success;
            mainHandler.post(() -> {
                exportInFlight = false;
                if (closed) {
                    recycleSourceIfIdle();
                    return;
                }
                editorView.setExporting(false);
                if (result) {
                    OneStepToast.makeText(activity,
                            toGallery ? "已保存到相册" : "已保存到剪贴板",
                            Toast.LENGTH_SHORT).show();
                    close();
                } else {
                    OneStepToast.makeText(activity,
                            toGallery ? "保存失败，请重试" : "复制失败，请重试",
                            Toast.LENGTH_SHORT).show();
                }
            });
        }, "onestep-screenshot-export").start();
    }

    // ------------------------------------------------------------------ close

    public void close() {
        if (closed) {
            return;
        }
        closed = true;
        if (displayManager != null) {
            try {
                displayManager.unregisterDisplayListener(displayListener);
            } catch (RuntimeException ignored) {
            }
        }
        hideTextPanel();
        root.setBackHandler(null);
        editorView.setListener(null);
        showing = false;
        editorView.release();
        recycleSourceIfIdle();
        if (listener != null) {
            listener.onClosed();
        }
    }

    private void recycleSourceIfIdle() {
        if (exportInFlight) {
            return;
        }
        if (!source.isRecycled()) {
            source.recycle();
        }
    }

    private int dp(float value) {
        return Math.round(value * activity.getResources().getDisplayMetrics().density);
    }

    /** Root that routes Back to the editor instead of the activity under the overlay. */
    private static final class EditorRootLayout extends FrameLayout {
        interface BackHandler {
            boolean onBack();
        }

        private BackHandler backHandler;

        EditorRootLayout(Context context) {
            super(context);
        }

        void setBackHandler(BackHandler handler) {
            backHandler = handler;
        }

        @Override
        public boolean dispatchKeyEvent(KeyEvent event) {
            if (event.getKeyCode() == KeyEvent.KEYCODE_BACK) {
                if (event.getAction() == KeyEvent.ACTION_UP
                        && backHandler != null && backHandler.onBack()) {
                    return true;
                }
                // Consume both edges so Back never reaches the activity below.
                return true;
            }
            return super.dispatchKeyEvent(event);
        }
    }
}
