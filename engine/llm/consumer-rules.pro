# Proguard rules for engine:llm
-keep class com.assistant.engine.llm.** { *; }
# LiteRT-LM ships no R8 rules; its native library calls back into these classes by name.
-keep class com.google.ai.edge.litertlm.** { *; }
-dontwarn com.google.ai.edge.litertlm.**
