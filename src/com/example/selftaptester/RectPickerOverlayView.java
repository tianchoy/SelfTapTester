package com.example.selftaptester;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.util.TypedValue;
import android.view.MotionEvent;
import android.view.View;

public class RectPickerOverlayView extends View {
    public interface Listener {
        void onConfirm(Rect rect);

        void onCancel();
    }

    private static final int MODE_NONE = 0;
    private static final int MODE_MOVE = 1;
    private static final int MODE_RESIZE_LEFT = 2;
    private static final int MODE_RESIZE_RIGHT = 3;
    private static final int MODE_RESIZE_TOP = 4;
    private static final int MODE_RESIZE_BOTTOM = 5;
    private static final int MODE_RESIZE_LEFT_TOP = 6;
    private static final int MODE_RESIZE_RIGHT_TOP = 7;
    private static final int MODE_RESIZE_LEFT_BOTTOM = 8;
    private static final int MODE_RESIZE_RIGHT_BOTTOM = 9;

    private final Listener listener;
    private final Paint scrimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tipPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint handlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint confirmPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint cancelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint buttonTextPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint centerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final Rect box = new Rect();
    private final Rect confirmButton = new Rect();
    private final Rect cancelButton = new Rect();
    private int mode = MODE_NONE;
    private int lastX;
    private int lastY;
    private boolean confirmPressed;
    private boolean cancelPressed;
    private float handleRadius;
    private float edgeThreshold;
    private int minSize;
    private int defaultWidth;
    private int defaultHeight;

    public RectPickerOverlayView(Context context, Listener listener) {
        super(context);
        this.listener = listener;

        scrimPaint.setColor(Color.parseColor("#66000000"));
        tipPaint.setColor(Color.parseColor("#E6222222"));
        fillPaint.setColor(Color.parseColor("#33FF5252"));
        strokePaint.setColor(Color.WHITE);
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setStrokeWidth(dp(2f));
        handlePaint.setColor(Color.parseColor("#FFFF5252"));
        handlePaint.setStyle(Paint.Style.FILL);
        confirmPaint.setColor(Color.parseColor("#FF2E7D32"));
        cancelPaint.setColor(Color.parseColor("#DD555555"));
        centerPaint.setColor(Color.WHITE);
        centerPaint.setStrokeWidth(dp(2f));

        textPaint.setColor(Color.WHITE);
        textPaint.setTextSize(dp(14f));
        textPaint.setTextAlign(Paint.Align.CENTER);
        buttonTextPaint.setColor(Color.WHITE);
        buttonTextPaint.setTextSize(dp(15f));
        buttonTextPaint.setTextAlign(Paint.Align.CENTER);

        handleRadius = dp(14f);
        edgeThreshold = dp(12f);
        minSize = (int) dp(80f);
        defaultWidth = (int) dp(260f);
        defaultHeight = (int) dp(140f);

        setClickable(true);
        setOnTouchListener(new OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent event) {
                return handleTouch(event);
            }
        });
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        int buttonWidth = (int) dp(96f);
        int buttonHeight = (int) dp(46f);
        int gap = (int) dp(12f);
        int bottomMargin = (int) dp(28f);
        int totalWidth = buttonWidth * 2 + gap;
        int left = Math.max((int) dp(12f), (w - totalWidth) / 2);
        int top = h - buttonHeight - bottomMargin;
        cancelButton.set(left, top, left + buttonWidth, top + buttonHeight);
        confirmButton.set(left + buttonWidth + gap, top, left + totalWidth, top + buttonHeight);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        canvas.drawRect(0, 0, getWidth(), getHeight(), scrimPaint);

        float tipHalfWidth = Math.min(getWidth() / 2f - dp(12f), dp(270f));
        if (tipHalfWidth > 0) {
            RectF tip = new RectF(
                    getWidth() / 2f - tipHalfWidth,
                    dp(28f),
                    getWidth() / 2f + tipHalfWidth,
                    dp(104f));
            canvas.drawRoundRect(tip, dp(12f), dp(12f), tipPaint);
            canvas.drawText("首次点击生成矩形；拖动移动，拖角/边调整大小", getWidth() / 2f, dp(58f), textPaint);
            canvas.drawText("确认后回填矩形中心点", getWidth() / 2f, dp(82f), textPaint);
        }

        if (!box.isEmpty()) {
            canvas.drawRect(box, fillPaint);
            canvas.drawRect(box, strokePaint);

            float x = handleRadius;
            canvas.drawCircle(box.left, box.top, x, handlePaint);
            canvas.drawCircle(box.right, box.top, x, handlePaint);
            canvas.drawCircle(box.left, box.bottom, x, handlePaint);
            canvas.drawCircle(box.right, box.bottom, x, handlePaint);
            canvas.drawCircle(box.centerX(), box.top, x, handlePaint);
            canvas.drawCircle(box.centerX(), box.bottom, x, handlePaint);
            canvas.drawCircle(box.left, box.centerY(), x, handlePaint);
            canvas.drawCircle(box.right, box.centerY(), x, handlePaint);

            int cx = box.centerX();
            int cy = box.centerY();
            canvas.drawLine(cx - dp(10f), cy, cx + dp(10f), cy, centerPaint);
            canvas.drawLine(cx, cy - dp(10f), cx, cy + dp(10f), centerPaint);

            drawButton(canvas, cancelButton, cancelPaint, "取消");
            drawButton(canvas, confirmButton, confirmPaint, "确认");
        }
    }

    private void drawButton(Canvas canvas, Rect rect, Paint paint, String label) {
        if (rect.isEmpty()) {
            return;
        }
        canvas.drawRoundRect(new RectF(rect), dp(8f), dp(8f), paint);
        canvas.drawText(label, rect.centerX(), rect.centerY() + dp(5f), buttonTextPaint);
    }

    private boolean handleTouch(MotionEvent event) {
        int x = clamp((int) event.getX(), 0, getWidth());
        int y = clamp((int) event.getY(), 0, getHeight());

        if (event.getAction() == MotionEvent.ACTION_DOWN) {
            confirmPressed = !box.isEmpty() && confirmButton.contains(x, y);
            cancelPressed = !box.isEmpty() && cancelButton.contains(x, y);
            if (confirmPressed || cancelPressed) {
                return true;
            }

            if (box.isEmpty()) {
                createBox(x, y);
                mode = MODE_MOVE;
            } else {
                mode = hitTest(x, y);
                if (mode == MODE_NONE) {
                    createBox(x, y);
                    mode = MODE_MOVE;
                }
            }
            lastX = x;
            lastY = y;
            invalidate();
            return true;
        }

        if (event.getAction() == MotionEvent.ACTION_MOVE) {
            if (mode == MODE_MOVE) {
                shiftBox(x - lastX, y - lastY);
                lastX = x;
                lastY = y;
            } else if (mode != MODE_NONE) {
                resizeBox(mode, x, y);
            }
            invalidate();
            return true;
        }

        if (event.getAction() == MotionEvent.ACTION_UP) {
            if (confirmPressed && confirmButton.contains(x, y) && !box.isEmpty()) {
                confirmPressed = false;
                cancelPressed = false;
                if (listener != null) {
                    listener.onConfirm(new Rect(box));
                }
                return true;
            }
            if (cancelPressed && cancelButton.contains(x, y)) {
                confirmPressed = false;
                cancelPressed = false;
                if (listener != null) {
                    listener.onCancel();
                }
                return true;
            }
            mode = MODE_NONE;
            confirmPressed = false;
            cancelPressed = false;
            invalidate();
            return true;
        }

        return true;
    }

    private void createBox(int centerX, int centerY) {
        int width = Math.min(defaultWidth, Math.max(minSize, getWidth() - (int) dp(16f)));
        int height = Math.min(defaultHeight, Math.max(minSize, getHeight() - (int) dp(16f)));
        int left = clamp(centerX - width / 2, 0, Math.max(0, getWidth() - width));
        int top = clamp(centerY - height / 2, 0, Math.max(0, getHeight() - height));
        box.set(left, top, left + width, top + height);
    }

    private void shiftBox(int dx, int dy) {
        int width = box.width();
        int height = box.height();
        int left = clamp(box.left + dx, 0, Math.max(0, getWidth() - width));
        int top = clamp(box.top + dy, 0, Math.max(0, getHeight() - height));
        box.set(left, top, left + width, top + height);
    }

    private void resizeBox(int resizeMode, int x, int y) {
        int left = box.left;
        int top = box.top;
        int right = box.right;
        int bottom = box.bottom;

        switch (resizeMode) {
            case MODE_RESIZE_LEFT:
                left = clamp(Math.min(x, right - minSize), 0, right - minSize);
                break;
            case MODE_RESIZE_RIGHT:
                right = clamp(Math.max(x, left + minSize), left + minSize, getWidth());
                break;
            case MODE_RESIZE_TOP:
                top = clamp(Math.min(y, bottom - minSize), 0, bottom - minSize);
                break;
            case MODE_RESIZE_BOTTOM:
                bottom = clamp(Math.max(y, top + minSize), top + minSize, getHeight());
                break;
            case MODE_RESIZE_LEFT_TOP:
                left = clamp(Math.min(x, right - minSize), 0, right - minSize);
                top = clamp(Math.min(y, bottom - minSize), 0, bottom - minSize);
                break;
            case MODE_RESIZE_RIGHT_TOP:
                right = clamp(Math.max(x, left + minSize), left + minSize, getWidth());
                top = clamp(Math.min(y, bottom - minSize), 0, bottom - minSize);
                break;
            case MODE_RESIZE_LEFT_BOTTOM:
                left = clamp(Math.min(x, right - minSize), 0, right - minSize);
                bottom = clamp(Math.max(y, top + minSize), top + minSize, getHeight());
                break;
            case MODE_RESIZE_RIGHT_BOTTOM:
                right = clamp(Math.max(x, left + minSize), left + minSize, getWidth());
                bottom = clamp(Math.max(y, top + minSize), top + minSize, getHeight());
                break;
            default:
                return;
        }

        box.set(left, top, right, bottom);
    }

    private int hitTest(int x, int y) {
        float near = handleRadius;
        boolean nearLeft = Math.abs(x - box.left) <= near;
        boolean nearRight = Math.abs(x - box.right) <= near;
        boolean nearTop = Math.abs(y - box.top) <= near;
        boolean nearBottom = Math.abs(y - box.bottom) <= near;

        if (nearLeft && nearTop) {
            return MODE_RESIZE_LEFT_TOP;
        }
        if (nearRight && nearTop) {
            return MODE_RESIZE_RIGHT_TOP;
        }
        if (nearLeft && nearBottom) {
            return MODE_RESIZE_LEFT_BOTTOM;
        }
        if (nearRight && nearBottom) {
            return MODE_RESIZE_RIGHT_BOTTOM;
        }
        if (Math.abs(x - box.left) <= edgeThreshold && y >= box.top && y <= box.bottom) {
            return MODE_RESIZE_LEFT;
        }
        if (Math.abs(x - box.right) <= edgeThreshold && y >= box.top && y <= box.bottom) {
            return MODE_RESIZE_RIGHT;
        }
        if (Math.abs(y - box.top) <= edgeThreshold && x >= box.left && x <= box.right) {
            return MODE_RESIZE_TOP;
        }
        if (Math.abs(y - box.bottom) <= edgeThreshold && x >= box.left && x <= box.right) {
            return MODE_RESIZE_BOTTOM;
        }
        if (box.contains(x, y)) {
            return MODE_MOVE;
        }
        return MODE_NONE;
    }

    private float dp(float value) {
        return TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP,
                value,
                getResources().getDisplayMetrics());
    }

    private int clamp(int value, int min, int max) {
        if (max < min) {
            return min;
        }
        return Math.max(min, Math.min(value, max));
    }
}
