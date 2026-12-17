# Validation report

Validation uses Windows with JDK 21 and Android SDK 36, plus GitHub-hosted Linux runners. Gradle is pinned to 8.11.1. Physical OPPO/ColorOS checks have not been performed.

## Version 1.0.7 validation

All 37 local tests passed with the private EPUB corpus enabled. Debug lint reported 0 errors and 8 warnings. The phone APK version code is 14. Both phone variants and the optional watch build retain the previous signing certificate.

Reader UI checks cover tapping a sentence without seeking, copying the second sentence in a paragraph, holding to open the menu, toggling full screen from the popup and toolbar, Android Back, and starting narration at the selected position. The seven instrumented Android 10 checks include saving a bookmark and a pronunciation rule through the popup. Android can show a one-time system tip when full screen is first used.

## Version 1.0.6 validation

The phone update moves from the 1.0.5 debug APK to an R8-optimized, non-debuggable release variant. The original development signing identity is deliberately retained for existing installations. The application ID is unchanged, the phone version code advances from 10 to 12, and the Room database remains at schema 2. The watch variant advances to code 13.

| Local APK measurement | 1.0.5 phone | 1.0.6 universal | 1.0.6 ARM64 |
| --- | ---: | ---: | ---: |
| Download bytes | 121,183,390 | 53,452,051 | 23,365,713 |
| Uncompressed DEX bytes | 71,605,764 | 4,450,456 | 4,450,456 |
| Native OCR bytes | 41,033,660 | 41,033,660 | 11,064,544 |

The universal package covers all four previous processor architectures. ARM64 includes only its own libraries. Both retain the same offline OCR model. The runtime dependency tree confirmed Bouncy Castle 1.72 arrives through PDFBox. R8 removes unreachable code without a blanket exclusion of that dependency. No runtime library was added. Reader pages and OCR still use Android PdfRenderer. The optional PDFBox JPEG 2000 decoder was absent in 1.0.5 and remains absent.

All 37 local tests passed, including 22 private EPUB imports. One of those books contained over 1.1 million sentences. Android lint reported zero errors and 20 warnings, including dependency versions and warnings in transitive Bouncy Castle code. The phone APK has no internet permission. The original and new APKs were checked with aapt and apksigner.

[Hosted Android checks](https://github.com/Shefin-z/Folio-Voice/actions/runs/50033671797) and [emulator tests](https://github.com/Shefin-z/Folio-Voice/actions/runs/50033671850) passed on code commit de7f87d. Android 10 x86_64 ran eSpeak offline on a generated EPUB. Tests checked moving back to the library, switching to Settings, progress with the screen locked, pause and resume via media controls, notification Stop, reading-position persistence, and recovery from transient audio focus loss unless manually paused. A separate 30-minute screen-off test on an earlier 1.0.6 candidate checked progress every 12 seconds. It passed with the keyguard locked, reaching sentence 896 by the last minute sample. The final build repeated the shorter locked-screen check.

Both Android 10 and [Android 15](https://github.com/Shefin-z/Folio-Voice/actions/runs/50033671478) passed the release check for pausing on a simulated incoming call and resuming after cancellation. No real call was placed. All six instrumented Android 10 tests passed. These included a movie audio track with no focus request, a competing media focus request, and a check that narration stayed paused after the video. The Facebook app itself was not tested.

Folio reacts to audio focus and reported media tracks, plus call mode changes on Android 12 and later. The app does not read the foreground app name, call history or screen contents. Video that is muted or not identified by Android may go undetected. Some video apps use temporary audio focus, so the platform may treat their audio like a short interruption if no competing track was identified.

A release-build check caught a media Stop key that never reached the app while a separate TTS process rendered audio. The fix primes Android's audio route with one 50 ms silent buffer on playback start, with no loop. The final release test recorded Folio as the media-button target, increasing playback position with the screen off, and no Folio playback service or narration wake lock after Stop.

The mixed PDF test checked 120 selectable pages and two image-only pages, OCR text, page order and navigation. The 122-page fixture took 11.6 seconds including generation, with 19.7 seconds of process CPU time across cores. App memory (PSS) was 140,092 KiB before and 146,015 KiB after import. These samples include other app activity and do not measure peak memory. The release smoke test also opened the mixed PDF.

An [in-place upgrade comparison](https://github.com/Shefin-z/Folio-Voice/actions/runs/50030271012) used a 1.0.5 debug build and a 1.0.6 candidate signed on the same runner. The existing book reopened and advanced beyond its prior position. Across seven five-second samples during background playback, median Folio process PSS fell from 117,791 KiB to 41,071 KiB. This excludes the separate speech engine. The comparison preceded the final call and video detection changes. Cold-start figures from this run were discarded because the baseline launch measurement reported the system launcher.

The hosted emulator has no physical audio output. Tests measure speech-engine callbacks, media state, sentence progress and service lifetime. They cannot establish audible quality, physical headset behavior, OPPO battery life or device temperature. No physical device settings were changed.

## Version 1.0.5 validation

The final local build passed all 34 tests, including the 22-book private EPUB corpus. Android lint reported zero errors. A controlled speech-engine test deliberately blocks synthesis and stop calls while the reader pauses and navigates. The pause request returned in under 1 ms in that simulated test, and navigation remained responsive while the stop command was blocked. Ordered progress saves also passed a regression check using rapid position changes across chapters.

The [final hosted Android checks](https://github.com/Shefin-z/Folio-Voice/actions/runs/49989282569) passed. The [hosted emulator](https://github.com/Shefin-z/Folio-Voice/actions/runs/49989282642) passed EPUB import, actual offline eSpeak playback, pause/resume, chapter navigation and rapid seeks. These tests establish the app behavior on the tested Android environment. The response time of the Find X speech engine and ColorOS on physical hardware remains unmeasured.

## Version 1.0.4 validation

The final local build passed all 32 tests, with the private 22-book EPUB corpus enabled. Android lint reported zero errors and 20 warnings. The revised Compose UI tests cover individual book selection, tapping an inline sentence, active-chapter highlighting, chapter progress and horizontal reading-page navigation. A database upgrade test opens the previous schema and checks reading positions, bookmarks, excluded chapters and migrated progress. The backup test restores chapter progress after reconnecting the original file.

Native reader, playing-state, cover, contents, library, narration and sleep screens were rendered and inspected at a 390 dp width. The [hosted Android emulator run](https://github.com/Shefin-z/Folio-Voice/actions/runs/49980837312) passed the redesigned library, real content-provider imports, floating playback controls, offline eSpeak playback, pause/resume, Contents and Cover navigation. The release retains the previous development certificate. The installed engine and physical Find X behavior still require device-specific validation.

The [interactive redesign](https://shefin-z.github.io/Folio-Voice/) passed 17 browser interaction tests, including the translucent playing button and independent chapter progress.

## Version 1.0.1 regression coverage

The final local run passed 28 tests with zero failures, errors or skips, including the 22-book corpus test. Phone and watch debug builds and the instrumentation-test APK assembled successfully. Android lint reported zero errors and 20 warnings. The HTML preview passed all 14 Playwright checks without uncaught browser errors.

The original cover-decoding ArithmeticException was reproduced with both valid and damaged images before fixing it. New tests cover bounded cover decoding, readable invalid-archive errors, opaque content-provider URIs without filename metadata, rapid book switching, individual per-book Read buttons, separate saved positions, checked-only folder imports, offline dialect selection, missing saved voices and unresponsive speech engines.

The private local corpus contained 1,620 EPUB files. A read-only archive-structure audit found 1,617 standard container/spine records, two non-ZIP files and one malformed XML document. Full imports were run against 22 selected real books, including the largest files, with cover decoding, section counts and chapter files checked. The largest selected import produced more than 5,500 sections and one million sentences. Private book files and names are excluded from release artifacts and hosted tests.

The Compose UI tests and other test classes run in separate JVMs to isolate process-wide test dispatchers. The local corpus test requires FOLIO_EPUB_CORPUS and is intentionally skipped on hosted runners where those private files are unavailable. Hosted emulator tests use generated EPUBs and a separately installed offline eSpeak engine.

The local PC emulator reached ADB but repeatedly lost Android graphics and package services. Those unsuccessful install/playback attempts are not counted as validation.

The fresh hosted [Android checks](https://github.com/Shefin-z/Folio-Voice/actions/runs/49811902385) passed the 1.0.1 build, JVM tests and lint. One local-only corpus test is skipped on that runner. A preceding hosted attempt was blocked by Maven Central HTTP 429 while downloading Robolectric's Android runtime; the workflow now uses Google's Maven Central mirror for that test dependency.

The hosted [Android 10 emulator run](https://github.com/Shefin-z/Folio-Voice/actions/runs/49812828420) passed both instrumented tests. Generated EPUBs imported through a real content provider with large JPEG covers; UIAutomator selected book A, book B and book A again using their individual Read buttons. An ACTION_VIEW import opened in the reader, the separately installed eSpeak engine reported local voices, offline synthesis advanced the sentence position and pause stopped narration. Guest Wi-Fi and mobile data were disabled. The first engine attempt exposed missing eSpeak voice resources; explicitly running its voice-data installer fixed the test setup. These checks establish Android engine callbacks and playback progression, not audible voice quality or OPPO compatibility.

The refreshed HTML preview also passed the [hosted browser suite](https://github.com/Shefin-z/Folio-Voice/actions/runs/49812828248).

## Original 1.0 results on December 16, 2026

- Phone and watch debug APKs built successfully.
- All 18 automated tests passed, with no skipped tests. This includes 13 parser/reading tests, one playback test, two persistence/startup tests and two rendering/PDF tests.
- Both APKs passed `apksigner verify` using the v2 signing scheme.
- The phone APK's permissions were inspected with `aapt`; INTERNET is absent.
- Android lint passed with zero errors and 19 warnings. Reports are included in the delivery folder.
- The HTML preview passed 14 Playwright interaction checks in Chrome, including narrow layouts at 320 and 390 pixels. The browser suite reports no uncaught JavaScript errors.
- A fresh GitHub-hosted Android build, unit tests and lint completed successfully in [Android checks](https://github.com/Shefin-z/Folio-Voice/actions/runs/49798959168).
- The browser suite also passed on a GitHub-hosted Linux runner in [HTML preview checks](https://github.com/Shefin-z/Folio-Voice/actions/runs/49798542324).
- The deployed Pages site was opened in a mobile-sized Chrome browser. Opening the story, moving a sentence and opening Contents worked without JavaScript errors.
- Published APK asset SHA-256 digests match the local APKs. The direct phone download returned HTTP 200 and the expected 121,750,386-byte file length.

Initial CI setup failures were corrected by pinning Ubuntu 24.04 and explicitly installing the Android command-line tools and platform-tools package. The successful runs above include these fixes. Earlier failed runs remain visible in repository history.

The remaining lint warnings include 11 dependency-update suggestions, three trust-manager findings inside the PDF library's transitive Bouncy Castle dependency, exported-component declarations, Android backup configuration guidance and two optional Kotlin extension suggestions. Folio Voice makes no TLS requests and has no internet permission. These transitive-code findings still merit review before a production release. The startup provider's merged manifest is non-exported. The media service is exported for Android media integrations and filters MediaBrowser callers in `onGetRoot`.

The build fixes include waiting for saved voice preferences before narration, bounding regex matching work, implementing media search callbacks, using Compose's LocalActivity, and reconciling WorkManager's on-demand configuration. The rendered voice-screen test explicitly simulates an engine initialization error because the JVM has no speech service. Playback behavior is tested separately with a responding engine double.

## Automated coverage

The tests under `app/src/test` exercise EPUB spine order, metadata and navigation names, DOCX headings and text runs, FB2 and FB2ZIP, HTML cleanup, RTF Unicode, raw and PalmDOC Kindle records, encrypted Kindle rejection, long text, Unicode-safe speech chunks, pronunciation flags, excluded chapters, language fallback and excessive regex backtracking.

Android simulation tests exercise Activity creation and navigation, Room persistence, DataStore settings, duplicate import, metadata-only backup export, repeated merge restore, reconnecting original documents, PDF text extraction, rendering screens and speech playback with a simulated Android TTS engine. The speech test checks saved voice selection, rate and pitch, pronunciation output while keeping original display text, Learn Mode repetitions and manual continuation, and sleep timing across a pause.

Robolectric tests simulate Android API 34 on the JVM. Their TTS engine is a test double. They do not establish audible speech quality or physical device compatibility. Generated test results are in `app/build/reports/tests/testDebugUnitTest/index.html`; screen images are in `app/build/screens`.

## Hardware validation remaining

The HTML preview has separate Playwright interaction tests in `scripts/prototype_test.cjs`. These cover library search and sort, reader navigation, chapter exclusions, bookmarks, reading appearance, pronunciation rules, local voice filtering and preview settings, Learn Mode repetition, sleep expiry, imported text, safe HTML display, backup restore, responsive layout and media-control demonstrations. Speech uses a deterministic browser test double. Android-only features are labelled in the preview and are not simulated as passing device checks.

- Install and first launch on the Find X9, including notification and Bluetooth permission handling.
- Actual Google and other installed TTS engines, downloaded voice availability, live voice switching and airplane-mode narration.
- ColorOS screen-off narration, foreground-service behavior, calls, audio focus, notification and lock-screen controls.
- Bluetooth connect/disconnect, wired headset buttons, audio routing and equalizer response.
- SAF picker/share and folder scanning with the owner's providers, scanned PDF rendering and OCR accuracy.
- Watch pairing and reconnection, Android Auto host acceptance and controls.
- Android 10 and Android 16 device runs, TalkBack, large fonts, rotation and long-session battery behavior.

The first local Android 10 emulator configuration did not boot reliably. Subsequent local configurations reached ADB but still restarted framework/graphics services. Hardware validation must use a stable emulator or physical device.

## Build reproducibility

The Gradle 8.11.1 distribution checksum, AGP 8.10.1 and Kotlin 2.1.21 are pinned. Keep wrapper versions and checksums together when upgrading. The locally built 1.0.1 APK uses the original development signing certificate. Hosted CI builds use their runner's separate development certificate.
