package com.sangluo.onestep.ui.floatingball;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

import java.util.Collections;
import java.util.List;

/**
 * Full-screen, non-interactive overlay that paints the expanded ring. It only takes
 * touch events while the ring is in the locked (click-to-select) state.
 */
public final class FloatingBallOverlayView extends View {
    public interface TouchListener {
        boolean onOverlayTouch(FloatingBallOverlayView view, MotionEvent event);
    }

    /** Mouse pointer movement over the expanded ring. */
    public interface HoverListener {
        void onOverlayHover(FloatingBallOverlayView view, MotionEvent event);
    }

    private static final int SCRIM_COLOR = 0x99000000;
    private static final int ITEM_BACKGROUND = 0xe61f2328;
    /** Light coin behind ring apps so they stand apart from the workspace icons. */
    private static final int APP_ITEM_BACKGROUND = 0xffeef0f3;
    private static final int APP_ITEM_SHADOW = 0x66000000;
    private static final int APP_ITEM_RIM = 0x26000000;
    private static final int ADD_BACKGROUND = 0xe62f7df6;
    private static final int SCREEN_OCR_BACKGROUND_LIGHT = 0xff4cc9b8;
    private static final int SCREEN_OCR_BACKGROUND_DARK = 0xff1c7a70;
    private static final int KILL_BACKGROUND_LIGHT = 0xffff5f57;
    private static final int KILL_BACKGROUND_DARK = 0xffb3261e;
    private static final int SCREENSHOT_BACKGROUND_LIGHT = 0xff5b9bff;
    private static final int SCREENSHOT_BACKGROUND_DARK = 0xff2557d6;
    private static final int SCREEN_RECORD_BACKGROUND_LIGHT = 0xffff4d4f;
    private static final int SCREEN_RECORD_BACKGROUND_DARK = 0xffc41a1e;
    private static final int NOTIFICATION_BACKGROUND_LIGHT = 0xffe8a33d;
    private static final int NOTIFICATION_BACKGROUND_DARK = 0xffb57515;
    private static final int BACKGROUND_ACTION_LIGHT = 0xff8b7cf6;
    private static final int BACKGROUND_ACTION_DARK = 0xff5b49c9;
    private static final int EFFICIENT_LAYOUT_LIGHT = 0xff4f9cf0;
    private static final int EFFICIENT_LAYOUT_DARK = 0xff23558f;
    private static final int TASK_MANAGER_LIGHT = 0xff8bc34a;
    private static final int TASK_MANAGER_DARK = 0xff4c7a1f;
    private static final int NOTE_BACKGROUND_LIGHT = 0xffe0618a;
    private static final int NOTE_BACKGROUND_DARK = 0xffa83360;
    private static final int TRANSLATE_BACKGROUND_LIGHT = 0xff6f9bff;
    private static final int TRANSLATE_BACKGROUND_DARK = 0xff2d4fa3;
    private static final int WINDOW_LAUNCH_ON_LIGHT = 0xff34c759;
    private static final int WINDOW_LAUNCH_ON_DARK = 0xff1b7a35;
    private static final int WINDOW_LAUNCH_OFF_LIGHT = 0xff9a9aa0;
    private static final int WINDOW_LAUNCH_OFF_DARK = 0xff55555c;
    private static final int ITEM_STROKE = 0x55ffffff;
    private static final int HIGHLIGHT_STROKE = 0xffffffff;
    private static final int ACTIVE_MAIN_STROKE = 0xff34c759;
    private static final int OPENED_DOT_COLOR = 0xff0a84ff;
    private static final long EXPAND_DURATION_MS = 160L;
    private static final long COLLAPSE_DURATION_MS = 120L;

    private final Paint scrimPaint = new Paint();
    private final Paint itemBackgroundPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint itemStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint itemShadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint appItemRimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint highlightPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint accentPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glyphPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint labelBackgroundPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ocrBackgroundPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ocrGlyphPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint killBackgroundPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint killGlyphPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint screenshotBackgroundPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint screenshotGlyphPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint screenRecordBackgroundPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint screenRecordGlyphPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint screenRecordDotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint notificationBackgroundPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint notificationGlyphPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint backgroundActionBackgroundPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint backgroundActionGlyphPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint efficientLayoutBackgroundPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint efficientLayoutGlyphPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint taskManagerBackgroundPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint taskManagerGlyphPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint noteBackgroundPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint noteGlyphPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint translateBackgroundPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint translateGlyphPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint windowLaunchBackgroundPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint windowLaunchGlyphPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF labelRect = new RectF();
    private final RectF screenshotBodyRect = new RectF();
    private final RectF notePageRect = new RectF();
    private final Path bellPath = new Path();

    private List<FloatingBallItem> items = Collections.emptyList();
    private String layerLabel = "";
    private float centerX;
    private float centerY;
    private float radiusPx;
    private float itemRadiusPx;
    private int highlighted = -1;
    private boolean ocrHighlighted;
    private boolean killHighlighted;
    private boolean screenshotHighlighted;
    private boolean screenRecordHighlighted;
    private boolean notificationHighlighted;
    private boolean backgroundActionHighlighted;
    private boolean efficientLayoutHighlighted;
    private boolean taskManagerHighlighted;
    private boolean noteHighlighted;
    private boolean translateHighlighted;
    private boolean windowLaunchHighlighted;
    private boolean windowLaunchEnabled;
    private float progress;
    private boolean interactive;
    private ValueAnimator animator;
    private TouchListener touchListener;
    private HoverListener hoverListener;

    public FloatingBallOverlayView(Context context) {
        super(context);
        setWillNotDraw(false);
        setClickable(false);
        setFocusable(false);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        setBackgroundColor(Color.TRANSPARENT);

        scrimPaint.setColor(SCRIM_COLOR);
        itemBackgroundPaint.setStyle(Paint.Style.FILL);
        itemStrokePaint.setStyle(Paint.Style.STROKE);
        itemStrokePaint.setStrokeWidth(dp(1));
        itemStrokePaint.setColor(ITEM_STROKE);
        itemShadowPaint.setStyle(Paint.Style.FILL);
        itemShadowPaint.setColor(APP_ITEM_SHADOW);
        appItemRimPaint.setStyle(Paint.Style.STROKE);
        appItemRimPaint.setStrokeWidth(dp(1));
        appItemRimPaint.setColor(APP_ITEM_RIM);
        highlightPaint.setStyle(Paint.Style.STROKE);
        highlightPaint.setStrokeWidth(dp(2));
        highlightPaint.setColor(HIGHLIGHT_STROKE);
        accentPaint.setStyle(Paint.Style.STROKE);
        accentPaint.setStrokeWidth(dp(2));
        accentPaint.setColor(ACTIVE_MAIN_STROKE);
        glyphPaint.setColor(Color.WHITE);
        glyphPaint.setTextAlign(Paint.Align.CENTER);
        glyphPaint.setTextSize(dp(18));
        glyphPaint.setTypeface(Typeface.DEFAULT_BOLD);
        labelPaint.setColor(0xffffffff);
        labelPaint.setTextAlign(Paint.Align.CENTER);
        labelPaint.setTextSize(sp(13));
        labelPaint.setShadowLayer(dp(2), 0, dp(1), 0xaa000000);
        labelBackgroundPaint.setColor(0xcc000000);
        dotPaint.setStyle(Paint.Style.FILL);
        dotPaint.setColor(OPENED_DOT_COLOR);
        ocrGlyphPaint.setStyle(Paint.Style.STROKE);
        ocrGlyphPaint.setColor(Color.WHITE);
        ocrGlyphPaint.setStrokeWidth(dp(2.2f));
        ocrGlyphPaint.setStrokeCap(Paint.Cap.ROUND);
        ocrGlyphPaint.setStrokeJoin(Paint.Join.ROUND);
        killGlyphPaint.setStyle(Paint.Style.STROKE);
        killGlyphPaint.setColor(Color.WHITE);
        killGlyphPaint.setStrokeWidth(dp(2.2f));
        killGlyphPaint.setStrokeCap(Paint.Cap.ROUND);
        killGlyphPaint.setStrokeJoin(Paint.Join.ROUND);
        screenshotGlyphPaint.setStyle(Paint.Style.STROKE);
        screenshotGlyphPaint.setColor(Color.WHITE);
        screenshotGlyphPaint.setStrokeWidth(dp(1.8f));
        screenshotGlyphPaint.setStrokeCap(Paint.Cap.ROUND);
        screenshotGlyphPaint.setStrokeJoin(Paint.Join.ROUND);
        screenRecordGlyphPaint.setStyle(Paint.Style.STROKE);
        screenRecordGlyphPaint.setColor(Color.WHITE);
        screenRecordGlyphPaint.setStrokeWidth(dp(1.9f));
        screenRecordDotPaint.setStyle(Paint.Style.FILL);
        screenRecordDotPaint.setColor(Color.WHITE);
        notificationGlyphPaint.setStyle(Paint.Style.STROKE);
        notificationGlyphPaint.setColor(Color.WHITE);
        notificationGlyphPaint.setStrokeWidth(dp(1.9f));
        notificationGlyphPaint.setStrokeCap(Paint.Cap.ROUND);
        notificationGlyphPaint.setStrokeJoin(Paint.Join.ROUND);
        backgroundActionGlyphPaint.setStyle(Paint.Style.STROKE);
        backgroundActionGlyphPaint.setColor(Color.WHITE);
        backgroundActionGlyphPaint.setStrokeWidth(dp(1.9f));
        backgroundActionGlyphPaint.setStrokeCap(Paint.Cap.ROUND);
        backgroundActionGlyphPaint.setStrokeJoin(Paint.Join.ROUND);
        efficientLayoutGlyphPaint.setStyle(Paint.Style.STROKE);
        efficientLayoutGlyphPaint.setColor(Color.WHITE);
        efficientLayoutGlyphPaint.setStrokeWidth(dp(1.9f));
        efficientLayoutGlyphPaint.setStrokeCap(Paint.Cap.ROUND);
        efficientLayoutGlyphPaint.setStrokeJoin(Paint.Join.ROUND);
        taskManagerGlyphPaint.setStyle(Paint.Style.STROKE);
        taskManagerGlyphPaint.setColor(Color.WHITE);
        taskManagerGlyphPaint.setStrokeWidth(dp(1.9f));
        taskManagerGlyphPaint.setStrokeCap(Paint.Cap.ROUND);
        taskManagerGlyphPaint.setStrokeJoin(Paint.Join.ROUND);
        noteGlyphPaint.setStyle(Paint.Style.STROKE);
        noteGlyphPaint.setColor(Color.WHITE);
        noteGlyphPaint.setStrokeWidth(dp(1.7f));
        noteGlyphPaint.setStrokeCap(Paint.Cap.ROUND);
        noteGlyphPaint.setStrokeJoin(Paint.Join.ROUND);
        translateGlyphPaint.setColor(Color.WHITE);
        translateGlyphPaint.setTextAlign(Paint.Align.CENTER);
        translateGlyphPaint.setTextSize(dp(15));
        translateGlyphPaint.setTypeface(Typeface.DEFAULT_BOLD);
        windowLaunchGlyphPaint.setColor(Color.WHITE);
        windowLaunchGlyphPaint.setTextAlign(Paint.Align.CENTER);
        windowLaunchGlyphPaint.setTextSize(dp(14));
        windowLaunchGlyphPaint.setTypeface(Typeface.DEFAULT_BOLD);
        windowLaunchGlyphPaint.setStyle(Paint.Style.FILL);
    }

    public void setTouchListener(TouchListener listener) {
        touchListener = listener;
    }

    public void setHoverListener(HoverListener listener) {
        hoverListener = listener;
    }

    public void setRing(List<FloatingBallItem> ringItems, String label,
                        float centerX, float centerY, float radiusPx, float itemRadiusPx) {
        this.items = ringItems == null ? Collections.<FloatingBallItem>emptyList() : ringItems;
        this.layerLabel = label == null ? "" : label;
        this.centerX = centerX;
        this.centerY = centerY;
        this.radiusPx = radiusPx;
        this.itemRadiusPx = itemRadiusPx;
        this.highlighted = -1;
        this.ocrHighlighted = false;
        this.killHighlighted = false;
        this.screenshotHighlighted = false;
        this.screenRecordHighlighted = false;
        this.notificationHighlighted = false;
        this.backgroundActionHighlighted = false;
        this.efficientLayoutHighlighted = false;
        this.taskManagerHighlighted = false;
        this.noteHighlighted = false;
        this.translateHighlighted = false;
        this.windowLaunchHighlighted = false;
        invalidate();
    }

    public void setHighlight(int index) {
        if (highlighted == index) {
            return;
        }
        highlighted = index;
        invalidate();
    }

    public void setOcrHighlighted(boolean highlighted) {
        if (ocrHighlighted == highlighted) {
            return;
        }
        ocrHighlighted = highlighted;
        invalidate();
    }

    public void setKillHighlighted(boolean highlighted) {
        if (killHighlighted == highlighted) {
            return;
        }
        killHighlighted = highlighted;
        invalidate();
    }

    public void setScreenshotHighlighted(boolean highlighted) {
        if (screenshotHighlighted == highlighted) {
            return;
        }
        screenshotHighlighted = highlighted;
        invalidate();
    }

    public void setScreenRecordHighlighted(boolean highlighted) {
        if (screenRecordHighlighted == highlighted) {
            return;
        }
        screenRecordHighlighted = highlighted;
        invalidate();
    }

    public void setNotificationHighlighted(boolean highlighted) {
        if (notificationHighlighted == highlighted) {
            return;
        }
        notificationHighlighted = highlighted;
        invalidate();
    }

    public void setBackgroundActionHighlighted(boolean highlighted) {
        if (backgroundActionHighlighted == highlighted) {
            return;
        }
        backgroundActionHighlighted = highlighted;
        invalidate();
    }

    public void setEfficientLayoutHighlighted(boolean highlighted) {
        if (efficientLayoutHighlighted == highlighted) {
            return;
        }
        efficientLayoutHighlighted = highlighted;
        invalidate();
    }

    public void setTaskManagerHighlighted(boolean highlighted) {
        if (taskManagerHighlighted == highlighted) {
            return;
        }
        taskManagerHighlighted = highlighted;
        invalidate();
    }

    public void setNoteHighlighted(boolean highlighted) {
        if (noteHighlighted == highlighted) {
            return;
        }
        noteHighlighted = highlighted;
        invalidate();
    }

    public void setTranslateHighlighted(boolean highlighted) {
        if (translateHighlighted == highlighted) {
            return;
        }
        translateHighlighted = highlighted;
        invalidate();
    }

    public void setWindowLaunchHighlighted(boolean highlighted) {
        if (windowLaunchHighlighted == highlighted) {
            return;
        }
        windowLaunchHighlighted = highlighted;
        invalidate();
    }

    /** On = every app launches as a floating window; tinted green, slash when off. */
    public void setWindowLaunchEnabled(boolean enabled) {
        if (windowLaunchEnabled == enabled) {
            return;
        }
        windowLaunchEnabled = enabled;
        invalidate();
    }

    public void setInteractive(boolean interactive) {
        this.interactive = interactive;
        setClickable(interactive);
        setFocusable(interactive);
    }

    public void playExpand() {
        cancelAnimation();
        setVisibility(VISIBLE);
        animateProgress(1f, EXPAND_DURATION_MS, null);
    }

    public void playCollapse() {
        cancelAnimation();
        animateProgress(0f, COLLAPSE_DURATION_MS, () -> {
            if (progress <= 0f) {
                setVisibility(GONE);
                items = Collections.emptyList();
                highlighted = -1;
                ocrHighlighted = false;
                killHighlighted = false;
                screenshotHighlighted = false;
                screenRecordHighlighted = false;
                notificationHighlighted = false;
                backgroundActionHighlighted = false;
                efficientLayoutHighlighted = false;
                taskManagerHighlighted = false;
                noteHighlighted = false;
                translateHighlighted = false;
                windowLaunchHighlighted = false;
                invalidate();
            }
        });
    }

    private void animateProgress(float target, long duration, Runnable onEnd) {
        animator = ValueAnimator.ofFloat(progress, target);
        animator.setDuration(duration);
        animator.setInterpolator(new DecelerateInterpolator());
        animator.addUpdateListener(animation -> {
            progress = (float) animation.getAnimatedValue();
            invalidate();
        });
        if (onEnd != null) {
            animator.addListener(new AnimatorListenerAdapter() {
                private boolean cancelled;

                @Override
                public void onAnimationCancel(Animator animation) {
                    cancelled = true;
                }

                @Override
                public void onAnimationEnd(Animator animation) {
                    if (!cancelled) {
                        onEnd.run();
                    }
                }
            });
        }
        animator.start();
    }

    private void cancelAnimation() {
        if (animator != null) {
            animator.cancel();
            animator = null;
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (items.isEmpty() || progress <= 0.01f) {
            return;
        }
        float eased = progress;
        scrimPaint.setAlpha((int) (Color.alpha(SCRIM_COLOR) * eased));
        canvas.drawRect(0, 0, getWidth(), getHeight(), scrimPaint);

        float radius = radiusPx * (0.6f + 0.4f * eased);
        float[] centers = FloatingBallLayoutPolicy.computeCenters(
                centerX, centerY, radius, items.size());

        int layer = canvas.saveLayerAlpha(0, 0, getWidth(), getHeight(),
                (int) (255 * eased));
        for (int index = 0; index < items.size(); index++) {
            drawItem(canvas, items.get(index), index,
                    centers[index * 2], centers[index * 2 + 1]);
        }
        if (centers.length >= 2) {
            drawScreenOcr(canvas, centers[0], centers[1]);
            drawKill(canvas, centers[0], centers[1]);
            drawScreenshot(canvas, centers[0], centers[1]);
            drawScreenRecord(canvas, centers[0], centers[1]);
            drawNotification(canvas, centers[0], centers[1]);
            drawBackgroundAction(canvas, centers[0], centers[1]);
            drawEfficientLayout(canvas, centers[0], centers[1]);
            drawTaskManager(canvas, centers[0], centers[1]);
            drawNote(canvas, centers[0], centers[1]);
            drawTranslate(canvas, centers[0], centers[1]);
            drawWindowLaunch(canvas, centers[0], centers[1]);
        }
        canvas.restoreToCount(layer);

        drawCaption(canvas, eased);
    }

    private void drawItem(Canvas canvas, FloatingBallItem item, int index,
                          float cx, float cy) {
        boolean highlightedItem = index == highlighted;
        boolean appItem = item.kind == FloatingBallItem.Kind.OPENED_APP
                || item.kind == FloatingBallItem.Kind.PINNED_APP;
        float baseRadius = item.kind == FloatingBallItem.Kind.SWITCH
                ? itemRadiusPx * 0.82f : itemRadiusPx;
        float drawRadius = highlightedItem ? baseRadius * 1.12f : baseRadius;

        if (appItem) {
            canvas.drawCircle(cx, cy + dp(2), drawRadius, itemShadowPaint);
        }
        itemBackgroundPaint.setColor(item.kind == FloatingBallItem.Kind.ADD
                ? ADD_BACKGROUND : appItem ? APP_ITEM_BACKGROUND : ITEM_BACKGROUND);
        canvas.drawCircle(cx, cy, drawRadius, itemBackgroundPaint);
        canvas.drawCircle(cx, cy, drawRadius,
                appItem ? appItemRimPaint : itemStrokePaint);
        if (highlightedItem) {
            canvas.drawCircle(cx, cy, drawRadius + dp(3), highlightPaint);
        } else if (item.kind == FloatingBallItem.Kind.OPENED_APP && item.activeMain) {
            canvas.drawCircle(cx, cy, drawRadius, accentPaint);
        }

        switch (item.kind) {
            case SWITCH:
                canvas.drawText("⇄", cx, textBaseline(cy), glyphPaint);
                break;
            case ADD:
                canvas.drawText("+", cx, textBaseline(cy), glyphPaint);
                break;
            default:
                drawIcon(canvas, item.app == null ? null : item.app.icon, cx, cy, drawRadius);
                break;
        }
        if (item.kind == FloatingBallItem.Kind.PINNED_APP && item.alreadyOpen) {
            canvas.drawCircle(cx + drawRadius * 0.62f, cy - drawRadius * 0.62f,
                    dp(3.5f), dotPaint);
        }
    }

    private void drawIcon(Canvas canvas, Drawable icon, float cx, float cy, float radius) {
        if (icon == null) {
            return;
        }
        int size = Math.round(radius * 1.3f);
        icon.setBounds(Math.round(cx - size / 2f), Math.round(cy - size / 2f),
                Math.round(cx + size / 2f), Math.round(cy + size / 2f));
        icon.draw(canvas);
    }

    /**
     * 识屏 control: drawn to the switch's right and below it, in both layers, so it
     * never takes a ring app slot and never covers the apps beside the switch.
     */
    private void drawScreenOcr(Canvas canvas, float switchCx, float switchCy) {
        float cx = FloatingBallLayoutPolicy.ocrCenterX(switchCx, itemRadiusPx);
        float cy = FloatingBallLayoutPolicy.ocrCenterY(
                switchCy, itemRadiusPx, getHeight());
        float baseRadius = itemRadiusPx * 0.86f;
        float drawRadius = ocrHighlighted ? baseRadius * 1.12f : baseRadius;

        ocrBackgroundPaint.setShader(new LinearGradient(
                cx - drawRadius, cy - drawRadius, cx + drawRadius, cy + drawRadius,
                SCREEN_OCR_BACKGROUND_LIGHT, SCREEN_OCR_BACKGROUND_DARK,
                Shader.TileMode.CLAMP));
        canvas.drawCircle(cx, cy, drawRadius, ocrBackgroundPaint);
        ocrBackgroundPaint.setShader(null);
        canvas.drawCircle(cx, cy, drawRadius, itemStrokePaint);
        if (ocrHighlighted) {
            canvas.drawCircle(cx, cy, drawRadius + dp(3), highlightPaint);
        }
        drawOcrGlyph(canvas, cx, cy, drawRadius);
    }

    /**
     * 杀死应用 control: the 识屏 control's mirror on the switch's left, in both layers,
     * so it never takes a ring app slot and never covers the apps beside the switch.
     */
    private void drawKill(Canvas canvas, float switchCx, float switchCy) {
        float cx = FloatingBallLayoutPolicy.killCenterX(switchCx, itemRadiusPx);
        float cy = FloatingBallLayoutPolicy.killCenterY(
                switchCy, itemRadiusPx, getHeight());
        float baseRadius = itemRadiusPx * 0.86f;
        float drawRadius = killHighlighted ? baseRadius * 1.12f : baseRadius;

        killBackgroundPaint.setShader(new LinearGradient(
                cx - drawRadius, cy - drawRadius, cx + drawRadius, cy + drawRadius,
                KILL_BACKGROUND_LIGHT, KILL_BACKGROUND_DARK,
                Shader.TileMode.CLAMP));
        canvas.drawCircle(cx, cy, drawRadius, killBackgroundPaint);
        killBackgroundPaint.setShader(null);
        canvas.drawCircle(cx, cy, drawRadius, itemStrokePaint);
        if (killHighlighted) {
            canvas.drawCircle(cx, cy, drawRadius + dp(3), highlightPaint);
        }
        drawKillGlyph(canvas, cx, cy, drawRadius);
    }

    /**
     * 截图 control: diagonally above the 识屏 control, in both layers, so it never takes a
     * ring app slot.
     */
    private void drawScreenshot(Canvas canvas, float switchCx, float switchCy) {
        float cx = FloatingBallLayoutPolicy.screenshotCenterX(switchCx, itemRadiusPx);
        float cy = FloatingBallLayoutPolicy.screenshotCenterY(
                switchCy, itemRadiusPx, getHeight());
        float baseRadius = itemRadiusPx * 0.86f;
        float drawRadius = screenshotHighlighted ? baseRadius * 1.12f : baseRadius;

        screenshotBackgroundPaint.setShader(new LinearGradient(
                cx - drawRadius, cy - drawRadius, cx + drawRadius, cy + drawRadius,
                SCREENSHOT_BACKGROUND_LIGHT, SCREENSHOT_BACKGROUND_DARK,
                Shader.TileMode.CLAMP));
        canvas.drawCircle(cx, cy, drawRadius, screenshotBackgroundPaint);
        screenshotBackgroundPaint.setShader(null);
        canvas.drawCircle(cx, cy, drawRadius, itemStrokePaint);
        if (screenshotHighlighted) {
            canvas.drawCircle(cx, cy, drawRadius + dp(3), highlightPaint);
        }
        drawScreenshotGlyph(canvas, cx, cy, drawRadius);
    }

    /**
     * 录屏 control: directly above the 截图 control, in both layers, so it never takes a
     * ring app slot.
     */
    private void drawScreenRecord(Canvas canvas, float switchCx, float switchCy) {
        float cx = FloatingBallLayoutPolicy.screenRecordCenterX(switchCx, itemRadiusPx);
        float cy = FloatingBallLayoutPolicy.screenRecordCenterY(
                switchCy, itemRadiusPx, getHeight());
        float baseRadius = itemRadiusPx * 0.86f;
        float drawRadius = screenRecordHighlighted ? baseRadius * 1.12f : baseRadius;

        screenRecordBackgroundPaint.setShader(new LinearGradient(
                cx - drawRadius, cy - drawRadius, cx + drawRadius, cy + drawRadius,
                SCREEN_RECORD_BACKGROUND_LIGHT, SCREEN_RECORD_BACKGROUND_DARK,
                Shader.TileMode.CLAMP));
        canvas.drawCircle(cx, cy, drawRadius, screenRecordBackgroundPaint);
        screenRecordBackgroundPaint.setShader(null);
        canvas.drawCircle(cx, cy, drawRadius, itemStrokePaint);
        if (screenRecordHighlighted) {
            canvas.drawCircle(cx, cy, drawRadius + dp(3), highlightPaint);
        }
        drawScreenRecordGlyph(canvas, cx, cy, drawRadius);
    }

    /**
     * 放入后台 control: above the 杀死应用 control, on the left, in both layers, so it
     * never takes a ring app slot.
     */
    private void drawBackgroundAction(Canvas canvas, float switchCx, float switchCy) {
        float cx = FloatingBallLayoutPolicy.backgroundCenterX(switchCx, itemRadiusPx);
        float cy = FloatingBallLayoutPolicy.backgroundCenterY(
                switchCy, itemRadiusPx, getHeight());
        float baseRadius = itemRadiusPx * 0.86f;
        float drawRadius = backgroundActionHighlighted ? baseRadius * 1.12f : baseRadius;

        backgroundActionBackgroundPaint.setShader(new LinearGradient(
                cx - drawRadius, cy - drawRadius, cx + drawRadius, cy + drawRadius,
                BACKGROUND_ACTION_LIGHT, BACKGROUND_ACTION_DARK, Shader.TileMode.CLAMP));
        canvas.drawCircle(cx, cy, drawRadius, backgroundActionBackgroundPaint);
        backgroundActionBackgroundPaint.setShader(null);
        canvas.drawCircle(cx, cy, drawRadius, itemStrokePaint);
        if (backgroundActionHighlighted) {
            canvas.drawCircle(cx, cy, drawRadius + dp(3), highlightPaint);
        }
        drawBackgroundActionGlyph(canvas, cx, cy, drawRadius);
    }

    /**
     * 高效布局 control: directly above the 放入后台 control, on the left, in both layers,
     * so it never takes a ring app slot.
     */
    private void drawEfficientLayout(Canvas canvas, float switchCx, float switchCy) {
        float cx = FloatingBallLayoutPolicy.efficientLayoutCenterX(switchCx, itemRadiusPx);
        float cy = FloatingBallLayoutPolicy.efficientLayoutCenterY(
                switchCy, itemRadiusPx, getHeight());
        float baseRadius = itemRadiusPx * 0.86f;
        float drawRadius = efficientLayoutHighlighted ? baseRadius * 1.12f : baseRadius;

        efficientLayoutBackgroundPaint.setShader(new LinearGradient(
                cx - drawRadius, cy - drawRadius, cx + drawRadius, cy + drawRadius,
                EFFICIENT_LAYOUT_LIGHT, EFFICIENT_LAYOUT_DARK, Shader.TileMode.CLAMP));
        canvas.drawCircle(cx, cy, drawRadius, efficientLayoutBackgroundPaint);
        efficientLayoutBackgroundPaint.setShader(null);
        canvas.drawCircle(cx, cy, drawRadius, itemStrokePaint);
        if (efficientLayoutHighlighted) {
            canvas.drawCircle(cx, cy, drawRadius + dp(3), highlightPaint);
        }
        drawEfficientLayoutGlyph(canvas, cx, cy, drawRadius);
    }

    /** Four tiles: the layout canvas made of small windows. */
    private void drawEfficientLayoutGlyph(Canvas canvas, float cx, float cy, float radius) {
        float half = radius * 0.46f;
        float gap = radius * 0.08f;
        float left = cx - half;
        float right = cx + half;
        float top = cy - half;
        float bottom = cy + half;
        float midX = cx;
        float midY = cy;
        canvas.drawRect(left, top, midX - gap, midY - gap, efficientLayoutGlyphPaint);
        canvas.drawRect(midX + gap, top, right, midY - gap, efficientLayoutGlyphPaint);
        canvas.drawRect(left, midY + gap, midX - gap, bottom, efficientLayoutGlyphPaint);
        canvas.drawRect(midX + gap, midY + gap, right, bottom, efficientLayoutGlyphPaint);
    }

    /** Tray with a downward arrow: minimize the app into the background. */
    private void drawBackgroundActionGlyph(Canvas canvas, float cx, float cy, float radius) {
        float halfWidth = radius * 0.42f;
        float trayY = cy + radius * 0.32f;
        canvas.drawLine(cx - halfWidth, trayY - radius * 0.20f,
                cx - halfWidth, trayY, backgroundActionGlyphPaint);
        canvas.drawLine(cx - halfWidth, trayY, cx + halfWidth, trayY,
                backgroundActionGlyphPaint);
        canvas.drawLine(cx + halfWidth, trayY, cx + halfWidth, trayY - radius * 0.20f,
                backgroundActionGlyphPaint);
        canvas.drawLine(cx, cy - radius * 0.46f, cx, cy + radius * 0.16f,
                backgroundActionGlyphPaint);
        canvas.drawLine(cx - radius * 0.20f, cy - radius * 0.06f,
                cx, cy + radius * 0.16f, backgroundActionGlyphPaint);
        canvas.drawLine(cx + radius * 0.20f, cy - radius * 0.06f,
                cx, cy + radius * 0.16f, backgroundActionGlyphPaint);
    }

    /**
     * 任务管理 control: below the 杀死应用 control, on the left, in both layers, so it
     * never takes a ring app slot.
     */
    private void drawTaskManager(Canvas canvas, float switchCx, float switchCy) {
        float cx = FloatingBallLayoutPolicy.taskManagerCenterX(switchCx, itemRadiusPx);
        float cy = FloatingBallLayoutPolicy.taskManagerCenterY(
                switchCy, itemRadiusPx, getHeight());
        float baseRadius = itemRadiusPx * 0.86f;
        float drawRadius = taskManagerHighlighted ? baseRadius * 1.12f : baseRadius;

        taskManagerBackgroundPaint.setShader(new LinearGradient(
                cx - drawRadius, cy - drawRadius, cx + drawRadius, cy + drawRadius,
                TASK_MANAGER_LIGHT, TASK_MANAGER_DARK, Shader.TileMode.CLAMP));
        canvas.drawCircle(cx, cy, drawRadius, taskManagerBackgroundPaint);
        taskManagerBackgroundPaint.setShader(null);
        canvas.drawCircle(cx, cy, drawRadius, itemStrokePaint);
        if (taskManagerHighlighted) {
            canvas.drawCircle(cx, cy, drawRadius + dp(3), highlightPaint);
        }
        drawTaskManagerGlyph(canvas, cx, cy, drawRadius);
    }

    /** List glyph: three bulleted rows. */
    private void drawTaskManagerGlyph(Canvas canvas, float cx, float cy, float radius) {
        float bulletX = cx - radius * 0.34f;
        float lineStart = cx - radius * 0.14f;
        float lineEnd = cx + radius * 0.40f;
        float[] offsets = {-radius * 0.26f, 0f, radius * 0.26f};
        for (float offset : offsets) {
            canvas.drawCircle(bulletX, cy + offset, radius * 0.055f, taskManagerGlyphPaint);
            canvas.drawLine(lineStart, cy + offset, lineEnd, cy + offset,
                    taskManagerGlyphPaint);
        }
    }

    /**
     * 记笔记 control: between the 任务管理 and 通知 controls, in both layers, so it
     * never takes a ring app slot.
     */
    private void drawNote(Canvas canvas, float switchCx, float switchCy) {
        float cx = FloatingBallLayoutPolicy.noteCenterX(switchCx);
        float cy = FloatingBallLayoutPolicy.noteCenterY(
                switchCy, itemRadiusPx, getHeight());
        float baseRadius = itemRadiusPx * 0.86f;
        float drawRadius = noteHighlighted ? baseRadius * 1.12f : baseRadius;

        noteBackgroundPaint.setShader(new LinearGradient(
                cx - drawRadius, cy - drawRadius, cx + drawRadius, cy + drawRadius,
                NOTE_BACKGROUND_LIGHT, NOTE_BACKGROUND_DARK, Shader.TileMode.CLAMP));
        canvas.drawCircle(cx, cy, drawRadius, noteBackgroundPaint);
        noteBackgroundPaint.setShader(null);
        canvas.drawCircle(cx, cy, drawRadius, itemStrokePaint);
        if (noteHighlighted) {
            canvas.drawCircle(cx, cy, drawRadius + dp(3), highlightPaint);
        }
        drawNoteGlyph(canvas, cx, cy, drawRadius);
    }

    /** Note page glyph: rounded sheet with three ruled lines. */
    private void drawNoteGlyph(Canvas canvas, float cx, float cy, float radius) {
        float halfWidth = radius * 0.34f;
        notePageRect.set(cx - halfWidth, cy - radius * 0.42f,
                cx + halfWidth, cy + radius * 0.42f);
        canvas.drawRoundRect(notePageRect, radius * 0.10f, radius * 0.10f, noteGlyphPaint);
        float inset = radius * 0.15f;
        canvas.drawLine(cx - halfWidth + inset, cy - radius * 0.17f,
                cx + halfWidth - inset, cy - radius * 0.17f, noteGlyphPaint);
        canvas.drawLine(cx - halfWidth + inset, cy + radius * 0.02f,
                cx + halfWidth - inset, cy + radius * 0.02f, noteGlyphPaint);
        canvas.drawLine(cx - halfWidth + inset, cy + radius * 0.21f,
                cx + halfWidth - inset, cy + radius * 0.21f, noteGlyphPaint);
    }

    /**
     * 翻译 control: directly above the 记笔记 control, in both layers, so it never
     * takes a ring app slot.
     */
    private void drawTranslate(Canvas canvas, float switchCx, float switchCy) {
        float cx = FloatingBallLayoutPolicy.translateCenterX(switchCx);
        float cy = FloatingBallLayoutPolicy.translateCenterY(
                switchCy, itemRadiusPx, getHeight());
        float baseRadius = itemRadiusPx * 0.86f;
        float drawRadius = translateHighlighted ? baseRadius * 1.12f : baseRadius;

        translateBackgroundPaint.setShader(new LinearGradient(
                cx - drawRadius, cy - drawRadius, cx + drawRadius, cy + drawRadius,
                TRANSLATE_BACKGROUND_LIGHT, TRANSLATE_BACKGROUND_DARK,
                Shader.TileMode.CLAMP));
        canvas.drawCircle(cx, cy, drawRadius, translateBackgroundPaint);
        translateBackgroundPaint.setShader(null);
        canvas.drawCircle(cx, cy, drawRadius, itemStrokePaint);
        if (translateHighlighted) {
            canvas.drawCircle(cx, cy, drawRadius + dp(3), highlightPaint);
        }
        Paint.FontMetrics metrics = translateGlyphPaint.getFontMetrics();
        float baseline = cy - (metrics.ascent + metrics.descent) / 2f;
        canvas.drawText("译", cx, baseline, translateGlyphPaint);
    }

    /**
     * 小窗启动 control: left of the 截图 control, in both layers, so it never takes a
     * ring app slot. Green while on; grey with a slash while off.
     */
    private void drawWindowLaunch(Canvas canvas, float switchCx, float switchCy) {
        float cx = FloatingBallLayoutPolicy.windowLaunchCenterX(switchCx, itemRadiusPx);
        float cy = FloatingBallLayoutPolicy.windowLaunchCenterY(
                switchCy, itemRadiusPx, getHeight());
        float baseRadius = itemRadiusPx * 0.86f;
        float drawRadius = windowLaunchHighlighted ? baseRadius * 1.12f : baseRadius;
        int light = windowLaunchEnabled ? WINDOW_LAUNCH_ON_LIGHT : WINDOW_LAUNCH_OFF_LIGHT;
        int dark = windowLaunchEnabled ? WINDOW_LAUNCH_ON_DARK : WINDOW_LAUNCH_OFF_DARK;

        windowLaunchBackgroundPaint.setShader(new LinearGradient(
                cx - drawRadius, cy - drawRadius, cx + drawRadius, cy + drawRadius,
                light, dark, Shader.TileMode.CLAMP));
        canvas.drawCircle(cx, cy, drawRadius, windowLaunchBackgroundPaint);
        windowLaunchBackgroundPaint.setShader(null);
        canvas.drawCircle(cx, cy, drawRadius, itemStrokePaint);
        if (windowLaunchHighlighted) {
            canvas.drawCircle(cx, cy, drawRadius + dp(3), highlightPaint);
        }
        Paint.FontMetrics metrics = windowLaunchGlyphPaint.getFontMetrics();
        float baseline = cy - (metrics.ascent + metrics.descent) / 2f;
        canvas.drawText("窗", cx, baseline, windowLaunchGlyphPaint);
        if (!windowLaunchEnabled) {
            float slash = drawRadius * 0.72f;
            canvas.drawLine(cx - slash, cy + slash, cx + slash, cy - slash,
                    noteGlyphPaint);
        }
    }

    /**
     * 通知 control: below the 识屏 control, on the right, in both layers, so it never
     * takes a ring app slot.
     */
    private void drawNotification(Canvas canvas, float switchCx, float switchCy) {
        float cx = FloatingBallLayoutPolicy.notificationCenterX(switchCx, itemRadiusPx);
        float cy = FloatingBallLayoutPolicy.notificationCenterY(
                switchCy, itemRadiusPx, getHeight());
        float baseRadius = itemRadiusPx * 0.86f;
        float drawRadius = notificationHighlighted ? baseRadius * 1.12f : baseRadius;

        notificationBackgroundPaint.setShader(new LinearGradient(
                cx - drawRadius, cy - drawRadius, cx + drawRadius, cy + drawRadius,
                NOTIFICATION_BACKGROUND_LIGHT, NOTIFICATION_BACKGROUND_DARK,
                Shader.TileMode.CLAMP));
        canvas.drawCircle(cx, cy, drawRadius, notificationBackgroundPaint);
        notificationBackgroundPaint.setShader(null);
        canvas.drawCircle(cx, cy, drawRadius, itemStrokePaint);
        if (notificationHighlighted) {
            canvas.drawCircle(cx, cy, drawRadius + dp(3), highlightPaint);
        }
        drawNotificationGlyph(canvas, cx, cy, drawRadius);
    }

    /** Bell glyph: domed body, flared rim and a clapper. */
    private void drawNotificationGlyph(Canvas canvas, float cx, float cy, float radius) {
        bellPath.reset();
        bellPath.moveTo(cx - radius * 0.44f, cy + radius * 0.26f);
        bellPath.lineTo(cx - radius * 0.29f, cy + radius * 0.10f);
        bellPath.lineTo(cx - radius * 0.29f, cy - radius * 0.16f);
        bellPath.quadTo(cx - radius * 0.26f, cy - radius * 0.44f,
                cx, cy - radius * 0.46f);
        bellPath.quadTo(cx + radius * 0.26f, cy - radius * 0.44f,
                cx + radius * 0.29f, cy - radius * 0.16f);
        bellPath.lineTo(cx + radius * 0.29f, cy + radius * 0.10f);
        bellPath.lineTo(cx + radius * 0.44f, cy + radius * 0.26f);
        bellPath.close();
        canvas.drawPath(bellPath, notificationGlyphPaint);
        canvas.drawCircle(cx, cy + radius * 0.37f, radius * 0.07f,
                notificationGlyphPaint);
    }

    /** Record glyph: an outlined lens with a solid centre dot. */
    private void drawScreenRecordGlyph(Canvas canvas, float cx, float cy, float radius) {
        canvas.drawCircle(cx, cy, radius * 0.38f, screenRecordGlyphPaint);
        canvas.drawCircle(cx, cy, radius * 0.20f, screenRecordDotPaint);
    }

    /** Camera glyph: rounded body, top bump and a lens. */
    private void drawScreenshotGlyph(Canvas canvas, float cx, float cy, float radius) {
        float halfWidth = radius * 0.46f;
        float halfHeight = radius * 0.34f;
        screenshotBodyRect.set(cx - halfWidth, cy - halfHeight,
                cx + halfWidth, cy + halfHeight);
        canvas.drawRoundRect(screenshotBodyRect, radius * 0.16f, radius * 0.16f,
                screenshotGlyphPaint);
        canvas.drawRoundRect(cx - radius * 0.18f, cy - radius * 0.52f,
                cx + radius * 0.18f, cy - radius * 0.28f,
                radius * 0.08f, radius * 0.08f, screenshotGlyphPaint);
        canvas.drawCircle(cx, cy, radius * 0.21f, screenshotGlyphPaint);
    }

    /** Cross glyph: kill/close. */
    private void drawKillGlyph(Canvas canvas, float cx, float cy, float radius) {
        float half = radius * 0.40f;
        canvas.drawLine(cx - half, cy - half, cx + half, cy + half, killGlyphPaint);
        canvas.drawLine(cx - half, cy + half, cx + half, cy - half, killGlyphPaint);
    }

    /** View-finder frame with a lens in the middle: screen recognition. */
    private void drawOcrGlyph(Canvas canvas, float cx, float cy, float radius) {
        float half = radius * 0.52f;
        float arm = radius * 0.30f;
        float left = cx - half;
        float right = cx + half;
        float top = cy - half;
        float bottom = cy + half;

        canvas.drawLine(left, top + arm, left, top, ocrGlyphPaint);
        canvas.drawLine(left, top, left + arm, top, ocrGlyphPaint);
        canvas.drawLine(right - arm, top, right, top, ocrGlyphPaint);
        canvas.drawLine(right, top, right, top + arm, ocrGlyphPaint);
        canvas.drawLine(left, bottom - arm, left, bottom, ocrGlyphPaint);
        canvas.drawLine(left, bottom, left + arm, bottom, ocrGlyphPaint);
        canvas.drawLine(right - arm, bottom, right, bottom, ocrGlyphPaint);
        canvas.drawLine(right, bottom, right, bottom - arm, ocrGlyphPaint);
        canvas.drawCircle(cx, cy, radius * 0.25f, ocrGlyphPaint);
    }

    private void drawCaption(Canvas canvas, float alpha) {
        FloatingBallItem highlightedItem = highlighted >= 0 && highlighted < items.size()
                ? items.get(highlighted) : null;
        String text = screenRecordHighlighted ? "录屏"
                : screenshotHighlighted ? "截图"
                : killHighlighted ? "杀死应用"
                : ocrHighlighted ? "识屏"
                : notificationHighlighted ? "通知"
                : backgroundActionHighlighted ? "放入后台"
                : efficientLayoutHighlighted ? "高效布局"
                : taskManagerHighlighted ? "任务管理"
                : translateHighlighted ? "翻译"
                : windowLaunchHighlighted
                        ? (windowLaunchEnabled ? "关闭小窗启动" : "开启小窗启动")
                : noteHighlighted ? "记笔记"
                : highlightedItem != null && !TextUtils.isEmpty(highlightedItem.label())
                        ? highlightedItem.label() : layerLabel;
        if (TextUtils.isEmpty(text)) {
            return;
        }
        float paddingH = dp(12);
        float paddingV = dp(6);
        float textWidth = labelPaint.measureText(text);
        Paint.FontMetrics metrics = labelPaint.getFontMetrics();
        float textHeight = metrics.descent - metrics.ascent;
        float cy = getHeight() - dp(48);
        labelRect.set(centerX - textWidth / 2f - paddingH, cy - textHeight / 2f - paddingV,
                centerX + textWidth / 2f + paddingH, cy + textHeight / 2f + paddingV);
        labelBackgroundPaint.setAlpha((int) (0xcc * alpha));
        canvas.drawRoundRect(labelRect, dp(10), dp(10), labelBackgroundPaint);
        labelPaint.setAlpha((int) (255 * alpha));
        canvas.drawText(text, centerX, cy - (metrics.ascent + metrics.descent) / 2f, labelPaint);
    }

    private float textBaseline(float cy) {
        Paint.FontMetrics metrics = glyphPaint.getFontMetrics();
        return cy - (metrics.ascent + metrics.descent) / 2f;
    }

    @Override
    public boolean dispatchHoverEvent(MotionEvent event) {
        if (interactive && hoverListener != null) {
            hoverListener.onOverlayHover(this, event);
        }
        return super.dispatchHoverEvent(event);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (interactive && touchListener != null) {
            return touchListener.onOverlayTouch(this, event);
        }
        return false;
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }

    private float sp(float value) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, value,
                getResources().getDisplayMetrics());
    }
}
