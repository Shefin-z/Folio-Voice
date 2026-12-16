# Validation report

Validation was performed on Windows with JDK 21 and Android SDK 36. Local checks use Gradle 8.11.1. The owner has not approved phone installation or changes. ADB reported no device on December 16, 2026.

## Results on December 16, 2026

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

The Android 10 emulator did not reach ADB readiness in the available host configuration. A replacement emulator download was rejected by automatic approval review. No real device installation is claimed.

## Build reproducibility

An external process twice changed the wrapper URL to Gradle 9.7.1 while retaining the checksum for 8.11.1. The project wrapper was restored to 8.11.1. Final verification uses the cached 8.11.1 executable to avoid that interference. Keep the wrapper version and checksum together when making future upgrades.
