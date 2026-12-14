package com.sangluo.onestep.ui.virtualwindow;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.SeekBar;
import android.widget.TextView;

import com.sangluo.onestep.R;
import com.sangluo.onestep.VirtualDisplayDensityPolicy;

/**
 * Windows-style floating window chrome: title bar with density, orientation, aspect,
 * slot, minimise, maximise/restore and close, plus the handle and resize grips.
 * The controller owns geometry; this view only converts touches into deltas. Minimised
 * windows are detached and drawn by {@link MinimizedWindowDock} instead.
 */
public final class VirtualWindowView extends FrameLayout {
    public interface Callbacks {
        void onWindowTouched();

        /** The touch gesture ended; the controller may raise the window above others. */
        void onWindowTouchFinished();

        void onDragBy(float dx, float dy);

        void onDragEnd();

        void onResizeBy(int handle, float dx, float dy);

        void onResizeEnd();

        void onMinimizeClicked();

        void onMaximizeClicked();

        void onCloseClicked();

        void onAspectSelected(int aspectIndex);

        void onOrientationToggled();

        /** Title-bar action: move the app into an empty side slot. */
        void onMoveToSlotClicked();

        /** Title-bar DPI slider committed a value: apply and persist it. */
        void onDensitySelected(int densityDpi);

        /** Current virtual-display density, used to seed the slider. */
        int currentDensityDpi();

        /** The toolbar overlay was shown or hidden: resize the chrome host window. */
        default void onToolbarToggled(boolean visible) {
        }

        /** A corner resize gesture started; the controller shows the corner arc. */
        default void onResizeStarted(int handle) {
        }
    }

    private static final int CARD_COLOR = 0xf21f2328;
    private static final int CARD_STROKE = 0x33ffffff;
    private static final int INTERACTION_OUTLINE_COLOR = 0xffffffff;
    private static final int TITLE_BAR_COLOR = 0xf22b3038;
    private static final int CONTENT_COLOR = 0xff000000;
    private static final int TITLE_TEXT_COLOR = 0xffeef1f5;
    private static final int BUTTON_TEXT_COLOR = 0xffcdd3dc;
    private static final int CLOSE_TEXT_COLOR = 0xffff6b62;
    private static final int HANDLE_DOT_COLOR = 0x40000000;
    /** Handle tint over a light app backdrop. */
    public static final int HANDLE_DOT_COLOR_LIGHT_BACKDROP = 0x40000000;
    /** Handle tint over a dark app backdrop. */
    public static final int HANDLE_DOT_COLOR_DARK_BACKDROP = 0x40ffffff;
    /** Handle line thickness: about 5px at 380 dpi. */
    private static final float HANDLE_BAR_HEIGHT_DP = 2.1f;
    /** Handle bar length as a fraction of the window width (3/5). */
    public static final float HANDLE_BAR_WIDTH_RATIO = 0.6f;
    /** Handle/toolbar geometry, shared with the chrome host window in the controller. */
    /** Touch band height; the handle bar sits just below the window's top edge. */
    public static final int HANDLE_HEIGHT_DP = 10;
    public static final int HANDLE_TOP_DP = 0;
    /** Distance from the window's top edge to the bar; also the sampled top. */
    public static final float HANDLE_DOT_TOP_DP = 5f;
    public static final int TOOLBAR_GAP_DP = 2;
    /** A hover-opened toolbar folds away this long after the pointer leaves it. */
    private static final long TOOLBAR_HOVER_HIDE_DELAY_MS = 1000L;
    /** Rounded-corner radius of the window; the resize arc wraps it from outside. */
    public static final float CARD_RADIUS_DP = 14f;

    private final Callbacks callbacks;

    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
            callbacks.onWindowTouched();
        }
        boolean handled = super.dispatchTouchEvent(event);
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            callbacks.onWindowTouchFinished();
        }
        return handled;
    }
    private final GradientDrawable cardBackground;
    private final GradientDrawable titleBarBackground;
    private final GradientDrawable contentBackground;
    private final GradientDrawable interactionOutline;
    private final LinearLayout titleBar;
    private final FrameLayout handleBar;
    private final ImageView iconView;
    private final TextView titleView;
    private final ImageView densityButton;
    private final TextView aspectButton;
    private final TextView maximizeButton;
    private final FrameLayout contentContainer;
    private final View gripView;
    private final View rightHandle;
    private final View bottomHandle;
    private final View[] cornerHandles = new View[4];
    private final View handleBarView;
    private int handleDotColor = HANDLE_DOT_COLOR;

    private final int handleHitPx;
    private final int touchSlopPx;

    private boolean minimized;
    private boolean toolbarVisible;
    /** The toolbar was opened by hovering the handle, so it folds away on its own. */
    private boolean toolbarHoverShown;
    /** A mouse pointer is currently inside the chrome (handle + toolbar) window. */
    private boolean toolbarHovered;
    private Runnable toolbarAutoHideRunnable;
    private boolean handleDragging;
    private PopupWindow aspectPopup;
    private PopupWindow dpiPopup;

    private float lastRawX;
    private float lastRawY;
    private float downRawX;
    private float downRawY;

    public VirtualWindowView(Context context, Callbacks callbacks) {
        super(context);
        this.callbacks = callbacks;
        handleHitPx = dp(22);
        touchSlopPx = ViewConfiguration.get(context).getScaledTouchSlop();

        setClipChildren(false);
        setElevation(dp(10));
        cardBackground = new GradientDrawable();
        cardBackground.setColor(CARD_COLOR);
        cardBackground.setCornerRadius(dp(CARD_RADIUS_DP));
        cardBackground.setStroke(Math.max(1, dp(1)), CARD_STROKE);
        setBackground(cardBackground);

        // Drawn as the view foreground so it sits above the title bar and content.
        interactionOutline = new GradientDrawable();
        interactionOutline.setColor(Color.TRANSPARENT);
        interactionOutline.setCornerRadius(dp(CARD_RADIUS_DP));
        interactionOutline.setStroke(0, INTERACTION_OUTLINE_COLOR);
        setForeground(interactionOutline);

        // --- title bar -------------------------------------------------------
        titleBar = new TitleBarLayout(context);
        titleBar.setOrientation(LinearLayout.HORIZONTAL);
        titleBar.setGravity(Gravity.CENTER_VERTICAL);
        titleBar.setPadding(dp(10), 0, dp(6), 0);
        titleBarBackground = new GradientDrawable();
        titleBarBackground.setColor(TITLE_BAR_COLOR);
        titleBarBackground.setCornerRadii(new float[]{
                dp(CARD_RADIUS_DP), dp(CARD_RADIUS_DP),
                dp(CARD_RADIUS_DP), dp(CARD_RADIUS_DP),
                dp(CARD_RADIUS_DP), dp(CARD_RADIUS_DP),
                dp(CARD_RADIUS_DP), dp(CARD_RADIUS_DP)});
        titleBar.setBackground(titleBarBackground);

        iconView = new ImageView(context);
        LinearLayout.LayoutParams iconLp =
                new LinearLayout.LayoutParams(dp(18), dp(18));
        iconLp.rightMargin = dp(6);
        titleBar.addView(iconView, iconLp);

        titleView = new TextView(context);
        titleView.setTextColor(TITLE_TEXT_COLOR);
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        titleView.setSingleLine(true);
        titleView.setEllipsize(TextUtils.TruncateAt.END);
        titleBar.addView(titleView, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        densityButton = new ImageView(context);
        densityButton.setImageResource(R.drawable.ic_window_dpi);
        densityButton.setColorFilter(BUTTON_TEXT_COLOR);
        densityButton.setPadding(dp(5), dp(5), dp(5), dp(5));
        densityButton.setContentDescription("调节虚拟屏 DPI");
        densityButton.setClickable(true);
        densityButton.setOnClickListener(v -> showDensityMenu());
        applyBarHoverBackground(densityButton);
        titleBar.addView(densityButton, squareButton());

        ImageView orientationButton = new ImageView(context);
        orientationButton.setImageResource(R.drawable.ic_window_orientation);
        orientationButton.setColorFilter(BUTTON_TEXT_COLOR);
        orientationButton.setPadding(dp(5), dp(5), dp(5), dp(5));
        orientationButton.setContentDescription("切换横屏/竖屏");
        orientationButton.setClickable(true);
        orientationButton.setOnClickListener(v -> {
            dismissAspectMenu();
            callbacks.onOrientationToggled();
        });
        applyBarHoverBackground(orientationButton);
        titleBar.addView(orientationButton, squareButton());

        aspectButton = createBarButton("自由", BUTTON_TEXT_COLOR);
        aspectButton.setPadding(dp(6), dp(4), dp(6), dp(4));
        aspectButton.setOnClickListener(v -> showAspectMenu());
        applyBarHoverBackground(aspectButton);
        titleBar.addView(aspectButton, wrapContent());

        ImageView slotButton = new ImageView(context);
        slotButton.setImageResource(R.drawable.add);
        slotButton.setPadding(dp(4), dp(4), dp(4), dp(4));
        slotButton.setContentDescription("放入侧边窗口");
        slotButton.setClickable(true);
        slotButton.setOnClickListener(v -> callbacks.onMoveToSlotClicked());
        applyBarHoverBackground(slotButton);
        titleBar.addView(slotButton, squareButton());

        TextView minimizeButton = createBarButton("—", BUTTON_TEXT_COLOR);
        minimizeButton.setOnClickListener(v -> callbacks.onMinimizeClicked());
        applyBarHoverBackground(minimizeButton);
        titleBar.addView(minimizeButton, squareButton());

        maximizeButton = createBarButton("□", BUTTON_TEXT_COLOR);
        maximizeButton.setOnClickListener(v -> callbacks.onMaximizeClicked());
        applyBarHoverBackground(maximizeButton);
        titleBar.addView(maximizeButton, squareButton());

        TextView closeButton = createBarButton("✕", CLOSE_TEXT_COLOR);
        closeButton.setOnClickListener(v -> callbacks.onCloseClicked());
        applyBarHoverBackground(closeButton);
        titleBar.addView(closeButton, squareButton());

        // --- content: fills the whole window; the handle floats inside it ------
        contentContainer = new FrameLayout(context);
        contentContainer.setBackgroundColor(CONTENT_COLOR);
        contentBackground = new GradientDrawable();
        contentBackground.setColor(CONTENT_COLOR);
        contentBackground.setCornerRadii(new float[]{
                dp(CARD_RADIUS_DP), dp(CARD_RADIUS_DP),
                dp(CARD_RADIUS_DP), dp(CARD_RADIUS_DP),
                dp(CARD_RADIUS_DP), dp(CARD_RADIUS_DP),
                dp(CARD_RADIUS_DP), dp(CARD_RADIUS_DP)});
        contentContainer.setBackground(contentBackground);
        contentContainer.setClipToOutline(true);
        LayoutParams contentLp = new LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        addView(contentContainer, contentLp);

        // --- handle: a hollow bar inside the app area, top centre --
        handleBar = new FrameLayout(context);
        handleBarView = new View(context) {
            private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

            @Override
            protected void onDraw(Canvas canvas) {
                super.onDraw(canvas);
                trackPaint.setStyle(Paint.Style.FILL);
                trackPaint.setColor(handleDotColor);
                float radius = getHeight() / 2f;
                canvas.drawRoundRect(new RectF(0, 0, getWidth(), getHeight()),
                        radius, radius, trackPaint);
            }
        };
        // The chrome host window sizes the bar to 3/5 of the window width.
        FrameLayout.LayoutParams barLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(HANDLE_BAR_HEIGHT_DP),
                Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        barLp.topMargin = dp(HANDLE_DOT_TOP_DP);
        handleBar.addView(handleBarView, barLp);
        handleBar.setOnTouchListener(new HandleTouchListener());

        // --- resize grips ----------------------------------------------------
        gripView = new View(context);
        GradientDrawable grip = new GradientDrawable();
        grip.setColor(BUTTON_TEXT_COLOR);
        grip.setCornerRadius(dp(2));
        gripView.setBackground(grip);
        gripView.setAlpha(0.55f);
        LayoutParams gripLp = new LayoutParams(dp(14), dp(3), Gravity.BOTTOM | Gravity.END);
        gripLp.rightMargin = dp(4);
        gripLp.bottomMargin = dp(4);
        addView(gripView, gripLp);

        rightHandle = createHandle(VirtualWindowGeometryPolicy.HANDLE_RIGHT);
        LayoutParams rightLp = new LayoutParams(handleHitPx, ViewGroup.LayoutParams.MATCH_PARENT,
                Gravity.END | Gravity.TOP);
        rightLp.topMargin = 0;
        rightLp.bottomMargin = handleHitPx;
        addView(rightHandle, rightLp);

        bottomHandle = createHandle(VirtualWindowGeometryPolicy.HANDLE_BOTTOM);
        addView(bottomHandle, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                handleHitPx, Gravity.BOTTOM));

        int[] cornerKinds = {
                VirtualWindowGeometryPolicy.HANDLE_TOP_LEFT,
                VirtualWindowGeometryPolicy.HANDLE_TOP_RIGHT,
                VirtualWindowGeometryPolicy.HANDLE_BOTTOM_LEFT,
                VirtualWindowGeometryPolicy.HANDLE_BOTTOM_RIGHT};
        int[] cornerGravities = {
                Gravity.TOP | Gravity.START, Gravity.TOP | Gravity.END,
                Gravity.BOTTOM | Gravity.START, Gravity.BOTTOM | Gravity.END};
        for (int i = 0; i < cornerKinds.length; i++) {
            cornerHandles[i] = createHandle(cornerKinds[i]);
            addView(cornerHandles[i], new LayoutParams(handleHitPx, handleHitPx,
                    cornerGravities[i]));
        }

        // --- toolbar: hidden by default, shown by tapping the handle ----------
        // Handle and toolbar are added to the controller's separate chrome overlay
        // window: the hosted app surface punches through this window and hides any
        // view drawn above it in the same window.
        titleBar.setVisibility(GONE);

        // Minimised windows are detached; the shared dock renders their icons.
        setOnTouchListener(new WindowTouchListener());
    }

    // ------------------------------------------------------------- public API

    public void setAppIcon(Drawable icon) {
        iconView.setImageDrawable(icon);
    }

    public void setAppTitle(String title) {
        titleView.setText(TextUtils.isEmpty(title) ? "" : title);
    }

    public void attachContent(View content) {
        contentContainer.removeAllViews();
        if (content == null) {
            return;
        }
        android.view.ViewParent parent = content.getParent();
        if (parent instanceof ViewGroup) {
            ((ViewGroup) parent).removeView(content);
        }
        contentContainer.addView(content, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    /** Chrome views, hosted in the controller's separate overlay window. */
    public View getHandleBar() {
        return handleBar;
    }

    public View getTitleBar() {
        return titleBar;
    }

    /** True while the toolbar overlay is shown. */
    public boolean isToolbarVisible() {
        return toolbarVisible && !minimized;
    }

    /** Tints the handle bar so it contrasts with the app content behind it. */
    public void setHandleDotColor(int color) {
        if (handleDotColor == color) {
            return;
        }
        handleDotColor = color;
        handleBarView.invalidate();
    }

    public void setAspectLabel(String label) {
        aspectButton.setText(label);
    }

    public void setMinimized(boolean minimized) {
        this.minimized = minimized;
        toolbarVisible = false;
        toolbarHoverShown = false;
        toolbarHovered = false;
        cancelToolbarAutoHide();
        dismissAspectMenu();
        titleBar.setVisibility(GONE);
        handleBar.setVisibility(minimized ? GONE : VISIBLE);
        contentContainer.setVisibility(minimized ? GONE : VISIBLE);
        gripView.setVisibility(minimized ? GONE : VISIBLE);
        rightHandle.setVisibility(minimized ? GONE : VISIBLE);
        bottomHandle.setVisibility(minimized ? GONE : VISIBLE);
        for (View corner : cornerHandles) {
            if (corner != null) {
                corner.setVisibility(minimized ? GONE : VISIBLE);
            }
        }
        // Minimised shows the bare app icon in the dock: no card behind it.
        setBackground(minimized ? null : cardBackground);
        setElevation(dp(minimized ? 16 : 10));
    }

    /**
     * White outline while the frame is dragged/resized: the content is only scaled during
     * the gesture, so the outline is what shows exactly how large the window will be.
     */
    private void setInteractionOutline(boolean active) {
        interactionOutline.setStroke(active ? Math.max(2, dp(2)) : 0,
                INTERACTION_OUTLINE_COLOR);
        invalidate();
    }

    public void setMaximized(boolean maximized) {
        maximizeButton.setText(maximized ? "❐" : "□");
        // Square every layer when maximised so no background peeks through the corners.
        float radius = maximized ? 0 : dp(CARD_RADIUS_DP);
        cardBackground.setCornerRadius(radius);
        titleBarBackground.setCornerRadii(new float[]{
                radius, radius, radius, radius, radius, radius, radius, radius});
        contentBackground.setCornerRadii(new float[]{
                radius, radius, radius, radius, radius, radius, radius, radius});
        interactionOutline.setCornerRadius(radius);
    }

    public boolean isMinimized() {
        return minimized;
    }

    public FrameLayout getContentContainer() {
        return contentContainer;
    }

    public void dismissAspectMenu() {
        closeAspectPopup();
        dismissDpiMenu();
    }

    private void closeAspectPopup() {
        if (aspectPopup != null && aspectPopup.isShowing()) {
            aspectPopup.dismiss();
        }
        aspectPopup = null;
    }

    private void dismissDpiMenu() {
        if (dpiPopup != null && dpiPopup.isShowing()) {
            dpiPopup.dismiss();
        }
        dpiPopup = null;
    }

    // --------------------------------------------------------------- gestures

    /**
     * Root-window touch: focuses the window and swallows touches that no child wanted
     * (the app surface and the gaps between the resize grips).
     */
    private final class WindowTouchListener implements OnTouchListener {
        @Override
        public boolean onTouch(View view, MotionEvent event) {
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                callbacks.onWindowTouched();
                dismissAspectMenu();
            }
            return true;
        }
    }

    /**
     * The toolbar doubles as a drag surface, from the DPI button through to the close
     * icon. A press on the title/empty area drags straight away; a press on a bar
     * button only becomes a drag once the finger passes the touch slop, so a plain tap
     * still reaches the button (a real drag cancels its pressed state, hence no click).
     */
    private final class TitleBarLayout extends LinearLayout {
        private boolean dragging;
        private float downRawX;
        private float downRawY;

        TitleBarLayout(Context context) {
            super(context);
        }

        @Override
        public boolean onInterceptTouchEvent(MotionEvent event) {
            if (minimized) {
                return false;
            }
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    dragging = false;
                    downRawX = event.getRawX();
                    downRawY = event.getRawY();
                    return false;
                case MotionEvent.ACTION_MOVE:
                    if (!dragging
                            && (Math.abs(event.getRawX() - downRawX) > touchSlopPx
                            || Math.abs(event.getRawY() - downRawY) > touchSlopPx)) {
                        startDrag(event);
                        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                    }
                    return dragging;
                default:
                    return dragging;
            }
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            if (minimized) {
                return false;
            }
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downRawX = event.getRawX();
                    downRawY = event.getRawY();
                    startDrag(event);
                    return true;
                case MotionEvent.ACTION_MOVE: {
                    float dx = event.getRawX() - lastRawX;
                    float dy = event.getRawY() - lastRawY;
                    lastRawX = event.getRawX();
                    lastRawY = event.getRawY();
                    callbacks.onDragBy(dx, dy);
                    return true;
                }
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    if (dragging) {
                        setInteractionOutline(false);
                        callbacks.onDragEnd();
                    }
                    dragging = false;
                    return true;
                default:
                    return true;
            }
        }

        private void startDrag(MotionEvent event) {
            dragging = true;
            lastRawX = event.getRawX();
            lastRawY = event.getRawY();
            callbacks.onWindowTouched();
            dismissAspectMenu();
            setInteractionOutline(true);
        }
    }

    private void toggleToolbar() {
        if (toolbarVisible) {
            hideToolbar();
        } else {
            showToolbar(false);
        }
        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
    }

    /** A mouse pointer entered or left the chrome overlay window. */
    public void onChromeHoverChanged(boolean hovered) {
        if (minimized) {
            return;
        }
        toolbarHovered = hovered;
        if (hovered) {
            cancelToolbarAutoHide();
            if (!toolbarVisible) {
                // Hovering the handle fans the toolbar out; it folds away again
                // 1 second after the pointer leaves.
                showToolbar(true);
            }
        } else {
            scheduleToolbarAutoHide();
        }
    }

    /** Forgets a pointer that went away with the chrome overlay window. */
    public void resetChromeHover() {
        toolbarHovered = false;
        cancelToolbarAutoHide();
    }

    private void showToolbar(boolean fromHover) {
        toolbarVisible = true;
        toolbarHoverShown = fromHover;
        cancelToolbarAutoHide();
        titleBar.setVisibility(VISIBLE);
        callbacks.onToolbarToggled(true);
    }

    private void hideToolbar() {
        toolbarVisible = false;
        toolbarHoverShown = false;
        toolbarHovered = false;
        cancelToolbarAutoHide();
        titleBar.setVisibility(GONE);
        dismissAspectMenu();
        callbacks.onToolbarToggled(false);
    }

    private void scheduleToolbarAutoHide() {
        cancelToolbarAutoHide();
        if (!toolbarVisible || !toolbarHoverShown || toolbarHovered) {
            return;
        }
        toolbarAutoHideRunnable = () -> {
            toolbarAutoHideRunnable = null;
            if (!toolbarHovered && toolbarHoverShown && toolbarVisible) {
                hideToolbar();
            }
        };
        postDelayed(toolbarAutoHideRunnable, TOOLBAR_HOVER_HIDE_DELAY_MS);
    }

    private void cancelToolbarAutoHide() {
        if (toolbarAutoHideRunnable != null) {
            removeCallbacks(toolbarAutoHideRunnable);
            toolbarAutoHideRunnable = null;
        }
    }

    private final class HandleTouchListener implements OnTouchListener {
        @Override
        public boolean onTouch(View view, MotionEvent event) {
            if (minimized) {
                return false;
            }
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    callbacks.onWindowTouched();
                    dismissAspectMenu();
                    downRawX = event.getRawX();
                    downRawY = event.getRawY();
                    lastRawX = downRawX;
                    lastRawY = downRawY;
                    handleDragging = false;
                    return true;
                case MotionEvent.ACTION_MOVE: {
                    float dx = event.getRawX() - lastRawX;
                    float dy = event.getRawY() - lastRawY;
                    lastRawX = event.getRawX();
                    lastRawY = event.getRawY();
                    if (!handleDragging
                            && (Math.abs(event.getRawX() - downRawX) > touchSlopPx
                            || Math.abs(event.getRawY() - downRawY) > touchSlopPx)) {
                        handleDragging = true;
                        setInteractionOutline(true);
                        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                    }
                    if (handleDragging) {
                        callbacks.onDragBy(dx, dy);
                    }
                    return true;
                }
                case MotionEvent.ACTION_UP:
                    if (handleDragging) {
                        setInteractionOutline(false);
                        callbacks.onDragEnd();
                    } else {
                        toggleToolbar();
                    }
                    handleDragging = false;
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    if (handleDragging) {
                        setInteractionOutline(false);
                        callbacks.onDragEnd();
                    }
                    handleDragging = false;
                    return true;
                default:
                    return true;
            }
        }
    }

    private static boolean isCornerHandle(int handle) {
        return handle == VirtualWindowGeometryPolicy.HANDLE_TOP_LEFT
                || handle == VirtualWindowGeometryPolicy.HANDLE_TOP_RIGHT
                || handle == VirtualWindowGeometryPolicy.HANDLE_BOTTOM_LEFT
                || handle == VirtualWindowGeometryPolicy.HANDLE_BOTTOM_RIGHT;
    }

    private View createHandle(int handle) {
        View handleView = new View(getContext());
        handleView.setOnTouchListener(new OnTouchListener() {
            private float lastX;
            private float lastY;

            @Override
            public boolean onTouch(View view, MotionEvent event) {
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        callbacks.onWindowTouched();
                        if (isCornerHandle(handle)) {
                            callbacks.onResizeStarted(handle);
                        }
                        setInteractionOutline(true);
                        lastX = event.getRawX();
                        lastY = event.getRawY();
                        return true;
                    case MotionEvent.ACTION_MOVE: {
                        float dx = event.getRawX() - lastX;
                        float dy = event.getRawY() - lastY;
                        lastX = event.getRawX();
                        lastY = event.getRawY();
                        callbacks.onResizeBy(handle, dx, dy);
                        return true;
                    }
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        setInteractionOutline(false);
                        callbacks.onResizeEnd();
                        return true;
                    default:
                        return true;
                }
            }
        });
        return handleView;
    }

    // ------------------------------------------------------------ aspect menu

    private void showAspectMenu() {
        dismissDpiMenu();
        if (aspectPopup != null && aspectPopup.isShowing()) {
            aspectPopup.dismiss();
            aspectPopup = null;
            return;
        }
        LinearLayout menu = new LinearLayout(getContext());
        menu.setOrientation(LinearLayout.VERTICAL);
        menu.setPadding(dp(6), dp(6), dp(6), dp(6));
        GradientDrawable menuBackground = new GradientDrawable();
        menuBackground.setColor(0xf22b3038);
        menuBackground.setCornerRadius(dp(12));
        menuBackground.setStroke(Math.max(1, dp(1)), CARD_STROKE);
        menu.setBackground(menuBackground);

        addMenuRow(menu, "自由", VirtualWindowState.ASPECT_FREE);
        addMenuRow(menu, "16:9", VirtualWindowState.ASPECT_16_9);
        addMenuRow(menu, "4:3", VirtualWindowState.ASPECT_4_3);
        addMenuRow(menu, "16:10", VirtualWindowState.ASPECT_16_10);

        aspectPopup = new PopupWindow(menu, dp(150),
                ViewGroup.LayoutParams.WRAP_CONTENT, true);
        aspectPopup.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
        aspectPopup.setOutsideTouchable(true);
        aspectPopup.setElevation(dp(8));
        aspectPopup.showAsDropDown(aspectButton, 0, dp(6), Gravity.END);
    }

    /** DPI slider: 100..600, committed on finger up and persisted by the controller. */
    private void showDensityMenu() {
        closeAspectPopup();
        if (dpiPopup != null && dpiPopup.isShowing()) {
            dpiPopup.dismiss();
            dpiPopup = null;
            return;
        }
        int min = VirtualDisplayDensityPolicy.MIN_WINDOW_DENSITY_DPI;
        int max = VirtualDisplayDensityPolicy.MAX_WINDOW_DENSITY_DPI;
        int current = callbacks.currentDensityDpi();
        if (current <= 0) {
            current = Math.max(min, Math.min(max,
                    getResources().getDisplayMetrics().densityDpi));
        }
        current = Math.max(min, Math.min(max, current));

        LinearLayout panel = new LinearLayout(getContext());
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(14), dp(10), dp(14), dp(12));
        GradientDrawable panelBackground = new GradientDrawable();
        panelBackground.setColor(0xf22b3038);
        panelBackground.setCornerRadius(dp(12));
        panelBackground.setStroke(Math.max(1, dp(1)), CARD_STROKE);
        panel.setBackground(panelBackground);

        TextView valueLabel = new TextView(getContext());
        valueLabel.setTextColor(TITLE_TEXT_COLOR);
        valueLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        valueLabel.setText("DPI " + current);
        panel.addView(valueLabel);

        SeekBar seekBar = new SeekBar(getContext());
        seekBar.setMax(max - min);
        seekBar.setProgress(current - min);
        seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                valueLabel.setText("DPI " + (min + progress));
            }

            @Override
            public void onStartTrackingTouch(SeekBar bar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar bar) {
                callbacks.onDensitySelected(min + bar.getProgress());
            }
        });
        LinearLayout.LayoutParams seekLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        seekLp.topMargin = dp(6);
        panel.addView(seekBar, seekLp);

        TextView hint = new TextView(getContext());
        hint.setTextColor(BUTTON_TEXT_COLOR);
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        hint.setText(min + " - " + max + "，松手后保存");
        panel.addView(hint);

        dpiPopup = new PopupWindow(panel, dp(230),
                ViewGroup.LayoutParams.WRAP_CONTENT, true);
        dpiPopup.setBackgroundDrawable(
                new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
        dpiPopup.setOutsideTouchable(true);
        dpiPopup.setElevation(dp(8));
        dpiPopup.showAsDropDown(densityButton, 0, dp(6), Gravity.END);
    }

    private void addMenuRow(LinearLayout menu, String label, int aspectIndex) {
        TextView row = createMenuRow(label);
        row.setOnClickListener(v -> {
            dismissAspectMenu();
            callbacks.onAspectSelected(aspectIndex);
        });
        menu.addView(row);
    }

    private TextView createMenuRow(String label) {
        TextView row = new TextView(getContext());
        row.setText(label);
        row.setTextColor(TITLE_TEXT_COLOR);
        row.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(12), dp(9), dp(12), dp(9));
        row.setBackground(makeRowBackground());
        row.setClickable(true);
        return row;
    }

    private android.graphics.drawable.StateListDrawable makeRowBackground() {
        android.graphics.drawable.StateListDrawable states =
                new android.graphics.drawable.StateListDrawable();
        GradientDrawable pressed = new GradientDrawable();
        pressed.setColor(0x33ffffff);
        pressed.setCornerRadius(dp(8));
        states.addState(new int[]{android.R.attr.state_pressed}, pressed);
        states.addState(new int[]{}, new GradientDrawable());
        return states;
    }

    // ---------------------------------------------------------------- helpers

    /** Light tint under the pointer (and while pressed) for every toolbar button. */
    private void applyBarHoverBackground(View button) {
        StateListDrawable states = new StateListDrawable();
        GradientDrawable pressed = new GradientDrawable();
        pressed.setColor(0x40ffffff);
        pressed.setCornerRadius(dp(6));
        GradientDrawable hovered = new GradientDrawable();
        hovered.setColor(0x24ffffff);
        hovered.setCornerRadius(dp(6));
        states.addState(new int[]{android.R.attr.state_pressed}, pressed);
        states.addState(new int[]{android.R.attr.state_hovered}, hovered);
        states.addState(new int[]{}, new GradientDrawable());
        button.setBackground(states);
    }

    private TextView createBarButton(String text, int color) {
        TextView button = new TextView(getContext());
        button.setText(text);
        button.setTextColor(color);
        button.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        button.setGravity(Gravity.CENTER);
        button.setClickable(true);
        return button;
    }

    private LinearLayout.LayoutParams wrapContent() {
        return new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private LinearLayout.LayoutParams squareButton() {
        return new LinearLayout.LayoutParams(dp(30), dp(28));
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
