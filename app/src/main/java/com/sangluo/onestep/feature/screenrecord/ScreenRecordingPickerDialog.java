package com.sangluo.onestep.feature.screenrecord;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.sangluo.onestep.feature.screenshot.ScreenshotCaptureClient;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Shows preview thumbnails of the displays where apps are running and lets the user
 * choose one to start recording. Previews are captured before the dialog opens so the
 * dialog itself never appears inside a preview.
 */
public final class ScreenRecordingPickerDialog {
    public interface Listener {
        void onStartRecording(RecordingDisplayOption option);
    }

    private ScreenRecordingPickerDialog() {
    }

    public static void show(Activity activity, List<RecordingDisplayOption> options,
                            ScreenshotCaptureClient.CommandRunner runner,
                            Listener listener) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) {
            return;
        }
        final List<RecordingDisplayOption> entries = options == null
                ? new ArrayList<>() : new ArrayList<>(options);
        if (entries.isEmpty()) {
            showDialog(activity, entries, new ArrayList<>(), listener);
            return;
        }
        final int screenWidth = activity.getResources().getDisplayMetrics().widthPixels;
        final float density = activity.getResources().getDisplayMetrics().density;
        final int maxPreviewSize = Math.max(Math.round(180f * density),
                Math.min(1280, screenWidth / 2));
        final Handler mainHandler = new Handler(Looper.getMainLooper());
        final ExecutorService previewExecutor = Executors.newSingleThreadExecutor(
                runnable -> new Thread(runnable, "OneStepRecordPreview"));
        previewExecutor.execute(() -> {
            List<Bitmap> previews = new ArrayList<>(entries.size());
            for (RecordingDisplayOption option : entries) {
                Bitmap captured = ScreenshotCaptureClient.capture(
                        activity.getApplicationContext(), option.displayId, runner);
                previews.add(captured == null ? null : scaleDown(captured, maxPreviewSize));
            }
            mainHandler.post(() -> {
                previewExecutor.shutdownNow();
                if (activity.isFinishing() || activity.isDestroyed()) {
                    recycle(previews);
                    return;
                }
                showDialog(activity, entries, previews, listener);
            });
        });
    }

    private static void showDialog(Activity activity, List<RecordingDisplayOption> entries,
                                   List<Bitmap> previews, Listener listener) {
        final boolean dark = (activity.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        final int textPrimary = dark ? 0xffffffff : 0xff1b1f24;
        final int textSecondary = dark ? 0xffb9c2cc : 0xff5c6670;
        final int rowFill = dark ? 0x14ffffff : 0x0d000000;
        final int rowStroke = dark ? 0x33ffffff : 0x22000000;
        final int selectedFill = dark ? 0x284f8cff : 0x1f4f8cff;
        final int selectedStroke = dark ? 0xaa4f8cff : 0xff2f6fe0;

        LinearLayout list = new LinearLayout(activity);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(dp(activity, 16), dp(activity, 8), dp(activity, 16), dp(activity, 8));

        ScrollView scrollView = new ScrollView(activity);
        scrollView.setFillViewport(true);
        scrollView.addView(list, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        List<LinearLayout> cards = new ArrayList<>();
        final int[] selectedIndex = {entries.isEmpty() ? -1 : 0};

        if (entries.isEmpty()) {
            TextView empty = new TextView(activity);
            empty.setText("当前没有正在运行应用的显示");
            empty.setTextColor(textSecondary);
            empty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(dp(activity, 16), dp(activity, 32),
                    dp(activity, 16), dp(activity, 32));
            list.addView(empty);
        }

        for (int index = 0; index < entries.size(); index++) {
            RecordingDisplayOption option = entries.get(index);
            final int rowIndex = index;
            LinearLayout card = new LinearLayout(activity);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(dp(activity, 8), dp(activity, 8), dp(activity, 8), dp(activity, 8));
            LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            cardLp.bottomMargin = dp(activity, 12);
            card.setClickable(true);
            card.setFocusable(true);

            FrameLayout previewHolder = new FrameLayout(activity);
            previewHolder.setBackground(rounded(0xff111418, 0x22303030, 10f));
            Bitmap previewBitmap = index < previews.size() ? previews.get(index) : null;
            if (previewBitmap != null) {
                ImageView preview = new ImageView(activity);
                preview.setScaleType(ImageView.ScaleType.FIT_CENTER);
                preview.setPadding(dp(activity, 4), dp(activity, 4),
                        dp(activity, 4), dp(activity, 4));
                preview.setImageBitmap(previewBitmap);
                previewHolder.addView(preview, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            } else {
                TextView placeholder = new TextView(activity);
                placeholder.setText("无法获取预览");
                placeholder.setTextColor(0x99ffffff);
                placeholder.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
                placeholder.setGravity(Gravity.CENTER);
                previewHolder.addView(placeholder, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            }
            card.addView(previewHolder, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(activity, 156)));

            LinearLayout info = new LinearLayout(activity);
            info.setOrientation(LinearLayout.HORIZONTAL);
            info.setGravity(Gravity.CENTER_VERTICAL);
            info.setPadding(dp(activity, 2), dp(activity, 8), dp(activity, 2), dp(activity, 2));

            if (option.icon != null) {
                ImageView iconView = new ImageView(activity);
                iconView.setImageDrawable(option.icon);
                LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(
                        dp(activity, 28), dp(activity, 28));
                iconLp.rightMargin = dp(activity, 8);
                info.addView(iconView, iconLp);
            }

            LinearLayout texts = new LinearLayout(activity);
            texts.setOrientation(LinearLayout.VERTICAL);
            TextView label = new TextView(activity);
            label.setText(TextUtils.isEmpty(option.label) ? "显示" : option.label);
            label.setTextColor(textPrimary);
            label.setTypeface(Typeface.DEFAULT_BOLD);
            label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
            label.setSingleLine(true);
            label.setEllipsize(TextUtils.TruncateAt.END);
            texts.addView(label, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            if (!TextUtils.isEmpty(option.detail)) {
                TextView detail = new TextView(activity);
                detail.setText(option.detail);
                detail.setTextColor(textSecondary);
                detail.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
                detail.setSingleLine(true);
                detail.setEllipsize(TextUtils.TruncateAt.END);
                texts.addView(detail, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            }
            info.addView(texts, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            card.addView(info, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            cards.add(card);
            card.setOnClickListener(v -> {
                selectedIndex[0] = rowIndex;
                updateSelection(cards, selectedIndex[0], rowFill, rowStroke,
                        selectedFill, selectedStroke);
            });
            list.addView(card, cardLp);
        }
        updateSelection(cards, selectedIndex[0], rowFill, rowStroke,
                selectedFill, selectedStroke);

        AlertDialog dialog = new AlertDialog.Builder(activity)
                .setTitle("选择要录屏的显示")
                .setView(scrollView)
                .setPositiveButton("开始录屏", null)
                .setNegativeButton("取消", null)
                .create();
        dialog.setOnShowListener(ignored -> {
            Button start = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
            if (start != null) {
                start.setEnabled(selectedIndex[0] >= 0);
                start.setOnClickListener(v -> {
                    int index = selectedIndex[0];
                    if (index < 0 || index >= entries.size()) {
                        return;
                    }
                    RecordingDisplayOption option = entries.get(index);
                    dialog.dismiss();
                    listener.onStartRecording(option);
                });
            }
        });
        dialog.setOnDismissListener(ignored -> recycle(previews));
        dialog.show();
    }

    private static Bitmap scaleDown(Bitmap source, int maxSize) {
        int width = source.getWidth();
        int height = source.getHeight();
        int largest = Math.max(width, height);
        if (largest <= 0 || largest <= maxSize) {
            return source;
        }
        float scale = maxSize / (float) largest;
        int scaledWidth = Math.max(1, Math.round(width * scale));
        int scaledHeight = Math.max(1, Math.round(height * scale));
        Bitmap scaled = Bitmap.createScaledBitmap(source, scaledWidth, scaledHeight, true);
        if (scaled != source) {
            source.recycle();
        }
        return scaled;
    }

    private static void recycle(List<Bitmap> bitmaps) {
        for (Bitmap bitmap : bitmaps) {
            if (bitmap != null && !bitmap.isRecycled()) {
                bitmap.recycle();
            }
        }
        bitmaps.clear();
    }

    private static void updateSelection(List<LinearLayout> cards, int selectedIndex,
                                        int rowFill, int rowStroke,
                                        int selectedFill, int selectedStroke) {
        for (int index = 0; index < cards.size(); index++) {
            boolean selected = index == selectedIndex;
            cards.get(index).setBackground(rounded(
                    selected ? selectedFill : rowFill,
                    selected ? selectedStroke : rowStroke, 12f));
        }
    }

    private static GradientDrawable rounded(int fillColor, int strokeColor, float radiusDp) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setShape(GradientDrawable.RECTANGLE);
        drawable.setColor(fillColor);
        drawable.setStroke(Math.max(1, Math.round(radiusDp / 6f)), strokeColor);
        drawable.setCornerRadius(radiusDp * 3f);
        return drawable;
    }

    private static int dp(Activity activity, float value) {
        return Math.round(value * activity.getResources().getDisplayMetrics().density);
    }
}
