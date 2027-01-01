package com.shineworld.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.media.RingtoneManager;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import androidx.core.app.NotificationCompat;
import com.google.firebase.messaging.FirebaseMessagingService;
import com.google.firebase.messaging.RemoteMessage;

public class ShineFirebaseMessagingService extends FirebaseMessagingService {
    static final String GENERAL_CHANNEL = "shine_world_updates";
    static final String CALL_CHANNEL = "shine_world_calls_v3";
    private static final int INCOMING_CALL_ID = 8104;

    static void createChannels(Context context) {
        if (Build.VERSION.SDK_INT < 26) return;
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        NotificationChannel general = new NotificationChannel(GENERAL_CHANNEL, "Shine World notifications", NotificationManager.IMPORTANCE_HIGH);
        general.setDescription("Messages, stories and account notifications");
        general.setShowBadge(true);
        NotificationChannel calls = new NotificationChannel(CALL_CHANNEL, "Incoming calls", NotificationManager.IMPORTANCE_HIGH);
        calls.setDescription("Incoming Shine World audio calls");
        calls.setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE),
            new android.media.AudioAttributes.Builder()
                .setUsage(android.media.AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION).build());
        calls.setShowBadge(true);
        calls.enableVibration(true);
        calls.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        manager.createNotificationChannel(general);
        manager.createNotificationChannel(calls);
    }

    @Override public void onNewToken(String token) {
        super.onNewToken(token);
        ShineApplication.syncToken(getApplicationContext());
    }

    @Override public void onMessageReceived(RemoteMessage message) {
        super.onMessageReceived(message);
        String title = message.getData().get("title");
        String body = message.getData().get("body");
        if (title == null && message.getNotification() != null) title = message.getNotification().getTitle();
        if (body == null && message.getNotification() != null) body = message.getNotification().getBody();
        if (title == null) title = "Shine World";
        if (body == null) body = "You have a new notification.";
        boolean call = "call".equalsIgnoreCase(message.getData().get("type"));
        int count = 1;
        try {
            String badgeValue = message.getData().get("badge_count");
            if (badgeValue != null) count = Math.max(1, Integer.parseInt(badgeValue));
        } catch (Exception ignored) {}

        createChannels(this);
        Intent open = new Intent(this, call ? IncomingCallActivity.class : MainActivity.class);
        open.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_NEW_TASK);
        open.putExtra("call_title", title);
        open.putExtra("call_body", body);
        open.putExtra("is_incoming_call", call);
        for (String key : new String[]{"call_id", "caller_id", "call_type", "caller_name"}) {
            String value = message.getData().get(key);
            if (value != null) open.putExtra(key, value);
        }
        PendingIntent content = PendingIntent.getActivity(this, call ? INCOMING_CALL_ID : 0, open,
            PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0));

        NotificationCompat.Builder builder = new NotificationCompat.Builder(this, call ? CALL_CHANNEL : GENERAL_CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(new NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(content)
            .setAutoCancel(!call)
            .setOngoing(call)
            .setNumber(count)
            .setCategory(call ? NotificationCompat.CATEGORY_CALL : NotificationCompat.CATEGORY_MESSAGE)
            .setPriority(call ? NotificationCompat.PRIORITY_MAX : NotificationCompat.PRIORITY_HIGH);

        if (call) {
            builder.setFullScreenIntent(content, true)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setTimeoutAfter(60_000L);
        }
        NotificationManager manager = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        manager.notify(call ? INCOMING_CALL_ID : (int)(System.currentTimeMillis() & 0x7fffffff), builder.build());
    }
}