# Release builds shrink unused code (R8) but do not rename it: enum names stored in the
# database, JNI lookups and crash stack traces all keep working, at a small size cost.
-dontobfuscate

# Commons Compress (P2.2, decision 48) references optional codecs we do not ship; only its
# bzip2 and tar classes are used.
-dontwarn com.github.luben.zstd.**
-dontwarn org.brotli.dec.**
-dontwarn org.tukaani.xz.**
-dontwarn org.objectweb.asm.**
