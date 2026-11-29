package com.xlythe.hex.legacy;

import android.app.AlertDialog;
import android.graphics.Color;
import android.view.View;
import android.widget.Button;
import android.os.Bundle;
import android.os.Handler;
import android.text.InputType;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.hex.core.GameAction;
import com.hex.core.PlayerObject;
import com.hex.core.Point;
import com.xlythe.hex.R;
import com.xlythe.hex.compat.Game;
import com.xlythe.hex.server.IgGameCenterClient;
import com.xlythe.hex.server.IgGameCenterModels.BoardRef;
import com.xlythe.hex.server.IgGameCenterModels.Event;
import com.xlythe.hex.server.IgGameCenterModels.HandlerResponse;
import com.xlythe.hex.server.IgGameCenterModels.Member;
import com.xlythe.hex.server.IgGameCenterModels.GameOptions;
import com.xlythe.hex.server.IgGameCenterModels.UserSession;
import com.xlythe.hex.server.IgGameCenterProtocol;
import com.xlythe.hex.view.BoardView;

import javax.net.ssl.SSLException;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Foreground matchmaking and chat using the same authenticated server as the modern clients. */
public final class LegacyOnlineActivity extends LegacyTextActivity {
    private final Handler ui = new Handler();
    private final ExecutorService network = Executors.newSingleThreadExecutor();
    private final StringBuilder messages = new StringBuilder();
    private IgGameCenterClient client;
    private UserSession user;
    private BoardRef room;
    private HandlerResponse position;
    private long eventId;
    private boolean foreground, busy, destroyed;
    private LinearLayout layout;
    private TextView status;
    private BoardView board;
    private LinearLayout waitingActions;
    private Button ready;
    private Game game;
    private final Runnable poll = () -> request(() -> update(client.refresh(room, user, eventId)));

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        String id = getPreferences(0).getString("device", null);
        if (id == null) {
            id = UUID.randomUUID().toString();
            getPreferences(0).edit().putString("device", id).commit();
        }
        client = LegacyServer.connect(id);
        screen();
        status.setText(text(R.string.account));
        EditText name = new EditText(this);
        name.setSingleLine(true);
        name.setHint(text(R.string.username));
        layout.addView(name);
        EditText password = new EditText(this);
        password.setSingleLine(true);
        password.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        password.setHint(text(R.string.password));
        layout.addView(password);
        LinearLayout actions = new LinearLayout(this);
        layout.addView(actions);
        LegacyActivity.addButton(actions, text(R.string.sign_in), () -> login(name, password, false));
        LegacyActivity.addButton(actions, text(R.string.create_account), () -> login(name, password, true));
    }

    private void login(EditText name, EditText password, boolean register) {
        String username = name.getText().toString().trim();
        String secret = password.getText().toString();
        if (username.length() == 0 || secret.length() == 0) {
            status.setText(text(R.string.credentials_required));
            return;
        }
        request(() -> {
            if (register) client.register(username, secret, null);
            UserSession account = client.login(username, secret);
            return () -> {
                user = account;
                password.setText("");
                screen();
                status.setText(text(R.string.signed_in_as, user.name));
                LegacyActivity.addButton(layout, text(R.string.find_game), () -> enter(false, false, null));
                LegacyActivity.addButton(layout, text(R.string.create_game), () -> enter(true, false, null));
                LegacyActivity.addButton(layout, text(R.string.private_room), () -> enter(true, true, null));
                LegacyActivity.addButton(layout, text(R.string.join_code), this::joinCode);
            };
        });
    }

    private void joinCode() {
        EditText code = new EditText(this);
        code.setSingleLine();
        new AlertDialog.Builder(this).setTitle(text(R.string.join_code)).setView(code)
                .setNegativeButton(android.R.string.cancel, null).setPositiveButton(android.R.string.ok, (d,w) -> {
                    BoardRef board = BoardRef.fromJoinCode(code.getText().toString());
                    if (board != null) enter(false, true, board);
                    else status.setText(text(R.string.invalid_code));
                }).show();
    }

    private void enter(boolean create, boolean hidden, BoardRef invite) {
        request(() -> {
            BoardRef next = invite != null ? invite : create ? client.createBoard(user, "1", hidden) : client.joinRandomBoard(user, null);
            HandlerResponse initial = client.handle(next, user, 0, null, null);
            boolean firstTaken = false;
            for (Member player : initial.players) if ("1".equals(player.place)) firstTaken = true;
            HandlerResponse seated = "0".equals(initial.localPlace)
                    ? client.command(next, user, initial.latestEventId(0), "PLACE", "place", firstTaken ? "2" : "1") : initial;
            return () -> {
                room = next;
                screen();
                board = new BoardView(this);
                layout.addView(board, new LinearLayout.LayoutParams(-1, 0, 1));
                LinearLayout controls = new LinearLayout(this);
                layout.addView(controls);
                LegacyActivity.addButton(controls, text(R.string.exit), this::onBackPressed);
                LegacyActivity.addButton(controls, text(R.string.swap_action), () -> sendMove("SWAP"));
                LegacyActivity.addButton(controls, text(R.string.chat), this::chat);
                waitingActions = new LinearLayout(this);
                layout.addView(waitingActions);
                ready = new Button(this);
                waitingActions.addView(ready);
                ready.setOnClickListener(v -> request(() -> update(isReady()
                        ? client.command(room, user, eventId, "PLACE", "place", position.localPlace)
                        : signalReady())));
                LegacyActivity.addButton(waitingActions, text(R.string.rules), this::chooseRule);
                LegacyActivity.addButton(waitingActions, text(R.string.room_color), this::pickColor);
                render(initial);
                if (seated != initial) render(seated);
            };
        });
    }

    private void chooseRule() {
        if (position == null || position.options == null) return;
        String[] labels = {text(R.string.board_size), text(R.string.room_time), text(R.string.room_inc), text(R.string.room_rated)};
        new AlertDialog.Builder(this).setTitle(text(R.string.rules)).setItems(labels, (dialog, selected) -> {
            if (selected == 0) {
                    String[] sizes = new String[17];
                    for (int i = 0; i < sizes.length; i++) sizes[i] = Integer.toString(i + 3);
                    new AlertDialog.Builder(this).setTitle(text(R.string.board_size)).setItems(sizes,
                            (d,w) -> setRule("boardSize", sizes[w])).show();
            } else if (selected == 3) {
                setRule("scored", position.options.scored ? "0" : "1");
            } else {
                EditText amount = new EditText(this);
                amount.setInputType(InputType.TYPE_CLASS_NUMBER);
                amount.setText(text(R.string.room_seconds_value, selected == 1 ? position.options.timerTotalSeconds : position.options.timerIncrementSeconds));
                new AlertDialog.Builder(this).setTitle(labels[selected]).setView(amount)
                        .setNegativeButton(android.R.string.cancel, null).setPositiveButton(android.R.string.ok,
                                (d,w) -> setRule(selected == 1 ? "timerTotal" : "timerInc", amount.getText().toString())).show();
            }
        }).show();
    }

    private HandlerResponse signalReady() throws Exception {
        String revision = position.options == null ? "" : position.options.rulesRevision;
        return revision == null || revision.length() == 0 ? client.command(room, user, eventId, "START")
                : client.command(room, user, eventId, "START", "rulesRevision", revision);
    }

    private boolean isReady() {
        for (Member player : position.players) if (player.uid.equals(user.uid)) return "OFFERSTART".equals(player.status);
        return false;
    }

    private void setRule(String key, String value) {
        request(() -> update(client.command(room, user, eventId, "SETUP", key, value)));
    }

    private void pickColor() {
        if (position.options == null) return;
        String reserved = position.opponentColor();
        List<String> colors = new ArrayList<>(GameOptions.COLORS);
        colors.remove(reserved);
        String[] paletteNames = getResources().getStringArray(R.array.room_color_names);
        String[] names = new String[colors.size()];
        for (int i = 0; i < colors.size(); i++) {
            names[i] = paletteNames[GameOptions.COLORS.indexOf(colors.get(i))];
        }
        new AlertDialog.Builder(this).setTitle(text(R.string.room_color)).setItems(names,
                (d,w) -> setRule("color", colors.get(w))).show();
    }

    private void screen() {
        layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        status = new TextView(this);
        status.setTextSize(18);
        layout.addView(status);
        setContentView(layout);
    }

    private Runnable update(HandlerResponse response) { return () -> render(response); }

    private void render(HandlerResponse response) {
        String cells = response.board;
        int size = response.options == null ? 11 : response.options.boardSize;
        if (size < 3 || size > 19 || cells == null || cells.length() != size * size || !cells.matches("[012]+")) {
            status.setText(text(R.string.invalid_board));
            return;
        }
        position = response;
        if (game == null || game.getGridSize() != size) {
            game = LegacyActivity.newGame(size, new PlayerObject(1), new PlayerObject(2));
            game.replayRunning = true;
            board.setGame(game);
            board.setOnCellClickListener((x, y) -> sendMove(IgGameCenterProtocol.encodeMove(new Point(x, y), size)));
        }
        if (response.options != null) {
            game.getPlayer1().setColor(Color.parseColor(response.options.seatColor(1)));
            game.getPlayer2().setColor(Color.parseColor(response.options.seatColor(2)));
        }
        waitingActions.setVisibility("INIT".equals(response.status) ? View.VISIBLE : View.GONE);
        ready.setText(text(isReady() ? R.string.unready : R.string.ready));
        for (int i = 0; i < cells.length(); i++)
            game.gamePieces[i / size][i % size].setTeam((byte) (cells.charAt(i) - '0'), game);
        for (Member member : response.players) {
            if ("1".equals(member.place)) game.getPlayer1().setName(member.name);
            if ("2".equals(member.place)) game.getPlayer2().setName(member.name);
        }
        for (Event event : response.events) {
            if (event.eid <= eventId || (!"MSG".equals(event.type) && !"OPTIONS".equals(event.type))) continue;
            String sender = event.uid;
            for (Member member : response.players) if (member.uid.equals(event.uid)) sender = member.name;
            if ("OPTIONS".equals(event.type)) sender = text(R.string.rules);
            messages.append(sender).append(": ").append(event.data).append('\n');
            while (messages.length() > 16384) messages.delete(0, messages.indexOf("\n") + 1);
        }
        eventId = response.latestEventId(eventId);
        if ("FINISHED".equals(response.status)) {
            if (!GameAction.checkWinPlayer(1, game)) GameAction.checkWinPlayer(2, game);
            status.setText(text(R.string.game_finished));
        } else if ("ACTIVE".equals(response.status)) {
            status.setText(response.localActive ? text(R.string.your_turn) : text(R.string.opponents_turn));
        } else {
            status.setText(text(R.string.waiting_with_code, room.joinCode()));
        }
        board.invalidate();
    }

    private void sendMove(String move) {
        if (position != null && position.localActive) {
            request(() -> update(client.command(room, user, eventId, "MOVE", "move", move)));
        }
    }

    private void chat() {
        EditText field = new EditText(this);
        field.setHint(text(R.string.message));
        new AlertDialog.Builder(this).setTitle(text(R.string.game_chat))
                .setMessage(messages.length() == 0 ? text(R.string.no_messages) : messages.toString())
                .setView(field).setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(text(R.string.send), (dialog, which) -> {
                    String text = field.getText().toString().trim();
                    if (text.length() > 0) request(() -> update(client.command(room, user, eventId, "MSG", "message", text)));
                }).show();
    }

    private interface Request { Runnable run() throws Exception; }

    private void request(Request action) {
        if (destroyed) return;
        if (busy) {
            Toast.makeText(this, text(R.string.request_busy), Toast.LENGTH_SHORT).show();
            return;
        }
        busy = true;
        ui.removeCallbacks(poll);
        network.execute(() -> {
            Runnable result;
            try {
                result = action.run();
            } catch (Exception error) {
                String message = (error.getCause() instanceof SSLException || (error.getCause() != null
                        && String.valueOf(error.getCause().getMessage()).contains("SSL handshake")))
                        ? text(R.string.tls_error)
                        : error.getMessage();
                result = () -> status.setText(message);
            }
            Runnable completed = result;
            ui.post(() -> {
                if (destroyed) return;
                busy = false;
                completed.run();
                schedulePoll();
            });
        });
    }

    private void schedulePoll() {
        ui.removeCallbacks(poll);
        if (foreground && room != null && (position == null || !"FINISHED".equals(position.status)))
            ui.postDelayed(poll, 3500);
    }

    @Override protected void onResume() { super.onResume(); foreground = true; schedulePoll(); }
    @Override protected void onPause() { foreground = false; ui.removeCallbacks(poll); super.onPause(); }

    @Override public void onBackPressed() {
        if (room == null || (position != null && "FINISHED".equals(position.status))) {
            super.onBackPressed();
            return;
        }
        new AlertDialog.Builder(this).setMessage(text(R.string.leave_game))
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(text(R.string.leave), (dialog, which) -> {
                    network.execute(() -> {
                        try { client.command(room, user, eventId, "LEAVE"); }
                        catch (Exception ignored) { /* The room also expires when disconnected. */ }
                    });
                    finish();
                }).show();
    }

    @Override protected void onDestroy() {
        destroyed = true;
        ui.removeCallbacksAndMessages(null);
        network.shutdown();
        super.onDestroy();
    }
}
