# Screenshot Mapper
<a href="https://github.com/vm2st/screenshot-mapper/blob/main/README.ru.md">🇷🇺RU</a>

Screenshot Mapper is an Android app that converts the current visible Android UI into a black-and-white wireframe map. It uses an Accessibility Service to read on-screen UI element bounds and labels, then renders them as rectangles or circles in a generated PNG image.

The app is designed for UI analysis, layout inspection, accessibility research, and quick visual documentation of app screens.

## Features

- Generates black-and-white wireframe schemes from the current screen.
- Uses Android Accessibility APIs to read visible UI nodes.
- Extracts available element data:
  - screen bounds;
  - text;
  - content description;
  - class name;
  - nesting depth.
- Draws UI elements as:
  - rectangles for regular elements;
  - circles/ovals for likely round image elements.
- Uses grayscale shading based on node depth.
- Saves generated images to the device gallery:

```text
Pictures/ScreenshotMapper
```

- Shows the latest generated schemes in the app.
- Keeps all generated files; the app UI displays only the latest 10 items.
- Supports English and Russian localization.
- Supports light and dark themes.
- Includes quick capture controls:
  - floating accessibility overlay button;
  - persistent notification;
  - in-app toggle to enable or disable both.
- The floating button can be moved and remembers its position.

## Important limitations

Screenshot Mapper does not take a real pixel screenshot. It builds a wireframe from the Accessibility tree exposed by Android and by the currently opened app.

Some apps may expose only partial information. For example, apps with custom-rendered views, WebView content, canvas-based UI, or restricted accessibility nodes may not expose all text or child elements. In such cases Screenshot Mapper can only draw what the system Accessibility API provides.

For full text extraction from non-accessible screens, a future implementation would need MediaProjection-based screenshots plus OCR.

## Requirements

- Android 5.0 or newer.
- Minimum SDK: 21.
- Android Studio with Gradle support.
- Accessibility Service permission enabled by the user.
- Notification permission on Android 13+ if quick capture notifications are needed.

## Installation for users

1. Install the APK on your Android device.
2. Open the app.
3. The app will open Android Accessibility settings.
4. Enable the Screenshot Mapper accessibility service.
5. Return to the app.
6. Use the switch to enable or disable quick capture controls.
7. Open another app and tap the floating **Map** button or the notification action.
8. The generated wireframe will be saved to:

```text
Pictures/ScreenshotMapper
```

## How to use

### Quick capture with floating button

1. Enable the accessibility service.
2. Make sure quick controls are enabled in the app.
3. Open any app you want to inspect.
4. Tap the floating **Map** button.
5. The button hides temporarily, the screen is analyzed, and the wireframe is saved.

### Move the floating button

Press and drag the floating button to another position. The app saves the new position automatically.

### Disable floating button and notification

Open Screenshot Mapper and turn off:

```text
Floating button and notification
```

This does not disable the system Accessibility Service. It only hides quick capture controls.

## Build instructions for developers

Clone or open the project in Android Studio, then run:

```bash
./gradlew clean
./gradlew :app:assembleDebug
```

The debug APK will be generated at:

```text
app/build/outputs/apk/debug/app-debug.apk
```

## Project structure

```text
app/src/main/java/com/vm2st/screenshotmapper/
├── data/
│   └── WireframeRepository.kt
├── domain/
│   ├── CaptureResult.kt
│   └── UiNode.kt
├── presentation/
│   ├── MainActivity.kt
│   └── MainViewModel.kt
└── service/
    └── ScreenAccessibilityService.kt
```

### Main components

- `ScreenAccessibilityService`  
  Reads the active Accessibility tree, manages quick capture notification, and displays the floating overlay button.

- `WireframeRepository`  
  Renders UI nodes into a PNG bitmap and saves it through MediaStore to the public Pictures folder.

- `MainViewModel`  
  Stores UI state and recent generated schemes.

- `MainActivity`  
  Shows service status, quick-control toggle, preview image, share button, and latest generated schemes.

## Permissions

The app uses the following permissions:

```xml
<uses-permission android:name="android.permission.SYSTEM_ALERT_WINDOW" />
<uses-permission android:name="android.permission.POST_NOTIFICATIONS" />
<uses-permission android:name="android.permission.WRITE_EXTERNAL_STORAGE" android:maxSdkVersion="28" />
```

The Accessibility Service is declared with:

```xml
android.permission.BIND_ACCESSIBILITY_SERVICE
```

The app does not silently enable Accessibility permissions. Android requires the user to enable the service manually in system settings.

## Privacy

Screenshot Mapper stores generated wireframe images locally on the device. It does not upload images or Accessibility data to a server.

Generated images are saved to the public gallery folder so the user can view, move, share, or delete them manually.

## Notes for contributors

- New and modified source files should be written in Kotlin.
- Keep the minimum SDK at 21 unless there is a clear reason to change it.
- Do not rely on private Android APIs.
- Be careful with Accessibility data: treat it as sensitive user-visible content.
- Avoid logging captured text or screen structure.
- Keep UI strings in `strings.xml` and provide both English and Russian translations.

## License

Add a license file before publishing the project publicly.
