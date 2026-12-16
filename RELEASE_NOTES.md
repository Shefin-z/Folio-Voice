Folio Voice is an original native Android reader using installed Android TTS engines. This is a debug preview for testing.

## Downloads

- **folio-voice-phone-debug.apk** — Android 10 or later. Download this on your phone.
- **folio-voice-watch-debug.apk** — experimental Wear OS companion.
- **folio-voice-html-preview.zip** — extract and open index.html to try the browser prototype.
- **folio-voice-source.zip** — Android Studio project and HTML preview source.
- **SHA256SUMS.txt** — download integrity checksums.

[Open the interactive preview](https://Shefin-z.github.io/Folio-Voice/).

The Android app includes a library, native speech engine and voice selection, chapters, bookmarks, pronunciation rules, Learn Mode, sleep timer, PDF reflow and original pages, and local Latin OCR. No cloud speech API or online account is required.

The browser preview demonstrates reading, navigation and saved settings. It imports TXT and uses locally reported browser voices. It cannot validate Android system integrations.

Local verification passed 18 Android JVM/Robolectric tests and 14 browser interaction checks. Android lint reports zero errors and 19 warnings. Speech tests use simulated engines. A real Find X9 installation and hardware checks have not been performed.

Advanced Kindle reconstruction remains incomplete. OCR currently supports Latin script. Actual TTS engines, OPPO/ColorOS background behavior, Bluetooth, Wear OS and Android Auto require hardware testing. Full Evie feature parity is not claimed. See FEATURES.md and TESTING.md for detailed coverage and limitations.

Android may ask you to allow APK installation from your browser or file manager. Make that choice yourself. No phone setting is changed by this download. This package is signed with a development certificate. CI-generated debug builds may use a different certificate and may require uninstalling an earlier debug build, which would remove local data unless backed up.
