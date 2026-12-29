package com.sangluo.onestep.ui.virtualwindow;

import com.sangluo.onestep.ui.widget.OneStepEditText;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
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

        /** Title-bar rotate icon: cycle app content through four directions. */
        void onContentRotateClicked();

        /** Title-bar restart button: relaunch the app in this window. */
        default void onRestartClicked() {
        }

        /** Title-bar action: move the app into an empty side slot. */
        void onMoveToSlotClicked();

        /** Title-bar DPI slider committed a value: apply and persist it. */
        void onDensitySelected(int densityDpi);

        /** Current virtual-display density, used to seed the slider. */
        int currentDensityDpi();

        /** Current floating-window frame size in pixels, seeding the custom size fields. */
        default int windowWidthPx() {
            return 0;
        }

        default int windowHeightPx() {
            return 0;
        }

        /** Smallest and largest frame size the custom fields may commit, in pixels. */
        default int windowMinWidthPx() {
            return 1;
        }

        default int windowMinHeightPx() {
            return 1;
        }

        default int windowMaxWidthPx() {
            return Integer.MAX_VALUE;
        }

        default int windowMaxHeightPx() {
            return Integer.MAX_VALUE;
        }

        /** Locked width/height ratio in the current orientation; 0 for a free window. */
        default float lockedAspectRatio() {
            return 0f;
        }

        /** The custom size fields committed a new frame size, in pixels. */
        default void onSizeSelected(int widthPx, int heightPx) {
        }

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
    /** Height of one toolbar row, plus the padding above and below the rows. */
    private static final int TOOLBAR_ROW_HEIGHT_DP = 32;
    private static final int TOOLBAR_VERTICAL_PADDING_DP = 4;
    /** Rounded-corner radius of the window; the resize arc wraps it from outside. */
    public static final float CARD_RADIUS_DP = 14f;
    /**
     * Thickness of the edge resize grips, in dp. They sit on top of the hosted app
     * content, so they must stay narrow enough that taps just inside the frame still
     * reach the app instead of starting a resize.
     */
    private static final float EDGE_HIT_DP = 10f;
    /** Side length of the corner resize grips, in dp. */
    private static final float CORNER_HIT_DP = 16f;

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
    private final TitleBarLayout titleBar;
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
    private View layoutResizeGrip;
    private int handleDotColor = HANDLE_DOT_COLOR;

    private final int edgeHitPx;
    private final int cornerHitPx;
    private final int touchSlopPx;

    private boolean minimized;
    /** 高效布局 windows show app content only; dragging/resizing stays available. */
    private boolean minimalChrome;
    private boolean toolbarVisible;
    /** The toolbar was opened by hovering the handle, so it folds away on its own. */
    private boolean toolbarHoverShown;
    /** A mouse pointer is currently inside the chrome (handle + toolbar) window. */
    private boolean toolbarHovered;
    private Runnable toolbarAutoHideRunnable;
    private boolean handleDragging;
    private PopupWindow aspectPopup;
    private PopupWindow dpiPopup;
    /** Commits size fields that were edited when the aspect popup goes away. */
    private Runnable pendingSizeCommit;

    private float lastRawX;
    private float lastRawY;
    private float downRawX;
    private float downRawY;

    public VirtualWindowView(Context context, Callbacks callbacks) {
        super(context);
        this.callbacks = callbacks;
        edgeHitPx = dp(EDGE_HIT_DP);
        cornerHitPx = dp(CORNER_HIT_DP);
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

        ImageView rotateButton = new ImageView(context);
        rotateButton.setImageResource(R.drawable.ic_window_rotate_cycle);
        rotateButton.setColorFilter(BUTTON_TEXT_COLOR);
        rotateButton.setScaleType(ImageView.ScaleType.FIT_CENTER);
        rotateButton.setPadding(dp(5), dp(5), dp(5), dp(5));
        rotateButton.setContentDescription("旋转内容方向");
        rotateButton.setClickable(true);
        rotateButton.setOnClickListener(v -> {
            dismissAspectMenu();
            callbacks.onContentRotateClicked();
        });
        applyBarHoverBackground(rotateButton);
        titleBar.addView(rotateButton, squareButton());

        TextView restartButton = createBarButton("重启", BUTTON_TEXT_COLOR);
        restartButton.setPadding(dp(5), dp(4), dp(5), dp(4));
        restartButton.setContentDescription("重启应用");
        restartButton.setOnClickListener(v -> {
            dismissAspectMenu();
            callbacks.onRestartClicked();
        });
        applyBarHoverBackground(restartButton);
        titleBar.addView(restartButton, wrapContent());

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

        // --- editor resize grip (高效布局 minimal chrome) ---------------------
        layoutResizeGrip = createHandle(VirtualWindowGeometryPolicy.HANDLE_BOTTOM_RIGHT);
        layoutResizeGrip.setVisibility(GONE);
        LayoutParams editorGripLp = new LayoutParams(dp(28), dp(28),
                Gravity.BOTTOM | Gravity.END);
        addView(layoutResizeGrip, editorGripLp);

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
        LayoutParams rightLp = new LayoutParams(edgeHitPx, ViewGroup.LayoutParams.MATCH_PARENT,
                Gravity.END | Gravity.TOP);
        rightLp.topMargin = cornerHitPx;
        rightLp.bottomMargin = cornerHitPx;
        addView(rightHandle, rightLp);

        bottomHandle = createHandle(VirtualWindowGeometryPolicy.HANDLE_BOTTOM);
        LayoutParams bottomLp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                edgeHitPx, Gravity.BOTTOM);
        bottomLp.leftMargin = cornerHitPx;
        bottomLp.rightMargin = cornerHitPx;
        addView(bottomHandle, bottomLp);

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
            addView(cornerHandles[i], new LayoutParams(cornerHitPx, cornerHitPx,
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

    /**
     * Height of the toolbar at the given chrome width. When the window is too narrow
     * to hold every button beside the title, the buttons wrap onto extra rows so the
     * whole toolbar (including the aspect menu) stays reachable.
     */
    public int toolbarHeightPx(int toolbarWidthPx) {
        int rows = titleBar.computeRows(Math.max(0, toolbarWidthPx));
        return dp(TOOLBAR_ROW_HEIGHT_DP) * rows + dp(TOOLBAR_VERTICAL_PADDING_DP);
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
        private int[] childRows = new int[0];
        private int[] childXs = new int[0];
        private int[] childWidths = new int[0];
        private int flowRows = 1;

        TitleBarLayout(Context context) {
            super(context);
        }

        int computeRows(int toolbarWidthPx) {
            runFlow(toolbarWidthPx);
            return Math.max(1, flowRows);
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int width = MeasureSpec.getSize(widthMeasureSpec);
            runFlow(width);
            int height = dp(TOOLBAR_ROW_HEIGHT_DP) * Math.max(1, flowRows)
                    + dp(TOOLBAR_VERTICAL_PADDING_DP);
            setMeasuredDimension(resolveSize(width, widthMeasureSpec), height);
        }

        @Override
        protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
            int rowHeight = dp(TOOLBAR_ROW_HEIGHT_DP);
            int contentTop = getPaddingTop() + dp(TOOLBAR_VERTICAL_PADDING_DP) / 2;
            for (int i = 0; i < getChildCount() && i < childRows.length; i++) {
                View child = getChildAt(i);
                if (child.getVisibility() == GONE) {
                    continue;
                }
                LayoutParams lp = (LayoutParams) child.getLayoutParams();
                int childLeft = getPaddingLeft() + childXs[i] + lp.leftMargin;
                int rowTop = contentTop + childRows[i] * rowHeight;
                int childTop = rowTop + (rowHeight - child.getMeasuredHeight()) / 2;
                child.layout(childLeft, childTop,
                        childLeft + child.getMeasuredWidth(),
                        childTop + child.getMeasuredHeight());
            }
        }

        /**
         * Measures the children and packs them into rows. The title is flexible: it
         * takes whatever room is left on its row after as many buttons as possible
         * have been placed there.
         */
        private void runFlow(int toolbarWidthPx) {
            int count = getChildCount();
            childRows = new int[count];
            childXs = new int[count];
            childWidths = new int[count];
            flowRows = 1;
            int available = Math.max(0,
                    toolbarWidthPx - getPaddingLeft() - getPaddingRight());
            if (count == 0 || available <= 0) {
                return;
            }
            int widthSpec = MeasureSpec.makeMeasureSpec(available, MeasureSpec.EXACTLY);
            int heightSpec = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED);
            int row = 0;
            int cursor = 0;
            for (int i = 0; i < count; i++) {
                View child = getChildAt(i);
                if (child.getVisibility() == GONE) {
                    continue;
                }
                LayoutParams lp = (LayoutParams) child.getLayoutParams();
                child.measure(getChildMeasureSpec(widthSpec,
                                lp.leftMargin + lp.rightMargin, lp.width),
                        getChildMeasureSpec(heightSpec, 0, lp.height));
                int slotWidth = (child == titleView ? 0 : child.getMeasuredWidth())
                        + lp.leftMargin + lp.rightMargin;
                if (child != titleView && cursor > 0 && cursor + slotWidth > available) {
                    row++;
                    cursor = 0;
                }
                childRows[i] = row;
                childXs[i] = cursor;
                childWidths[i] = slotWidth;
                cursor += slotWidth;
            }
            flowRows = row + 1;

            int titleIndex = indexOfChild(titleView);
            if (titleIndex < 0) {
                return;
            }
            int titleRow = childRows[titleIndex];
            int used = 0;
            for (int i = 0; i < count; i++) {
                if (getChildAt(i).getVisibility() != GONE && childRows[i] == titleRow) {
                    used += childWidths[i];
                }
            }
            int titleWidth = Math.max(0, available - used);
            LayoutParams titleLp = (LayoutParams) titleView.getLayoutParams();
            titleView.measure(MeasureSpec.makeMeasureSpec(
                            Math.max(0, titleWidth - titleLp.leftMargin - titleLp.rightMargin),
                            MeasureSpec.EXACTLY),
                    getChildMeasureSpec(heightSpec, 0, titleLp.height));
            childWidths[titleIndex] = titleWidth;
            for (int i = titleIndex + 1; i < count; i++) {
                if (getChildAt(i).getVisibility() != GONE && childRows[i] == titleRow) {
                    childXs[i] += titleWidth;
                }
            }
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

    /** Content-only chrome for the 高效布局 editor canvas. */
    public void setMinimalChrome(boolean minimalChrome) {
        if (this.minimalChrome == minimalChrome) {
            return;
        }
        this.minimalChrome = minimalChrome;
        if (minimalChrome) {
            titleBar.setVisibility(GONE);
            toolbarVisible = false;
            toolbarHoverShown = false;
        }
        if (layoutResizeGrip != null) {
            layoutResizeGrip.setVisibility(minimalChrome && !minimized ? VISIBLE : GONE);
        }
    }

    private void toggleToolbar() {
        if (minimalChrome) {
            // No toolbar in the 高效布局 editor: a bottom-right drag grip replaces it.
            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            return;
        }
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
        // While a toolbar popup (DPI slider / aspect list) is open the pointer is
        // usually over that popup, which is a separate window: the chrome window
        // reports a hover exit. Keep the toolbar (and with it the popup) open until
        // the popup is dismissed.
        if (!toolbarVisible || !toolbarHoverShown || toolbarHovered
                || isToolbarPopupShowing()) {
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

    private boolean isToolbarPopupShowing() {
        return aspectPopup != null && aspectPopup.isShowing()
                || dpiPopup != null && dpiPopup.isShowing();
    }

    /** A toolbar popup closed: fold the hover-opened toolbar once the pointer is gone. */
    private void onToolbarPopupDismissed() {
        if (isToolbarPopupShowing()) {
            return;
        }
        cancelToolbarAutoHide();
        if (!toolbarHovered) {
            scheduleToolbarAutoHide();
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
        LinearLayout root = new LinearLayout(getContext());
        root.setOrientation(LinearLayout.HORIZONTAL);
        root.setPadding(dp(6), dp(6), dp(6), dp(6));
        GradientDrawable menuBackground = new GradientDrawable();
        menuBackground.setColor(0xf22b3038);
        menuBackground.setCornerRadius(dp(12));
        menuBackground.setStroke(Math.max(1, dp(1)), CARD_STROKE);
        root.setBackground(menuBackground);

        LinearLayout menu = new LinearLayout(getContext());
        menu.setOrientation(LinearLayout.VERTICAL);
        addMenuRow(menu, "自由", VirtualWindowState.ASPECT_FREE);
        addMenuRow(menu, "16:9", VirtualWindowState.ASPECT_16_9);
        addMenuRow(menu, "4:3", VirtualWindowState.ASPECT_4_3);
        addMenuRow(menu, "16:10", VirtualWindowState.ASPECT_16_10);
        root.addView(menu, wrapContent());

        View divider = new View(getContext());
        divider.setBackgroundColor(CARD_STROKE);
        LinearLayout.LayoutParams dividerParams = new LinearLayout.LayoutParams(
                Math.max(1, dp(1)), ViewGroup.LayoutParams.MATCH_PARENT);
        dividerParams.leftMargin = dp(8);
        dividerParams.rightMargin = dp(8);
        root.addView(divider, dividerParams);

        root.addView(createSizeEditor(), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));

        aspectPopup = new PopupWindow(root, ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, true);
        aspectPopup.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
        aspectPopup.setOutsideTouchable(true);
        aspectPopup.setElevation(dp(8));
        aspectPopup.setOnDismissListener(() -> {
            Runnable commit = pendingSizeCommit;
            pendingSizeCommit = null;
            // Dismissing the popup (outside tap, tool switch) applies what was typed;
            // the toolbar folding away itself must not resize the window.
            if (commit != null && toolbarVisible) {
                commit.run();
            }
            onToolbarPopupDismissed();
        });
        aspectPopup.showAsDropDown(aspectButton, 0, dp(6), Gravity.END);
        cancelToolbarAutoHide();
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
        dpiPopup.setOnDismissListener(() -> onToolbarPopupDismissed());
        dpiPopup.showAsDropDown(densityButton, 0, dp(6), Gravity.END);
        cancelToolbarAutoHide();
    }

    /**
     * Right-hand side of the aspect menu: the window's current width x height in pixels.
     * With a locked aspect ratio, typing one edge fills in the other; every committed
     * size is clamped so the window can neither get too small nor exceed the screen.
     */
    private View createSizeEditor() {
        final float aspect = callbacks.lockedAspectRatio();
        final int maxWidth = Math.max(1, callbacks.windowMaxWidthPx());
        final int maxHeight = Math.max(1, callbacks.windowMaxHeightPx());
        final int minWidth = Math.max(1, Math.min(callbacks.windowMinWidthPx(), maxWidth));
        final int minHeight = Math.max(1, Math.min(callbacks.windowMinHeightPx(), maxHeight));
        final int startWidth = clamp(callbacks.windowWidthPx(), minWidth, maxWidth);
        final int startHeight = clamp(callbacks.windowHeightPx(), minHeight, maxHeight);
        final boolean[] syncing = {false};
        final boolean[] edited = {false};

        final EditText widthField = createSizeField(startWidth);
        final EditText heightField = createSizeField(startHeight);

        widthField.addTextChangedListener(new SimpleTextWatcher() {
            @Override
            public void afterTextChanged(Editable editable) {
                if (syncing[0]) {
                    return;
                }
                edited[0] = true;
                if (aspect <= 0f || !widthField.hasFocus()) {
                    return;
                }
                int width = parseSize(editable.toString());
                if (width <= 0) {
                    return;
                }
                int height = Math.max(1, Math.round(width / aspect));
                setSizeText(heightField, Math.min(height, maxHeight), syncing);
            }
        });
        heightField.addTextChangedListener(new SimpleTextWatcher() {
            @Override
            public void afterTextChanged(Editable editable) {
                if (syncing[0]) {
                    return;
                }
                edited[0] = true;
                if (aspect <= 0f || !heightField.hasFocus()) {
                    return;
                }
                int height = parseSize(editable.toString());
                if (height <= 0) {
                    return;
                }
                int width = Math.max(1, Math.round(height * aspect));
                setSizeText(widthField, Math.min(width, maxWidth), syncing);
            }
        });

        widthField.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                commitSize(widthField, heightField, true, aspect,
                        minWidth, maxWidth, minHeight, maxHeight, syncing);
                return true;
            }
            return false;
        });
        heightField.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                commitSize(widthField, heightField, false, aspect,
                        minWidth, maxWidth, minHeight, maxHeight, syncing);
                return true;
            }
            return false;
        });
        widthField.setOnFocusChangeListener((v, hasFocus) -> {
            if (!hasFocus) {
                commitSize(widthField, heightField, true, aspect,
                        minWidth, maxWidth, minHeight, maxHeight, syncing);
            }
        });
        heightField.setOnFocusChangeListener((v, hasFocus) -> {
            if (!hasFocus) {
                commitSize(widthField, heightField, false, aspect,
                        minWidth, maxWidth, minHeight, maxHeight, syncing);
            }
        });
        pendingSizeCommit = () -> {
            if (edited[0]) {
                commitSize(widthField, heightField, true, aspect,
                        minWidth, maxWidth, minHeight, maxHeight, syncing);
            }
        };

        LinearLayout editor = new LinearLayout(getContext());
        editor.setOrientation(LinearLayout.VERTICAL);
        editor.setGravity(Gravity.CENTER_VERTICAL);
        editor.setPadding(dp(2), 0, 0, 0);

        TextView caption = new TextView(getContext());
        caption.setText("宽 × 高 (px)");
        caption.setTextColor(BUTTON_TEXT_COLOR);
        caption.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f);
        editor.addView(caption, wrapContent());

        LinearLayout row = new LinearLayout(getContext());
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        int fieldWidth = dp(62);
        int fieldHeight = dp(34);
        row.addView(widthField, new LinearLayout.LayoutParams(fieldWidth, fieldHeight));

        TextView cross = new TextView(getContext());
        cross.setText("×");
        cross.setTextColor(BUTTON_TEXT_COLOR);
        cross.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        cross.setGravity(Gravity.CENTER);
        row.addView(cross, new LinearLayout.LayoutParams(dp(20), fieldHeight));
        row.addView(heightField, new LinearLayout.LayoutParams(fieldWidth, fieldHeight));

        LinearLayout.LayoutParams rowParams = wrapContent();
        rowParams.topMargin = dp(4);
        editor.addView(row, rowParams);
        return editor;
    }

    private EditText createSizeField(int value) {
        EditText field = new OneStepEditText(getContext());
        field.setSingleLine(true);
        field.setInputType(InputType.TYPE_CLASS_NUMBER);
        field.setImeOptions(EditorInfo.IME_ACTION_DONE);
        field.setText(String.valueOf(value));
        field.setSelectAllOnFocus(true);
        field.setTextColor(TITLE_TEXT_COLOR);
        field.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        field.setGravity(Gravity.CENTER);
        field.setPadding(dp(4), 0, dp(4), 0);
        field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(6)});
        GradientDrawable background = new GradientDrawable();
        background.setColor(0x1fffffff);
        background.setCornerRadius(dp(6));
        background.setStroke(Math.max(1, dp(1)), 0x40ffffff);
        field.setBackground(background);
        return field;
    }

    private void commitSize(EditText widthField, EditText heightField, boolean widthEdited,
                            float aspect, int minWidth, int maxWidth,
                            int minHeight, int maxHeight, boolean[] syncing) {
        int width = clamp(parseSize(widthField.getText().toString()), minWidth, maxWidth);
        int height = clamp(parseSize(heightField.getText().toString()), minHeight, maxHeight);
        if (aspect > 0f) {
            if (widthEdited) {
                height = Math.max(1, Math.round(width / aspect));
                if (height < minHeight || height > maxHeight) {
                    height = clamp(height, minHeight, maxHeight);
                    width = clamp(Math.round(height * aspect), minWidth, maxWidth);
                }
            } else {
                width = Math.max(1, Math.round(height * aspect));
                if (width < minWidth || width > maxWidth) {
                    width = clamp(width, minWidth, maxWidth);
                    height = clamp(Math.round(width / aspect), minHeight, maxHeight);
                }
            }
        }
        setSizeText(widthField, width, syncing);
        setSizeText(heightField, height, syncing);
        if (width != callbacks.windowWidthPx() || height != callbacks.windowHeightPx()) {
            callbacks.onSizeSelected(width, height);
        }
    }

    private void setSizeText(EditText field, int value, boolean[] syncing) {
        String text = String.valueOf(value);
        if (text.equals(field.getText().toString())) {
            return;
        }
        syncing[0] = true;
        field.setText(text);
        field.setSelection(text.length());
        syncing[0] = false;
    }

    private static int parseSize(String text) {
        if (TextUtils.isEmpty(text)) {
            return 0;
        }
        try {
            return Integer.parseInt(text.trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private abstract static class SimpleTextWatcher implements TextWatcher {
        @Override
        public void beforeTextChanged(CharSequence s, int start, int count, int after) {
        }

        @Override
        public void onTextChanged(CharSequence s, int start, int before, int count) {
        }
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
