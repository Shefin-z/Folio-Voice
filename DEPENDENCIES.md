# Dependencies and notices

Versions are pinned in the Gradle build files. No cloud speech client is included. The phone manifest removes INTERNET and ACCESS_NETWORK_STATE permissions contributed by libraries.

| Component | Version | License or terms | Purpose |
| --- | --- | --- | --- |
| Android Gradle Plugin | 8.10.1 | Apache 2.0 | Android build |
| Gradle | 8.11.1 | Apache 2.0 | Build wrapper |
| Kotlin | 2.1.21 | Apache 2.0 | Language and Compose compiler |
| AndroidX Compose BOM | 2025.05.01 | Apache 2.0 | Material 3 UI |
| Activity Compose | 1.10.1 | Apache 2.0 | Activity integration |
| Lifecycle Compose | 2.9.0 | Apache 2.0 | Observable UI state |
| Room | 2.7.1 | Apache 2.0 | Local database |
| DataStore | 1.1.7 | Apache 2.0 | Preferences |
| WorkManager | 2.10.1 | Apache 2.0 | Maintenance |
| DocumentFile | 1.0.1 | Apache 2.0 | SAF directory traversal |
| jsoup | 1.20.1 | MIT | HTML and XML parsing |
| PdfBox Android | 2.0.27.0 | Apache 2.0, bundled notices apply | Android PDF extraction |
| ML Kit text recognition | 16.0.1 | Google ML Kit terms | Bundled on-device Latin OCR |
| Play services Wearable | 19.0.0 | Android SDK terms | Local companion transport |
| kotlinx.coroutines | 1.10.2 | Apache 2.0 | Async operations |
| desugar_jdk_libs_nio | 2.1.5 | GPLv2 with Classpath Exception and notices | Android Java compatibility |
| JUnit | 4.13.2 | EPL 1.0 | Tests only |
| Robolectric | 4.15.1 | MIT | Android simulation tests only |
| Playwright | 1.58.2 | Apache 2.0 | HTML preview tests only |
| AndroidX Compose UI test | Compose BOM version | Apache 2.0 | JVM UI interaction tests only |
| AndroidX Test core | 1.6.1 | Apache 2.0 | Device tests only |
| UI Automator | 2.3.0 | Apache 2.0 | Device tests only |

The hosted emulator validation installs eSpeak 1.52.0 from F-Droid as a separate test-only TTS engine. It is GPLv3-or-later and is not bundled with Folio Voice. Its package and source are available from [F-Droid](https://f-droid.org/en/packages/com.reecedunn.espeak/).

The Android port of PDFBox explicitly supports Android and publishes its Apache license. jsoup supports Android with Java desugaring, enabled here. License names for the integrated versions were also inspected in their downloaded Maven POMs. Google libraries are governed by their own terms. Their inclusion does not make the whole dependency graph open source.

ML Kit processes OCR inputs on device. Its terms describe SDK metrics and Google service communication. The app includes a privacy note and has no internet permission, but Google Play services operates separately. Users should consult the selected TTS engine's own privacy policy as well.

Primary references are [jsoup's license](https://jsoup.org/license), [jsoup Android support](https://jsoup.org/download), [PdfBox Android](https://github.com/TomRoush/PdfBox-Android), [ML Kit terms](https://developers.google.com/ml-kit/terms), [bundled OCR documentation](https://developers.google.com/ml-kit/vision/text-recognition/v2/android), and [Google Play services terms](https://developers.google.com/terms).

Dependency notices embedded in JAR/AAR packages must be retained in distribution. Generate the complete resolved graph with `gradlew.bat :app:dependencies --configuration debugRuntimeClasspath`. A store-ready release still needs a complete third-party notice bundle, privacy review and signing configuration.
