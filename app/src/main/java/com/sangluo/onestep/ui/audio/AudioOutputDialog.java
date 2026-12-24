package com.sangluo.onestep.ui.audio;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import com.sangluo.onestep.R;
import com.sangluo.onestep.feature.audio.AudioOutputController;
import com.sangluo.onestep.ui.OneStepToast;
import com.sangluo.onestep.feature.audio.AudioOutputDevice;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Sound-output picker for the top bar: list the phone's audio outputs, switch the media
 * route and pin the current choice.
 */
public final class AudioOutputDialog {
    private static final String TAG = "OneStep40";
    private static final int PANEL_COLOR = 0xf21b1f24;
    private static final int PANEL_STROKE_COLOR = 0x33ffffff;
    private static final int TEXT_PRIMARY = 0xffffffff;
    private static final int TEXT_SECONDARY = 0xffb9c2cc;
    private static final int TEXT_TERTIARY = 0xff8a94a0;
    private static final int ROW_FILL = 0x12ffffff;
    private static final int ROW_FILL_SELECTED = 0x244f8cff;
    private static final int ROW_STROKE_SELECTED = 0x664f8cff;
    private static final int ACCENT = 0xff4f8cff;
    private static final int WARNING = 0xffffb020;
    private static final int SCRIM_COLOR = 0x99000000;
    private static final float UNMUTE_PERCENT = 5f;
    private static final long REFRESH_INTERVAL_MS = 1000L;
    private static final int APP_VOLUME_MAX = 100;
    private static final long PAGE_TRANSITION_MS = 220L;
    private static final long APP_VOLUME_PERSIST_DEBOUNCE_MS = 160L;
    private static final Typeface BOLD_TYPEFACE =
            Typeface.create("sans-serif-medium", Typeface.BOLD);

    private final Activity activity;
    private final AudioOutputController controller;
    private final AudioManager audioManager;
    private final AudioOutputController.Listener listener = this::rebuild;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final Runnable refreshRunnable = this::refreshWhileShowing;
    private final Runnable flushPendingAppVolumePersistRunnable =
            this::flushPendingAppVolumePersist;

    private AlertDialog dialog;
    private FrameLayout overlayScrim;
    private WindowManager overlayWindowManager;
    private LinearLayout deviceList;
    private FrameLayout pageHost;
    private LinearLayout mainPage;
    private LinearLayout appVolumePage;
    private LinearLayout appVolumeList;
    private boolean appVolumePageVisible;
    private boolean playingAppsQueryInFlight;
    private int pageTransitionGeneration;
    private final Map<String, AppVolumeRowHolder> appVolumeRows = new LinkedHashMap<>();
    private final Map<String, Integer> appVolumePercentByKey = new HashMap<>();
    private final Map<String, Drawable> smallAppIconCache = new HashMap<>();
    private final Map<String, String> appLabelCache = new HashMap<>();
    private final Map<String, Float> pendingAppVolumePersist = new HashMap<>();
    private String playingAppsSignature = "";
    private TextView pinStateView;
    private TextView statusView;
    private ImageView muteButton;
    private SeekBar volumeSeekBar;
    private TextView volumeValueView;
    private int maxVolume = 15;
    private int muteRestoreVolume = -1;
    private boolean mutedByButton;
    private boolean volumeTracking;
    private String lastDeviceSignature = "";
    private final List<AudioOutputDevice> devices = new ArrayList<>();
    private String selectedKey;
    private boolean pinSelected;
    private boolean commandBusy;
    private boolean registered;

    private AudioOutputDialog(Activity activity, AudioOutputController controller) {
        this.activity = activity;
        this.controller = controller;
        this.audioManager = (AudioManager) activity.getSystemService(Context.AUDIO_SERVICE);
    }

    public static void show(Activity activity, AudioOutputController controller) {
        if (activity == null || controller == null || activity.isFinishing()) {
            return;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN_MR1 && activity.isDestroyed()) {
            return;
        }
        new AudioOutputDialog(activity, controller).show();
    }

    private void show() {
        controller.start();
        FrameLayout content = buildContent();
        if (!showOverlay(content)) {
            showDialog(content);
        }
        controller.addListener(listener);
        registered = true;
        controller.refreshOutputAddresses();
        rebuild();
        mainHandler.removeCallbacks(refreshRunnable);
        mainHandler.postDelayed(refreshRunnable, REFRESH_INTERVAL_MS);
    }

    /**
     * Shows the picker in its own overlay window. Floating windows are
     * {@code TYPE_APPLICATION_OVERLAY} windows stacked by insertion order, so an activity
     * dialog stays underneath every one of them; this window is added last, which puts
     * the picker above all of them. Without the overlay app-op there is nothing to sit
     * above, so the plain activity dialog is used instead.
     */
    private boolean showOverlay(View content) {
        if (!Settings.canDrawOverlays(activity)) {
            return false;
        }
        WindowManager manager = activity.getWindowManager();
        if (manager == null) {
            return false;
        }
        FrameLayout scrim = new FrameLayout(activity);
        scrim.setBackgroundColor(SCRIM_COLOR);
        content.setBackground(panelBackground());
        content.setClipToOutline(true);
        content.setElevation(dp(10));
        // Taps inside the panel must not fall through to the scrim and close the page.
        content.setClickable(true);
        int width = Math.min(Math.round(activity.getResources().getDisplayMetrics().widthPixels
                * 0.92f), dp(440));
        scrim.addView(content, new FrameLayout.LayoutParams(width,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        scrim.setOnClickListener(v -> dismiss());
        scrim.setFocusableInTouchMode(true);
        scrim.setOnKeyListener((v, keyCode, event) -> {
            if (keyCode == KeyEvent.KEYCODE_BACK && event.getAction() == KeyEvent.ACTION_UP) {
                if (appVolumePageVisible) {
                    closeAppVolumePage();
                } else {
                    dismiss();
                }
                return true;
            }
            return false;
        });

        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                        | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.START;
        params.setTitle("OneStep sound output");
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            params.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            params.setFitInsetsTypes(0);
        }
        try {
            manager.addView(scrim, params);
        } catch (RuntimeException e) {
            Log.w(TAG, "Sound output overlay rejected: " + e.getClass().getSimpleName());
            content.setBackground(null);
            content.setClickable(false);
            content.setElevation(0f);
            return false;
        }
        overlayScrim = scrim;
        overlayWindowManager = manager;
        scrim.requestFocus();
        return true;
    }

    private void showDialog(View content) {
        dialog = new AlertDialog.Builder(activity)
                .setView(content)
                .create();
        dialog.setOnDismissListener(dialogInterface -> {
            dialog = null;
            onDismissed();
        });
        dialog.setOnKeyListener((dialogInterface, keyCode, event) -> {
            if (keyCode == KeyEvent.KEYCODE_BACK && event.getAction() == KeyEvent.ACTION_UP
                    && appVolumePageVisible) {
                closeAppVolumePage();
                return true;
            }
            return false;
        });
        dialog.show();
        styleWindow();
    }

    private void dismiss() {
        if (dialog != null) {
            dialog.dismiss();
            return;
        }
        FrameLayout scrim = overlayScrim;
        WindowManager manager = overlayWindowManager;
        overlayScrim = null;
        overlayWindowManager = null;
        onDismissed();
        if (scrim != null && manager != null) {
            try {
                manager.removeViewImmediate(scrim);
            } catch (RuntimeException e) {
                Log.w(TAG, "Remove sound output overlay failed: "
                        + e.getClass().getSimpleName());
            }
        }
    }

    private boolean isShowing() {
        return overlayScrim != null || (dialog != null && dialog.isShowing());
    }

    private void onDismissed() {
        mainHandler.removeCallbacks(refreshRunnable);
        flushPendingAppVolumePersist();
        appVolumePageVisible = false;
        if (registered) {
            controller.removeListener(listener);
            registered = false;
        }
    }

    private void styleWindow() {
        Window window = dialog == null ? null : dialog.getWindow();
        if (window == null) {
            return;
        }
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        DisplayMetrics metrics = activity.getResources().getDisplayMetrics();
        int width = Math.min(Math.round(metrics.widthPixels * 0.92f), dp(440));
        WindowManager.LayoutParams params = window.getAttributes();
        params.width = width;
        params.height = ViewGroup.LayoutParams.WRAP_CONTENT;
        params.gravity = Gravity.CENTER;
        window.setAttributes(params);
        View decor = window.getDecorView();
        decor.setBackground(panelBackground());
        decor.setClipToOutline(true);
        decor.setElevation(dp(10));
    }

    private GradientDrawable panelBackground() {
        GradientDrawable background = new GradientDrawable();
        background.setShape(GradientDrawable.RECTANGLE);
        background.setColor(PANEL_COLOR);
        background.setStroke(dp(1), PANEL_STROKE_COLOR);
        background.setCornerRadius(dp(18));
        return background;
    }

    private FrameLayout buildContent() {
        pageHost = new FrameLayout(activity);
        pageHost.setClipChildren(true);
        pageHost.setClickable(true);
        mainPage = buildMainPage();
        appVolumePage = buildAppVolumePage();
        appVolumePage.setVisibility(View.GONE);
        pageHost.addView(mainPage, matchFrame());
        pageHost.addView(appVolumePage, matchFrame());
        return pageHost;
    }

    private LinearLayout buildMainPage() {
        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(16), dp(18), dp(16));

        TextView title = new TextView(activity);
        title.setText("声音输出");
        title.setTextColor(TEXT_PRIMARY);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        title.setTypeface(BOLD_TYPEFACE);
        root.addView(title, matchWrap());

        TextView hint = new TextView(activity);
        hint.setText("选择媒体声音的输出设备；固定后系统自动切换会被拒绝。");
        hint.setTextColor(TEXT_SECONDARY);
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        LinearLayout.LayoutParams hintLp = matchWrap();
        hintLp.topMargin = dp(4);
        root.addView(hint, hintLp);

        LinearLayout.LayoutParams volumeLp = matchWrap();
        volumeLp.topMargin = dp(10);
        root.addView(buildVolumeRow(), volumeLp);

        ScrollView scroll = new ScrollView(activity);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setClipToPadding(false);
        deviceList = new LinearLayout(activity);
        deviceList.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(deviceList, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams scrollLp = matchWrap();
        scrollLp.topMargin = dp(12);
        root.addView(scroll, scrollLp);

        statusView = new TextView(activity);
        statusView.setTextColor(WARNING);
        statusView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        statusView.setVisibility(View.GONE);
        LinearLayout.LayoutParams statusLp = matchWrap();
        statusLp.topMargin = dp(8);
        root.addView(statusView, statusLp);

        root.addView(buildPinRow(), pinRowParams());
        return root;
    }

    private LinearLayout buildAppVolumePage() {
        LinearLayout page = new LinearLayout(activity);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(18), dp(16), dp(18), dp(16));

        LinearLayout header = new LinearLayout(activity);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);

        TextView back = new TextView(activity);
        back.setText("‹ 返回");
        back.setTextColor(ACCENT);
        back.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        back.setTypeface(BOLD_TYPEFACE);
        back.setPadding(0, dp(4), dp(12), dp(4));
        back.setClickable(true);
        back.setFocusable(true);
        back.setContentDescription("返回声音输出");
        back.setOnClickListener(v -> closeAppVolumePage());
        header.addView(back, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView title = new TextView(activity);
        title.setText("应用音量");
        title.setTextColor(TEXT_PRIMARY);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        title.setTypeface(BOLD_TYPEFACE);
        header.addView(title, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        page.addView(header, matchWrap());

        TextView hint = new TextView(activity);
        hint.setText("正在发声的应用；音量仅作用于对应应用。");
        hint.setTextColor(TEXT_SECONDARY);
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        LinearLayout.LayoutParams hintLp = matchWrap();
        hintLp.topMargin = dp(6);
        page.addView(hint, hintLp);

        ScrollView scroll = new ScrollView(activity);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setClipToPadding(false);
        appVolumeList = new LinearLayout(activity);
        appVolumeList.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(appVolumeList, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams scrollLp = matchWrap();
        scrollLp.topMargin = dp(12);
        page.addView(scroll, scrollLp);
        return page;
    }

    private void openAppVolumePage() {
        if (pageHost == null || appVolumePageVisible) {
            return;
        }
        appVolumePageVisible = true;
        controller.ensureAppVolumeFeatureEnabledAsync();
        refreshPlayingApps(true);
        transitionPages(mainPage, appVolumePage, true);
    }

    private void closeAppVolumePage() {
        if (!appVolumePageVisible) {
            return;
        }
        appVolumePageVisible = false;
        flushPendingAppVolumePersist();
        transitionPages(appVolumePage, mainPage, false);
    }

    private void transitionPages(View from, View to, boolean forward) {
        if (pageHost == null || from == null || to == null) {
            return;
        }
        int width = pageHost.getWidth();
        if (width <= 0) {
            width = activity.getResources().getDisplayMetrics().widthPixels;
        }
        final int generation = ++pageTransitionGeneration;
        final View animatingFrom = from;
        final View animatingTo = to;
        animatingFrom.animate().cancel();
        animatingTo.animate().cancel();
        animatingFrom.setVisibility(View.VISIBLE);
        animatingTo.setVisibility(View.VISIBLE);
        animatingFrom.setTranslationX(0f);
        animatingFrom.setAlpha(1f);
        animatingTo.setTranslationX(forward ? width : -width);
        animatingTo.setAlpha(0f);
        DecelerateInterpolator interpolator = new DecelerateInterpolator();
        animatingTo.animate()
                .translationX(0f)
                .alpha(1f)
                .setDuration(PAGE_TRANSITION_MS)
                .setInterpolator(interpolator)
                .start();
        animatingFrom.animate()
                .translationX(forward ? -width : width)
                .alpha(0f)
                .setDuration(PAGE_TRANSITION_MS)
                .setInterpolator(interpolator)
                .withEndAction(() -> {
                    if (generation != pageTransitionGeneration) {
                        return;
                    }
                    animatingFrom.setVisibility(View.GONE);
                    animatingFrom.setTranslationX(0f);
                    animatingFrom.setAlpha(1f);
                })
                .start();
    }

    private LinearLayout buildPinRow() {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(12), dp(10), dp(12), dp(10));
        row.setBackground(roundedBackground(ROW_FILL, 0));
        row.setClickable(true);
        row.setFocusable(true);
        row.setOnClickListener(v -> onPinClicked());

        LinearLayout labels = new LinearLayout(activity);
        labels.setOrientation(LinearLayout.VERTICAL);
        TextView title = new TextView(activity);
        title.setText("固定所选设备");
        title.setTextColor(TEXT_PRIMARY);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        title.setTypeface(BOLD_TYPEFACE);
        labels.addView(title, matchWrap());
        TextView subtitle = new TextView(activity);
        subtitle.setText("拒绝系统自动切换；设备断开时自动放行");
        subtitle.setTextColor(TEXT_TERTIARY);
        subtitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        labels.addView(subtitle, matchWrap());
        row.addView(labels, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        pinStateView = new TextView(activity);
        pinStateView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        pinStateView.setTypeface(BOLD_TYPEFACE);
        pinStateView.setGravity(Gravity.CENTER);
        pinStateView.setPadding(dp(12), dp(5), dp(12), dp(5));
        row.addView(pinStateView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return row;
    }

    private LinearLayout.LayoutParams pinRowParams() {
        LinearLayout.LayoutParams params = matchWrap();
        params.topMargin = dp(12);
        return params;
    }

    // ------------------------------------------------------------------- volume

    private LinearLayout buildVolumeRow() {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(10), dp(6), dp(10), dp(6));
        row.setBackground(roundedBackground(ROW_FILL, 0));

        maxVolume = audioManager == null ? 15
                : Math.max(1, audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC));

        muteButton = new ImageView(activity);
        muteButton.setScaleType(ImageView.ScaleType.CENTER);
        muteButton.setClickable(true);
        muteButton.setFocusable(true);
        muteButton.setBackground(roundedBackground(0x1affffff, 0));
        muteButton.setOnClickListener(v -> toggleMute());
        row.addView(muteButton, new LinearLayout.LayoutParams(dp(34), dp(34)));

        TextView stepDown = buildStepButton("-", "音量减", () -> stepSystemVolume(-1), 30);
        LinearLayout.LayoutParams stepDownLp = new LinearLayout.LayoutParams(dp(30), dp(30));
        stepDownLp.leftMargin = dp(2);
        row.addView(stepDown, stepDownLp);

        volumeSeekBar = new SeekBar(activity);
        volumeSeekBar.setMax(maxVolume);
        volumeSeekBar.setSplitTrack(false);
        volumeSeekBar.setProgressTintList(ColorStateList.valueOf(ACCENT));
        volumeSeekBar.setThumbTintList(ColorStateList.valueOf(TEXT_PRIMARY));
        volumeSeekBar.setProgressBackgroundTintList(ColorStateList.valueOf(0x33ffffff));
        volumeSeekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (fromUser) {
                    applyUserVolume(progress);
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
                volumeTracking = true;
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
                volumeTracking = false;
                syncVolumeUi();
            }
        });
        LinearLayout.LayoutParams seekLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        seekLp.leftMargin = dp(2);
        seekLp.rightMargin = dp(2);
        row.addView(volumeSeekBar, seekLp);

        TextView stepUp = buildStepButton("+", "音量加", () -> stepSystemVolume(1), 30);
        row.addView(stepUp, new LinearLayout.LayoutParams(dp(30), dp(30)));

        TextView appVolumeButton = new TextView(activity);
        appVolumeButton.setText("应用");
        appVolumeButton.setTextColor(ACCENT);
        appVolumeButton.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        appVolumeButton.setTypeface(BOLD_TYPEFACE);
        appVolumeButton.setGravity(Gravity.CENTER);
        appVolumeButton.setSingleLine(true);
        appVolumeButton.setClickable(true);
        appVolumeButton.setFocusable(true);
        appVolumeButton.setContentDescription("分应用设置音量");
        appVolumeButton.setBackground(roundedBackground(0x244f8cff, 0x554f8cff));
        appVolumeButton.setOnClickListener(v -> openAppVolumePage());
        LinearLayout.LayoutParams appVolumeButtonLp =
                new LinearLayout.LayoutParams(dp(36), dp(30));
        appVolumeButtonLp.leftMargin = dp(3);
        row.addView(appVolumeButton, appVolumeButtonLp);

        volumeValueView = new TextView(activity);
        volumeValueView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        volumeValueView.setTypeface(BOLD_TYPEFACE);
        volumeValueView.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        volumeValueView.setMinWidth(dp(32));
        LinearLayout.LayoutParams valueLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        valueLp.leftMargin = dp(3);
        row.addView(volumeValueView, valueLp);
        return row;
    }

    private TextView buildStepButton(String label, String contentDescription,
                                     Runnable action, int sizeDp) {
        TextView button = new TextView(activity);
        button.setText(label);
        button.setTextColor(TEXT_PRIMARY);
        button.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        button.setTypeface(BOLD_TYPEFACE);
        button.setGravity(Gravity.CENTER);
        button.setClickable(true);
        button.setFocusable(true);
        button.setContentDescription(contentDescription);
        button.setBackground(roundedBackground(0x1affffff, 0x22ffffff));
        button.setOnClickListener(v -> action.run());
        return button;
    }

    private void stepSystemVolume(int delta) {
        if (audioManager == null) {
            return;
        }
        maxVolume = Math.max(1, audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC));
        if (volumeSeekBar != null && volumeSeekBar.getMax() != maxVolume) {
            volumeSeekBar.setMax(maxVolume);
        }
        int current = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC);
        if (isMutedNow(current)) {
            current = 0;
        }
        int target = Math.max(0, Math.min(maxVolume, current + delta));
        applyUserVolume(target);
        if (volumeSeekBar != null) {
            volumeSeekBar.setProgress(target);
        }
    }

    private void applyUserVolume(int progress) {
        if (audioManager == null) {
            return;
        }
        int volume = Math.max(0, Math.min(maxVolume, progress));
        if (audioManager.isStreamMute(AudioManager.STREAM_MUSIC)) {
            try {
                audioManager.adjustStreamVolume(AudioManager.STREAM_MUSIC,
                        AudioManager.ADJUST_UNMUTE, 0);
            } catch (RuntimeException ignored) {
            }
        }
        mutedByButton = false;
        // A slider parked at the far left is the mute state; unmuting then starts at 5%.
        muteRestoreVolume = volume > 0 ? volume : -1;
        try {
            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, volume, 0);
        } catch (RuntimeException ignored) {
        }
        updateVolumeViews(volume <= 0, volume);
    }

    private void toggleMute() {
        if (audioManager == null) {
            return;
        }
        int volume = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC);
        if (!isMutedNow(volume)) {
            muteRestoreVolume = Math.max(1, Math.min(maxVolume, volume));
            mutedByButton = true;
            try {
                audioManager.adjustStreamVolume(AudioManager.STREAM_MUSIC,
                        AudioManager.ADJUST_MUTE, 0);
                if (!audioManager.isStreamMute(AudioManager.STREAM_MUSIC)) {
                    audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0);
                }
            } catch (RuntimeException ignored) {
            }
            volumeSeekBar.setProgress(0);
            updateVolumeViews(true, 0);
            return;
        }
        try {
            audioManager.adjustStreamVolume(AudioManager.STREAM_MUSIC,
                    AudioManager.ADJUST_UNMUTE, 0);
        } catch (RuntimeException ignored) {
        }
        // Unmuting after a button mute returns to the stored level; unmuting after the
        // slider was dragged to zero starts at 5% of the range.
        int restore = mutedByButton && muteRestoreVolume > 0
                ? muteRestoreVolume
                : volume > 0 ? volume : volumeFromPercent(UNMUTE_PERCENT);
        restore = Math.max(1, Math.min(maxVolume, restore));
        mutedByButton = false;
        muteRestoreVolume = restore;
        try {
            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, restore, 0);
        } catch (RuntimeException ignored) {
        }
        volumeSeekBar.setProgress(restore);
        updateVolumeViews(false, restore);
    }

    private boolean isMutedNow(int volume) {
        return mutedByButton || volume <= 0
                || audioManager.isStreamMute(AudioManager.STREAM_MUSIC);
    }

    private int volumeFromPercent(float percent) {
        return Math.max(1, Math.min(maxVolume,
                Math.round(maxVolume * percent / 100f)));
    }

    private void syncVolumeUi() {
        if (audioManager == null || volumeSeekBar == null) {
            return;
        }
        maxVolume = Math.max(1, audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC));
        if (volumeSeekBar.getMax() != maxVolume) {
            volumeSeekBar.setMax(maxVolume);
        }
        int volume = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC);
        boolean muted = isMutedNow(volume);
        if (!volumeTracking) {
            volumeSeekBar.setProgress(muted ? 0 : Math.min(maxVolume, Math.max(0, volume)));
        }
        updateVolumeViews(muted, muted ? 0 : volume);
    }

    private void updateVolumeViews(boolean muted, int volume) {
        if (muteButton != null) {
            muteButton.setImageResource(muted
                    ? R.drawable.ic_audio_output_muted : R.drawable.top_nav_audio_output);
            muteButton.setImageTintList(ColorStateList.valueOf(
                    muted ? TEXT_TERTIARY : TEXT_PRIMARY));
            muteButton.setContentDescription(muted ? "取消静音" : "静音");
        }
        if (volumeValueView != null) {
            int percent = muted ? 0 : Math.round(
                    Math.min(maxVolume, Math.max(0, volume)) * 100f / maxVolume);
            volumeValueView.setText(muted ? "静音" : percent + "%");
            volumeValueView.setTextColor(muted ? TEXT_SECONDARY : TEXT_TERTIARY);
        }
    }

    // --------------------------------------------------------- app volumes

    private void refreshPlayingApps(boolean force) {
        if (appVolumeList == null || playingAppsQueryInFlight) {
            return;
        }
        playingAppsQueryInFlight = true;
        controller.queryActiveMediaApps(activeApps -> {
            playingAppsQueryInFlight = false;
            if (!isShowing() || !appVolumePageVisible) {
                return;
            }
            List<PlayingApp> latest = resolvePlayingApps(activeApps);
            String signature = playingAppsSignature(latest);
            if (!force && signature.equals(playingAppsSignature)) {
                syncAppVolumeRows();
                return;
            }
            playingAppsSignature = signature;
            appVolumeList.removeAllViews();
            appVolumeRows.clear();
            if (latest.isEmpty()) {
                TextView empty = new TextView(activity);
                empty.setText("当前没有正在发声的应用");
                empty.setTextColor(TEXT_TERTIARY);
                empty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
                empty.setGravity(Gravity.CENTER);
                empty.setPadding(0, dp(24), 0, dp(24));
                appVolumeList.addView(empty, matchWrap());
                return;
            }
            for (PlayingApp app : latest) {
                AppVolumeRowHolder holder = buildAppVolumeRow(app);
                appVolumeRows.put(app.key, holder);
                appVolumeList.addView(holder.row);
            }
        });
    }

    private List<PlayingApp> resolvePlayingApps(
            List<AudioOutputController.ActiveMediaApp> activeApps) {
        List<PlayingApp> result = new ArrayList<>();
        if (activeApps == null || activeApps.isEmpty()) {
            return result;
        }
        PackageManager packageManager = activity.getPackageManager();
        Map<String, PlayingApp> unique = new LinkedHashMap<>();
        for (AudioOutputController.ActiveMediaApp active : activeApps) {
            if (active == null || active.uid <= 0 || packageManager == null) {
                continue;
            }
            String[] packages;
            try {
                packages = packageManager.getPackagesForUid(active.uid);
            } catch (RuntimeException error) {
                continue;
            }
            if (packages == null || packages.length == 0
                    || TextUtils.isEmpty(packages[0])) {
                continue;
            }
            String packageName = packages[0];
            if ("android".equals(packageName)
                    || "com.android.systemui".equals(packageName)) {
                continue;
            }
            String key = packageName + "@" + active.uid;
            if (unique.containsKey(key)) {
                continue;
            }
            String label = loadAppLabel(packageManager, packageName);
            Drawable icon = loadSmallAppIcon(packageManager, packageName);
            if (TextUtils.isEmpty(label) || icon == null) {
                continue;
            }
            unique.put(key, new PlayingApp(key, packageName, active.uid, label, icon));
        }
        result.addAll(unique.values());
        Collections.sort(result, (first, second) ->
                String.CASE_INSENSITIVE_ORDER.compare(first.label, second.label));
        return result;
    }

    private String playingAppsSignature(List<PlayingApp> apps) {
        StringBuilder builder = new StringBuilder();
        for (PlayingApp app : apps) {
            builder.append(app.key).append('|').append(app.label).append(';');
        }
        return builder.toString();
    }

    private String loadAppLabel(PackageManager packageManager, String packageName) {
        if (appLabelCache.containsKey(packageName)) {
            return appLabelCache.get(packageName);
        }
        String label = null;
        try {
            ApplicationInfo info = packageManager.getApplicationInfo(packageName, 0);
            CharSequence value = info.loadLabel(packageManager);
            label = value == null ? packageName : value.toString();
        } catch (Throwable ignored) {
        }
        appLabelCache.put(packageName, label);
        return label;
    }

    private Drawable loadSmallAppIcon(PackageManager packageManager, String packageName) {
        if (smallAppIconCache.containsKey(packageName)) {
            return smallAppIconCache.get(packageName);
        }
        try {
            Drawable icon = packageManager.getApplicationIcon(packageName);
            int size = dp(30);
            Bitmap bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(bitmap);
            Rect oldBounds = new Rect(icon.getBounds());
            icon.setBounds(0, 0, size, size);
            icon.draw(canvas);
            icon.setBounds(oldBounds);
            Drawable small = new BitmapDrawable(activity.getResources(), bitmap);
            smallAppIconCache.put(packageName, small);
            return small;
        } catch (Throwable error) {
            Log.w(TAG, "Unable to load app icon for " + packageName, error);
            return null;
        }
    }

    private AppVolumeRowHolder buildAppVolumeRow(PlayingApp app) {
        Integer existing = appVolumePercentByKey.get(app.key);
        boolean firstSeen = existing == null;
        int percent = existing == null
                ? Math.round(controller.loadAppVolumeGain(app.packageName) * 100f)
                : existing;
        percent = Math.max(0, Math.min(APP_VOLUME_MAX, percent));
        if (firstSeen) {
            appVolumePercentByKey.put(app.key, percent);
        }
        final AppVolumeRowHolder holder = new AppVolumeRowHolder(
                app.key, app.packageName, app.uid, app.label, percent);

        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(10), dp(8), dp(8), dp(8));
        row.setBackground(roundedBackground(ROW_FILL, 0));
        holder.row = row;

        ImageView icon = new ImageView(activity);
        icon.setImageDrawable(app.icon);
        icon.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        icon.setContentDescription(app.label);
        row.addView(icon, new LinearLayout.LayoutParams(dp(30), dp(30)));

        holder.seekBar = new SeekBar(activity);
        holder.seekBar.setMax(APP_VOLUME_MAX);
        holder.seekBar.setProgress(percent);
        holder.seekBar.setSplitTrack(false);
        holder.seekBar.setProgressTintList(ColorStateList.valueOf(ACCENT));
        holder.seekBar.setThumbTintList(ColorStateList.valueOf(TEXT_PRIMARY));
        holder.seekBar.setProgressBackgroundTintList(ColorStateList.valueOf(0x33ffffff));
        holder.seekBar.setContentDescription(app.label + "音量");
        holder.seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (fromUser) {
                    applyAppVolumePercent(holder, progress, false);
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
                holder.tracking = true;
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
                holder.tracking = false;
                flushPendingAppVolumePersist();
            }
        });
        LinearLayout.LayoutParams seekLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        seekLp.leftMargin = dp(8);
        seekLp.rightMargin = dp(4);
        row.addView(holder.seekBar, seekLp);

        holder.percentView = new TextView(activity);
        holder.percentView.setText(percent + "%");
        holder.percentView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        holder.percentView.setTypeface(BOLD_TYPEFACE);
        holder.percentView.setTextColor(TEXT_SECONDARY);
        holder.percentView.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        holder.percentView.setMinWidth(dp(36));
        LinearLayout.LayoutParams percentLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        percentLp.rightMargin = dp(4);
        row.addView(holder.percentView, percentLp);

        TextView minus = buildStepButton("-", app.label + "音量减",
                () -> applyAppVolumePercent(holder, holder.percent - 1, true), 28);
        row.addView(minus, new LinearLayout.LayoutParams(dp(28), dp(28)));

        TextView plus = buildStepButton("+", app.label + "音量加",
                () -> applyAppVolumePercent(holder, holder.percent + 1, true), 28);
        LinearLayout.LayoutParams plusLp = new LinearLayout.LayoutParams(dp(28), dp(28));
        plusLp.leftMargin = dp(3);
        row.addView(plus, plusLp);

        LinearLayout.LayoutParams rowLp = matchWrap();
        rowLp.bottomMargin = dp(6);
        row.setLayoutParams(rowLp);

        if (firstSeen) {
            controller.applyAppVolumeGain(app.packageName, app.uid, percent / 100f);
        }
        return holder;
    }

    private void syncAppVolumeRows() {
        for (AppVolumeRowHolder holder : appVolumeRows.values()) {
            Integer percent = appVolumePercentByKey.get(holder.key);
            if (percent == null) {
                continue;
            }
            int value = Math.max(0, Math.min(APP_VOLUME_MAX, percent));
            holder.percent = value;
            if (holder.percentView != null) {
                holder.percentView.setText(value + "%");
            }
            if (holder.seekBar != null && !holder.tracking
                    && holder.seekBar.getProgress() != value) {
                holder.seekBar.setProgress(value);
            }
        }
    }

    private void applyAppVolumePercent(AppVolumeRowHolder holder, int percent,
                                       boolean persistNow) {
        if (holder == null) {
            return;
        }
        int clamped = Math.max(0, Math.min(APP_VOLUME_MAX, percent));
        holder.percent = clamped;
        appVolumePercentByKey.put(holder.key, clamped);
        if (holder.percentView != null) {
            holder.percentView.setText(clamped + "%");
        }
        if (holder.seekBar != null && holder.seekBar.getProgress() != clamped) {
            holder.seekBar.setProgress(clamped);
        }
        float gain = clamped / (float) APP_VOLUME_MAX;
        controller.applyAppVolumeGain(holder.packageName, holder.uid, gain);
        if (persistNow) {
            pendingAppVolumePersist.remove(holder.packageName);
            controller.persistAppVolumeGain(holder.packageName, gain);
        } else {
            pendingAppVolumePersist.put(holder.packageName, gain);
            mainHandler.removeCallbacks(flushPendingAppVolumePersistRunnable);
            mainHandler.postDelayed(flushPendingAppVolumePersistRunnable,
                    APP_VOLUME_PERSIST_DEBOUNCE_MS);
        }
    }

    private void flushPendingAppVolumePersist() {
        mainHandler.removeCallbacks(flushPendingAppVolumePersistRunnable);
        if (pendingAppVolumePersist.isEmpty()) {
            return;
        }
        Map<String, Float> snapshot = new HashMap<>(pendingAppVolumePersist);
        pendingAppVolumePersist.clear();
        for (Map.Entry<String, Float> entry : snapshot.entrySet()) {
            controller.persistAppVolumeGain(entry.getKey(), entry.getValue());
        }
    }

    private static final class PlayingApp {
        final String key;
        final String packageName;
        final int uid;
        final String label;
        final Drawable icon;

        PlayingApp(String key, String packageName, int uid, String label, Drawable icon) {
            this.key = key;
            this.packageName = packageName;
            this.uid = uid;
            this.label = label;
            this.icon = icon;
        }
    }

    private static final class AppVolumeRowHolder {
        final String key;
        final String packageName;
        final int uid;
        final String label;
        int percent;
        boolean tracking;
        LinearLayout row;
        SeekBar seekBar;
        TextView percentView;

        AppVolumeRowHolder(String key, String packageName, int uid, String label,
                           int percent) {
            this.key = key;
            this.packageName = packageName;
            this.uid = uid;
            this.label = label;
            this.percent = percent;
        }
    }

    // ------------------------------------------------------------------ rebuild

    private void rebuild() {
        if (!isShowing() || deviceList == null) {
            return;
        }
        devices.clear();
        devices.addAll(controller.connectedOutputs());
        AudioOutputDevice pinned = controller.getPinnedOutput();
        AudioOutputDevice current = controller.currentOutput();
        pinSelected = pinned != null;
        if (pinned != null && containsKey(pinned.key())) {
            selectedKey = pinned.key();
        } else if (!pinSelected) {
            if (current != null && containsKey(current.key())) {
                selectedKey = current.key();
            } else if (!containsKey(selectedKey)) {
                selectedKey = devices.isEmpty() ? null : devices.get(0).key();
            }
        }

        deviceList.removeAllViews();
        if (devices.isEmpty()) {
            TextView empty = new TextView(activity);
            empty.setText("没有检测到可选择的音频输出");
            empty.setTextColor(TEXT_TERTIARY);
            empty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(0, dp(20), 0, dp(20));
            deviceList.addView(empty, matchWrap());
        } else {
            for (AudioOutputDevice device : devices) {
                deviceList.addView(buildDeviceRow(device, current));
            }
        }
        updatePinView();
        updateStatusView(pinned);
        syncVolumeUi();
        lastDeviceSignature = deviceSignature(devices, pinned, current);
    }

    /**
     * Keeps the open picker live. Device callbacks usually arrive immediately, but some
     * OEM builds miss profile-only switches (for example Bluetooth handoff), so the page
     * also polls while it is visible. Rows are only rebuilt when the device set, the
     * pinned choice or the routed output actually changed; otherwise just the volume
     * section is synced so scrolling and touches are not interrupted.
     */
    private void refreshWhileShowing() {
        if (!isShowing()) {
            return;
        }
        List<AudioOutputDevice> latest = controller.connectedOutputs();
        AudioOutputDevice pinned = controller.getPinnedOutput();
        AudioOutputDevice current = controller.currentOutput();
        if (deviceSignature(latest, pinned, current).equals(lastDeviceSignature)) {
            syncVolumeUi();
        } else {
            // The routed/pinned device or the device list changed; also refresh the
            // privileged address lookup so a newly connected unit gets its real MAC.
            controller.refreshOutputAddresses();
            rebuild();
        }
        if (appVolumePageVisible) {
            refreshPlayingApps(false);
        }
        mainHandler.postDelayed(refreshRunnable, REFRESH_INTERVAL_MS);
    }

    private String deviceSignature(List<AudioOutputDevice> list, AudioOutputDevice pinned,
                                   AudioOutputDevice current) {
        StringBuilder signature = new StringBuilder();
        for (AudioOutputDevice device : list) {
            signature.append(device.key()).append('|').append(device.name).append(';');
        }
        signature.append("#pin=").append(pinned == null ? "" : pinned.key())
                .append("#cur=").append(current == null ? "" : current.key());
        return signature.toString();
    }

    private View buildDeviceRow(AudioOutputDevice device, AudioOutputDevice current) {
        boolean selected = device.matchesKey(selectedKey);
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(12), dp(10), dp(12), dp(10));
        row.setBackground(roundedBackground(selected ? ROW_FILL_SELECTED : ROW_FILL,
                selected ? ROW_STROKE_SELECTED : 0));
        row.setClickable(true);
        row.setFocusable(true);
        row.setOnClickListener(v -> onDeviceClicked(device));

        TextView radio = new TextView(activity);
        radio.setText(selected ? "●" : "○");
        radio.setTextColor(selected ? ACCENT : TEXT_TERTIARY);
        radio.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        radio.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams radioLp = new LinearLayout.LayoutParams(dp(20),
                ViewGroup.LayoutParams.WRAP_CONTENT);
        radioLp.rightMargin = dp(10);
        row.addView(radio, radioLp);

        LinearLayout labels = new LinearLayout(activity);
        labels.setOrientation(LinearLayout.VERTICAL);
        TextView name = new TextView(activity);
        name.setText(device.name);
        name.setTextColor(TEXT_PRIMARY);
        name.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        labels.addView(name, matchWrap());
        TextView subtitle = new TextView(activity);
        subtitle.setText(device.subtitle());
        subtitle.setTextColor(TEXT_TERTIARY);
        subtitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        subtitle.setSingleLine(true);
        subtitle.setEllipsize(TextUtils.TruncateAt.END);
        labels.addView(subtitle, matchWrap());
        row.addView(labels, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        if (current != null && device.matchesKey(current.key())) {
            TextView badge = new TextView(activity);
            badge.setText("当前");
            badge.setTextColor(ACCENT);
            badge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
            badge.setTypeface(BOLD_TYPEFACE);
            badge.setGravity(Gravity.CENTER);
            badge.setPadding(dp(8), dp(3), dp(8), dp(3));
            badge.setBackground(roundedBackground(0x244f8cff, 0x554f8cff));
            row.addView(badge, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        LinearLayout.LayoutParams rowLp = matchWrap();
        rowLp.bottomMargin = dp(6);
        row.setLayoutParams(rowLp);
        return row;
    }

    private void updatePinView() {
        if (pinStateView == null) {
            return;
        }
        pinStateView.setText(pinSelected ? "已固定" : "未固定");
        pinStateView.setTextColor(pinSelected ? TEXT_PRIMARY : TEXT_TERTIARY);
        pinStateView.setBackground(roundedBackground(
                pinSelected ? 0xff2f6fe0 : 0x1affffff, pinSelected ? 0 : 0x33ffffff));
    }

    private void updateStatusView(AudioOutputDevice pinned) {
        if (statusView == null) {
            return;
        }
        String message = null;
        if (pinned != null && !containsKey(pinned.key())) {
            message = "已固定的 " + pinned.name + " 未连接，系统默认输出已放行；重新连接后会自动切回。";
        } else if (Boolean.FALSE.equals(controller.isCommandSupported())) {
            message = "当前系统不支持声音输出切换（cmd audio 不可用）。";
        }
        statusView.setText(message);
        statusView.setVisibility(message == null ? View.GONE : View.VISIBLE);
    }

    // -------------------------------------------------------------------- taps

    private void onDeviceClicked(AudioOutputDevice device) {
        if (commandBusy) {
            OneStepToast.makeText(activity, "正在切换音频设备…", Toast.LENGTH_SHORT).show();
            return;
        }
        selectedKey = device.key();
        rebuild();
        setBusy(true);
        AudioOutputController.ResultCallback callback = this::onCommandResult;
        if (pinSelected) {
            controller.pin(device, callback);
        } else {
            controller.selectOnce(device, callback);
        }
    }

    private void onPinClicked() {
        if (commandBusy) {
            OneStepToast.makeText(activity, "正在切换音频设备…", Toast.LENGTH_SHORT).show();
            return;
        }
        setBusy(true);
        AudioOutputController.ResultCallback callback = this::onCommandResult;
        if (pinSelected) {
            controller.unpin(callback);
            return;
        }
        AudioOutputDevice selected = findSelected();
        if (selected == null) {
            setBusy(false);
            OneStepToast.makeText(activity, "请先选择一个音频设备", Toast.LENGTH_SHORT).show();
            return;
        }
        controller.pin(selected, callback);
    }

    private void onCommandResult(boolean success, String message) {
        setBusy(false);
        if (!activity.isFinishing()) {
            OneStepToast.makeText(activity, message, success ? Toast.LENGTH_SHORT : Toast.LENGTH_LONG)
                    .show();
        }
        rebuild();
    }

    private void setBusy(boolean busy) {
        commandBusy = busy;
    }

    // ----------------------------------------------------------------- helpers

    private AudioOutputDevice findSelected() {
        for (AudioOutputDevice device : devices) {
            if (device.matchesKey(selectedKey)) {
                return device;
            }
        }
        return null;
    }

    private boolean containsKey(String key) {
        if (key == null) {
            return false;
        }
        for (AudioOutputDevice device : devices) {
            if (device.matchesKey(key)) {
                return true;
            }
        }
        return false;
    }

    private GradientDrawable roundedBackground(int fill, int stroke) {
        GradientDrawable background = new GradientDrawable();
        background.setShape(GradientDrawable.RECTANGLE);
        background.setColor(fill);
        background.setCornerRadius(dp(12));
        if (stroke != 0) {
            background.setStroke(dp(1), stroke);
        }
        return background;
    }

    private LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private FrameLayout.LayoutParams matchFrame() {
        return new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private int dp(float value) {
        return Math.round(value * activity.getResources().getDisplayMetrics().density);
    }
}
