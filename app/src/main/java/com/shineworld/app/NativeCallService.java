package com.shineworld.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.os.Build;
import android.os.IBinder;
import android.media.Ringtone;
import android.media.RingtoneManager;
import android.media.AudioAttributes;
import android.util.Log;
import androidx.core.app.NotificationCompat;

/** Foreground owner of native WebRTC audio resources for an active call. */
public class NativeCallService extends Service {
    public static final String ACTION_START = "com.shineworld.app.CALL_START";
    public static final String ACTION_STOP = "com.shineworld.app.CALL_STOP";
    public static final String ACTION_END_NOTIFICATION = "com.shineworld.app.CALL_END_NOTIFICATION";
    public static final String ACTION_TOGGLE_MUTE = "com.shineworld.app.CALL_TOGGLE_MUTE";
    public static final String ACTION_OUTGOING_RING = "com.shineworld.app.CALL_OUTGOING_RING";
    public static final String ACTION_RING_STOP = "com.shineworld.app.CALL_RING_STOP";
    private static final String CHANNEL = "shine_world_active_call";
    private static final int NOTIFICATION_ID = 8105;
    private static volatile NativeWebRtcEngine engine;
    private static volatile boolean engineReady;
    private static volatile boolean microphoneMuted;
    private Ringtone outgoingRingtone;

    public static NativeWebRtcEngine getEngine() { return engine; }
    public static boolean isEngineReady() { return engineReady; }

    @Override public void onCreate() {
        super.onCreate();
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel channel = new NotificationChannel(CHANNEL, "Active calls", NotificationManager.IMPORTANCE_LOW);
            channel.setDescription("Keeps an active Shine World native audio call running");
            channel.setShowBadge(false);
            getSystemService(NotificationManager.class).createNotificationChannel(channel);
        }
        if (engine == null) {
            engine = new NativeWebRtcEngine(getApplicationContext(), (peerId, state) -> {
                Log.i("ShineWorldWebRTC", peerId + " state=" + state);
                MainActivity.dispatchNativePeerState(peerId, state);
            });
            engine.initialize(new NativeWebRtcEngine.Callback() {
                @Override public void success(String value) { engineReady = true; Log.i("ShineWorldWebRTC", "Native audio engine ready"); }
                @Override public void error(String message) { engineReady = false; Log.e("ShineWorldWebRTC", message); }
            });
        }
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? ACTION_START : intent.getAction();
        if (ACTION_RING_STOP.equals(action)) { stopOutgoingRingtone(); return START_NOT_STICKY; }
        if (ACTION_OUTGOING_RING.equals(action)) { startOutgoingRingtone(); return START_NOT_STICKY; }
        if (ACTION_TOGGLE_MUTE.equals(action)) {
            microphoneMuted = !microphoneMuted;
            NativeWebRtcEngine current = engine;
            if (current != null) current.setMicEnabled(!microphoneMuted);
            MainActivity.dispatchNativeMuteState(microphoneMuted);
            NotificationManager manager = getSystemService(NotificationManager.class);
            manager.notify(NOTIFICATION_ID, buildNotification());
            return START_NOT_STICKY;
        }
        if (ACTION_END_NOTIFICATION.equals(action)) {
            MainActivity.dispatchNativeEndFromNotification();
            NativeWebRtcEngine current = engine;
            if (current != null) current.closeAll();
            stopForeground(true);
            stopSelf();
            return START_NOT_STICKY;
        }
        if (ACTION_STOP.equals(action)) {
            stopForeground(true);
            stopSelf();
            return START_NOT_STICKY;
        }
        Notification notification = buildNotification();
        try {
            if (Build.VERSION.SDK_INT >= 29) startForeground(NOTIFICATION_ID, notification, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE);
            else startForeground(NOTIFICATION_ID, notification);
        } catch (SecurityException | IllegalStateException error) {
            Log.e("ShineWorldCall", "Could not promote call service to foreground", error);
            stopForeground(true);
            stopSelf(startId);
            return START_NOT_STICKY;
        }
        return START_NOT_STICKY;
    }

    private void startOutgoingRingtone() {
        try {
            if (outgoingRingtone != null && outgoingRingtone.isPlaying()) return;
            stopOutgoingRingtone();
            outgoingRingtone = RingtoneManager.getRingtone(getApplicationContext(),
                RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE));
            if (outgoingRingtone != null) {
                if (Build.VERSION.SDK_INT >= 28) outgoingRingtone.setLooping(true);
                if (Build.VERSION.SDK_INT >= 21) outgoingRingtone.setAudioAttributes(
                    new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION_SIGNALLING)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build());
                outgoingRingtone.play();
            }
        } catch (Exception error) {
            Log.e("ShineWorldCall", "Outgoing ringtone could not start", error);
        }
    }

    private void stopOutgoingRingtone() {
        try { if (outgoingRingtone != null) { outgoingRingtone.stop(); outgoingRingtone = null; } }
        catch (Exception ignored) { outgoingRingtone = null; }
    }

    private Notification buildNotification() {
        Intent open = new Intent(this, MainActivity.class);
        open.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pending = PendingIntent.getActivity(this, 8105, open,
            PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0));
        Intent mute = new Intent(this, NativeCallService.class);
        mute.setAction(ACTION_TOGGLE_MUTE);
        PendingIntent mutePending = PendingIntent.getService(this, 8107, mute,
            PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0));
        Intent end = new Intent(this, NativeCallService.class);
        end.setAction(ACTION_END_NOTIFICATION);
        PendingIntent endPending = PendingIntent.getService(this, 8106, end,
            PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0));
        return new NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Shine World call is active")
            .setContentText(microphoneMuted ? "Microphone muted" : "Tap to return to your call")
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setOngoing(true)
            .setContentIntent(pending)
            .addAction(android.R.drawable.ic_lock_silent_mode, microphoneMuted ? "Unmute" : "Mute", mutePending)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "End call", endPending)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build();
    }

    @Override public void onDestroy() {
        stopOutgoingRingtone();
        MainActivity.clearNativeCallActive();
        engineReady = false;
        NativeWebRtcEngine current = engine;
        engine = null;
        if (current != null) current.shutdown();
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) { return null; }
}
