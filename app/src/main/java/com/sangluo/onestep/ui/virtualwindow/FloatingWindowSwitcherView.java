package com.sangluo.onestep.ui.virtualwindow;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Full-screen Alt-Tab style page: one card per running floating window with a live
 * preview, its icon/label and a close button. The host keeps the page up while the
 * shortcut's first key is held; Tab advances the selection, and releasing the key or
 * tapping a card commits it.
 */
public final class FloatingWindowSwitcherView extends View {

    public interface Callbacks {
        /** A card was tapped: switch to that window and close the page. */
        void onSelect(int index);

        /** The card's close button was tapped: close that floating window. */
        void onCloseWindow(int index);
    }

    /** One running floating window. */
    public static final class Item {
        public final Drawable icon;
        public final String label;
        public final boolean minimized;
        /** Filled in asynchronously; may stay null when the window cannot be captured. */
        public Bitmap preview;

        public Item(Drawable icon, String label, boolean minimized) {
            this.icon = icon;
            this.label = label;
            this.minimized = minimized;
        }
    }

    private static final int SCRIM_COLOR = 0xb3000000;
    private static final int CARD_COLOR = 0xf21b1f24;
    private static final int CARD_STROKE = 0x33ffffff;
    private static final int SELECTED_STROKE = 0xff34c759;
    private static final int TEXT_PRIMARY = 0xffffffff;
    private static final int TEXT_SECONDARY = 0xffb9c2cc;
    private static final int CLOSE_BG = 0xcc000000;

    private final Paint scrimPaint = new Paint();
    private final Paint cardPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint selectedPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint titlePaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint labelPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint hintPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Paint closePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint closeGlyphPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint previewPaint =
            new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Path clipPath = new Path();
    private final RectF previewRect = new RectF();
    private final RectF previewDst = new RectF();
    private final RectF iconRect = new RectF();

    private List<Item> items = Collections.emptyList();
    private int selected;
    private Callbacks callbacks;

    private final List<RectF> cardRects = new ArrayList<>();
    private final List<RectF> closeRects = new ArrayList<>();

    public FloatingWindowSwitcherView(Context context) {
        super(context);
        setWillNotDraw(false);
        setClickable(true);
        setFocusable(false);

        scrimPaint.setColor(SCRIM_COLOR);

        titlePaint.setColor(TEXT_PRIMARY);
        titlePaint.setTextSize(dp(17));
        titlePaint.setTypeface(Typeface.DEFAULT_BOLD);
        titlePaint.setTextAlign(Paint.Align.CENTER);

        labelPaint.setColor(TEXT_PRIMARY);
        labelPaint.setTextSize(dp(14));
        hintPaint.setColor(TEXT_SECONDARY);
        hintPaint.setTextSize(dp(12));
        hintPaint.setTextAlign(Paint.Align.CENTER);

        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setStrokeWidth(dp(1));
        strokePaint.setColor(CARD_STROKE);

        selectedPaint.setStyle(Paint.Style.STROKE);
        selectedPaint.setStrokeWidth(dp(3));
        selectedPaint.setColor(SELECTED_STROKE);

        closeGlyphPaint.setColor(Color.WHITE);
        closeGlyphPaint.setStyle(Paint.Style.STROKE);
        closeGlyphPaint.setStrokeWidth(dp(2));
        closeGlyphPaint.setStrokeCap(Paint.Cap.ROUND);
    }

    public void setCallbacks(Callbacks callbacks) {
        this.callbacks = callbacks;
    }

    public void setItems(List<Item> newItems, int selectedIndex) {
        if (newItems != items) {
            for (Item old : items) {
                if (old.preview != null && !old.preview.isRecycled()) {
                    old.preview.recycle();
                }
                old.preview = null;
            }
        }
        items = newItems == null ? Collections.<Item>emptyList() : newItems;
        selected = sanitizeSelection(selectedIndex);
        invalidate();
    }

    public int itemCount() {
        return items.size();
    }

    public void setSelected(int index) {
        int sanitized = sanitizeSelection(index);
        if (selected == sanitized) {
            return;
        }
        selected = sanitized;
        invalidate();
    }

    public void setPreview(int index, Bitmap preview) {
        if (index < 0 || index >= items.size()) {
            if (preview != null && !preview.isRecycled()) {
                preview.recycle();
            }
            return;
        }
        Item item = items.get(index);
        if (item.preview != null && item.preview != preview && !item.preview.isRecycled()) {
            item.preview.recycle();
        }
        item.preview = preview;
        invalidate();
    }

    /** Frees the preview bitmaps once the page is dismissed. */
    public void releaseBitmaps() {
        for (Item item : items) {
            if (item.preview != null && !item.preview.isRecycled()) {
                item.preview.recycle();
            }
            item.preview = null;
        }
    }

    private int sanitizeSelection(int index) {
        if (items.isEmpty()) {
            return 0;
        }
        return Math.max(0, Math.min(index, items.size() - 1));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        canvas.drawRect(0, 0, getWidth(), getHeight(), scrimPaint);
        if (items.isEmpty()) {
            canvas.drawText("没有运行中的小窗", getWidth() / 2f, getHeight() / 2f, titlePaint);
            return;
        }
        layoutCards();
        canvas.drawText("小窗应用", getWidth() / 2f,
                cardRects.get(0).top - dp(26), titlePaint);

        for (int i = 0; i < items.size(); i++) {
            drawCard(canvas, i, cardRects.get(i));
        }

        float hintY = cardRects.get(0).bottom + dp(30);
        canvas.drawText("点按切换 · × 关闭小窗 · 松开按键打开选中的应用",
                getWidth() / 2f, hintY, hintPaint);
    }

    private void layoutCards() {
        cardRects.clear();
        closeRects.clear();
        int count = items.size();
        float gap = dp(22);
        float margin = dp(44);
        float available = Math.max(dp(120), getWidth() - margin * 2);
        float cardWidth = Math.min(dp(300),
                (available - gap * (count - 1)) / Math.max(1, count));
        float previewHeight = cardWidth * 0.62f;
        float cardHeight = previewHeight + dp(54);
        float totalWidth = cardWidth * count + gap * (count - 1);
        float left = (getWidth() - totalWidth) / 2f;
        float top = (getHeight() - cardHeight) / 2f + dp(8);
        for (int i = 0; i < count; i++) {
            RectF card = new RectF(left + i * (cardWidth + gap), top,
                    left + i * (cardWidth + gap) + cardWidth, top + cardHeight);
            cardRects.add(card);
            float closeRadius = dp(14);
            closeRects.add(new RectF(card.right - dp(10) - closeRadius * 2,
                    card.top + dp(10),
                    card.right - dp(10), card.top + dp(10) + closeRadius * 2));
        }
    }

    private void drawCard(Canvas canvas, int index, RectF card) {
        Item item = items.get(index);
        float radius = dp(14);
        cardPaint.setColor(CARD_COLOR);
        canvas.drawRoundRect(card, radius, radius, cardPaint);

        previewRect.set(card.left + dp(8), card.top + dp(8),
                card.right - dp(8), card.top + dp(8) + (card.height() - dp(62)));
        clipPath.reset();
        clipPath.addRoundRect(previewRect, dp(9), dp(9), Path.Direction.CW);
        int saved = canvas.save();
        canvas.clipPath(clipPath);
        if (item.preview != null && !item.preview.isRecycled()) {
            drawPreview(canvas, item.preview, previewRect);
        } else if (item.icon != null) {
            float size = Math.min(previewRect.width(), previewRect.height()) * 0.42f;
            iconRect.set(previewRect.centerX() - size / 2f,
                    previewRect.centerY() - size / 2f,
                    previewRect.centerX() + size / 2f,
                    previewRect.centerY() + size / 2f);
            item.icon.setBounds((int) iconRect.left, (int) iconRect.top,
                    (int) iconRect.right, (int) iconRect.bottom);
            item.icon.setAlpha(item.minimized ? 150 : 255);
            item.icon.draw(canvas);
        }
        canvas.restoreToCount(saved);

        float captionCenterY = card.bottom - dp(27);
        if (item.icon != null) {
            float iconSize = dp(22);
            iconRect.set(card.left + dp(14), captionCenterY - iconSize / 2f,
                    card.left + dp(14) + iconSize, captionCenterY + iconSize / 2f);
            item.icon.setBounds((int) iconRect.left, (int) iconRect.top,
                    (int) iconRect.right, (int) iconRect.bottom);
            item.icon.setAlpha(255);
            item.icon.draw(canvas);
        }
        float textLeft = card.left + dp(14) + (item.icon == null ? 0 : dp(30));
        float textRight = card.right - dp(14);
        String label = item.label;
        if (item.minimized) {
            label = label + "（最小化）";
        }
        CharSequence ellipsized = TextUtils.ellipsize(label, labelPaint,
                Math.max(dp(20), textRight - textLeft), TextUtils.TruncateAt.END);
        Paint.FontMetrics metrics = labelPaint.getFontMetrics();
        canvas.drawText(ellipsized.toString(), textLeft,
                captionCenterY - (metrics.ascent + metrics.descent) / 2f, labelPaint);

        RectF close = closeRects.get(index);
        float closeRadius = close.width() / 2f;
        closePaint.setColor(CLOSE_BG);
        canvas.drawCircle(close.centerX(), close.centerY(), closeRadius, closePaint);
        float slash = closeRadius * 0.42f;
        canvas.drawLine(close.centerX() - slash, close.centerY() - slash,
                close.centerX() + slash, close.centerY() + slash, closeGlyphPaint);
        canvas.drawLine(close.centerX() - slash, close.centerY() + slash,
                close.centerX() + slash, close.centerY() - slash, closeGlyphPaint);

        if (index == selected) {
            canvas.drawRoundRect(card, radius, radius, selectedPaint);
        } else {
            canvas.drawRoundRect(card, radius, radius, strokePaint);
        }
    }

    private void drawPreview(Canvas canvas, Bitmap bitmap, RectF target) {
        float scale = Math.max(target.width() / bitmap.getWidth(),
                target.height() / bitmap.getHeight());
        float drawWidth = bitmap.getWidth() * scale;
        float drawHeight = bitmap.getHeight() * scale;
        previewDst.set(target.centerX() - drawWidth / 2f,
                target.centerY() - drawHeight / 2f,
                target.centerX() + drawWidth / 2f,
                target.centerY() + drawHeight / 2f);
        canvas.drawBitmap(bitmap, null, previewDst, previewPaint);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                return true;
            case MotionEvent.ACTION_UP:
                if (cardRects.size() != items.size()) {
                    layoutCards();
                }
                float x = event.getX();
                float y = event.getY();
                for (int i = 0; i < cardRects.size(); i++) {
                    RectF card = cardRects.get(i);
                    if (!card.contains(x, y)) {
                        continue;
                    }
                    if (closeRects.get(i).contains(x, y)) {
                        if (callbacks != null) {
                            callbacks.onCloseWindow(i);
                        }
                    } else if (callbacks != null) {
                        callbacks.onSelect(i);
                    }
                    return true;
                }
                return true;
            default:
                return super.onTouchEvent(event);
        }
    }

    private float dp(float value) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value,
                getResources().getDisplayMetrics());
    }
}
