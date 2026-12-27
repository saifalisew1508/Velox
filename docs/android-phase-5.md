# Velox Android feature plan

This inventory is based on the Android sources in [0.37.4](https://github.com/saifalisew1508/Velox/tree/39525704a98366103fea703803d28c66f10a43f6). It separates existing controls from the proposed work. The first change is batch entry.

| Request | Current Android behavior | Proposal |
| --- | --- | --- |
| Batch download | TransferTools can pause or resume existing rows together. New download accepts a single URL. | Accept one URL per line in a dedicated dialog. Validate before submission and queue each unique URL through Velox. |
| Queue, priority and concurrency | WorkManager schedules each request. The parallel setting in Browser Labs controls media probes. | Add a persisted priority and a maximum number of running transfers. Check pause, retry, process restart and Wi-Fi constraints before enabling it. |
| Speed limit | SpeedMeter reports throughput. | Share a configurable byte budget across concurrent file and segment readers. Leave the default unlimited. |
| Scheduling | The user can require unmetered connectivity. | Offer a start time and cancellation. Preserve Wi-Fi and power constraints and explain Android scheduling delays. |
| Find in page | BrowserMenu and BrowserChrome use the Gecko finder. | Keep the existing control. |
| Per-site settings | BrowserPreferences and BrowserActions show saved permissions, resets and exceptions. Separate DNS, translation and blocking controls exist. | Keep existing controls. Consider a single-site summary only if needed. |
| Reader mode | Page summaries and translation are available. | Offer accessible text reflow for articles already available to the user. |
| QR scanner | The search bar can open Google Lens. | Add a local scanner with a URL preview and explicit confirmation before opening a link. |
| Private folder | Private tabs have screen protection and device authentication. Saved media is separate. | Design encrypted storage, biometric key access, recovery and safe export before moving any user files. |
| Storage cleaner | Site data and cache clearing already exist. | Show a size breakdown and reviewable stale items. Exclude active, paused and recoverable transfer data. |
| Hindi | The language setting selects web content locales. | Move interface strings to Android resources and supply Hindi translations with an English fallback. |

## First feature

Allow up to 20 nonblank links per submission to keep the review and partial retry manageable. Report invalid lines and social posts that need the browser. Ignore duplicate requests without conflating different query tokens. Require one explicit warning for a submission containing HTTP links. Store no separate batch history or saved draft. Keep the existing destination, network constraints, protected request storage, quality selection and media restrictions.

## Verification

Check the inventory against BrowserChrome, BrowserActions, BrowserPreferences, AppSettings, TransferTools, DownloadEngine and StreamStore. Treat entries after the first feature as proposals. This document changes no runtime, signing or workflow settings.

## Android 0.37.5 commit guide

| Commit | Files | Kyon | Kaise check karein |
| --- | --- | --- | --- |
| [d240a79](https://github.com/saifalisew1508/Velox/commit/d240a79c925740840437cdcbfb342aeb8c12bfad) | `android-phase-5.md` | Pehle se maujood tools ko feature list se match kiya. | Find in page, site permissions aur batch pause/resume ko inspect karo. |
| [dfeb81b](https://github.com/saifalisew1508/Velox/commit/dfeb81b323892588f01687f7fdfa40cd9d9b26a8) | `DownloadBatch.kt`, `GeckoBrowser.kt`, `DownloadBatchTest.kt` | Link aur line numbers validate kiye. Signed query ko badle bina duplicates filter kiye. | DownloadBatchTest chalao. Blank lines, alag tokens, invalid ports, HTTP aur social posts check karo. |
| [8c385c3](https://github.com/saifalisew1508/Velox/commit/8c385c36f1da3522f7ae0c2de45ec31abb231fec) | `BatchQueue.kt`, `DownloadEngine.kt`, `StreamStore.kt`, `BatchQueueTest.kt` | WorkManager mein save hua ya nahi, har request ka result alag rakha. | BatchQueueTest chalao. Interrupted submission, purana worker aur retry list check karo. |
| [d63ad5e](https://github.com/saifalisew1508/Velox/commit/d63ad5ef4bd6b800ec601048d67b39f23df3daef) | `BatchDownloadDialog.kt`, `DownloadApproval.kt`, `MainActivity.kt` | Secure editor, multiline paste, HTTP review aur partial retry add kiye. | Downloads → New download → Batch download mein mixed links paste karo. Warning cancel karke verify karo ki koi row add nahi hui. |
| [4acde62](https://github.com/saifalisew1508/Velox/commit/4acde6219125ba1f4349d53e35b4ce2c0dae4566) | `BatchDialogTest.kt`, `BatchDownloadDialog.kt` | Editor band karna aur HTTP consent cancel karna alag actions hain. | Device par BatchDialogTest chalao. Doosre attempt mein sirf failed input dobara aana chahiye. |
| [8e08013](https://github.com/saifalisew1508/Velox/commit/8e08013bf581754dda330db21f2acf47bba06fcf) | `build.gradle.kts`, `0.37.5.md` | Version aur release notes match kiye. | Gradle 0.37.5 (47) aur notes filename compare karo. |

## Phone par check karo

1. Do apni HTTPS files aur ek duplicate paste karo. Queue mein do entries aani chahiye.
2. HTTP aur HTTPS ek saath try karo. Warning cancel karne par koi download start nahi hona chahiye.
3. Ek invalid line aur 21 nonblank lines ke saath check karo. List chhoti aur valid karne ke baad hi Queue enable hona chahiye.
4. Wi-Fi only on karke mobile data par submit karo. Wi-Fi milne tak transfer start nahi hona chahiye.
5. Purana paused transfer resume karo. Single download aur HLS quality selection bhi check karo.
6. Editor close karke dobara kholo. Unsaved batch history nahi aani chahiye. Activity recreate hone par unsaved input discard hota hai.

Is guide ke update mein sirf `docs/android-phase-5.md` badla hai. Har commit link ko uske diff se compare karo.
