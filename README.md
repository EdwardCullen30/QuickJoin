# QuickJoin - MS Teams Meeting Scanner

A lightweight Android app that extracts Microsoft Teams meeting credentials (Meeting ID and Passcode) from images using OCR and launches the Teams app to join meetings instantly.

## Features

- **Camera Scan**: Point camera at meeting details and capture
- **Image Upload**: Select screenshots or images from gallery
- **OCR Extraction**: Automatically extracts Meeting ID and Passcode using ML Kit
- **Manual Edit**: Review and edit extracted credentials before joining
- **One-Tap Join**: Launches MS Teams directly with pre-filled meeting info

## Tech Stack

- **Language**: Kotlin
- **Min SDK**: 26 (Android 8.0)
- **Target SDK**: 34 (Android 14)
- **UI**: View Binding + Material Design 3
- **Camera**: CameraX
- **OCR**: Google ML Kit Text Recognition (on-device)
- **Async**: Kotlin Coroutines

## Project Structure

```
QuickJoin/
├── app/
│   ├── src/main/
│   │   ├── java/com/quickjoin/
│   │   │   ├── MainActivity.kt      # Main UI controller
│   │   │   ├── OcrProcessor.kt      # OCR and credential extraction
│   │   │   └── TeamsLauncher.kt     # MS Teams deep link launcher
│   │   ├── res/
│   │   │   ├── layout/
│   │   │   │   ├── activity_main.xml    # Main layout with 3 screens
│   │   │   │   └── layout_result.xml    # Result card layout
│   │   │   ├── drawable/            # Vector icons
│   │   │   └── values/              # Colors, strings, themes
│   │   └── AndroidManifest.xml
│   └── build.gradle.kts             # App-level dependencies
├── build.gradle.kts                 # Project-level config
└── settings.gradle.kts
```

## Key Components

### MainActivity.kt
Main activity managing three UI states:
1. **Launch Screen**: Shows app branding with "Scan Meeting" and "Upload Image" buttons
2. **Camera Preview**: Full-screen camera with capture button
3. **Result Card**: Displays extracted credentials with edit capability and join button

Key methods:
- `checkCameraPermissionAndStart()` - Handles camera permission flow
- `launchPhotoPicker()` - Opens system photo picker for image upload
- `handlePickedImage(uri)` - Loads bitmap from URI with EXIF rotation handling
- `captureImage()` - Captures photo from CameraX
- `processOcr(bitmap)` - Sends image to OCR processor
- `joinMeeting()` - Validates and launches Teams

### OcrProcessor.kt
Handles text recognition and credential extraction:
- Uses `TextRecognition.getClient()` with Latin text recognizer
- `processImage(bitmap)` - Main entry point, returns `MeetingCredentials`
- `extractMeetingId(text)` - Regex patterns for meeting ID formats:
  - "Meeting ID: 123 456 7890"
  - "ID: 1234567890"
  - Standalone 9-12 digit numbers
- `extractPasscode(text)` - Regex patterns for passcode formats:
  - "Passcode: abc123"
  - "Password: 123456"
  - "Code:", "Pass:", "PIN:"

### TeamsLauncher.kt
Launches MS Teams with meeting credentials via deep link/intent.

## UI Flow

```
┌─────────────────┐
│  Launch Screen  │
│                 │
│ [Scan Meeting]  │──────► Camera Preview ──► Capture ──┐
│ [Upload Image]  │──────► Photo Picker ───────────────┤
└─────────────────┘                                     │
                                                        ▼
                                               ┌────────────────┐
                                               │  OCR Process   │
                                               └────────┬───────┘
                                                        ▼
                                               ┌────────────────┐
                                               │  Result Card   │
                                               │                │
                                               │ Meeting ID: _  │
                                               │ Passcode: ___  │
                                               │                │
                                               │  [Join Now]    │
                                               │  [Scan Again]  │
                                               └────────────────┘
```

## Dependencies

```kotlin
// CameraX - Camera functionality
androidx.camera:camera-camera2:1.3.0
androidx.camera:camera-lifecycle:1.3.0
androidx.camera:camera-view:1.3.0

// ML Kit - On-device text recognition
com.google.mlkit:text-recognition:16.0.0

// ExifInterface - Image rotation handling
androidx.exifinterface:exifinterface:1.3.7

// Coroutines - Async operations
org.jetbrains.kotlinx:kotlinx-coroutines-android:1.7.3

// Material Design 3
com.google.android.material:material:1.11.0
```

## Permissions

- `CAMERA` - Required for scanning meeting details
- `INTERNET` - Required for ML Kit model downloads (first run)

Note: Image upload uses `PickVisualMedia` contract which doesn't require storage permissions.

## Building

1. Open project in Android Studio
2. Sync Gradle files
3. Run on device/emulator with API 26+

```bash
./gradlew assembleDebug
```

## Version History

- **v1.5** (versionCode 6): Fixed meeting ID extraction for 15+ digit IDs (e.g., `443 872 643 205 22`), increased max length to 16 digits, improved regex patterns for multi-group formats
- **v1.4** (versionCode 5): Bug fixes and stability improvements
- **v1.3** (versionCode 4): Improved OCR accuracy for meeting IDs, added validation warnings, debug logging
- **v1.2** (versionCode 3): Added image upload feature from gallery
- **v1.1** (versionCode 2): Initial camera scan functionality
- **v1.0** (versionCode 1): Initial release

## Adding New Features

### To add new credential patterns:
Edit `OcrProcessor.kt` and add patterns to `extractMeetingId()` or `extractPasscode()` methods.

### To modify UI:
- Main layout: `res/layout/activity_main.xml`
- Colors: `res/values/colors.xml`
- Theme: `res/values/themes.xml`

### To change Teams launch behavior:
Edit `TeamsLauncher.kt` to modify the deep link or intent construction.
