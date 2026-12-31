package com.shineworld.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Bundle;
import android.content.Intent;
import android.net.Uri;
import android.graphics.Color;
import android.graphics.Typeface;
import android.view.Gravity;
import android.widget.*;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class StoryActivity extends Activity {
    private static final String BASE = "https://qqmvhfabsnhhckvadvrd.supabase.co";
    private static final String KEY = "sb_publishable_B4Z9v9UCHHQYrn8NEQ5BTw_HF9KoN3s";
    private static final int GOLD = Color.rgb(224,183,83), BG = Color.rgb(13,15,20), PANEL = Color.rgb(26,29,37);
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private LinearLayout list;
    private String token, userId;
    private Uri selectedImageUri;
    private TextView selectedImageStatus;

    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setStatusBarColor(BG); getWindow().setNavigationBarColor(BG);
        // Read the same encrypted session created by MainActivity.
        try {
            androidx.security.crypto.MasterKey mk = new androidx.security.crypto.MasterKey.Builder(this).setKeyScheme(androidx.security.crypto.MasterKey.KeyScheme.AES256_GCM).build();
            android.content.SharedPreferences sp = androidx.security.crypto.EncryptedSharedPreferences.create(this,"shine_secure_session",mk,
                androidx.security.crypto.EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                androidx.security.crypto.EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM);
            token=sp.getString("access_token",""); userId=sp.getString("user_id","");
        } catch(Exception e) { token=""; userId=""; }
        render(); loadStories();
    }
    private int dp(int x){return (int)(x*getResources().getDisplayMetrics().density+.5f);}
    private TextView label(String s,int size,int color,boolean bold){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);if(bold)t.setTypeface(Typeface.DEFAULT,Typeface.BOLD);return t;}
    private Button btn(String s){Button b=new Button(this);b.setText(s);b.setAllCaps(false);b.setTextColor(Color.BLACK);b.setTypeface(Typeface.DEFAULT,Typeface.BOLD);b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(GOLD));LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,dp(48));p.bottomMargin=dp(10);return b;}
    private void render(){
        LinearLayout page=new LinearLayout(this);page.setOrientation(LinearLayout.VERTICAL);page.setPadding(dp(18),dp(18),dp(18),dp(20));page.setBackgroundColor(BG);
        TextView title=label("SHINE WORLD · STORY LOUNGE",20,Color.WHITE,true);title.setGravity(Gravity.CENTER);page.addView(title);
        TextView sub=label("Your community stories",13,GOLD,false);sub.setGravity(Gravity.CENTER);LinearLayout.LayoutParams sp=new LinearLayout.LayoutParams(-1,-2);sp.bottomMargin=dp(16);page.addView(sub,sp);
        Button compose=btn("＋ Publish a story");compose.setOnClickListener(v->composeStory());page.addView(compose);
        Button refresh=btn("Refresh stories");refresh.setOnClickListener(v->loadStories());page.addView(refresh);
        ScrollView scroll=new ScrollView(this);list=new LinearLayout(this);list.setOrientation(LinearLayout.VERTICAL);scroll.addView(list);page.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        setContentView(page);
    }
    private JSONObject api(String path,String method,JSONObject body) throws Exception {
        HttpURLConnection c=(HttpURLConnection)new URL(BASE+path).openConnection();c.setRequestMethod(method);c.setConnectTimeout(15000);c.setReadTimeout(20000);
        c.setRequestProperty("apikey",KEY);c.setRequestProperty("Authorization","Bearer "+token);c.setRequestProperty("Content-Type","application/json");c.setRequestProperty("Accept","application/json");c.setRequestProperty("Prefer","return=minimal");
        if(body!=null){c.setDoOutput(true);try(OutputStream o=c.getOutputStream()){o.write(body.toString().getBytes(StandardCharsets.UTF_8));}}
        int status=c.getResponseCode();InputStream in=status>=200&&status<300?c.getInputStream():c.getErrorStream();StringBuilder out=new StringBuilder();
        if(in!=null)try(BufferedReader br=new BufferedReader(new InputStreamReader(in,StandardCharsets.UTF_8))){String line;while((line=br.readLine())!=null)out.append(line);}
        c.disconnect();if(status<200||status>=300)throw new Exception(out.length()>0?out.toString():"Request failed ("+status+")");
        if(out.length()==0)return new JSONObject();try{return new JSONObject(out.toString());}catch(Exception ignored){return new JSONObject().put("_array",new JSONArray(out.toString()));}
    }
    private void loadStories(){
        list.removeAllViews();TextView loading=label("Loading stories…",14,Color.LTGRAY,false);list.addView(loading);
        io.execute(()->{try{
            JSONObject response=api("/rest/v1/stories?select=id,user_id,author_name,body,image_path,frame_style,premium_story,created_at,pinned_at,is_hidden,story_likes(user_id),story_comments(id,story_id,user_id,parent_comment_id,author_name,body,created_at,is_hidden,story_comment_likes(user_id))&order=pinned_at.desc.nullslast,created_at.desc&limit=50","GET",null);
            JSONArray rows=response.optJSONArray("_array");if(rows==null)rows=new JSONArray();
            JSONArray visible=new JSONArray();for(int i=0;i<rows.length();i++){JSONObject row=rows.optJSONObject(i);if(row!=null&&!row.optBoolean("is_hidden"))visible.put(row);}JSONArray finalRows=visible;runOnUiThread(()->showStories(finalRows));
        }catch(Exception e){runOnUiThread(()->{list.removeAllViews();list.addView(label("Could not load stories: "+e.getMessage(),13,Color.WHITE,false));});}});
    }
    private void showStories(JSONArray rows){
        list.removeAllViews();if(rows.length()==0){list.addView(label("No stories yet. Be the first to publish one.",14,Color.LTGRAY,false));return;}
        for(int i=0;i<rows.length();i++){JSONObject s=rows.optJSONObject(i);if(s==null)continue;
            LinearLayout card=new LinearLayout(this);card.setOrientation(LinearLayout.VERTICAL);card.setPadding(dp(14),dp(14),dp(14),dp(14));card.setBackgroundColor(PANEL);
            LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(-1,-2);cp.bottomMargin=dp(12);list.addView(card,cp);
            if(!s.optString("pinned_at","").isEmpty()&&!s.isNull("pinned_at")){TextView pin=label("📌 PINNED STORY",11,GOLD,true);card.addView(pin);}
            TextView author=label(s.optString("author_name","Shine World Member"),15,GOLD,true);card.addView(author);
            TextView body=label(s.optString("body",""),15,Color.WHITE,false);body.setPadding(0,dp(8),0,dp(8));card.addView(body);
            String imagePath=s.optString("image_path","");if(!imagePath.isEmpty()&&!s.isNull("image_path")){ImageView image=new ImageView(this);image.setAdjustViewBounds(true);image.setScaleType(ImageView.ScaleType.FIT_CENTER);String imageUrl=BASE+"/storage/v1/object/public/shine-story-images/"+imagePath.replace(" ","%20");new Thread(()->{try{java.net.HttpURLConnection conn=(java.net.HttpURLConnection)new URL(imageUrl).openConnection();conn.setConnectTimeout(10000);conn.setReadTimeout(15000);try(InputStream stream=conn.getInputStream()){android.graphics.Bitmap bitmap=android.graphics.BitmapFactory.decodeStream(stream);runOnUiThread(()->{if(bitmap!=null)image.setImageBitmap(bitmap);});}conn.disconnect();}catch(Exception ignored){} }).start();LinearLayout.LayoutParams imageParams=new LinearLayout.LayoutParams(-1,dp(240));imageParams.bottomMargin=dp(8);card.addView(image,imageParams);}
            TextView date=label(s.optString("created_at",""),10,Color.LTGRAY,false);card.addView(date);
            JSONArray likes=s.optJSONArray("story_likes");boolean liked=false;int likeCount=likes==null?0:likes.length();
            if(likes!=null)for(int j=0;j<likes.length();j++)if(userId.equals(likes.optJSONObject(j).optString("user_id")))liked=true;
            final boolean wasLiked=liked;final String storyId=s.optString("id");
            Button like=btn((liked?"♥ Liked":"♡ Like")+" · "+likeCount);like.setOnClickListener(v->toggleLike(storyId,wasLiked));card.addView(like);
            JSONArray comments=s.optJSONArray("story_comments");JSONArray visibleComments=new JSONArray();if(comments!=null)for(int j=0;j<comments.length();j++){JSONObject item=comments.optJSONObject(j);if(item!=null&&!item.optBoolean("is_hidden"))visibleComments.put(item);}comments=visibleComments;int count=comments.length();
            Button comment=btn("Comments · "+count+"  /  Add comment");comment.setOnClickListener(v->commentStory(storyId));card.addView(comment);
            if(comments!=null)for(int j=0;j<comments.length();j++){JSONObject c=comments.optJSONObject(j);if(c==null||c.optBoolean("is_hidden"))continue;TextView line=label(c.optString("author_name","Member")+": "+c.optString("body",""),12,Color.LTGRAY,false);line.setPadding(dp(6),dp(4),0,dp(4));card.addView(line);}
        }
    }
    private void toggleLike(String storyId,boolean liked){
        io.execute(()->{try{String path="/rest/v1/story_likes?story_id=eq."+URLEncoder.encode(storyId,"UTF-8")+"&user_id=eq."+URLEncoder.encode(userId,"UTF-8");
            if(liked)api(path,"DELETE",null);else api("/rest/v1/story_likes","POST",new JSONObject().put("story_id",storyId).put("user_id",userId));
            runOnUiThread(this::loadStories);
        }catch(Exception e){runOnUiThread(()->Toast.makeText(this,"Like failed: "+e.getMessage(),Toast.LENGTH_LONG).show());}});
    }
    private void composeStory(){
        LinearLayout form=new LinearLayout(this);form.setOrientation(LinearLayout.VERTICAL);form.setPadding(dp(8),dp(4),dp(8),0);
        EditText input=new EditText(this);input.setHint("What would you like to share?");input.setMinLines(3);input.setGravity(Gravity.TOP);form.addView(input);
        Button pick=new Button(this);pick.setText("Choose photo");pick.setAllCaps(false);form.addView(pick);
        selectedImageStatus=label(selectedImageUri==null?"No photo selected":"Photo selected",12,Color.LTGRAY,false);form.addView(selectedImageStatus);
        pick.setOnClickListener(v->{Intent intent=new Intent(Intent.ACTION_OPEN_DOCUMENT);intent.addCategory(Intent.CATEGORY_OPENABLE);intent.setType("image/*");startActivityForResult(intent,4102);});
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Publish a story").setView(form).setNegativeButton("Cancel",null).setPositiveButton("Publish",null).create();
        dialog.setOnShowListener(x->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            String body=input.getText().toString().trim();if(body.isEmpty()&&selectedImageUri==null){Toast.makeText(this,"Write something or choose a photo.",Toast.LENGTH_SHORT).show();return;}
            dialog.dismiss();
            io.execute(()->{try{
                String imagePath=selectedImageUri==null?null:uploadStoryImage(selectedImageUri);
                JSONObject row=new JSONObject();row.put("user_id",userId);row.put("author_name","Member");row.put("body",body.isEmpty()?"📷":body);row.put("image_path",imagePath==null?JSONObject.NULL:imagePath);
                api("/rest/v1/stories","POST",row);
                selectedImageUri=null;
                runOnUiThread(()->{Toast.makeText(this,"Story published.",Toast.LENGTH_SHORT).show();loadStories();});
            }catch(Exception e){runOnUiThread(()->Toast.makeText(this,"Publish failed: "+e.getMessage(),Toast.LENGTH_LONG).show());}});
        }));
        dialog.show();
    }
    private String uploadStoryImage(Uri uri)throws Exception{
        String mime=getContentResolver().getType(uri);if(mime==null||!mime.startsWith("image/"))throw new Exception("Choose a valid image file.");
        String ext=mime.equals("image/png")?".png":mime.equals("image/webp")?".webp":".jpg";
        ByteArrayOutputStream buffer=new ByteArrayOutputStream();
        try(InputStream in=getContentResolver().openInputStream(uri)){if(in==null)throw new Exception("Could not read the selected photo.");byte[] chunk=new byte[8192];int n;while((n=in.read(chunk))>0){buffer.write(chunk,0,n);if(buffer.size()>8*1024*1024)throw new Exception("Photo must be smaller than 8 MB.");}}
        String path=userId+"/"+java.util.UUID.randomUUID()+ext;
        HttpURLConnection c=(HttpURLConnection)new URL(BASE+"/storage/v1/object/shine-story-images/"+path).openConnection();
        c.setRequestMethod("POST");c.setConnectTimeout(20000);c.setReadTimeout(30000);c.setDoOutput(true);
        c.setRequestProperty("apikey",KEY);c.setRequestProperty("Authorization","Bearer "+token);c.setRequestProperty("Content-Type",mime);c.setRequestProperty("x-upsert","false");
        try(OutputStream out=c.getOutputStream()){out.write(buffer.toByteArray());}
        int status=c.getResponseCode();InputStream response=status>=200&&status<300?c.getInputStream():c.getErrorStream();StringBuilder message=new StringBuilder();
        if(response!=null)try(BufferedReader reader=new BufferedReader(new InputStreamReader(response,StandardCharsets.UTF_8))){String line;while((line=reader.readLine())!=null)message.append(line);}
        c.disconnect();if(status<200||status>=300)throw new Exception("Photo upload failed ("+status+"): "+message);
        return path;
    }
    @Override protected void onActivityResult(int requestCode,int resultCode,Intent data){
        super.onActivityResult(requestCode,resultCode,data);
        if(requestCode==4102&&resultCode==RESULT_OK&&data!=null&&data.getData()!=null){
            selectedImageUri=data.getData();
            try{getContentResolver().takePersistableUriPermission(selectedImageUri,data.getFlags()&Intent.FLAG_GRANT_READ_URI_PERMISSION);}catch(Exception ignored){}
            if(selectedImageStatus!=null)selectedImageStatus.setText("Photo selected ✓");
        }
    }
    private void commentStory(String storyId){
        EditText input=new EditText(this);input.setHint("Write a comment");input.setMaxLines(4);
        new AlertDialog.Builder(this).setTitle("Add comment").setView(input).setNegativeButton("Cancel",null).setPositiveButton("Send",(d,w)->{
            String body=input.getText().toString().trim();if(body.isEmpty())return;
            io.execute(()->{try{api("/rest/v1/story_comments","POST",new JSONObject().put("story_id",storyId).put("parent_comment_id",JSONObject.NULL).put("user_id",userId).put("author_name","Member").put("body",body.substring(0,Math.min(500,body.length()))));
                runOnUiThread(()->{Toast.makeText(this,"Comment added.",Toast.LENGTH_SHORT).show();loadStories();});
            }catch(Exception e){runOnUiThread(()->Toast.makeText(this,"Comment failed: "+e.getMessage(),Toast.LENGTH_LONG).show());}});
        }).show();
    }
    @Override protected void onDestroy(){io.shutdown();super.onDestroy();}
}
