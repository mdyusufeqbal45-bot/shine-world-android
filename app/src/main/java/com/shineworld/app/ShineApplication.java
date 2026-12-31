package com.shineworld.app;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import androidx.core.app.ActivityCompat;
import androidx.security.crypto.EncryptedSharedPreferences;
import androidx.security.crypto.MasterKey;
import com.google.firebase.messaging.FirebaseMessaging;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONObject;

public class ShineApplication extends Application implements Application.ActivityLifecycleCallbacks {
    static final String BASE = "https://qqmvhfabsnhhckvadvrd.supabase.co";
    static final String API_KEY = "sb_publishable_B4Z9v9UCHHQYrn8NEQ5BTw_HF9KoN3s";
    private static final ExecutorService IO = Executors.newSingleThreadExecutor();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private Activity resumed;
    private final Runnable syncLoop = new Runnable() {
        @Override public void run() {
            if (resumed == null) return;
            requestPermission(resumed);
            syncToken(ShineApplication.this);
            handler.postDelayed(this, 15000);
        }
    };

    @Override public void onCreate() {
        super.onCreate();
        registerActivityLifecycleCallbacks(this);
        ShineFirebaseMessagingService.createChannels(this);
    }

    static SharedPreferences securePrefs(Context context) throws Exception {
        MasterKey key = new MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build();
        return EncryptedSharedPreferences.create(context, "shine_secure_session", key,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM);
    }

    static void syncToken(Context context) {
        try {
            SharedPreferences session = securePrefs(context);
            String access = session.getString("access_token", "");
            String uid = session.getString("user_id", "");
            if (access.isEmpty() || uid.isEmpty()) return;
            FirebaseMessaging.getInstance().getToken().addOnSuccessListener(token -> {
                if (token == null || token.isEmpty()) return;
                SharedPreferences state = context.getSharedPreferences("shine_push_state", Context.MODE_PRIVATE);
                if (token.equals(state.getString("registered_token", "")) && uid.equals(state.getString("registered_user", ""))) return;
                IO.execute(() -> {
                    HttpURLConnection c = null;
                    try {
                        JSONObject row = new JSONObject();
                        row.put("user_id", uid);
                        row.put("fcm_token", token);
                        row.put("device_name", Build.MANUFACTURER + " " + Build.MODEL);
                        row.put("enabled", true);
                        c = (HttpURLConnection) new URL(BASE + "/rest/v1/shine_android_push_devices?on_conflict=fcm_token").openConnection();
                        c.setRequestMethod("POST");
                        c.setConnectTimeout(15000);
                        c.setReadTimeout(20000);
                        c.setRequestProperty("apikey", API_KEY);
                        c.setRequestProperty("Authorization", "Bearer " + access);
                        c.setRequestProperty("Content-Type", "application/json");
                        c.setRequestProperty("Prefer", "resolution=merge-duplicates,return=minimal");
                        c.setDoOutput(true);
                        try (OutputStream out = c.getOutputStream()) {
                            out.write(new org.json.JSONArray().put(row).toString().getBytes(StandardCharsets.UTF_8));
                        }
                        int code = c.getResponseCode();
                        if (code >= 200 && code < 300) {
                            state.edit().putString("registered_token", token).putString("registered_user", uid).apply();
                        }
                    } catch (Exception ignored) {
                    } finally { if (c != null) c.disconnect(); }
                });
            });
        } catch (Exception ignored) {}
    }

    private void requestPermission(Activity activity) {
        if (Build.VERSION.SDK_INT < 33 || activity.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) return;
        SharedPreferences p = getSharedPreferences("shine_push_state", MODE_PRIVATE);
        if (p.getBoolean("permission_prompted", false)) return;
        p.edit().putBoolean("permission_prompted", true).apply();
        ActivityCompat.requestPermissions(activity, new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, 8103);
    }

    @Override public void onActivityResumed(Activity activity) { resumed = activity; handler.removeCallbacks(syncLoop); syncLoop.run(); }
    @Override public void onActivityPaused(Activity activity) { if (resumed == activity) { resumed = null; handler.removeCallbacks(syncLoop); } }
    @Override public void onActivityCreated(Activity a, Bundle b) {}
    @Override public void onActivityStarted(Activity a) {}
    @Override public void onActivityStopped(Activity a) {}
    @Override public void onActivitySaveInstanceState(Activity a, Bundle b) {}
    @Override public void onActivityDestroyed(Activity a) {}
}
