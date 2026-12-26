# SnakeVerse — Android Snake Game

SnakeVerse is a native Android Snake game built with Kotlin and a custom Canvas game engine. It uses no third-party libraries, API keys, backend, or paid services.

## Game features

- Four modes: Classic, Zen (wrap-around walls), Maze (obstacles), and Rush (timed challenge).
- Three difficulty settings.
- Swipe controls and an on-screen directional pad.
- Pause, resume, restart, and return-to-home controls.
- Special pickups: Shield, Slow Time, and 2× Score.
- Local best scores for each mode and an overall best score.
- Local statistics and six achievement milestones.
- Sound effects, vibration, and optional board grid.
- Saves settings and game records on the device.
- Portrait layout, immersive full-screen display, and no internet permission.

## Build an APK with GitHub Actions

1. Download and extract the ZIP file.
2. Create a new empty repository on GitHub.
3. Upload the **contents** of the `SnakeVerse` folder to the repository's root. The `.github/workflows/build-apk.yml` file must remain in that exact location.
4. Open the repository's **Actions** tab.
5. Select **Build SnakeVerse APK**. The first build starts automatically after you push/upload the files. You can also select **Run workflow**.
6. When the workflow finishes successfully, open that workflow run and download the **SnakeVerse-debug-apk** artifact.
7. Extract the downloaded artifact ZIP. It contains `app-debug.apk`, which you can install on an Android device.

If GitHub does not start the workflow after the first upload, open **Actions** and enable workflows for the repository.

## Build locally with Android Studio

1. Open the extracted `SnakeVerse` folder in Android Studio.
2. Use JDK 17 and install Android SDK Platform 35.
3. Let Gradle sync, then select **Build → Build Bundle(s) / APK(s) → Build APK(s)**.
4. The debug APK is generated at `app/build/outputs/apk/debug/app-debug.apk`.

## Project structure

```text
SnakeVerse/
├── .github/workflows/build-apk.yml
├── app/
│   ├── src/main/
│   │   ├── java/com/kk/snakeverse/
│   │   │   ├── MainActivity.kt
│   │   │   └── SnakeGameView.kt
│   │   ├── res/
│   │   └── AndroidManifest.xml
│   ├── build.gradle.kts
│   └── proguard-rules.pro
├── build.gradle.kts
├── gradle.properties
└── settings.gradle.kts
```

## Technical details

- Package / application ID: `com.kk.snakeverse`
- Minimum Android version: Android 6.0 (API 23)
- Compile / target SDK: 35
- Java: 17
- Kotlin: 2.0.21
- Android Gradle Plugin: 8.7.3
- Gradle: 8.9

The included workflow creates a **debug APK**. It is suitable for testing and personal installation. A Play Store release requires a separately signed release build and a private signing key.
