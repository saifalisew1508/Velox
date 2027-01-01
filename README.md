# Velox • Android, iOS and Windows

## Velox downloads

[Release notes](releases/1.11.0.md) · [Velox 1.11.0 on GitHub](https://github.com/saifalisew1508/Velox/releases/tag/v1.11.0)

| Platform | Velox 1.11.0 | Installation |
| --- | --- | --- |
| Android | [Android packages](https://github.com/saifalisew1508/Velox/releases/tag/v1.11.0#assets) | APKs require release signing. An AAB cannot be installed directly. |
| iOS | [Unsigned IPA](https://github.com/saifalisew1508/Velox/releases/download/v1.11.0/Velox-1.11.0-ios-unsigned.ipa) | Requires signing and provisioning. |
| Windows x64 | [Installer](https://github.com/saifalisew1508/Velox/releases/download/v1.11.0/Velox-1.11.0-windows-x64-setup.exe) · [Portable ZIP](https://github.com/saifalisew1508/Velox/releases/download/v1.11.0/Velox-1.11.0-windows-x64.zip) | Run the installer or extract the ZIP and open Velox.exe. |

Links become available as GitHub publishes each package. iOS uploads separately after Android and Windows.

[**Download latest Velox release**](https://github.com/saifalisew1508/Velox/releases/latest)

[Versioned downloads and changelogs](https://github.com/saifalisew1508/Velox/releases) · [Play Store preparation](PLAY-STORE.md)

Versioned GitHub downloads start with [0.24.0](releases/0.24.0.md). Select a release for a particular version. Versions 0.33.0 and 0.34.0 used different temporary debug certificates. Keep the installed app and its data until you have a migration plan. Only the original signing key can deliver a compatible update for those installations. The Play bundle filename records its signing status. GitHub publishing does not submit to a store.

Prepare a version by incrementing versionCode and versionName in app/build.gradle.kts and adding releases/VERSION.md. Ordinary pushes to main build artifacts. Publication requires a separate release commit. The Android and Windows jobs publish packages and SHA-256 checksums together. The iOS job attaches its packages and separate checksums after simulator testing on the same commit. Published files are never overwritten.

## iOS preview

On an Apple Silicon Mac with Xcode, run `bash ios/build.sh` and optionally `bash ios/smoke.sh` with RUNNER_TEMP set to an empty temporary directory. The app uses UIKit and WebKit on iOS 16+. Extract the arm64 simulator archive and drag Velox.app onto an iPhone simulator. The unsigned device IPA requires appropriate signing and provisioning. This first iOS version supports browsing, visual tabs, direct file downloads and sharing. Advanced Android media detection and extension features are Android-only.

## Android browser menu

The GeckoView menu has four shortcuts. Tap **VPN/DNS** for the active network, VPN profile and DNS controls. **Extensions** opens the manager on the home screen and shows enabled add-on actions on a page. **Ad Blocker** toggles Velox filters. Hold it to edit allowed sites and filter lists. Reload the page after a change. Installed blockers have independent switches. **Night mode** changes the app theme and the color preference sent to websites. Hold it to follow the device theme.

### Connecting a VPN

On an Android 11+ device with IPsec tunnel support, choose **Add VPN profile**. Enter your provider’s server hostname, IKE identity, username and password. Use a server with an Android-trusted certificate. Choose **Save and connect** and approve Android’s prompt if requested. Connecting can replace another VPN and affect other apps. A VPN subscription or server is not included.

Android stores the IKEv2 profile and credentials. Velox stores the server hostname for display. **Disconnect** retains the profile. **Remove profile** deletes it. To change providers, remove the current profile first. Android 13+ exposes the Velox session state. On Android 11 and 12 confirm the connection in Android VPN settings. The menu badge reports any VPN detected on the active network. Android 10 users can open system VPN settings.

### DNS settings

Choose **Configure Secure DNS** to set GeckoView DNS over HTTPS. Max uses the selected resolver without system fallback except for excluded domains. Increased permits fallback. Default lets GeckoView choose. Off uses Android DNS. Testing sends an example.com query directly to the chosen HTTPS endpoint and measures the response time. It checks that endpoint independently of how a particular page resolves. For Android Private DNS, copy a hostname and save it in Android settings. WebView and downloads use Android networking.

**Test active browser DNS** looks up example.com through GeckoView using the applied settings. A cached answer or system fallback can succeed. This test does not identify which resolver answered.

### Appearance and storage

In Customize, adjust Background blur for panels and Liquid glass blur for their controls. For a clear lens over a frosted sheet, try 5 dp background blur and 0 dp liquid blur. Battery Saver disables glass.

Regular tab previews live in memory and refresh as pages render. Choose Settings → Tabs to turn previews off. Settings → Privacy and security → Cache clears previews separately or together with cached web files and temporary media details.

## Android changes on main

**Share a video.** In YouTube, choose **Share → Velox**, or paste a watch, Shorts or youtu.be link in Downloads. Velox opens the page in GeckoView. The picker lists directly supplied formats, including distinct codecs at the same resolution. Filter by Video or Audio. On a video-only row, pick a compatible audio track to combine the files, or save just the video. Select **Show playlist qualities** to inspect a supported clear HLS or DASH playlist before saving.

Only save content you have permission to download. A listed URL can expire or be refused by the host. Use **Refresh** for new links. Treat the contents of **Show link** as private. Velox hides this control in private tabs. Some pages provide no usable direct links. The picker excludes ciphered formats, protected streams and live broadcasts. It does not sign in, replay browser cookies or decipher player signatures.

**Browser settings**

- In **Tabs**, enable groups, then open **Manage groups** in the tab overview. Inactive regular tabs are separated after two weeks. Session restore saves regular groups. Automatic tab expiry is a separate choice.
- **Enhanced Tracking Protection** includes compatibility controls, cookie policies and site exceptions. The site privacy report can toggle protection when Gecko supplies a tracking permission. Reload affected pages after changing settings.
- Under **Delete browsing data**, select individual categories and confirm. **Delete browsing data on quit** applies when you use Quit in the menu. Hiding completed downloads keeps the files and underlying transfer records.
- **Passwords** and **Autofill** use your Android provider. When a form category is disabled, Velox also skips mixed forms containing that category and fields it cannot classify.
- Enable **Listen to page** in **AI controls**, then use **Menu → More → Listen to page → Play** on an article. An installed offline Android voice is required. Text is requested on Play. Close the dialog to stop reading.
- Under **Homepage**, enable **Stories** and supply a trusted public HTTPS RSS or Atom feed. This optional feed uses Android networking in regular home tabs. Velox has no sponsored feed, Mozilla account sync or Firefox telemetry integration.
- Use **Translations** for automatic language pairs, exclusions and unmetered language downloads. **Language** changes the language requested from websites.

## Android development notes

## 0.13.0 • Browser settings and media

Settings includes searchable categories, a home screen editor, per-browser DNS, HTTPS-only mode, site privacy controls and download preferences. Browser Labs controls parallel verification and tab previews. Website language changes Gecko's preferred locales. Some options open Android settings or Mozilla Add-ons. This is an independent GeckoView app with local profiles.

Media candidates include HTML media elements, alternate sources and observed resource URLs. There is no fixed result count. Known ad hosts, duplicates and protected player elements are filtered. Tap a source address to inspect or copy it, including any sensitive URL parameters. Verification prioritizes the player and caches responses for the current page. A complete manifest is reused on the first scan. For a pasted clear HLS master with multiple playable renditions, open **Downloads → Quality**. Batch Resume skips entries waiting for a quality choice.

**Pause** releases the transfer worker. Single-playlist HLS finishes the current segment batch first. **Resume** checks the saved file against the server's byte range and validator, or checks the saved playlist and segment boundary. A changed file or playlist can require an explicit **Restart from beginning**. This discards the old progress. Player and website attachment links are temporary and may require reopening the website after Velox closes.

Velox retries eligible network failures up to three times with increasing delays. Android can suspend long background transfers. If the background time limit is reached, open Velox and tap **Resume**.

### Browser and Android distribution

The GeckoView browser opens with a compact toolbar, selectable search provider, editable shortcuts and separate private tabs. Open the three-dot menu for downloads and settings. Use Extensions for signed Mozilla add-ons or More → Secure DNS for browser DNS. The Passwords shortcut opens Android settings. Firefox account sync is not integrated.

Play a permitted video, then tap the movable media button. Observed qualities are retained in each page session. Successful and failed probes are cached until reload, navigation or Rescan. Media discovery ignores recognized ad containers and blocked domains. Direct downloads and clear VOD HLS are supported, including separate audio groups on Android. Separate-track DASH, live or protected streams and server-denied downloads are not supported. Local MP4 conversion depends on device codecs.

The [Android security review](docs/android-security.md) covers HTTPS defaults, HTTP download prompts, Keystore migration, private downloads and the FFmpeg dependency. See the [change and test guide](docs/android-security-checks.md) for individual commits. New profiles start with HTTPS-Only for all Gecko tabs. Change this in **Settings → Privacy and security → HTTPS-Only Mode** when a site requires HTTP.

### Build and test

Use Gradle 9.6.0, JDK 17 and Android SDK 37.2. Minimum API 29, target 36.

- Run `node scripts/media-bridge.test.cjs` for the simulated media player.
- Run `gradle -PdeviceApks :app:testDebugUnitTest :app:assembleDebug`, then `gradle :app:lintDebug :app:assembleDebugAndroidTest` and `python3 scripts/device_apks.py`. Each test APK must include one Gecko engine. Choose arm64-v8a, armeabi-v7a or x86_64. Pull requests also run [Android migration, restart and UI checks](docs/android-room-checks.md) on the emulator.
- Run `gradle :app:bundleRelease` without the test property for the R8-optimized Play bundle. CI uses bundletool to validate it and estimate compressed delivery sizes. Neither the bundle size nor an extracted universal APK represents a single device download.
- The intermediate CI AAB is unsigned. Check the GitHub Release asset name before local signing. Sign a release with your private upload key using Android Studio Generate Signed Bundle or `jarsigner` before Play Console upload. Keep keys and passwords outside source control. The temporary key used for size measurement never signs the upload bundle. Retain the corresponding mapping file for debugging.
- Verify the signed bundle on a Play internal test track including a 16 KB page-size device before rollout. No automated publication occurs.

## Earlier versions

## 0.2.0: browser and glass interface

Native WebView browser with tab switching, bookmarks, history, desktop mode, cookie controls, and direct DOM media detection. Browser links are handed to the existing download manager for confirmation. HLS/DASH links are identified but not yet transferred or converted. This does not bypass DRM or authentication.

The AGSL glass renderer on Android 13+ refracts a continuous app-generated backdrop with a rounded lens and chromatic edge highlights. Android 10–12 and unsupported shader devices use a gradient glass fallback. Actual webpage pixels are not sampled yet. A theme/liquid-glass setting and Wi-Fi-only download preference are persistent.

## 0.3.0: enriched media discovery

The browser combines DOM media tags, Open Graph, VideoObject JSON-LD, same-origin iframe scanning, resource timing and observed HTTP media-extension requests. Direct files are probed using bounded public HEAD/range requests. Result cards show source title, poster, duration, resolution, MIME/format and file size when available. Public clear HLS/DASH manifests expose variants, estimated size and VOD duration where present. Unknown values remain unknown. HLS/DASH transfer, protected media, arbitrary site extractors and authenticated metadata probes are not implemented. No cookie/auth headers are replayed.

## 0.4.0: preview + screenshot CI

Media previews use the open-source AndroidX Media3 player (progressive media and clear HLS/DASH playback); variant cards show estimated per-quality sizes if duration and bitrate are known. Streaming downloads and conversion are not implemented. No proprietary downloader source code is used.

Every successful Android Build attempts six actual emulator screenshots through an instrumentation test: light browser, transfers, files, settings, dark browser, and media results from a locally generated five-second video fixture. The APK and PNG screenshot archive are separate Actions artifacts. A failed screenshot test fails CI while preserving the APK and partial screenshots, if available.

## 0.5.0

Compact edge-to-edge browser toolbar, draggable media discovery button, site-specific third-party hostname ad blocker and custom domains. VPN settings/status integrate with Android's system VPN, not an embedded provider. WebView does not support Firefox/uBlock extension installation. Clear single-track VOD HLS quality selection queues a foreground WorkManager job, exporting muxed MPEG-TS or simple fragmented MP4 into Downloads. Separate-track DASH/HLS, encrypted streams, live streams, discontinuities, byte ranges and conversion/remuxing are not supported. Downloaded streams appear alongside direct downloads.

## 0.6.0 — playback-first media discovery

The browser samples the primary HTML media element's currentSrc and actual loaded dimensions/duration; previously observed playback URLs remain available until navigation. Network discovery is limited to media MIME hints, video formats and range candidates. Results are validated with bounded HTTP range responses and manifest parsing before enabling download. When actual player URLs verify successfully, unrelated background requests are omitted. Unavailable player sources display a real error instead of an enabled download action. Browser user-agent and origin-only referrer may be forwarded for public requests; cookies, authorization tokens and DRM credentials are not replayed. Direct download and preview share that request context. Native WebView cannot guarantee access to all embedded or protected sources.


## 0.7.0 — Study-style frosted interface and media verification

Uses the Portfolio Study page's neutral light/dark palette, single translucent surfaces and subtle borders. Removes the gradient backdrop and optical shader, including the previous liquid-glass switch. These native surfaces simulate frost over a solid backdrop rather than blurring webpage pixels.

Media detection still prioritizes the actual loaded player URL and remembers observed qualities. Verified direct MP4 files with a complete movie header in the first 128 KiB now expose duration and video dimensions even without DOM metadata; standalone fragments are rejected. Media labels use response MIME rather than redirect suffix. Metadata outside the bounded prefix, unsupported formats, or missing posters remain unknown. No site-specific extractor, authentication or access-control bypass is provided.

## 0.8.0 — selectable network ad filtering and Private DNS

Independent EasyList, EasyPrivacy and AdGuard DNS filter subscriptions, with public HTTPS updates and locally cached last-good rules. EasyList and EasyPrivacy are enabled by default; AdGuard is optional. A small native network-rule parser handles domain anchors, literal path prefixes, third-party restrictions and exceptions. Unsupported cosmetic/scriptlet/regex/resource-type rules are skipped: this is not uBlock Origin, AdGuard's browser extension, or Ghostery's full engine. Known blocked requests are excluded before media collection and again at scan time. Site exceptions override the filters; reload a page after changing settings. First-party ads and video served from the same host cannot reliably be separated by DNS/domain filtering.

Private DNS setup shows current network status, offers an editable provider hostname and copying, and opens Android's settings. The actual device-wide configuration requires the user's action; no VPN/tunnel or privileged DNS setting modification is added.

## 0.9.0

Per-tab, per-page probe cache retains success and failure until navigation or manual Rescan; newly observed quality URLs are independently verified. Actual player sources are preferred over unrelated background requests; long-duration player sources are prioritized over short secondary clips. Poster and origin-clean browser frame thumbnails are supported, with no cross-origin bypass. Cosmetic hiding uses a limited subset of EasyList CSS rules and a separate switch; it is not the uBlock extension. Files includes a local MP4 converter using AndroidX Media3 Transformer (H.264/AAC, supported device codecs only); conversion produces a new file in Downloads/Android Downloader and preserves the original. Keep the converter open during export. Protected sources and server-denied responses are not bypassed.

### v0.10 settings
- Per-media download destinations (app-specific, public Downloads, media library) for direct files and clear HLS.
- Download admission cap, detail/history display, foreground completion alerts and per-format local MP4 export (device codec dependent; original retained; DASH export unavailable).
- Restored tab URLs, user-gesture external app links, independent search/browsing history, clear site data.
- Selectable EasyList, public uBlock filters, AdGuard DNS filters and Ghostery-style EasyPrivacy tracking filter. These are native rule subsets, not installed extensions. No universal ad-block guarantee.
- Private DNS provider selection uses Android system settings; copy hostname and apply it there.

### v0.11 — Gecko browser foundation
The default engine is Mozilla GeckoView (MPL 2.0), with original app branding and UI. Browser menu provides signed AMO XPI installation/permission prompts, add-on enable/disable, remove and options, plus browser-specific encrypted DNS providers. Existing WebView engine is selectable as a compatibility fallback. A privileged built-in extension observes HTML video sources and manifest requests associated with blob playback, and passes bounded metadata to the existing media verification/download engine. DRM, blocked responses and unsupported segmented media are not bypassed. Firefox account sync, extension toolbar popups, password management, and all Firefox Android UI features are not included in this first migration.
Mozilla GeckoView source and license: https://firefox-source-docs.mozilla.org/mobile/android/geckoview/ and https://www.mozilla.org/MPL/2.0/. Mozilla/Firefox names identify the upstream engine only, not this app's branding.


## Android release signing

Debug APKs stay in Actions artifacts. Without a signer, releases omit standalone APKs. For first-time setup on a trusted Linux or WSL machine with JDK 17 and authenticated GitHub CLI admin access, run `bash scripts/setup-signing.sh`. Use a strong unique password. Back up the key offline and store its password separately. Restrict workflow changes and main branch access before uploading credentials.

For an existing release key, keep the four secrets documented in PLAY-STORE.md and set the Actions repository variable VELOX_CERT_SHA256 to the lowercase SHA-256 digest of the DER signing certificate (64 hex digits without separators). Every ABI must match. If setup was interrupted, finish any missing settings manually using the same key. Never commit a keystore. Publish a new version after configuration. An existing published tag is left unchanged.
