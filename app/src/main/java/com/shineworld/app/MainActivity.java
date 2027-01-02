package com.shineworld.app;

import android.app.Activity;
import android.app.PendingIntent;
import android.app.RemoteAction;
import android.graphics.drawable.Icon;
import android.Manifest;
import android.content.pm.PackageManager;
import android.webkit.PermissionRequest;
import android.os.Bundle;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.content.Intent;
import android.net.Uri;
import android.content.ContentValues;
import android.provider.MediaStore;
import android.util.Base64;
import java.io.OutputStream;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.Button;
import android.widget.TextView;
import android.widget.LinearLayout;
import android.view.Gravity;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;
import android.widget.ProgressBar;
import android.widget.Toast;
import androidx.security.crypto.EncryptedSharedPreferences;
import androidx.security.crypto.MasterKey;
import org.json.JSONObject;

public class MainActivity extends Activity {
    private static final String HOME = "https://incognitoo.dpdns.org/";
    private WebView web;
    private FrameLayout appFrame;
    private View callPipView;
    private TextView pipTitle;
    private TextView pipStatus;
    private AppUpdateHelper appUpdateHelper;
    private boolean exitArmed = false;
    private boolean returningHome = false;
    private static volatile boolean nativeCallActive = false;
    private static volatile MainActivity currentActivity;
    private static final int NATIVE_MIC_PERMISSION_REQUEST = 703;
    private String pendingNativeCallCallback;
    private String pendingIncomingCallId;
    private String pendingIncomingCallerId;
    private boolean pendingIncomingCallDecline;
    private final Runnable resetExitArm = () -> exitArmed = false;
    private ProgressBar progress;
    private SwipeRefreshLayout swipeRefresh;
    // Tracks scrollable webpage containers, including nested divs inside linked pages.
    private volatile boolean pageCanScrollUp = false;
    private android.webkit.ValueCallback<Uri[]> fileCallback;
    private static final int FILE_CHOOSER = 701;
    private static final int WEB_PERMISSION_REQUEST = 702;
    private PermissionRequest pendingWebPermission;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable authSync = new Runnable() {
        @Override public void run() {
            if (web != null) {
                web.evaluateJavascript("(function(){try{for(let i=0;i<localStorage.length;i++){let k=localStorage.key(i);if(k&&k.startsWith('sb-')&&k.endsWith('-auth-token')){let v=JSON.parse(localStorage.getItem(k));if(v&&v.access_token&&v.user&&v.user.id)return JSON.stringify({access_token:v.access_token,refresh_token:v.refresh_token||'',user_id:v.user.id});}}}catch(e){}return '';})()", value -> {
                    if (value != null && !value.equals("null") && !value.equals("\"\"")) {
                        try {
                            String raw = value;
                            if (raw.startsWith("\"") && raw.endsWith("\"")) raw = new org.json.JSONTokener(raw).nextValue().toString();
                            JSONObject session = new JSONObject(raw);
                            MasterKey key = new MasterKey.Builder(MainActivity.this).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build();
                            android.content.SharedPreferences prefs = EncryptedSharedPreferences.create(MainActivity.this, "shine_secure_session", key,
                                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM);
                            prefs.edit().putString("access_token", session.optString("access_token"))
                                .putString("refresh_token", session.optString("refresh_token"))
                                .putString("user_id", session.optString("user_id")).apply();
                            ShineApplication.syncToken(MainActivity.this);
                        } catch (Exception ignored) {}
                    }
                });
                handler.postDelayed(this, 12000);
            }
        }
    };

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        pendingIncomingCallId = intent == null ? null : intent.getStringExtra("call_id");
        pendingIncomingCallerId = intent == null ? null : intent.getStringExtra("caller_id");
        pendingIncomingCallDecline = intent != null && intent.getBooleanExtra("decline_incoming_call", false);
        dispatchPendingIncomingCall(0);
    }

    private void dispatchPendingIncomingCall(int attempt) {
        String callId = pendingIncomingCallId;
        if (callId == null || callId.isEmpty() || web == null) return;
        String function = pendingIncomingCallDecline ? "shineDeclineIncomingCall" : "shineAutoAcceptIncomingCall";
        web.evaluateJavascript("(typeof window." + function + " === 'function')", value -> {
            if (!"true".equals(value)) {
                if (attempt < 40) handler.postDelayed(() -> dispatchPendingIncomingCall(attempt + 1), 500);
                return;
            }
            String id = JSONObject.quote(callId);
            if (pendingIncomingCallDecline) {
                String caller = JSONObject.quote(pendingIncomingCallerId == null ? "" : pendingIncomingCallerId);
                web.evaluateJavascript("window.shineDeclineIncomingCall(" + id + "," + caller + ");", null);
            } else web.evaluateJavascript("window.shineAutoAcceptIncomingCall(" + id + ");", null);
            pendingIncomingCallId = null;
            pendingIncomingCallerId = null;
            pendingIncomingCallDecline = false;
        });
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        currentActivity = this;
        pendingIncomingCallId = getIntent() == null ? null : getIntent().getStringExtra("call_id");
        pendingIncomingCallerId = getIntent() == null ? null : getIntent().getStringExtra("caller_id");
        pendingIncomingCallDecline = getIntent() != null && getIntent().getBooleanExtra("decline_incoming_call", false);
        getWindow().setStatusBarColor(android.graphics.Color.rgb(8,13,28));
        getWindow().setNavigationBarColor(android.graphics.Color.BLACK);
        getWindow().getDecorView().setSystemUiVisibility(0);
        appFrame = new FrameLayout(this);
        web = new WebView(this);
        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(100);
        progress.setProgressTintList(android.content.res.ColorStateList.valueOf(android.graphics.Color.rgb(224,183,83)));
        FrameLayout.LayoutParams bar = new FrameLayout.LayoutParams(-1, dp(3));
        appFrame.addView(web, new FrameLayout.LayoutParams(-1,-1));
        appFrame.addView(progress, bar);
        createCallPipView();
        appUpdateHelper = new AppUpdateHelper(this);
        swipeRefresh = new SwipeRefreshLayout(this);
        swipeRefresh.setColorSchemeColors(android.graphics.Color.rgb(224,183,83));
        swipeRefresh.setOnChildScrollUpCallback((parent, child) -> web != null && (pageCanScrollUp || web.getScrollY() > 0 || web.canScrollVertically(-1)));
        swipeRefresh.setOnRefreshListener(() -> { if (web != null) web.reload(); else swipeRefresh.setRefreshing(false); });
        swipeRefresh.addView(appFrame, new android.view.ViewGroup.LayoutParams(-1,-1));
        setContentView(swipeRefresh);

        WebSettings settings = web.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setDatabaseEnabled(true);
        settings.setLoadsImagesAutomatically(true);
        settings.setJavaScriptCanOpenWindowsAutomatically(false);
        settings.setSupportMultipleWindows(false);
        settings.setMediaPlaybackRequiresUserGesture(true);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(true);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true);
        web.addJavascriptInterface(new AuthBridge(), "ShineAndroid");
        web.setWebViewClient(new WebViewClient() {
            @Override public void onPageStarted(WebView view, String url, android.graphics.Bitmap favicon) {
                super.onPageStarted(view, url, favicon);
                exitArmed = false;
                handler.removeCallbacks(resetExitArm);
            }
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri uri = request.getUrl();
                String scheme = uri.getScheme();
                if ("https".equalsIgnoreCase(scheme) || "http".equalsIgnoreCase(scheme)) {
                    // Keep website navigation, media links and external destinations inside this APK.
                    return false;
                }
                try { startActivity(new Intent(Intent.ACTION_VIEW, uri)); } catch (Exception ignored) {}
                return true;
            }
            @Override public void onReceivedError(WebView view, WebResourceRequest request, android.webkit.WebResourceError error) {
                super.onReceivedError(view, request, error);
                if (request.isForMainFrame()) {
                    if (swipeRefresh != null) swipeRefresh.setRefreshing(false);
                    progress.setVisibility(View.GONE);
                }
            }
            @Override public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view,url);
                // Let native pull-to-refresh know when the actual page or a nested scroll container is above its top.
                view.evaluateJavascript("(function(){try{if(window.__shinePullScrollInstalled)return;window.__shinePullScrollInstalled=true;function update(t){let can=false;try{const root=document.scrollingElement||document.documentElement;if(root&&root.scrollTop>0)can=true;let e=t&&t.nodeType===1?t:t&&t.parentElement;while(e&&!can){const s=getComputedStyle(e),oy=s.overflowY;if((oy==='auto'||oy==='scroll'||oy==='overlay')&&e.scrollHeight>e.clientHeight+1&&e.scrollTop>0)can=true;e=e.parentElement;}if(window.ShineAndroid&&ShineAndroid.setPageCanScrollUp)ShineAndroid.setPageCanScrollUp(!!can);}catch(x){}}document.addEventListener('touchstart',e=>update(e.target),true);document.addEventListener('scroll',e=>update(e.target===document?document.scrollingElement:e.target),true);window.addEventListener('scroll',()=>update(document.scrollingElement),true);document.addEventListener('touchend',()=>update(document.scrollingElement),true);update(document.scrollingElement);}catch(e){}})();", null);

                progress.setVisibility(View.GONE);
                if (swipeRefresh != null) swipeRefresh.setRefreshing(false);
                view.evaluateJavascript("(function(){try{document.querySelectorAll('a[target=\\\"_blank\\\"]').forEach(a=>a.setAttribute('target','_self'));const mo=new MutationObserver(()=>document.querySelectorAll('a[target=\\\"_blank\\\"]').forEach(a=>a.setAttribute('target','_self')));mo.observe(document.documentElement,{childList:true,subtree:true});window.open=function(u){if(u)location.href=u;return window;};}catch(e){}})();", null);
                if ("incognitoo.dpdns.org".equalsIgnoreCase(Uri.parse(url).getHost())) {
                    // APK-only polish: compact the hero action buttons and reveal Admin controls
                    // only when the website has verified the signed-in Supabase user as an admin.
                    view.evaluateJavascript("(function(){try{" +
                        "if(!document.getElementById('shine-apk-ui-tune')){" +
                        "const st=document.createElement('style');st.id='shine-apk-ui-tune';" +
                        "st.textContent='#home .hero-actions{gap:7px!important;flex-wrap:wrap!important}#home .hero-actions>.btn{font-size:12px!important;padding:8px 11px!important;min-height:34px!important;border-radius:11px!important;line-height:1.15!important}#home .hero-actions>.game-launch{font-size:11px!important;padding:7px 10px!important;min-height:34px!important;border-radius:11px!important;gap:5px!important}#home .hero-actions>.game-launch .game-launch-icon{font-size:15px!important}';document.head.appendChild(st);}" +
                        "const fab=document.getElementById('adminFab'),badge=document.getElementById('adminBadge'),drawer=document.getElementById('adminPanel'),backdrop=document.getElementById('adminBackdrop');" +
                        "function syncAdmin(){const ok=!!(badge&&!badge.hidden&&document.getElementById('signedInPanel')&&!document.getElementById('signedInPanel').hidden);" +
                        "if(fab){if(fab.hidden===ok)fab.hidden=!ok;const fd=ok?'':'none';if(fab.style.display!==fd)fab.style.display=fd;const ah=ok?'false':'true';if(fab.getAttribute('aria-hidden')!==ah)fab.setAttribute('aria-hidden',ah);}" +
                        "if(!ok){if(drawer){if(drawer.classList.contains('open'))drawer.classList.remove('open');if(drawer.getAttribute('aria-hidden')!=='true')drawer.setAttribute('aria-hidden','true');if(drawer.style.display!=='none')drawer.style.display='none';}if(backdrop){if(backdrop.classList.contains('open'))backdrop.classList.remove('open');if(backdrop.style.display!=='none')backdrop.style.display='none';}}" +
                        "else{if(drawer&&drawer.style.display!=='')drawer.style.display='';if(backdrop&&backdrop.style.display!=='')backdrop.style.display='';}}" +
                        "syncAdmin();if(!window.__shineApkAdminObserver){const obs=new MutationObserver(syncAdmin);obs.observe(document.body,{subtree:true,childList:true,attributes:true,attributeFilter:['hidden','class','style']});window.__shineApkAdminObserver=obs;}" +
                        "}catch(e){console.log('Shine APK UI tune',e);}})();", null);
                    view.evaluateJavascript("(function(){try{if(!window.db||!db.auth)return;let savedStyle=null,savedClose=null,gateActive=false;const drawer=document.getElementById('memberDrawer'),close=document.getElementById('closeMember');function gate(){if(!drawer)return;if(!gateActive){savedStyle=drawer.getAttribute('style');savedClose=close?close.style.display:null;gateActive=true;}drawer.style.cssText+=';position:fixed!important;inset:0!important;width:100vw!important;max-width:none!important;height:100dvh!important;max-height:none!important;transform:none!important;z-index:99999!important;overflow-y:auto!important;border-radius:0!important;';drawer.classList.add('open');drawer.setAttribute('aria-hidden','false');if(close)close.style.display='none';document.body.style.overflow='hidden';}function release(){if(!drawer||!gateActive)return;if(savedStyle===null)drawer.removeAttribute('style');else drawer.setAttribute('style',savedStyle);drawer.classList.remove('open');drawer.setAttribute('aria-hidden','true');if(close&&savedClose!==null)close.style.display=savedClose;document.body.style.overflow='';savedStyle=null;savedClose=null;gateActive=false;}db.auth.getSession().then(({data})=>{if(data&&data.session)release();else gate();}).catch(gate);db.auth.onAuthStateChange((event,session)=>{if(session)release();else if(event==='SIGNED_OUT')gate();});}catch(e){console.log('Shine login gate',e);}})();", null);
                }
                handler.removeCallbacks(authSync);
                authSync.run();
                dispatchPendingIncomingCall(0);
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override public void onProgressChanged(WebView view, int value) {
                progress.setProgress(value);
                progress.setVisibility(value >= 100 ? View.GONE : View.VISIBLE);
            }
            @Override public void onPermissionRequest(PermissionRequest request) {
                runOnUiThread(() -> {
                    String host = request.getOrigin() == null ? "" : request.getOrigin().getHost();
                    if (!"incognitoo.dpdns.org".equalsIgnoreCase(host)) {
                        request.deny();
                        return;
                    }
                    boolean needsCamera = false, needsMic = false, unsupported = false;
                    for (String resource : request.getResources()) {
                        if (PermissionRequest.RESOURCE_VIDEO_CAPTURE.equals(resource)) needsCamera = true;
                        else if (PermissionRequest.RESOURCE_AUDIO_CAPTURE.equals(resource)) needsMic = true;
                        else unsupported = true;
                    }
                    if (unsupported || (!needsCamera && !needsMic)) {
                        request.deny();
                        return;
                    }
                    boolean cameraOk = !needsCamera || checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED;
                    boolean micOk = !needsMic || checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
                    if (cameraOk && micOk) {
                        java.util.ArrayList<String> allowed = new java.util.ArrayList<>();
                        if (needsCamera) allowed.add(PermissionRequest.RESOURCE_VIDEO_CAPTURE);
                        if (needsMic) allowed.add(PermissionRequest.RESOURCE_AUDIO_CAPTURE);
                        request.grant(allowed.toArray(new String[0]));
                    } else {
                        if (pendingWebPermission != null) pendingWebPermission.deny();
                        pendingWebPermission = request;
                        java.util.ArrayList<String> ask = new java.util.ArrayList<>();
                        if (needsCamera && !cameraOk) ask.add(Manifest.permission.CAMERA);
                        if (needsMic && !micOk) ask.add(Manifest.permission.RECORD_AUDIO);
                        requestPermissions(ask.toArray(new String[0]), WEB_PERMISSION_REQUEST);
                    }
                });
            }
            @Override public boolean onShowFileChooser(WebView view, android.webkit.ValueCallback<Uri[]> callback, FileChooserParams params) {
                if (fileCallback != null) fileCallback.onReceiveValue(null);
                fileCallback = callback;
                Intent intent = params.createIntent();
                try { startActivityForResult(intent, FILE_CHOOSER); }
                catch (Exception e) { fileCallback = null; Toast.makeText(MainActivity.this, "Unable to open file picker", Toast.LENGTH_SHORT).show(); return false; }
                return true;
            }
        });
        appUpdateHelper.checkForUpdateOnLaunch(() -> {
            if (web == null || isFinishing()) return;
            if (state != null) web.restoreState(state);
            else web.loadUrl(HOME);
        });
    }

    static void clearNativeCallActive() {
        nativeCallActive = false;
    }

    static void dispatchNativeEndFromNotification() {
        nativeCallActive = false;
        MainActivity activity = currentActivity;
        if (activity == null) return;
        activity.runOnUiThread(() -> {
            if (activity.web != null) activity.web.evaluateJavascript(
                "window.shineEndActiveCallFromPip&&window.shineEndActiveCallFromPip();", null);
        });
    }

    static void dispatchNativeMuteState(boolean muted) {
        MainActivity activity = currentActivity;
        if (activity == null) return;
        activity.runOnUiThread(() -> {
            if (activity.web != null) activity.web.evaluateJavascript(
                "window.shineSetNativeMuteFromSystem&&window.shineSetNativeMuteFromSystem(" + muted + ");", null);
        });
    }

    static void dispatchNativePeerState(String peerId, String state) {
        MainActivity activity = currentActivity;
        if (activity == null) return;
        activity.runOnUiThread(() -> {
            if (activity.web != null) activity.web.evaluateJavascript(
                "window.__shineNativePeerState&&window.__shineNativePeerState(" + JSONObject.quote(peerId) + "," + JSONObject.quote(state) + ");", null);
        });
    }

    private void deliverNativeResult(String callbackId, boolean ok, String value) {
        if (web == null || callbackId == null) return;
        String script = "window.__shineNativeCallResolve&&window.__shineNativeCallResolve("
            + JSONObject.quote(callbackId) + "," + (ok ? "true" : "false") + "," + JSONObject.quote(value == null ? "" : value) + ");";
        runOnUiThread(() -> { if (web != null) web.evaluateJavascript(script, null); });
    }

    private void startNativeCallService(String callbackId) {
        try {
            nativeCallActive = true;
            Intent intent = new Intent(this, NativeCallService.class);
            intent.setAction(NativeCallService.ACTION_START);
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(intent); else startService(intent);
            waitForNativeEngine(callbackId, 0);
        } catch (Exception e) {
            nativeCallActive = false;
            deliverNativeResult(callbackId, false, e.getMessage());
        }
    }

    private void waitForNativeEngine(String callbackId, int attempt) {
        NativeWebRtcEngine engine = NativeCallService.getEngine();
        if (engine != null && NativeCallService.isEngineReady()) {
            deliverNativeResult(callbackId, true, "ready");
            return;
        }
        if (attempt >= 80) {
            deliverNativeResult(callbackId, false, "Native audio engine initialization timed out.");
            return;
        }
        handler.postDelayed(() -> waitForNativeEngine(callbackId, attempt + 1), 125);
    }

    private class AuthBridge {
        @JavascriptInterface public boolean isNativeApp() { return false; }
        @JavascriptInterface public void setPageCanScrollUp(boolean canScrollUp) { pageCanScrollUp = canScrollUp; }
        @JavascriptInterface public void saveStoryJpeg(String base64, String callbackId) {
            try {
                if (base64 == null || base64.isEmpty()) throw new IllegalArgumentException("Story image data is empty.");
                byte[] bytes = Base64.decode(base64, Base64.DEFAULT);
                if (bytes.length == 0 || bytes.length > 12 * 1024 * 1024) throw new IllegalArgumentException("Story JPEG is empty or too large.");
                ContentValues values = new ContentValues();
                values.put(MediaStore.Images.Media.DISPLAY_NAME, "Shine-World-Story-" + System.currentTimeMillis() + ".jpg");
                values.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg");
                if (Build.VERSION.SDK_INT >= 29) {
                    values.put(MediaStore.Images.Media.RELATIVE_PATH, android.os.Environment.DIRECTORY_PICTURES + "/Shine World");
                    values.put(MediaStore.Images.Media.IS_PENDING, 1);
                }
                Uri uri = getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
                if (uri == null) throw new IllegalStateException("Android could not create the image file.");
                try (OutputStream output = getContentResolver().openOutputStream(uri)) {
                    if (output == null) throw new IllegalStateException("Could not open the image file.");
                    output.write(bytes);
                    output.flush();
                } catch (Exception writeError) {
                    getContentResolver().delete(uri, null, null);
                    throw writeError;
                }
                if (Build.VERSION.SDK_INT >= 29) {
                    ContentValues ready = new ContentValues();
                    ready.put(MediaStore.Images.Media.IS_PENDING, 0);
                    getContentResolver().update(uri, ready, null, null);
                }
                runOnUiThread(() -> {
                    Toast.makeText(MainActivity.this, "Story saved to Pictures/Shine World", Toast.LENGTH_LONG).show();
                    if (web != null && callbackId != null) web.evaluateJavascript("window.__shineStorySaveResolve&&window.__shineStorySaveResolve(" + JSONObject.quote(callbackId) + ",true," + JSONObject.quote(uri.toString()) + ");", null);
                });
            } catch (Exception error) {
                String message = error.getMessage() == null ? "Could not save Story JPEG." : error.getMessage();
                runOnUiThread(() -> {
                    Toast.makeText(MainActivity.this, "Story save failed: " + message, Toast.LENGTH_LONG).show();
                    if (web != null && callbackId != null) web.evaluateJavascript("window.__shineStorySaveResolve&&window.__shineStorySaveResolve(" + JSONObject.quote(callbackId) + ",false," + JSONObject.quote(message) + ");", null);
                });
            }
        }
        @JavascriptInterface public void startNativeCall(String callbackId) {
            runOnUiThread(() -> {
                if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                    pendingNativeCallCallback = callbackId;
                    requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, NATIVE_MIC_PERMISSION_REQUEST);
                } else startNativeCallService(callbackId);
            });
        }
        @JavascriptInterface public void nativeCreatePeer(String peerId, String iceJson, String callbackId) {
            NativeWebRtcEngine engine = NativeCallService.getEngine();
            if (engine == null) { deliverNativeResult(callbackId, false, "Native audio engine is not running."); return; }
            engine.createPeer(peerId, iceJson, new NativeWebRtcEngine.Callback() {
                @Override public void success(String value) { deliverNativeResult(callbackId, true, value); }
                @Override public void error(String message) { deliverNativeResult(callbackId, false, message); }
            });
        }
        @JavascriptInterface public void nativeCreateOffer(String peerId, String callbackId) {
            NativeWebRtcEngine engine = NativeCallService.getEngine();
            if (engine == null) { deliverNativeResult(callbackId, false, "Native audio engine is not running."); return; }
            engine.createOffer(peerId, new NativeWebRtcEngine.Callback() {
                @Override public void success(String value) { deliverNativeResult(callbackId, true, value); }
                @Override public void error(String message) { deliverNativeResult(callbackId, false, message); }
            });
        }
        @JavascriptInterface public void nativeCreateAnswer(String peerId, String callbackId) {
            NativeWebRtcEngine engine = NativeCallService.getEngine();
            if (engine == null) { deliverNativeResult(callbackId, false, "Native audio engine is not running."); return; }
            engine.createAnswer(peerId, new NativeWebRtcEngine.Callback() {
                @Override public void success(String value) { deliverNativeResult(callbackId, true, value); }
                @Override public void error(String message) { deliverNativeResult(callbackId, false, message); }
            });
        }
        @JavascriptInterface public void nativeSetRemoteDescription(String peerId, String descriptionJson, String callbackId) {
            NativeWebRtcEngine engine = NativeCallService.getEngine();
            if (engine == null) { deliverNativeResult(callbackId, false, "Native audio engine is not running."); return; }
            engine.setRemoteDescription(peerId, descriptionJson, new NativeWebRtcEngine.Callback() {
                @Override public void success(String value) { deliverNativeResult(callbackId, true, value); }
                @Override public void error(String message) { deliverNativeResult(callbackId, false, message); }
            });
        }
        @JavascriptInterface public void nativeClosePeer(String peerId) {
            NativeWebRtcEngine engine = NativeCallService.getEngine();
            if (engine != null) engine.closePeer(peerId);
        }
        @JavascriptInterface public void nativeGetAudioLevel(String peerId, String callbackId) {
            NativeWebRtcEngine engine = NativeCallService.getEngine();
            if (engine == null) { deliverNativeResult(callbackId, false, "Native audio engine is not running."); return; }
            engine.getAudioLevel(peerId, new NativeWebRtcEngine.Callback() {
                @Override public void success(String value) { deliverNativeResult(callbackId, true, value); }
                @Override public void error(String message) { deliverNativeResult(callbackId, false, message); }
            });
        }
        @JavascriptInterface public void nativeSetMicEnabled(boolean enabled) {
            NativeWebRtcEngine engine = NativeCallService.getEngine();
            if (engine != null) engine.setMicEnabled(enabled);
        }
        @JavascriptInterface public void nativeEndCall() {
            NativeWebRtcEngine engine = NativeCallService.getEngine();
            if (engine != null) engine.closeAll();
            callEnded();
        }
        @JavascriptInterface public void callStarted() {
            nativeCallActive = true;
            runOnUiThread(() -> {
                try {
                    Intent intent = new Intent(MainActivity.this, NativeCallService.class);
                    intent.setAction(NativeCallService.ACTION_START);
                    if (Build.VERSION.SDK_INT >= 26) startForegroundService(intent); else startService(intent);
                } catch (Exception e) { android.util.Log.e("ShineWorldCall", "Could not start call service", e); }
            });
        }
        @JavascriptInterface public void outgoingCallRinging(String peerName) {
            runOnUiThread(() -> {
                updateCallPipState(peerName, "Calling…");
                try { startService(new Intent(MainActivity.this, NativeCallService.class).setAction(NativeCallService.ACTION_OUTGOING_RING)); } catch (Exception e) { android.util.Log.e("ShineWorldCall", "Outgoing ringtone start failed", e); }
            });
        }
        @JavascriptInterface public void outgoingCallAnswered(String peerName) {
            runOnUiThread(() -> {
                updateCallPipState(peerName, "Connecting…");
                try { startService(new Intent(MainActivity.this, NativeCallService.class).setAction(NativeCallService.ACTION_RING_STOP)); } catch (Exception ignored) {}
            });
        }
        @JavascriptInterface public void callConnected(String peerName) {
            runOnUiThread(() -> {
                updateCallPipState(peerName, "Call connected");
                try { startService(new Intent(MainActivity.this, NativeCallService.class).setAction(NativeCallService.ACTION_RING_STOP)); } catch (Exception ignored) {}
            });
        }
        @JavascriptInterface public void callEnded() {
            nativeCallActive = false;
            runOnUiThread(() -> { try { stopService(new Intent(MainActivity.this, NativeCallService.class)); } catch (Exception ignored) {} });
        }

        @JavascriptInterface public void onAuthChanged(String json) {
            try {
                JSONObject s = new JSONObject(json);
                MasterKey key = new MasterKey.Builder(MainActivity.this).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build();
                android.content.SharedPreferences prefs = EncryptedSharedPreferences.create(MainActivity.this, "shine_secure_session", key,
                    EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                    EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM);
                prefs.edit().putString("access_token", s.optString("access_token"))
                    .putString("refresh_token", s.optString("refresh_token"))
                    .putString("user_id", s.optString("user_id")).apply();
                ShineApplication.syncToken(MainActivity.this);
            } catch (Exception ignored) {}
        }
    }

    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == NATIVE_MIC_PERMISSION_REQUEST) {
            String callback = pendingNativeCallCallback;
            pendingNativeCallCallback = null;
            boolean granted = grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED;
            if (granted) startNativeCallService(callback);
            else deliverNativeResult(callback, false, "Microphone permission is required for audio calls.");
            return;
        }
        if (requestCode == WEB_PERMISSION_REQUEST && pendingWebPermission != null) {
            boolean ok = true;
            for (int result : grantResults) if (result != PackageManager.PERMISSION_GRANTED) ok = false;
            if (ok) {
                java.util.ArrayList<String> allowed = new java.util.ArrayList<>();
                for (String resource : pendingWebPermission.getResources()) {
                    if (PermissionRequest.RESOURCE_VIDEO_CAPTURE.equals(resource) && checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) allowed.add(resource);
                    if (PermissionRequest.RESOURCE_AUDIO_CAPTURE.equals(resource) && checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) allowed.add(resource);
                }
                if (!allowed.isEmpty()) pendingWebPermission.grant(allowed.toArray(new String[0])); else pendingWebPermission.deny();
            } else pendingWebPermission.deny();
            pendingWebPermission = null;
        }
    }

    private boolean isHomeUrl(String url) {
        try {
            Uri uri = Uri.parse(url);
            return "incognitoo.dpdns.org".equalsIgnoreCase(uri.getHost())
                && (uri.getPath() == null || uri.getPath().isEmpty() || "/".equals(uri.getPath()));
        } catch (Exception ignored) { return false; }
    }
    private int dp(int v) { return (int)(v * getResources().getDisplayMetrics().density + .5f); }
    @Override protected void onResume() { super.onResume(); if (web != null) { web.onResume(); handler.removeCallbacks(authSync); authSync.run(); } if (appUpdateHelper != null) appUpdateHelper.onResume(); }
    @Override protected void onUserLeaveHint() {
        super.onUserLeaveHint();
        if (nativeCallActive && Build.VERSION.SDK_INT >= 26 && !isInPictureInPictureMode()) {
            try {
                android.app.PictureInPictureParams.Builder builder = new android.app.PictureInPictureParams.Builder()
                    .setAspectRatio(new android.util.Rational(16, 9));
                if (Build.VERSION.SDK_INT >= 26) builder.setActions(buildCallPipActions());
                enterPictureInPictureMode(builder.build());
            } catch (Exception ignored) {}
        }
    }
    private void createCallPipView() {
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.HORIZONTAL);
        panel.setGravity(Gravity.CENTER_VERTICAL);
        panel.setPadding(dp(14), dp(9), dp(10), dp(9));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.rgb(28, 39, 49));
        bg.setCornerRadius(dp(18));
        bg.setStroke(dp(1), Color.rgb(76, 94, 108));
        panel.setBackground(bg);
        LinearLayout labels = new LinearLayout(this);
        labels.setOrientation(LinearLayout.VERTICAL);
        labels.setGravity(Gravity.CENTER_VERTICAL);
        pipTitle = new TextView(this);
        pipTitle.setText("Shine World call");
        pipTitle.setTextColor(Color.WHITE);
        pipTitle.setTextSize(14);
        pipTitle.setTypeface(null, android.graphics.Typeface.BOLD);
        pipStatus = new TextView(this);
        pipStatus.setText("Call active");
        pipStatus.setTextColor(Color.LTGRAY);
        pipStatus.setTextSize(11);
        labels.addView(pipTitle);
        labels.addView(pipStatus);
        panel.addView(labels, new LinearLayout.LayoutParams(0, -2, 1));
        Button end = new Button(this);
        end.setText("End");
        end.setTextColor(Color.WHITE);
        end.setTextSize(12);
        end.setAllCaps(false);
        end.setBackgroundTintList(android.content.res.ColorStateList.valueOf(Color.rgb(225, 0, 84)));
        end.setOnClickListener(v -> {
            Intent stop = new Intent(this, NativeCallService.class);
            stop.setAction(NativeCallService.ACTION_END_NOTIFICATION);
            try { if (Build.VERSION.SDK_INT >= 26) startForegroundService(stop); else startService(stop); } catch (Exception e) { android.util.Log.e("ShineWorldCall", "PiP end action failed", e); }
        });
        panel.addView(end, new LinearLayout.LayoutParams(dp(64), dp(42)));
        callPipView = panel;
        callPipView.setVisibility(View.GONE);
        appFrame.addView(callPipView, new FrameLayout.LayoutParams(-1, -1));
    }

    private void updateCallPipState(String name, String state) {
        if (pipTitle != null) pipTitle.setText(name == null || name.isEmpty() ? "Shine World call" : name);
        if (pipStatus != null) pipStatus.setText(state == null || state.isEmpty() ? "Call active" : state);
    }

    @Override public void onPictureInPictureModeChanged(boolean inPip, android.content.res.Configuration newConfig) {
        super.onPictureInPictureModeChanged(inPip, newConfig);
        if (web != null) web.setVisibility(inPip ? View.GONE : View.VISIBLE);
        if (progress != null) progress.setVisibility(inPip ? View.GONE : View.VISIBLE);
        if (callPipView != null) callPipView.setVisibility(inPip ? View.VISIBLE : View.GONE);
        if (inPip && swipeRefresh != null) swipeRefresh.setEnabled(false);
        else if (swipeRefresh != null) swipeRefresh.setEnabled(true);
    }

    private java.util.List<RemoteAction> buildCallPipActions() {
        Intent mute = new Intent(this, NativeCallService.class);
        mute.setAction(NativeCallService.ACTION_TOGGLE_MUTE);
        PendingIntent mutePending = PendingIntent.getService(this, 8201, mute,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Intent end = new Intent(this, NativeCallService.class);
        end.setAction(NativeCallService.ACTION_END_NOTIFICATION);
        PendingIntent endPending = PendingIntent.getService(this, 8202, end,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        RemoteAction muteAction = new RemoteAction(
            Icon.createWithResource(this, android.R.drawable.ic_lock_silent_mode),
            "Mute microphone", "Mute or unmute the call microphone", mutePending);
        RemoteAction endAction = new RemoteAction(
            Icon.createWithResource(this, android.R.drawable.ic_menu_close_clear_cancel),
            "End call", "End the active Shine World call", endPending);
        return java.util.Arrays.asList(muteAction, endAction);
    }

    @Override protected void onPause() { handler.removeCallbacks(authSync); if (web != null && !nativeCallActive) web.onPause(); super.onPause(); }
    @Override protected void onSaveInstanceState(Bundle out) { if (web != null) web.saveState(out); super.onSaveInstanceState(out); }
    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode,resultCode,data);
        if (requestCode == FILE_CHOOSER && fileCallback != null) {
            Uri[] result = WebChromeClient.FileChooserParams.parseResult(resultCode,data);
            fileCallback.onReceiveValue(result);
            fileCallback = null;
        }
    }
    @Override public void onBackPressed() {
        if (web == null) { super.onBackPressed(); return; }
        String current = web.getUrl();
        boolean atHome = current == null || isHomeUrl(current);
        if (!atHome && web.canGoBack()) {
            web.goBack();
            exitArmed = false;
            handler.removeCallbacks(resetExitArm);
            return;
        }
        if (!atHome) {
            web.loadUrl(HOME);
            exitArmed = false;
            handler.removeCallbacks(resetExitArm);
            return;
        }
        if (web.getScrollY() > 0) {
            web.evaluateJavascript("window.scrollTo({top:0,behavior:'smooth'});", null);
            exitArmed = true;
            handler.removeCallbacks(resetExitArm);
            handler.postDelayed(resetExitArm, 2500);
            return;
        }
        if (!exitArmed) {
            exitArmed = true;
            Toast.makeText(this, "আবার Back চাপলে Shine World বন্ধ হবে", Toast.LENGTH_SHORT).show();
            handler.removeCallbacks(resetExitArm);
            handler.postDelayed(resetExitArm, 2500);
            return;
        }
        handler.removeCallbacks(resetExitArm);
        super.onBackPressed();
    }
    @Override protected void onDestroy() {
        if (currentActivity == this) currentActivity = null;
        handler.removeCallbacks(authSync);
        if (appUpdateHelper != null) appUpdateHelper.destroy();
        if (web != null) { web.removeJavascriptInterface("ShineAndroid"); web.destroy(); web = null; }
        super.onDestroy();
    }
}
