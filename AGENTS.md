# Masjidly — Agent Standards

## Overview

Masjidly is a **multi-platform app** (iOS native SwiftUI + native Android Kotlin/Compose) with a shared Convex backend. This document defines procedures for local prod builds (APK/AAB), store releases, store release notes, and the in-app update infrastructure.

---

## Repos

| Repo | URL | Purpose |
|------|-----|---------|
| `masjidly` | `github.com/mwijanarko1/masjidly` | App source code (iOS + Android) |
| `Sheffield-Masjids` | `github.com/mwijanarko1/Sheffield-Masjids` | The Masjidly website (`masjidly.com`, `web.masjidly.com`; `sheffieldmasjids.com` redirects), the Convex backend, and `latest.json`. Local checkout: `~/Code/sheffield-masjids` |

---

## Convex account

- **Convex account:** `mikhailspeaks` (team `mikhail-speaks`). The backend project is `sheffield-masjids`, maintained in the Sheffield-Masjids repo.
- This native app consumes that backend. It does not own a separate Convex deployment.
- On Convex CLI 1.50.0 or later, select the named account for this directory with `convex account select mikhailspeaks`. Verify the selected account and team with `convex login status` before backend work.

---

## 1. Version Manifest (`latest.json`)

The apps check for updates by fetching:

```
https://masjidly.com/latest.json
```

Older app builds fetch `https://sheffieldmasjids.com/masjidly/latest.json`, which redirects (308) to the same data. The only source file is `public/masjidly/latest.json` in the website repo. The website hosts no APK: Android comes from Google Play, iOS from the App Store.

Schema (example values):

```json
{
  "android": {
    "version": "1.5.4",
    "versionCode": 20,
    "url": "https://play.google.com/store/apps/details?id=com.mikhailspeaks.masjidly",
    "sha256": "",
    "minVersionCode": 1
  },
  "ios": {
    "version": "1.5.3",
    "build": 1,
    "appStoreUrl": "https://apps.apple.com/app/id6767841833"
  },
  "pub_date": "2026-11-23T19:06:54Z",
  "notes": {
    "en": "New update available",
    "ar": "تحديث جديد متاح",
    "ur": "نیا اپ ڈیٹ دستیاب ہے",
    "id": "Pembaruan baru tersedia"
  }
}
```

### Android update check
- Compares `versionCode` against the installed app's versionCode
- If manifest `versionCode` > installed, prompts the user and opens `android.url` (the Play listing)

### iOS update check
- Compares `version` (semantic, e.g. `1.1.2`) against `CFBundleShortVersionString`
- Ignores build numbers
- If manifest version is newer, prompts user to open App Store

### Publishing the manifest

Do this only **after** the release is live in the store. Otherwise installed apps prompt for an update the store does not offer yet. It pushes to the website's `main` and deploys production, so it needs explicit approval.

```bash
cd ~/Code/sheffield-masjids
git status            # must be clean: the deploy ships the working tree
git switch main && git pull --ff-only
./scripts/publish-masjidly-release.sh \
  --android-version <x.y.z> --android-version-code <n> \
  [--ios-version <x.y.z>] [--ios-build <n>]
bunx wrangler whoami  # profile must be mikhailspeaks
bun run deploy
curl -s https://masjidly.com/latest.json
```

- The script requires both Android options. For an iOS-only release, pass the current live Android values.
- The script updates the version fields and `pub_date`, then commits and pushes `main`. It does not change `notes` or `ios.appStoreUrl`.
- The manifest is bundled at build time, so a push alone does not update the live file. No build or deploy runs appear on the GitHub commits (checked 2026-12-27): deploy with `bun run deploy`.
- Use the `mwijanarko1` GitHub account.

---

## 2. Android local build environment

Do **not** use Android Studio for routine builds. Use Gradle CLI.

Toolchain lives on the internal disk: SDK at `~/Library/Android/sdk`, AVDs at `~/.android/avd`, Gradle home at the default `~/.gradle`. The Seagate drive is not needed.

```bash
export JAVA_HOME="$(brew --prefix openjdk@17)/libexec/openjdk.jdk/Contents/Home"
export ANDROID_HOME="$HOME/Library/Android/sdk"
export PATH="$JAVA_HOME/bin:$ANDROID_HOME/platform-tools:$ANDROID_HOME/emulator:$PATH"
```

- **JDK:** Homebrew `openjdk@17` if missing (`brew install openjdk@17`).
- **Signing:** `apps/android/keystore.properties` (release signing for APK + AAB).
- **Versions:** `apps/android/app/build.gradle.kts` → `versionName` + `versionCode`.

### Prod vs debug

| Goal | Command | Output |
|------|---------|--------|
| **Prod / test-on-device APK** | `./gradlew :app:assembleRelease` | `app/build/outputs/apk/release/app-release.apk` |
| **Play Store upload** | `./gradlew :app:bundleRelease` | `app/build/outputs/bundle/release/app-release.aab` |
| Debug (avoid unless asked) | `./gradlew :app:assembleDebug` | `app/build/outputs/apk/debug/app-debug.apk` |

Default when the user says “build Android” / “install for test”: **release APK**, not debug.

```bash
cd apps/android
./gradlew :app:assembleRelease --no-daemon
adb uninstall com.mikhailspeaks.masjidly   # if INSTALL_FAILED_UPDATE_INCOMPATIBLE
adb install app/build/outputs/apk/release/app-release.apk
```

Reveal artifacts in Finder when asked: `open -R <path-to-apk-or-aab>`.

### Cleanup

After a release (or when asked), delete **stray** APKs:

- Versioned copies left in `apps/android/Masjidly-*.apk`
- Debug APK: `app/build/outputs/apk/debug/app-debug.apk`
- Temp pulls under `.asc/artifacts/**/*.apk`

Keep the current release AAB (and optionally the matching `app-release.apk`) until uploaded/published. Do not leave old versioned APKs lying around in the app repo.

---

## 3. Releasing a New Android Version (Google Play)

Android ships through Google Play only. The website has hosted no APK since July 2026: do not copy APKs into the website repo or add direct download links.

1. Bump `versionCode` in `apps/android/app/build.gradle.kts` (Play rejects a used one), and `versionName` for feature releases.
2. Update What's New and write the store notes to `apps/android/release-notes/<versionName>.txt` (see §4).
3. Build the bundle (environment as in §2):

   ```bash
   cd apps/android && ./gradlew :app:bundleRelease --no-daemon
   # app/build/outputs/bundle/release/app-release.aab
   ```

4. In Play Console (signed in with the `mikhailspeaks` Google account), open Masjidly, then Production, then Create new release. Upload the AAB, paste the notes, then Next and Save.
5. In Publishing overview, submit the change for review. This needs explicit approval: managed publishing is off (checked 2026-12-27), so an approved release goes live to all users automatically.
6. Commit and push the app repo when asked.
7. Once the release is live on Play, publish the manifest (§1).

---

## 4. Release notes (store + What’s New)

Source of truth for copy: in-app What’s New.

| Platform | File |
|----------|------|
| iOS | `Masjidly - Official Masjid Prayer Times/Features/Updates/WhatsNew.swift` |
| Android | `apps/android/.../features/updates/WhatsNew.kt` |

**Rules:**
- Derive store release notes from the **English** What’s New items (and matching locales).
- **No em dashes or en dashes.** Use colons or plain sentences.
- Ship notes in all **four** app languages: `en-GB`, `ar`, `ur`, `id`.
- Android What’s New may omit iOS-only features (e.g. Prayer Focus). Play Store notes follow **Android** What’s New; App Store notes follow **iOS** What’s New.
- Format for quick paste (Play Console / ASC):

```xml
<en-GB>
New logos: Four fresh looks for Masjidly: Dawn, Sky, Afternoon, and Rose.

App icon picker: Choose your favourite logo anytime in Settings.
</en-GB>

<ar>
…matching Arabic What’s New…
</ar>

<ur>
…matching Urdu What’s New…
</ur>

<id>
…matching Indonesian What’s New…
</id>
```

Style: `Title: description` per bullet, blank line between items. Keep `latest.json` `notes` short (“New update available” / locale equivalents) unless asked to expand.

---

## 5. iOS development builds (USB device)

**Default for iOS work:** build and install on the physical iPhone over USB. Do not use the Simulator unless the user asks for it, or the device is unavailable.

```bash
# Resolve the connected device (prefer USB "Top M2" / iPhone XS)
xcrun devicectl list devices

DEVICE_UDID=00008020-000E0D8A1ED8002E   # Top M2 (xcodebuild id)
DEVICE_CORE=345910DF-F6D5-5F02-B28A-DFD703DDA290  # Top M2 (devicectl id)

cd "<repo-root>"
xcodebuild \
  -project "Masjidly - Official Masjid Prayer Times.xcodeproj" \
  -scheme "Masjidly - Official Masjid Prayer Times" \
  -configuration Debug \
  -destination "platform=iOS,id=$DEVICE_UDID" \
  -derivedDataPath ".derivedData-usb" \
  CODE_SIGN_STYLE=Automatic \
  build

APP=".derivedData-usb/Build/Products/Debug-iphoneos/Masjidly - Official Masjid Prayer Times.app"
xcrun devicectl device install app --device "$DEVICE_CORE" "$APP"
xcrun devicectl device process launch --device "$DEVICE_CORE" "mikhailspeaks.Masjidly---Official-Masjid-Prayer-Times"
```

Notes:
- Keep using `.derivedData-usb` so device builds stay separate from simulator DerivedData.
- If the device is locked or untrusted, unlock it and accept the trust prompt, then retry.
- Re-check `devicectl list devices` / `xcodebuild -showdestinations` if IDs change after reconnecting.

---

## 6. Releasing a New iOS Version

1. Bump `MARKETING_VERSION` in Xcode project settings
2. Submit to App Store Connect (What’s New copy: see §4; match iOS `WhatsNew.swift`)
3. Once the version is live on the App Store, publish the manifest (§1) with `--ios-version`

---

## 7. In-App Update Infrastructure

### iOS (`MasjidlyRootView.swift`)
- On launch, calls `AppUpdateChecker.checkForUpdate()`
- Fetches `latest.json` from website
- Compares version via `isVersion(_:newerThan:)` (dotted-numeric comparison)
- Shows system `.alert()` if update available
- "Open App Store" button calls `AppUpdateChecker.openAppStore()`

### Android (`UpdateChecker.kt`)
- `checkForUpdate()` fetches `latest.json`, compares `versionCode`
- Shows an update prompt that opens the Play listing when the manifest `versionCode` is higher
- Auto-checks on launch from `MasjidlyApp`

### Test buttons (development builds only)
- **iOS:** Settings → Development section → "Test Update Prompt"
- **Android:** Settings → Development section → "Test Update Prompt"

Both trigger a live check against `latest.json` (or show a test release if fetch fails).

---

## 8. Version Bumping Rules

- **Android versionCode**: increment by 1 for every build. Used for update comparison.
- **Android versionName** (`build.gradle.kts`): bump for meaningful feature releases.
- **iOS version** (MARKETING_VERSION): bump for App Store releases.
- **iOS build** (CURRENT_PROJECT_VERSION): increment per build, not used for update checks.

---

## 9. Important Paths

### App repo (`mwijanarko1/masjidly`)
```
apps/android/app/build.gradle.kts           # Android versionName + versionCode
apps/android/keystore.properties            # Release signing (APK + AAB)
apps/android/README.md                      # Native Android build instructions
apps/android/PARITY.md                      # iOS ↔ Kotlin parity tracker
apps/android/app/build/outputs/apk/release/app-release.apk
apps/android/app/build/outputs/bundle/release/app-release.aab
Masjidly - Official Masjid Prayer Times/App/MasjidlyRootView.swift  # Update check + alert (iOS)
Masjidly - Official Masjid Prayer Times/Features/Updates/AppUpdateChecker.swift  # Update check logic (iOS)
Masjidly - Official Masjid Prayer Times/Features/Updates/WhatsNew.swift  # iOS What’s New + store notes source
apps/android/.../features/updates/UpdateChecker.kt  # Update check logic (Android)
apps/android/.../features/updates/WhatsNew.kt       # Android What’s New + Play notes source
```

### Website repo (`mwijanarko1/Sheffield-Masjids`)
```
public/masjidly/latest.json                          # Version manifest (only copy)
scripts/publish-masjidly-release.sh                  # Updates the manifest, commits, pushes
src/app/latest.json/route.ts                         # Serves it at masjidly.com/latest.json
wrangler.jsonc                                       # Cloudflare Worker and domains
```

## GitHub account

- **GitHub CLI account:** `mwijanarko1`. Repository: `mwijanarko1/masjidly`.
- Before authorised remote Git or `gh` operations on Mikhail's machine, verify the login with `gh api user --jq .login`. Use the named account, not an unrelated active login.
