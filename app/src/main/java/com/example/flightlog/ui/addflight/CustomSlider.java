package com.example.flightlog.ui.addflight;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.Build;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.animation.DecelerateInterpolator;

import com.example.flightlog.util.DiscreteSliderMath;

import java.util.function.IntFunction;

/** Переиспользуемый целочисленный ползунок с дорожкой и светящимся бегунком. */
public final class CustomSlider extends View {
    public interface OnValueChangeListener {
        void onValueChanged(CustomSlider slider, int value, boolean fromUser);
    }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int minimum;
    private int maximum = 100;
    private int step = 1;
    private int value;
    private float animatedValue;
    private float thumbScale = 1f;
    private boolean tracking;
    private String label = "";
    private IntFunction<String> formatter = number -> String.valueOf(number);
    private OnValueChangeListener listener;
    private ValueAnimator progressAnimator;
    private ValueAnimator scaleAnimator;
    private int trackBlue = 0xff0d9cff;
    private int trackMuted = 0xff38536f;
    private int thumbBlue = 0xff078fff;
    private int thumbBorder = 0xfff2fbff;
    private int rangeLabelColor = 0xffe6eef5;

    public CustomSlider(Context context) {
        this(context, null);
    }

    public CustomSlider(Context context, AttributeSet attributes) {
        super(context, attributes);
        setLayerType(View.LAYER_TYPE_SOFTWARE, null);
        setMinimumHeight(dp(44));
        setFocusable(true);
        setClickable(true);
        setContentDescription("Ползунок");
    }

    public void setRange(int minimum, int maximum, int step) {
        if (maximum < minimum) throw new IllegalArgumentException("Максимум должен быть не меньше минимума.");
        if (step < 1) throw new IllegalArgumentException("Шаг должен быть положительным.");
        this.minimum = minimum;
        this.maximum = maximum;
        this.step = step;
        value = DiscreteSliderMath.snap(minimum, maximum, step, value);
        animatedValue = value;
        invalidate();
    }

    public int getValue() {
        return value;
    }

    public int getMinimum() { return minimum; }
    public int getMaximum() { return maximum; }

    public void setValue(int value) {
        setValue(value, false);
    }

    public void setValueFromUser(int value) {
        setValue(value, true);
    }

    private void setValue(int requested, boolean fromUser) {
        int snapped = DiscreteSliderMath.snap(minimum, maximum, step, requested);
        if (this.value == snapped) return;
        this.value = snapped;
        if (progressAnimator != null) progressAnimator.cancel();
        float target = snapped;
        progressAnimator = ValueAnimator.ofFloat(animatedValue, target);
        progressAnimator.setDuration(150);
        progressAnimator.setInterpolator(new DecelerateInterpolator());
        progressAnimator.addUpdateListener(animation -> {
            animatedValue = (float) animation.getAnimatedValue();
            invalidate();
        });
        progressAnimator.start();
        setContentDescription((label.isEmpty() ? "Значение" : label) + ": " + formatter.apply(snapped));
        if (fromUser) {
            performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
            sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_VIEW_SELECTED);
        }
        if (listener != null) listener.onValueChanged(this, snapped, fromUser);
    }

    public void setLabel(String label) {
        this.label = label == null ? "" : label;
        setContentDescription(this.label + ": " + formatter.apply(value));
    }

    public void setValueFormatter(IntFunction<String> formatter) {
        this.formatter = formatter == null ? number -> String.valueOf(number) : formatter;
        setContentDescription((label.isEmpty() ? "Значение" : label) + ": " + this.formatter.apply(value));
    }

    public void setOnValueChangeListener(OnValueChangeListener listener) {
        this.listener = listener;
    }

    public void setPalette(boolean dark) {
        trackBlue = 0xff0d9cff;
        trackMuted = dark ? 0xff38536f : 0xffb5c7d7;
        thumbBlue = 0xff078fff;
        thumbBorder = 0xfff2fbff;
        rangeLabelColor = dark ? 0xffe6eef5 : 0xff263a4d;
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float safeThumbRadius = dp(11.5f * 1.13f) + dp(1.5f);
        float left = getPaddingLeft() + dp(8) + safeThumbRadius;
        float right = getWidth() - getPaddingRight() - dp(8) - safeThumbRadius;
        if (right <= left) return;
        float railY = dp(15);
        float railHeight = dp(6);
        float radius = railHeight / 2f;
        float fraction = maximum == minimum ? 0f : (animatedValue - minimum) / (float) (maximum - minimum);
        fraction = Math.max(0f, Math.min(1f, fraction));
        float thumbX = left + fraction * (right - left);

        paint.setStyle(Paint.Style.FILL);
        paint.setColor(trackMuted);
        canvas.drawRoundRect(left, railY - radius, right, railY + radius, radius, radius, paint);
        paint.setColor(trackBlue);
        canvas.drawRoundRect(left, railY - radius, Math.max(left + radius, thumbX), railY + radius, radius, radius, paint);

        float centerY = railY;
        float baseRadius = dp(11.5f) * thumbScale;
        paint.setShadowLayer(dp(8) * thumbScale, 0, 0, 0x99009cff);
        paint.setColor(thumbBlue);
        canvas.drawCircle(thumbX, centerY, baseRadius, paint);
        paint.clearShadowLayer();
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(3));
        paint.setColor(thumbBorder);
        canvas.drawCircle(thumbX, centerY, baseRadius - dp(1.5f), paint);
        paint.setStyle(Paint.Style.FILL);

        paint.setTextSize(sp(13));
        paint.setColor(rangeLabelColor);
        paint.setTextAlign(Paint.Align.LEFT);
        canvas.drawText(String.valueOf(minimum), left, getHeight() - dp(3), paint);
        paint.setTextAlign(Paint.Align.RIGHT);
        canvas.drawText(String.valueOf(maximum), right, getHeight() - dp(3), paint);
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                tracking = true;
                getParent().requestDisallowInterceptTouchEvent(true);
                animateThumb(1.13f);
                updateFromTouch(event.getX());
                return true;
            case MotionEvent.ACTION_MOVE:
                if (tracking) updateFromTouch(event.getX());
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (tracking) updateFromTouch(event.getX());
                tracking = false;
                animateThumb(1f);
                getParent().requestDisallowInterceptTouchEvent(false);
                performClick();
                return true;
            default:
                return true;
        }
    }

    private void updateFromTouch(float x) {
        float safeThumbRadius = dp(11.5f * 1.13f) + dp(1.5f);
        float left = getPaddingLeft() + dp(8) + safeThumbRadius;
        float right = getWidth() - getPaddingRight() - dp(8) - safeThumbRadius;
        float ratio = (x - left) / Math.max(1f, right - left);
        setValue(DiscreteSliderMath.valueAtFraction(minimum, maximum, step, ratio), true);
    }

    private void animateThumb(float target) {
        if (scaleAnimator != null) scaleAnimator.cancel();
        scaleAnimator = ValueAnimator.ofFloat(thumbScale, target);
        scaleAnimator.setDuration(140);
        scaleAnimator.setInterpolator(new DecelerateInterpolator());
        scaleAnimator.addUpdateListener(animation -> {
            thumbScale = (float) animation.getAnimatedValue();
            invalidate();
        });
        scaleAnimator.start();
    }

    @Override public boolean performClick() {
        super.performClick();
        return true;
    }

    @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setClassName("android.widget.SeekBar");
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            info.setStateDescription(formatter.apply(value));
        }
        info.setRangeInfo(AccessibilityNodeInfo.RangeInfo.obtain(
                AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_INT, minimum, maximum, value));
    }

    @Override public boolean performAccessibilityAction(int action, android.os.Bundle arguments) {
        if (action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD) {
            setValue(value + step, true);
            return true;
        }
        if (action == AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD) {
            setValue(value - step, true);
            return true;
        }
        return super.performAccessibilityAction(action, arguments);
    }

    @Override protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int desiredHeight = dp(44) + getPaddingTop() + getPaddingBottom();
        int height = resolveSize(desiredHeight, heightMeasureSpec);
        int width = resolveSize(dp(180), widthMeasureSpec);
        setMeasuredDimension(width, height);
    }

    private int dp(float value) { return (int) (value * getResources().getDisplayMetrics().density + 0.5f); }
    private float sp(float value) { return value * getResources().getDisplayMetrics().scaledDensity; }
}
