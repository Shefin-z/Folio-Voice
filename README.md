# Folio Voice

Native Kotlin and Jetpack Compose ebook reader for Android 10 and later. Folio Voice uses installed Android speech engines and includes no cloud speech API, account or subscription. Branding, cover illustrations and the sample story are original.

Version 1.0.7 adds a sentence menu and full-screen reading. On a Find X9, choose the ARM64 APK and install it as an update to preserve the library.

[Try the interactive HTML preview](https://Shefin-z.github.io/Folio-Voice/) · [Download for Find X9 and ARM64](https://github.com/Shefin-z/Folio-Voice/releases/latest/download/folio-voice-phone-arm64.apk) | [Universal phone APK](https://github.com/Shefin-z/Folio-Voice/releases/latest/download/folio-voice-phone-universal.apk) · [All release downloads](https://github.com/Shefin-z/Folio-Voice/releases)

The preview can also be opened locally from `docs/index.html`. It demonstrates the reading workflow and uses local browser voices when available. Android engine selection, OCR, system notifications and hardware controls belong to the native APK. The preview supports TXT imports and pasted text. Additional Android formats are described in FEATURES.md.

To run the browser interaction tests, install Node.js, run `npm ci`, then `npx playwright install chromium` and `npm run test:prototype`. On Windows the test uses the installed Google Chrome executable by default. Set `CHROME_PATH` to use a different executable. Browser speech tests use a deterministic test double and do not establish audible voice quality.

The supplied upstream projects and their relevance are reviewed in [SOURCE_REVIEW.md](SOURCE_REVIEW.md).

![Folio Voice interactive preview](docs/preview.png)

## Build

Open this directory in Android Studio with JDK 17 or 21. Install Android SDK Platform 36 and Build Tools 35.0.0. Set `sdk.dir` in your untracked `local.properties` to the SDK directory. The local SDK used during development is `.tools/sdk`.

```powershell
.\gradlew.bat assembleDebug
.\gradlew.bat :app:testDebugUnitTest
.\gradlew.bat :app:lintDebug
```

The wrapper uses Gradle 8.11.1 with a pinned distribution checksum. AGP is 8.10.1 and Kotlin is 2.1.21. Dependency downloads require a connection during the first build.

Phone APK output is `app/build/outputs/apk/debug/app-debug.apk`. Watch output is `wear/build/outputs/apk/debug/wear-debug.apk`. Both use application ID `dev.folio.voice` for Wear Data Layer pairing. Debug builds use the local Android debug signing certificate. Production delivery requires a private release signing key.

For this sideload series, run `.\gradlew.bat :app:assembleRelease :wear:assembleRelease -PfolioUpdate -PfolioSplit` and then `python scripts/package.py`. This explicitly uses the existing local development certificate to support updates to 1.0.5. A different machine generates a different certificate. The release variants use R8 and resource shrinking and are non-debuggable. The split build produces one APK per ABI plus a universal APK. The download set includes the ARM64 and universal phone variants and the watch companion. The watch package is optional.

Installation changes a device. Connect a trusted Android device and obtain the owner's permission before running `adb install -r` or launching tests on it. The owner requested separate permission for changes to their phone.

## Use

Add a book using the file picker, scan a chosen folder, paste text, or share a document from another app. The sample story can be added from the empty library. Imports are hashed to deduplicate identical files. Extracted chapters and PDF originals are saved privately so narration survives revoked source access.

Choose Narration to select an engine, language and local voice. Install voice data through the engine's Android screen if needed, then reload voices. Speed, pitch and pauses are saved by language. Tap or hold a sentence to open its menu. Choose **Read from here** to begin speaking at that sentence. **Bookmark** saves a note at the selected position, **Copy** copies the sentence, and **Pronunciation** lets you change how a word or phrase is spoken across books. Opening the menu alone does not seek.

Choose **Full screen** from the sentence menu or the reader's three-dot menu. To exit, tap a sentence and choose **Exit full screen**, or use Android Back. For original PDF images use the three-dot menu and Back. Sentence actions are available in reflowed text.

Contents checkboxes select chapters for continuous narration. Pausing resumes from the start of the current sentence.

## Implementation

`Store.kt` contains Room entities and queries, DataStore preferences and maintenance work. `Formats.kt` and `Import.kt` handle document conversion and bundled OCR. `Narrator.kt`, `Speech.kt` and `Playback.kt` handle sequencing, utterance callbacks, audio focus, notifications, media sessions and nearby watch messages. The remaining phone files implement separate Compose screens. `wear` contains the companion application. Room schema versions 1 and 2 are exported under `app/schemas`. Destructive migration fallback is deliberately absent. Future schema changes must supply migrations.

## Delivery status

See [FEATURES.md](FEATURES.md), [TESTING.md](TESTING.md) and [DEPENDENCIES.md](DEPENDENCIES.md). This build implements the main reading workflow. Complete Evie feature parity and hardware compatibility have not been established.
