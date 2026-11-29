package com.xlythe.hex.server;

import android.content.Context;

import java.util.ArrayList;
import java.util.List;

import androidx.annotation.NonNull;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import com.xlythe.hex.server.IgGameCenterModels.Event;
import com.xlythe.hex.server.IgGameCenterModels.HandlerResponse;
import com.xlythe.hex.server.IgGameCenterModels.Member;

/** Periodic fallback for turns and chat after Android stops the activity process. */
public final class OnlineNotificationWorker extends Worker {
    public OnlineNotificationWorker(@NonNull Context context,
                                    @NonNull WorkerParameters parameters) {
        super(context, parameters);
    }

    @NonNull
    @Override
    public Result doWork() {
        Context context = getApplicationContext();
        OnlineNotificationState.Snapshot state = OnlineNotificationState.read(context);
        if (state == null || !state.background) return Result.success();
        ServerCredentials credentials = new ServerCredentialStore(context).load();
        if (credentials == null || !credentials.session.uid.equals(state.uid)) return Result.success();

        try {
            HandlerResponse response = IgGameCenterClient.production("hex-background-check")
                    .refresh(state.board, credentials.session, state.cursor);
            Alerts alerts = alerts(response, state.uid, state.cursor);
            if (!OnlineNotificationState.finishPoll(context, state,
                    response.latestEventId(state.cursor))) return Result.success();
            alerts.post(context, state);
            if ("FINISHED".equalsIgnoreCase(response.status)) {
                OnlineNotificationState.clear(context);
            }
            return Result.success();
        } catch (Exception error) {
            return Result.retry();
        }
    }

    static Alerts alerts(HandlerResponse response, String localUid, long cursor) {
        boolean opponentMoved = false;
        List<Event> messages = new ArrayList<>();
        for (Event event : response.events) {
            if (event.eid <= cursor || localUid.equals(event.uid)) continue;
            if ("MOVE".equals(event.type)) opponentMoved = true;
            if ("MSG".equals(event.type) && event.data != null && !event.data.isEmpty()) messages.add(event);
        }
        return new Alerts(opponentMoved && response.localActive, messages, response.players);
    }

    static final class Alerts {
        final boolean turn;
        final List<Event> messages;
        private final List<Member> players;

        Alerts(boolean turn, List<Event> messages, List<Member> players) {
            this.turn = turn;
            this.messages = messages;
            this.players = players;
        }

        void post(Context context, OnlineNotificationState.Snapshot state) {
            if (turn) OnlineNotifications.post(context, 1001, "Your turn in Hex", "Your opponent has moved.");
            for (Event event : messages) {
                String sender = "";
                for (Member player : players) {
                    if (event.uid.equals(player.uid)) {
                        sender = player.name;
                        break;
                    }
                }
                OnlineNotifications.postChat(context, state.uid, state.board.sid, event.eid,
                        sender, event.data, event.stamp);
            }
        }
    }
}
