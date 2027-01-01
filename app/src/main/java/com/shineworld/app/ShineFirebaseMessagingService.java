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
import androidx.security.crypto.EncryptedSharedPreferences;
import androidx.security.crypto.MasterKey;
import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import org.json.JSONArray;

public class ShineFirebaseMessagingService extends FirebaseMessagingService {
    static final String GENERAL_CHANNEL = "shine_world_updates";
    static final String CALL_CHANNEL = "shine_world_calls_v2";

    static void createChannels(Context context) {
        if (Build.VERSION.SDK_INT < 26) return;
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        NotificationChannel general = new NotificationChannel(GENERAL_CHANNEL, "Shine World notifications", NotificationManager.IMPORTANCE_HIGH);
        general.setDescription("Messages, stories and account notifications");
        general.setShowBadge(true);
        NotificationChannel calls = new NotificationChannel(CALL_CHANNEL, "Incoming calls", NotificationManager.IMPORTANCE_HIGH);
        calls.setDescription("Incoming Shine World audio calls");
        calls.setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE), new android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_NOTIFICATION_RINGTONE).setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION).build());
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
        try { String badgeValue = message.getData().get("badge_count"); if (badgeValue != null) count = Math.max(1, Integer.parseInt(badgeValue)); } catch (Exception ignored) {}
        createChannels(this);
        Intent open = new Intent(this, MainActivity.class);
        open.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent pending = PendingIntent.getActivity(this, 0, open,
            PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0));
        NotificationCompat.Builder builder = new NotificationCompat.Builder(this, call ? CALL_CHANNEL : GENERAL_CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(new NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(pending)
            .setAutoCancel(!call)
            .setOngoing(call)
            .setTimeoutAfter(call ? 60_000L : 0L)
            .setNumber(count)
            .setCategory(call ? NotificationCompat.CATEGORY_CALL : NotificationCompat.CATEGORY_MESSAGE)
            .setPriority(NotificationCompat.PRIORITY_HIGH);
        NotificationManager manager = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        manager.notify(call ? 8104 : (int)(System.currentTimeMillis() & 0x7fffffff), builder.build());
    }

    private int unreadCount() {
        try {
            MasterKey key = new MasterKey.Builder(this).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build();
            android.content.SharedPreferences prefs = EncryptedSharedPreferences.create(this, "shine_secure_session", key,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM);
            String token = prefs.getString("access_token", "");
            String uid = prefs.getString("user_id", "");
            if (token.isEmpty() || uid.isEmpty()) return 1;
            HttpURLConnection c = (HttpURLConnection) new URL(ShineApplication.BASE +
                "/rest/v1/shine_notifications?select=id&user_id=eq." + uid + "&is_read=eq.false").openConnection();
            c.setRequestMethod("GET");
            c.setConnectTimeout(7000);
            c.setReadTimeout(7000);
            c.setRequestProperty("apikey", ShineApplication.API_KEY);
            c.setRequestProperty("Authorization", "Bearer " + token);
            int status = c.getResponseCode();
            if (status < 200 || status >= 300) { c.disconnect(); return 1; }
            StringBuilder data = new StringBuilder();
            try (InputStream in = c.getInputStream(); BufferedReader reader = new BufferedReader(new InputStreamReader(in))) {
                String line; while ((line = reader.readLine()) != null) data.append(line);
            }
            c.disconnect();
            return new JSONArray(data.toString()).length();
        } catch (Exception ignored) { return 1; }
    }
}
