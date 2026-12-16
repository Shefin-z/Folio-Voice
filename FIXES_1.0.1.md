# Folio Voice 1.0.1

## EPUB imports and book selection

The previous release divided by an uninitialized bitmap sample size while loading book covers. Both a valid JPEG cover and a damaged cover reproduced the ArithmeticException. The decoder now starts at a sample size of one, validates image bounds and limits decoded dimensions. Cover-loading failures fall back to original generated artwork.

EPUB sections are written to disk as they are parsed, reducing peak memory for long books. The archive read budget was increased while retaining a per-entry limit. Identical imports still reconnect by SHA-256, and existing library data and reading positions are preserved.

The Add book menu now offers a single-book picker, a multiple-file picker and folder selection. Folder selection opens a list of checkboxes. Only checked books are imported. Each library entry has explicit Read/Resume and Listen buttons with book-specific accessibility labels. Opening a different book shows a loading state and cancels the previous open request.

Import failures stay visible in a dialog. Provider filenames are recovered from the document URI when metadata queries are unavailable. When both a usable name and MIME type are missing, supported archive formats are detected from their contents. Invalid ZIP/EPUB archives receive a readable error instead of silently returning from the import workflow.

## Speech

Automatic language selection now prioritizes matching dialects with installed offline voices. A stale saved voice falls back to an available local voice with a notice. Engine initialization has an actionable timeout, and engine catalog exceptions are handled. Engine controls continue to use Android's installed TTS service.

## Appearance

The default appearance now follows the supplied references with a dark reading surface, blue toolbar, Contents/Read/Sleep/Learn navigation, purple sentence highlighting and a red playback button. Light and system themes remain selectable. Existing explicit theme choices are retained.

## Validation scope

Local testing uses generated fixtures and selected private EPUBs from the supplied D drive. Those private books are not included in the repository, release files or hosted emulator tests. The full archive-structure check covered 1,620 files. It found 1,617 with standard container/spine metadata, two invalid ZIP files and one malformed XML document. This structure audit is separate from the full-import tests.

The local full-import test covers 22 selected real EPUBs, including the largest files, with cover decoding, section counts and readable chapter files checked. Device tests use generated EPUBs and an independently installed eSpeak engine. Refer to TESTING.md for final results and any device-test limitations.

The 1.0.1 APK uses the same development signing certificate as the original release and a higher version code, permitting an in-place update. The database schema is unchanged. Do not uninstall an existing build merely to update it, since uninstalling removes local application data.
