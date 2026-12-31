package com.shineworld.app;

import android.app.Activity;
import android.os.Bundle;
import android.graphics.Color;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.widget.*;
import androidx.security.crypto.EncryptedSharedPreferences;
import androidx.security.crypto.MasterKey;
import org.json.JSONObject;
import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {
    private static final String SUPABASE_URL = "https://qqmvhfabsnhhckvadvrd.supabase.co";
    private static final String SUPABASE_KEY = "sb_publishable_B4Z9v9UCHHQYrn8NEQ5BTw_HF9KoN3s";
    private static final int GOLD = Color.rgb(224, 183, 83);
    private static final int BG = Color.rgb(13, 15, 20);
    private static final int PANEL = Color.rgb(26, 29, 37);
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private SharedPreferences session;
    private LinearLayout root;
    private String email = "";
    private boolean signUpMode = false;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);
        getWindow().getDecorView().setSystemUiVisibility(0);
        try {
            MasterKey key = new MasterKey.Builder(this).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build();
            session = EncryptedSharedPreferences.create(this, "shine_secure_session", key,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM);
        } catch (Exception e) {
            showError("Secure session storage could not be initialized: " + e.getMessage());
            return;
        }
        String token = session.getString("access_token", null);
        if (token != null && !token.isEmpty()) refreshSession();
        else showAuth();
    }

    private void base() {
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setPadding(dp(24), dp(28), dp(24), dp(24));
        root.setBackgroundColor(BG);
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.addView(root);
        setContentView(scroll);
    }
    private int dp(float v) { return (int)(v * getResources().getDisplayMetrics().density + .5f); }
    private TextView text(String value, int size, int color, boolean bold) {
        TextView t = new TextView(this); t.setText(value); t.setTextSize(size); t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return t;
    }
    private void heading() {
        ImageView logo = new ImageView(this); logo.setImageResource(R.drawable.ic_shine_world); logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(76), dp(76)); lp.bottomMargin=dp(10); root.addView(logo,lp);
        TextView title=text("SHINE WORLD",25,Color.WHITE,true); title.setGravity(Gravity.CENTER); root.addView(title);
        TextView sub=text("INCOGNITO EXPERIENCE",11,GOLD,true); sub.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams sp=new LinearLayout.LayoutParams(-1,-2); sp.bottomMargin=dp(30); root.addView(sub,sp);
    }
    private EditText field(String hint, int type) {
        EditText e=new EditText(this); e.setSingleLine(true); e.setHint(hint); e.setTextColor(Color.WHITE);
        e.setHintTextColor(Color.GRAY); e.setTextSize(15); e.setInputType(type);
        e.setPadding(dp(14),dp(12),dp(14),dp(12)); e.setBackgroundTintList(android.content.res.ColorStateList.valueOf(GOLD));
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,dp(54)); p.bottomMargin=dp(14); root.addView(e,p); return e;
    }
    private Button button(String label) {
        Button b=new Button(this); b.setText(label); b.setTextColor(Color.BLACK); b.setAllCaps(false);
        b.setTextSize(15); b.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(GOLD));
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,dp(52)); p.bottomMargin=dp(12); root.addView(b,p); return b;
    }
    private void showAuth() {
        base(); heading();
        TextView intro=text(signUpMode?"Create your Shine World account":"Sign in to your Shine World account",16,Color.WHITE,true);
        intro.setGravity(Gravity.CENTER); LinearLayout.LayoutParams ip=new LinearLayout.LayoutParams(-1,-2); ip.bottomMargin=dp(20); root.addView(intro,ip);
        EditText mail=field("Email address", android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        EditText pass=field("Password", android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        Button go=button(signUpMode?"Create account":"Sign in");
        go.setOnClickListener(v->{ hideKeyboard(); String m=mail.getText().toString().trim(), p=pass.getText().toString();
            if(m.isEmpty()||p.length()<6){ toast("Enter a valid email and a password with at least 6 characters."); return; }
            authenticate(m,p,signUpMode); });
        TextView toggle=text(signUpMode?"Already have an account? Sign in":"New here? Create an account",14,GOLD,true);
        toggle.setGravity(Gravity.CENTER); toggle.setPadding(0,dp(12),0,dp(12)); root.addView(toggle);
        toggle.setOnClickListener(v->{signUpMode=!signUpMode;showAuth();});
        TextView note=text("Your existing Shine World account and website data are used.",12,Color.LTGRAY,false);
        note.setGravity(Gravity.CENTER); note.setPadding(0,dp(18),0,0); root.addView(note);
    }
    private void authenticate(String mail,String password,boolean signup) {
        setBusy(true, signup?"Creating account…":"Signing in…");
        io.execute(()->{
            try {
                JSONObject body=new JSONObject(); body.put("email",mail); body.put("password",password);
                JSONObject result=request("/auth/v1/"+(signup?"signup":"token?grant_type=password"),"POST",body,null);
                String access=result.optString("access_token","");
                if(access.isEmpty() && signup) {
                    runOnUiThread(()->{setBusy(false,null); toast("Account created. Check your email if confirmation is required, then sign in."); signUpMode=false;showAuth();});
                    return;
                }
                if(access.isEmpty()) throw new Exception(result.optString("msg",result.optString("message","Authentication failed")));
                saveSession(result); email=mail;
                runOnUiThread(()->showHome());
            } catch(Exception e){runOnUiThread(()->{setBusy(false,null);toast(e.getMessage());});}
        });
    }
    private void refreshSession() {
        setBusy(true,"Restoring your secure session…");
        io.execute(()->{
            try {
                String refresh=session.getString("refresh_token","");
                JSONObject b=new JSONObject();b.put("refresh_token",refresh);
                JSONObject r=request("/auth/v1/token?grant_type=refresh_token","POST",b,null);
                if(r.optString("access_token","").isEmpty()) throw new Exception("Session expired");
                saveSession(r); email=r.optJSONObject("user")!=null?r.getJSONObject("user").optString("email",""):"";
                runOnUiThread(()->showHome());
            }catch(Exception e){session.edit().clear().apply();runOnUiThread(()->showAuth());}
        });
    }
    private void saveSession(JSONObject r) {
        session.edit().putString("access_token",r.optString("access_token"))
            .putString("refresh_token",r.optString("refresh_token"))
            .putString("user_id",r.optJSONObject("user")!=null?r.optJSONObject("user").optString("id",""):"")
            .apply();
    }
    private JSONObject request(String path,String method,JSONObject body,String bearer) throws Exception {
        HttpURLConnection c=(HttpURLConnection)new URL(SUPABASE_URL+path).openConnection();
        c.setRequestMethod(method); c.setConnectTimeout(15000); c.setReadTimeout(20000);
        c.setRequestProperty("apikey",SUPABASE_KEY); c.setRequestProperty("Content-Type","application/json");
        c.setRequestProperty("Accept","application/json");
        c.setRequestProperty("Authorization","Bearer "+(bearer==null?SUPABASE_KEY:bearer));
        if(body!=null){c.setDoOutput(true);try(OutputStream o=c.getOutputStream()){o.write(body.toString().getBytes(StandardCharsets.UTF_8));}}
        int status=c.getResponseCode(); InputStream in=status>=200&&status<300?c.getInputStream():c.getErrorStream();
        StringBuilder out=new StringBuilder(); if(in!=null)try(BufferedReader br=new BufferedReader(new InputStreamReader(in,StandardCharsets.UTF_8))){String line;while((line=br.readLine())!=null)out.append(line);}
        c.disconnect(); JSONObject json=out.length()==0?new JSONObject():new JSONObject(out.toString());
        if(status<200||status>=300)throw new Exception(json.optString("msg",json.optString("message",json.optString("error_description","Request failed ("+status+")"))));
        return json;
    }
    private void showHome() {
        base(); heading();
        TextView welcome=text("Welcome back",22,Color.WHITE,true); welcome.setGravity(Gravity.CENTER); root.addView(welcome);
        Button stories=button("Open Story Lounge"); stories.setOnClickListener(v->startActivity(new android.content.Intent(this,StoryActivity.class)));
        Button messages=button("Open Messages"); messages.setOnClickListener(v->startActivity(new android.content.Intent(this,NativeMessagesActivity.class)));
        Button notifications=button("Notifications"); notifications.setOnClickListener(v->startActivity(new android.content.Intent(this,NativeNotificationsActivity.class)));
        Button premium=button("Shine World Premium"); premium.setOnClickListener(v->startActivity(new android.content.Intent(this,NativePremiumActivity.class)));
        Button publicProfile=button("My Profile"); publicProfile.setOnClickListener(v->startActivity(new android.content.Intent(this,NativeProfileActivity.class)));
        Button admin=button("Admin Panel"); admin.setOnClickListener(v->startActivity(new android.content.Intent(this,NativeAdminActivity.class)));
        TextView who=text(email.isEmpty()?"Signed in to your account":email,14,Color.LTGRAY,false); who.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams wp=new LinearLayout.LayoutParams(-1,-2);wp.bottomMargin=dp(26);root.addView(who,wp);
        LinearLayout card=new LinearLayout(this);card.setOrientation(LinearLayout.VERTICAL);card.setPadding(dp(18),dp(18),dp(18),dp(18));card.setBackgroundColor(PANEL);
        TextView status=text("Native Android foundation is active",17,GOLD,true);card.addView(status);
        TextView desc=text("You are signed in with the same Shine World account. Your session is stored using Android encrypted preferences.",13,Color.LTGRAY,false);
        desc.setPadding(0,dp(10),0,0);card.addView(desc);
        LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(-1,-2);cp.setMargins(0,dp(18),0,dp(22));root.addView(card,cp);
        Button profile=button("Account details");profile.setOnClickListener(v->showAccount());
        Button logout=button("Sign out");logout.setOnClickListener(v->{session.edit().clear().apply();email="";signUpMode=false;showAuth();});
        TextView roadmap=text("The native app is being built in stages. Website features will be connected as native modules after their data and permission flows are mapped and tested.",13,Color.LTGRAY,false);
        roadmap.setGravity(Gravity.CENTER);roadmap.setPadding(dp(4),dp(12),dp(4),0);root.addView(roadmap);
    }
    private void showAccount() {
        base();heading();
        TextView h=text("Account",21,Color.WHITE,true);h.setGravity(Gravity.CENTER);root.addView(h);
        TextView e=text("Email\n"+email+"\n\nUser ID\n"+session.getString("user_id",""),14,Color.LTGRAY,false);
        e.setPadding(dp(8),dp(24),dp(8),dp(24));root.addView(e);
        Button back=button("Back to Home");back.setOnClickListener(v->showHome());
        Button logout=button("Sign out");logout.setOnClickListener(v->{session.edit().clear().apply();email="";showAuth();});
    }
    private void setBusy(boolean busy,String label) {
        runOnUiThread(()->{ if(root==null)return; if(busy){base();heading();TextView t=text(label==null?"Please wait…":label,16,Color.WHITE,true);t.setGravity(Gravity.CENTER);root.addView(t);} });
    }
    private void hideKeyboard(){((InputMethodManager)getSystemService(Context.INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(root.getWindowToken(),0);}
    private void toast(String s){Toast.makeText(this,s,Toast.LENGTH_LONG).show();}
    private void showError(String s){base();TextView t=text(s,14,Color.WHITE,false);root.addView(t);}
    @Override public void onBackPressed(){ if(session!=null&&session.getString("access_token",null)!=null)showHome();else super.onBackPressed(); }
    @Override protected void onDestroy(){io.shutdown();super.onDestroy();}
}
