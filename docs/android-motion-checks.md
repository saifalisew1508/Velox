# Velox 0.37.4 Android motion checks

Ye device test plan hai. Frame rate physical phone par measure karna hai.

| Commit | Files | Kyon | Kaise check karein |
| --- | --- | --- | --- |
| [022e5bc](https://github.com/saifalisew1508/Velox/commit/022e5bc1fe0e77e48ece2ec820f4a1a8ec6e964d) | `Glass.kt`, `Motion.kt`, `Scenes.kt`, `WallpaperMedia.kt` | Motion settings live update hon aur purane devices par wallpaper ki frame copies kam hon. | Remove animations aur battery saver on/off karo. Video wallpaper ke saath menu check karo. |
| [d67cc1f](https://github.com/saifalisew1508/Velox/commit/d67cc1ff3de027783a54f0adc7c5af8dc55f5633) | `AppSettings.kt`, `GeckoBrowser.kt`, `TabOrder.kt`, `TabOrderTest.kt` | Active tab badle bina same mode mein tabs reorder hon. | TabOrderTest chalao. Duplicate URLs aur private tabs ke saath reorder karke app restart karo. |
| [edb5bff](https://github.com/saifalisew1508/Velox/commit/edb5bff0febcee45525ea94d5c5a540925d963d3) | `AndroidManifest.xml`, `BrowserPreferences.kt`, `Glass.kt`, `ScreenMotion.kt` | Settings mein Back cancel karne par current screen bani rahe. | Dono edges se Back cancel karo. Phir gesture complete karo aur nested settings check karo. |
| [201fe10](https://github.com/saifalisew1508/Velox/commit/201fe1050895cc58e94e8061d317697f8f4c2f19) | `BrowserChrome.kt`, `GeckoBrowserPanel.kt`, `TabGrid.kt` | Preview capture ke liye overview na ruke aur private content protected rahe. | Slow page se Tabs kholo, active tab close karke Undo karo. Private mode mein screenshot protection aur exit check karo. |
| [4dc6a62](https://github.com/saifalisew1508/Velox/commit/4dc6a62bc88a284a392f663c93a03736faf73bcf) | `TabGestures.kt`, `TabGrid.kt` | Swipe aur hold ko alag handle karke tab order badal sakein. | Grid aur list mein short swipe, long swipe, edge drag aur TalkBack actions check karo. Search lagakar reorder disabled dekho. |
| [2e56bbb](https://github.com/saifalisew1508/Velox/commit/2e56bbb53c88885629f9a2f325d2c8a7802f194a) | `BrowserChrome.kt`, `GeckoSessionDelegates.kt`, `ToolbarMotion.kt`, `ToolbarScroll.kt`, `ToolbarScrollTest.kt` | Scroll jitter se toolbar baar-baar toggle na ho aur editor ka focus bana rahe. | ToolbarScrollTest chalao. Top aur bottom bars par slow scroll, reverse, typing aur keyboard dismissal check karo. |
| [f2af577](https://github.com/saifalisew1508/Velox/commit/f2af5774425cd4edee063b9524d6655977e2a97f) | `CompactDownloads.kt`, `DownloadMotion.kt`, `MainActivity.kt` | Progress aur completion indicator actual transfer ki state follow karein. | Download pause, resume aur finish karo. Filter lagao, aakhri row hatao aur Files dobara kholo. |
| [5331b1c](https://github.com/saifalisew1508/Velox/commit/5331b1c77c102f26b4753a7fa7536aabe78308fc) | `BrowserViewport.kt`, `GeckoBrowserPanel.kt`, `LoadingRows.kt`, `StoreBrowser.kt` | Media button ek baar pulse kare aur loading ka visual signal mile. | Video chalao, button drag karo aur rescan karo. Slow network par Extensions kholo. |
| [a218123](https://github.com/saifalisew1508/Velox/commit/a2181236aa26fa2334d467c5e475c92a5bfcd47b) | `BrowserMenu.kt`, `MenuShortcuts.kt` | Menu band hote waqt doosri navigation aur wallpaper redraw ka load kam ho. | Video wallpaper par menu baar-baar kholo, drag karo, chaaron shortcuts aur Settings check karo. |
| [4417f9e](https://github.com/saifalisew1508/Velox/commit/4417f9e7acef4180c79afd742849a7e3c07ffc19) | `MotionUiTest.kt` | Swipe aur reduced-motion controls ke device checks add kiye. | Android device par MotionUiTest chalao. Ye tests APK compilation se alag hain. |
| [fd47dde](https://github.com/saifalisew1508/Velox/commit/fd47ddea3ab0fdb508f4a49ec8927aac71d7189a) | `build.gradle.kts`, `0.37.4.md` | Version aur notes ko Android changes ke saath rakha. | Gradle version 0.37.4 aur code 46 ko release notes se match karo. |

## Device pass

- Purana build upgrade karo. Paused transfer, files, normal tab selection aur duplicate tab titles compare karo. Private URL restore nahi hona chahiye.
- Remove animations on karke menu, swipe, drag, progress aur settings dobara check karo. TalkBack ke saath Move earlier aur Move later use karo.
- Android 14+ par predictive back enabled rakh kar gesture cancel aur complete dono check karo. Normal three-button Back bhi check karo.
- Same site par 10 baar menu aur tab overview kholo. Plain aur live wallpaper par Android Studio System Trace ke Frame Timeline mein missed frames compare karo. 60 Hz par frame budget lagbhag 16.7 ms aur 120 Hz par 8.3 ms hai.
- Phone model, Android version, refresh rate, thermal state aur p95 frame time record karo. Build success se frame rate verify nahi hota.

Is guide ka change sirf `docs/android-motion-checks.md` hai. Commit links khol kar har row ko diff se compare karo.
