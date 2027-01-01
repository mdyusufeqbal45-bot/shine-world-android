package com.shineworld.app;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.DownloadManager;
import android.content.*;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.Settings;
import android.widget.Toast;
import org.json.JSONObject;
import java.io.*;
import java.net.*;

public final class AppUpdateHelper {
 private static final String API="https://incognitoo.dpdns.org/api/shine-world-apk";
 private final Activity activity;
 private long downloadId=-1;
 private Uri pendingInstallerUri;
 private boolean receiverRegistered;
 public AppUpdateHelper(Activity activity){
  this.activity=activity;
  IntentFilter filter=new IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE);
  if(Build.VERSION.SDK_INT>=33)activity.registerReceiver(downloadReceiver,filter,Context.RECEIVER_NOT_EXPORTED);
  else activity.registerReceiver(downloadReceiver,filter);
  receiverRegistered=true;
 }
 public void checkForUpdateOnLaunch(Runnable continueIntoApp){
  new Thread(()->{
   try{
    JSONObject response=getJson(API+"?mode=release");
    JSONObject release=response.optJSONObject("release");
    if(release==null){activity.runOnUiThread(continueIntoApp);return;}
    String latest=release.optString("version","");
    long latestCode=release.optLong("version_code",0);
    String installed=getInstalledVersionName();
    long installedCode=getInstalledVersionCode();
    boolean updateAvailable=latestCode>0?latestCode>installedCode:compareVersions(latest,installed)>0;
    if(latest.isEmpty()||!updateAvailable){activity.runOnUiThread(continueIntoApp);return;}
    activity.runOnUiThread(()->{
     if(activity.isFinishing()||activity.isDestroyed())return;
     new AlertDialog.Builder(activity)
      .setTitle("নতুন Shine World আপডেট পাওয়া গেছে")
      .setMessage("বর্তমান ভার্সন: "+installed+"\nনতুন ভার্সন: "+latest+"\n\nএখনই আপডেট করবেন?")
      .setCancelable(false)
      .setNegativeButton("পরে",(dialog,which)->{dialog.dismiss();continueIntoApp.run();})
      .setPositiveButton("এখনই আপডেট",(dialog,which)->{continueIntoApp.run();downloadUpdate();})
      .setOnCancelListener(dialog->continueIntoApp.run())
      .show();
    });
   }catch(Exception ignored){
    activity.runOnUiThread(continueIntoApp);
   }
  }).start();
 }
 private void downloadUpdate(){
  new Thread(()->{try{
   JSONObject data=getJson(API+"?mode=download");String link=data.optString("url","");
   if(link.isEmpty())throw new Exception("Update download link was not provided.");
   activity.runOnUiThread(()->{try{
    DownloadManager manager=(DownloadManager)activity.getSystemService(Context.DOWNLOAD_SERVICE);
    DownloadManager.Request request=new DownloadManager.Request(Uri.parse(link));
    request.setTitle("Shine World update");request.setDescription("Downloading version "+data.optString("version",""));
    request.setMimeType("application/vnd.android.package-archive");
    request.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
    request.setDestinationInExternalFilesDir(activity,Environment.DIRECTORY_DOWNLOADS,"Shine-World-Update.apk");
    downloadId=manager.enqueue(request);
    Toast.makeText(activity,"Update download started. You can continue using Shine World.",Toast.LENGTH_LONG).show();
   }catch(Exception e){Toast.makeText(activity,"Could not start download: "+e.getMessage(),Toast.LENGTH_LONG).show();}});
  }catch(Exception e){activity.runOnUiThread(()->new AlertDialog.Builder(activity).setTitle("Download failed")
   .setMessage(e.getMessage()==null?"Could not prepare the update download.":e.getMessage()).setPositiveButton("OK",null).show());}}).start();
 }
 private JSONObject getJson(String address)throws Exception{
  HttpURLConnection c=(HttpURLConnection)new URL(address).openConnection();c.setRequestMethod("GET");c.setConnectTimeout(15000);c.setReadTimeout(20000);c.setUseCaches(false);
  try{int status=c.getResponseCode();InputStream stream=status>=200&&status<300?c.getInputStream():c.getErrorStream();
   BufferedReader reader=new BufferedReader(new InputStreamReader(stream,"UTF-8"));StringBuilder body=new StringBuilder();String line;
   while((line=reader.readLine())!=null)body.append(line);reader.close();
   if(status<200||status>=300)throw new Exception("Update server returned HTTP "+status+".");
   return new JSONObject(body.toString());
  }finally{c.disconnect();}
 }
 private String getInstalledVersionName(){try{return activity.getPackageManager().getPackageInfo(activity.getPackageName(),0).versionName;}catch(Exception e){return "0";}}
 private long getInstalledVersionCode(){try{android.content.pm.PackageInfo p=activity.getPackageManager().getPackageInfo(activity.getPackageName(),0);return Build.VERSION.SDK_INT>=28?p.getLongVersionCode():p.versionCode;}catch(Exception e){return 0;}}
 private static int compareVersions(String left,String right){
  String[] a=left.split("[^0-9]+"),b=right.split("[^0-9]+");int count=Math.max(a.length,b.length);
  for(int i=0;i<count;i++){long x=i<a.length&&!a[i].isEmpty()?parse(a[i]):0,y=i<b.length&&!b[i].isEmpty()?parse(b[i]):0;if(x!=y)return Long.compare(x,y);}
  return left.compareTo(right);
 }
 private static long parse(String s){try{return Long.parseLong(s);}catch(Exception ignored){return 0;}}
 private final BroadcastReceiver downloadReceiver=new BroadcastReceiver(){
  @Override public void onReceive(Context context,Intent intent){
   if(!DownloadManager.ACTION_DOWNLOAD_COMPLETE.equals(intent.getAction()))return;
   long id=intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID,-1);if(id!=downloadId)return;
   DownloadManager manager=(DownloadManager)activity.getSystemService(Context.DOWNLOAD_SERVICE);
   try{android.database.Cursor cursor=manager.query(new DownloadManager.Query().setFilterById(id));
    if(cursor==null||!cursor.moveToFirst())throw new Exception("Downloaded update could not be found.");
    int status=cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS));cursor.close();
    if(status!=DownloadManager.STATUS_SUCCESSFUL)throw new Exception("Update download did not complete. Please try again.");
    pendingInstallerUri=manager.getUriForDownloadedFile(id);if(pendingInstallerUri==null)throw new Exception("Android could not open the downloaded APK.");
    installDownloadedUpdate();
   }catch(Exception e){Toast.makeText(activity,e.getMessage(),Toast.LENGTH_LONG).show();}
  }
 };
 private void installDownloadedUpdate(){
  if(pendingInstallerUri==null)return;
  if(Build.VERSION.SDK_INT>=26&&!activity.getPackageManager().canRequestPackageInstalls()){
   activity.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+activity.getPackageName())));
   Toast.makeText(activity,"Allow Shine World to install this update, then return to the app.",Toast.LENGTH_LONG).show();return;
  }
  Intent install=new Intent(Intent.ACTION_VIEW);install.setDataAndType(pendingInstallerUri,"application/vnd.android.package-archive");
  install.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_ACTIVITY_NEW_TASK);activity.startActivity(install);
 }
 public void onResume(){if(pendingInstallerUri!=null&&(Build.VERSION.SDK_INT<26||activity.getPackageManager().canRequestPackageInstalls()))installDownloadedUpdate();}
 public void destroy(){if(receiverRegistered){try{activity.unregisterReceiver(downloadReceiver);}catch(Exception ignored){}receiverRegistered=false;}}
}