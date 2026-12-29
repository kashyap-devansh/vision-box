# The hand library brings its own rules. These it only mentions, for building it.
-dontwarn javax.lang.model.**
-dontwarn autovalue.shaded.**
# These are looked up by name while running (from C++, and by Protocol Buffers): shortened, the hand model doesn't load
-keep class com.google.mediapipe.** { *; }
-keep class com.google.ai.edge.litert.** { *; }
-keep class com.google.protobuf.** { *; }
-keepclassmembers class * extends com.google.protobuf.GeneratedMessageLite { <fields>; }
# Its logger looks for its own name among the callers
-keep class com.google.common.flogger.** { *; }
-dontwarn com.google.common.flogger.**
-dontwarn com.google.protobuf.**
# Parts of theirs we leave out: another kind of model, models from the Play Store, profiling, tools for building
-dontwarn com.google.ai.edge.litertlm.**
-dontwarn com.google.android.gms.tasks.**
-dontwarn com.google.android.play.core.**
-dontwarn com.google.auto.value.**
-dontwarn com.google.mediapipe.proto.**
