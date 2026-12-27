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
