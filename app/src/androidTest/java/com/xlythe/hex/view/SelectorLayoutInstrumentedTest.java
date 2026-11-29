package com.xlythe.hex.view;

import static org.junit.Assert.*;

import android.animation.ValueAnimator;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.view.MotionEvent;

import androidx.test.annotation.UiThreadTest;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.lang.reflect.Field;

@RunWith(AndroidJUnit4.class)
public class SelectorLayoutInstrumentedTest {
    @Test @UiThreadTest
    public void eachVisibleRibbonPressesCancelsAndReturnsAfterAnimation() throws Exception {
        for (int[] size : new int[][]{{640, 360}, {1920, 1200}, {540, 960}}) {
            SelectorLayout view = new SelectorLayout(ApplicationProvider.getApplicationContext());
            int[] colors = {Color.RED, Color.GREEN, Color.BLUE};
            int[] clicks = new int[3];
            for (int i = 0; i < colors.length; i++) {
                final int index = i;
                SelectorLayout.Button button = view.getButtons()[i];
                button.setColor(colors[i]);
                button.setText("Private game");
                button.setOnClickListener(() -> clicks[index]++);
            }
            view.layout(0, 0, size[0], size[1]);
            Bitmap original = frame(view);
            for (int i = 0; i < colors.length; i++) {
                int x = 0, y = 0, hits = 0;
                for (int row = 8; row < size[1] - 8; row += 8) {
                    for (int col = 8; col < size[0] - 8; col += 8) {
                        if (original.getPixel(col, row) == colors[i]) {
                            x = col;
                            y = row;
                            hits++;
                        }
                    }
                }
                assertTrue("Ribbon must occupy a visible part of the viewport", hits > size[0] * size[1] / 1000);
                touch(view, MotionEvent.ACTION_DOWN, x, y);
                assertTrue(view.getButtons()[i].isPressed());
                Bitmap pressed = frame(view);
                assertNotEquals(original.getPixel(x, y), pressed.getPixel(x, y));
                pressed.recycle();
                touch(view, MotionEvent.ACTION_CANCEL, x, y);
                assertFalse(view.getButtons()[i].isPressed());
                touch(view, MotionEvent.ACTION_DOWN, x, y);
                touch(view, MotionEvent.ACTION_UP, x, y);
                Field field = SelectorLayout.class.getDeclaredField("mSelectionAnimator");
                field.setAccessible(true);
                ValueAnimator animator = (ValueAnimator) field.get(view);
                assertNotNull(animator);
                animator.setCurrentFraction(.5f);
                Bitmap half = frame(view);
                assertFalse(original.sameAs(half));
                half.recycle();
                animator.end();
                assertEquals(1, clicks[i]);
                Bitmap restored = frame(view);
                assertTrue(original.sameAs(restored));
                restored.recycle();
            }
            original.recycle();
        }
    }

    private static Bitmap frame(SelectorLayout view) {
        Bitmap image = Bitmap.createBitmap(view.getWidth(), view.getHeight(), Bitmap.Config.ARGB_8888);
        view.draw(new Canvas(image));
        return image;
    }

    private static void touch(SelectorLayout view, int action, float x, float y) {
        MotionEvent event = MotionEvent.obtain(0, 16, action, x, y, 0);
        try {
            view.dispatchTouchEvent(event);
        } finally {
            event.recycle();
        }
    }
}
