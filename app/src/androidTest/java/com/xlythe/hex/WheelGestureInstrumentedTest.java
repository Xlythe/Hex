package com.xlythe.hex;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.xlythe.hex.view.WheelAnimation;
import android.content.Context;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.MotionEvent;
import android.view.ViewConfiguration;

import androidx.test.annotation.UiThreadTest;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.hex.core.Point;
import com.xlythe.hex.view.HexagonLayout;

import org.junit.Assume;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.lang.reflect.Field;

@RunWith(AndroidJUnit4.class)
public class WheelGestureInstrumentedTest {
    private HexagonLayout wheel;
    private Point center;
    private int clicks;
    private long down;

    @Before
    public void setUp() throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        wheel = new HexagonLayout(context);
        wheel.setText("Hex");
        for (HexagonLayout.Button button : wheel.getButtons()) {
            button.setText("Play");
            button.setDrawableResource(R.drawable.play);
            button.setOnClickListener(() -> clicks++);
        }
        wheel.layout(0, 0, 640, 420);
        center = (Point) field("center").get(wheel);
    }

    private Field field(String name) throws Exception {
        Field result = HexagonLayout.class.getDeclaredField(name);
        result.setAccessible(true);
        return result;
    }

    private float rotation() {
        try {
            return field("mRotation").getFloat(wheel);
        } catch (Exception failure) {
            throw new AssertionError(failure);
        }
    }

    private void send(int action, long time, float x, float y) {
        if (action == MotionEvent.ACTION_DOWN) down = time;
        MotionEvent event = MotionEvent.obtain(down, time, action, center.x + x, center.y + y, 0);
        try {
            wheel.dispatchTouchEvent(event);
        } finally {
            event.recycle();
        }
    }

    @Test @UiThreadTest
    public void tapWithinSlopPressesAndReleasesExactlyOneButton() throws Exception {
        float jitter = ViewConfiguration.get(wheel.getContext()).getScaledTouchSlop() / 2f;
        send(MotionEvent.ACTION_DOWN, 1000, 0, -130);
        ((WheelAnimation) field("mPressAnimator").get(wheel)).end();
        assertEquals(1f, field("mPressAmount").getFloat(wheel), .01f);
        send(MotionEvent.ACTION_MOVE, 1016, jitter, -130);
        assertEquals(0f, rotation(), .01f);
        send(MotionEvent.ACTION_UP, 1032, jitter, -130);
        assertEquals(1, clicks);
        ((WheelAnimation) field("mPressAnimator").get(wheel)).end();
        assertEquals(0f, field("mPressAmount").getFloat(wheel), .01f);
    }

    @Test @UiThreadTest
    public void crossingCenterReanchorsWithoutTurningHalfACircle() throws Exception {
        send(MotionEvent.ACTION_DOWN, 1000, -130, 0);
        send(MotionEvent.ACTION_MOVE, 1016, 130, 0);
        assertEquals(0f, rotation(), .01f);
        send(MotionEvent.ACTION_MOVE, 1032, 130, 28);
        assertTrue(rotation() > 0 && rotation() < 15);
        send(MotionEvent.ACTION_CANCEL, 1048, 130, 28);
        assertEquals(0, clicks);
    }

    @Test @UiThreadTest
    public void flickTravelsFartherThanADragReleasedAfterAPause() throws Exception {
        float slow = quarterTurn(150, 1);
        float fast = quarterTurn(0, 1);
        float reverse = quarterTurn(0, -1);
        assertEquals(0f, slow % 60, .01f);
        assertEquals(0f, fast % 60, .01f);
        assertTrue(slow >= 60 && slow <= 120);
        assertTrue(fast > 90 + 360);
        assertEquals(-fast, reverse, .01f);
        assertEquals(0, clicks);
    }

    @Test
    public void fastFlingStillMovesAfterASecondAndCanBeCaught() {
        float scale = Settings.Global.getFloat(wheel.getContext().getContentResolver(),
                Settings.Global.ANIMATOR_DURATION_SCALE, 1f);
        Assume.assumeTrue("Timed gesture requires animations at normal speed", scale == 1f);
        float[] angles = new float[3];
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> startQuarterTurn(0, 1));
        SystemClock.sleep(1000);
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> angles[0] = rotation());
        SystemClock.sleep(200);
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            angles[1] = rotation();
            send(MotionEvent.ACTION_DOWN, 2500, 0, 0);
        });
        SystemClock.sleep(150);
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            angles[2] = rotation();
            send(MotionEvent.ACTION_CANCEL, 2650, 0, 0);
        });
        assertTrue(angles[1] - angles[0] > 10);
        assertEquals(angles[1], angles[2], .01f);
        assertEquals(0, clicks);
    }

    private float quarterTurn(int pause, int direction) throws Exception {
        startQuarterTurn(pause, direction);
        ((WheelAnimation) field("mAnimator").get(wheel)).end();
        return rotation();
    }

    private void startQuarterTurn(int pause, int direction) {
        wheel.setInitialRotation(0);
        send(MotionEvent.ACTION_DOWN, 1000, 0, -130);
        send(MotionEvent.ACTION_MOVE, 1032, direction * 92, -92);
        send(MotionEvent.ACTION_MOVE, 1064, direction * 130, 0);
        send(MotionEvent.ACTION_UP, 1064 + pause, direction * 130, 0);
    }
}
