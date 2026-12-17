# WorkManager can restore maintenance requests created by an earlier version.
-keep class dev.folio.voice.Maintenance { public <init>(...); }
# PDFBox locates bundled font data relative to its package.
-keepnames class com.tom_roush.** { *; }
