package com.shineworld.app;

import android.app.Activity;
import android.os.Bundle;
import android.graphics.Color;
import android.graphics.Typeface;
import android.view.Gravity;
import android.widget.*;
import androidx.security.crypto.EncryptedSharedPreferences;
import androidx.security.crypto.MasterKey;
import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONTokener;
import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class NativeNotificationsActivity extends Activity {
    private static final String BASE="https://qqmvhfabsnhhckvadvrd.supabase.co", KEY="sb_publishable_B4Z9v9UCHHQYrn8NEQ5BTw_HF9KoN3s";
    private static final int BG=Color.rgb(13,15,20), PANEL=Color.rgb(26,29,37), GOLD=Color.rgb(224,183,83);
    private final ExecutorService io=Executors.newSingleThreadExecutor();
    private String token="",uid=""; private LinearLayout root,list;
    @Override public void onCreate(Bundle b){super.onCreate(b);getWindow().setStatusBarColor(BG);getWindow().setNavigationBarColor(BG);
        try{MasterKey mk=new MasterKey.Builder(this).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build();android.content.SharedPreferences sp=EncryptedSharedPreferences.create(this,"shine_secure_session",mk,EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM);token=sp.getString("access_token","");uid=sp.getString("user_id","");}catch(Exception e){finish();return;}
        if(token.isEmpty()||uid.isEmpty()){finish();return;}load();}
    private int dp(float n){return (int)(n*getResources().getDisplayMetrics().density+.5f);}
    private TextView txt(String s,int z,int c,boolean bold){TextView t=new TextView(this);t.setText(s);t.setTextSize(z);t.setTextColor(c);if(bold)t.setTypeface(Typeface.DEFAULT,Typeface.BOLD);return t;}
    private Button btn(String s){Button b=new Button(this);b.setText(s);b.setAllCaps(false);b.setTextColor(Color.BLACK);b.setTypeface(Typeface.DEFAULT,Typeface.BOLD);b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(GOLD));return b;}
    private Object request(String path,String method,JSONObject body)throws Exception{HttpURLConnection c=(HttpURLConnection)new URL(BASE+path).openConnection();c.setRequestMethod(method);c.setConnectTimeout(15000);c.setReadTimeout(20000);c.setRequestProperty("apikey",KEY);c.setRequestProperty("Authorization","Bearer "+token);c.setRequestProperty("Accept","application/json");c.setRequestProperty("Content-Type","application/json");c.setRequestProperty("Prefer","return=representation");if(body!=null){c.setDoOutput(true);try(OutputStream o=c.getOutputStream()){o.write(body.toString().getBytes(StandardCharsets.UTF_8));}}int code=c.getResponseCode();InputStream in=code>=200&&code<300?c.getInputStream():c.getErrorStream();StringBuilder out=new StringBuilder();if(in!=null)try(BufferedReader br=new BufferedReader(new InputStreamReader(in,StandardCharsets.UTF_8))){String s;while((s=br.readLine())!=null)out.append(s);}c.disconnect();if(code<200||code>=300)throw new Exception(out.length()>0?out.toString():"Request failed ("+code+")");return out.length()==0?new JSONArray():new JSONTokener(out.toString()).nextValue();}
    private void shell(String message){root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setPadding(dp(16),dp(14),dp(16),dp(16));root.setBackgroundColor(BG);LinearLayout bar=new LinearLayout(this);bar.setGravity(Gravity.CENTER_VERTICAL);Button back=btn("‹ Back");back.setOnClickListener(v->finish());bar.addView(back,new LinearLayout.LayoutParams(dp(88),dp(44)));TextView title=txt("Notifications",20,Color.WHITE,true);title.setGravity(Gravity.CENTER);bar.addView(title,new LinearLayout.LayoutParams(0,dp(44),1));Button refresh=btn("↻");refresh.setOnClickListener(v->load());bar.addView(refresh,new LinearLayout.LayoutParams(dp(48),dp(44)));root.addView(bar);TextView note=txt(message,12,Color.LTGRAY,false);note.setPadding(0,dp(8),0,dp(8));root.addView(note);ScrollView sc=new ScrollView(this);list=new LinearLayout(this);list.setOrientation(LinearLayout.VERTICAL);sc.addView(list);root.addView(sc,new LinearLayout.LayoutParams(-1,0,1));setContentView(root);}
    private void load(){shell("Your Shine World notifications");io.execute(()->{try{String path="/rest/v1/shine_notifications?select=id,title,body,created_at,is_read,target_story_id&user_id=eq."+uid+"&order=created_at.desc&limit=50";JSONArray rows=(JSONArray)request(path,"GET",null);request("/rest/v1/shine_notifications?user_id=eq."+uid+"&is_read=eq.false","PATCH",new JSONObject().put("is_read",true));runOnUiThread(()->render(rows));}catch(Exception e){runOnUiThread(()->{list.addView(txt("Could not load notifications: "+e.getMessage(),13,Color.WHITE,false));});}});}
    private void render(JSONArray rows){list.removeAllViews();if(rows.length()==0){list.addView(txt("No notifications yet.",14,Color.LTGRAY,false));return;}for(int i=0;i<rows.length();i++){JSONObject n=rows.optJSONObject(i);if(n==null)continue;LinearLayout card=new LinearLayout(this);card.setOrientation(LinearLayout.VERTICAL);card.setPadding(dp(14),dp(12),dp(14),dp(12));card.setBackgroundColor(PANEL);LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.bottomMargin=dp(9);list.addView(card,p);card.addView(txt(n.optString("title","Notification"),15,GOLD,true));TextView body=txt(n.optString("body",""),13,Color.WHITE,false);body.setPadding(0,dp(6),0,dp(6));card.addView(body);card.addView(txt(n.optString("created_at",""),10,Color.LTGRAY,false));}}
    @Override protected void onDestroy(){io.shutdown();super.onDestroy();}
}