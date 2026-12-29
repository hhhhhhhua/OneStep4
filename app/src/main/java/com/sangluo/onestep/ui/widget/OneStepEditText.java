package com.sangluo.onestep.ui.widget;

import android.content.Context;
import android.graphics.Rect;
import android.view.MotionEvent;
import android.util.AttributeSet;
import android.widget.EditText;

import com.sangluo.onestep.utils.DeviceUtil;

/**
 * EditText hosted directly by OneStep's own UI (activity, dialog or overlay).
 *
 * <p>External keyboards are associated with the display whose hosted virtual display
 * was touched last. When focus moves to a OneStep-owned text field, point the
 * keyboard back at the display this field lives on so typing reaches the host UI.</p>
 */
public class OneStepEditText extends EditText {
    public OneStepEditText(Context context) {
        super(context);
    }

    public OneStepEditText(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    public OneStepEditText(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
    }

    @Override
    protected void onFocusChanged(boolean focused, int direction,
                                  Rect previouslyFocusedRect) {
        super.onFocusChanged(focused, direction, previouslyFocusedRect);
        if (focused) {
            DeviceUtil.bindKeyboardToHostDisplay(this);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (event != null && event.getActionMasked() == MotionEvent.ACTION_DOWN) {
            // Re-apply on every tap: the field may already be focused while a hosted
            // virtual display stole the keyboard association in between.
            DeviceUtil.bindKeyboardToHostDisplay(this);
        }
        return super.onTouchEvent(event);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (isFocused()) {
            DeviceUtil.bindKeyboardToHostDisplay(this);
        }
    }
}
