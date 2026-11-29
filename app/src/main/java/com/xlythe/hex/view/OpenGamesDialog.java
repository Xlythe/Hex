package com.xlythe.hex.view;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.ListView;

import com.xlythe.hex.R;
import com.xlythe.hex.server.IgGameCenterModels.LobbyBoard;

import java.util.List;
import java.util.function.Consumer;

/** The orange Browse Games sector opens a room list with the same clipped edges. */
public final class OpenGamesDialog extends Dialog {
    public OpenGamesDialog(Activity activity, List<LobbyBoard> boards, Consumer<LobbyBoard> join,
            Runnable create, Runnable joinCode, Runnable signOut) {
        super(activity);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        setTitle(R.string.lobby_title);
        setContentView(R.layout.dialog_open_games);
        float density = activity.getResources().getDisplayMetrics().density;
        OpenGamesView panel = findViewById(R.id.lobby_panel);
        panel.setRooms(boards);
        ListView rooms = findViewById(R.id.lobby_rooms);
        rooms.setOnItemClickListener((parent, row, position, id) -> {
            dismiss();
            join.accept(boards.get(position));
        });
        findViewById(R.id.lobby_sign_out).setOnClickListener(v -> { dismiss(); signOut.run(); });
        findViewById(R.id.lobby_cancel).setOnClickListener(v -> dismiss());
        findViewById(R.id.join_code).setOnClickListener(v -> { dismiss(); joinCode.run(); });
        View createButton = findViewById(R.id.lobby_create);
        createButton.setOnClickListener(v -> { dismiss(); create.run(); });
        int available = activity.getWindow().getDecorView().getWidth();
        getWindow().setLayout(Math.min(Math.round(480 * density), available - Math.round(24 * density)),
                ViewGroup.LayoutParams.WRAP_CONTENT);
    }
}
