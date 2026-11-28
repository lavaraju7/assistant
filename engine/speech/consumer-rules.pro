# Proguard rules for engine:speech
-keep class com.assistant.engine.speech.** { *; }
# sherpa-onnx's native library reads these config classes' fields and calls their methods by name.
-keep class com.k2fsa.sherpa.onnx.** { *; }
