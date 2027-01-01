# LarpDot

LarpDot is an Android app that adds a customizable Dynamic Island style overlay around the front camera cutout. It shows music playback, ongoing notification activities, and flashlight status in a floating pill or compact dots.

## Features

- **Camera cutout alignment:** Detect the cutout and adjust the overlay's size and position manually.
- **Music island:** Show playback information and controls and customize album art and player layout. The visualizer tries Phone Audio, then Shizuku, a song preview, BPM and finally simulated bars. You can turn off Preview and BPM independently.
- **Live activities:** Turn supported ongoing notifications, including progress, navigation, calls, and timers, into island activities.
- **Flashlight island:** Control the torch and show its status in the island. Swipe right or left on the compact pill or dot, then hold to step through supported brightness levels. Moving farther makes the steps repeat faster and change more levels at once. Optional strength outlines show brightness around the compact island and expanded card. Built-in Camera2 boost uses extended brightness controls on supported Pixel devices; enable it in Flashlight settings and grant camera access. No external flashlight app is required.
- **Display controls:** Configure tap behavior, lock screen and screen off visibility, and an app blacklist.
- **Community Catalog** lets you browse custom islands and bundles. Turn on **General layouts only** to find layouts with no linked app. Use the share button beside **Add Island** or **Add Islands** to send a public link without importing the layout.

The app is built with Kotlin, Jetpack Compose, and Material 3 Expressive. It supports Android 8.0 (API 26) and newer.

## Getting started

1. Install Android Studio, JDK 17, and the Android SDK platform for API 37.
2. Open the repository root in Android Studio, or build from the command line:

   ```bash
   ./gradlew assemblePlayDebug
   ```

3. Install the debug build on a connected device or emulator:

   ```bash
   ./gradlew installPlayDebug
   ```

   The APK is also available at `app/build/outputs/apk/play/debug/app-play-debug.apk`.

4. Open LarpDot and follow **Setup** to grant the access needed for the features you want and check the cutout alignment. After setup, switch on the overlay in the top bar.

The overlay works best on a device with a front camera cutout. Use **Settings → Larp configuration → Cutout alignment** if the automatic position needs adjustment.

Under **Settings → Backup**, choose which optional items to restore, then select **Import** or **Paste**. Review the changes before tapping **Restore**. Missing or unchecked lists stay as they are. An empty list in the backup clears the corresponding list on your device. Restoring custom islands removes their device widgets, which you can add again afterward.

### Testing animation performance

Use `./gradlew assembleGithubPerformance` or `./gradlew assemblePlayPerformance` to test frame pacing on a phone. These builds use release optimizations with debugging disabled. They use your local debug key and can update a debug install signed with that key. The APKs are in `app/build/outputs/apk/<flavor>/performance/`.

## Permissions and feature access

| Access | Used for |
| --- | --- |
| Display over other apps | Shows the island above other apps using the standard overlay service. |
| Notification access | Reads media and ongoing notification state for music and live activities. |
| Accessibility service | Shows islands on the lock screen and hides them while the notification shade, Quick Settings or unlock prompt is open. It can also manage the overlay in place of the standard overlay service. |
| Audio access | Phone Audio uses Android’s built-in output visualizer. On Android 13 or newer, Shizuku can capture media playback when the built-in visualizer can’t read the current output. |
| Shizuku (optional) | Open **Setup → Shizuku settings** to grant access and see which features use it. On Android 16 and later, LarpDot automatically hides duplicate Live Updates in the status bar while their islands are active. Silencing entire notification channels, waking the screen during calls, and dynamically hiding right-side status bar icons in priority order (**Appearance → Minimized**) are separate, optional switches. |
| Internet | Fetches optional 30 second music previews from Deezer or iTunes for the audio preview visualizer and looks up synced lyrics on LRCLIB when enabled. |

The setup screen links to the Android settings for notification, overlay, and accessibility access. The flashlight feature requires a device with a camera flash. Boost additionally requires camera permission and supported Pixel vendor controls. Levels through 100% use the standard torch API. Only levels above the standard maximum open a camera session and foreground camera service, with a turn-off action. Returning to 100% or below closes the camera and resumes the standard torch. Camera output buffers are discarded; no photos or videos are saved.

In **Islands → Live Activities → Activities**, enable individual cards for upcoming alarms, calendar events and weak signal. Calendar access is requested when you choose a time window. Hotspot totals use optional Usage Access, and device counts use optional Shizuku access. Under **Islands → Island providers**, approve individual apps to supply cards and music attachments through the [island provider protocol](docs/island-providers.md). **Appearance → Minimized → Motion** controls whether compact islands pause their animations when idle.

In **Islands → Music → Presets**, tap **Classic**, **Mono**, **Vinyl**, **Cover**, **Prism** or **Studio** to change the minimized and expanded player together. Try several looks, then tap **Undo** to return to your starting appearance before leaving the editor or fine-tuning the look. Presets leave your audio sources, gestures and lyrics settings alone.

Use **Add page** in a custom island or Campfire to organize its expanded components. Swipe horizontally or tap a page dot to navigate. A further left swipe on the last page reveals Dismiss. Removing a page moves its contents to the preceding page.

When importing a bundle from the Community Catalog, a share code, or a JSON file, select the islands you want and tap **Add Islands**. Islands that need missing widgets are marked and stay unchecked.

Enable Wi-Fi connection announcements in Live Activities to show when Wi-Fi connects or disconnects.

Turn on **Live Activities → Network speed** to see the faster direction in the island. Expand it for separate download and upload graphs and a shortcut to network settings. It samples device-wide byte counts every two seconds while unlocked. By default it appears at 100 kB/s and hides after six quiet seconds. Turn off **Only during transfers** to keep it visible. The last 30 seconds of samples stay in memory and clear on lock or screen off.

**Campfire** is on by default. Swipe down from the island or camera cutout to open it. Use the search field just below the camera to find personal and work apps. Type `playstore` for Play Store, `cafe` for Café, or `ytm` for YouTube Music. Initials appear after full and partial name matches. As you type, the fire gives way to the results. Tap a result to launch it, hold it to open **App info** for that profile, or press **Go** to open the first match. Clear the search to bring back the fire, agenda, connected accessories, and approved provider cards. You can restore hidden events from the agenda.

To disable the gesture, switch off **Islands → Campfire**. Under **Islands → Campfire → Layout**, turn off **Campfire** to keep just your widgets or turn off **Full width** to set a custom width.

In **Live Activities**, you can pin the clock and battery or enable the lock indicator. Long-press and drag the handle on a notification or calendar card to change its maximum height, or double-tap it to restore automatic sizing.

Turn on **World clock** in Live Activities and search for a city or time zone. While unlocked, the island shows the time there. Expand it to compare both dates and times, step an hour forward or back to plan a call, and tap **Reset** to return to now. The comparison follows daylight saving changes in both places.

Under **Live Activities → Free storage**, choose **5%** or **10%** to see the island when space runs low, or **Always** to keep it visible while unlocked. Expand it to check the used space or open Android's storage settings. LarpDot reads volume totals once a minute without scanning files.

## Development

Run the debug unit tests for both app flavors from the repository root.

```bash
./gradlew testDebugUnitTest
```

For a single suite, use `./gradlew :app:testPlayDebugUnitTest` or `./gradlew :app:testGithubDebugUnitTest`.

To run `EmulatorConnectivityTest`, pass `-e emulatorConnectivity true` to `adb shell am instrument` on a disposable emulator with Wi-Fi connected. The tests toggle Wi-Fi and exercise Android’s network callback limit. The work-profile search test also needs LarpDot installed in both the personal and work profiles.

The main code is in `app/src/main/java/ca/saboor/larpdot/`: `ui/screens/` contains the settings screens, `ui/overlay/` renders the island, and `service/` handles overlay, notification, accessibility, and audio capture services. Build configuration is in `app/build.gradle.kts`.

Release signing uses the `KEYSTORE_PATH`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, and `KEY_PASSWORD` environment variables. Set them to the upload keystore credentials and run `./gradlew bundlePlayRelease` to build `app/build/outputs/bundle/playRelease/app-play-release.aab`.

GitHub Actions signs App Bundles with the `larpdot-upload` alias using `BUNDLE_KEYSTORE_BASE64` and `BUNDLE_KEYSTORE_PASSWORD`. The password protects both the PKCS12 keystore and its key. Each run uploads the bundle as the `larpdot-release-bundle` artifact. `assembleGithubRelease` builds the GitHub Release APK with Full backdrop blur. GitHub releases use the established APK signing key so users can update existing GitHub installations.

Enable **Music → Hide in Music App** and grant **Usage Access** from the adjacent button or App Setup to hide the media island while its active player is open. Only the current media session owner is matched; flashlight and notification islands remain available. Usage events are checked while media is active and the screen is on. Accessibility tracking remains a fallback when usage access is unavailable.
