# Preserve JavaScript bridge methods invoked reflectively by the WebView.
-keepattributes JavascriptInterface
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}

# Android components and app classes are referenced by the manifest, intents,
# native callbacks, and WebView JavaScript bridge.
-keep class com.shineworld.app.** { *; }

# Preserve WebRTC JNI entry points and native method bindings.
-keepclasseswithmembernames class org.webrtc.** {
    native <methods>;
}

# Keep Firebase messaging service entry points used by Android component lookup.
-keep class com.shineworld.app.ShineFirebaseMessagingService { *; }
