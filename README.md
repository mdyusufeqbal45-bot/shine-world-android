# Shine World — Android App

A lightweight Android WebView application for the live Shine World website.

- App name: Shine World — Android App
- Application ID: `com.shineworld.app`
- Website: https://incognitoo.dpdns.org/
- Independent from the OmniStudio 3D Pro Android project.

## Build
Pushes to `main` trigger the Android APK workflow. The APK is published as a GitHub Actions artifact. A tagged release (for example `v1.0.0`) also creates a GitHub Release with the APK attached.

The app loads the live website; login and site data remain managed by the website.
