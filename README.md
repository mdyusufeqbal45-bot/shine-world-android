# Shine World — Native Android App

This project is being migrated from the previous WebView wrapper to a real Android application.

- Application ID: `com.shineworld.app`
- App name: Shine World
- Website/backend: https://incognitoo.dpdns.org/
- Authentication: existing Shine World Supabase Auth project
- UI: Android native views (no WebView)

## Current native milestone

- Native sign-in and account creation screens.
- Existing Shine World email/password authentication.
- Encrypted local storage for the Supabase access and refresh tokens.
- Session restoration and native account/sign-out screens.

This is the foundation, not yet a full feature-parity release. Posts, stories, Messenger, calls, games, OmniStudio, Premium and Admin will be migrated as native modules in subsequent tested milestones. The app does not load the website inside a WebView.

## Build

Pushes to `main` trigger the GitHub Actions APK build. The APK is published as a workflow artifact.
