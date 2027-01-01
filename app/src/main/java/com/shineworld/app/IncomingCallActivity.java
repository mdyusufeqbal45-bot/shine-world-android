package com.shineworld.app;

import android.app.Activity;
import android.app.NotificationManager;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Native lock-screen entry point for FCM incoming-call alerts.
 * Answering hands control to the existing website/WebRTC call UI; it does not
 * create a second, incompatible native signaling stack.
 */
public class IncomingCallActivity extends Activity {
    private String title;
    private String body;
    private String callId;
    private String callerId;
    private String callType;
    private String callerName;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true);
            setTurnScreenOn(true);
        } else {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
                | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
                | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }
        getWindow().setStatusBarColor(Color.rgb(10, 15, 31));
        getWindow().setNavigationBarColor(Color.rgb(10, 15, 31));
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        Intent source = getIntent();
        title = source.getStringExtra("call_title");
        body = source.getStringExtra("call_body");
        callId = source.getStringExtra("call_id");
        callerId = source.getStringExtra("caller_id");
        callType = source.getStringExtra("call_type");
        callerName = source.getStringExtra("caller_name");
        if (title == null) title = "Incoming Shine World call";
        if (body == null) body = "Open Shine World to answer the call.";

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        root.setPadding(dp(28), dp(36), dp(28), dp(36));
        root.setBackgroundColor(Color.rgb(10, 15, 31));

        TextView brand = new TextView(this);
        brand.setText("SHINE WORLD");
        brand.setTextColor(Color.rgb(224, 183, 83));
        brand.setTextSize(15);
        brand.setLetterSpacing(0.16f);
        brand.setGravity(Gravity.CENTER);

        TextView heading = new TextView(this);
        heading.setText(title);
        heading.setTextColor(Color.WHITE);
        heading.setTextSize(27);
        heading.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        heading.setGravity(Gravity.CENTER);
        heading.setPadding(0, dp(30), 0, dp(12));

        TextView detail = new TextView(this);
        detail.setText(body);
        detail.setTextColor(Color.LTGRAY);
        detail.setTextSize(16);
        detail.setGravity(Gravity.CENTER);

        Button answer = new Button(this);
        answer.setText("Answer call");
        answer.setAllCaps(false);
        answer.setTextSize(16);
        answer.setOnClickListener(v -> openCallScreen());

        Button dismiss = new Button(this);
        dismiss.setText("Decline call");
        dismiss.setAllCaps(false);
        dismiss.setOnClickListener(v -> {
            ((NotificationManager)getSystemService(NOTIFICATION_SERVICE)).cancel(8104);
            Intent decline = new Intent(this, MainActivity.class);
            decline.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_NEW_TASK);
            decline.putExtra("decline_incoming_call", true);
            decline.putExtra("call_id", callId);
            decline.putExtra("caller_id", callerId);
            startActivity(decline);
            finish();
        });

        root.addView(brand, new LinearLayout.LayoutParams(-1, -2));
        root.addView(heading, new LinearLayout.LayoutParams(-1, -2));
        root.addView(detail, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout.LayoutParams answerParams = new LinearLayout.LayoutParams(-1, -2);
        answerParams.topMargin = dp(42);
        root.addView(answer, answerParams);
        LinearLayout.LayoutParams dismissParams = new LinearLayout.LayoutParams(-1, -2);
        dismissParams.topMargin = dp(10);
        root.addView(dismiss, dismissParams);
        setContentView(root);
    }

    private void openCallScreen() {
        ((NotificationManager)getSystemService(NOTIFICATION_SERVICE)).cancel(8104);
        Intent launch = new Intent(this, MainActivity.class);
        launch.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_NEW_TASK);
        launch.putExtra("open_incoming_call", true);
        launch.putExtra("call_id", callId);
        launch.putExtra("caller_id", callerId);
        launch.putExtra("call_type", callType);
        launch.putExtra("caller_name", callerName);
        startActivity(launch);
        finish();
    }

    private int dp(int value) {
        return (int)(value * getResources().getDisplayMetrics().density + 0.5f);
    }
}