# LiteRT-LM calls back into its Kotlin classes from native code and uses reflection and Gson.
-keep class com.google.ai.edge.litertlm.** { *; }
-keep class com.google.gson.** { *; }
-keepattributes Signature, *Annotation*, InnerClasses, EnclosingMethod
-dontwarn com.google.ai.edge.litertlm.**
-dontwarn kotlin.reflect.**
-keep class kotlin.Metadata { *; }
# Their native halves look these up by name.
-keep class com.k2fsa.sherpa.onnx.** { *; }
-keep class com.sun.jna.** { *; }
-keep class * implements com.sun.jna.** { *; }
-keep class * extends com.sun.jna.** { *; }
-dontwarn java.awt.**
-dontwarn org.apache.commons.compress.**
-dontwarn org.tukaani.xz.**
# Left out on purpose, see build.gradle.kts.
-dontwarn com.google.android.play.**
