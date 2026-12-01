# Flux Metal Detector

Flux is a native Android app that uses the phone’s magnetometer to look for changes in the magnetic field. It plots the field strength in microteslas (µT) over the last 20 seconds and marks spikes with an amber diamond. The alert tone rises in pitch as the field moves farther from the calibrated baseline.

## Use the app

1. Open Flux and tap **Start scanning**.
2. Hold the phone still and away from metal while it calibrates.
3. Move the phone slowly past the object you want to check. An amber marker and a tone indicate a field change that crossed the spike threshold.
4. Lower the threshold to catch smaller changes, or raise it to reduce alerts from background fluctuations. Use **Calibrate baseline** if you move to a different area.

Flux opens in full screen. Tap **Show bars** to restore the Android status and navigation bars. **Try demo data** shows simulated readings on devices without an available magnetometer.

A spike can come from nearby ferromagnetic material, a magnet, electronics, or a change in the local magnetic field. Detection range depends on the phone and the object. Readings are processed on the device, and the app requires no Android permissions or account.

## Build the APK

The app runs on Android 6.0 (API 23) and later. Use Android Studio or a terminal with JDK 17, Android SDK Platform 35, and Android Build Tools 35.0.1. Android Studio can install the SDK packages from SDK Manager. For a terminal build, set `ANDROID_HOME` to your SDK directory.

Open the repository folder in Android Studio, let Gradle sync, and run the `app` configuration. To build from a terminal, run the command for your operating system from the repository root.

```bash
./gradlew :app:assembleDebug
```

```powershell
.\gradlew.bat :app:assembleDebug
```

The APK is written to `app/build/outputs/apk/debug/app-debug.apk`. Install it on a connected Android device with Android Studio or `adb install app/build/outputs/apk/debug/app-debug.apk`.

For distribution, use Android Studio’s **Build → Generate Signed Bundle / APK** and keep the release keystore private. Android updates require the same signing key as the installed version. If a separately signed copy of Flux is already installed, use a matching key or uninstall that copy before installing the debug APK.

## Build on GitHub

The **Build Android APK** workflow builds a debug APK on each push and pull request. It also supports manual runs from the **Actions** tab. After a successful run, download the **Flux-Metal-Detector-debug** artifact and extract the APK.

If you upload the project from a ZIP, extract it first and include the hidden `.github`, `.gitignore`, and `.gitattributes` entries in your commit. The repository should open at the level that contains this README and `settings.gradle`.

## Source files

| File | Purpose |
| --- | --- |
| `app/src/main/java/site/fluxdetector/MainActivity.java` | Android interface, magnetometer input, audio, and demo mode |
| `app/src/main/java/site/fluxdetector/Detector.java` | Baseline calibration, rolling samples, spike detection, and pitch mapping |
| `app/src/main/java/site/fluxdetector/FieldChart.java` | Full-screen chart rendering and spike markers |
| `app/src/main/AndroidManifest.xml` | App entry point, theme, and optional magnetometer feature |
| `app/src/main/res/` | Launcher icon, theme, and alert tone |
| `gradle/wrapper/`, `gradlew`, `gradlew.bat` | Pinned Gradle wrapper for repeatable builds |
| `.github/workflows/android.yml` | GitHub Actions build and APK artifact |
