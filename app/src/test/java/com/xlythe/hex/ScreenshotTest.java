package com.xlythe.hex;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;
import androidx.drawerlayout.widget.DrawerLayout;
import androidx.preference.PreferenceGroupAdapter;
import androidx.preference.PreferenceManager;
import androidx.preference.PreferenceScreen;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import app.cash.paparazzi.DeviceConfig;
import app.cash.paparazzi.EnvironmentKt;
import app.cash.paparazzi.Paparazzi;

import com.hex.core.GameAction;
import com.hex.core.PlayerObject;
import com.hex.core.Point;
import com.hex.core.Timer;
import com.xlythe.hex.compat.Game;
import com.xlythe.hex.server.GameChatMessage;
import com.xlythe.hex.server.IgGameCenterModels.LobbyBoard;
import com.xlythe.hex.server.IgGameCenterModels.Member;
import com.xlythe.hex.view.BoardView;
import com.xlythe.hex.view.GameBoardLayout;
import com.xlythe.hex.view.GameChatView;
import com.xlythe.hex.view.HexDialogView;
import com.xlythe.hex.view.HexagonLayout;
import com.xlythe.hex.view.OpenGamesView;
import com.xlythe.hex.view.SelectorLayout;

import org.junit.Rule;
import org.junit.Test;

import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.Collections;

/**
 * Golden-image coverage for every XML-backed screen in the application.
 *
 * <p>The fixed landscape Pixel 5 configuration matches the orientation contract
 * used by the real application. Programmatic dialogs are covered by their content
 * layouts; interaction behavior remains in the regular JVM tests.</p>
 */
public class ScreenshotTest {
    @Rule
    public final Paparazzi paparazzi;

    public ScreenshotTest() {
        this(TestDeviceConfigs.PHONE_LANDSCAPE);
    }

    protected ScreenshotTest(DeviceConfig deviceConfig) {
        paparazzi = new Paparazzi(EnvironmentKt.detectEnvironment(), deviceConfig);
    }

    @Test
    public void mainMenu() {
        View view = inflate(R.layout.fragment_main);
        HexagonLayout menu = view.findViewById(R.id.hexagonButtons);
        menu.setText(R.string.app_name);
        configure(menu.getButtons()[0], R.string.main_button_settings,
                R.color.main_settings, R.drawable.settings);
        configure(menu.getButtons()[1], R.string.main_button_donate,
                R.color.main_donate, R.drawable.store);
        configure(menu.getButtons()[2], R.string.main_button_history,
                R.color.main_history, R.drawable.history);
        configure(menu.getButtons()[3], R.string.main_button_instructions,
                R.color.main_instructions, R.drawable.howtoplay);
        configure(menu.getButtons()[4], R.string.main_button_achievements,
                R.color.main_achievements, R.drawable.achievements);
        configure(menu.getButtons()[5], R.string.main_button_play,
                R.color.main_play, R.drawable.play);
        TextView title = view.findViewById(R.id.title);
        title.setText(paparazzi.getContext().getString(R.string.main_title, "Player 1"));
        snapshot(view);
    }

    @Test
    public void mainMenuCarouselRotatesWhenSwiped() throws ReflectiveOperationException {
        View view = inflate(R.layout.fragment_main);
        HexagonLayout menu = view.findViewById(R.id.hexagonButtons);
        menu.setText(R.string.app_name);
        for (int index = 0; index < menu.getButtons().length; index++) {
            configure(menu.getButtons()[index], R.string.main_button_play,
                    R.color.main_play, R.drawable.play);
        }
        snapshot(view, "carousel_before_swipe");

        float originalRotation = rotationOf(menu);
        long downTime = 1_000L;
        dispatch(menu, downTime, downTime, MotionEvent.ACTION_DOWN,
                menu.getWidth() * 0.75f, menu.getHeight() * 0.25f);
        dispatch(menu, downTime, downTime + 16L, MotionEvent.ACTION_MOVE,
                menu.getWidth() * 0.55f, menu.getHeight() * 0.08f);

        assertTrue("The menu should follow the finger around its center",
                rotationOf(menu) < originalRotation);
    }

    @Test
    public void mainMenuCenterTouchDoesNotSpinOrActivateASection() throws ReflectiveOperationException {
        View view = inflate(R.layout.fragment_main);
        HexagonLayout menu = view.findViewById(R.id.hexagonButtons);
        menu.setText(R.string.app_name);
        for (int index = 0; index < menu.getButtons().length; index++) {
            configure(menu.getButtons()[index], R.string.main_button_play,
                    R.color.main_play, R.drawable.play);
        }
        snapshot(view, "carousel_center_touch");
        float rotation = rotationOf(menu);
        long downTime = 1_000L;
        Field centerField = HexagonLayout.class.getDeclaredField("center");
        centerField.setAccessible(true);
        Point center = (Point) centerField.get(menu);
        float centerX = center.x;
        float centerY = center.y;
        dispatch(menu, downTime, downTime, MotionEvent.ACTION_DOWN, centerX, centerY);
        dispatch(menu, downTime, downTime + 16L, MotionEvent.ACTION_MOVE, centerX + 1, centerY);
        dispatch(menu, downTime, downTime + 32L, MotionEvent.ACTION_UP, centerX + 1, centerY);
        assertEquals(rotation, rotationOf(menu), 0.01f);
    }

    @Test
    public void gameSelection() {
        View view = inflate(R.layout.fragment_game_selection);
        SelectorLayout selector = view.findViewById(R.id.buttons);
        configure(selector.getButtons()[0], R.string.game_selection_button_computer,
                R.color.select_computer);
        configure(selector.getButtons()[1], R.string.game_selection_button_pass,
                R.color.select_pass_to_play);
        configure(selector.getButtons()[2], R.string.game_selection_button_net,
                R.color.select_online);
        snapshot(view);
    }

    @Test
    public void instructions() {
        View view = inflate(R.layout.fragment_instructions);
        ((TextView) view.findViewById(R.id.title))
                .setText(R.string.main_button_instructions);
        snapshot(view);
    }

    @Test
    public void history() {
        ViewGroup history = (ViewGroup) inflate(R.layout.fragment_history);
        snapshot(history);
        assertReplayButtonContrast(history, R.id.import_first_replay);
    }

    @Test
    public void historyWithSavedReplay() {
        ViewGroup history = (ViewGroup) inflate(R.layout.fragment_history);
        GridView games = history.findViewById(R.id.games);
        games.setEmptyView(history.findViewById(R.id.empty_history));
        games.setAdapter(new ArrayAdapter<String>(games.getContext(), R.layout.view_history_item,
                R.id.title, new String[] {"Alice vs Bob"}) {
            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                View card = super.getView(position, convertView, parent);
                ((TextView) card.findViewById(R.id.date)).setText("Nov 28, 2026");
                card.setBackgroundResource(R.drawable.history_background_red);
                return card;
            }
        });
        history.findViewById(R.id.replay_actions).setVisibility(View.VISIBLE);
        snapshot(history);
        assertReplayButtonContrast(history, R.id.import_replay);
        assertReplayButtonContrast(history, R.id.export_replay);
    }

    private void assertReplayButtonContrast(ViewGroup history, int id) {
        Button button = history.findViewById(id);
        Rect bounds = new Rect(0, 0, button.getWidth(), button.getHeight());
        history.offsetDescendantRectToMyCoords(button, bounds);
        Bitmap rendered = Bitmap.createBitmap(history.getWidth(), history.getHeight(),
                Bitmap.Config.ARGB_8888);
        history.draw(new Canvas(rendered));
        // Sample the fill inside the leading padding, then the ink inside the text area.
        int surface = rendered.getPixel(bounds.left + button.getPaddingLeft() / 2, bounds.centerY());
        double contrast = 1;
        int top = bounds.top + button.getTotalPaddingTop();
        for (int y = top; y < top + button.getLayout().getHeight(); y++) {
            for (int x = bounds.left + button.getCompoundPaddingLeft();
                    x < bounds.right - button.getCompoundPaddingRight(); x++) {
                contrast = Math.max(contrast, ColorUtils.calculateContrast(rendered.getPixel(x, y), surface));
            }
        }
        rendered.recycle();
        assertTrue(button.getText() + " rendered contrast " + contrast + " must reach 4.5:1",
                contrast >= 4.5);
    }

    @Test
    public void onlineSelection() {
        View view = inflate(R.layout.fragment_online_selection);
        SelectorLayout selector = view.findViewById(R.id.buttons);
        configure(selector.getButtons()[0], R.string.online_selection_button_quick,
                R.color.select_quick_game);
        configure(selector.getButtons()[1], R.string.online_selection_button_invite,
                R.color.select_friends);
        configure(selector.getButtons()[2], R.string.online_selection_button_pending,
                R.color.select_pending_invites);
        snapshot(view);
    }

    @Test
    public void privateRoomCreated() {
        RoomDialogs dialog = RoomDialogs.waiting(roomContext(), true,
                "gc1:2748", () -> {}, () -> {}, () -> {}, () -> {});
        dialog.create();
        ((TextView) dialog.findViewById(R.id.room_summary)).setText("11 × 11 · 15:00 + 00:05\nAlex · Waiting · Red");
        snapshotDialog(dialog);
    }

    @Test
    public void editingRoomRules() {
        RoomDialogs dialog = RoomDialogs.rules(roomContext(),
                13, 1800, 10, true, (size, time, increment, rated) -> {});
        dialog.create();
        snapshotDialog(dialog);
    }

    @Test
    public void enteringInviteCode() {
        RoomDialogs dialog = RoomDialogs.join(roomContext(), code -> {});
        dialog.create();
        ((android.widget.EditText) dialog.findViewById(R.id.room_invite_code)).setText("gc1:2748");
        snapshotDialog(dialog);
    }

    private android.content.Context roomContext() {
        return new androidx.appcompat.view.ContextThemeWrapper(paparazzi.getContext(), R.style.LightTheme);
    }

    private void snapshotDialog(RoomDialogs dialog) {
        FrameLayout host = new FrameLayout(paparazzi.getContext());
        View menu = inflate(R.layout.fragment_online_selection);
        SelectorLayout selector = menu.findViewById(R.id.buttons);
        configure(selector.getButtons()[0], R.string.online_selection_button_quick, R.color.select_quick_game);
        configure(selector.getButtons()[1], R.string.online_selection_button_invite, R.color.select_friends);
        configure(selector.getButtons()[2], R.string.online_selection_button_pending, R.color.select_pending_invites);
        host.addView(menu);
        View scrim = new View(host.getContext());
        scrim.setBackgroundColor(0x8c000000);
        host.addView(scrim);
        View panel = dialog.panel;
        ((ViewGroup) panel.getParent()).removeView(panel);
        host.addView(panel, new FrameLayout.LayoutParams(RoomDialogs.panelWidth(host.getContext()), -2, Gravity.CENTER));
        snapshot(host);
    }

    @Test
    public void gameBoard() {
        snapshot(gameBoard(false));
    }

    @Test
    public void playerTwoTurn() {
        GameBoardLayout layout = (GameBoardLayout) inflate(R.layout.fragment_game);
        ScreenshotGame game = configureBoard(layout, true);
        BoardView board = layout.findViewById(R.id.board);
        board.setTitleText(layout.getResources().getString(R.string.game_turn_title));
        board.setActionText(layout.getResources().getString(R.string.game_turn_msg));
        board.setTimerText(layout.getResources().getString(R.string.game_timer_msg));
        game.openAt(new Point(4, 4));
        game.gameOptions.timer = new Timer(60, 0, Timer.ENTIRE_MATCH);
        game.getPlayer2().setTime(game.gameOptions.timer.totalTime);
        assertEquals(2, game.getCurrentPlayer().getTeam());
        snapshot(layout);
    }

    @Test
    public void onlineBoardLeavesRoomForChat() {
        GameBoardLayout layout = gameBoard(true);
        snapshot(layout);
        BoardView board = layout.findViewById(R.id.board);
        assertTrue(board.getHeight() > 0);
        assertEquals(layout.getHeight(), board.getHeight());
        assertEquals(layout.getWidth(), board.getWidth());
        View corner = layout.findViewById(R.id.chat_corner);
        float density = layout.getResources().getDisplayMetrics().density;
        assertEquals(Math.round(48 * density), corner.getWidth());
        assertEquals(corner.getWidth(), corner.getHeight());
        assertEquals(Math.round(6 * density), layout.getWidth() - corner.getRight());
        assertEquals(Math.round(6 * density), corner.getTop());

        // Probe the board directly, bypassing the overlaid button, to catch cells it could hide.
        int[] hits = {0};
        board.setOnCellClickListener((row, column) -> hits[0]++);
        tapBoard(board, board.getWidth() / 2, board.getHeight() / 2);
        assertEquals(1, hits[0]);
        for (View controls : new View[] {corner, layout.findViewById(R.id.game_actions)}) {
            for (int x = controls.getLeft(); x < controls.getRight(); x += 4) {
                for (int y = controls.getTop(); y < controls.getBottom(); y += 4) {
                    tapBoard(board, x, y);
                }
            }
        }
        assertEquals(1, hits[0]);
    }

    private void tapBoard(BoardView board, int x, int y) {
        dispatch(board, 0, 0, MotionEvent.ACTION_DOWN, x, y);
        dispatch(board, 0, 16, MotionEvent.ACTION_UP, x, y);
    }

    @Test
    public void openGames() {
        FrameLayout host = new FrameLayout(paparazzi.getContext());
        OpenGamesView panel = (OpenGamesView) inflate(R.layout.dialog_open_games);
        Member owner = new Member("1", "Blue", "1", "READY", false, false, 0, 0);
        panel.setRooms(Collections.singletonList(new LobbyBoard("42", "gc1", "WAIT", "1",
                false, Collections.singletonList(owner))));
        int width = Math.round(400 * host.getResources().getDisplayMetrics().density);
        host.addView(panel, new FrameLayout.LayoutParams(width, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        snapshot(host);
    }

    private GameBoardLayout gameBoard(boolean online) {
        GameBoardLayout view = (GameBoardLayout) inflate(R.layout.fragment_game);
        configureBoard(view, online);
        return view;
    }

    private static final class ScreenshotGame extends Game {
        ScreenshotGame(GameOptions options, PlayerObject first, PlayerObject second) {
            super(options, first, second);
        }

        void openAt(Point point) {
            assertTrue(GameAction.makeMove(getCurrentPlayer(), point, this));
            incrementCurrentPlayer();
        }
    }

    private ScreenshotGame configureBoard(GameBoardLayout view, boolean online) {
        view.setOnline(online);
        BoardView board = view.findViewById(R.id.board);
        PlayerObject player1 = new PlayerObject(1);
        player1.setName("Player 1");
        player1.setColor(ContextCompat.getColor(
                paparazzi.getContext(), R.color.main_settings));
        PlayerObject player2 = new PlayerObject(2);
        player2.setName("Player 2");
        player2.setColor(ContextCompat.getColor(
                paparazzi.getContext(), R.color.main_play));
        Game.GameOptions options = new Game.GameOptions();
        options.gridSize = 11;
        options.swap = true;
        options.timer = new Timer(0, 0, Timer.NO_TIMER);
        board.setTitleText("%s");
        board.setActionText("Your turn");
        board.setTimerText("Time left");
        ScreenshotGame game = new ScreenshotGame(options, player1, player2);
        board.setGame(game);
        return game;
    }

    @Test
    public void preferencesActivity() {
        View view = inflate(R.layout.preferences);
        TextView title = view.findViewById(R.id.title);
        title.setText(R.string.activity_title_preferences);

        PreferenceManager preferenceManager =
                new PreferenceManager(paparazzi.getContext());
        PreferenceScreen preferences = preferenceManager.inflateFromResource(
                paparazzi.getContext(), R.xml.preferences_general, null);
        preferences.findPreference(Settings.GAME_SIZE)
                .setSummary(paparazzi.getContext().getString(
                        R.string.preferences_summary_game_size, 11, 11));
        preferences.findPreference(Settings.DIFFICULTY)
                .setSummary(paparazzi.getContext().getResources()
                        .getStringArray(R.array.comDifficultyArray)[2]);

        RecyclerView list = new RecyclerView(paparazzi.getContext());
        list.setLayoutManager(new LinearLayoutManager(paparazzi.getContext()));
        list.setAdapter(new PreferenceGroupAdapter(preferences));
        FrameLayout content = view.findViewById(R.id.content);
        content.removeAllViews();
        content.addView(list, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        snapshot(view);
        list.scrollToPosition(list.getAdapter().getItemCount() - 1);
        snapshot(view, "bottom");
    }

    @Test
    public void timerPreferencesDialog() {
        snapshot(R.layout.preferences_timer);
    }

    @Test
    public void donationDialog() {
        HexDialogView dialog = new HexDialogView(paparazzi.getContext());
        configureDonation(dialog.getButtons()[0], R.drawable.donate_bronze_d,
                R.string.donate_bronze, R.string.donate_bronze_price,
                0.20f, 0.70f, 0.13f);
        configureDonation(dialog.getButtons()[1], R.drawable.donate_silver_d,
                R.string.donate_silver, R.string.donate_silver_price,
                0.77f, 0.65f, 0.14f);
        configureDonation(dialog.getButtons()[2], R.drawable.donate_gold_d,
                R.string.donate_gold, R.string.donate_gold_price,
                0.45f, 0.30f, 0.15f);
        dialog.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        // HexDialogView starts lifecycle-bound animators when Paparazzi attaches
        // it. Capture a fixed, fully-open frame instead of whichever animation
        // phase the host happens to render first.
        paparazzi.snapshot(dialog, null, 300_000_000L);
    }

    @Test
    public void gameChatDrawer() {
        DrawerLayout drawers = (DrawerLayout) inflate(R.layout.fragment_online_game);
        configureBoard(drawers.findViewById(R.id.game_content), true);
        GameChatView panel = drawers.findViewById(R.id.chat_drawer);
        panel.setMessages(Arrays.asList(
                new GameChatMessage("1", "Blue", "Going for the right edge?", 0, false, GameChatMessage.Delivery.SENT),
                new GameChatMessage("2", "Gold", "I'll try to connect here.", 60000, true, GameChatMessage.Delivery.SENT)));
        drawers.openDrawer(panel, false);
        TextView input = panel.findViewById(R.id.chat_input);
        input.setText("Your move!");
        snapshot(drawers);
        assertTrue(drawers.isDrawerOpen(panel));
        assertTrue(panel.getWidth() < drawers.getWidth());
        assertEquals(drawers.getWidth(), panel.getRight());
        assertEquals(drawers.getWidth(), drawers.findViewById(R.id.board).getWidth());
        StringBuilder sent = new StringBuilder();
        panel.setOnSendListener(sent::append);
        panel.findViewById(R.id.chat_send).performClick();
        assertEquals("Your move!", sent.toString());
        assertEquals("", input.getText().toString());
        assertFalse(panel.findViewById(R.id.chat_send).isEnabled());
    }

    private void snapshot(int layoutResource) {
        snapshot(inflate(layoutResource));
    }

    private View inflate(int layoutResource) {
        LayoutInflater inflater = LayoutInflater.from(paparazzi.getContext());
        FrameLayout parent = new FrameLayout(paparazzi.getContext());
        View view = inflater.inflate(layoutResource, parent, false);
        view.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        return view;
    }

    private void snapshot(View view) {
        paparazzi.snapshot(view);
    }

    private void snapshot(View view, String name) {
        paparazzi.snapshot(view, name);
    }

    private void dispatch(
            View view,
            long downTime,
            long eventTime,
            int action,
            float x,
            float y) {
        MotionEvent event = MotionEvent.obtain(
                downTime, eventTime, action, x, y, 0);
        try {
            view.dispatchTouchEvent(event);
        } finally {
            event.recycle();
        }
    }

    private float rotationOf(HexagonLayout menu)
            throws ReflectiveOperationException {
        Field rotation = HexagonLayout.class.getDeclaredField("mRotation");
        rotation.setAccessible(true);
        return rotation.getFloat(menu);
    }

    private void configure(
            SelectorLayout.Button button,
            int textResource,
            int colorResource) {
        button.setText(textResource);
        button.setColor(ContextCompat.getColor(paparazzi.getContext(), colorResource));
    }

    private void configure(
            HexagonLayout.Button button,
            int textResource,
            int colorResource,
            int drawableResource) {
        button.setText(textResource);
        button.setColor(ContextCompat.getColor(paparazzi.getContext(), colorResource));
        button.setDrawableResource(drawableResource);
    }

    private void configureDonation(
            HexDialogView.Button button,
            int imageResource,
            int textResource,
            int priceResource,
            float centerX,
            float centerY,
            float sideLength) {
        View card = inflate(R.layout.dialog_view_donate);
        ((ImageView) card.findViewById(R.id.image)).setImageResource(imageResource);
        ((TextView) card.findViewById(R.id.text)).setText(textResource);
        ((TextView) card.findViewById(R.id.price)).setText(priceResource);
        button.setView(card);
        button.setCenterXPercent(centerX);
        button.setCenterYPercent(centerY);
        button.setSideLengthPercent(sideLength);
    }
}
