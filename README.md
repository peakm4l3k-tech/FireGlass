# FireGlass Launcher
Compose TV launcher for Fire TV Stick HD (Android 9). Build with GitHub Actions (see .github/workflows/build.yml)
or open the folder in Android Studio. Output: app/build/outputs/apk/release/app-release.apk

Install:  adb connect <fire-ip>:5555 && adb install -r app-release.apk
Start:    adb shell am start -n com.fireglass.launcher/.MainActivity
