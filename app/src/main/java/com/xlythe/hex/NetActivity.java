package com.xlythe.hex;

import android.Manifest;
import android.graphics.Color;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.ScrollView;
import android.text.InputType;
import android.app.Dialog;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.core.app.ActivityCompat;

import com.google.android.gms.games.PlayGames;
import com.hex.core.PlayerObject;
import com.hex.core.PlayingEntity;
import com.hex.core.Timer;
import com.xlythe.hex.compat.Game;
import com.xlythe.hex.compat.GameOptions;
import com.xlythe.hex.server.GameChatStore;
import com.xlythe.hex.server.IgGameCenterModels;
import com.xlythe.hex.server.IgGameCenterModels.Event;
import com.xlythe.hex.view.GameChatView;
import com.xlythe.hex.server.IgGameCenterClient;
import com.xlythe.hex.server.IgGameCenterModels.BoardRef;
import com.xlythe.hex.server.IgGameCenterModels.HandlerResponse;
import com.xlythe.hex.server.IgGameCenterModels.LobbyBoard;
import com.xlythe.hex.view.OpenGamesDialog;
import com.xlythe.hex.server.IgGameCenterModels.Member;
import com.xlythe.hex.server.IgGameCenterModels.UserSession;
import com.xlythe.hex.server.IgGameCenterProtocol;
import com.xlythe.hex.server.OnlineGameService;
import com.xlythe.hex.server.OnlineNotificationState;
import com.xlythe.hex.server.OnlineNotifications;
import com.xlythe.hex.server.ServerAuthDialog;
import com.xlythe.hex.server.ServerCredentialStore;
import com.xlythe.hex.server.ServerCredentials;
import com.xlythe.hex.server.ServerNetworkPlayer;

import java.security.GeneralSecurityException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/** Activity-level account, lobby, matchmaking, and rematch orchestration. */
public abstract class NetActivity extends BaseGameActivity {
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ScheduledExecutorService serverExecutor =
            Executors.newSingleThreadScheduledExecutor(runnable -> {
                Thread thread = new Thread(runnable, "Hex-server-session");
                thread.setDaemon(true);
                return thread;
            });

    private IgGameCenterClient serverClient;
    private ServerCredentialStore credentialStore;
    private ScheduledFuture<?> roomPoll;
    private AlertDialog waitingDialog;
    private Dialog waitingChatDialog;
    private HandlerResponse waitingState;
    private TextView waitingSummary;

    private BoardRef waitingBoard;
    private UserSession waitingUser;
    private long waitingEventId;
    private ServerNetworkPlayer activeServerPlayer;
    private String chatOwnerUid;
    private String chatBoardSid;
    private final GameChatStore gameChatStore = new GameChatStore();
    private final List<Runnable> chatObservers = new ArrayList<>();
    private String localChatName = "";
    private boolean destroyed;
    private boolean foreground;

    public abstract void switchToGame(Game game);

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        credentialStore = new ServerCredentialStore(this);
        serverClient = IgGameCenterClient.production(getStableNetworkUid());
        OnlineNotifications.ensureChannel(this);
    }

    @Override
    protected void onStart() {
        super.onStart();
        foreground = true;
        OnlineNotificationState.foreground(this);
        OnlineGameService.setVisiblePlayer(activeServerPlayer);
        requestOnlineNotificationPermission();
    }

    @Override
    protected void onStop() {
        foreground = false;
        OnlineGameService.setVisiblePlayer(null);
        OnlineNotificationState.background(this);
        super.onStop();
    }

    private void notifyWhileBackgrounded(int id, String title, String message) {
        if (foreground || destroyed) return;
        OnlineNotifications.post(this, id, title, message);
    }

    private void requestOnlineNotificationPermission() {
        if (activeServerPlayer != null && Build.VERSION.SDK_INT >= 33
                && ActivityCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
                && !getPreferences(MODE_PRIVATE).getBoolean("notifications_requested", false)) {
            getPreferences(MODE_PRIVATE).edit().putBoolean("notifications_requested", true).apply();
            ActivityCompat.requestPermissions(this,
                    new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1001);
        }
    }

    @Override
    protected void onDestroy() {
        destroyed = true;
        cancelWaiting(false);
        if (activeServerPlayer != null) activeServerPlayer.quit();
        OnlineGameService.setVisiblePlayer(null);
        serverExecutor.shutdownNow();
        super.onDestroy();
    }

    @Override
    public void startQuickGame() {
        authenticate(user -> runBusy("Finding a game…", () -> {
            BoardRef board = serverClient.joinRandomBoard(user, null);
            HandlerResponse response = serverClient.handle(board, user, 0, null, null);
            prepareRoom(board, user, response);
        }));
    }

    @Override
    public void inviteFriends() {
        createRoom(true);
    }

    private void createRoom(boolean hidden) {
        authenticate(user -> runBusy("Creating game…", () -> {
            BoardRef board = serverClient.createBoard(user, "1", hidden);
            HandlerResponse response = serverClient.handle(board, user, 0, null, null);

            LinkedHashMap<String, String> setup = new LinkedHashMap<>();
            setup.put("boardSize", Integer.toString(Settings.getGridSize(this)));
            setup.put("timerTotal", Integer.toString(Settings.getTimeAmount(this) * 60));
            setup.put("timerInc", "0");
            setup.put("scored", "0");
            setup.put("private", hidden ? "1" : "0");
            response = serverClient.handle(
                    board,
                    user,
                    response.latestEventId(0),
                    "SETUP",
                    setup);
            prepareRoom(board, user, response);
        }));
    }

    /** The former inbox action now browses open igGameCenter Hex rooms. */
    @Override
    public void checkInvites() {
        authenticate(user -> runBusy("Loading games…", () -> {
            List<LobbyBoard> available = new ArrayList<>();
            for (LobbyBoard board : serverClient.fetchLobby(user)) {
                if (!board.hidden
                        && board.firstAvailablePlace() != null
                        && !"FINISHED".equalsIgnoreCase(board.status)) {
                    available.add(board);
                }
            }
            mainHandler.post(() -> showLobby(user, available));
        }));
    }

    @Override
    public void openAchievements() {
        if (!isSignedIn()) {
            signIn();
            return;
        }
        new AlertDialog.Builder(this).setTitle(R.string.play_achievements)
                .setItems(new String[]{getString(R.string.play_view), getString(R.string.play_sync)},
                        (dialog, which) -> {
                            if (which == 0) showGoogleAchievements();
                            else authenticate(user -> runBusy(getString(R.string.play_sync), () -> {
                                String clientId = serverClient.playGamesClientId();
                                mainHandler.post(() -> confirmPlaySync(user, clientId));
                            }));
                        }).show();
    }

    private void confirmPlaySync(UserSession user, String clientId) {
        if (destroyed || isFinishing()) return;
        new AlertDialog.Builder(this).setTitle(R.string.play_sync)
                .setMessage(getString(R.string.play_link_accounts, getPlayGamesPlayerName(), user.name))
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.play_sync, (dialog, which) ->
                        PlayGames.getGamesSignInClient(this).requestServerSideAccess(clientId, false, Collections.emptyList())
                                .addOnSuccessListener(this, result -> runBusy(getString(R.string.play_sync), () -> {
                                    serverClient.syncPlayGames(user, result.getAuthCode());
                                    mainHandler.post(() -> toast(getString(R.string.play_synced)));
                                }))
                                .addOnFailureListener(this, error -> toast(safeMessage(error)))).show();
    }

    private void showGoogleAchievements() {
        if (getAchievementsClient() != null) {
            getAchievementsClient().getAchievementsIntent().addOnSuccessListener(intent -> {
                startActivity(intent);
                applyOpenTransition(android.R.anim.fade_in, android.R.anim.fade_out);
            });
        }
    }

    public void signOutServerAccount() {
        if (chatBoardSid != null && chatOwnerUid != null) {
            OnlineNotifications.markChatRead(this, chatOwnerUid, chatBoardSid);
            chatBoardSid = null;
            chatOwnerUid = null;
        }
        credentialStore.clear();
        OnlineNotificationState.clear(this);
        OnlineGameService.stop(this);
        toast("Signed out of Xlythe Hex");
    }

    private void showLobby(UserSession user, List<LobbyBoard> boards) {
        if (destroyed) return;
        new OpenGamesDialog(this, boards, board -> joinLobbyBoard(user, board),
                () -> createRoom(false), () -> joinByCode(user), this::signOutServerAccount).show();
    }

    private void joinByCode(UserSession user) {
        EditText code = new EditText(this);
        code.setSingleLine();
        code.setHint(R.string.room_code);
        new AlertDialog.Builder(this).setTitle(R.string.join_code).setView(code)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.join_code, (dialog, which) -> {
                    BoardRef board = BoardRef.fromJoinCode(code.getText().toString());
                    if (board == null) {
                        toast(getString(R.string.room_invalid));
                        return;
                    }
                    enterRoom(user, board);
                }).show();
    }

    private void joinLobbyBoard(UserSession user, LobbyBoard lobbyBoard) {
        enterRoom(user, new BoardRef(lobbyBoard.sid, lobbyBoard.server));
    }

    private void enterRoom(UserSession user, BoardRef board) {
        runBusy("Joining game…", () -> {
            HandlerResponse response = serverClient.handle(board, user, 0, null, null);
            prepareRoom(board, user, response);
        });
    }

    private void prepareRoom(
            BoardRef board,
            UserSession user,
            HandlerResponse initial) throws Exception {
        HandlerResponse response = initial;
        long eventId = response.latestEventId(0);
        if ("0".equals(response.localPlace) || response.localPlace.isEmpty()) {
            String place = firstAvailablePlace(response.players);
            if (place == null) throw new IllegalStateException("This game is already full.");
            response = serverClient.command(board, user, eventId, "PLACE", "place", place);
            eventId = response.latestEventId(eventId);
        }
        HandlerResponse seated = response;
        mainHandler.post(() -> {
            if (destroyed) return;
            cancelWaiting(false);
            waitingBoard = board;
            waitingUser = user;
            waitingEventId = 0;
            gameChatStore.clear();
            showWaiting(board);
            applyWaitingResponse(board, user, initial);
            if (seated != initial) applyWaitingResponse(board, user, seated);
            scheduleRoomPoll();
        });
    }

    private LinearLayout roomColumn() {
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        int padding = Math.round(16 * getResources().getDisplayMetrics().density);
        column.setPadding(padding, 0, padding, 0);
        return column;
    }

    private void roomButton(LinearLayout column, int label, Runnable action) {
        Button button = new Button(this);
        button.setText(label);
        button.setOnClickListener(v -> action.run());
        column.addView(button);
    }

    private void showWaiting(BoardRef board) {
        LinearLayout panel = roomColumn();
        TextView code = new TextView(this);
        TextView label = new TextView(this);
        label.setText(R.string.room_code);
        panel.addView(label);
        code.setText(board.joinCode());
        code.setTextIsSelectable(true);
        panel.addView(code);
        waitingSummary = new TextView(this);
        panel.addView(waitingSummary);
        LinearLayout actions = new LinearLayout(this);
        panel.addView(actions);
        roomButton(actions, R.string.room_rules, this::editWaitingRules);
        roomButton(actions, R.string.room_color, this::pickWaitingColor);
        roomButton(actions, R.string.game_chat_button, this::openWaitingChat);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(panel);
        waitingDialog = new AlertDialog.Builder(this).setTitle(R.string.lobby_title).setView(scroll)
                .setNegativeButton(android.R.string.cancel, (d, w) -> cancelWaiting(true))
                .setPositiveButton(R.string.room_ready, null).setCancelable(false).show();
        waitingDialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            Member me = member(waitingState.players, waitingUser.uid);
            if (me == null) return;
            if ("OFFERSTART".equals(me.status)) waitingCommand("PLACE", Collections.singletonMap("place", me.place));
            else {
                String revision = waitingState.options == null ? "" : waitingState.options.rulesRevision;
                waitingCommand("START", revision == null || revision.isEmpty() ? Collections.emptyMap()
                        : Collections.singletonMap("rulesRevision", revision));
            }
        });
    }

    private void openWaitingChat() {
        Dialog dialog = new Dialog(this);
        dialog.setContentView(R.layout.drawer_game_chat);
        GameChatView chat = dialog.findViewById(R.id.chat_drawer);
        chat.setMessages(gameChatStore.snapshot());
        chat.setOnSendListener(message -> waitingCommand("MSG", Collections.singletonMap("message", message)));

        chat.findViewById(R.id.chat_close).setOnClickListener(v -> dialog.dismiss());
        waitingChatDialog = dialog;
        dialog.setOnDismissListener(d -> { if (waitingChatDialog == dialog) waitingChatDialog = null; });
        dialog.show();
        dialog.getWindow().setGravity(Gravity.END);
        int width = Math.round(352 * getResources().getDisplayMetrics().density);
        dialog.getWindow().setLayout(Math.min(width, getWindow().getDecorView().getWidth()), ViewGroup.LayoutParams.MATCH_PARENT);
    }

    private void pickWaitingColor() {
        if (waitingState == null || waitingState.options == null) return;
        int seat = parseTeam(waitingState.localPlace);
        String reserved = waitingState.options.seatColor(3 - seat);
        List<String> colors = IgGameCenterModels.GameOptions.COLORS;
        String[] names = getResources().getStringArray(R.array.room_color_names);
        List<String> available = new ArrayList<>();
        List<String> labels = new ArrayList<>();
        for (int i = 0; i < colors.size(); i++) {
            if (colors.get(i).equals(reserved)) continue;
            available.add(colors.get(i));
            labels.add(names[i]);
        }
        new AlertDialog.Builder(this).setTitle(R.string.room_color).setItems(labels.toArray(new String[0]),
                (dialog, which) -> waitingCommand("SETUP", Collections.singletonMap("color", available.get(which)))).show();
    }

    private EditText roomNumber(LinearLayout panel, int label, long value) {
        TextView name = new TextView(this);
        name.setText(label);
        panel.addView(name);
        EditText number = new EditText(this);
        number.setSingleLine();
        number.setInputType(InputType.TYPE_CLASS_NUMBER);
        number.setText(getString(R.string.room_number, value));
        panel.addView(number);
        return number;
    }

    private void editWaitingRules() {
        if (waitingState == null || waitingState.options == null) return;
        BoardRef board = waitingBoard;
        IgGameCenterModels.GameOptions options = waitingState.options;
        LinearLayout form = roomColumn();
        EditText size = roomNumber(form, R.string.room_size, options.boardSize);
        EditText clock = roomNumber(form, R.string.room_time, options.timerTotalSeconds);
        EditText increment = roomNumber(form, R.string.room_increment, options.timerIncrementSeconds);
        CheckBox rated = new CheckBox(this);
        rated.setText(R.string.room_rated);
        rated.setChecked(options.scored);
        form.addView(rated);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(form);
        new AlertDialog.Builder(this).setTitle(R.string.room_rules).setView(scroll)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(android.R.string.ok, (d,w) -> {
                    if (waitingBoard != board) return;
                    LinkedHashMap<String,String> changes = new LinkedHashMap<>();
                    if (!size.getText().toString().equals(getString(R.string.room_number, options.boardSize))) changes.put("boardSize", size.getText().toString());
                    if (!clock.getText().toString().equals(getString(R.string.room_number, options.timerTotalSeconds))) changes.put("timerTotal", clock.getText().toString());
                    if (!increment.getText().toString().equals(getString(R.string.room_number, options.timerIncrementSeconds))) changes.put("timerInc", increment.getText().toString());
                    if (rated.isChecked() != options.scored) changes.put("scored", rated.isChecked() ? "1" : "0");
                    if (!changes.isEmpty()) waitingCommand("SETUP", changes);
                }).show();
    }

    private void waitingCommand(String command, Map<String, String> params) {
        BoardRef board = waitingBoard;
        UserSession user = waitingUser;
        long cursor = waitingEventId;
        if (board == null || user == null) return;
        runBusy("", () -> {
            HandlerResponse response = serverClient.handle(board, user, cursor, command, params);
            mainHandler.post(() -> applyWaitingResponse(board, user, response));
        });
    }

    private void applyWaitingResponse(BoardRef board, UserSession user, HandlerResponse response) {
        if (waitingBoard != board || destroyed) return;
        waitingEventId = response.latestEventId(waitingEventId);
        waitingState = response;
        if ("FINISHED".equalsIgnoreCase(response.status)) {
            cancelWaiting(false);
            toast(getString(R.string.room_ended));
            return;
        }
        for (Event event : response.events) {
            boolean system = "OPTIONS".equals(event.type);
            if (!system && !"MSG".equals(event.type) || event.data.isEmpty()) continue;
            Member sender = member(response.players, event.uid);
            gameChatStore.receive("event:" + event.eid, system ? getString(R.string.room_rules)
                    : sender == null ? event.uid : sender.name, event.data, event.stamp * 1000L,
                    !system && event.uid.equals(user.uid));
        }
        if ("ACTIVE".equalsIgnoreCase(response.status)) {
            gameChatStore.markRead();
            launchGame(board, user, response);
            return;
        }
        if (waitingChatDialog != null) {
            GameChatView chat = waitingChatDialog.findViewById(R.id.chat_drawer);
            chat.setMessages(gameChatStore.snapshot());
        }
        StringBuilder summary = new StringBuilder();
        if (response.options != null) summary.append(response.options.boardSize).append(" × ").append(response.options.boardSize)
                .append(" · ").append(response.options.timerTotalSeconds).append("s + ").append(response.options.timerIncrementSeconds).append("s");
        String[] colorNames = getResources().getStringArray(R.array.room_color_names);
        for (Member player : response.players) {
            summary.append("\n").append(getString(R.string.room_state, player.name,
                    getString("OFFERSTART".equals(player.status) ? R.string.room_ready : R.string.room_wait)));
            if (response.options != null && ("1".equals(player.place) || "2".equals(player.place))) {
                String color = response.options.seatColor(parseTeam(player.place));
                summary.append(" · ").append(colorNames[IgGameCenterModels.GameOptions.COLORS.indexOf(color)]);
            }
        }
        waitingSummary.setText(summary);
        Member me = member(response.players, user.uid);
        waitingDialog.getButton(AlertDialog.BUTTON_POSITIVE).setText(me != null && "OFFERSTART".equals(me.status)
                ? R.string.room_unready : R.string.room_ready);
    }

    private void scheduleRoomPoll() {
        BoardRef board = waitingBoard;
        UserSession user = waitingUser;
        long cursor = waitingEventId;
        if (destroyed || board == null) return;
        roomPoll = serverExecutor.schedule(() -> {
            try {
                HandlerResponse response = serverClient.refresh(board, user, cursor);
                mainHandler.post(() -> {
                    applyWaitingResponse(board, user, response);
                    if (waitingBoard == board) scheduleRoomPoll();
                });
            } catch (Exception e) {
                mainHandler.post(() -> { if (waitingBoard == board) scheduleRoomPoll(); });
            }
        }, IgGameCenterProtocol.POLL_INTERVAL_MS, TimeUnit.MILLISECONDS);
    }

    private void launchGame(BoardRef board, UserSession user, HandlerResponse response) {
        if (destroyed) return;
        cancelWaiting(false);
        Member local = member(response.players, user.uid);
        Member remote = opponent(response.players, user.uid);
        if (local == null || remote == null) {
            toast("The server did not return both players.");
            return;
        }

        int localTeam = parseTeam(local.place);
        int remoteTeam = parseTeam(remote.place);
        int boardSize = response.options == null
                ? Settings.getGridSize(this)
                : response.options.boardSize;
        PlayingEntity localPlayer = new PlayerObject(localTeam);
        // A host may move between the guest's Ready tap and the next room refresh.
        // Let the game consume those events instead of advancing its cursor past them.
        long gameCursor = response.latestEventId(waitingEventId);
        for (Event event : response.events) {
            if ("ACTIVE".equals(event.type)) gameCursor = Math.min(gameCursor, event.eid);
            if ("MOVE".equals(event.type)) gameCursor = Math.min(gameCursor, event.eid - 1);
        }
        ServerNetworkPlayer remotePlayer = new ServerNetworkPlayer(
                remoteTeam,
                serverClient,
                user,
                board,
                remote.uid,
                boardSize,
                gameCursor,
                serverPlayerListener(user, board),
                serverExecutor);
        activeServerPlayer = remotePlayer;
        chatBoardSid = board.sid;
        chatOwnerUid = user.uid;
        OnlineNotificationState.remember(this, board, user,
                response.latestEventId(waitingEventId));
        if (foreground) OnlineNotificationState.foreground(this);
        if (foreground) OnlineGameService.setVisiblePlayer(remotePlayer);
        try {
            OnlineGameService.start(this);
        } catch (RuntimeException error) {
            // The 15-second player poll and periodic background check remain available.
            Log.w("HexOnlineStream", "Live service unavailable", error);
        }
        localChatName = local.name;
        notifyChatObservers();

        localPlayer.setName(local.name);
        remotePlayer.setName(remote.name);
        int firstColor = Color.parseColor(response.options == null ? IgGameCenterModels.GameOptions.COLORS.get(0) : response.options.seatColor(1));
        int secondColor = Color.parseColor(response.options == null ? IgGameCenterModels.GameOptions.COLORS.get(1) : response.options.seatColor(2));
        localPlayer.setColor(localTeam == 1 ? firstColor : secondColor);
        remotePlayer.setColor(remoteTeam == 1 ? firstColor : secondColor);

        GameOptions.Builder options = new GameOptions.Builder()
                .setGridSize(boardSize)
                .setSwapEnabled(true); // The online service enables the pie rule for both seats.
        if (response.options != null && response.options.timerTotalSeconds > 0) {
            long minutes = Math.max(1, (response.options.timerTotalSeconds + 59) / 60);
            options.setTimer(new Timer(
                    minutes,
                    response.options.timerIncrementSeconds,
                    response.options.timerIncrementSeconds > 0
                            ? Timer.PER_MOVE
                            : Timer.ENTIRE_MATCH));
        } else {
            options.setNoTimer();
        }

        Game game = localTeam == 1
                ? new Game(options.build(), localPlayer, remotePlayer)
                : new Game(options.build(), remotePlayer, localPlayer);
        switchToGame(game);
        if (foreground) requestOnlineNotificationPermission();
        else if (response.localActive) notifyWhileBackgrounded(1001, "Your turn in Hex", "Your game has started.");
    }

    private ServerNetworkPlayer.Listener serverPlayerListener(UserSession user, BoardRef board) {
        return new ServerNetworkPlayer.Listener() {
            @Override
            public void onLastEventId(long eventId) {
                if (foreground) OnlineNotificationState.advance(NetActivity.this, board.sid, eventId);
            }
            @Override
            public void onLocalTurn() {
                mainHandler.post(() -> {
                    if (!OnlineGameService.isRunning()) notifyWhileBackgrounded(
                            1001, "Your turn in Hex", "Your opponent has moved.");
                });
            }
            @Override
            public void onGameFinished() {
                mainHandler.post(() -> {
                    OnlineGameService.stop(NetActivity.this);
                    OnlineNotificationState.clear(NetActivity.this);
                });
            }
            @Override
            public void onNetworkError(String message) {
                if (!message.isEmpty()) mainHandler.post(() -> toast(message));
            }

            @Override
            public void onRestartCreated(BoardRef board) {
                joinRematch(user, board);
            }

            @Override
            public void onRestartOffered(BoardRef board) {
                mainHandler.post(() -> new AlertDialog.Builder(NetActivity.this)
                        .setTitle("Rematch")
                        .setMessage("Your opponent requested another game.")
                        .setPositiveButton("Join", (dialog, which) -> joinRematch(user, board))
                        .setNegativeButton("Decline", null)
                        .show());
            }

            @Override
            public void onUndoRequested(int moveIndex) {
                mainHandler.post(() -> new AlertDialog.Builder(NetActivity.this)
                        .setTitle("Undo Request")
                        .setMessage("Your opponent would like to undo the last move.")
                        .setPositiveButton("Accept", (dialog, which) -> {
                            if (activeServerPlayer != null) {
                                activeServerPlayer.respondToUndo(true);
                            }
                        })
                        .setNegativeButton("Decline", (dialog, which) -> {
                            if (activeServerPlayer != null) {
                                activeServerPlayer.respondToUndo(false);
                            }
                        })
                        .setCancelable(false)
                        .show());
            }

            @Override
            public void onUndoCompleted(int moveIndex) {
                mainHandler.post(() -> {
                    if (NetActivity.this instanceof MainActivity) {
                        ((MainActivity) NetActivity.this).applyServerUndo();
                    }
                });
            }

            @Override
            public void onChatMessage(
                    long eventId,
                    String sender,
                    String message,
                    long timestampSeconds,
                    boolean ownMessage) {
                mainHandler.post(() -> {
                    gameChatStore.receive(
                            "event:" + eventId,
                            sender,
                            message,
                            timestampSeconds > 0
                                    ? timestampSeconds * 1000L
                                    : System.currentTimeMillis(),
                            ownMessage);
                    notifyChatObservers();
                    if (!ownMessage && !OnlineGameService.isRunning() && !foreground) {
                        OnlineNotifications.postChat(NetActivity.this, user.uid, board.sid, eventId,
                                sender, message, timestampSeconds);
                    }
                });
            }

            @Override
            public void onChatDelivery(String localId, boolean delivered) {
                mainHandler.post(() -> {
                    if (delivered) gameChatStore.markDelivered(localId);
                    else gameChatStore.markFailed(localId);
                    notifyChatObservers();
                });
            }
        };
    }

    public GameChatStore getGameChatStore() {
        return gameChatStore;
    }

    public void sendGameChatMessage(String message) {
        String normalized = message == null ? "" : message.trim();
        if (normalized.isEmpty()
                || normalized.length() > GameChatStore.MAX_MESSAGE_LENGTH
                || activeServerPlayer == null) {
            return;
        }
        String localId = "local:" + UUID.randomUUID();
        gameChatStore.addOutgoing(
                localId, localChatName, normalized, System.currentTimeMillis());
        notifyChatObservers();
        activeServerPlayer.sendChatMessage(localId, normalized);
    }

    public void addChatObserver(Runnable observer) {
        if (!chatObservers.contains(observer)) chatObservers.add(observer);
    }

    public void removeChatObserver(Runnable observer) {
        chatObservers.remove(observer);
    }

    public void markChatRead() {
        if (chatBoardSid != null && chatOwnerUid != null) {
            OnlineNotifications.markChatRead(this, chatOwnerUid, chatBoardSid);
        }
        gameChatStore.markRead();
        notifyChatObservers();
    }

    private void notifyChatObservers() {
        for (Runnable observer : new ArrayList<>(chatObservers)) observer.run();
    }

    private void joinRematch(UserSession user, BoardRef board) {
        runBusy("Joining rematch…", () -> {
            HandlerResponse response = serverClient.handle(board, user, 0, null, null);
            prepareRoom(board, user, response);
        });
    }

    private void cancelWaiting(boolean leaveBoard) {
        if (waitingChatDialog != null) waitingChatDialog.dismiss();
        waitingState = null;
        ScheduledFuture<?> poll = roomPoll;
        roomPoll = null;
        if (poll != null) poll.cancel(true);
        if (waitingDialog != null) {
            waitingDialog.dismiss();
            waitingDialog = null;
        }
        BoardRef board = waitingBoard;
        UserSession user = waitingUser;
        long eventId = waitingEventId;
        waitingBoard = null;
        waitingUser = null;
        if (leaveBoard && board != null && user != null && !serverExecutor.isShutdown()) {
            serverExecutor.execute(() -> {
                try {
                    serverClient.command(board, user, eventId, "LEAVE");
                } catch (Exception ignored) {
                    // The local room is already closed; there is nothing useful to retry.
                }
            });
        }
    }

    private void authenticate(SessionAction action) {
        ServerCredentials saved = credentialStore.load();
        if (saved == null) {
            showAuth(action);
            return;
        }
        toast("Signing in…");
        serverExecutor.execute(() -> {
            try {
                UserSession session =
                        serverClient.loginWithDigest(saved.username, saved.passwordDigest);
                remember(new ServerCredentials(saved.username, saved.passwordDigest, session));
                action.run(session);
            } catch (Exception e) {
                mainHandler.post(() -> {
                    toast(safeMessage(e));
                    showAuth(action);
                });
            }
        });
    }

    private void showAuth(SessionAction action) {
        ServerAuthDialog.showSignIn(this, new ServerAuthDialog.Listener() {
            @Override
            public void onSignIn(String username, String plaintextPassword) {
                String digest = IgGameCenterProtocol.md5(plaintextPassword);
                runAuthAction("Signing in…", action, () -> {
                    UserSession session = serverClient.loginWithDigest(username, digest);
                    remember(new ServerCredentials(username, digest, session));
                    action.run(session);
                });
            }

            @Override
            public void onSignUp(String username, String plaintextPassword, String email) {
                String digest = IgGameCenterProtocol.md5(plaintextPassword);
                runAuthAction("Creating account…", action, () -> {
                    serverClient.register(username, plaintextPassword, email);
                    UserSession session = serverClient.loginWithDigest(username, digest);
                    remember(new ServerCredentials(username, digest, session));
                    action.run(session);
                });
            }
        });
    }

    private void runAuthAction(
            String message,
            SessionAction retryAction,
            NetworkAction action) {
        if (destroyed || serverExecutor.isShutdown()) return;
        toast(message);
        serverExecutor.execute(() -> {
            try {
                action.run();
            } catch (Exception e) {
                mainHandler.post(() -> {
                    toast(safeMessage(e));
                    showAuth(retryAction);
                });
            }
        });
    }

    private void remember(ServerCredentials credentials) {
        try {
            credentialStore.save(credentials);
        } catch (GeneralSecurityException e) {
            mainHandler.post(() -> toast(
                    "Signed in, but this device could not securely remember the account."));
        }
    }

    private void runBusy(String message, NetworkAction action) {
        if (destroyed || serverExecutor.isShutdown()) return;
        if (!message.isEmpty()) mainHandler.post(() -> toast(message));
        serverExecutor.execute(() -> {
            try {
                action.run();
            } catch (Exception e) {
                mainHandler.post(() -> {
                    if (destroyed || isFinishing()) return;
                    new AlertDialog.Builder(this).setTitle(R.string.online_unavailable)
                            .setMessage(safeMessage(e))
                            .setPositiveButton(android.R.string.ok, null)
                            .show();
                });
            }
        });
    }

    private String getStableNetworkUid() {
        SharedPreferences prefs =
                getSharedPreferences("iggamecenter_device", MODE_PRIVATE);
        String generated = prefs.getString("network_uid", null);
        if (generated == null) {
            generated = UUID.randomUUID().toString();
            prefs.edit().putString("network_uid", generated).apply();
        }
        return generated;
    }

    private static String firstAvailablePlace(List<Member> players) {
        boolean first = false;
        boolean second = false;
        for (Member player : players) {
            first |= "1".equals(player.place);
            second |= "2".equals(player.place);
        }
        if (!first) return "1";
        if (!second) return "2";
        return null;
    }

    private static Member member(List<Member> players, String uid) {
        for (Member player : players) if (uid.equals(player.uid)) return player;
        return null;
    }

    private static Member opponent(List<Member> players, String uid) {
        for (Member player : players) {
            if (!uid.equals(player.uid)
                    && ("1".equals(player.place) || "2".equals(player.place))) return player;
        }
        return null;
    }

    private static int parseTeam(String place) {
        if ("1".equals(place)) return 1;
        if ("2".equals(place)) return 2;
        throw new IllegalStateException("The server returned an invalid player seat.");
    }

    private static String safeMessage(Exception error) {
        String message = error.getMessage();
        return message == null || message.trim().isEmpty()
                ? "Could not connect to the game server."
                : message;
    }

    private void toast(String message) {
        if (!destroyed) Toast.makeText(this, message, Toast.LENGTH_LONG).show();
    }

    private interface SessionAction {
        void run(UserSession user) throws Exception;
    }

    private interface NetworkAction {
        void run() throws Exception;
    }
}
