package com.xlythe.hex.view;

import android.animation.Animator;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.drawable.ShapeDrawable;
import android.graphics.drawable.shapes.PathShape;
import android.util.AttributeSet;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.MotionEvent;
import android.view.View;
import android.view.View.OnTouchListener;
import android.view.animation.AccelerateInterpolator;

import com.hex.core.Point;

import androidx.annotation.NonNull;
import androidx.core.graphics.ColorUtils;
import androidx.annotation.Nullable;

/**
 * @author Will Harmon
 **/
public class SelectorLayout extends View implements OnTouchListener {
    private SelectorLayout.Button[] mButtons;
    private Paint mButtonTextPaint;
    private int mDisabledColor;
    private int mFocusedButton = -1;

    private static final float ROTATION = 45f;
    private static final float SQRT_TWO = (float) Math.sqrt(2);
    private static final float[] CUT_POSITIONS = {.35f, .58f, .29f};
    @Nullable
    private ValueAnimator mSelectionAnimator;

    public SelectorLayout(Context context) {
        super(context);
        setUp();
    }

    public SelectorLayout(Context context, AttributeSet attrs) {
        super(context, attrs);
        setUp();
    }

    public SelectorLayout(Context context, AttributeSet attrs, int defStyle) {
        super(context, attrs, defStyle);
        setUp();
    }

    public void setUp() {
        setOnTouchListener(this);
        mButtons = new Button[3];
        for (int i = 0; i < mButtons.length; i++) {
            mButtons[i] = new Button(getContext());
        }
        mDisabledColor = getDarkerColor(Color.LTGRAY);
        mButtonTextPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        mButtonTextPaint.setColor(Color.WHITE);
        mButtonTextPaint.setTextAlign(Paint.Align.CENTER);
        setOnClickListener(v -> {
            if (mSelectionAnimator != null) {
                return;
            }
            boolean touchSelection = false;
            for (Button button : mButtons) touchSelection |= button.isPressed();
            for (final Button b : mButtons) {
                if (b.isEnabled() && (b.isPressed() || (!touchSelection && b.isSelected()))) {

                    final Rect initialButtonBounds = b.buttonDrawable.copyBounds();
                    final Rect initialMirrorButtonBounds = b.mirrorButtonDrawable.copyBounds();

                    ValueAnimator animator = ValueAnimator.ofInt(0, (int) Math.ceil(Math.hypot(getWidth(), getHeight())));
                    mSelectionAnimator = animator;
                    animator.setDuration(300);
                    animator.setInterpolator(new AccelerateInterpolator());
                    animator.addUpdateListener((valueAnimator) -> {
                        int value = (Integer) valueAnimator.getAnimatedValue();
                        b.buttonDrawable.setBounds(initialButtonBounds.left, initialButtonBounds.top - value,
                                initialButtonBounds.right, initialButtonBounds.bottom - value);
                        b.mirrorButtonDrawable.setBounds(initialMirrorButtonBounds.left, initialMirrorButtonBounds.top + value,
                                initialMirrorButtonBounds.right, initialMirrorButtonBounds.bottom + value);
                        b.labelOffset = b.upperLabel ? -value : value;
                        postInvalidateOnAnimation();
                    });
                    animator.addListener(new Animator.AnimatorListener() {
                        private boolean canceled;

                        @Override
                        public void onAnimationStart(@NonNull Animator animator) {}

                        @Override
                        public void onAnimationEnd(@NonNull Animator animator) {
                            b.buttonDrawable.setBounds(initialButtonBounds);
                            b.mirrorButtonDrawable.setBounds(initialMirrorButtonBounds);
                            b.labelOffset = 0;
                            mSelectionAnimator = null;
                            invalidate();
                            if (!canceled) {
                                b.performClick();
                            }
                        }

                        @Override
                        public void onAnimationCancel(@NonNull Animator animator) {
                            canceled = true;
                        }

                        @Override
                        public void onAnimationRepeat(@NonNull Animator animator) {}
                    });
                    animator.start();
                    break;
                }
            }
            invalidate();
        });
        setFocusable(true);
        setOnFocusChangeListener((v, hasFocus) -> {
            if (hasFocus) {
                mFocusedButton = 0;
                mButtons[0].setSelected(true);
                invalidate();
            } else {
                if (mFocusedButton != -1) {
                    mButtons[mFocusedButton].setSelected(false);
                    invalidate();
                }
            }
        });
    }

    @Override
    public View focusSearch(int direction) {
        if (mFocusedButton < 0) {
            return super.focusSearch(direction);
        }
        mButtons[mFocusedButton].setSelected(false);
        switch (direction) {
            case View.FOCUS_RIGHT:
                switch (mFocusedButton) {
                    case 0:
                        mFocusedButton = 1;
                        mButtons[mFocusedButton].setSelected(true);
                        invalidate();
                        return this;
                    case 1:
                        mFocusedButton = 2;
                        mButtons[mFocusedButton].setSelected(true);
                        invalidate();
                        return this;
                }
                break;
            case View.FOCUS_LEFT:
                switch (mFocusedButton) {
                    case 1:
                        mFocusedButton = 0;
                        mButtons[mFocusedButton].setSelected(true);
                        invalidate();
                        return this;
                    case 2:
                        mFocusedButton = 1;
                        mButtons[mFocusedButton].setSelected(true);
                        invalidate();
                        return this;
                }
                break;
            case View.FOCUS_UP:
                break;
            case View.FOCUS_DOWN:
                break;
        }
        return super.focusSearch(direction);
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        if (!isLaidOut()) {
            return;
        }

        canvas.rotate(ROTATION);
        for (Button button : mButtons) {
            int color = button.isEnabled() ? button.getColor() : mDisabledColor;
            if (button.isEnabled() && (button.isPressed() || button.isSelected())) {
                color = getDarkerColor(color);
            }
            int labelColor = color;
            while (ColorUtils.calculateContrast(Color.WHITE, labelColor) < 4.5) {
                labelColor = ColorUtils.blendARGB(labelColor, Color.BLACK, .08f);
            }
            button.buttonDrawable.getPaint().setColor(button.upperLabel ? labelColor : color);
            button.mirrorButtonDrawable.getPaint().setColor(button.upperLabel ? color : labelColor);
            button.buttonDrawable.draw(canvas);
            button.mirrorButtonDrawable.draw(canvas);
            canvas.save();
            canvas.translate(button.getHexagon().b.x, button.labelCenter + button.labelOffset);
            canvas.rotate(-90f);
            mButtonTextPaint.setTextSize(button.textSize);
            float baseline = -(mButtonTextPaint.ascent() + mButtonTextPaint.descent()) / 2;
            canvas.drawText(button.getText(), 0, baseline, mButtonTextPaint);
            canvas.restore();
        }
    }

    @Override
    public void onSizeChanged(int w, int h, int oldw, int oldh) {
        reset();
        if (w == 0 || h == 0) return;
        DisplayMetrics metrics = getResources().getDisplayMetrics();
        int diagonal = (int) Math.ceil(Math.hypot(w, h));
        float pitch = (w + h) / (4 * SQRT_TWO);
        int width = Math.round(Math.min(pitch * .76f,
                Math.max(90 * metrics.density, Math.min(w, h) * .22f)));
        int depth = Math.round(width * .32f);
        int gap = Math.round(width * .18f);
        for (int i = 0; i < mButtons.length; i++) {
            Button button = mButtons[i];
            int center = Math.round(pitch * (i + 1));
            // Intersect the centerline of the rotated strip with all four viewport edges.
            float start = Math.max(-center, center - w * SQRT_TWO);
            float end = Math.min(center, h * SQRT_TWO - center);
            int cut = Math.round(start + (end - start) * CUT_POSITIONS[i]);
            Hexagon upper = ribbon(center, width, -diagonal - width, cut, depth);
            Hexagon lower = ribbon(center, width, cut + gap, diagonal + width, depth);
            button.setHexagon(upper);
            upper.mirror = lower;
            button.buttonDrawable = upper.drawable(w, h);
            button.mirrorButtonDrawable = lower.drawable(w, h);

            float upperEnd = cut - depth;
            float lowerStart = cut + gap;
            button.upperLabel = upperEnd - start >= end - lowerStart;
            float from = button.upperLabel ? start : lowerStart;
            float to = button.upperLabel ? upperEnd : end;
            button.labelCenter = (from + to) / 2;
            float sp = Math.min(48, Math.max(24, Math.min(w, h) / metrics.density / 14));
            float target = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp, metrics);
            mButtonTextPaint.setTextSize(target);
            float available = Math.max(1, to - from - target * 1.4f);
            button.textSize = target * Math.min(1, available /
                    Math.max(1, mButtonTextPaint.measureText(button.getText())));
        }
    }

    private Hexagon ribbon(int center, int width, int start, int end, int depth) {
        int left = center - width / 2;
        int right = left + width;
        return new Hexagon(new Point(left, start), new Point(center, start - depth),
                new Point(right, start), new Point(right, end), new Point(center, end - depth),
                new Point(left, end));
    }

    @Override
    public boolean onTouch(View v, @NonNull MotionEvent event) {
        if (event.getAction() == MotionEvent.ACTION_DOWN) {
            for (Button b : mButtons) {
                if (b.getHexagon().contains(new Point((int) event.getX(), (int) event.getY()))) {
                    b.setPressed(b.isEnabled());
                } else {
                    b.setPressed(false);
                }
            }
        } else if (event.getAction() == MotionEvent.ACTION_UP) {
            for (Button b : mButtons) {
                if (b.isPressed() && b.getHexagon().contains(new Point((int) event.getX(), (int) event.getY()))) {
                    performClick();
                }
                b.setPressed(false);
            }
        } else {
            for (Button b : mButtons) {
                if (b.isPressed()) {
                    if (event.getActionMasked() == MotionEvent.ACTION_CANCEL || !b.getHexagon().contains(new Point((int) event.getX(), (int) event.getY()))) {
                        b.setPressed(false);
                    }
                }
            }
        }

        invalidate();
        return true;
    }

    private int getDarkerColor(int color) {
        float[] hsv = new float[3];
        Color.colorToHSV(color, hsv);
        hsv[2] *= 0.8f;
        return Color.HSVToColor(hsv);
    }

    public Button[] getButtons() {
        return mButtons;
    }

    public void reset() {
        if (mSelectionAnimator != null) {
            mSelectionAnimator.cancel();
            mSelectionAnimator = null;
        }
        for (Button button : mButtons) button.setPressed(false);
        invalidate();
    }

    @Override
    protected void onDetachedFromWindow() {
        if (mSelectionAnimator != null) {
            mSelectionAnimator.cancel();
            mSelectionAnimator = null;
        }
        super.onDetachedFromWindow();
    }

    private static class Hexagon {
        private final Point a, b, c, d, e, f;
        private Hexagon mirror;

        @NonNull
        private final Matrix m;
        @NonNull
        private final float[] points;

        private Hexagon(Point a, Point b, Point c, Point d, Point e, Point f) {
            this.a = a;
            this.b = b;
            this.c = c;
            this.d = d;
            this.e = e;
            this.f = f;
            points = new float[2];
            m = new Matrix();
            m.postRotate(-ROTATION);
        }

        public boolean contains(@NonNull Point p) {
            points[0] = p.x;
            points[1] = p.y;
            m.mapPoints(points);
            float x = points[0], y = points[1];
            return inside(x, y, this)
                    || mirror != null && inside(x, y, mirror);
        }

        private ShapeDrawable drawable(int width, int height) {
            Path path = new Path();
            path.moveTo(a.x, a.y);
            for (Point point : new Point[]{b, c, d, e, f}) path.lineTo(point.x, point.y);
            path.close();
            ShapeDrawable drawable = new ShapeDrawable(new PathShape(path, width, height));
            drawable.setBounds(0, 0, width, height);
            return drawable;
        }

        private static boolean inside(float x, float y, Hexagon hex) {
            Point[] vertices = {hex.a, hex.b, hex.c, hex.d, hex.e, hex.f};
            boolean hit = false;
            for (int i = 0, j = vertices.length - 1; i < vertices.length; j = i++) {
                Point a = vertices[i], b = vertices[j];
                if ((a.y > y) != (b.y > y)
                        && x < (float) (b.x - a.x) * (y - a.y) / (b.y - a.y) + a.x) hit = !hit;
            }
            return hit;
        }
    }

    public static class Button {
        private final Context context;
        private SelectorLayout.Button.OnClickListener onClickListener;
        private String text = "";
        private int color;
        private Hexagon hexagon;
        private boolean pressed = false;
        private boolean enabled = true;
        private float labelCenter, labelOffset, textSize;
        private boolean upperLabel;
        private boolean selected;
        private ShapeDrawable buttonDrawable;
        private ShapeDrawable mirrorButtonDrawable;

        public Button(Context context) {
            this.context = context;
        }

        public interface OnClickListener {
            void onClick();
        }

        public void setOnClickListener(SelectorLayout.Button.OnClickListener onClickListener) {
            this.onClickListener = onClickListener;
        }

        public OnClickListener getOnClickListener() {
            return onClickListener;
        }

        public void setText(String text) {
            this.text = text;
        }

        public void setText(int resId) {
            setText(context.getString(resId));
        }

        public String getText() {
            return text;
        }

        public void setColor(int color) {
            this.color = color;
        }

        public int getColor() {
            return color;
        }

        private void setHexagon(Hexagon hexagon) {
            this.hexagon = hexagon;
        }

        private Hexagon getHexagon() {
            return hexagon;
        }

        public void performClick() {
            if (onClickListener != null) onClickListener.onClick();
        }

        protected boolean isPressed() {
            return pressed;
        }

        protected void setPressed(boolean pressed) {
            this.pressed = pressed;
        }

        protected boolean isSelected() {
            return selected;
        }

        protected void setSelected(boolean selected) {
            this.selected = selected;
        }

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }
    }
}
