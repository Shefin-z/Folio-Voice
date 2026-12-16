Folio Voice 1.0.1 fixes EPUB import crashes, individual book selection and installed-voice handling. This remains a development build for testing.

## Fixes in 1.0.1

- Fixed a confirmed divide-by-zero crash when decoding real EPUB covers. Damaged covers now use fallback artwork.
- Streamed EPUB sections to disk during import to reduce memory usage with long books.
- Added a single-book picker, folder checkboxes and explicit Read/Resume and Listen buttons for each book.
- Prevented stale book-opening requests from replacing a newer selection. Reading positions remain separate per book.
- Improved automatic selection of downloaded offline voices, fallback from unavailable saved voices and engine initialization errors.
- Updated the interior to a dark reading area, blue toolbar, reading tabs and red playback control inspired by the supplied references.
- Preserved the original signing certificate and database schema for an in-place update.

## Downloads

- **folio-voice-phone-debug.apk** — Android 10 or later. Download this on your phone.
- **folio-voice-watch-debug.apk** — experimental Wear OS companion.
- **folio-voice-html-preview.zip** — extract and open index.html to try the browser prototype.
- **folio-voice-source.zip** — Android Studio project and HTML preview source.
- **SHA256SUMS.txt** — download integrity checksums.

[Open the interactive preview](https://Shefin-z.github.io/Folio-Voice/).

The Android app includes a library, native speech engine and voice selection, chapters, bookmarks, pronunciation rules, Learn Mode, sleep timer, PDF reflow and original pages, and local Latin OCR. No cloud speech API or online account is required.

The browser preview demonstrates reading, navigation and saved settings. It imports TXT and uses locally reported browser voices. It cannot validate Android system integrations.

See TESTING.md and FIXES_1.0.1.md for automated, local-book and emulator validation details. A real Find X9 installation and hardware checks have not been performed.

Advanced Kindle reconstruction remains incomplete. OCR currently supports Latin script. Actual TTS engines, OPPO/ColorOS background behavior, Bluetooth, Wear OS and Android Auto require hardware testing. Full Evie feature parity is not claimed. See FEATURES.md and TESTING.md for detailed coverage and limitations.

Android may ask you to allow APK installation from your browser or file manager. Make that choice yourself. No phone setting is changed by this download. This package is signed with a development certificate. Use the release APK to retain the original signing certificate; CI-generated artifacts use a separate certificate.
