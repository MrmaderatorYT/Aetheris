# Aetheris

Aetheris is an offline flying adventure across five floating realms. Glide through wind rings, ride updrafts and collect ten crystals of light to open the final portal. The game supports English and Ukrainian, saves progress locally and tracks your best completion times.

## Download

The [GitHub release](https://github.com/MrmaderatorYT/Aetheris/releases/latest) includes the signed Android APK, signed Android App Bundle and SHA-256 checksums.

- **APK** — Download it on an Android 5.0 or newer device, open it and follow Android's installation prompts.
- **AAB** — A signed publishing bundle for distribution services. This release targets API 34. New mobile submissions to Google Play require [API 36 or higher](https://support.google.com/googleplay/android-developer/answer/11926878?hl=en-US-u-mu-fahrenhe).

## Build from source

Use JDK 17 and Android SDK Platform 36. Configure the SDK through Android Studio or set `ANDROID_HOME` to the SDK directory. On Windows, use `gradlew.bat` in place of `./gradlew`.

```sh
./gradlew :android:assembleDebug
./gradlew :android:assembleRelease :android:bundleRelease
./gradlew :desktop:run
```

The Android commands write outputs to `android/build/outputs/`. Release builds from source require a separate signing step. Align the APK with Android SDK Build Tools' `zipalign`, sign it with `apksigner` and sign the AAB with JDK `jarsigner`. Keep the signing key and credentials private, and reuse the same signing key for future updates to the GitHub APK.

The `core/` module contains the game, `android/` and `desktop/` provide the platform launchers, and `store/` contains the listing text and graphics.
