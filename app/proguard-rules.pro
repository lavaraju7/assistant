# Release builds shrink unused code (R8) but do not rename it: enum names stored in the
# database, JNI lookups and crash stack traces all keep working, at a small size cost.
-dontobfuscate
