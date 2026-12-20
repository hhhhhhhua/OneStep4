package com.sangluo.onestep.feature.layout;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.MotionEvent;
import android.view.View;
import android.view.HapticFeedbackConstants;
import android.view.ViewConfiguration;
import android.widget.OverScroller;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Full-screen 高效布局 page: the layout list home and the editor canvas in one custom
 * view. In editor mode it is painted below the editor's floating windows, so the canvas
 * doubles as the coordinate frame those windows are positioned against.
 */
public final class EfficientLayoutOverlayView extends View {
    public static final float EDITOR_MARGIN_DP = 10f;
    public static final float SIDEBAR_LEFT_DP = 8f;
    public static final float SIDEBAR_WIDTH_DP = 88f;
    public static final float CANVAS_LEFT_DP =
            SIDEBAR_LEFT_DP + SIDEBAR_WIDTH_DP + EDITOR_MARGIN_DP;
    public static final float EDITOR_TOP_BAR_DP = 66f;

    public enum Mode {
        HOME, EDITOR, SLOT_HOME, SLOT_EDITOR
    }

    /** One row of the layout home. The thumbnail is pre-rendered by the host. */
    public static final class HomeRow {
        public final String id;
        public final String note;
        public final String resolution;
        public final Bitmap thumbnail;
        public final int appCount;

        public HomeRow(String id, String note, String resolution, Bitmap thumbnail,
                       int appCount) {
            this.id = id;
            this.note = note;
            this.resolution = resolution;
            this.thumbnail = thumbnail;
            this.appCount = appCount;
        }
    }

    /** One app drawn on the editor canvas, already mapped to view pixels. */
    public static final class EditorApp {
        public final String instanceKey;
        public final String label;
        public final Drawable icon;
        public final RectF bounds;

        public EditorApp(String instanceKey, String label, Drawable icon, RectF bounds) {
            this.instanceKey = instanceKey;
            this.label = label;
            this.icon = icon;
            this.bounds = bounds;
        }
    }

    /** One sidebar thumbnail: an added app or an empty preset slot. */
    public static final class SidebarItem {
        public final String instanceKey;
        public final String label;
        public final Drawable icon;
        public final boolean empty;
        /** Preset slot this item occupies; -1 in 自由 mode. */
        public final int slotIndex;
        /** Pinned apps stay on top of the other windows (z-order). */
        public final boolean pinned;

        public SidebarItem(String instanceKey, String label, Drawable icon, boolean empty,
                           int slotIndex, boolean pinned) {
            this.instanceKey = instanceKey;
            this.label = label;
            this.icon = icon;
            this.empty = empty;
            this.slotIndex = slotIndex;
            this.pinned = pinned;
        }
    }

    /** One slot tile in the slot-layout editor. */
    public static final class SlotTile {
        public final String key;
        public final String label;
        public final String kindLabel;
        public final Drawable icon;
        public final boolean empty;

        public SlotTile(String key, String label, String kindLabel, Drawable icon,
                        boolean empty) {
            this.key = key;
            this.label = label == null ? "" : label;
            this.kindLabel = kindLabel == null ? "" : kindLabel;
            this.icon = icon;
            this.empty = empty;
        }
    }

    public interface Listener {
        /** The user switched the home page between 高效布局 and slot布局 tabs. */
        void onHomeTabSelected(boolean slotLayout);

        /** An empty slot tile (or a filled one to be replaced) was tapped. */
        void onSlotTileTapped(String key);

        /** The X badge on a slot tile was tapped: clear its selection. */
        void onSlotTileCleared(String key);

        /** One slot tile was dragged onto another: swap their contents. */
        void onSlotSwapped(String firstKey, String secondKey);

        /** The 添加slot button below the side slots was tapped. */
        void onSlotAddSlot();

        /** The 添加浮窗 button left of +应用 was tapped. */
        void onSlotAddFloatingWindow();
        /** The user long-press dragged one app thumbnail onto another and released. */
        void onEditorAppsSwapped(String firstKey, String secondKey);

        /** The X on an app thumbnail was tapped: kill and remove that app. */
        void onEditorAppKilled(String instanceKey);

        /** A built-in arrangement preset (or 自由) was chosen in the chooser. */
        void onPatternSelected(String patternId);

        /** An empty slot thumbnail was tapped: pick apps to fill it. */
        void onEditorEmptySlotTapped(String itemKey);

        /** The + button below the thumbnail list was tapped: add an empty slot. */
        void onAddEditorSlot();

        /** The pin icon on an app thumbnail was tapped: toggle its top z-order. */
        void onEditorAppPinToggled(String instanceKey);

        /** The pattern chooser opened or closed; editor windows hide behind it. */
        void onChooserVisibilityChanged(boolean open);

        void onCloseHome();

        void onNewLayout();

        void onEditLayout(String id);

        void onOpenLayout(String id);

        /** The delete button on a home row was tapped; the host should confirm first. */
        void onDeleteLayout(String id);

        /** Home rows were dragged into a new order; the given ids are top to bottom. */
        void onRowsReordered(List<String> orderedIds);

        void onSaveEditor();

        void onCloseEditor();

        void onAddEditorApp();

        void onEditNote();

        void onEditorAppTapped(String instanceKey);
    }

    private static final int SCRIM_COLOR = 0xcc05070a;
    private static final int PANEL_STROKE = 0x33ffffff;
    private static final int TITLE_COLOR = 0xffffffff;
    private static final int SUBTITLE_COLOR = 0x99ffffff;
    private static final int ROW_COLOR = 0xb31f252d;
    private static final int ROW_PRESSED_COLOR = 0xcc2b3642;
    private static final int ROW_DRAGGING_COLOR = 0xcc35465a;
    private static final int EDIT_COLOR = 0xff4cc9b8;
    private static final int OPEN_COLOR = 0xff34c759;
    private static final int DELETE_COLOR = 0xffe5484d;
    private static final int ADD_COLOR = 0xff2f7df6;
    private static final int SAVE_COLOR = 0xff2f7df6;
    private static final int NOTE_COLOR = 0xff8b7cf6;
    private static final int CANVAS_COLOR = 0xff0b0f14;
    private static final int CANVAS_GRID = 0x14ffffff;
    private static final int CANVAS_BORDER = 0x66ffffff;
    private static final int CARD_COLOR = 0xdd1b232c;
    private static final int CARD_STROKE = 0x55ffffff;
    private static final int CARD_FOCUSED = 0xff34c759;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint scrimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dashPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF tempRect = new RectF();
    private final OverScroller scroller;
    private final int touchSlop;
    private final Typeface boldTypeface =
            Typeface.create("sans-serif-medium", Typeface.BOLD);

    private Mode mode = Mode.HOME;
    private Listener listener;

    private List<HomeRow> rows = Collections.emptyList();
    private String editorTitle = "新建布局";
    private EfficientLayout editorLayout;
    private Bitmap editorBackground;
    private final RectF canvasRect = new RectF();
    private List<EditorApp> editorApps = Collections.emptyList();
    private List<RectF> emptySlots = Collections.emptyList();
    private List<SidebarItem> sidebarItems = Collections.emptyList();
    private String focusedInstanceKey = "";
    private final RectF effTabRect = new RectF();
    private final RectF slotTabRect = new RectF();
    private int pressedHomeTab;

    private String slotEditorTitle = "新建slot布局";
    private SlotLayout slotEditorLayout;
    private List<SlotTile> slotSideTiles = Collections.emptyList();
    private SlotTile slotMainTile;
    private final Map<String, RectF> slotTileRects = new LinkedHashMap<>();
    private final RectF slotSidePanelRect = new RectF();
    private final RectF slotAddSlotRect = new RectF();
    private float slotSideScroll;
    private int slotSideMaxScroll;
    private boolean pressedSlotAdd;
    private boolean pressedSlotAddFloating;
    private String pressedSlotKey = "";
    private String pressedSlotXKey = "";
    private String draggingSlotKey = "";
    private String dragTargetSlotKey = "";
    private float slotDownX;
    private float slotDownY;
    private boolean slotTouchMoved;

    private float sidebarScroll;
    private int sidebarMaxScroll;
    private boolean sidebarScrolling;
    private int pressedSidebarIndex = -1;
    private int pressedSidebarXBadge = -1;
    private int pressedSidebarPinIndex = -1;
    private boolean pressedAddSlot;
    private float sidebarDownX;
    private float sidebarDownY;
    private float sidebarLastY;
    private boolean sidebarMoved;
    private long sidebarDownTime;
    private int draggingSidebarIndex = -1;
    private int dragTargetIndex = -1;
    private float sidebarDragY;
    private boolean pressedDropdown;
    private Runnable sidebarLongPressRunnable;

    private boolean chooserOpen;
    private int chooserTab = 2;
    private final List<ChooserTile> chooserTiles = new ArrayList<>();
    private final List<RectF> chooserTabRects = new ArrayList<>();
    private boolean pressedChooserClose;

    private static final class ChooserTile {
        final RectF bounds = new RectF();
        final String patternId;
        final String label;
        final int rows;
        final int cols;

        ChooserTile(String patternId, String label, int rows, int cols) {
            this.patternId = patternId;
            this.label = label;
            this.rows = rows;
            this.cols = cols;
        }
    }

    private static final int[] CHOOSER_TABS = {0, 2, 3, 4, 5, 6, 7, 8};
    private static final String[] CHOOSER_TAB_LABELS =
            {"自由", "2", "3", "4", "5", "6", "7", "8"};

    private float scrollOffset;
    private int maxScroll;
    private boolean scrolling;
    private boolean scrollFling;
    private float scrollStartOffset;
    private float lastTouchY;
    private long lastTouchUptime;
    private float lastVelocity;

    private int pressedRow = -1;
    private int draggingRow = -1;
    private boolean dragMoved;
    private float dragDownY;
    private boolean pressedAdd;
    private boolean pressedClose;
    private boolean pressedSave;
    private boolean pressedNote;
    private boolean pressedAddApp;

    private final Runnable flingRunnable = new Runnable() {
        @Override
        public void run() {
            if (!scrollFling || !scroller.computeScrollOffset()) {
                scrollFling = false;
                return;
            }
            scrollOffset = scroller.getCurrY();
            invalidate();
            postOnAnimation(this);
        }
    };

    public EfficientLayoutOverlayView(Context context) {
        super(context);
        setWillNotDraw(false);
        setClickable(true);
        setFocusable(true);
        setBackgroundColor(Color.TRANSPARENT);
        scroller = new OverScroller(context);
        touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        strokePaint.setStyle(Paint.Style.STROKE);
        dashPaint.setStyle(Paint.Style.STROKE);
        textPaint.setTextAlign(Paint.Align.LEFT);
    }

    public void setListener(Listener listener) {
        this.listener = listener;
    }

    public Mode mode() {
        return mode;
    }

    public void setHome(List<HomeRow> rows) {
        setHome(rows, false);
    }

    public void setHome(List<HomeRow> rows, boolean slotLayout) {
        this.mode = slotLayout ? Mode.SLOT_HOME : Mode.HOME;
        this.rows = rows == null ? Collections.<HomeRow>emptyList() : new ArrayList<>(rows);
        scrollOffset = 0f;
        scrollFling = false;
        scroller.forceFinished(true);
        pressedRow = -1;
        draggingRow = -1;
        pressedHomeTab = 0;
        chooserOpen = false;
        chooserTiles.clear();
        resetSidebarTouch();
        resetSlotTouch();
        invalidate();
    }

    public void setSlotEditor(String title, SlotLayout layout, Bitmap background,
                              List<SlotTile> sideTiles, SlotTile mainTile) {
        this.mode = Mode.SLOT_EDITOR;
        this.slotEditorTitle = TextUtils.isEmpty(title) ? "新建slot布局" : title;
        this.slotEditorLayout = layout;
        this.editorBackground = background;
        this.slotSideTiles = sideTiles == null
                ? Collections.<SlotTile>emptyList() : new ArrayList<>(sideTiles);
        this.slotMainTile = mainTile;
        this.chooserOpen = false;
        resetSlotTouch();
        resetSidebarTouch();
        invalidate();
    }

    public void setEditor(String title, EfficientLayout layout, Bitmap background,
                          RectF canvas, List<EditorApp> apps, List<RectF> emptySlots,
                          List<SidebarItem> sidebarItems, String focusedInstanceKey) {
        this.mode = Mode.EDITOR;
        this.editorTitle = TextUtils.isEmpty(title) ? "新建布局" : title;
        this.editorLayout = layout;
        this.editorBackground = background;
        if (canvas != null) {
            canvasRect.set(canvas);
        } else {
            canvasRect.setEmpty();
        }
        this.editorApps = apps == null
                ? Collections.<EditorApp>emptyList() : new ArrayList<>(apps);
        this.emptySlots = emptySlots == null
                ? Collections.<RectF>emptyList() : new ArrayList<>(emptySlots);
        this.sidebarItems = sidebarItems == null
                ? Collections.<SidebarItem>emptyList() : new ArrayList<>(sidebarItems);
        this.focusedInstanceKey =
                focusedInstanceKey == null ? "" : focusedInstanceKey;
        invalidate();
    }

    public boolean dismissChooser() {
        if (!chooserOpen) {
            return false;
        }
        closeChooser();
        return true;
    }

    private void openChooser() {
        chooserOpen = true;
        String patternId = editorLayout == null
                ? EfficientLayoutPatterns.FREE : editorLayout.patternId;
        int count = EfficientLayoutPatterns.countFor(patternId);
        chooserTab = count >= 2 ? count : 0;
        pressedChooserClose = false;
        chooserTiles.clear();
        if (listener != null) {
            listener.onChooserVisibilityChanged(true);
        }
        invalidate();
    }

    private void closeChooser() {
        if (!chooserOpen) {
            return;
        }
        chooserOpen = false;
        chooserTiles.clear();
        pressedChooserClose = false;
        if (listener != null) {
            listener.onChooserVisibilityChanged(false);
        }
        invalidate();
    }

    public void setFocusedInstanceKey(String instanceKey) {
        String focused = instanceKey == null ? "" : instanceKey;
        if (focused.equals(focusedInstanceKey)) {
            return;
        }
        focusedInstanceKey = focused;
        invalidate();
    }

    public EfficientLayout editorLayout() {
        return editorLayout;
    }

    public RectF canvasRect() {
        RectF copy = new RectF();
        copy.set(canvasRect);
        return copy;
    }

    // ---------------------------------------------------------------- drawing

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        scrimPaint.setColor(SCRIM_COLOR);
        canvas.drawRect(0, 0, getWidth(), getHeight(), scrimPaint);
        if (mode == Mode.EDITOR) {
            drawEditor(canvas);
        } else if (mode == Mode.SLOT_EDITOR) {
            drawSlotEditor(canvas);
        } else {
            drawHome(canvas);
        }
    }

    /** Keeps the header controls below the system status bar on the overlay window. */
    private float topInset() {
        int resourceId = getResources().getIdentifier(
                "status_bar_height", "dimen", "android");
        int statusBar = resourceId > 0
                ? getResources().getDimensionPixelSize(resourceId) : 0;
        return Math.max(dp(10), statusBar + dp(8));
    }

    private void drawHome(Canvas canvas) {
        boolean slotMode = mode == Mode.SLOT_HOME;
        float top = topInset() + dp(14);
        computeHomeTabRects(top);
        drawHomeTabs(canvas, slotMode);

        drawCloseButton(canvas, closeCenterX(), top + dp(18), pressedClose);
        drawCircleButton(canvas, addCenterX(), top + dp(18), "+", ADD_COLOR, pressedAdd);

        float columnsTop = top + dp(44);
        drawColumnHeader(canvas, columnsTop, slotMode);

        float listTop = columnsTop + dp(30);
        float listBottom = getHeight() - dp(16);
        float rowHeight = rowHeight();
        maxScroll = Math.max(0,
                Math.round(rows.size() * rowHeight - (listBottom - listTop)));
        scrollOffset = Math.max(0f, Math.min(maxScroll, scrollOffset));

        canvas.save();
        canvas.clipRect(0, listTop, getWidth(), listBottom);
        if (rows.isEmpty()) {
            textPaint.setTypeface(Typeface.DEFAULT);
            textPaint.setTextSize(sp(15));
            textPaint.setColor(SUBTITLE_COLOR);
            textPaint.setTextAlign(Paint.Align.CENTER);
            canvas.drawText(slotMode
                            ? "还没有slot布局，点击右上角 + 创建一个"
                            : "还没有高效布局，点击右上角 + 创建一个",
                    getWidth() / 2f, listTop + dp(64), textPaint);
            textPaint.setTextAlign(Paint.Align.LEFT);
        }
        for (int index = 0; index < rows.size(); index++) {
            float rowTop = listTop + index * rowHeight - scrollOffset;
            if (rowTop + rowHeight < listTop || rowTop > listBottom) {
                continue;
            }
            drawRow(canvas, rows.get(index), index, rowTop, rowHeight, slotMode);
        }
        canvas.restore();

        if (rows.size() > 1) {
            textPaint.setTypeface(Typeface.DEFAULT);
            textPaint.setTextSize(sp(12));
            textPaint.setColor(SUBTITLE_COLOR);
            textPaint.setTextAlign(Paint.Align.CENTER);
            canvas.drawText("拖动行首图标可调整顺序", getWidth() / 2f,
                    getHeight() - dp(6), textPaint);
            textPaint.setTextAlign(Paint.Align.LEFT);
        }
    }

    /** Tabs at the top: 高效布局, then slot布局 to its right. */
    private void computeHomeTabRects(float top) {
        textPaint.setTypeface(boldTypeface);
        textPaint.setTextSize(sp(18));
        float baseline = top + dp(24);
        float startX = dp(80);
        float firstWidth = textPaint.measureText("高效布局");
        float secondWidth = textPaint.measureText("slot布局");
        float tabTop = top + dp(2);
        float tabBottom = top + dp(38);
        effTabRect.set(startX - dp(4), tabTop, startX + firstWidth + dp(4), tabBottom);
        float secondLeft = startX + firstWidth + dp(18);
        slotTabRect.set(secondLeft - dp(4), tabTop,
                secondLeft + secondWidth + dp(4), tabBottom);
        // Keep the measured baseline used by drawHomeTabs in sync.
        homeTabBaseline = baseline;
    }

    private float homeTabBaseline;

    private void drawHomeTabs(Canvas canvas, boolean slotMode) {
        textPaint.setTypeface(boldTypeface);
        textPaint.setTextSize(sp(18));
        float baseline = homeTabBaseline;
        float firstX = effTabRect.left + dp(4);
        float secondX = slotTabRect.left + dp(4);
        textPaint.setColor(slotMode ? SUBTITLE_COLOR : TITLE_COLOR);
        canvas.drawText("高效布局", firstX, baseline, textPaint);
        textPaint.setColor(slotMode ? TITLE_COLOR : SUBTITLE_COLOR);
        canvas.drawText("slot布局", secondX, baseline, textPaint);
        strokePaint.setStrokeWidth(dp(2));
        strokePaint.setColor(ADD_COLOR);
        RectF active = slotMode ? slotTabRect : effTabRect;
        canvas.drawLine(active.left + dp(4), baseline + dp(7),
                active.right - dp(4), baseline + dp(7), strokePaint);
    }

    private void drawColumnHeader(Canvas canvas, float top, boolean slotMode) {
        float rowLeft = dp(12);
        float rowRight = getWidth() - dp(12);
        paint.setColor(0x55151a21);
        tempRect.set(rowLeft, top, rowRight, top + dp(26));
        canvas.drawRoundRect(tempRect, dp(8), dp(8), paint);
        textPaint.setTypeface(boldTypeface);
        textPaint.setTextSize(sp(12));
        textPaint.setColor(SUBTITLE_COLOR);
        float baseline = top + dp(17);
        canvas.drawText("拖动", rowLeft + dp(8), baseline, textPaint);
        canvas.drawText(slotMode ? "备注 / 内容" : "备注 / 分辨率",
                rowLeft + dp(46), baseline, textPaint);
        textPaint.setTextAlign(Paint.Align.CENTER);
        canvas.drawText("缩略图", thumbnailCenterX(), baseline, textPaint);
        canvas.drawText("编辑", editCenterX(), baseline, textPaint);
        canvas.drawText("打开", openCenterX(), baseline, textPaint);
        canvas.drawText("删除", deleteCenterX(), baseline, textPaint);
        textPaint.setTextAlign(Paint.Align.LEFT);
    }

    private void drawRow(Canvas canvas, HomeRow row, int index, float top, float height,
                         boolean slotMode) {
        float rowLeft = dp(12);
        float rowRight = getWidth() - dp(12);
        boolean dragging = index == draggingRow;
        boolean pressed = index == pressedRow;
        paint.setColor(dragging ? ROW_DRAGGING_COLOR
                : pressed ? ROW_PRESSED_COLOR : ROW_COLOR);
        tempRect.set(rowLeft, top + dp(4), rowRight, top + height - dp(4));
        float radius = dp(12);
        if (dragging) {
            paint.setShadowLayer(dp(8), 0, dp(3), 0x88000000);
        }
        canvas.drawRoundRect(tempRect, radius, radius, paint);
        paint.clearShadowLayer();
        strokePaint.setStrokeWidth(dp(1));
        strokePaint.setColor(PANEL_STROKE);
        canvas.drawRoundRect(tempRect, radius, radius, strokePaint);

        // Column 0: drag handle (three lines).
        float handleX = rowLeft + dp(27);
        float handleY = top + height / 2f;
        strokePaint.setColor(SUBTITLE_COLOR);
        strokePaint.setStrokeWidth(dp(2));
        for (int line = -1; line <= 1; line++) {
            canvas.drawLine(handleX - dp(8), handleY + line * dp(5),
                    handleX + dp(8), handleY + line * dp(5), strokePaint);
        }

        // Column 1: note + resolution.
        textPaint.setTypeface(boldTypeface);
        textPaint.setTextSize(sp(15));
        textPaint.setColor(TITLE_COLOR);
        float textLeft = rowLeft + dp(46);
        float textRight = thumbnailCenterX() - dp(44);
        String note = TextUtils.isEmpty(row.note) ? "未命名布局" : row.note;
        canvas.save();
        canvas.clipRect(textLeft, top, textRight, top + height);
        canvas.drawText(note, textLeft, top + height / 2f - dp(3), textPaint);
        textPaint.setTypeface(Typeface.DEFAULT);
        textPaint.setTextSize(sp(12));
        textPaint.setColor(SUBTITLE_COLOR);
        canvas.drawText(slotMode
                        ? row.appCount + " 个内容"
                        : row.resolution + " · " + row.appCount + " 个应用",
                textLeft, top + height / 2f + dp(15), textPaint);
        canvas.restore();

        // Column 2: thumbnail.
        float thumbW = thumbnailWidth();
        float thumbH = thumbnailHeight();
        float thumbLeft = thumbnailCenterX() - thumbW / 2f;
        float thumbTop = top + (height - thumbH) / 2f;
        tempRect.set(thumbLeft, thumbTop, thumbLeft + thumbW, thumbTop + thumbH);
        paint.setColor(0xff05070a);
        canvas.drawRoundRect(tempRect, dp(6), dp(6), paint);
        if (row.thumbnail != null && !row.thumbnail.isRecycled()) {
            canvas.save();
            canvas.clipRect(tempRect);
            canvas.drawBitmap(row.thumbnail, null, tempRect, paint);
            canvas.restore();
        }
        strokePaint.setStrokeWidth(dp(1));
        strokePaint.setColor(0x44ffffff);
        canvas.drawRoundRect(tempRect, dp(6), dp(6), strokePaint);

        // Columns 3/4/5: edit, open and delete buttons.
        drawPill(canvas, editCenterX(), top + height / 2f, "编辑", EDIT_COLOR);
        drawPill(canvas, openCenterX(), top + height / 2f, "打开", OPEN_COLOR);
        drawPill(canvas, deleteCenterX(), top + height / 2f, "删除", DELETE_COLOR);
    }

    private void drawPill(Canvas canvas, float centerX, float centerY, String text,
                          int color) {
        float width = dp(52);
        float height = dp(30);
        tempRect.set(centerX - width / 2f, centerY - height / 2f,
                centerX + width / 2f, centerY + height / 2f);
        paint.setColor(color);
        canvas.drawRoundRect(tempRect, height / 2f, height / 2f, paint);
        textPaint.setTypeface(boldTypeface);
        textPaint.setTextSize(sp(13));
        textPaint.setColor(Color.WHITE);
        textPaint.setTextAlign(Paint.Align.CENTER);
        Paint.FontMetrics metrics = textPaint.getFontMetrics();
        canvas.drawText(text, centerX,
                centerY - (metrics.ascent + metrics.descent) / 2f, textPaint);
        textPaint.setTextAlign(Paint.Align.LEFT);
    }

    private void drawCircleButton(Canvas canvas, float cx, float cy, String glyph,
                                  int color, boolean pressed) {
        float radius = dp(18) * (pressed ? 1.08f : 1f);
        paint.setColor(color);
        canvas.drawCircle(cx, cy, radius, paint);
        textPaint.setTypeface(boldTypeface);
        textPaint.setTextSize(sp(20));
        textPaint.setColor(Color.WHITE);
        textPaint.setTextAlign(Paint.Align.CENTER);
        Paint.FontMetrics metrics = textPaint.getFontMetrics();
        canvas.drawText(glyph, cx,
                cy - (metrics.ascent + metrics.descent) / 2f, textPaint);
        textPaint.setTextAlign(Paint.Align.LEFT);
    }

    /** Explicit 关闭 pill so the page always has a visible way back. */
    private void drawCloseButton(Canvas canvas, float centerX, float centerY,
                                 boolean pressed) {
        float width = dp(48);
        float height = dp(28) * (pressed ? 1.06f : 1f);
        tempRect.set(centerX - width / 2f, centerY - height / 2f,
                centerX + width / 2f, centerY + height / 2f);
        paint.setColor(0x66ffffff);
        canvas.drawRoundRect(tempRect, height / 2f, height / 2f, paint);
        strokePaint.setStrokeWidth(dp(1));
        strokePaint.setColor(0x55ffffff);
        canvas.drawRoundRect(tempRect, height / 2f, height / 2f, strokePaint);
        textPaint.setTypeface(boldTypeface);
        textPaint.setTextSize(sp(13));
        textPaint.setColor(Color.WHITE);
        textPaint.setTextAlign(Paint.Align.CENTER);
        Paint.FontMetrics metrics = textPaint.getFontMetrics();
        canvas.drawText("关闭", centerX,
                centerY - (metrics.ascent + metrics.descent) / 2f, textPaint);
        textPaint.setTextAlign(Paint.Align.LEFT);
    }

    private void drawEditor(Canvas canvas) {
        if (editorBackground != null && !editorBackground.isRecycled()) {
            tempRect.set(0, 0, getWidth(), getHeight());
            canvas.drawBitmap(editorBackground, null, tempRect, paint);
        }
        paint.setColor(0xe605070a);
        canvas.drawRect(0, 0, getWidth(), getHeight(), paint);

        drawEditorTopBar(canvas);

        if (!canvasRect.isEmpty()) {
            paint.setColor(CANVAS_COLOR);
            canvas.drawRect(canvasRect, paint);
            float cell = dp(24);
            strokePaint.setStrokeWidth(dp(1));
            strokePaint.setColor(CANVAS_GRID);
            for (float x = canvasRect.left; x <= canvasRect.right; x += cell) {
                canvas.drawLine(x, canvasRect.top, x, canvasRect.bottom, strokePaint);
            }
            for (float y = canvasRect.top; y <= canvasRect.bottom; y += cell) {
                canvas.drawLine(canvasRect.left, y, canvasRect.right, y, strokePaint);
            }
            strokePaint.setStrokeWidth(dp(2));
            strokePaint.setColor(CANVAS_BORDER);
            canvas.drawRect(canvasRect, strokePaint);

            for (RectF slot : emptySlots) {
                drawEmptySlot(canvas, slot);
            }
            if (editorApps.isEmpty() && emptySlots.isEmpty()) {
                textPaint.setTypeface(Typeface.DEFAULT);
                textPaint.setTextSize(sp(15));
                textPaint.setColor(SUBTITLE_COLOR);
                textPaint.setTextAlign(Paint.Align.CENTER);
                canvas.drawText("点击顶部“+ 应用”开始布置布局",
                        canvasRect.centerX(), canvasRect.centerY(), textPaint);
                textPaint.setTextAlign(Paint.Align.LEFT);
            }
            for (EditorApp app : editorApps) {
                drawEditorApp(canvas, app);
            }
        }
        drawSidebar(canvas);
        if (chooserOpen) {
            drawChooser(canvas);
        }
    }

    private void drawEmptySlot(Canvas canvas, RectF bounds) {
        if (bounds == null || bounds.width() <= 0 || bounds.height() <= 0) {
            return;
        }
        dashPaint.setStyle(Paint.Style.STROKE);
        dashPaint.setStrokeWidth(dp(1.5f));
        dashPaint.setColor(0x88ffffff);
        dashPaint.setPathEffect(new DashPathEffect(
                new float[]{dp(6), dp(5)}, 0f));
        canvas.drawRoundRect(bounds, dp(8), dp(8), dashPaint);
        dashPaint.setPathEffect(null);
        float cx = bounds.centerX();
        float cy = bounds.centerY();
        float size = Math.min(dp(16),
                Math.min(bounds.width(), bounds.height()) * 0.16f);
        if (bounds.height() > dp(56)) {
            drawPlus(canvas, cx, cy - dp(4), size);
            textPaint.setTypeface(Typeface.DEFAULT);
            textPaint.setTextSize(sp(11));
            textPaint.setColor(SUBTITLE_COLOR);
            textPaint.setTextAlign(Paint.Align.CENTER);
            canvas.drawText("空槽", cx, cy + dp(20), textPaint);
            textPaint.setTextAlign(Paint.Align.LEFT);
        } else {
            drawPlus(canvas, cx, cy, size);
        }
    }

    private void drawPlus(Canvas canvas, float cx, float cy, float size) {
        strokePaint.setStrokeWidth(dp(1.8f));
        strokePaint.setColor(0xccffffff);
        float half = Math.max(dp(4), size / 2f);
        canvas.drawLine(cx - half, cy, cx + half, cy, strokePaint);
        canvas.drawLine(cx, cy - half, cx, cy + half, strokePaint);
    }

    // ----------------------------------------------------------- slot editor

    private float slotEditorTop() {
        return topInset() + dp(10);
    }

    private float slotEditorBarHeight() {
        return dp(82);
    }

    private float slotEditorContentTop() {
        return slotEditorTop() + slotEditorBarHeight() + dp(10);
    }

    private float slotEditorAddAppCenterX() {
        return getWidth() - dp(12) - dp(39);
    }

    private float slotEditorAddFloatingCenterX() {
        return slotEditorAddAppCenterX() - dp(88);
    }

    /** Computes the side-slot grid, main slot frame and 添加slot button rects. */
    private void computeSlotGeometry() {
        slotTileRects.clear();
        float margin = dp(10);
        float contentTop = slotEditorContentTop();
        float contentBottom = getHeight() - margin;
        float sideLeft = margin;
        float sideWidth = Math.min(dp(190), getWidth() * 0.36f);
        float sideRight = sideLeft + sideWidth;
        slotSidePanelRect.set(sideLeft, contentTop, sideRight, contentBottom);
        float pad = dp(4);
        float headerH = dp(20);
        float addH = dp(34);
        float gap = dp(6);
        float listTop = contentTop + headerH;
        float listBottom = contentBottom - addH - dp(6);
        float tileW = Math.max(dp(24), (sideWidth - pad * 2 - gap) / 2f);
        float aspect = getWidth() > 0
                ? getHeight() / (float) Math.max(1, getWidth()) : 16f / 9f;
        aspect = Math.max(1f, Math.min(2.6f, aspect));
        int count = slotSideTiles.size();
        int rows = Math.max(1, (count + 1) / 2);
        float listHeight = Math.max(dp(40), listBottom - listTop);
        float fitHeight = (listHeight - gap * (rows - 1)) / rows;
        float tileH = Math.max(dp(44), Math.min(dp(210),
                Math.min(tileW * aspect, fitHeight)));
        slotSideMaxScroll = 0;
        slotSideScroll = 0f;
        for (int index = 0; index < count; index++) {
            int row = index / 2;
            int col = index % 2;
            float left = sideLeft + pad + col * (tileW + gap);
            float top = listTop + row * (tileH + gap) - slotSideScroll;
            slotTileRects.put("side:" + index,
                    new RectF(left, top, left + tileW, top + tileH));
        }
        slotAddSlotRect.set(sideLeft + pad, contentBottom - addH,
                sideRight - pad, contentBottom);

        float mainLeft = sideRight + dp(12);
        float mainRight = getWidth() - margin;
        float availableW = Math.max(1f, mainRight - mainLeft);
        float availableH = Math.max(1f, contentBottom - contentTop);
        float frameAspect = getWidth() > 0
                ? getWidth() / (float) Math.max(1, getHeight()) : 9f / 16f;
        if (!(frameAspect > 0f) || Float.isInfinite(frameAspect)) {
            frameAspect = 9f / 16f;
        }
        float width = Math.min(availableW, availableH * frameAspect);
        float height = width / frameAspect;
        if (height > availableH) {
            height = availableH;
            width = height * frameAspect;
        }
        float left = mainLeft + (availableW - width) / 2f;
        float top = contentTop + (availableH - height) / 2f;
        slotTileRects.put("main", new RectF(left, top, left + width, top + height));
    }

    private void drawSlotEditorTopBar(Canvas canvas) {
        float top = slotEditorTop();
        float height = slotEditorBarHeight();
        paint.setColor(0xdd121820);
        tempRect.set(dp(12), top, getWidth() - dp(12), top + height);
        canvas.drawRoundRect(tempRect, dp(14), dp(14), paint);
        strokePaint.setStrokeWidth(dp(1));
        strokePaint.setColor(PANEL_STROKE);
        canvas.drawRoundRect(tempRect, dp(14), dp(14), strokePaint);

        float row1 = top + dp(24);
        float row2 = top + dp(63);
        drawCloseButton(canvas, closeCenterX(), row1, pressedClose);

        float titleLeft = closeCenterX() + dp(36);
        textPaint.setTypeface(boldTypeface);
        textPaint.setTextSize(sp(15));
        textPaint.setColor(TITLE_COLOR);
        canvas.drawText(slotEditorTitle, titleLeft, top + dp(20), textPaint);
        textPaint.setTypeface(Typeface.DEFAULT);
        textPaint.setTextSize(sp(11));
        textPaint.setColor(SUBTITLE_COLOR);
        SlotLayout layout = slotEditorLayout;
        String subtitle = layout == null ? ""
                : layout.sideSlotCount() + " 侧边 · " + layout.contentCount()
                + " 内容"
                + (layout.floatingWindowCount() > 0
                ? " · " + layout.floatingWindowCount() + " 浮窗" : "");
        canvas.drawText(fitText(subtitle, Math.max(dp(60),
                        noteCenterX() - dp(38) - titleLeft)),
                titleLeft, top + dp(36), textPaint);

        drawTopBarButton(canvas, saveCenterX(), row1, "保存", SAVE_COLOR,
                pressedSave);
        drawTopBarButton(canvas, noteCenterX(), row1, "备注", NOTE_COLOR,
                pressedNote);
        drawTopBarButton(canvas, slotEditorAddFloatingCenterX(), row2,
                "添加浮窗", NOTE_COLOR, pressedSlotAddFloating, 78f);
        drawTopBarButton(canvas, slotEditorAddAppCenterX(), row2,
                "+ 应用", ADD_COLOR, pressedAddApp, 78f);
    }

    private void drawSlotEditor(Canvas canvas) {
        if (editorBackground != null && !editorBackground.isRecycled()) {
            tempRect.set(0, 0, getWidth(), getHeight());
            canvas.drawBitmap(editorBackground, null, tempRect, paint);
        }
        paint.setColor(0xe605070a);
        canvas.drawRect(0, 0, getWidth(), getHeight(), paint);

        drawSlotEditorTopBar(canvas);
        computeSlotGeometry();

        float contentTop = slotEditorContentTop();
        float contentBottom = getHeight() - dp(10);
        float pad = dp(4);
        float headerH = dp(20);
        float addH = dp(34);

        paint.setColor(0xcc121820);
        canvas.drawRoundRect(slotSidePanelRect, dp(12), dp(12), paint);
        strokePaint.setStrokeWidth(dp(1));
        strokePaint.setColor(PANEL_STROKE);
        canvas.drawRoundRect(slotSidePanelRect, dp(12), dp(12), strokePaint);
        textPaint.setTypeface(boldTypeface);
        textPaint.setTextSize(sp(11));
        textPaint.setColor(SUBTITLE_COLOR);
        canvas.drawText("侧边 slot", slotSidePanelRect.left + dp(8),
                contentTop + dp(14), textPaint);

        float listTop = contentTop + headerH;
        float listBottom = contentBottom - addH - dp(6);
        canvas.save();
        canvas.clipRect(slotSidePanelRect.left + dp(2), listTop,
                slotSidePanelRect.right - dp(2), listBottom);
        for (int index = 0; index < slotSideTiles.size(); index++) {
            String key = "side:" + index;
            RectF rect = slotTileRects.get(key);
            if (rect == null || rect.bottom < listTop || rect.top > listBottom) {
                continue;
            }
            drawSlotTile(canvas, key, slotSideTiles.get(index), rect,
                    "侧" + (index + 1));
        }
        canvas.restore();

        // 添加slot button fixed at the bottom of the side column.
        paint.setColor(pressedSlotAdd ? 0xff2f6bd0 : 0xcc263a55);
        canvas.drawRoundRect(slotAddSlotRect, dp(10), dp(10), paint);
        strokePaint.setStrokeWidth(dp(1));
        strokePaint.setColor(0x66ffffff);
        canvas.drawRoundRect(slotAddSlotRect, dp(10), dp(10), strokePaint);
        float addCx = slotAddSlotRect.centerX();
        float addCy = slotAddSlotRect.centerY();
        drawPlus(canvas, addCx - dp(20), addCy, dp(10));
        textPaint.setTypeface(Typeface.DEFAULT);
        textPaint.setTextSize(sp(11));
        textPaint.setColor(TITLE_COLOR);
        textPaint.setTextAlign(Paint.Align.LEFT);
        canvas.drawText("添加slot", addCx - dp(10), addCy + dp(4), textPaint);

        RectF mainRect = slotTileRects.get("main");
        if (mainRect != null) {
            drawSlotTile(canvas, "main", slotMainTile, mainRect, "主 slot");
        }
    }

    private void drawSlotTile(Canvas canvas, String key, SlotTile tile, RectF rect,
                              String cornerLabel) {
        if (rect == null || rect.width() <= 0 || rect.height() <= 0) {
            return;
        }
        SlotTile item = tile == null
                ? new SlotTile(key, "", "", null, true) : tile;
        boolean dragging = key.equals(draggingSlotKey);
        boolean target = !draggingSlotKey.isEmpty()
                && !draggingSlotKey.equals(key) && key.equals(dragTargetSlotKey);
        float radius = dp(10);
        if (dragging) {
            paint.setColor(0xcc2f5d7a);
        } else if (target) {
            paint.setColor(0xcc2f5d7a);
        } else {
            paint.setColor(item.empty ? 0x33121820 : 0xdd1b232c);
        }
        canvas.drawRoundRect(rect, radius, radius, paint);
        if (item.empty) {
            dashPaint.setStyle(Paint.Style.STROKE);
            dashPaint.setStrokeWidth(dp(1.2f));
            dashPaint.setColor(0x88ffffff);
            dashPaint.setPathEffect(new DashPathEffect(new float[]{dp(5), dp(4)}, 0f));
            canvas.drawRoundRect(rect, radius, radius, dashPaint);
            dashPaint.setPathEffect(null);
        } else {
            strokePaint.setStrokeWidth(dp(target ? 2f : 1f));
            strokePaint.setColor(target ? CARD_FOCUSED : PANEL_STROKE);
            canvas.drawRoundRect(rect, radius, radius, strokePaint);
        }

        textPaint.setTypeface(Typeface.DEFAULT);
        textPaint.setTextSize(sp(9));
        textPaint.setColor(SUBTITLE_COLOR);
        textPaint.setTextAlign(Paint.Align.LEFT);
        canvas.drawText(fitText(cornerLabel, rect.width() - dp(24)),
                rect.left + dp(5), rect.top + dp(12), textPaint);

        if (item.empty) {
            float cx = rect.centerX();
            float cy = rect.centerY() - dp(4);
            drawPlus(canvas, cx, cy, Math.min(dp(14), rect.width() * 0.26f));
            textPaint.setTextAlign(Paint.Align.CENTER);
            textPaint.setTextSize(sp(9));
            textPaint.setColor(SUBTITLE_COLOR);
            canvas.drawText(rect.width() > dp(68) ? "添加应用/布局" : "添加",
                    cx, Math.min(rect.bottom - dp(6), cy + dp(18)), textPaint);
            textPaint.setTextAlign(Paint.Align.LEFT);
            return;
        }

        float labelSpace = dp(16);
        float kindSpace = item.kindLabel.isEmpty() ? 0f : dp(12);
        float iconSize = Math.min(dp(46),
                Math.min(rect.width() * 0.56f,
                        Math.max(dp(12), (rect.height() - dp(22)
                                - labelSpace - kindSpace) * 0.72f)));
        float cx = rect.centerX();
        float iconTop = rect.top + dp(16)
                + Math.max(0f, (rect.height() - dp(22) - labelSpace
                - kindSpace - iconSize) / 2f);
        if (item.icon != null) {
            item.icon.setBounds(Math.round(cx - iconSize / 2f),
                    Math.round(iconTop), Math.round(cx + iconSize / 2f),
                    Math.round(iconTop + iconSize));
            item.icon.draw(canvas);
        } else {
            paint.setColor(0x55ffffff);
            tempRect.set(cx - iconSize / 2f, iconTop, cx + iconSize / 2f,
                    iconTop + iconSize);
            canvas.drawRoundRect(tempRect, dp(6), dp(6), paint);
        }

        float labelY = rect.bottom - dp(4) - kindSpace;
        textPaint.setTypeface(Typeface.DEFAULT);
        textPaint.setTextSize(sp(9));
        textPaint.setColor(TITLE_COLOR);
        textPaint.setTextAlign(Paint.Align.CENTER);
        canvas.drawText(fitText(item.label, rect.width() - dp(6)),
                cx, labelY - dp(2), textPaint);
        if (!item.kindLabel.isEmpty()) {
            textPaint.setColor(0xff4cc9b8);
            canvas.drawText(item.kindLabel, cx, rect.bottom - dp(3), textPaint);
        }
        textPaint.setTextAlign(Paint.Align.LEFT);

        // X badge at the top-right corner: clears this slot's selection.
        float badgeCx = rect.right - dp(8);
        float badgeCy = rect.top + dp(8);
        paint.setColor(0xffe5484d);
        canvas.drawCircle(badgeCx, badgeCy, dp(9), paint);
        textPaint.setTypeface(boldTypeface);
        textPaint.setTextSize(sp(12));
        textPaint.setColor(Color.WHITE);
        textPaint.setTextAlign(Paint.Align.CENTER);
        Paint.FontMetrics badgeMetrics = textPaint.getFontMetrics();
        canvas.drawText("×", badgeCx,
                badgeCy - (badgeMetrics.ascent + badgeMetrics.descent) / 2f, textPaint);
        textPaint.setTextAlign(Paint.Align.LEFT);
    }

    // --------------------------------------------------------------- sidebar

    private float sidebarLeft() {
        return dp(SIDEBAR_LEFT_DP);
    }

    private float sidebarRight() {
        return dp(SIDEBAR_LEFT_DP + SIDEBAR_WIDTH_DP);
    }

    private float sidebarTop() {
        return topInset() + dp(EDITOR_TOP_BAR_DP);
    }

    private float sidebarBottom() {
        return getHeight() - dp(EDITOR_MARGIN_DP);
    }

    private float sidebarDropdownHeight() {
        return dp(34);
    }

    private float sidebarListTop() {
        return sidebarTop() + sidebarDropdownHeight() + dp(6);
    }

    private float sidebarAddRowHeight() {
        return dp(40);
    }

    private float sidebarAddTop() {
        return sidebarBottom() - sidebarAddRowHeight();
    }

    private float sidebarListBottom() {
        return sidebarAddTop() - dp(4);
    }

    private boolean isInSidebarAdd(float x, float y) {
        return x >= sidebarLeft() + dp(4) && x <= sidebarRight() - dp(4)
                && y >= sidebarAddTop() + dp(2) && y <= sidebarBottom() - dp(4);
    }

    private float sidebarTileHeight() {
        return dp(86);
    }

    private float sidebarTileGap() {
        return dp(6);
    }

    private float sidebarTileTop(int index) {
        return sidebarListTop() + index * sidebarTileHeight() - sidebarScroll;
    }

    private boolean isInSidebar(float x, float y) {
        return x >= sidebarLeft() && x <= sidebarRight()
                && y >= sidebarTop() && y <= sidebarBottom();
    }

    private boolean isInDropdown(float x, float y) {
        return x >= sidebarLeft() && x <= sidebarRight()
                && y >= sidebarTop() && y <= sidebarTop() + sidebarDropdownHeight();
    }

    private int sidebarIndexAt(float y) {
        float listTop = sidebarListTop();
        float listBottom = sidebarListBottom();
        if (y < listTop || y > listBottom) {
            return -1;
        }
        int index = (int) ((y - listTop + sidebarScroll) / sidebarTileHeight());
        return index >= 0 && index < sidebarItems.size() ? index : -1;
    }

    private float sidebarXBadgeCx(int index) {
        return sidebarRight() - dp(4) - dp(9);
    }

    private float sidebarXBadgeCy(int index) {
        return sidebarTileTop(index) + dp(9);
    }

    private boolean isOnSidebarXBadge(int index, float x, float y) {
        float dx = x - sidebarXBadgeCx(index);
        float dy = y - sidebarXBadgeCy(index);
        float radius = dp(15);
        return dx * dx + dy * dy <= radius * radius;
    }

    private float sidebarPinBadgeCx() {
        return sidebarLeft() + dp(4) + dp(9);
    }

    private float sidebarPinBadgeCy(int index) {
        return sidebarTileTop(index) + dp(9);
    }

    private boolean isOnSidebarPinBadge(int index, float x, float y) {
        float dx = x - sidebarPinBadgeCx();
        float dy = y - sidebarPinBadgeCy(index);
        float radius = dp(15);
        return dx * dx + dy * dy <= radius * radius;
    }

    private void drawSidebar(Canvas canvas) {
        float left = sidebarLeft();
        float right = sidebarRight();
        float top = sidebarTop();
        float bottom = sidebarBottom();
        if (right <= left || bottom <= top) {
            return;
        }
        paint.setColor(0xcc121820);
        tempRect.set(left, top, right, bottom);
        canvas.drawRoundRect(tempRect, dp(12), dp(12), paint);
        strokePaint.setStrokeWidth(dp(1));
        strokePaint.setColor(PANEL_STROKE);
        canvas.drawRoundRect(tempRect, dp(12), dp(12), strokePaint);

        // Pattern dropdown above the thumbnail list.
        float dropdownBottom = top + sidebarDropdownHeight();
        tempRect.set(left + dp(3), top + dp(3), right - dp(3), dropdownBottom - dp(3));
        paint.setColor(pressedDropdown ? ROW_PRESSED_COLOR : 0xee223044);
        canvas.drawRoundRect(tempRect, dp(8), dp(8), paint);
        strokePaint.setColor(0x66ffffff);
        canvas.drawRoundRect(tempRect, dp(8), dp(8), strokePaint);

        String patternLabel = EfficientLayoutPatterns.labelFor(
                editorLayout == null ? null : editorLayout.patternId);
        textPaint.setTypeface(boldTypeface);
        textPaint.setTextSize(sp(11));
        textPaint.setColor(TITLE_COLOR);
        textPaint.setTextAlign(Paint.Align.CENTER);
        Paint.FontMetrics dropdownMetrics = textPaint.getFontMetrics();
        float dropdownCenterY = (top + dropdownBottom) / 2f;
        canvas.drawText(fitText(patternLabel, dp(SIDEBAR_WIDTH_DP) - dp(26)),
                (left + right) / 2f - dp(4),
                dropdownCenterY - (dropdownMetrics.ascent + dropdownMetrics.descent) / 2f,
                textPaint);
        textPaint.setTextAlign(Paint.Align.LEFT);
        float arrowX = right - dp(15);
        strokePaint.setColor(TITLE_COLOR);
        strokePaint.setStrokeWidth(dp(1.6f));
        canvas.drawLine(arrowX - dp(4), dropdownCenterY - dp(2),
                arrowX, dropdownCenterY + dp(2), strokePaint);
        canvas.drawLine(arrowX, dropdownCenterY + dp(2),
                arrowX + dp(4), dropdownCenterY - dp(2), strokePaint);

        // Thumbnail list.
        float listTop = sidebarListTop();
        float listBottom = sidebarListBottom();
        int count = sidebarItems.size();
        float tileHeight = sidebarTileHeight();
        sidebarMaxScroll = Math.max(0,
                Math.round(count * tileHeight - (listBottom - listTop)));
        sidebarScroll = Math.max(0f, Math.min(sidebarMaxScroll, sidebarScroll));

        canvas.save();
        canvas.clipRect(left + dp(2), listTop, right - dp(2), listBottom);
        for (int index = 0; index < count; index++) {
            if (index == draggingSidebarIndex) {
                continue;
            }
            float tileTop = sidebarTileTop(index);
            if (tileTop + tileHeight < listTop || tileTop > listBottom) {
                continue;
            }
            drawSidebarItem(canvas, index, tileTop, false);
        }
        canvas.restore();
        if (draggingSidebarIndex >= 0 && draggingSidebarIndex < count) {
            float floatedTop = Math.max(top,
                    Math.min(getHeight() - tileHeight,
                            sidebarDragY - (tileHeight - sidebarTileGap()) / 2f));
            drawSidebarItem(canvas, draggingSidebarIndex, floatedTop, true);
        }

        // + button below the list: adds an empty slot (fixed layouts become 自由).
        tempRect.set(left + dp(4), sidebarAddTop() + dp(2),
                right - dp(4), bottom - dp(4));
        paint.setColor(pressedAddSlot ? 0xff2f6bd0 : 0xcc263a55);
        canvas.drawRoundRect(tempRect, dp(10), dp(10), paint);
        strokePaint.setStrokeWidth(dp(1));
        strokePaint.setColor(0x66ffffff);
        canvas.drawRoundRect(tempRect, dp(10), dp(10), strokePaint);
        drawPlus(canvas, tempRect.centerX(), tempRect.centerY() - dp(7), dp(12));
        textPaint.setTypeface(Typeface.DEFAULT);
        textPaint.setTextSize(sp(9));
        textPaint.setColor(TITLE_COLOR);
        textPaint.setTextAlign(Paint.Align.CENTER);
        canvas.drawText("添加空槽", tempRect.centerX(), tempRect.centerY() + dp(13),
                textPaint);
        textPaint.setTextAlign(Paint.Align.LEFT);
    }

    private void drawSidebarItem(Canvas canvas, int index, float tileTop,
                                 boolean dragged) {
        SidebarItem item = sidebarItems.get(index);
        float left = sidebarLeft() + dp(4);
        float right = sidebarRight() - dp(4);
        float bottom = tileTop + sidebarTileHeight() - sidebarTileGap();
        tempRect.set(left, tileTop, right, bottom);
        float radius = dp(10);

        if (item.empty) {
            paint.setColor(0x33121820);
            canvas.drawRoundRect(tempRect, radius, radius, paint);
            dashPaint.setStyle(Paint.Style.STROKE);
            dashPaint.setStrokeWidth(dp(1.2f));
            dashPaint.setColor(0x88ffffff);
            dashPaint.setPathEffect(new DashPathEffect(new float[]{dp(5), dp(4)}, 0f));
            canvas.drawRoundRect(tempRect, radius, radius, dashPaint);
            dashPaint.setPathEffect(null);
            float cx = (left + right) / 2f;
            float cy = (tileTop + bottom) / 2f;
            drawPlus(canvas, cx, cy - dp(8), dp(14));
            textPaint.setTypeface(Typeface.DEFAULT);
            textPaint.setTextSize(sp(10));
            textPaint.setColor(SUBTITLE_COLOR);
            textPaint.setTextAlign(Paint.Align.CENTER);
            canvas.drawText("空槽", cx, cy + dp(14), textPaint);
            textPaint.setTextAlign(Paint.Align.LEFT);
            return;
        }

        boolean focused = TextUtils.equals(focusedInstanceKey, item.instanceKey);
        boolean target = draggingSidebarIndex >= 0 && index == dragTargetIndex;
        boolean pressed = index == pressedSidebarIndex && draggingSidebarIndex < 0
                && !sidebarMoved;
        if (dragged) {
            paint.setColor(0xff35465a);
            paint.setShadowLayer(dp(10), 0, dp(4), 0xaa000000);
            canvas.drawRoundRect(tempRect, radius, radius, paint);
            paint.clearShadowLayer();
        } else {
            paint.setColor(target ? 0xcc2f5d7a
                    : focused ? 0xcc1f3a34
                    : pressed ? ROW_PRESSED_COLOR : 0xcc1f252d);
            canvas.drawRoundRect(tempRect, radius, radius, paint);
        }
        strokePaint.setStrokeWidth(dp(focused || target ? 2f : 1f));
        strokePaint.setColor(focused || target ? CARD_FOCUSED : PANEL_STROKE);
        canvas.drawRoundRect(tempRect, radius, radius, strokePaint);

        float iconSize = dp(38);
        float cx = (left + right) / 2f;
        float iconLeft = cx - iconSize / 2f;
        float iconTop = tileTop + dp(7);
        if (item.icon != null) {
            item.icon.setBounds(Math.round(iconLeft), Math.round(iconTop),
                    Math.round(iconLeft + iconSize), Math.round(iconTop + iconSize));
            item.icon.draw(canvas);
        }
        textPaint.setTypeface(Typeface.DEFAULT);
        textPaint.setTextSize(sp(10));
        textPaint.setColor(TITLE_COLOR);
        textPaint.setTextAlign(Paint.Align.CENTER);
        String label = fitText(item.label == null ? "" : item.label,
                right - left - dp(6));
        canvas.drawText(label, cx, tileTop + dp(62), textPaint);
        textPaint.setTextAlign(Paint.Align.LEFT);

        // X badge at the top-right corner.
        float badgeCx = right - dp(9);
        float badgeCy = tileTop + dp(9);
        paint.setColor(0xffe5484d);
        canvas.drawCircle(badgeCx, badgeCy, dp(9), paint);
        textPaint.setTypeface(boldTypeface);
        textPaint.setTextSize(sp(12));
        textPaint.setColor(Color.WHITE);
        textPaint.setTextAlign(Paint.Align.CENTER);
        Paint.FontMetrics badgeMetrics = textPaint.getFontMetrics();
        canvas.drawText("×", badgeCx,
                badgeCy - (badgeMetrics.ascent + badgeMetrics.descent) / 2f, textPaint);
        textPaint.setTextAlign(Paint.Align.LEFT);

        // Pin badge at the top-left corner: toggles the app's top z-order.
        float pinCx = left + dp(9);
        float pinCy = tileTop + dp(9);
        paint.setColor(item.pinned ? 0xfff5b301 : 0xaa1f252d);
        canvas.drawCircle(pinCx, pinCy, dp(9), paint);
        strokePaint.setStrokeWidth(dp(1));
        strokePaint.setColor(item.pinned ? 0x66ffffff : 0x55ffffff);
        canvas.drawCircle(pinCx, pinCy, dp(9), strokePaint);
        int pinColor = item.pinned ? 0xff1b232c : 0xddffffff;
        paint.setColor(pinColor);
        canvas.drawCircle(pinCx, pinCy - dp(1.5f), dp(3.2f), paint);
        strokePaint.setStrokeWidth(dp(1.6f));
        strokePaint.setColor(pinColor);
        canvas.drawLine(pinCx, pinCy + dp(1.5f), pinCx, pinCy + dp(5.2f), strokePaint);
    }

    private String fitText(String text, float maxWidth) {
        if (text == null) {
            return "";
        }
        if (textPaint.measureText(text) <= maxWidth) {
            return text;
        }
        String ellipsis = "…";
        String trimmed = text;
        while (trimmed.length() > 1
                && textPaint.measureText(trimmed + ellipsis) > maxWidth) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        return trimmed + ellipsis;
    }

    // --------------------------------------------------------------- chooser

    private float chooserPanelWidth() {
        return Math.min(getWidth() - dp(24), dp(420));
    }

    private float chooserPanelLeft() {
        return (getWidth() - chooserPanelWidth()) / 2f;
    }

    private float chooserPanelRight() {
        return chooserPanelLeft() + chooserPanelWidth();
    }

    private float chooserPanelTop() {
        return topInset() + dp(18);
    }

    private float chooserPanelBottom() {
        return getHeight() - dp(24);
    }

    private float chooserCloseCx() {
        return chooserPanelRight() - dp(24);
    }

    private float chooserCloseCy() {
        return chooserPanelTop() + dp(24);
    }

    private void drawChooser(Canvas canvas) {
        chooserTiles.clear();
        chooserTabRects.clear();
        paint.setColor(0xf205070a);
        canvas.drawRect(0, 0, getWidth(), getHeight(), paint);

        float panelLeft = chooserPanelLeft();
        float panelRight = chooserPanelRight();
        float panelTop = chooserPanelTop();
        float panelBottom = chooserPanelBottom();
        if (panelRight <= panelLeft || panelBottom <= panelTop) {
            return;
        }
        paint.setColor(0xff121820);
        tempRect.set(panelLeft, panelTop, panelRight, panelBottom);
        canvas.drawRoundRect(tempRect, dp(16), dp(16), paint);
        strokePaint.setStrokeWidth(dp(1));
        strokePaint.setColor(PANEL_STROKE);
        canvas.drawRoundRect(tempRect, dp(16), dp(16), strokePaint);

        textPaint.setTypeface(boldTypeface);
        textPaint.setTextSize(sp(16));
        textPaint.setColor(TITLE_COLOR);
        textPaint.setTextAlign(Paint.Align.LEFT);
        canvas.drawText("选择布局", panelLeft + dp(18), panelTop + dp(31), textPaint);

        float closeCx = chooserCloseCx();
        float closeCy = chooserCloseCy();
        paint.setColor(pressedChooserClose ? 0x66ffffff : 0x33ffffff);
        canvas.drawCircle(closeCx, closeCy, dp(13), paint);
        textPaint.setTypeface(boldTypeface);
        textPaint.setTextSize(sp(15));
        textPaint.setColor(Color.WHITE);
        textPaint.setTextAlign(Paint.Align.CENTER);
        Paint.FontMetrics closeMetrics = textPaint.getFontMetrics();
        canvas.drawText("×", closeCx,
                closeCy - (closeMetrics.ascent + closeMetrics.descent) / 2f, textPaint);
        textPaint.setTextAlign(Paint.Align.LEFT);

        // Tabs: 自由 + 2..8.
        float innerLeft = panelLeft + dp(14);
        float innerRight = panelRight - dp(14);
        float tabsTop = panelTop + dp(48);
        float tabsHeight = dp(34);
        float tabsGap = dp(4);
        float tabWidth = (innerRight - innerLeft - tabsGap * (CHOOSER_TABS.length - 1))
                / CHOOSER_TABS.length;
        Paint.FontMetrics tabMetrics = textPaint.getFontMetrics();
        for (int index = 0; index < CHOOSER_TABS.length; index++) {
            float tabLeft = innerLeft + index * (tabWidth + tabsGap);
            RectF rect = new RectF(tabLeft, tabsTop, tabLeft + tabWidth, tabsTop + tabsHeight);
            chooserTabRects.add(rect);
            boolean selected = chooserTab == CHOOSER_TABS[index];
            paint.setColor(selected ? SAVE_COLOR : 0x22ffffff);
            canvas.drawRoundRect(rect, dp(10), dp(10), paint);
            textPaint.setTypeface(selected ? boldTypeface : Typeface.DEFAULT);
            textPaint.setTextSize(sp(11));
            textPaint.setColor(selected ? Color.WHITE : SUBTITLE_COLOR);
            textPaint.setTextAlign(Paint.Align.CENTER);
            canvas.drawText(CHOOSER_TAB_LABELS[index], rect.centerX(),
                    rect.centerY() - (tabMetrics.ascent + tabMetrics.descent) / 2f,
                    textPaint);
        }
        textPaint.setTextAlign(Paint.Align.LEFT);

        float contentTop = tabsTop + tabsHeight + dp(14);
        float contentBottom = panelBottom - dp(14);
        float contentHeight = contentBottom - contentTop;
        if (contentHeight <= 0) {
            return;
        }
        String currentPattern = editorLayout == null
                ? EfficientLayoutPatterns.FREE : editorLayout.patternId;

        if (chooserTab == 0) {
            float tileHeight = Math.min(dp(100), contentHeight);
            ChooserTile tile = new ChooserTile(EfficientLayoutPatterns.FREE,
                    "自由布局", 0, 0);
            tile.bounds.set(innerLeft, contentTop, innerRight, contentTop + tileHeight);
            chooserTiles.add(tile);
            boolean selected = EfficientLayoutPatterns.byId(currentPattern) == null;
            paint.setColor(0xcc1f252d);
            canvas.drawRoundRect(tile.bounds, dp(12), dp(12), paint);
            strokePaint.setStrokeWidth(dp(selected ? 2f : 1f));
            strokePaint.setColor(selected ? SAVE_COLOR : PANEL_STROKE);
            canvas.drawRoundRect(tile.bounds, dp(12), dp(12), strokePaint);

            float boxSize = Math.min(dp(60), tileHeight - dp(24));
            RectF box = new RectF(tile.bounds.left + dp(16),
                    tile.bounds.centerY() - boxSize / 2f,
                    tile.bounds.left + dp(16) + boxSize,
                    tile.bounds.centerY() + boxSize / 2f);
            paint.setColor(CANVAS_COLOR);
            canvas.drawRoundRect(box, dp(8), dp(8), paint);
            strokePaint.setStrokeWidth(dp(1));
            strokePaint.setColor(CANVAS_BORDER);
            canvas.drawRoundRect(box, dp(8), dp(8), strokePaint);
            float step = box.width() / 4f;
            paint.setColor(0xff2f7df6);
            tempRect.set(box.left + step * 0.5f, box.top + step * 0.5f,
                    box.left + step * 2.2f, box.top + step * 1.9f);
            canvas.drawRoundRect(tempRect, dp(3), dp(3), paint);
            paint.setColor(0xff4cc9b8);
            tempRect.set(box.left + step * 1.8f, box.top + step * 1.6f,
                    box.right - step * 0.4f, box.bottom - step * 0.4f);
            canvas.drawRoundRect(tempRect, dp(3), dp(3), paint);
            paint.setColor(0xff8b7cf6);
            tempRect.set(box.left + step * 0.7f, box.top + step * 1.6f,
                    box.left + step * 1.7f, box.bottom - step * 0.5f);
            canvas.drawRoundRect(tempRect, dp(3), dp(3), paint);

            float textLeft = box.right + dp(16);
            textPaint.setTypeface(boldTypeface);
            textPaint.setTextSize(sp(15));
            textPaint.setColor(TITLE_COLOR);
            canvas.drawText("自由布局", textLeft, tile.bounds.centerY() - dp(4),
                    textPaint);
            textPaint.setTypeface(Typeface.DEFAULT);
            textPaint.setTextSize(sp(11));
            textPaint.setColor(SUBTITLE_COLOR);
            canvas.drawText("不限数量与位置，可自由拖动缩放", textLeft,
                    tile.bounds.centerY() + dp(16), textPaint);
            return;
        }

        List<EfficientLayoutPatterns.Pattern> patterns =
                EfficientLayoutPatterns.forCount(chooserTab);
        if (patterns.isEmpty()) {
            return;
        }
        int columns = patterns.size() <= 3 ? patterns.size() : 2;
        int rowCount = (patterns.size() + columns - 1) / columns;
        float gap = dp(10);
        float tileWidth = (innerRight - innerLeft - gap * (columns - 1)) / columns;
        float tileHeight = Math.min(dp(170),
                (contentHeight - gap * (rowCount - 1)) / rowCount);
        for (int index = 0; index < patterns.size(); index++) {
            EfficientLayoutPatterns.Pattern pattern = patterns.get(index);
            int row = index / columns;
            int col = index % columns;
            ChooserTile tile = new ChooserTile(pattern.id, pattern.label,
                    pattern.rows, pattern.cols);
            tile.bounds.set(
                    innerLeft + col * (tileWidth + gap),
                    contentTop + row * (tileHeight + gap),
                    innerLeft + col * (tileWidth + gap) + tileWidth,
                    contentTop + row * (tileHeight + gap) + tileHeight);
            chooserTiles.add(tile);

            boolean selected = pattern.id.equals(currentPattern);
            paint.setColor(0xcc1f252d);
            canvas.drawRoundRect(tile.bounds, dp(12), dp(12), paint);
            strokePaint.setStrokeWidth(dp(selected ? 2f : 1f));
            strokePaint.setColor(selected ? SAVE_COLOR : PANEL_STROKE);
            canvas.drawRoundRect(tile.bounds, dp(12), dp(12), strokePaint);

            float diagramMaxWidth = tile.bounds.width() - dp(28);
            float diagramMaxHeight = tile.bounds.height() - dp(54);
            if (diagramMaxWidth > dp(20) && diagramMaxHeight > dp(20)) {
                float canvasAspect = editorLayout != null && editorLayout.resolutionHeight > 0
                        ? editorLayout.resolutionWidth
                        / (float) editorLayout.resolutionHeight
                        : 9f / 16f;
                float diagramWidth = Math.min(diagramMaxWidth,
                        diagramMaxHeight * canvasAspect);
                float diagramHeight = diagramWidth / canvasAspect;
                RectF box = new RectF(
                        tile.bounds.centerX() - diagramWidth / 2f,
                        tile.bounds.top + dp(12)
                                + (diagramMaxHeight - diagramHeight) / 2f,
                        tile.bounds.centerX() + diagramWidth / 2f,
                        tile.bounds.top + dp(12)
                                + (diagramMaxHeight - diagramHeight) / 2f + diagramHeight);
                paint.setColor(CANVAS_COLOR);
                canvas.drawRoundRect(box, dp(6), dp(6), paint);
                strokePaint.setStrokeWidth(dp(1));
                strokePaint.setColor(CANVAS_BORDER);
                canvas.drawRoundRect(box, dp(6), dp(6), strokePaint);
                paint.setColor(0xff2f7df6);
                for (int cellRow = 0; cellRow < pattern.rows; cellRow++) {
                    float cellTop = box.top
                            + box.height() * cellRow / pattern.rows;
                    float cellBottom = box.top
                            + box.height() * (cellRow + 1) / pattern.rows;
                    for (int cellCol = 0; cellCol < pattern.cols; cellCol++) {
                        float cellLeft = box.left
                                + box.width() * cellCol / pattern.cols;
                        float cellRight = box.left
                                + box.width() * (cellCol + 1) / pattern.cols;
                        tempRect.set(cellLeft, cellTop, cellRight, cellBottom);
                        canvas.drawRect(tempRect, paint);
                    }
                }
            }
            textPaint.setTypeface(boldTypeface);
            textPaint.setTextSize(sp(12));
            textPaint.setColor(TITLE_COLOR);
            textPaint.setTextAlign(Paint.Align.CENTER);
            canvas.drawText(pattern.label, tile.bounds.centerX(),
                    tile.bounds.bottom - dp(12), textPaint);
            textPaint.setTextAlign(Paint.Align.LEFT);
        }
    }

    private void drawEditorTopBar(Canvas canvas) {
        float top = topInset() + dp(10);
        float height = dp(46);
        paint.setColor(0xdd121820);
        tempRect.set(dp(12), top, getWidth() - dp(12), top + height);
        canvas.drawRoundRect(tempRect, dp(14), dp(14), paint);
        strokePaint.setStrokeWidth(dp(1));
        strokePaint.setColor(PANEL_STROKE);
        canvas.drawRoundRect(tempRect, dp(14), dp(14), strokePaint);

        float barCenterY = top + height / 2f;
        drawCloseButton(canvas, closeCenterX(), barCenterY, pressedClose);

        float titleLeft = closeCenterX() + dp(36);
        textPaint.setTypeface(boldTypeface);
        textPaint.setTextSize(sp(17));
        textPaint.setColor(TITLE_COLOR);
        canvas.drawText(editorTitle, titleLeft, top + dp(20), textPaint);
        textPaint.setTypeface(Typeface.DEFAULT);
        textPaint.setTextSize(sp(12));
        textPaint.setColor(SUBTITLE_COLOR);
        EfficientLayout layout = editorLayout;
        String subtitle = layout == null ? ""
                : layout.resolutionLabel() + " · " + editorApps.size() + " 个应用";
        canvas.drawText(subtitle, titleLeft, top + dp(36), textPaint);

        drawTopBarButton(canvas, saveCenterX(), barCenterY, "保存", SAVE_COLOR,
                pressedSave);
        drawTopBarButton(canvas, noteCenterX(), barCenterY, "备注", NOTE_COLOR,
                pressedNote);
        drawTopBarButton(canvas, addAppCenterX(), barCenterY, "+ 应用", ADD_COLOR,
                pressedAddApp);
    }

    private void drawTopBarButton(Canvas canvas, float centerX, float centerY, String text,
                                  int color, boolean pressed) {
        drawTopBarButton(canvas, centerX, centerY, text, color, pressed, 68f);
    }

    private void drawTopBarButton(Canvas canvas, float centerX, float centerY, String text,
                                  int color, boolean pressed, float widthDp) {
        float width = dp(widthDp);
        float height = dp(30) * (pressed ? 1.06f : 1f);
        tempRect.set(centerX - width / 2f, centerY - height / 2f,
                centerX + width / 2f, centerY + height / 2f);
        paint.setColor(color);
        canvas.drawRoundRect(tempRect, height / 2f, height / 2f, paint);
        textPaint.setTypeface(boldTypeface);
        textPaint.setTextSize(sp(13));
        textPaint.setColor(Color.WHITE);
        textPaint.setTextAlign(Paint.Align.CENTER);
        Paint.FontMetrics metrics = textPaint.getFontMetrics();
        canvas.drawText(text, centerX,
                centerY - (metrics.ascent + metrics.descent) / 2f, textPaint);
        textPaint.setTextAlign(Paint.Align.LEFT);
    }

    private void drawEditorApp(Canvas canvas, EditorApp app) {
        if (app.bounds == null || app.bounds.width() <= 0 || app.bounds.height() <= 0) {
            return;
        }
        boolean focusedApp = TextUtils.equals(focusedInstanceKey, app.instanceKey);
        paint.setColor(CARD_COLOR);
        canvas.drawRoundRect(app.bounds, dp(8), dp(8), paint);
        strokePaint.setStrokeWidth(dp(focusedApp ? 2 : 1));
        strokePaint.setColor(focusedApp ? CARD_FOCUSED : CARD_STROKE);
        canvas.drawRoundRect(app.bounds, dp(8), dp(8), strokePaint);

        float pad = dp(8);
        float iconSize = Math.min(dp(40), Math.max(dp(18),
                Math.min(app.bounds.width(), app.bounds.height()) * 0.18f));
        if (app.icon != null) {
            app.icon.setBounds(Math.round(app.bounds.left + pad),
                    Math.round(app.bounds.top + pad),
                    Math.round(app.bounds.left + pad + iconSize),
                    Math.round(app.bounds.top + pad + iconSize));
            app.icon.draw(canvas);
        }
        textPaint.setTypeface(boldTypeface);
        textPaint.setTextSize(sp(12));
        textPaint.setColor(TITLE_COLOR);
        float labelLeft = app.bounds.left + pad + iconSize + dp(8);
        canvas.save();
        canvas.clipRect(labelLeft, app.bounds.top, app.bounds.right - pad,
                app.bounds.top + pad + iconSize);
        canvas.drawText(app.label == null ? "" : app.label, labelLeft,
                app.bounds.top + pad + iconSize / 2f + dp(4), textPaint);
        canvas.restore();

        // Corner grip hint on the bottom-right edge.
        strokePaint.setStrokeWidth(dp(2));
        strokePaint.setColor(0x77ffffff);
        float arm = dp(10);
        canvas.drawLine(app.bounds.right - dp(10) - arm, app.bounds.bottom - dp(10),
                app.bounds.right - dp(10), app.bounds.bottom - dp(10), strokePaint);
        canvas.drawLine(app.bounds.right - dp(10), app.bounds.bottom - dp(10) - arm,
                app.bounds.right - dp(10), app.bounds.bottom - dp(10), strokePaint);
    }

    // ---------------------------------------------------------------- touches

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (mode == Mode.EDITOR) {
            return handleEditorTouch(event);
        }
        if (mode == Mode.SLOT_EDITOR) {
            return handleSlotEditorTouch(event);
        }
        return handleHomeTouch(event);
    }

    private boolean handleHomeTouch(MotionEvent event) {
        float x = event.getX();
        float y = event.getY();
        float headerCenterY = topInset() + dp(14) + dp(18);
        float top = topInset() + dp(14) + dp(44) + dp(30);
        float listBottom = getHeight() - dp(16);
        computeHomeTabRects(topInset() + dp(14));
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                scroller.forceFinished(true);
                scrollFling = false;
                scrollStartOffset = scrollOffset;
                lastTouchY = y;
                lastTouchUptime = event.getEventTime();
                lastVelocity = 0f;
                pressedHomeTab = effTabRect.contains(x, y) ? 1
                        : slotTabRect.contains(x, y) ? 2 : 0;
                pressedAdd = pressedHomeTab == 0
                        && isNearCircle(x, y, addCenterX(), headerCenterY);
                pressedClose = pressedHomeTab == 0
                        && isNearCircle(x, y, closeCenterX(), headerCenterY);
                pressedRow = rowIndexAt(y, top, listBottom);
                dragMoved = false;
                dragDownY = y;
                draggingRow = pressedRow >= 0 && isInDragHandle(x) ? pressedRow : -1;
                scrolling = y >= top && y <= listBottom && draggingRow < 0;
                invalidate();
                return true;
            case MotionEvent.ACTION_MOVE:
                if (draggingRow >= 0) {
                    dragMoved |= Math.abs(y - dragDownY) > touchSlop;
                    if (dragMoved) {
                        int target = targetRowIndexForY(y, top, listBottom);
                        if (target >= 0 && target != draggingRow) {
                            HomeRow row = rows.remove(draggingRow);
                            rows.add(target, row);
                            draggingRow = target;
                        }
                    }
                    invalidate();
                    return true;
                }
                if (scrolling) {
                    float dy = y - lastTouchY;
                    scrollOffset = Math.max(0f, Math.min(maxScroll, scrollOffset - dy));
                    long now = event.getEventTime();
                    long delta = Math.max(1L, now - lastTouchUptime);
                    lastVelocity = delta <= 0 ? 0f : (y - lastTouchY) * 1000f / delta;
                    lastTouchY = y;
                    lastTouchUptime = now;
                    invalidate();
                    return true;
                }
                return true;
            case MotionEvent.ACTION_UP:
                if (pressedHomeTab != 0) {
                    int tab = pressedHomeTab;
                    pressedHomeTab = 0;
                    boolean hit = tab == 1 ? effTabRect.contains(x, y)
                            : slotTabRect.contains(x, y);
                    boolean wantsSlot = tab == 2;
                    boolean currentlySlot = mode == Mode.SLOT_HOME;
                    if (hit && listener != null && wantsSlot != currentlySlot) {
                        listener.onHomeTabSelected(wantsSlot);
                    }
                    invalidate();
                    return true;
                }
                if (draggingRow >= 0) {
                    draggingRow = -1;
                    pressedRow = -1;
                    if (dragMoved && listener != null) {
                        List<String> order = new ArrayList<>(rows.size());
                        for (HomeRow row : rows) {
                            order.add(row.id);
                        }
                        listener.onRowsReordered(order);
                    }
                    invalidate();
                    return true;
                }
                if (pressedAdd && isNearCircle(x, y, addCenterX(), headerCenterY)) {
                    pressedAdd = false;
                    if (listener != null) {
                        listener.onNewLayout();
                    }
                    invalidate();
                    return true;
                }
                if (pressedClose && isNearCircle(x, y, closeCenterX(), headerCenterY)) {
                    pressedClose = false;
                    if (listener != null) {
                        listener.onCloseHome();
                    }
                    invalidate();
                    return true;
                }
                int row = rowIndexAt(y, top, listBottom);
                if (row >= 0 && row < rows.size() && row == pressedRow
                        && Math.abs(y - dragDownY) <= touchSlop) {
                    HomeRow item = rows.get(row);
                    float rowCenter = rowCenterY(row, top);
                    if (isNearCircle(x, y, editCenterX(), rowCenter)) {
                        listener.onEditLayout(item.id);
                    } else if (isNearCircle(x, y, openCenterX(), rowCenter)
                            || isNearCircle(x, y, thumbnailCenterX(), rowCenter)) {
                        listener.onOpenLayout(item.id);
                    } else if (isNearCircle(x, y, deleteCenterX(), rowCenter)) {
                        listener.onDeleteLayout(item.id);
                    }
                }
                pressedRow = -1;
                if (scrolling && Math.abs(lastVelocity) > dp(120)) {
                    scrollFling = true;
                    scroller.fling(0, Math.round(scrollOffset), 0,
                            Math.round(-lastVelocity), 0, 0, 0,
                            Math.max(0, maxScroll));
                    postOnAnimation(flingRunnable);
                }
                scrolling = false;
                invalidate();
                return true;
            case MotionEvent.ACTION_CANCEL:
                pressedRow = -1;
                pressedAdd = false;
                pressedClose = false;
                pressedHomeTab = 0;
                draggingRow = -1;
                scrolling = false;
                invalidate();
                return true;
            default:
                return true;
        }
    }

    // ------------------------------------------------------ slot editor touch

    private void resetSlotTouch() {
        pressedSlotAdd = false;
        pressedSlotAddFloating = false;
        pressedSlotKey = "";
        pressedSlotXKey = "";
        draggingSlotKey = "";
        dragTargetSlotKey = "";
        slotTouchMoved = false;
    }

    private boolean isOnSlotXBadge(RectF rect, float x, float y) {
        if (rect == null) {
            return false;
        }
        float dx = x - (rect.right - dp(8));
        float dy = y - (rect.top + dp(8));
        float radius = dp(15);
        return dx * dx + dy * dy <= radius * radius;
    }

    private String slotTileKeyAt(float x, float y) {
        for (Map.Entry<String, RectF> entry : slotTileRects.entrySet()) {
            if (entry.getValue() != null && entry.getValue().contains(x, y)) {
                return entry.getKey();
            }
        }
        return "";
    }

    private SlotTile slotTileFor(String key) {
        if ("main".equals(key)) {
            return slotMainTile;
        }
        if (key != null && key.startsWith("side:")) {
            try {
                int index = Integer.parseInt(key.substring(5));
                if (index >= 0 && index < slotSideTiles.size()) {
                    return slotSideTiles.get(index);
                }
            } catch (NumberFormatException ignored) {
            }
        }
        return null;
    }

    private boolean handleSlotEditorTouch(MotionEvent event) {
        float x = event.getX();
        float y = event.getY();
        float top = slotEditorTop();
        float row1 = top + dp(24);
        float row2 = top + dp(63);
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                resetSlotTouch();
                computeSlotGeometry();
                pressedClose = isNearCircle(x, y, closeCenterX(), row1);
                pressedSave = isNearCircle(x, y, saveCenterX(), row1);
                pressedNote = isNearCircle(x, y, noteCenterX(), row1);
                pressedSlotAddFloating = isNearCircle(x, y,
                        slotEditorAddFloatingCenterX(), row2);
                pressedAddApp = isNearCircle(x, y, slotEditorAddAppCenterX(), row2);
                if (!(pressedClose || pressedSave || pressedNote
                        || pressedSlotAddFloating || pressedAddApp)) {
                    if (slotAddSlotRect.contains(x, y)) {
                        pressedSlotAdd = true;
                    } else {
                        String key = slotTileKeyAt(x, y);
                        if (!key.isEmpty()) {
                            pressedSlotKey = key;
                            slotDownX = x;
                            slotDownY = y;
                            slotTouchMoved = false;
                            RectF rect = slotTileRects.get(key);
                            SlotTile tile = slotTileFor(key);
                            if (tile != null && !tile.empty && rect != null
                                    && isOnSlotXBadge(rect, x, y)) {
                                pressedSlotXKey = key;
                            }
                        }
                    }
                }
                invalidate();
                return true;
            case MotionEvent.ACTION_MOVE:
                if (!pressedSlotKey.isEmpty()) {
                    float dx = x - slotDownX;
                    float dy = y - slotDownY;
                    if (!slotTouchMoved
                            && dx * dx + dy * dy > touchSlop * touchSlop) {
                        slotTouchMoved = true;
                    }
                    if (slotTouchMoved && pressedSlotXKey.isEmpty()) {
                        SlotTile tile = slotTileFor(pressedSlotKey);
                        if (tile != null && !tile.empty) {
                            draggingSlotKey = pressedSlotKey;
                            String target = slotTileKeyAt(x, y);
                            dragTargetSlotKey = target.isEmpty()
                                    || target.equals(draggingSlotKey) ? "" : target;
                            invalidate();
                        }
                    }
                }
                return true;
            case MotionEvent.ACTION_UP:
                if (pressedClose && isNearCircle(x, y, closeCenterX(), row1)) {
                    resetSlotTouch();
                    if (listener != null) {
                        listener.onCloseEditor();
                    }
                    invalidate();
                    return true;
                }
                if (pressedSave && isNearCircle(x, y, saveCenterX(), row1)) {
                    resetSlotTouch();
                    if (listener != null) {
                        listener.onSaveEditor();
                    }
                    invalidate();
                    return true;
                }
                if (pressedNote && isNearCircle(x, y, noteCenterX(), row1)) {
                    resetSlotTouch();
                    if (listener != null) {
                        listener.onEditNote();
                    }
                    invalidate();
                    return true;
                }
                if (pressedSlotAddFloating && isNearCircle(x, y,
                        slotEditorAddFloatingCenterX(), row2)) {
                    resetSlotTouch();
                    if (listener != null) {
                        listener.onSlotAddFloatingWindow();
                    }
                    invalidate();
                    return true;
                }
                if (pressedAddApp && isNearCircle(x, y,
                        slotEditorAddAppCenterX(), row2)) {
                    resetSlotTouch();
                    if (listener != null) {
                        listener.onAddEditorApp();
                    }
                    invalidate();
                    return true;
                }
                if (pressedSlotAdd) {
                    boolean tapped = slotAddSlotRect.contains(x, y);
                    pressedSlotAdd = false;
                    if (tapped && listener != null) {
                        listener.onSlotAddSlot();
                    }
                    invalidate();
                    return true;
                }
                if (!pressedSlotKey.isEmpty()) {
                    String key = pressedSlotKey;
                    String dragging = draggingSlotKey;
                    boolean moved = slotTouchMoved;
                    boolean onX = !pressedSlotXKey.isEmpty();
                    String target = slotTileKeyAt(x, y);
                    resetSlotTouch();
                    if (!dragging.isEmpty()) {
                        if (!target.isEmpty() && !target.equals(dragging)
                                && listener != null) {
                            listener.onSlotSwapped(dragging, target);
                        }
                    } else if (!moved && listener != null) {
                        if (onX) {
                            listener.onSlotTileCleared(key);
                        } else {
                            listener.onSlotTileTapped(key);
                        }
                    }
                    invalidate();
                    return true;
                }
                resetSlotTouch();
                invalidate();
                return true;
            case MotionEvent.ACTION_CANCEL:
                resetSlotTouch();
                pressedClose = false;
                pressedSave = false;
                pressedNote = false;
                pressedAddApp = false;
                invalidate();
                return true;
            default:
                return true;
        }
    }

    private boolean handleEditorTouch(MotionEvent event) {
        if (chooserOpen) {
            return handleChooserTouch(event);
        }
        float x = event.getX();
        float y = event.getY();
        float barCenterY = topInset() + dp(10) + dp(23);
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (isInSidebar(x, y)) {
                    scroller.forceFinished(true);
                    scrollFling = false;
                    resetSidebarTouch();
                    sidebarDownX = x;
                    sidebarDownY = y;
                    sidebarLastY = y;
                    sidebarDownTime = event.getEventTime();
                    pressedDropdown = isInDropdown(x, y);
                    pressedAddSlot = !pressedDropdown && isInSidebarAdd(x, y);
                    if (!pressedDropdown && !pressedAddSlot) {
                        int index = sidebarIndexAt(y);
                        if (index >= 0) {
                            pressedSidebarIndex = index;
                            SidebarItem item = sidebarItems.get(index);
                            if (!item.empty) {
                                if (isOnSidebarXBadge(index, x, y)) {
                                    pressedSidebarXBadge = index;
                                } else if (isOnSidebarPinBadge(index, x, y)) {
                                    pressedSidebarPinIndex = index;
                                } else {
                                    scheduleSidebarLongPress(index);
                                }
                            }
                        }
                    }
                    invalidate();
                    return true;
                }
                resetSidebarTouch();
                pressedClose = isNearCircle(x, y, closeCenterX(), barCenterY);
                pressedSave = isNearCircle(x, y, saveCenterX(), barCenterY);
                pressedNote = isNearCircle(x, y, noteCenterX(), barCenterY);
                pressedAddApp = isNearCircle(x, y, addAppCenterX(), barCenterY);
                invalidate();
                return true;
            case MotionEvent.ACTION_MOVE:
                if (pressedDropdown || pressedAddSlot) {
                    if (Math.abs(x - sidebarDownX) > touchSlop
                            || Math.abs(y - sidebarDownY) > touchSlop) {
                        sidebarMoved = true;
                    }
                    return true;
                }
                if (draggingSidebarIndex >= 0) {
                    sidebarDragY = y;
                    int target = sidebarIndexAt(y);
                    if (target == draggingSidebarIndex || target < 0
                            || target >= sidebarItems.size()
                            || sidebarItems.get(target).empty) {
                        dragTargetIndex = -1;
                    } else {
                        dragTargetIndex = target;
                    }
                    invalidate();
                    return true;
                }
                if (pressedSidebarIndex >= 0) {
                    if (pressedSidebarXBadge >= 0 || pressedSidebarPinIndex >= 0) {
                        if (Math.abs(x - sidebarDownX) > touchSlop
                                || Math.abs(y - sidebarDownY) > touchSlop) {
                            sidebarMoved = true;
                        }
                        return true;
                    }
                    float dy = y - sidebarLastY;
                    if (!sidebarScrolling && Math.abs(y - sidebarDownY) > touchSlop) {
                        sidebarMoved = true;
                        cancelSidebarLongPress();
                        sidebarScrolling = true;
                    }
                    if (sidebarScrolling) {
                        sidebarScroll = Math.max(0f,
                                Math.min(sidebarMaxScroll, sidebarScroll - dy));
                        sidebarLastY = y;
                        invalidate();
                    } else if (Math.abs(x - sidebarDownX) > touchSlop) {
                        sidebarMoved = true;
                        cancelSidebarLongPress();
                    }
                    return true;
                }
                if (isInSidebar(x, y) || pressedDropdown) {
                    return true;
                }
                return true;
            case MotionEvent.ACTION_UP:
                if (pressedAddSlot) {
                    boolean tapped = !sidebarMoved && isInSidebarAdd(x, y);
                    pressedAddSlot = false;
                    if (tapped && listener != null) {
                        listener.onAddEditorSlot();
                    }
                    invalidate();
                    return true;
                }
                if (pressedDropdown) {
                    boolean tapped = !sidebarMoved && isInDropdown(x, y);
                    pressedDropdown = false;
                    if (tapped) {
                        openChooser();
                    }
                    invalidate();
                    return true;
                }
                if (draggingSidebarIndex >= 0) {
                    int dragged = draggingSidebarIndex;
                    int target = dragTargetIndex;
                    cancelSidebarLongPress();
                    draggingSidebarIndex = -1;
                    dragTargetIndex = -1;
                    pressedSidebarIndex = -1;
                    if (target >= 0 && target != dragged
                            && dragged < sidebarItems.size()
                            && target < sidebarItems.size()
                            && !sidebarItems.get(dragged).empty
                            && !sidebarItems.get(target).empty
                            && listener != null) {
                        listener.onEditorAppsSwapped(
                                sidebarItems.get(dragged).instanceKey,
                                sidebarItems.get(target).instanceKey);
                    }
                    invalidate();
                    return true;
                }
                if (pressedSidebarIndex >= 0) {
                    int index = pressedSidebarIndex;
                    int badge = pressedSidebarXBadge;
                    int pinBadge = pressedSidebarPinIndex;
                    boolean tapped = !sidebarMoved && !sidebarScrolling
                            && Math.abs(x - sidebarDownX) <= touchSlop
                            && Math.abs(y - sidebarDownY) <= touchSlop;
                    pressedSidebarIndex = -1;
                    pressedSidebarXBadge = -1;
                    pressedSidebarPinIndex = -1;
                    sidebarScrolling = false;
                    cancelSidebarLongPress();
                    if (tapped && index < sidebarItems.size()) {
                        SidebarItem item = sidebarItems.get(index);
                        if (item.empty) {
                            if (listener != null) {
                                listener.onEditorEmptySlotTapped(item.instanceKey);
                            }
                        } else if (badge == index && isOnSidebarXBadge(index, x, y)) {
                            if (listener != null) {
                                listener.onEditorAppKilled(item.instanceKey);
                            }
                        } else if (pinBadge == index
                                && isOnSidebarPinBadge(index, x, y)) {
                            if (listener != null) {
                                listener.onEditorAppPinToggled(item.instanceKey);
                            }
                        } else if (listener != null) {
                            listener.onEditorAppTapped(item.instanceKey);
                        }
                    }
                    invalidate();
                    return true;
                }
                if (pressedClose && isNearCircle(x, y, closeCenterX(), barCenterY)) {
                    pressedClose = false;
                    listener.onCloseEditor();
                    invalidate();
                    return true;
                }
                if (pressedSave && isNearCircle(x, y, saveCenterX(), barCenterY)) {
                    pressedSave = false;
                    listener.onSaveEditor();
                    invalidate();
                    return true;
                }
                if (pressedNote && isNearCircle(x, y, noteCenterX(), barCenterY)) {
                    pressedNote = false;
                    listener.onEditNote();
                    invalidate();
                    return true;
                }
                if (pressedAddApp && isNearCircle(x, y, addAppCenterX(), barCenterY)) {
                    pressedAddApp = false;
                    listener.onAddEditorApp();
                    invalidate();
                    return true;
                }
                if (canvasRect.contains(x, y)) {
                    EditorApp hit = editorAppAt(x, y);
                    if (hit != null && listener != null) {
                        listener.onEditorAppTapped(hit.instanceKey);
                    }
                }
                pressedClose = false;
                pressedSave = false;
                pressedNote = false;
                pressedAddApp = false;
                invalidate();
                return true;
            case MotionEvent.ACTION_CANCEL:
                resetSidebarTouch();
                pressedClose = false;
                pressedSave = false;
                pressedNote = false;
                pressedAddApp = false;
                invalidate();
                return true;
            default:
                return true;
        }
    }

    private boolean handleChooserTouch(MotionEvent event) {
        float x = event.getX();
        float y = event.getY();
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                pressedChooserClose = isNearCircle(x, y,
                        chooserCloseCx(), chooserCloseCy());
                invalidate();
                return true;
            case MotionEvent.ACTION_UP:
                if (pressedChooserClose && isNearCircle(x, y,
                        chooserCloseCx(), chooserCloseCy())) {
                    pressedChooserClose = false;
                    closeChooser();
                    return true;
                }
                pressedChooserClose = false;
                if (x < chooserPanelLeft() || x > chooserPanelRight()
                        || y < chooserPanelTop() || y > chooserPanelBottom()) {
                    closeChooser();
                    return true;
                }
                for (int index = 0; index < chooserTabRects.size()
                        && index < CHOOSER_TABS.length; index++) {
                    if (chooserTabRects.get(index).contains(x, y)) {
                        int tab = CHOOSER_TABS[index];
                        if (chooserTab != tab) {
                            chooserTab = tab;
                            chooserTiles.clear();
                            invalidate();
                        }
                        return true;
                    }
                }
                for (ChooserTile tile : chooserTiles) {
                    if (tile.bounds.contains(x, y)) {
                        String patternId = tile.patternId;
                        closeChooser();
                        if (listener != null) {
                            listener.onPatternSelected(patternId);
                        }
                        return true;
                    }
                }
                invalidate();
                return true;
            case MotionEvent.ACTION_CANCEL:
                pressedChooserClose = false;
                invalidate();
                return true;
            default:
                return true;
        }
    }

    private void scheduleSidebarLongPress(final int index) {
        cancelSidebarLongPress();
        sidebarLongPressRunnable = new Runnable() {
            @Override
            public void run() {
                sidebarLongPressRunnable = null;
                if (pressedSidebarIndex != index || sidebarMoved || sidebarScrolling
                        || chooserOpen || index < 0 || index >= sidebarItems.size()) {
                    return;
                }
                SidebarItem item = sidebarItems.get(index);
                if (item.empty) {
                    return;
                }
                draggingSidebarIndex = index;
                dragTargetIndex = -1;
                sidebarDragY = sidebarDownY;
                performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                invalidate();
            }
        };
        postDelayed(sidebarLongPressRunnable, ViewConfiguration.getLongPressTimeout());
    }

    private void cancelSidebarLongPress() {
        if (sidebarLongPressRunnable != null) {
            removeCallbacks(sidebarLongPressRunnable);
            sidebarLongPressRunnable = null;
        }
    }

    private void resetSidebarTouch() {
        cancelSidebarLongPress();
        sidebarScrolling = false;
        sidebarMoved = false;
        pressedDropdown = false;
        pressedAddSlot = false;
        pressedSidebarIndex = -1;
        pressedSidebarXBadge = -1;
        pressedSidebarPinIndex = -1;
        draggingSidebarIndex = -1;
        dragTargetIndex = -1;
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        cancelSidebarLongPress();
        scrollFling = false;
        scroller.forceFinished(true);
    }

    private EditorApp editorAppAt(float x, float y) {
        for (int index = editorApps.size() - 1; index >= 0; index--) {
            EditorApp app = editorApps.get(index);
            if (app.bounds != null && app.bounds.contains(x, y)) {
                return app;
            }
        }
        return null;
    }

    private int targetRowIndexForY(float y, float top, float bottom) {
        int index = rowIndexAt(y, top, bottom);
        if (index >= 0) {
            return index;
        }
        return y < top ? 0 : Math.max(0, rows.size() - 1);
    }

    private int rowIndexAt(float y, float top, float bottom) {
        if (y < top || y > bottom) {
            return -1;
        }
        float rowHeight = rowHeight();
        int index = (int) ((y - top + scrollOffset) / rowHeight);
        return index >= 0 && index < rows.size() ? index : -1;
    }

    private boolean isInDragHandle(float x) {
        return x >= dp(12) && x <= dp(58);
    }

    private float rowCenterY(int index, float listTop) {
        return listTop + index * rowHeight() - scrollOffset + rowHeight() / 2f;
    }

    private float rowHeight() {
        return dp(96);
    }

    private float thumbnailWidth() {
        return dp(72);
    }

    private float thumbnailHeight() {
        return dp(52);
    }

    private float closeCenterX() {
        return dp(41);
    }

    private float addCenterX() {
        return getWidth() - dp(34);
    }

    private float thumbnailCenterX() {
        return getWidth() - dp(252);
    }

    private float editCenterX() {
        return getWidth() - dp(176);
    }

    private float openCenterX() {
        return getWidth() - dp(114);
    }

    private float deleteCenterX() {
        return getWidth() - dp(52);
    }

    private float saveCenterX() {
        return getWidth() - dp(54);
    }

    private float noteCenterX() {
        return getWidth() - dp(146);
    }

    private float addAppCenterX() {
        return getWidth() - dp(238);
    }

    private boolean isNearCircle(float x, float y, float cx, float cy) {
        float radius = dp(30);
        float dx = x - cx;
        float dy = y - cy;
        return dx * dx + dy * dy <= radius * radius;
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }

    private float sp(float value) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, value,
                getResources().getDisplayMetrics());
    }
}
