# PhotoSort AI — Android project

A dark-mode Android photo organizer prototype built with Kotlin + Jetpack Compose.

## Features in this first build
- Reads local photos through Android MediaStore after explicit permission.
- On-device image labeling with Google ML Kit Image Labeling.
- Smart album filters for people, vehicles, animals, nature, food and documents (based on model labels).
- Perceptual 8x8 image hash to surface likely duplicate images.
- No photo upload or app backend. Image labeling runs on-device. Google Play services may need an internet connection to obtain the ML model the first time.

## Build
1. Open this folder in Android Studio (Hedgehog or newer; current AGP 8.7.3).
2. Allow Gradle sync and install Android SDK Platform 35.
3. Build > Build Bundle(s) / APK(s) > Build APK(s).
4. Install the generated debug APK on the Android phone.

Package: `com.batyrhan.photosortai`
Minimum Android: 8.0 (API 26)

## Current prototype limitations
- Duplicate results are grouped by a compact perceptual hash; visually similar photos may need manual review.
- No automatic deletion is performed. Review and delete files using the phone's gallery/file manager.
- Screenshot detection is not yet implemented as a dedicated classifier; screenshots can still be recognized through their model labels.
- Large libraries are analyzed sequentially and can take time. Keep the app open during the first scan.
