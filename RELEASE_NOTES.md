## Folio Voice 1.0.6

**For the OPPO Find X9, download `folio-voice-phone-arm64.apk` and choose Update.** Use `folio-voice-phone-universal.apk` if you need another Android processor. Install only one phone APK. Both are signed with the original development certificate to support in-place upgrades.

- Keep listening while switching apps, returning to the same book or turning off the display.
- Pause for calls and resume after a temporary interruption when Android returns audio focus and call mode clears. A manual pause cancels automatic resume.
- Pause for competing video audio. Tap Play to continue after a detected video. Opening a silent app does not pause narration. Media that Android does not report may be missed.
- Release the playback wake lock while paused. Stop and book completion also close the speech session and clear prefetched text.
- Import PDF pages sequentially and reuse offline OCR only for pages without extractable text.
- Download a smaller, non-debuggable APK with code and resource shrinking. The reader design, library schema and offline voices are unchanged.

See [validation and remaining device checks](https://github.com/Shefin-z/Folio-Voice/blob/v1.0.6/TESTING.md).
