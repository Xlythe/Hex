package com.xlythe.hex;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationManager;
import android.app.RemoteInput;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.SystemClock;
import android.service.notification.StatusBarNotification;

import androidx.test.core.app.ActivityScenario;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.rule.GrantPermissionRule;

import com.xlythe.hex.server.IgGameCenterClient;
import com.xlythe.hex.server.IgGameCenterModels.BoardRef;
import com.xlythe.hex.server.IgGameCenterModels.HandlerResponse;
import com.xlythe.hex.server.IgGameCenterModels.LobbyBoard;
import com.xlythe.hex.server.IgGameCenterModels.UserSession;
import com.xlythe.hex.server.IgGameCenterProtocol;
import com.xlythe.hex.server.OnlineGameService;
import com.xlythe.hex.server.OnlineNotificationState;
import com.xlythe.hex.server.ServerCredentialStore;
import com.xlythe.hex.server.ServerCredentials;

import org.junit.Assume;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.LinkedHashMap;
import java.util.UUID;
import java.util.concurrent.Callable;

/** Device-level POST/XML smoke test against the live mirror. */
@RunWith(AndroidJUnit4.class)
public final class LiveMirrorInstrumentedTest {
    @Rule public GrantPermissionRule notifications = GrantPermissionRule.grant(
            Manifest.permission.POST_NOTIFICATIONS);

    @Test
    public void twoAndroidClientsCanPlayAndChat() throws Exception {
        String suffix = Long.toString(System.currentTimeMillis(), 36);
        IgGameCenterClient first = IgGameCenterClient.production("device-first-" + suffix);
        IgGameCenterClient second = IgGameCenterClient.production("device-second-" + suffix);
        String password = UUID.randomUUID().toString();
        String firstName = "AndroidA" + suffix;
        String secondName = "AndroidB" + suffix;
        first.register(firstName, password, null);
        second.register(secondName, password, null);
        UserSession alice = first.login(firstName, password);
        UserSession bob = second.login(secondName, password);

        BoardRef board = first.createBoard(alice, "1");
        assertFalse(board.sid.isEmpty());
        LinkedHashMap<String, String> setup = new LinkedHashMap<>();
        setup.put("boardSize", "11");
        first.handle(board, alice, 0, "SETUP", setup);
        assertTrue(second.fetchLobby(bob).stream().anyMatch(room -> board.sid.equals(room.sid)));
        second.handle(board, bob, 0, null, null);
        second.command(board, bob, 0, "PLACE", "place", "2");
        first.command(board, alice, 0, "START");
        HandlerResponse started = second.command(board, bob, 0, "START");
        assertEquals("ACTIVE", started.status);
        assertFalse(started.localActive);

        first.command(board, alice, 0, "MOVE", "move", "A1");
        HandlerResponse seen = second.refresh(board, bob, 0);
        assertEquals('1', seen.board.charAt(0));
        assertTrue(seen.localActive);
        second.command(board, bob, seen.latestEventId(0), "MSG", "message", "Android chat");
        assertTrue(first.refresh(board, alice, 0).events.stream()
                .anyMatch(event -> "MSG".equals(event.type) && "Android chat".equals(event.data)));
        first.command(board, alice, 0, "END", "type", "GIVEUP");
    }

    /** Browser companion for the opt-in mixed-client Playwright test. */
    @Test
    public void playWithBrowserHost() throws Exception {
        String host = InstrumentationRegistry.getArguments().getString("hexHost");
        Assume.assumeNotNull(host);
        String suffix = Long.toString(System.currentTimeMillis(), 36);
        String name = "Mobile" + suffix;
        String password = UUID.randomUUID().toString();
        IgGameCenterClient client = IgGameCenterClient.production("crossplay-" + suffix);
        client.register(name, password, null);
        UserSession user = client.login(name, password);
        LobbyBoard room = client.fetchLobby(user).stream()
                .filter(r -> r.members.stream().anyMatch(m -> host.equals(m.name) && r.ownerUid.equals(m.uid)))
                .findFirst().orElseThrow(() -> new AssertionError("Missing browser host"));
        BoardRef board = new BoardRef(room.sid, room.server);
        client.handle(board, user, 0, null, null);
        client.command(board, user, 0, "PLACE", "place", "2");
        try {
            HandlerResponse colors = client.command(board, user, 0, "SETUP", "color", "#93b53d");
            assertEquals("#e3bd00", colors.options.seatColor(1));
            assertEquals("#93b53d", colors.options.seatColor(2));
            client.command(board, user, 0, "START", "rulesRevision", colors.options.rulesRevision);
            assertTrue(await(() -> client.refresh(board, user, 0).board.charAt(0) == '1', 45000));
            client.command(board, user, 0, "MOVE", "move", "B1");
            client.command(board, user, 0, "MSG", "message", "Hello from Android");
            assertTrue(await(() -> client.refresh(board, user, 0).events.stream()
                    .anyMatch(e -> "MSG".equals(e.type) && "Hello from browser".equals(e.data)), 45000));
        } finally {
            client.command(board, user, 0, "LEAVE");
        }
    }

    @Test
    public void backgroundStreamDeliversChatAndInlineReply() throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        String suffix = Long.toString(System.currentTimeMillis(), 36);
        String password = UUID.randomUUID().toString();
        IgGameCenterClient first = IgGameCenterClient.production("live-first-" + suffix);
        IgGameCenterClient second = IgGameCenterClient.production("live-second-" + suffix);
        String firstName = "StreamA" + suffix;
        String secondName = "StreamB" + suffix;
        first.register(firstName, password, null);
        second.register(secondName, password, null);
        UserSession alice = first.login(firstName, password);
        UserSession bob = second.login(secondName, password);
        BoardRef board = first.createBoard(alice, "1");
        second.handle(board, bob, 0, null, null);
        second.command(board, bob, 0, "PLACE", "place", "2");
        first.command(board, alice, 0, "START");
        HandlerResponse started = second.command(board, bob, 0, "START");
        long cursor = started.latestEventId(0);
        new ServerCredentialStore(context).save(new ServerCredentials(
                secondName, IgGameCenterProtocol.md5(password), bob));
        OnlineNotificationState.remember(context, board, bob, cursor);
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        try {
            try (ActivityScenario<MainActivity> activity = ActivityScenario.launch(MainActivity.class)) {
                activity.onActivity(OnlineGameService::start);
                assertTrue(await(() -> OnlineGameService.isRunning(), 5000));
            }
            OnlineNotificationState.background(context);
            first.command(board, alice, 0, "MOVE", "move", "A1");
            assertTrue("The live stream did not post a turn within five seconds",
                    await(() -> findNotification(manager, 1001) != null, 5000));
            first.command(board, alice, 0, "MSG", "message", "Live background message");
            assertTrue("The live stream did not post a message within five seconds",
                    await(() -> findNotification(manager, 1002) != null, 5000));
            Notification message = findNotification(manager, 1002);
            assertEquals("Live background message",
                    message.extras.getCharSequence(Notification.EXTRA_TEXT).toString());
            assertTrue(message.actions != null && message.actions.length > 0);
            assertTrue(message.actions[0].getRemoteInputs() != null);

            Intent reply = new Intent();
            Bundle text = new Bundle();
            text.putCharSequence("reply", "Inline Android reply");
            RemoteInput.addResultsToIntent(
                    message.actions[0].getRemoteInputs(), reply, text);
            message.actions[0].actionIntent.send(context, 0, reply);
            assertTrue("The inline reply did not reach the opponent",
                    await(() -> {
                        try {
                            return first.refresh(board, alice, 0).events.stream().anyMatch(
                                    event -> "MSG".equals(event.type)
                                            && "Inline Android reply".equals(event.data));
                        } catch (Exception ignored) { return false; }
                    }, 10000));
        } finally {
            OnlineGameService.stop(context);
            OnlineNotificationState.clear(context);
            new ServerCredentialStore(context).clear();
            manager.cancel(1002);
            manager.cancel(1001);
        }
    }

    private static Notification findNotification(NotificationManager manager, int id) {
        for (StatusBarNotification notification : manager.getActiveNotifications()) {
            if (notification.getId() == id) return notification.getNotification();
        }
        return null;
    }

    private static boolean await(Callable<Boolean> check, long timeoutMs)
            throws Exception {
        long deadline = SystemClock.elapsedRealtime() + timeoutMs;
        while (SystemClock.elapsedRealtime() < deadline) {
            if (check.call()) return true;
            SystemClock.sleep(100);
        }
        return check.call();
    }
}
