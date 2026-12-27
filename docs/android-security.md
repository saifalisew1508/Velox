# Android security review for Velox 0.37.2

## What the app protects

- New profiles use HTTPS-Only in Gecko. Existing choices remain in effect. The fallback WebView upgrades ordinary top-level HTTP GET links, with a loopback exception for local pages. The platform still permits cleartext for intentional HTTP browsing and approved downloads. HTTP approval applies to a single transfer action, including any HTTP audio track. For a Gecko attachment, the website has already started the response before the save prompt appears.
- Android exposes MainActivity as the default browser and share target. Its two exported aliases select launcher icons. VIEW accepts bounded HTTP(S) addresses without credentials. SEND accepts a web address from text/plain and opens a confirmation screen. Neither starts a transfer automatically. Widget and private shortcut actions open UI. The widget receiver, worker service and FileProvider are non-exported.
- The provider grants read access to individual app download files or verified APKs. It exposes neither the entire cache nor the directory containing in-progress APKs. The updater validates length, SHA-256, package, version and signing certificates before moving a package into the verified directory. Startup cleanup removes obsolete packages and files older than 24 hours that match updater naming rules.
- The built-in bridge checks extension ID, built-in status, channel, sender type and session. Top-level page operations are separated from embedded media. Lengths, redirects and observations are scoped by tab and frame. Private extensions require user permission. The tab overview inherits screen protection when private titles could be visible, subject to the existing screenshot preference.

## Stored downloads

In 0.37.2 the stream_jobs preferences retain transfer IDs, destination URIs, filenames, progress, status and nonprivate site labels. Android Keystore protects the AES-GCM key. Each encrypted request is bound to its transfer ID and includes the source, audio URL, referrer, user agent, DASH selection key and file validator when present. Progress updates reuse unchanged request ciphertext. Old records migrate on read. A key error leaves the previous record intact and keeps the file URI available. A failed migration can leave the original unencrypted row until Keystore is available again.

From 0.37.3, Room stores job state in velox-transfers.db. The first list or worker imports stream_jobs rows under their original IDs. A receipt in the same transaction prevents replay after interrupted cleanup. Only acknowledged keys are removed. Old plaintext sources that cannot yet be encrypted remain in their original preference until a later retry. Valid encrypted envelopes can move without opening the key. Progress writes update a byte counter. The separate video database and the files themselves stay in place.

Completed regular downloads retain an encrypted source link for the existing link action. New private downloads omit the source page, website icon and poster from history and discard the protected request after completion. The downloaded file and its name remain visible in the selected destination. A private download is not an encrypted file vault. Older rows without a private marker cannot be reliably classified retroactively. Session-only links may need a fresh visit to the website after a restart.

## Build integrity

All workflow action references use full upstream commit IDs. Dependabot watches Gradle and Actions weekly. Bundletool 1.18.2 is checked against the [published release asset](https://github.com/google/bundletool/releases/tag/1.18.2) before use. Signing keys, publishing conditions and signing commands are unchanged.

The [clean inventory](https://github.com/saifalisew1508/Velox/actions/runs/52050428655) covered debug builds, JVM tests, instrumentation compilation and the release bundle. Gradle verifies both metadata and artifacts against SHA-256 entries in [verification-metadata.xml](../gradle/verification-metadata.xml). These are integrity checks against a baseline, not a guarantee that upstream code is safe. The inventory uses checksums without PGP verification.

For a dependency change, inspect the upstream release and repository first. Run the following in a clean checkout with Gradle 9.6.0 and JDK 17.

```sh
gradle --write-verification-metadata sha256 --dry-run :app:assembleDebug :app:testDebugUnitTest :app:assembleDebugAndroidTest :app:bundleRelease
```

Review candidate changes against the previous file and independent upstream digests where available. A dry run may miss tools resolved during task execution. Keep normal builds in strict verification mode. An unexplained changed checksum for an existing version warrants investigation before accepting it.

The [host and native package check](https://github.com/saifalisew1508/Velox/actions/runs/52051571948/job/160943619133) matched the Linux AAPT2 hash against Google Maven and supplied Windows and macOS entries for the same version. The final list covers 898 artifacts across 525 components. The clean runner and host inventory steps were removed after review. Neither step can approve future changes automatically.

## Native FFmpeg review

**Review distribution terms before publishing this build.** The [Maven Central entry](https://central.sonatype.com/artifact/com.moizhassan.ffmpeg/ffmpeg-kit-16kb/6.1.1) lists LGPL v3. The actual native FFmpeg libraries report GPL v3 or later. The distinction matters when distributing the application. See [FFmpeg licensing](https://ffmpeg.org/legal.html) and the [fork's build workflow](https://github.com/moizhassankh/ffmpeg-kit-android-16KB/blob/0ea7de70ceb270dadb15e4468d94a7648babe1b3/.github/workflows/android-build-scripts-16kb.yml).

| Evidence | Finding |
|---|---|
| Dependency | com.moizhassan.ffmpeg:ffmpeg-kit-16kb:6.1.1 |
| AAR SHA-256 | `5b8da42b87d2e63292112f81c2611d4c208bade75c591426cae0d4c5c959d522` |
| Published binary | The AAR downloaded separately from Maven Central matched the Gradle checksum and the [fork's checked-in AAR](https://github.com/moizhassankh/ffmpeg-kit-android-16KB/blob/0ea7de70ceb270dadb15e4468d94a7648babe1b3/ffmpeg-kit-6.1.1.aar) at Git blob `a4f85371fc0025879b26dcee26535447d5e065d8`. |
| Native options | Static inspection of libavutil.so for arm64-v8a, armeabi-v7a, x86_64 and the excluded x86 build found `--enable-gpl`, `--enable-version3` and `GPL version 3 or later`. |
| Android manifest | The AAR declares a minimum SDK of 24 and adds no permissions or exported components. |
| Access boundary | LocalVideo uses Android content URIs with the SAF protocol. The stream muxer uses local cached inputs. Both use explicit protocol and format lists and argument arrays. Native parsers still process untrusted data within the app process. |

The [original FFmpegKit project](https://github.com/arthenica/ffmpeg-kit) has retired. The fork includes prebuilt native libraries. Matching the AAR proves which archive the app resolves. It does not establish reproducibility from the published source, patch coverage or absence of vulnerabilities.

Before redistribution, confirm license compatibility and corresponding source and notice availability for the exact build, or select a maintained build with a compatible configuration and repeat codec, ABI and page-size checks. Velox retains the existing dependency in this change to preserve playback and remux behavior. The About screen identifies the bundled native library separately from its wrapper. No application license change was made.
