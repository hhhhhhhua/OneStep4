package com.sangluo.onestep.ui.color;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.MotionEvent;
import android.view.View;

/** Compact HSV picker: a saturation/value square above a hue bar. */
public final class HsvColorPickerView extends View {
    public interface Listener {
        void onColorChanged(int color);
    }

    private static final int HUE_COLORS[] = {
            0xffff0000, 0xffffff00, 0xff00ff00, 0xff00ffff,
            0xff0000ff, 0xffff00ff, 0xffff0000
    };

    private final Paint squarePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint huePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint indicatorPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint indicatorStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF square = new RectF();
    private final RectF hueBar = new RectF();
    private final float[] hsv = {0f, 1f, 1f};
    private Listener listener;
    private Shader squareShader;
    private float squareShaderHue = Float.NaN;

    public HsvColorPickerView(Context context) {
        super(context);
        setFocusable(true);
        huePaint.setShader(new LinearGradient(
                0f, 0f, 1f, 0f, HUE_COLORS, null, Shader.TileMode.CLAMP));
        indicatorPaint.setStyle(Paint.Style.FILL);
        indicatorPaint.setColor(Color.WHITE);
        indicatorStroke.setStyle(Paint.Style.STROKE);
        indicatorStroke.setStrokeWidth(dp(2f));
        indicatorStroke.setColor(0xcc000000);
    }

    public void setListener(Listener listener) {
        this.listener = listener;
    }

    public void setColor(int color) {
        Color.colorToHSV(color, hsv);
        invalidate();
    }

    public int getColor() {
        return Color.HSVToColor(hsv);
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int width = MeasureSpec.getSize(widthMeasureSpec);
        if (width <= 0) {
            width = dp(240);
        }
        int height = width + dp(54);
        setMeasuredDimension(width, resolveSize(height, heightMeasureSpec));
    }

    @Override
    protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        super.onSizeChanged(width, height, oldWidth, oldHeight);
        float padding = dp(12);
        float hueHeight = dp(18);
        float gap = dp(12);
        float side = Math.max(dp(80), Math.min(width - padding * 2f,
                height - padding * 2f - hueHeight - gap));
        float left = (width - side) / 2f;
        float top = padding;
        square.set(left, top, left + side, top + side);
        float hueTop = square.bottom + gap;
        hueBar.set(left, hueTop, left + side, Math.min(hueTop + hueHeight,
                height - padding));
        huePaint.setShader(new LinearGradient(hueBar.left, 0f, hueBar.right, 0f,
                HUE_COLORS, null, Shader.TileMode.CLAMP));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        ensureSquareShader();
        squarePaint.setShader(squareShader);
        canvas.drawRect(square, squarePaint);
        squarePaint.setShader(null);
        canvas.drawRect(hueBar, huePaint);

        float indicatorX = square.left + hsv[1] * square.width();
        float indicatorY = square.top + (1f - hsv[2]) * square.height();
        canvas.drawCircle(indicatorX, indicatorY, dp(7), indicatorPaint);
        canvas.drawCircle(indicatorX, indicatorY, dp(7), indicatorStroke);

        float hueX = hueBar.left + (hsv[0] / 360f) * hueBar.width();
        canvas.drawRect(hueX - dp(1.5f), hueBar.top - dp(2),
                hueX + dp(1.5f), hueBar.bottom + dp(2), indicatorPaint);
    }

    private void ensureSquareShader() {
        if (squareShader != null && Math.abs(squareShaderHue - hsv[0]) < 0.01f) {
            return;
        }
        int hueColor = Color.HSVToColor(new float[]{hsv[0], 1f, 1f});
        LinearGradient whiteToHue = new LinearGradient(square.left, square.top,
                square.right, square.top, Color.WHITE, hueColor, Shader.TileMode.CLAMP);
        LinearGradient transparentToBlack = new LinearGradient(square.left, square.top,
                square.left, square.bottom, Color.TRANSPARENT, Color.BLACK,
                Shader.TileMode.CLAMP);
        squareShader = new android.graphics.ComposeShader(
                whiteToHue, transparentToBlack, android.graphics.PorterDuff.Mode.MULTIPLY);
        squareShaderHue = hsv[0];
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (event.getActionMasked() != MotionEvent.ACTION_DOWN
                && event.getActionMasked() != MotionEvent.ACTION_MOVE) {
            return true;
        }
        float x = event.getX();
        float y = event.getY();
        boolean changed = false;
        if (square.contains(x, y)) {
            hsv[1] = clamp01((x - square.left) / Math.max(1f, square.width()));
            hsv[2] = 1f - clamp01((y - square.top) / Math.max(1f, square.height()));
            changed = true;
        } else if (y >= hueBar.top - dp(10) && y <= hueBar.bottom + dp(10)) {
            hsv[0] = clamp01((x - hueBar.left) / Math.max(1f, hueBar.width())) * 360f;
            changed = true;
        }
        if (changed) {
            invalidate();
            if (listener != null) {
                listener.onColorChanged(getColor());
            }
        }
        return true;
    }

    private static float clamp01(float value) {
        return Math.max(0f, Math.min(1f, value));
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
