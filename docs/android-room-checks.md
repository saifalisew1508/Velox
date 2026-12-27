# Velox 0.37.3 Android verification

## Upgrade checks

Use an isolated Android test profile and builds signed with the same key. Keep the app installed between builds. Start with a paused direct download, a paired download with one saved track, a hidden completed file and a pending HLS quality choice. Keep a copy of the expected file hashes.

1. Install the update over the previous build. Open Downloads. Compare IDs, output URIs, byte counts, track checkpoints, HLS choices and visibility. Also try worker delivery before opening the activity.
2. Resume a paused file from a server that supports Range. Verify the final file hash. Resume a paired job and check that the cached video is reused. A session-only player URL can still require reopening the website.
3. Open Files, rename a completed item and try Open with. Hide a history item and reopen the app. Files should still show it. Verify completion sound and conversion are handled at most once.
4. Check for a synthetic test token in the migrated database and legacy preferences. Valid rows should have no cleartext source. Malformed rows and sources that could not yet be encrypted should remain in their original preferences for recovery.

## Automated checks

Run `gradle :app:assembleDebug :app:testDebugUnitTest -PdeviceApks` and `gradle :app:lintDebug :app:assembleDebugAndroidTest`. The [workflow](../.github/workflows/android.yml) runs them on pushes to main and on pull requests.

The PR device suite uses a disposable Android emulator and the [local HTTP fixture](../scripts/capture-screens.sh). The [restart runner](../scripts/download-restart-tests.sh) force-stops the app between two instrumentation calls. It checks the process ID, worker IDs, Range and If-Range headers, exact final file bytes, cached video reuse and the audio and video streams in the result. A successful test APK build alone does not establish device behavior.

## Commit checklist

Har commit ka link uska exact diff kholta hai. Ye test instructions hain. Actual result ke liye us commit ko include karne wala Actions run dekho.

| Commit | Files | Kyon | Kaise check karein |
|---|---|---|---|
| [6e3b76e](https://github.com/saifalisew1508/Velox/commit/6e3b76e13730cae78e95f612bb0a15d242578d08) | `.github/workflows/android.yml` | Lint ke liye dependency hashes compare kiye. | Inventory ka SHA-256 existing manifest se compare karo. |
| [8dc0028](https://github.com/saifalisew1508/Velox/commit/8dc00283643da7be5a322713c676951d46a8bdb3) | `StreamDownloads.kt`, `StreamPlaylist.kt`, `StreamStore.kt` | Worker, store aur HLS parser ki zimmedariyan alag ki. | StreamPlaylistTest aur LiveTransfersTest chalao. |
| [d335417](https://github.com/saifalisew1508/Velox/commit/d3354179b5fa20b39762f7c5bce47e53feccc21d) | `GeckoBrowser.kt`, `GeckoBrowserPanel.kt`, `GeckoMediaBridge.kt`, `GeckoTab.kt` | Gecko tab state, panel aur message handling alag ki. | BridgePolicyTest aur TabSurfaceTest chalao. |
| [a466941](https://github.com/saifalisew1508/Velox/commit/a466941f2755013331f3f1f9e596880683dfcf92) | `BrowserChrome.kt`, `BrowserMenu.kt`, `StartPage.kt`, `TabGrid.kt` | Home, menu aur tab grid ko toolbar se alag kiya. | Home aur menu kholo, tab swipe karke undo karo. |
| [153da5a](https://github.com/saifalisew1508/Velox/commit/153da5a44f04a5800aa3f36cf284e9a38b3f2419) | `CompactDownloads.kt`, `DownloadEngine.kt`, `MainActivity.kt`, `StreamStore.kt` | Saved file lookup UI thread se hataya. | Open, Open with aur MP4 conversion check karo. |
| [37aeb9b](https://github.com/saifalisew1508/Velox/commit/37aeb9b030a0bf5c9d1bfd528ac7de33270de41e) | `TransferDatabase.java`, `TransferRecords.kt`, `TransferSecrets.kt`, `TransferRecordsTest.kt` | Room records aur crash ke baad import repeat hone se bachane ke liye receipts add ki. | TransferRecordsTest aur TransferSecretsTest chalao. |
| [35f2d6c](https://github.com/saifalisew1508/Velox/commit/35f2d6c12e2c1343e35c56eb9005a8e10942a689) | `PlayerFile.kt`, `SiteDownload.kt`, `StreamDownloads.kt`, `StreamStore.kt`, `TrackCache.kt` | Worker ID aur running status check karke progress likhi. | Purane worker ka update reject hona chahiye. Paused file ka offset preserve hona chahiye. |
| [894b453](https://github.com/saifalisew1508/Velox/commit/894b453e72c3ff90e24597a05f17e6f97c0235d0) | `AppSettings.kt`, `Browser.kt`, `BrowserChrome.kt`, `BrowserMenu.kt`, `BrowserPreferences.kt`, `GeckoBrowser.kt`, `MainActivity.kt`, `SiteDownload.kt`, `VeloxLibrary.kt`, `VoiceInput.kt`, `WallpaperMedia.kt` | Duration aur launcher ke liye named Android constants use kiye. | Lint chalao aur dono launcher icons switch karo. |
| [9f91c93](https://github.com/saifalisew1508/Velox/commit/9f91c93b661283db6790d6d0375179e01da7d0fb) | `GeckoBrowserPanel.kt`, `LocalVideo.kt`, `PlayerFile.kt` | Activity access aur Media3 opt-in fix kiya. Gecko bit flags ka lint exception ek helper tak rakha. | Private tab mein screenshot protection aur player zoom check karo. |
| [d54f818](https://github.com/saifalisew1508/Velox/commit/d54f81801e53b8b7126850649ffcba168dad692d) | `.github/workflows/android.yml` | Har build par lint aur test APK compilation add ki. | Build job mein dono Gradle tasks check karo. |
| [59587ef](https://github.com/saifalisew1508/Velox/commit/59587ef9a2db69256763e88a14b9caeb21c5afaa) | `DownloadEngine.kt`, `MainActivity.kt`, `StreamStore.kt`, `TransferDatabase.java` | Visible list Room changes follow karti hai. Saved files ek query se scan hote hain. | Download pause karke background aur foreground mein jao, phir resume karo. |
| [b7f6adf](https://github.com/saifalisew1508/Velox/commit/b7f6adff60558fdf26ff140d6f8a2a650fb5c052) | `TransferMigrationTest.kt` | Rollback, lock aur interrupted cleanup ki device coverage add ki. | TransferMigrationTest chalao. |
| [750e479](https://github.com/saifalisew1508/Velox/commit/750e479526c1903e65c5bf9adeb03219e696747e) | `DownloadRestartTest.kt`, `scripts/capture-screens.sh`, `scripts/download-restart-tests.sh` | Do processes mein direct aur paired resume test add kiya. | Fixture script mein exact bytes aur dono MP4 tracks verify karo. |
| [f29d355](https://github.com/saifalisew1508/Velox/commit/f29d355de291a386bdbb4d56bba4ab8a05048229) | `.github/workflows/android.yml`, `ScreenshotTest.kt`, `scripts/capture-screens.sh` | PR par device suite enable ki aur UI expectations update ki. | PR job mein restart, glass, HTTP warning, quality aur HLS checks dekho. |
| [b113b8e](https://github.com/saifalisew1508/Velox/commit/b113b8e26befb5d2df086835b7f72cc6efa9dc85) | `.github/workflows/android.yml` | Pinned ktfmt se review ke liye diff banaya. | Formatter checksum aur changed file list verify karo. |
| [b29c161](https://github.com/saifalisew1508/Velox/commit/b29c16155cf14f496918b2682db661d7abf0da05) | `StreamDownloads.kt`, `StreamPlaylist.kt`, `StreamStore.kt` | Worker aur store ka dense Kotlin expand kiya. | Playlist aur recovery tests chalao. |
| [74d60fd](https://github.com/saifalisew1508/Velox/commit/74d60fd753d1d8713ddbd5ff5d741299693a92e8) | `GeckoBrowser.kt`, `GeckoBrowserPanel.kt`, `GeckoMediaBridge.kt`, `GeckoTab.kt` | Gecko callback formatting alag commit mein rakhi. | Bridge tests aur page switching check karo. |
| [4e6e9c1](https://github.com/saifalisew1508/Velox/commit/4e6e9c1b82ea95e9e94d48bca858ae70358c6f33) | `BrowserChrome.kt`, `BrowserMenu.kt`, `StartPage.kt`, `TabGrid.kt` | Compose menu aur toolbar callbacks readable banaye. | Menu, home aur tabs ki device checks dekho. |
| [62ab88d](https://github.com/saifalisew1508/Velox/commit/62ab88d66550fd3b89950d85205aa8e9fb6d017b) | `.github/workflows/android.yml` | Temporary formatter job hataya. | Workflow mein formatting job aur build dependency dono absent hone chahiye. |
| [0d51e43](https://github.com/saifalisew1508/Velox/commit/0d51e43e309d470b3c5cb767d0a4ce99c369cc30) | `StreamDownloads.kt`, `StreamSource.kt` | HTTP, segment aur muxing code worker se alag kiya. | TrackCacheTest aur TransferRetryTest chalao. |
| [605f1a3](https://github.com/saifalisew1508/Velox/commit/605f1a3751db49a0ca0aac0ade4899631f75e50d) | `GeckoBrowser.kt`, `GeckoSessionDelegates.kt` | Session delegates ko browser lifecycle se alag kiya. | Child window kholo, tab switch karo aur private history check karo. |
| [dc1f65b](https://github.com/saifalisew1508/Velox/commit/dc1f65b7ef939dfa09f70304325a0589faa43c7a) | `BrowserChrome.kt`, `BrowserViewport.kt` | Gecko view, progress aur media overlay alag kiye. | Private autofill, pull-to-refresh aur media button check karo. |
| [5b87d1f](https://github.com/saifalisew1508/Velox/commit/5b87d1ff211818eb79db337cbbc108a3a448b49f) | `TransferMigrationTest.kt`, `TransferDatabase.java`, `TransferRecords.kt`, `scripts/download-restart-tests.sh` | Purane Room schema aur per-download flags ka migration add kiya. | TransferMigrationTest ke paanch cases chalao, including schema upgrade. |
| [5fe52da](https://github.com/saifalisew1508/Velox/commit/5fe52daeb4b4f83cae0f7b045897276d7e5cf203) | `AppSettings.kt`, `DownloadEngine.kt`, `MainActivity.kt`, `StreamStore.kt` | Hidden history aur completion events Room par move kiye. | History se entry hatao, Files mein check karo, relaunch par duplicate notification nahi aani chahiye. |
| [40fa5ac](https://github.com/saifalisew1508/Velox/commit/40fa5ac025c7944ee154edf4bf7bb1e116bf324a) | `README.md`, `app/build.gradle.kts`, `docs/android-security.md`, `releases/0.37.3.md` | Version aur migration notes update kiye. | Version name 0.37.3, code 45 aur matching note verify karo. |
| Guide | `docs/android-room-checks.md` | Review aur testing ke steps ek jagah rakhe. | Commit links, filenames aur test methods compare karo. |
