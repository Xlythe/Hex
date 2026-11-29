package com.xlythe.hex.view;

import android.content.Context;
import android.util.AttributeSet;
import android.view.View;
import android.widget.RelativeLayout;

import com.xlythe.hex.R;

public final class GameBoardLayout extends RelativeLayout {
    public GameBoardLayout(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    public void setOnline(boolean online) {
        findViewById(R.id.chat).setVisibility(online ? View.VISIBLE : View.GONE);
        View board = findViewById(R.id.board);
        LayoutParams bounds = (LayoutParams) board.getLayoutParams();
        if (online) bounds.addRule(ABOVE, R.id.game_actions);
        else bounds.removeRule(ABOVE);
        board.setLayoutParams(bounds);
        findViewById(R.id.game_actions).setBackgroundResource(online ? R.color.bar_background : 0);
    }
}
