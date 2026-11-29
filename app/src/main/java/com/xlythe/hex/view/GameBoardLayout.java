package com.xlythe.hex.view;

import android.content.Context;
import android.graphics.Rect;
import android.os.Build;
import android.util.AttributeSet;
import android.view.View;
import android.widget.RelativeLayout;

import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.xlythe.hex.R;

import java.util.Collections;

public final class GameBoardLayout extends RelativeLayout {
    public GameBoardLayout(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    @Override
    protected void onFinishInflate() {
        super.onFinishInflate();
        View corner = findViewById(R.id.chat_corner);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            corner.addOnLayoutChangeListener((v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
                // Reserve a short pull zone beside Chat; system Back keeps the rest of the edge.
                int pullHeight = Math.round(160 * getResources().getDisplayMetrics().density);
                Rect pullZone = new Rect(left, top, getWidth(), Math.min(getHeight(), top + pullHeight));
                setSystemGestureExclusionRects(Collections.singletonList(pullZone));
            });
        }
        LayoutParams params = (LayoutParams) corner.getLayoutParams();
        int marginRight = params.rightMargin;
        int marginTop = params.topMargin;
        ViewCompat.setOnApplyWindowInsetsListener(this, (view, insets) -> {
            Insets safe = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            if (params.rightMargin != marginRight + safe.right || params.topMargin != marginTop + safe.top) {
                params.rightMargin = marginRight + safe.right;
                params.topMargin = marginTop + safe.top;
                corner.setLayoutParams(params);
            }
            return insets;
        });
    }

    public void setOnline(boolean online) {
        findViewById(R.id.chat_corner).setVisibility(online ? View.VISIBLE : View.GONE);
        if (!online && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            setSystemGestureExclusionRects(Collections.emptyList());
        }
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        View corner = findViewById(R.id.chat_corner);
        BoardView board = findViewById(R.id.board);
        boolean visible = corner.getVisibility() == View.VISIBLE;
        board.setTopRightControlSize(visible ? getWidth() - corner.getLeft() : 0,
                visible ? corner.getBottom() : 0);
    }
}
