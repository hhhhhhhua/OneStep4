package com.sangluo.onestep.ui.widget;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.BatteryManager;
import android.util.TypedValue;
import android.view.View;

import androidx.core.content.ContextCompat;

/**
 * Small battery icon showing the charge percentage inside the body. While discharging the
 * body is white and the number is punched through as a transparent cut-out; while charging
 * the body turns dark green with a white number.
 */
public final class BatteryIndicatorView extends View {
    private static final int DISCHARGING_FILL = 0xffffffff;
    private static final int CHARGING_FILL = 0xff14532d;

    private final Paint bodyPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final PorterDuffXfermode clearMode = new PorterDuffXfermode(PorterDuff.Mode.CLEAR);
    private final RectF bodyRect = new RectF();
    private final RectF nubRect = new RectF();
    private final float bodyHeight;
    private final float nubWidth;
    private final float nubGap;
    private final float cornerRadius;

    private BroadcastReceiver batteryReceiver;
    private int level = 100;
    private boolean charging;

    public BatteryIndicatorView(Context context) {
        super(context);
        float density = context.getResources().getDisplayMetrics().density;
        bodyHeight = 13f * density;
        nubWidth = 2f * density;
        nubGap = 1f * density;
        cornerRadius = 3f * density;

        bodyPaint.setStyle(Paint.Style.FILL);
        textPaint.setColor(Color.WHITE);
        textPaint.setTypeface(Typeface.DEFAULT_BOLD);
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 8.5f,
                context.getResources().getDisplayMetrics()));
        textPaint.setFakeBoldText(true);
        setContentDescription("电量");
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        float density = getResources().getDisplayMetrics().density;
        int width = Math.round(24f * density + nubGap + nubWidth);
        int height = Math.round(bodyHeight);
        setMeasuredDimension(resolveSize(width, widthMeasureSpec),
                resolveSize(height, heightMeasureSpec));
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (batteryReceiver != null) {
            return;
        }
        batteryReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                updateFromBatteryIntent(intent);
            }
        };
        Intent sticky = null;
        try {
            sticky = ContextCompat.registerReceiver(getContext(), batteryReceiver,
                    new IntentFilter(Intent.ACTION_BATTERY_CHANGED),
                    ContextCompat.RECEIVER_EXPORTED);
        } catch (RuntimeException e) {
            batteryReceiver = null;
        }
        if (sticky != null) {
            updateFromBatteryIntent(sticky);
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        if (batteryReceiver != null) {
            try {
                getContext().unregisterReceiver(batteryReceiver);
            } catch (RuntimeException ignored) {
            }
            batteryReceiver = null;
        }
        super.onDetachedFromWindow();
    }

    private void updateFromBatteryIntent(Intent intent) {
        if (intent == null) {
            return;
        }
        int rawLevel = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
        int scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
        if (rawLevel < 0 || scale <= 0) {
            return;
        }
        int percent = Math.max(0, Math.min(100, Math.round(rawLevel * 100f / scale)));
        int status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
        boolean nowCharging = status == BatteryManager.BATTERY_STATUS_CHARGING
                || status == BatteryManager.BATTERY_STATUS_FULL;
        boolean changed = percent != level || nowCharging != charging;
        level = percent;
        charging = nowCharging;
        setContentDescription("电量 " + level + "%" + (charging ? " 充电中" : ""));
        if (changed) {
            invalidate();
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float top = Math.max(0f, (getHeight() - bodyHeight) / 2f);
        float bottom = top + bodyHeight;
        float nubLeft = getWidth() - nubWidth;
        bodyRect.set(0f, top, Math.max(0f, nubLeft - nubGap), bottom);
        float nubHeight = bodyHeight * 0.46f;
        float nubTop = top + (bodyHeight - nubHeight) / 2f;
        nubRect.set(nubLeft, nubTop, getWidth(), nubTop + nubHeight);

        int layer = canvas.saveLayer(0f, 0f, getWidth(), getHeight(), null);
        bodyPaint.setColor(charging ? CHARGING_FILL : DISCHARGING_FILL);
        canvas.drawRoundRect(bodyRect, cornerRadius, cornerRadius, bodyPaint);
        canvas.drawRoundRect(nubRect, cornerRadius * 0.5f, cornerRadius * 0.5f, bodyPaint);

        textPaint.setXfermode(charging ? null : clearMode);
        Paint.FontMetrics metrics = textPaint.getFontMetrics();
        float baseline = top + (bodyHeight - (metrics.bottom - metrics.top)) / 2f
                - metrics.top;
        canvas.drawText(Integer.toString(level), bodyRect.centerX(), baseline, textPaint);
        textPaint.setXfermode(null);
        canvas.restoreToCount(layer);
    }
}
