# Shine World Android APK

- Application ID: `com.shineworld.app`
- Website: https://incognitoo.dpdns.org/
- Main experience: Android WebView connected to the live Shine World website.
- Push notifications and Android notification channels are handled by the native Android layer.

## Website feature updates

Website features such as Story frames and sharing, the web notification panel, PWA/web-app icon, and other website UI are served from the live website. Once a website deployment is live, the APK's WebView receives those same website updates without copying the entire website source into this repository or rebuilding the APK.

Native Android-specific items (launcher icon, Android notification channels/badges, permissions, navigation, and WebView behavior) remain maintained in this repository separately.

## Build

Pushes to `main` trigger the GitHub Actions APK build. The APK is published as a workflow artifact.
