package com.sangluo.onestep.ui.virtualwindow;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.util.Log;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowManager;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Edge dock that holds every minimised floating window.
 *
 * <p>The windows themselves are detached while minimised; this single overlay draws
 * their bare app icons on the screen edge opposite the floating ball, vertically
 * centred. Collapsed, the icons sit in an overlapped stack. Tapping the stack — or
 * resting a mouse pointer on it — spreads them into a rounded panel along that edge;
 * tapping an icon restores its window. The panel folds back after 1 second
 * without interaction, or 1 second after the pointer leaves it.</p>
 */
public final class MinimizedWindowDock {
    private static final String TAG = "OneStep40";
    /** Idle time after which an expanded dock folds back into its icon stack. */
    private static final long AUTO_COLLAPSE_DELAY_MS = 1000L;
    /** The dock sits flush against the screen edge to take as little room as possible. */
    private static final float EDGE_MARGIN_DP = 0f;
    /** Minimum gap between re-attaches so repeated raise requests do not flicker. */
    private static final long RAISE_THROTTLE_MS = 250L;

    public interface Host {
        Context context();

        WindowManager windowManager();

        /** Token of the activity window, used when an overlay window is not allowed. */
        IBinder windowToken();

        int areaWidth();

        int areaHeight();

        int dp(float value);

        /** True while the floating ball sits on the right, so the icons take the left. */
        boolean floatingBallOnRight();

        /** The icon at {@code index} was tapped: restore that minimised window. */
        void onRestore(int index);
    }

    /** One minimised window: the bare app icon and the package it runs. */
    public static final class Item {
        public final String packageName;
        public final Drawable icon;

        public Item(String packageName, Drawable icon) {
            this.packageName = packageName;
            this.icon = icon;
        }
    }

    private final Host host;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final MinimizedWindowDockView view;
    private final Runnable collapseRunnable = new Runnable() {
        @Override
        public void run() {
            setExpanded(false);
        }
    };

    private List<Item> items = Collections.emptyList();
    private WindowManager.LayoutParams params;
    private boolean attached;
    private boolean suspended;
    /** True while a mouse pointer rests inside the dock window. */
    private boolean hovered;
    private long lastRaiseUptime;

    public MinimizedWindowDock(Host host) {
        this.host = host;
        this.view = new MinimizedWindowDockView(host);
        view.setDockListener(new MinimizedWindowDockView.Listener() {
            @Override
            public void onInteraction() {
                // With a mouse resting on the panel the auto-collapse stays disabled.
                if (view.isExpanded() && !hovered) {
                    scheduleAutoCollapse();
                }
            }

            @Override
            public void onHoverChanged(boolean inside) {
                hovered = inside;
                if (inside) {
                    // A hovering pointer fans the stack out without arming the timer;
                    // the timer only starts once the pointer leaves the panel.
                    handler.removeCallbacks(collapseRunnable);
                    if (!view.isExpanded()) {
                        setExpanded(true, false);
                    }
                } else if (view.isExpanded()) {
                    scheduleAutoCollapse();
                }
            }

            @Override
            public void onExpandRequested() {
                setExpanded(true);
            }

            @Override
            public void onItemTapped(int index) {
                setExpanded(false);
                if (index >= 0 && index < items.size()) {
                    host.onRestore(index);
                }
            }
        });
    }

    /** Replaces the icons the dock shows; an empty list removes the dock window. */
    public void setItems(List<Item> newItems) {
        List<Item> sanitized = newItems == null
                ? Collections.<Item>emptyList() : new ArrayList<>(newItems);
        if (sameItems(items, sanitized)) {
            if (attached && !suspended) {
                updateLayout();
            }
            return;
        }
        items = sanitized;
        if (items.isEmpty()) {
            hovered = false;
            handler.removeCallbacks(collapseRunnable);
            view.setItems(items, false);
            detach();
            return;
        }
        view.setItems(items, view.isExpanded());
        if (view.isExpanded() && !hovered) {
            scheduleAutoCollapse();
        } else {
            handler.removeCallbacks(collapseRunnable);
        }
        if (!suspended) {
            if (!attached) {
                attach();
            }
            if (attached) {
                updateLayout();
            }
        }
    }

    /** Re-attaches the dock above windows added later. */
    public void raise() {
        if (!attached || suspended) {
            return;
        }
        WindowManager manager = host.windowManager();
        if (manager == null || params == null) {
            return;
        }
        long now = android.os.SystemClock.uptimeMillis();
        if (now - lastRaiseUptime < RAISE_THROTTLE_MS) {
            return;
        }
        lastRaiseUptime = now;
        try {
            manager.removeViewImmediate(view);
        } catch (RuntimeException e) {
            attached = false;
            return;
        }
        attached = false;
        try {
            manager.addView(view, params);
            attached = true;
        } catch (RuntimeException e) {
            Log.w(TAG, "Raise minimized dock failed: " + e.getClass().getSimpleName());
        }
    }

    /** Dock bounds in screen coordinates, or {@code null} while it has no window. */
    public Rect screenRect() {
        if (!attached) {
            return null;
        }
        int width = view.getWidth() > 0 ? view.getWidth() : view.widthPx();
        int height = view.getHeight() > 0 ? view.getHeight() : view.heightPx();
        int[] location = new int[2];
        view.getLocationOnScreen(location);
        return new Rect(location[0], location[1],
                location[0] + width, location[1] + height);
    }

    /** Hides the dock while a full-screen OneStep page is up. */
    public void suspend() {
        suspended = true;
        hovered = false;
        handler.removeCallbacks(collapseRunnable);
        view.setItems(items, false);
        detach();
    }

    /** Brings the dock back after the full-screen page closes. */
    public void resume() {
        suspended = false;
        if (items.isEmpty()) {
            return;
        }
        if (!attached) {
            attach();
        }
        if (attached) {
            updateLayout();
        }
    }

    /** Removes the dock window for good. */
    public void release() {
        hovered = false;
        handler.removeCallbacks(collapseRunnable);
        detach();
        params = null;
        suspended = true;
        items = Collections.emptyList();
        view.setItems(items, false);
    }

    private void setExpanded(boolean expanded) {
        setExpanded(expanded, true);
    }

    /**
     * @param autoCollapse when false the panel stays open until the pointer leaves it;
     *                     used for hover expansion, which is not on a timer.
     */
    private void setExpanded(boolean expanded, boolean autoCollapse) {
        boolean next = expanded && !items.isEmpty();
        if (view.isExpanded() == next) {
            if (next && autoCollapse && !hovered) {
                scheduleAutoCollapse();
            }
            return;
        }
        view.setExpanded(next);
        if (!next) {
            handler.removeCallbacks(collapseRunnable);
        } else if (autoCollapse && !hovered) {
            scheduleAutoCollapse();
        }
        updateLayout();
    }

    private void scheduleAutoCollapse() {
        handler.removeCallbacks(collapseRunnable);
        handler.postDelayed(collapseRunnable, AUTO_COLLAPSE_DELAY_MS);
    }

    private void attach() {
        if (attached || suspended) {
            return;
        }
        WindowManager manager = host.windowManager();
        if (manager == null) {
            return;
        }
        view.setDockRight(!host.floatingBallOnRight());
        WindowManager.LayoutParams lp = createParams(
                Math.max(1, view.widthPx()), Math.max(1, view.heightPx()));
        try {
            manager.addView(view, lp);
            params = lp;
            attached = true;
            return;
        } catch (RuntimeException e) {
            Log.w(TAG, "Minimized dock overlay rejected: " + e.getClass().getSimpleName());
        }
        lp.token = host.windowToken();
        lp.type = WindowManager.LayoutParams.TYPE_APPLICATION_PANEL;
        try {
            manager.addView(view, lp);
            params = lp;
            attached = true;
        } catch (RuntimeException e) {
            Log.w(TAG, "Minimized dock panel failed: " + e.getClass().getSimpleName());
        }
    }

    private void detach() {
        if (!attached) {
            return;
        }
        attached = false;
        WindowManager manager = host.windowManager();
        if (manager == null) {
            return;
        }
        try {
            manager.removeViewImmediate(view);
        } catch (RuntimeException e) {
            Log.w(TAG, "Remove minimized dock failed: " + e.getClass().getSimpleName());
        }
    }

    /** Keeps the dock centred on the edge opposite the floating ball. */
    private void updateLayout() {
        if (!attached || suspended || params == null) {
            return;
        }
        WindowManager manager = host.windowManager();
        if (manager == null) {
            return;
        }
        int width = Math.max(1, view.widthPx());
        int height = Math.max(1, view.heightPx());
        int areaWidth = host.areaWidth();
        int areaHeight = host.areaHeight();
        int margin = host.dp(EDGE_MARGIN_DP);
        boolean dockRight = !host.floatingBallOnRight();
        view.setDockRight(dockRight);
        int x = dockRight ? areaWidth - width - margin : margin;
        int y = (areaHeight - height) / 2;
        y = Math.max(margin, Math.min(y, Math.max(margin, areaHeight - height - margin)));
        if (params.width == width && params.height == height
                && params.x == x && params.y == y) {
            return;
        }
        params.width = width;
        params.height = height;
        params.x = x;
        params.y = y;
        try {
            manager.updateViewLayout(view, params);
        } catch (RuntimeException e) {
            Log.w(TAG, "Update minimized dock failed: " + e.getClass().getSimpleName());
        }
    }

    private WindowManager.LayoutParams createParams(int width, int height) {
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                width, height,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                        | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        lp.setTitle("OneStep minimized windows");
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            lp.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            lp.setFitInsetsTypes(0);
        }
        return lp;
    }

    private static boolean sameItems(List<Item> first, List<Item> second) {
        if (first.size() != second.size()) {
            return false;
        }
        for (int i = 0; i < first.size(); i++) {
            Item a = first.get(i);
            Item b = second.get(i);
            if (!a.packageName.equals(b.packageName) || a.icon != b.icon) {
                return false;
            }
        }
        return true;
    }

    /** Draws the icon stack / expanded panel and reports taps back to the dock. */
    private static final class MinimizedWindowDockView extends View {
        interface Listener {
            /** A touch landed on the dock; restarts the auto-collapse timer. */
            void onInteraction();

            /** A mouse pointer entered or left the dock window. */
            void onHoverChanged(boolean inside);

            /** The collapsed stack was tapped. */
            void onExpandRequested();

            /** An icon was tapped; {@code index} indexes the current item list. */
            void onItemTapped(int index);
        }

        private static final float ICON_SIZE_DP = 46f;
        private static final float PANEL_PADDING_DP = 10f;
        private static final float ITEM_GAP_DP = 8f;
        private static final float PANEL_RADIUS_DP = 16f;
        private static final float PRESSED_RADIUS_DP = 10f;
        private static final float PRESSED_INSET_DP = 4f;
        /** Collapsed: a bare tab hugging the edge, no icon at all. */
        private static final float TAB_WIDTH_DP = 16f;
        private static final float TAB_HEIGHT_DP = 56f;
        /** The side facing the screen content is rounded much more than the edge side. */
        private static final float TAB_OUTER_RADIUS_DP = 16f;
        private static final float TAB_INNER_RADIUS_DP = 3f;
        private static final int PANEL_COLOR = 0xf21b1f24;
        private static final int PANEL_STROKE_COLOR = 0x33ffffff;
        private static final int PRESSED_COLOR = 0x33ffffff;

        private final Paint panelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint panelStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint pressedPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF panelRect = new RectF();
        private final RectF pressedRect = new RectF();
        private final Path tabPath = new Path();
        private final int touchSlop;
        private final float density;

        private List<Item> items = Collections.emptyList();
        private boolean expanded;
        /** Which screen edge the tab hugs, so its rounded side faces the content. */
        private boolean dockRight;
        private int pressedIndex = -1;
        private int hoveredIndex = -1;
        private float downX;
        private float downY;
        private boolean moved;
        private Listener listener;

        MinimizedWindowDockView(Host host) {
            super(host.context());
            density = getResources().getDisplayMetrics().density;
            touchSlop = ViewConfiguration.get(getContext()).getScaledTouchSlop();
            panelPaint.setColor(PANEL_COLOR);
            panelStrokePaint.setStyle(Paint.Style.STROKE);
            panelStrokePaint.setStrokeWidth(Math.max(1f, density));
            panelStrokePaint.setColor(PANEL_STROKE_COLOR);
            pressedPaint.setColor(PRESSED_COLOR);
            setClickable(true);
        }

        void setDockListener(Listener listener) {
            this.listener = listener;
        }

        void setItems(List<Item> items, boolean expanded) {
            this.items = items == null ? Collections.<Item>emptyList() : items;
            this.expanded = expanded && !this.items.isEmpty();
            pressedIndex = -1;
            hoveredIndex = -1;
            invalidate();
        }

        void setExpanded(boolean expanded) {
            this.expanded = expanded && !items.isEmpty();
            pressedIndex = -1;
            hoveredIndex = -1;
            invalidate();
        }

        void setDockRight(boolean dockRight) {
            if (this.dockRight == dockRight) {
                return;
            }
            this.dockRight = dockRight;
            invalidate();
        }

        boolean isExpanded() {
            return expanded;
        }

        int widthPx() {
            if (expanded) {
                return iconSizePx() + dp(PANEL_PADDING_DP) * 2;
            }
            return dp(TAB_WIDTH_DP);
        }

        int heightPx() {
            if (!expanded) {
                return dp(TAB_HEIGHT_DP);
            }
            int count = Math.max(1, items.size());
            return dp(PANEL_PADDING_DP) * 2 + count * iconSizePx()
                    + (count - 1) * dp(ITEM_GAP_DP);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if (items.isEmpty()) {
                return;
            }
            if (expanded) {
                drawExpanded(canvas);
            } else {
                drawTab(canvas);
            }
        }

        /**
         * Collapsed: a plain tab flush with the edge, rounded much more on the side
         * that faces the screen content. Icons only appear once the pointer is on it.
         */
        private void drawTab(Canvas canvas) {
            float width = widthPx();
            float height = heightPx();
            float outer = dp(TAB_OUTER_RADIUS_DP);
            float inner = dp(TAB_INNER_RADIUS_DP);
            // addRoundRect order: TL, TR, BR, BL; the outer corners are the content side.
            float[] radii = dockRight
                    ? new float[]{outer, outer, inner, inner, inner, inner, outer, outer}
                    : new float[]{inner, inner, outer, outer, outer, outer, inner, inner};
            panelRect.set(0, 0, width, height);
            tabPath.reset();
            tabPath.addRoundRect(panelRect, radii, Path.Direction.CW);
            canvas.drawPath(tabPath, panelPaint);
            float inset = panelStrokePaint.getStrokeWidth() / 2f;
            panelRect.inset(inset, inset);
            tabPath.reset();
            tabPath.addRoundRect(panelRect, radii, Path.Direction.CW);
            canvas.drawPath(tabPath, panelStrokePaint);
        }

        /** Expanded: the icons in a column inside one rounded panel. */
        private void drawExpanded(Canvas canvas) {
            float radius = dp(PANEL_RADIUS_DP);
            int width = widthPx();
            int height = heightPx();
            panelRect.set(0, 0, width, height);
            canvas.drawRoundRect(panelRect, radius, radius, panelPaint);
            float inset = panelStrokePaint.getStrokeWidth() / 2f;
            panelRect.inset(inset, inset);
            canvas.drawRoundRect(panelRect, radius, radius, panelStrokePaint);

            int size = iconSizePx();
            int gap = dp(ITEM_GAP_DP);
            int left = (width - size) / 2;
            int pressedInset = dp(PRESSED_INSET_DP);
            for (int i = 0; i < items.size(); i++) {
                int top = dp(PANEL_PADDING_DP) + i * (size + gap);
                if (i == pressedIndex || i == hoveredIndex) {
                    pressedRect.set(left - pressedInset, top - pressedInset,
                            left + size + pressedInset, top + size + pressedInset);
                    float pressedRadius = dp(PRESSED_RADIUS_DP);
                    canvas.drawRoundRect(pressedRect, pressedRadius, pressedRadius,
                            pressedPaint);
                }
                Drawable icon = items.get(i).icon;
                if (icon == null) {
                    continue;
                }
                icon.setBounds(left, top, left + size, top + size);
                icon.draw(canvas);
            }
        }

        @Override
        public boolean dispatchHoverEvent(MotionEvent event) {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_HOVER_ENTER:
                case MotionEvent.ACTION_HOVER_MOVE:
                    if (listener != null) {
                        listener.onHoverChanged(true);
                    }
                    int hovered = expanded ? itemAt(event.getX(), event.getY()) : -1;
                    if (hovered != hoveredIndex) {
                        hoveredIndex = hovered;
                        invalidate();
                    }
                    break;
                case MotionEvent.ACTION_HOVER_EXIT:
                    if (hoveredIndex != -1) {
                        hoveredIndex = -1;
                        invalidate();
                    }
                    if (listener != null) {
                        listener.onHoverChanged(false);
                    }
                    break;
                default:
                    break;
            }
            return super.dispatchHoverEvent(event);
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = event.getX();
                    downY = event.getY();
                    moved = false;
                    if (listener != null) {
                        listener.onInteraction();
                    }
                    if (expanded) {
                        pressedIndex = itemAt(event.getX(), event.getY());
                        invalidate();
                    }
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (!moved
                            && (Math.abs(event.getX() - downX) > touchSlop
                            || Math.abs(event.getY() - downY) > touchSlop)) {
                        moved = true;
                    }
                    if (expanded) {
                        int next = moved ? -1 : itemAt(event.getX(), event.getY());
                        if (next != pressedIndex) {
                            pressedIndex = next;
                            invalidate();
                        }
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                    if (expanded) {
                        int index = moved ? -1 : itemAt(event.getX(), event.getY());
                        pressedIndex = -1;
                        invalidate();
                        if (index >= 0) {
                            performClick();
                            if (listener != null) {
                                listener.onItemTapped(index);
                            }
                        } else if (listener != null) {
                            listener.onInteraction();
                        }
                    } else if (!moved && listener != null) {
                        performClick();
                        if (items.size() <= 1) {
                            listener.onItemTapped(items.isEmpty() ? -1 : 0);
                        } else {
                            listener.onExpandRequested();
                        }
                    }
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    pressedIndex = -1;
                    invalidate();
                    return true;
                default:
                    return true;
            }
        }

        @Override
        public boolean performClick() {
            super.performClick();
            return true;
        }

        /** Index of the expanded icon under the touch, or -1. */
        private int itemAt(float x, float y) {
            if (!expanded || items.isEmpty()) {
                return -1;
            }
            int size = iconSizePx();
            int gap = dp(ITEM_GAP_DP);
            int left = (widthPx() - size) / 2;
            if (x < left || x > left + size) {
                return -1;
            }
            int padding = dp(PANEL_PADDING_DP);
            int row = (int) ((y - padding) / (size + gap));
            if (row < 0 || row >= items.size()) {
                return -1;
            }
            int top = padding + row * (size + gap);
            return y >= top && y <= top + size ? row : -1;
        }

        private int iconSizePx() {
            return dp(ICON_SIZE_DP);
        }

        private int dp(float value) {
            return Math.round(value * density);
        }
    }
}
