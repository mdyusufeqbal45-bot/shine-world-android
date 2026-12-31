package com.shineworld.app;

import android.app.Activity;
import android.os.Bundle;
import android.graphics.Color;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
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
import java.net.URLEncoder;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class NativeMessagesActivity extends Activity {
    private static final String BASE="https://qqmvhfabsnhhckvadvrd.supabase.co";
    private static final String KEY="sb_publishable_B4Z9v9UCHHQYrn8NEQ5BTw_HF9KoN3s";
    private static final int BG=Color.rgb(13,15,20), PANEL=Color.rgb(26,29,37), GOLD=Color.rgb(224,183,83);
    private final ExecutorService io=Executors.newSingleThreadExecutor();
    private String token="", userId="";
    private LinearLayout root, content, header;
    private ScrollView scroll;
    private EditText composer;
    private JSONObject selected;
    private JSONArray members=new JSONArray();

    @Override public void onCreate(Bundle b){
        super.onCreate(b);getWindow().setStatusBarColor(BG);getWindow().setNavigationBarColor(BG);
        try{
            MasterKey mk=new MasterKey.Builder(this).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build();
            android.content.SharedPreferences sp=EncryptedSharedPreferences.create(this,"shine_secure_session",mk,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM);
            token=sp.getString("access_token","");userId=sp.getString("user_id","");
        }catch(Exception e){finish();return;}
        if(token.isEmpty()||userId.isEmpty()){finish();return;}
        showMembers();
    }
    private int dp(float n){return (int)(n*getResources().getDisplayMetrics().density+.5f);}
    private TextView label(String s,int size,int color,boolean bold){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);if(bold)t.setTypeface(Typeface.DEFAULT,Typeface.BOLD);return t;}
    private Button button(String s){Button b=new Button(this);b.setText(s);b.setAllCaps(false);b.setTextColor(Color.BLACK);b.setTypeface(Typeface.DEFAULT,Typeface.BOLD);b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(GOLD));return b;}
    private void shell(String title){
        root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setPadding(dp(14),dp(12),dp(14),dp(12));root.setBackgroundColor(BG);
        header=new LinearLayout(this);header.setGravity(Gravity.CENTER_VERTICAL);header.setOrientation(LinearLayout.HORIZONTAL);
        Button back=button("‹ Back");back.setOnClickListener(v->{selected=null;showMembers();});
        header.addView(back,new LinearLayout.LayoutParams(dp(86),dp(44)));
        TextView h=label(title,18,Color.WHITE,true);h.setGravity(Gravity.CENTER);header.addView(h,new LinearLayout.LayoutParams(0,dp(44),1));
        Button refresh=button("↻");refresh.setOnClickListener(v->{if(selected==null)loadMembers();else loadThread();});
        header.addView(refresh,new LinearLayout.LayoutParams(dp(52),dp(44)));root.addView(header);
        View spacer=new View(this);root.addView(spacer,new LinearLayout.LayoutParams(1,dp(10)));
        setContentView(root);
    }
    private void loading(String title,String message){
        shell(title);TextView t=label(message,14,Color.LTGRAY,false);t.setGravity(Gravity.CENTER);root.addView(t,new LinearLayout.LayoutParams(-1,dp(100)));
    }
    private Object api(String path,String method,JSONObject body)throws Exception{
        HttpURLConnection c=(HttpURLConnection)new URL(BASE+path).openConnection();c.setRequestMethod(method);c.setConnectTimeout(15000);c.setReadTimeout(20000);
        c.setRequestProperty("apikey",KEY);c.setRequestProperty("Authorization","Bearer "+token);c.setRequestProperty("Accept","application/json");c.setRequestProperty("Content-Type","application/json");
        c.setRequestProperty("Prefer","return=representation");
        if(body!=null){c.setDoOutput(true);try(OutputStream o=c.getOutputStream()){o.write(body.toString().getBytes(StandardCharsets.UTF_8));}}
        int status=c.getResponseCode();InputStream in=status>=200&&status<300?c.getInputStream():c.getErrorStream();StringBuilder out=new StringBuilder();
        if(in!=null)try(BufferedReader br=new BufferedReader(new InputStreamReader(in,StandardCharsets.UTF_8))){String line;while((line=br.readLine())!=null)out.append(line);}
        c.disconnect();if(status<200||status>=300)throw new Exception(out.length()>0?out.toString():"Request failed ("+status+")");
        if(out.length()==0)return null;return new JSONTokener(out.toString()).nextValue();
    }
    private Object rpc(String name,JSONObject args)throws Exception{return api("/rest/v1/rpc/"+name,"POST",args);}
    private void loadMembers(){
        loading("Messages","Loading Shine World members…");
        io.execute(()->{try{
            Object data=rpc("shine_message_list_members",new JSONObject());
            JSONArray rows=data instanceof JSONArray?(JSONArray)data:new JSONArray();
            members=rows;
            runOnUiThread(()->renderMembers());
        }catch(Exception e){runOnUiThread(()->showError("Members could not load. "+e.getMessage()));}});
    }
    private void showMembers(){selected=null;loadMembers();}
    private void renderMembers(){
        shell("Shine World Messages");
        TextView hint=label("Choose a member to open your private conversation.",13,Color.LTGRAY,false);hint.setPadding(dp(4),0,0,dp(10));root.addView(hint);
        scroll=new ScrollView(this);content=new LinearLayout(this);content.setOrientation(LinearLayout.VERTICAL);scroll.addView(content);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        if(members.length()==0){content.addView(label("No members available.",14,Color.LTGRAY,false));return;}
        for(int i=0;i<members.length();i++){
            JSONObject m=members.optJSONObject(i);if(m==null||userId.equals(m.optString("user_id")))continue;
            LinearLayout card=new LinearLayout(this);card.setOrientation(LinearLayout.VERTICAL);card.setPadding(dp(14),dp(12),dp(14),dp(12));card.setBackgroundColor(PANEL);
            LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(-1,-2);cp.bottomMargin=dp(8);content.addView(card,cp);
            TextView name=label(m.optString("display_name","Shine World Member"),16,GOLD,true);card.addView(name);
            String state=m.optString("status","");String sub=(m.optBoolean("is_online")?"● Online · ":"")+(m.optBoolean("is_admin")?"Admin":m.optBoolean("is_premium")?"Premium":"Free member")+(state.isEmpty()?"":" · "+state);
            TextView meta=label(sub,11,Color.LTGRAY,false);meta.setPadding(0,dp(5),0,dp(8));card.addView(meta);
            Button open=button("Open conversation");open.setOnClickListener(v->{selected=m;loadThread();});card.addView(open);
        }
    }
    private void loadThread(){
        if(selected==null)return;
        String peer=selected.optString("user_id");
        loading(selected.optString("display_name","Conversation"),"Loading conversation…");
        io.execute(()->{try{
            JSONObject args=new JSONObject().put("p_other_user",peer);
            JSONObject state=asObject(rpc("shine_message_thread_state",args));
            JSONArray messages=asArray(rpc("shine_message_get_messages",args));
            JSONObject quota=asObject(rpc("shine_message_remaining",args));
            runOnUiThread(()->renderThread(state,messages,quota));
        }catch(Exception e){runOnUiThread(()->showError("Conversation could not load. "+e.getMessage()));}});
    }
    private JSONObject asObject(Object o){return o instanceof JSONObject?(JSONObject)o:new JSONObject();}
    private JSONArray asArray(Object o){return o instanceof JSONArray?(JSONArray)o:new JSONArray();}
    private void renderThread(JSONObject state,JSONArray messages,JSONObject quota){
        shell(selected.optString("display_name","Conversation"));
        String status=state.optString("status","none");
        if("pending".equals(status)&&!userId.equals(state.optString("requested_by"))){
            Button accept=button("Accept message request");accept.setOnClickListener(v->runRpc("shine_message_accept_request",args("p_other_user",selected.optString("user_id")),this::loadThread));root.addView(accept);
            Button reject=button("Reject request");reject.setOnClickListener(v->runRpc("shine_message_reject_request",new JSONObject().put("p_other_user",selected.optString("user_id")),this::showMembers));root.addView(reject);
        }
        scroll=new ScrollView(this);content=new LinearLayout(this);content.setOrientation(LinearLayout.VERTICAL);content.setPadding(0,dp(8),0,dp(8));scroll.addView(content);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        for(int i=0;i<messages.length();i++){
            JSONObject m=messages.optJSONObject(i);if(m==null||!m.isNull("unsent_at")&&m.has("unsent_at"))continue;
            boolean mine=userId.equals(m.optString("sender_id"));
            TextView bubble=label((mine?"You":"Them")+"\n"+m.optString("body","")+"\n"+m.optString("created_at",""),13,Color.WHITE,false);
            bubble.setPadding(dp(12),dp(10),dp(12),dp(10));bubble.setBackgroundColor(mine?Color.rgb(74,58,28):PANEL);
            LinearLayout.LayoutParams bp=new LinearLayout.LayoutParams(-1,-2);bp.setMargins(mine?dp(36):0,dp(4),mine?0:dp(36),dp(4));content.addView(bubble,bp);
        }
        TextView remaining=label(quota.optBoolean("unlimited")?"Unlimited messages":quota.optInt("remaining",0)+" messages remaining",11,Color.LTGRAY,false);root.addView(remaining);
        composer=new EditText(this);composer.setHint("Write a message…");composer.setTextColor(Color.WHITE);composer.setHintTextColor(Color.GRAY);composer.setMinLines(2);composer.setMaxLines(4);composer.setBackgroundTintList(android.content.res.ColorStateList.valueOf(GOLD));root.addView(composer,new LinearLayout.LayoutParams(-1,-2));
        LinearLayout actions=new LinearLayout(this);Button send=button("Send message");actions.addView(send,new LinearLayout.LayoutParams(0,dp(48),1));root.addView(actions);
        boolean blocked="blocked".equals(status)||"rejected".equals(status)||("pending".equals(status)&&!userId.equals(state.optString("requested_by")));
        composer.setEnabled(!blocked&& (quota.optBoolean("unlimited")||quota.optInt("remaining",0)>0));send.setEnabled(composer.isEnabled());
        send.setOnClickListener(v->{String body=composer.getText().toString().trim();if(body.isEmpty())return;send.setEnabled(false);io.execute(()->{try{Object result=rpc("shine_send_message",new JSONObject().put("p_recipient",selected.optString("user_id")).put("p_body",body));if(result==null)throw new Exception("Server did not confirm the message.");runOnUiThread(()->{composer.setText("");loadThread();});}catch(Exception e){runOnUiThread(()->{send.setEnabled(true);Toast.makeText(this,"Send failed: "+e.getMessage(),Toast.LENGTH_LONG).show();});}});});
        if("blocked".equals(status)||"rejected".equals(status))remaining.setText("This conversation is "+status+".");
    }
    private JSONObject args(String key,String value){JSONObject o=new JSONObject();try{o.put(key,value);}catch(Exception ignored){}return o;}
    private interface Done{void run();}
    private void runRpc(String name,JSONObject args,Done done){io.execute(()->{try{rpc(name,args);runOnUiThread(done::run);}catch(Exception e){runOnUiThread(()->Toast.makeText(this,e.getMessage(),Toast.LENGTH_LONG).show());}});}
    private void showError(String message){shell("Messages");TextView t=label(message,13,Color.WHITE,false);root.addView(t);}
    @Override protected void onDestroy(){io.shutdown();super.onDestroy();}
}