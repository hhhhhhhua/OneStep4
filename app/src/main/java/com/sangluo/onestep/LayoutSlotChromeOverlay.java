package com.sangluo.onestep;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Build;
import android.os.IBinder;
import android.util.Log;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;

/**
 * Slot-level chrome overlay for a OneStep slot hosting an opened 高效布局.
 *
 * <p>Matches the per-window chrome: a thin white handle line sits at the top centre of
 * the slot. Hovering with a mouse (or tapping) the handle opens a compact vertical list
 * below it with the "旋转内容方向" icon; the list folds away one second after the pointer
 * leaves. Tapping the icon rotates all small windows of the layout together (display-only
 * rotation + rescale), leaving every hosted virtual-display resolution untouched.</p>
 */
final class LayoutSlotChromeOverlay {
    private static final String TAG = "OneStep40";

    interface Host {
        Context context();

        WindowManager windowManager();

        IBinder windowToken();

        int dp(float value);

        /** Tap on the rotate content icon. */
        void onRotateContent();
    }

    private static final float HANDLE_BAR_HEIGHT_DP = 2.1f;
    private static final float HANDLE_BAR_WIDTH_RATIO = 0.6f;
    private static final int HANDLE_HEIGHT_DP = 8;
    private static final float HANDLE_DOT_TOP_DP = 5f;
    private static final int TOOLBAR_GAP_DP = 2;
    private static final int TOOLBAR_ROW_HEIGHT_DP = 30;
    private static final int TOOLBAR_ROW_COUNT = 1;
    private static final int TOOLBAR_VERTICAL_PADDING_DP = 4;
    private static final int TOOLBAR_WIDTH_DP = 92;
    private static final float TOOLBAR_RADIUS_DP = 12f;
    private static final long TOOLBAR_HOVER_HIDE_DELAY_MS = 1000L;

    private static final int TITLE_BAR_COLOR = 0xf22b3038;
    private static final int CARD_STROKE = 0x33ffffff;
    private static final int BUTTON_TEXT_COLOR = 0xffcdd3dc;
    private static final int HANDLE_LINE_COLOR = 0x99ffffff;
    private static final int HANDLE_LINE_EDGE_COLOR = 0x55000000;

    private final Host host;
    private final FrameLayout root;
    private final FrameLayout handleBar;
    private final LinearLayout toolbar;
    private final int touchSlopPx;
    private final Paint handlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint handleEdgePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF handleRect = new RectF();
    private final Runnable autoHideRunnable = new Runnable() {
        @Override
        public void run() {
            if (!toolbarHovered && toolbarHoverShown && toolbarVisible) {
                hideToolbar();
            }
        }
    };

    private WindowManager.LayoutParams params;
    private boolean attached;
    private boolean toolbarVisible;
    /** The toolbar was opened by hovering the handle, so it folds away by itself. */
    private boolean toolbarHoverShown;
    /** A mouse pointer is currently inside the chrome overlay window. */
    private boolean toolbarHovered;
    private Rect lastSlotRect;
    private float downRawX;
    private float downRawY;
    private boolean moved;
    private boolean hoverShowPosted;
    private final Runnable hoverShowRunnable = new Runnable() {
        @Override
        public void run() {
            hoverShowPosted = false;
            if (!attached || !toolbarHovered || toolbarVisible) {
                return;
            }
            showToolbar(true);
        }
    };

    LayoutSlotChromeOverlay(Host host) {
        this.host = host;
        Context context = host.context();
        touchSlopPx = ViewConfiguration.get(context).getScaledTouchSlop();
        handlePaint.setColor(HANDLE_LINE_COLOR);
        handlePaint.setStyle(Paint.Style.FILL);
        handleEdgePaint.setColor(HANDLE_LINE_EDGE_COLOR);
        handleEdgePaint.setStyle(Paint.Style.STROKE);
        handleEdgePaint.setStrokeWidth(Math.max(1f, host.dp(1.2f)));

        root = new FrameLayout(context) {
            @Override
            public boolean dispatchHoverEvent(MotionEvent event) {
                // Watching hover here sees the whole chrome window (handle + list).
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_HOVER_ENTER:
                    case MotionEvent.ACTION_HOVER_MOVE:
                        LayoutSlotChromeOverlay.this.handleHoverChanged(true);
                        break;
                    case MotionEvent.ACTION_HOVER_EXIT:
                        LayoutSlotChromeOverlay.this.handleHoverChanged(false);
                        break;
                    default:
                        break;
                }
                return super.dispatchHoverEvent(event);
            }
        };
        root.setClipChildren(false);

        handleBar = new FrameLayout(context);
        View handleLine = new View(context) {
            @Override
            protected void onDraw(Canvas canvas) {
                super.onDraw(canvas);
                if (getWidth() <= 0 || getHeight() <= 0) {
                    return;
                }
                float radius = getHeight() / 2f;
                handleRect.set(0f, 0f, getWidth(), getHeight());
                canvas.drawRoundRect(handleRect, radius, radius, handlePaint);
                float inset = handleEdgePaint.getStrokeWidth() / 2f;
                handleRect.inset(inset, inset);
                canvas.drawRoundRect(handleRect, Math.max(0f, radius - inset),
                        Math.max(0f, radius - inset), handleEdgePaint);
            }
        };
        FrameLayout.LayoutParams lineLp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                Math.max(1, Math.round(host.dp(HANDLE_BAR_HEIGHT_DP))),
                Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        lineLp.topMargin = Math.round(host.dp(HANDLE_DOT_TOP_DP));
        handleBar.addView(handleLine, lineLp);
        handleBar.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View view, MotionEvent event) {
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downRawX = event.getRawX();
                        downRawY = event.getRawY();
                        moved = false;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        if (Math.abs(event.getRawX() - downRawX) > touchSlopPx
                                || Math.abs(event.getRawY() - downRawY) > touchSlopPx) {
                            moved = true;
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                        if (!moved) {
                            toggleToolbar();
                        }
                        moved = false;
                        return true;
                    case MotionEvent.ACTION_CANCEL:
                        moved = false;
                        return true;
                    default:
                        return true;
                }
            }
        });
        root.addView(handleBar, new FrameLayout.LayoutParams(
                Math.max(1, host.dp(32f)), Math.max(1, host.dp(HANDLE_HEIGHT_DP)),
                Gravity.TOP | Gravity.CENTER_HORIZONTAL));

        toolbar = new LinearLayout(context);
        toolbar.setOrientation(LinearLayout.VERTICAL);
        toolbar.setPadding(host.dp(4f), host.dp(2f), host.dp(4f), host.dp(2f));
        GradientDrawable barBackground = new GradientDrawable();
        barBackground.setColor(TITLE_BAR_COLOR);
        barBackground.setCornerRadius(host.dp(TOOLBAR_RADIUS_DP));
        barBackground.setStroke(Math.max(1, host.dp(1f)), CARD_STROKE);
        toolbar.setBackground(barBackground);
        toolbar.setVisibility(View.GONE);

        ImageView rotateButton = createIconRow(context);
        rotateButton.setOnClickListener(v -> host.onRotateContent());
        toolbar.addView(rotateButton, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, host.dp(TOOLBAR_ROW_HEIGHT_DP)));

        FrameLayout.LayoutParams toolbarLp = new FrameLayout.LayoutParams(
                host.dp(TOOLBAR_WIDTH_DP), toolbarHeightPx(),
                Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        toolbarLp.topMargin = host.dp(HANDLE_HEIGHT_DP + TOOLBAR_GAP_DP);
        root.addView(toolbar, toolbarLp);
    }

    private int toolbarHeightPx() {
        return host.dp(TOOLBAR_ROW_HEIGHT_DP * TOOLBAR_ROW_COUNT
                + TOOLBAR_VERTICAL_PADDING_DP);
    }

    private ImageView createIconRow(Context context) {
        ImageView row = new ImageView(context);
        row.setImageResource(R.drawable.ic_window_rotate_cycle);
        row.setColorFilter(BUTTON_TEXT_COLOR);
        row.setScaleType(ImageView.ScaleType.FIT_CENTER);
        row.setContentDescription("旋转内容方向");
        row.setClickable(true);
        row.setPadding(host.dp(8f), host.dp(6f), host.dp(8f), host.dp(6f));
        row.setBackground(createRowBackground());
        return row;
    }

    private StateListDrawable createRowBackground() {
        StateListDrawable states = new StateListDrawable();
        GradientDrawable pressed = new GradientDrawable();
        pressed.setColor(0x40ffffff);
        pressed.setCornerRadius(host.dp(6f));
        GradientDrawable hovered = new GradientDrawable();
        hovered.setColor(0x24ffffff);
        hovered.setCornerRadius(host.dp(6f));
        states.addState(new int[]{android.R.attr.state_pressed}, pressed);
        states.addState(new int[]{android.R.attr.state_hovered}, hovered);
        states.addState(new int[]{}, new GradientDrawable());
        return states;
    }

    /** Updates the overlay from the owner: whether the slot hosts a layout and its rect. */
    void update(boolean visible, Rect slotScreenRect) {
        if (!visible || slotScreenRect == null
                || slotScreenRect.width() <= 0 || slotScreenRect.height() <= 0) {
            resetAndDetach();
            return;
        }
        boolean rectChanged = lastSlotRect == null || !lastSlotRect.equals(slotScreenRect);
        if (!rectChanged && attached) {
            return;
        }
        lastSlotRect = new Rect(slotScreenRect);
        if (!attached) {
            updateChildLayoutsAndParams();
            attachWithCurrentParams();
        } else {
            updateChildLayoutsAndParams();
            updateWindowParams();
        }
    }

    boolean isAttached() {
        return attached;
    }

    /** Re-adds the overlay so it sorts above newer floating windows. */
    void raise() {
        if (!attached || params == null) {
            return;
        }
        WindowManager manager = host.windowManager();
        if (manager == null) {
            return;
        }
        try {
            manager.removeViewImmediate(root);
        } catch (RuntimeException e) {
            Log.w(TAG, "Detach layout slot chrome for raise failed: "
                    + e.getClass().getSimpleName());
            return;
        }
        attached = false;
        try {
            manager.addView(root, params);
            attached = true;
        } catch (RuntimeException e) {
            Log.w(TAG, "Raise layout slot chrome failed: " + e.getClass().getSimpleName());
            attachWithCurrentParams();
        }
    }

    private void toggleToolbar() {
        if (toolbarVisible) {
            hideToolbar();
        } else {
            showToolbar(false);
        }
    }

    private void handleHoverChanged(boolean hovered) {
        if (!attached) {
            toolbarHovered = false;
            return;
        }
        toolbarHovered = hovered;
        if (hovered) {
            cancelAutoHide();
            if (!toolbarVisible && !hoverShowPosted) {
                // Hovering the handle fans the list out; it folds away again one
                // second after the pointer leaves, matching the small-window chrome.
                hoverShowPosted = true;
                root.post(hoverShowRunnable);
            }
        } else {
            scheduleAutoHide();
        }
    }

    private void showToolbar(boolean fromHover) {
        toolbarVisible = true;
        toolbarHoverShown = fromHover;
        cancelAutoHide();
        toolbar.setVisibility(View.VISIBLE);
        updateGeometryForStateChange();
    }

    private void hideToolbar() {
        cancelPendingHoverShow();
        toolbarVisible = false;
        toolbarHoverShown = false;
        toolbarHovered = false;
        cancelAutoHide();
        toolbar.setVisibility(View.GONE);
        updateGeometryForStateChange();
    }

    private void scheduleAutoHide() {
        cancelAutoHide();
        if (!toolbarVisible || !toolbarHoverShown || toolbarHovered) {
            return;
        }
        root.postDelayed(autoHideRunnable, TOOLBAR_HOVER_HIDE_DELAY_MS);
    }

    private void cancelAutoHide() {
        root.removeCallbacks(autoHideRunnable);
    }

    private void cancelPendingHoverShow() {
        hoverShowPosted = false;
        root.removeCallbacks(hoverShowRunnable);
    }

    private void updateGeometryForStateChange() {
        if (!attached || lastSlotRect == null) {
            return;
        }
        updateChildLayoutsAndParams();
        updateWindowParams();
        root.requestLayout();
        root.invalidate();
    }

    private void resetAndDetach() {
        if (!attached && lastSlotRect == null) {
            return;
        }
        cancelAutoHide();
        cancelPendingHoverShow();
        toolbarVisible = false;
        toolbarHoverShown = false;
        toolbarHovered = false;
        toolbar.setVisibility(View.GONE);
        lastSlotRect = null;
        detachWindow();
    }

    private void updateChildLayoutsAndParams() {
        if (lastSlotRect == null) {
            return;
        }
        int displayW = Math.max(1,
                host.context().getResources().getDisplayMetrics().widthPixels);
        int displayH = Math.max(1,
                host.context().getResources().getDisplayMetrics().heightPixels);
        int slotW = Math.max(1, lastSlotRect.width());
        int handleWidth = Math.max(host.dp(32f),
                Math.round(slotW * HANDLE_BAR_WIDTH_RATIO));
        // Keep the slot handle a small bar like a floating window's handle.
        handleWidth = Math.min(handleWidth, host.dp(140f));
        handleWidth = Math.max(1, Math.min(handleWidth, Math.min(slotW, displayW)));
        int toolbarWidth = Math.max(1, Math.min(host.dp(TOOLBAR_WIDTH_DP), displayW));
        int toolbarHeight = Math.min(toolbarHeightPx(), displayH);
        int width = toolbarVisible ? Math.max(handleWidth, toolbarWidth) : handleWidth;
        int height = toolbarVisible
                ? Math.min(displayH, host.dp(HANDLE_HEIGHT_DP + TOOLBAR_GAP_DP)
                        + toolbarHeight)
                : Math.min(displayH, host.dp(HANDLE_HEIGHT_DP));
        width = Math.max(1, Math.min(width, displayW));
        height = Math.max(1, height);

        FrameLayout.LayoutParams handleLp =
                (FrameLayout.LayoutParams) handleBar.getLayoutParams();
        int handleHeight = Math.min(host.dp(HANDLE_HEIGHT_DP), height);
        if (handleLp.width != handleWidth || handleLp.height != handleHeight) {
            handleLp.width = handleWidth;
            handleLp.height = handleHeight;
            handleBar.setLayoutParams(handleLp);
        }
        FrameLayout.LayoutParams toolbarLp =
                (FrameLayout.LayoutParams) toolbar.getLayoutParams();
        int topMargin = Math.min(host.dp(HANDLE_HEIGHT_DP + TOOLBAR_GAP_DP),
                Math.max(0, height - 1));
        if (toolbarLp.width != toolbarWidth || toolbarLp.height != toolbarHeight
                || toolbarLp.topMargin != topMargin) {
            toolbarLp.width = toolbarWidth;
            toolbarLp.height = toolbarHeight;
            toolbarLp.topMargin = topMargin;
            toolbar.setLayoutParams(toolbarLp);
        }
    }

    private WindowManager.LayoutParams buildParams() {
        int displayW = Math.max(1,
                host.context().getResources().getDisplayMetrics().widthPixels);
        int displayH = Math.max(1,
                host.context().getResources().getDisplayMetrics().heightPixels);
        FrameLayout.LayoutParams handleLp =
                (FrameLayout.LayoutParams) handleBar.getLayoutParams();
        int handleWidth = Math.max(1, handleLp.width);
        int toolbarWidth = Math.max(1, host.dp(TOOLBAR_WIDTH_DP));
        int width = toolbarVisible ? Math.min(displayW, Math.max(handleWidth, toolbarWidth))
                : Math.min(displayW, handleWidth);
        int height = toolbarVisible
                ? Math.min(displayH, host.dp(HANDLE_HEIGHT_DP + TOOLBAR_GAP_DP)
                        + toolbarHeightPx())
                : Math.min(displayH, host.dp(HANDLE_HEIGHT_DP));
        int slotW = lastSlotRect == null ? width : Math.max(1, lastSlotRect.width());
        int x = (lastSlotRect == null ? 0 : lastSlotRect.left) + (slotW - width) / 2;
        // Sit just outside the slot's top edge: the handle window ends exactly at the
        // slot top so hovering inside the slot never hits the chrome.
        int y = lastSlotRect == null ? 0 : lastSlotRect.top - host.dp(HANDLE_HEIGHT_DP);
        x = Math.max(0, Math.min(x, Math.max(0, displayW - width)));
        y = Math.max(0, Math.min(y, Math.max(0, displayH - height)));
        WindowManager.LayoutParams lp = createOverlayParams(width, height);
        lp.x = x;
        lp.y = y;
        return lp;
    }

    private void attachWithCurrentParams() {
        WindowManager manager = host.windowManager();
        if (manager == null) {
            return;
        }
        WindowManager.LayoutParams lp = buildParams();
        if (addOverlay(manager, lp)) {
            params = lp;
            attached = true;
        }
    }

    private boolean addOverlay(WindowManager manager, WindowManager.LayoutParams lp) {
        try {
            manager.addView(root, lp);
            return true;
        } catch (RuntimeException e) {
            Log.w(TAG, "Layout slot chrome overlay rejected ("
                    + e.getClass().getSimpleName() + "), falling back");
        }
        lp.type = WindowManager.LayoutParams.TYPE_APPLICATION_ATTACHED_DIALOG;
        lp.token = host.windowToken();
        try {
            manager.addView(root, lp);
            return true;
        } catch (RuntimeException e) {
            Log.w(TAG, "Layout slot chrome attached dialog rejected ("
                    + e.getClass().getSimpleName() + "), falling back");
        }
        lp.type = WindowManager.LayoutParams.TYPE_APPLICATION_PANEL;
        try {
            manager.addView(root, lp);
            return true;
        } catch (RuntimeException e) {
            Log.w(TAG, "Layout slot chrome panel failed: " + e.getClass().getSimpleName());
            return false;
        }
    }

    private void updateWindowParams() {
        if (!attached || params == null || lastSlotRect == null) {
            return;
        }
        WindowManager manager = host.windowManager();
        if (manager == null) {
            return;
        }
        WindowManager.LayoutParams next = buildParams();
        boolean changed = params.width != next.width || params.height != next.height
                || params.x != next.x || params.y != next.y;
        if (!changed) {
            return;
        }
        params.width = next.width;
        params.height = next.height;
        params.x = next.x;
        params.y = next.y;
        try {
            manager.updateViewLayout(root, params);
        } catch (RuntimeException e) {
            Log.w(TAG, "Update layout slot chrome failed: " + e.getClass().getSimpleName());
        }
    }

    private WindowManager.LayoutParams createOverlayParams(int width, int height) {
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                Math.max(1, width), Math.max(1, height),
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                        | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        lp.setTitle("OneStep layout slot toolbar");
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            lp.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            lp.setFitInsetsTypes(0);
        }
        return lp;
    }

    private void detachWindow() {
        if (!attached) {
            return;
        }
        attached = false;
        WindowManager manager = host.windowManager();
        if (manager != null) {
            try {
                manager.removeViewImmediate(root);
            } catch (RuntimeException e) {
                Log.w(TAG, "Remove layout slot chrome failed: " + e.getClass().getSimpleName());
            }
        }
        params = null;
    }

    void release() {
        cancelAutoHide();
        cancelPendingHoverShow();
        toolbarVisible = false;
        toolbarHoverShown = false;
        toolbarHovered = false;
        lastSlotRect = null;
        detachWindow();
    }
}
