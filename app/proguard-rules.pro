# WorkManager can restore maintenance requests created by an earlier version.
-keep class dev.folio.voice.Maintenance { public <init>(...); }
# PDFBox locates bundled font data relative to its package.
-keepnames class com.tom_roush.**
# Optional PDFBox JPEG2000 decoder was never bundled. Page rasterization uses PdfRenderer.
-dontwarn com.gemalto.jp2.JP2Decoder
