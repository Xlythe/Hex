package com.xlythe.hex.server;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Immutable response models used by both the Android UI and network player. */
public final class IgGameCenterModels {
    private IgGameCenterModels() {}

    public static final class ApiException extends Exception {
        public ApiException(String message) {
            super(message);
        }

        public ApiException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    public static final class UserSession {
        public final String uid;
        public final String name;
        public final String sessionId;

        public UserSession(String uid, String name, String sessionId) {
            this.uid = uid;
            this.name = name;
            this.sessionId = sessionId;
        }
    }

    public static final class RegisteredUser {
        public final String uid;
        public final String name;

        public RegisteredUser(String uid, String name) {
            this.uid = uid;
            this.name = name;
        }
    }

    public static final class BoardRef {
        public final String sid;
        public final String server;

        public String joinCode() {
            return server + ":" + sid;
        }

        public static BoardRef fromJoinCode(String code) {
            String[] parts = code.trim().split(":", -1);
            if (parts.length != 2 || !IgGameCenterProtocol.isValidServerName(parts[0])
                    || !parts[1].matches("[A-Za-z0-9_-]{1,100}")) return null;
            return new BoardRef(parts[1], parts[0]);
        }

        public BoardRef(String sid, String server) {
            this.sid = sid;
            this.server = server;
        }
    }

    public static final class Member {
        public final String uid;
        public final String name;
        public final String place;
        public final String status;
        public final boolean active;
        public final boolean finished;
        public final long lastRefresh;
        public final long timerLeft;

        public Member(
                String uid,
                String name,
                String place,
                String status,
                boolean active,
                boolean finished,
                long lastRefresh,
                long timerLeft) {
            this.uid = uid;
            this.name = name;
            this.place = place;
            this.status = status;
            this.active = active;
            this.finished = finished;
            this.lastRefresh = lastRefresh;
            this.timerLeft = timerLeft;
        }
    }

    public static final class Event {
        public final long eid;
        public final long stamp;
        public final String uid;
        public final String type;
        public final String data;

        public Event(long eid, long stamp, String uid, String type, String data) {
            this.eid = eid;
            this.stamp = stamp;
            this.uid = uid;
            this.type = type;
            this.data = data;
        }
    }

    public static final class GameOptions {
        public static final List<String> COLORS = Collections.unmodifiableList(Arrays.asList(
                "#cc5c57", "#4ba5e2", "#93b53d", "#e3bd00", "#5f6ec2", "#f48935", "#c56b99"));

        private static final List<String> LEGACY_COLORS = Arrays.asList(
                "#ef4444", "#3b82f6", "#22c55e", "#eab308", "#a855f7", "#f97316", "#ec4899");

        public String seatColor(int seat) {
            String selected = seat == 1 ? color1 : color2;
            int legacyIndex = LEGACY_COLORS.indexOf(selected);
            if (legacyIndex >= 0) {
                return COLORS.get(legacyIndex);
            }
            return COLORS.contains(selected) ? selected : COLORS.get(seat - 1);
        }

        public final int boardSize;
        public final long timerTotalSeconds;
        public final long timerIncrementSeconds;
        public final boolean scored;
        public final boolean hidden;
        public final String rulesRevision;
        public final String color1;
        public final String color2;

        public GameOptions(
                int boardSize,
                long timerTotalSeconds,
                long timerIncrementSeconds,
                boolean scored,
                boolean hidden, String color1, String color2, String rulesRevision) {
            this.rulesRevision = rulesRevision;
            this.color1 = color1;
            this.color2 = color2;
            this.boardSize = boardSize;
            this.timerTotalSeconds = timerTotalSeconds;
            this.timerIncrementSeconds = timerIncrementSeconds;
            this.scored = scored;
            this.hidden = hidden;
        }
    }

    public static final class HandlerResponse {
        public final String command;
        public final String status;
        public final String ownerUid;
        public final String localPlace;
        public final boolean localActive;
        public final List<Member> players;
        public final List<Event> events;
        public final GameOptions options;
        public final String board;

        public String opponentColor() {
            String other = "1".equals(localPlace) ? "2" : "1";
            for (Member member : players) {
                if (other.equals(member.place) && options != null) {
                    return options.seatColor("1".equals(other) ? 1 : 2);
                }
            }
            return null;
        }

        public HandlerResponse(
                String command,
                String status,
                String ownerUid,
                String localPlace,
                boolean localActive,
                List<Member> players,
                List<Event> events,
                GameOptions options,
                String board) {
            this.command = command;
            this.status = status;
            this.ownerUid = ownerUid;
            this.localPlace = localPlace;
            this.localActive = localActive;
            this.players = Collections.unmodifiableList(new ArrayList<>(players));
            this.events = Collections.unmodifiableList(new ArrayList<>(events));
            this.options = options;
            this.board = board;
        }

        public long latestEventId(long fallback) {
            long latest = fallback;
            for (Event event : events) latest = Math.max(latest, event.eid);
            return latest;
        }
    }

    public static final class LobbyBoard {
        public final String sid;
        public final String server;
        public final String status;
        public final String ownerUid;
        public final boolean hidden;
        public final List<Member> members;

        public LobbyBoard(
                String sid,
                String server,
                String status,
                String ownerUid,
                boolean hidden,
                List<Member> members) {
            this.sid = sid;
            this.server = server;
            this.status = status;
            this.ownerUid = ownerUid;
            this.hidden = hidden;
            this.members = Collections.unmodifiableList(new ArrayList<>(members));
        }

        public String firstAvailablePlace() {
            boolean firstOccupied = false;
            boolean secondOccupied = false;
            for (Member member : members) {
                firstOccupied |= "1".equals(member.place);
                secondOccupied |= "2".equals(member.place);
            }
            if (!firstOccupied) return "1";
            if (!secondOccupied) return "2";
            return null;
        }
    }
}
