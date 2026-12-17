Folio Voice 1.0.5 improves responsiveness during narration, navigation and chapter changes.

- Speech engine requests and stopping run on an ordered background worker, with unchanged offline voice support.
- Playback saves reading positions and chapter progress asynchronously in ordered transactions, so it does not wait on storage for the next sentence.
- Recent chapters are cached, and the next chapter is prepared in the background within memory limits.
- The library query rests when the library is off-screen, and the reader updates only the paragraphs and controls that need to change.
- Resume and seek avoid unnecessary engine configuration and foreground service restart.

The signed phone APK updates version 1.0.4 and keeps the existing library schema and preferences.
