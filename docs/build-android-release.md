# Android release build

```bash
cd apps/android

# Bump versionCode / versionName in app/build.gradle.kts first

./gradlew :app:bundleRelease     # Google Play upload (AAB)
./gradlew :app:assembleRelease   # APK for testing on a device
```

Android ships through Google Play only. See `AGENTS.md` for the Play release steps and for publishing `latest.json` afterwards.
