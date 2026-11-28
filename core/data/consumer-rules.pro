# Proguard rules for core:data
-keep class net.sqlcipher.** { *; }
-dontwarn net.sqlcipher.**
# sqlcipher-android (net.zetetic) is loaded and called through JNI.
-keep class net.zetetic.database.** { *; }
-dontwarn net.zetetic.database.**
# PdfBox-Android's optional JPEG 2000 decoder is not bundled; JPX images in PDFs are skipped.
-dontwarn com.gemalto.jp2.**
