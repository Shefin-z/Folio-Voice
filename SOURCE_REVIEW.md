# Review of the supplied references

The supplied screenshots guided the workflow coverage, including the reader, contents, sleep timer, speech preferences and notification controls. Folio Voice keeps its original green-and-paper design and original artwork. The screenshots are not bundled as app assets.

Evie's [open-source page](https://evoicereader.com/open-source/) lists EpubLib, PDFium, EbookConverter, PDFBox and Readability4J. This is a list of component dependencies. It does not provide the complete Evie application source or a license to its interface assets.

| Component | Review and application decision |
| --- | --- |
| [EbookConverter](https://github.com/faltiska/EbookConverter) | Inspected commit `e1dd68efabba5b33178fe5dc682dc775984ec802`. Android library with JNI, native libmobi, libxml2, iconv and unzip plus Adobe-derived Java converters. It is a promising route to improve Kindle conversion. No code was incorporated in this release. |
| [libmobi in that tree](https://github.com/faltiska/EbookConverter/tree/master/jni/libs/libmobi) | Its COPYING is LGPLv3 and the `mobi.h` header specifies LGPLv3-or-later. A future integration must retain the applicable notices and assess distribution obligations for the actual linkage and modifications. The wrapper tree lacks a top-level LICENSE file, so its bundled files and provenance need individual review before reuse. |
| [EpubLib](https://www.siegmann.nl/epublib) | An EPUB library listed by Evie. Folio Voice currently uses its own ZIP/spine importer with jsoup. Replacing it has not been evaluated in a build. |
| [PDFium](https://android.googlesource.com/platform/external/pdfium/) | Listed by Evie for PDF processing. Folio Voice uses Android's PdfRenderer for page display and PdfBox Android for extraction. Direct PDFium integration is not needed for this preview. |
| [Evie's PDFBox fork](https://github.com/faltiska/pdfbox) | Listed by Evie. The existing Folio implementation uses TomRoush's Android port, whose dependency and license are recorded in DEPENDENCIES.md. The supplied fork has not been compiled or integrated. |
| [Readability4J](https://github.com/dankito/Readability4J) | Kotlin extraction of article content. Its upstream LICENSE is Apache 2.0. It could help with article imports. Folio Voice currently imports local HTML without fetching websites, so it was not added. |

The converter's build files declare Android NDK support and four ABIs including arm64-v8a. Its native makefile includes encryption-related code. Any adoption must preserve the application's DRM rejection behavior. It also needs tests for malformed files, current Android native-library compatibility, conversion fidelity and package size before format support can be claimed.

The HTML preview is independent browser code. It demonstrates text imports and reading interactions. It does not contain the Android document parsers, native speech engine, OCR or system media service. Its local browser-voice list is generated at runtime and excludes voices reported as network services.

This review records what was inspected and what is still untested. It does not claim all upstream components have been integrated or audited.
