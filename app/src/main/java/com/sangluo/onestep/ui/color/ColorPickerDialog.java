package com.sangluo.onestep.ui.color;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Locale;

/** Dark HSV color picker used by the screenshot text editor. */
public final class ColorPickerDialog {
    public interface Listener {
        void onColorPicked(int color);
    }

    private static final int PANEL_COLOR = 0xf21b1f24;
    private static final int PANEL_STROKE_COLOR = 0x33ffffff;
    private static final int TEXT_PRIMARY = 0xffffffff;
    private static final int TEXT_SECONDARY = 0xffb9c2cc;
    private static final int ACCENT = 0xff4f8cff;

    private final Activity activity;
    private final Listener listener;
    private final HsvColorPickerView picker;
    private final View preview;
    private final TextView hexLabel;
    private AlertDialog dialog;
    private int selectedColor;

    private ColorPickerDialog(Activity activity, int initialColor, Listener listener) {
        this.activity = activity;
        this.listener = listener;
        this.selectedColor = initialColor;
        this.picker = new HsvColorPickerView(activity);
        this.preview = new View(activity);
        this.hexLabel = new TextView(activity);
    }

    public static void show(Activity activity, int initialColor, Listener listener) {
        if (activity == null || activity.isFinishing()) {
            return;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN_MR1 && activity.isDestroyed()) {
            return;
        }
        new ColorPickerDialog(activity, initialColor, listener).show();
    }

    private void show() {
        LinearLayout content = buildContent();
        dialog = new AlertDialog.Builder(activity).setView(content).create();
        dialog.show();
        styleWindow();
        updatePreview(selectedColor);
    }

    private LinearLayout buildContent() {
        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(16), dp(18), dp(14));

        TextView title = new TextView(activity);
        title.setText("文字颜色");
        title.setTextColor(TEXT_PRIMARY);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        root.addView(title, matchWrap());

        picker.setColor(selectedColor);
        picker.setListener(this::updatePreview);
        LinearLayout.LayoutParams pickerLp = matchWrap();
        pickerLp.topMargin = dp(12);
        root.addView(picker, pickerLp);

        LinearLayout previewRow = new LinearLayout(activity);
        previewRow.setOrientation(LinearLayout.HORIZONTAL);
        previewRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams previewRowLp = matchWrap();
        previewRowLp.topMargin = dp(12);
        root.addView(previewRow, previewRowLp);

        LinearLayout.LayoutParams swatchLp = new LinearLayout.LayoutParams(dp(28), dp(28));
        swatchLp.rightMargin = dp(10);
        previewRow.addView(preview, swatchLp);

        hexLabel.setTextColor(TEXT_SECONDARY);
        hexLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        previewRow.addView(hexLabel, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView cancel = actionButton("取消", TEXT_SECONDARY);
        cancel.setOnClickListener(v -> dialog.dismiss());
        TextView confirm = actionButton("确定", ACCENT);
        confirm.setOnClickListener(v -> {
            if (listener != null) {
                listener.onColorPicked(selectedColor);
            }
            dialog.dismiss();
        });
        LinearLayout actions = new LinearLayout(activity);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.END);
        LinearLayout.LayoutParams actionsLp = matchWrap();
        actionsLp.topMargin = dp(8);
        root.addView(actions, actionsLp);
        actions.addView(cancel, actionParams());
        actions.addView(confirm, actionParams());
        return root;
    }

    private void updatePreview(int color) {
        selectedColor = color;
        GradientDrawable swatch = new GradientDrawable();
        swatch.setShape(GradientDrawable.OVAL);
        swatch.setColor(color);
        swatch.setStroke(dp(2), 0x66ffffff);
        preview.setBackground(swatch);
        hexLabel.setText(String.format(Locale.US, "#%06X", 0xFFFFFF & color));
    }

    private TextView actionButton(String text, int color) {
        TextView button = new TextView(activity);
        button.setText(text);
        button.setTextColor(color);
        button.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        button.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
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

    private void styleWindow() {
        Window window = dialog == null ? null : dialog.getWindow();
        if (window == null) {
            return;
        }
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        DisplayMetrics metrics = activity.getResources().getDisplayMetrics();
        int width = Math.min(Math.round(metrics.widthPixels * 0.92f), dp(420));
        WindowManager.LayoutParams params = window.getAttributes();
        params.width = width;
        params.height = ViewGroup.LayoutParams.WRAP_CONTENT;
        params.gravity = Gravity.CENTER;
        window.setAttributes(params);
        View decor = window.getDecorView();
        GradientDrawable background = new GradientDrawable();
        background.setShape(GradientDrawable.RECTANGLE);
        background.setColor(PANEL_COLOR);
        background.setStroke(dp(1), PANEL_STROKE_COLOR);
        background.setCornerRadius(dp(18));
        decor.setBackground(background);
        decor.setClipToOutline(true);
        decor.setElevation(dp(10));
    }

    private LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private int dp(float value) {
        return Math.round(value * activity.getResources().getDisplayMetrics().density);
    }
}
