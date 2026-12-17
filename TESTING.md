# Validation report

Validation uses Windows with JDK 21 and Android SDK 36, plus GitHub-hosted Linux runners. Gradle is pinned to 8.11.1. Physical OPPO/ColorOS checks have not been performed.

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
