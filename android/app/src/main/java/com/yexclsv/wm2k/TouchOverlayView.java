package com.yexclsv.wm2k;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

/**
 * On-screen pad drawn over the game surface.
 *
 * Layout follows the game's own scheme: the d-pad moves, the stick taunts, and the
 * right cluster carries the action buttons. Every control is a separate touch target,
 * so several can be held at once (which the game needs for running grapples).
 */
public class TouchOverlayView extends View {

    // N64 pad bits (same values the native side ORs into the pad state).
    private static final int BTN_A = 0x8000;
    private static final int BTN_B = 0x4000;
    private static final int BTN_Z = 0x2000;
    private static final int BTN_START = 0x1000;
    private static final int BTN_UP = 0x0800;
    private static final int BTN_DOWN = 0x0400;
    private static final int BTN_LEFT = 0x0200;
    private static final int BTN_RIGHT = 0x0100;
    private static final int BTN_L = 0x0020;
    private static final int BTN_R = 0x0010;
    private static final int BTN_C_UP = 0x0008;
    private static final int BTN_C_DOWN = 0x0004;
    private static final int BTN_C_LEFT = 0x0002;
    private static final int BTN_C_RIGHT = 0x0001;

    private static final class Button {
        final String label;
        final int bit;
        final float cx, cy, radius;
        boolean pressed;

        Button(String label, int bit, float cx, float cy, float radius) {
            this.label = label;
            this.bit = bit;
            this.cx = cx;
            this.cy = cy;
            this.radius = radius;
        }

        boolean contains(float x, float y, float w, float h) {
            float px = cx * w;
            float py = cy * h;
            float r = radius * Math.min(w, h);
            float dx = x - px;
            float dy = y - py;
            return dx * dx + dy * dy <= r * r;
        }
    }

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stickBase = new Paint(Paint.ANTI_ALIAS_FLAG);

    // Normalised layout (fractions of the view).
    private final Button[] buttons = {
            new Button("A", BTN_A, 0.865f, 0.760f, 0.075f),
            new Button("B", BTN_B, 0.760f, 0.840f, 0.065f),
            new Button("X", BTN_C_RIGHT == 0 ? 0 : 0x0001, 0.760f, 0.665f, 0.062f),
            new Button("Y", BTN_C_UP, 0.660f, 0.760f, 0.062f),
            new Button("Z", BTN_Z, 0.885f, 0.610f, 0.055f),
            new Button("L", BTN_L, 0.070f, 0.200f, 0.060f),
            new Button("R", BTN_R, 0.930f, 0.200f, 0.060f),
            new Button("START", BTN_START, 0.500f, 0.085f, 0.050f),
    };

    private final float dpadCx = 0.155f;
    private final float dpadCy = 0.770f;
    private final float dpadRadius = 0.170f;
    private final float stickCx = 0.185f;
    private final float stickCy = 0.360f;
    private final float stickRadius = 0.105f;

    private int activePointerId = -1;
    private int stickPointerId = -1;
    private float stickX = 0f;
    private float stickY = 0f;

    private int pressedMask = 0;

    public TouchOverlayView(Context context) {
        super(context);
        fill.setColor(Color.argb(70, 255, 255, 255));
        stroke.setColor(Color.argb(160, 255, 255, 255));
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(3f);
        text.setColor(Color.argb(230, 255, 255, 255));
        text.setTextAlign(Paint.Align.CENTER);
        text.setFakeBoldText(true);
        stickBase.setColor(Color.argb(40, 255, 255, 255));
        setWillNotDraw(false);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float w = getWidth();
        float h = getHeight();
        float min = Math.min(w, h);
        text.setTextSize(min * 0.032f);

        // Stick base + knob.
        canvas.drawCircle(stickCx * w, stickCy * h, stickRadius * min, stickBase);
        canvas.drawCircle(stickCx * w + stickX * stickRadius * min * 0.6f,
                stickCy * h + stickY * stickRadius * min * 0.6f,
                stickRadius * min * 0.45f, stroke);

        // D-pad.
        float half = dpadRadius * min * 0.36f;
        float dpx = dpadCx * w;
        float dpy = dpadCy * h;
        float arm = dpadRadius * min;
        RectF up = new RectF(dpx - half, dpy - arm, dpx + half, dpy - half);
        RectF down = new RectF(dpx - half, dpy + half, dpx + half, dpy + arm);
        RectF left = new RectF(dpx - arm, dpy - half, dpx - half, dpy + half);
        RectF right = new RectF(dpx + half, dpy - half, dpx + arm, dpy + half);
        canvas.drawRect(up, (pressedMask & BTN_UP) != 0 ? fill : stickBase);
        canvas.drawRect(down, (pressedMask & BTN_DOWN) != 0 ? fill : stickBase);
        canvas.drawRect(left, (pressedMask & BTN_LEFT) != 0 ? fill : stickBase);
        canvas.drawRect(right, (pressedMask & BTN_RIGHT) != 0 ? fill : stickBase);
        canvas.drawRect(up, stroke);
        canvas.drawRect(down, stroke);
        canvas.drawRect(left, stroke);
        canvas.drawRect(right, stroke);

        for (Button b : buttons) {
            float r = b.radius * min;
            float cx = b.cx * w;
            float cy = b.cy * h;
            canvas.drawCircle(cx, cy, r, b.pressed ? fill : stickBase);
            canvas.drawCircle(cx, cy, r, stroke);
            float baseline = cy - (text.descent() + text.ascent()) / 2f;
            canvas.drawText(b.label, cx, baseline, text);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        float w = getWidth();
        float h = getHeight();
        float min = Math.min(w, h);

        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
            case MotionEvent.ACTION_POINTER_DOWN: {
                int index = event.getActionIndex();
                float x = event.getX(index);
                float y = event.getY(index);
                if (inStick(x, y, w, h, min)) {
                    if (stickPointerId == -1) {
                        stickPointerId = event.getPointerId(index);
                        updateStick(x, y, w, h, min);
                    }
                } else {
                    Button hit = findButton(x, y, w, h);
                    if (hit != null) {
                        hit.pressed = true;
                        pressedMask |= hit.bit;
                        if (activePointerId == -1) {
                            activePointerId = event.getPointerId(index);
                        }
                    }
                }
                break;
            }
            case MotionEvent.ACTION_MOVE: {
                for (int i = 0; i < event.getPointerCount(); i++) {
                    if (event.getPointerId(i) == stickPointerId) {
                        updateStick(event.getX(i), event.getY(i), w, h, min);
                    }
                }
                break;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_POINTER_UP: {
                int index = event.getActionIndex();
                int id = event.getPointerId(index);
                if (id == stickPointerId) {
                    stickPointerId = -1;
                    stickX = 0f;
                    stickY = 0f;
                }
                if (id == activePointerId) {
                    activePointerId = -1;
                }
                // Release whatever this pointer landed on; others stay held.
                Button hit = findButton(event.getX(index), event.getY(index), w, h);
                if (hit != null) {
                    hit.pressed = false;
                    pressedMask &= ~hit.bit;
                }
                if (event.getActionMasked() == MotionEvent.ACTION_UP) {
                    for (Button b : buttons) {
                        b.pressed = false;
                    }
                    pressedMask = 0;
                    stickPointerId = -1;
                    stickX = 0f;
                    stickY = 0f;
                }
                break;
            }
            case MotionEvent.ACTION_CANCEL: {
                for (Button b : buttons) {
                    b.pressed = false;
                }
                pressedMask = 0;
                stickPointerId = -1;
                stickX = 0f;
                stickY = 0f;
                break;
            }
        }

        pushState();
        invalidate();
        return true;
    }

    private boolean inStick(float x, float y, float w, float h, float min) {
        float dx = x - stickCx * w;
        float dy = y - stickCy * h;
        return Math.hypot(dx, dy) <= stickRadius * min * 1.3f;
    }

    private void updateStick(float x, float y, float w, float h, float min) {
        float dx = (x - stickCx * w) / (stickRadius * min);
        float dy = (y - stickCy * h) / (stickRadius * min);
        float len = (float) Math.hypot(dx, dy);
        if (len > 1f) {
            dx /= len;
            dy /= len;
        }
        // Deadzone, then keep direction.
        if (len < 0.25f) {
            stickX = 0f;
            stickY = 0f;
            return;
        }
        stickX = dx;
        // Screen Y grows downward; the pad's Y grows upward.
        stickY = -dy;
    }

    private Button findButton(float x, float y, float w, float h) {
        for (Button b : buttons) {
            if (b.contains(x, y, w, h)) {
                return b;
            }
        }
        return null;
    }

    private void pushState() {
        boolean stickActive = stickPointerId != -1 && (stickX != 0f || stickY != 0f);
        EngineActivity.nativeTouchState(pressedMask, stickX, stickY, stickActive);
    }
}
