# Feature status

## Implemented

- Version 1.0.1 adds selectable folder imports, explicit per-book Read/Listen controls, streamed EPUB parsing, safe cover sampling and offline-voice fallback. See FIXES_1.0.1.md.

- Native Material 3 library, search, recent history, sort, covers, metadata and removal.
- File picker, Android share/open intents, pasted text, folder scanning and SHA-256 deduplication.
- EPUB spine order and chapter names, FB2/FB2ZIP sections, DOCX headings, HTML, TXT and common RTF control words.
- Unencrypted Kindle Palm database records using raw or PalmDOC compression, with explicit rejection of encrypted records and HUFF/CDIC compression.
- PDF extraction and reflow, original page display with pinch zoom, bundled Latin-script OCR for images and scanned PDF pages.
- Reading position persistence, bookmarks with notes, chapter exclusions, chapter navigation and estimated listening time.
- Dynamic installed engine, language and voice catalogs, offline voice filtering, preview, speed, pitch and per-language preferences.
- Tap or hold a sentence to read from there, bookmark, edit pronunciation, copy or toggle full screen. Android Back exits immersive reading.
- Continuous narration, utterance splitting, callback IDs, sentence highlighting, automatic scrolling and pronunciation transformations independent of display positions.
- Pronunciation rules with literal or regex matching, whole words, case sensitivity, replacements, silence match and skip sentence.
- Learn Mode repetitions, gaps, timed user turn and manual continuation.
- Foreground narration, wake lock, persistent media notification, MediaSession controls, audio focus handling and headphone unplug pause.
- Optional Bluetooth connect/disconnect behavior, subject to Android permissions and background-start restrictions.
- Sleep countdown using elapsed time, including during pauses. Process termination cancels it and playback does not restart automatically.
- Metadata-only JSON backup/merge restore for preferences, library records, positions, exclusions, rules and bookmarks. Identical originals reconnect by content hash.
- Equalizer attached to an app-requested speech session when Android exposes an effect. Engines or routes may ignore this session.
- Wear companion source and APK, nearby Data Layer controls and state updates. Android Auto MediaBrowser catalog and playback callbacks.
- Light/dark/system themes, warm reading paper, font and spacing controls, page turn sound and ColorOS troubleshooting.

## Limitations and unfinished work

- Full Kindle KF8/AZW3 reconstruction and HUFF/CDIC decoding remain incomplete. Accepting an extension does not establish compatibility with every file using it. KFX, Topaz and DRM are unsupported.
- OCR currently supports Latin script only. Bengali OCR and additional script models are absent. Scanned pages without recognized text remain visible in original PDF mode.
- EPUB navigation anchors within a spine item are flattened to document sections. Complex nested navigation, footnote navigation, embedded media and original book styling are not preserved.
- PDF bookmarks label page chapters. Nested outlines and multi-column extraction order may need improvement. OCR import runs in the app process and can be interrupted if Android kills it.
- RTF parsing covers common text and Unicode commands. Embedded objects, arbitrary code pages and complex formatting are unsupported.
- Library organization currently provides sorting and search. Custom collections and tags are absent.
- Backups exclude book contents. A user-selectable content backup and reading-history backup are not implemented. Backups are unencrypted JSON.
- Punctuation pauses add delay after selected punctuation. The installed engine can also add its own natural pauses. Approximate 30-second skips and listening-time estimates use text length.
- Regex rules use Java regular expressions with a character-access budget. Expressions that exceed it stop playback with an error so the user can simplify the rule.
- The floating playback control is inside the app, with notification controls outside it. A system-wide overlay is absent.
- Learn Mode uses a timed user turn and manual early continuation. An indefinite manual-only wait is absent.
- Equalizer changes are session-local and are not persisted. Audible effect support requires checking the chosen engine and output route.
- Wear and Auto integrations are experimental. Watch reconnect behavior, a suspended phone app, car host acceptance and all hardware controls require real-device tests.
- ColorOS screen-off reliability, real speech engines, Bluetooth routes and minimum API behavior need device validation. No permission to install or change the owner's phone has been granted.
