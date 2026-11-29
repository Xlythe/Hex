package com.xlythe.hex.server;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;

import androidx.core.app.ActivityCompat;
import androidx.core.app.NotificationCompat;
import com.xlythe.manager.notifications.messages.MessageBasedNotificationManager;
import com.xlythe.manager.notifications.messages.NotificationContact;
import com.xlythe.manager.notifications.messages.NotificationMessage;
import com.xlythe.manager.notifications.messages.NotificationThread;

import com.xlythe.hex.MainActivity;
import com.xlythe.hex.R;

/** Shared notification rendering for the activity poller and the persistent worker. */
public final class OnlineNotifications {
    private static final String CHANNEL = "hex_online";

    private OnlineNotifications() {}

    public static void ensureChannel(Context context) {
        if (Build.VERSION.SDK_INT < 26) return;
        NotificationChannel channel = new NotificationChannel(CHANNEL, context.getString(R.string.online_channel),
                NotificationManager.IMPORTANCE_DEFAULT);
        context.getSystemService(NotificationManager.class).createNotificationChannel(channel);
    }

    public static void post(Context context, int id, String title, String message) {
        if (Build.VERSION.SDK_INT >= 33
                && ActivityCompat.checkSelfPermission(context,
                android.Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) return;
        ensureChannel(context);
        Intent open = new Intent(context, MainActivity.class);
        open.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent pending = PendingIntent.getActivity(context, id, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        NotificationCompat.Builder notification = new NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.icon)
                .setContentTitle(title)
                .setContentText(message)
                .setAutoCancel(true)
                .setContentIntent(pending);
        ((NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE))
                .notify(id, notification.build());
    }

    private static Uri conversation(String uid, String sid) {
        return new Uri.Builder().scheme("hex").authority("match").appendPath(uid).appendPath(sid).build();
    }

    public static void markChatRead(Context context, String uid, String sid) {
        MessageBasedNotificationManager.from(context).cancelThread(conversation(uid, sid).toString());
    }

    public static void postChat(Context context, String uid, String sid, long eventId,
            String sender, String message, long timestampSeconds) {
        if (Build.VERSION.SDK_INT >= 33 && ActivityCompat.checkSelfPermission(context,
                android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return;
        Uri match = conversation(uid, sid);
        Bitmap icon = BitmapFactory.decodeResource(context.getResources(), R.drawable.icon);
        NotificationContact self = new NotificationContact.Builder().id(uid)
                .name(context.getString(R.string.chat_self)).icon(icon).build();
        NotificationContact opponent = new NotificationContact.Builder().id(match + "/opponent")
                .name(sender.isEmpty() ? context.getString(R.string.chat_opponent) : sender).icon(icon).build();
        com.xlythe.manager.notifications.messages.NotificationChannel channel =
                new com.xlythe.manager.notifications.messages.NotificationChannel.Builder().id(CHANNEL)
                .appIcon(R.drawable.icon).channelName(R.string.online_channel)
                .channelDescription(R.string.online_channel_description).self(self).build();
        Intent open = new Intent(context, MainActivity.class).setData(match)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        Intent reply = new Intent(context, OnlineReplyReceiver.class).setData(match)
                .setAction(OnlineReplyReceiver.ACTION_REPLY)
                .putExtra(OnlineReplyReceiver.EXTRA_SID, sid)
                .putExtra(OnlineReplyReceiver.EXTRA_UID, uid);
        NotificationThread thread = new NotificationThread.Builder(channel).id(match.toString())
                .participants(self, opponent).icon(icon)
                .setOnClickIntent(PendingIntent.getActivity(context, 0, open,
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE))
                .setOnQuickReplyIntent(PendingIntent.getBroadcast(context, 0, reply,
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_MUTABLE)).build();
        NotificationMessage.Builder incoming = new NotificationMessage.Builder(thread)
                .id(match + "/event/" + eventId).sender(opponent).body(message);
        if (timestampSeconds > 0) incoming.timestamp(timestampSeconds * 1000L);
        MessageBasedNotificationManager.from(context).notify(incoming.build());
    }
}
