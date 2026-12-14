package com.sangluo.onestep.ui.virtualwindow;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

/**
 * Quarter-circle outline shown just outside a floating window corner while that corner
 * is being dragged. It lives in its own non-touchable overlay window: the hosted app
 * surface punches through the floating window, so this cannot be drawn inside it.
 */
final class VirtualWindowCornerArcView extends View {
    private static final int ARC_COLOR = 0xffffffff;
    private static final int ARC_HALO_COLOR = 0x66000000;

    private final Paint arcPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint haloPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int corner = VirtualWindowGeometryPolicy.HANDLE_BOTTOM_RIGHT;
    private float radiusPx;
    private float strokePx;

    VirtualWindowCornerArcView(Context context) {
        super(context);
        arcPaint.setStyle(Paint.Style.STROKE);
        arcPaint.setColor(ARC_COLOR);
        arcPaint.setStrokeCap(Paint.Cap.ROUND);
        haloPaint.setStyle(Paint.Style.STROKE);
        haloPaint.setColor(ARC_HALO_COLOR);
        haloPaint.setStrokeCap(Paint.Cap.ROUND);
    }

    void update(int corner, float radiusPx, float strokePx) {
        this.corner = corner;
        this.radiusPx = radiusPx;
        this.strokePx = strokePx;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float stroke = strokePx;
        float pad = getPaddingLeft();
        float cx;
        float cy;
        float startAngle;
        switch (corner) {
            case VirtualWindowGeometryPolicy.HANDLE_TOP_LEFT:
                cx = getWidth() - pad - stroke / 2f;
                cy = getHeight() - pad - stroke / 2f;
                startAngle = 180f;
                break;
            case VirtualWindowGeometryPolicy.HANDLE_TOP_RIGHT:
                cx = pad + stroke / 2f;
                cy = getHeight() - pad - stroke / 2f;
                startAngle = 270f;
                break;
            case VirtualWindowGeometryPolicy.HANDLE_BOTTOM_LEFT:
                cx = getWidth() - pad - stroke / 2f;
                cy = pad + stroke / 2f;
                startAngle = 90f;
                break;
            default:
                cx = pad + stroke / 2f;
                cy = pad + stroke / 2f;
                startAngle = 0f;
                break;
        }
        RectF oval = new RectF(cx - radiusPx, cy - radiusPx, cx + radiusPx, cy + radiusPx);
        arcPaint.setStrokeWidth(stroke);
        haloPaint.setStrokeWidth(stroke + dp(2f));
        canvas.drawArc(oval, startAngle, 90f, false, haloPaint);
        canvas.drawArc(oval, startAngle, 90f, false, arcPaint);
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }
}
