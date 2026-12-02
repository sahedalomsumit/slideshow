# Slideshow

A quiet little Android app that puts your favorite photos on the home screen and shows the next one every time you unlock the phone.

- Pick up to 30 photos with Android's photo picker, or select a whole folder of images at once.
- Photos are copied into private app storage, so no gallery permission is required and nothing leaves the device.
- Remove individual photos as you review them, or clear the whole rotation in one tap.
- A lightweight live wallpaper advances one photo at every screen-off, so each unlock shows a new photo.
- No accounts, ads, analytics, or background reminders.

## Build

```powershell
$env:JAVA_HOME = "C:\Program Files\Java\jdk-27.0.1.1"
.\gradlew.bat assembleDebug
```

The APK is written to `app/build/outputs/apk/debug/app-debug.apk`. Run `.\gradlew.bat stageInstallable` to also copy it to `app.apk` at the project root.

## How it works

`SlideshowWallpaperService` is a static live wallpaper. The system keeps it alive while it is set as the wallpaper. On `ACTION_SCREEN_OFF` the service advances the stored index, and on the next screen-on it redraws the bitmap with a center-crop. Android does not expose a public API to replace a static wallpaper from the background, so a live wallpaper is the reliable, notification-free way to get this behavior.

The app and the wallpaper service share `SlideshowStore` (SharedPreferences plus files in `filesDir/wallpapers`). Picked images are downscaled to 2880 px on the longest edge and stored as JPEGs so drawing stays fast and memory use stays predictable.

## Design

The UI follows the Document Viewer design system: DM Sans, deep emerald surfaces (`#0A0F0D` / `#111A17` / `#182420`), emerald accents (`#72D4B3`), lime primary actions, 24 dp hero card, 16 dp photo tiles, and the same press/entrance motion helpers.
