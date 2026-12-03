# Reel Guard

**Keep the conversations. Skip the Reels feed.**

A small, offline Android app that blocks Instagram's main Reels feed while allowing the separate Reel player opened from messages. It covers the bottom Reels button and returns swipe navigation to the previous tab.

Version **1.2** uses black backgrounds, gold controls and accents, and silver text and icons. Instagram itself is not modified. No root access is required.

<img src="docs/assets/reel-guard.png" alt="Reel Guard setup screen in black, gold, and silver" width="320">

## Features

- Covers the bottom Reels button with a disabled **Blocked** control.
- Redirects swipes into the main Reels feed back to the previous non-Reels tab.
- Allows Reels opened in the separate message-shared player.
- Keeps Home, Messages, Search, and Profile available.
- Includes a pause/resume switch.
- Runs locally without internet permission, analytics, or third-party runtime dependencies.

## Requirements

- Android 11 / API 30 or newer.
- The official Instagram app, package `com.instagram.android`.
- Accessibility access enabled for Reel Guard.

Developed against Instagram **457.0.0.55.73**. Instagram versions and account-specific layouts can differ, so compatibility is not universal.

## Install and enable

1. Download `ReelGuard.apk` from the [Releases page](https://github.com/Krecher17/reel-guard/releases).
2. Install it. Android may ask you to allow installation from the app opening the file.
3. Open **Reel Guard** and tap **Enable accessibility**.
4. In Android settings, open **Downloaded apps** or **Installed apps**, select **Reel Guard**, and enable its service.
5. Return to the app, leave **Block the Reels feed** enabled, and open Instagram.

Some Android versions restrict accessibility access for sideloaded apps. If the switch is unavailable, open Reel Guard's system **App info**, use the menu to **Allow restricted settings**, then return to Accessibility settings. Review Android's permission disclosure before enabling access.

To pause, turn off the switch in Reel Guard. To revoke access, disable the service in Android's Accessibility settings. Uninstalling also removes protection.

## How it works

The `AccessibilityService` finds Instagram's bottom navigation view with resource ID `com.instagram.android:id/clips_tab`.

- **Button taps:** an accessibility overlay covers the tab's current bounds and consumes taps. Its position is derived from the live interface rather than fixed coordinates.
- **Swipes:** after the Reels tab remains selected beyond its navigation animation, the service selects the previous non-Reels tab. It tries an accessibility click first, then a gesture at the target tab's current bounds if needed. Retries are bounded.
- **Normal navigation:** taps on other tabs receive a grace period so intermediate animation frames do not cause an unwanted redirect.
- **Shared Reels:** the separate player opened from a message has no bottom navigation tabs, so this blocking rule does not apply there.

The service responds to accessibility events. It has no permanent polling loop, foreground service notification, or wakelock.

## Privacy and permissions

Accessibility access is powerful: Android grants a service the ability to inspect interface elements and perform interactions. Reel Guard uses it to locate Instagram's navigation controls, cover the Reels tab, and select another tab.

- No `INTERNET` permission, account login, backend, advertising, or analytics.
- No stored messages, screenshots, browsing history, or UI-content logs.
- No notification access, device-administrator access, or root access.
- Other apps' interface contents are not traversed. Window changes are used to remove the overlay when Instagram loses focus.

Android's shell service dump exposes content-free diagnostic status: enabled and overlay flags, navigation tab selection, and a blocked-entry counter held only for the service process's lifetime. It contains no message text or media.

## Limitations

- This is a main-Reels-feed blocker, not a complete video or content filter.
- Instagram can briefly display the main Reels page before the selected-tab event is handled and redirected.
- Feed videos, profile Reels, web Instagram, and other Instagram packages are outside the blocking rule.
- The underlying Instagram button and server-side features cannot be removed by this app.
- Changes to Instagram's view IDs, accessibility information, layout, or modal players may require an update. If the expected tab is absent, that screen is left alone.
- This is a voluntary focus aid, not tamper-proof parental control. It can be paused, disabled, or uninstalled.

## Build from source

The app uses Java and native Android views, with no third-party runtime libraries.

| Setting | Value |
| --- | --- |
| Application ID | `local.reelguard` |
| Minimum SDK | 30 / Android 11 |
| Compile and target SDK | 35 |
| Version | 1.2 / version code 3 |
| Android Gradle plugin | 8.7.2 |

### Windows build using local SDK tools

Install JDK 17+ and the Android SDK components **Platform 35** and **Build-Tools 36.0.0**. Put the JDK tools (`java`, `javac`, `jar`, and `keytool`) on `PATH`.

Run from the repository root:

```powershell
.\build-native.ps1 -Sdk "$env:LOCALAPPDATA\Android\Sdk"
```

The script compiles resources and Java, generates DEX, aligns the APK, signs it, and verifies the signature. Output:

```text
build-native/ReelGuard.apk
```

The first build creates `build-native/local-signing.jks`. Keep this signing key private and back it up for future updates. The script's fixed local-build password is a convenience, not a production key-management policy. Signing keys and build outputs are excluded from version control.

Your newly generated signing key will differ from the distributed APK's key. Android requires the same signing key for an in-place update. Otherwise, uninstall the existing app before installing your own build; uninstalling resets Reel Guard's preferences and accessibility setup.

### Android Studio / Gradle

Open the repository in Android Studio and configure SDK 35. The project specifies AGP 8.7.2; Gradle 8.11.1 was available in the development environment. A Gradle wrapper is not included. Use a compatible Gradle installation or generate a wrapper locally.

```powershell
gradle :app:assembleDebug
```

Android Studio's debug build uses its own signing key, so the same update-signature restriction applies.

## Project layout

```text
app/src/main/
  AndroidManifest.xml
  java/local/reelguard/
    MainActivity.java          # Setup, status, pause/resume UI
    TabGuardService.java       # Overlay and swipe redirects
  res/
    drawable/ic_guard.xml     # Black, gold, silver app icon
    values/strings.xml         # Accessibility disclosure
    xml/accessibility_service.xml
build-native.ps1              # Local SDK build and signing
```

## Verification

Interactive checks on a connected Android device verified:

- Tapping the covered Reels button left Messages selected.
- Home-to-Reels and Messages-to-Reels swipes increased the blocked-entry counter and restored the previous tab.
- Search and Profile remained usable without increasing the counter.
- The overlay disappeared outside Instagram.
- Pause/resume changed enabled state correctly.
- Protection remained active after restarting Instagram.
- The message-opened shared-Reel screen was structurally distinct, without bottom navigation tabs, and excluded from the blocking rule.

Version 1.2 changes the visual palette and retains the blocking mechanism. Its APK was compiled, signature-verified, installed, and visually inspected.

These were interactive ADB/device checks, not a standalone automated test suite. ARTEMIS diagnostics timed out in the development environment. Compatibility with every Instagram version or shared-content layout is not claimed.

### Manual regression checklist

1. Enable protection and confirm the bottom Reels tab is covered.
2. Tap the cover and confirm the current tab stays selected.
3. Swipe into Reels from Home and Messages; confirm each attempt returns to the previous tab.
4. Open an existing shared Reel in a conversation and confirm its player remains available.
5. Switch among Home, Messages, Search, and Profile.
6. Leave Instagram and confirm the cover disappears.
7. Pause protection, then resume it and confirm the cover returns.
8. Restart Instagram and repeat the navigation checks.

## Troubleshooting

**Accessibility is not enabled:** enable Reel Guard in Android settings. After an APK update, Android may take a moment to reconnect; reopen Reel Guard to refresh its status.

**The button is covered but swipes are not redirected:** use version 1.1 or newer, confirm protection is enabled, and check that the official supported Instagram package is installed. Changed layouts may need updated detection logic.

**A shared Reel is blocked or navigation behaves unexpectedly:** pause protection and report the Instagram version and navigation path. Do not include private message text or personal media in an issue.

**An APK update fails:** Android can reject a lower version code or a different signing key. Use a build from the same signing lineage, or uninstall before installing a separately signed local build.

## Android references

- [AccessibilityService](https://developer.android.com/reference/android/accessibilityservice/AccessibilityService)
- [Accessibility overlay windows](https://developer.android.com/reference/android/view/WindowManager.LayoutParams#TYPE_ACCESSIBILITY_OVERLAY)
- [View ID reporting](https://developer.android.com/reference/android/accessibilityservice/AccessibilityServiceInfo#FLAG_REPORT_VIEW_IDS)

Reel Guard is an independent project, not affiliated with or endorsed by Instagram or Meta.
