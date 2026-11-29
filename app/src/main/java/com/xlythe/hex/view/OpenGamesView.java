package com.xlythe.hex.view;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.RippleDrawable;
import android.util.AttributeSet;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import androidx.annotation.NonNull;

import com.google.android.material.shape.CornerFamily;
import com.google.android.material.shape.MaterialShapeDrawable;
import com.google.android.material.shape.ShapeAppearanceModel;
import com.xlythe.hex.R;
import com.xlythe.hex.server.IgGameCenterModels.LobbyBoard;

import java.util.List;

public final class OpenGamesView extends LinearLayout {
    public OpenGamesView(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    public void setRooms(List<LobbyBoard> boards) {
        float density = getResources().getDisplayMetrics().density;
        ShapeAppearanceModel shape = ShapeAppearanceModel.builder()
                .setAllCorners(CornerFamily.CUT, 10 * density).build();
        setBackground(surface(shape, getContext().getColor(R.color.bar_background)));
        findViewById(R.id.lobby_heading).setBackground(surface(shape, getContext().getColor(R.color.select_pending_invites)));

        ListView rooms = findViewById(R.id.lobby_rooms);
        rooms.setEmptyView(findViewById(R.id.lobby_empty));
        rooms.setAdapter(new ArrayAdapter<LobbyBoard>(getContext(), R.layout.item_open_game, boards) {
            @Override @NonNull
            public View getView(int position, View row, @NonNull ViewGroup parent) {
                if (row == null) {
                    row = LayoutInflater.from(getContext()).inflate(R.layout.item_open_game, parent, false);
                    row.setBackground(surface(shape, getContext().getColor(R.color.background)));
                    row.setForeground(new RippleDrawable(ColorStateList.valueOf(0x33000000), null,
                            surface(shape, Color.WHITE)));
                }
                LobbyBoard room = getItem(position);
                ((TextView) row.findViewById(R.id.room_host)).setText(room.members.isEmpty()
                        ? getContext().getString(R.string.chat_opponent) : room.members.get(0).name);
                ((TextView) row.findViewById(R.id.room_id)).setText(getContext().getString(R.string.lobby_game, room.sid));
                return row;
            }
        });
        findViewById(R.id.lobby_create).setVisibility(boards.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private static MaterialShapeDrawable surface(ShapeAppearanceModel shape, int color) {
        MaterialShapeDrawable background = new MaterialShapeDrawable(shape);
        background.setFillColor(ColorStateList.valueOf(color));
        return background;
    }
}
