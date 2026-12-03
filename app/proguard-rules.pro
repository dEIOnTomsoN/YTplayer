# ---------------------------------------------------------------
# NewPipeExtractor (upstream-recommended rules)
# Rhino is used to run YouTube's JS for signature/n-parameter
# deobfuscation. If R8 strips or renames it, release builds crash
# at stream-extraction time even though debug builds work.
# ---------------------------------------------------------------
-keep class org.mozilla.javascript.** { *; }
-keep class org.mozilla.classfile.ClassFileWriter
-dontwarn org.mozilla.javascript.JavaToJSONConverters
-dontwarn org.mozilla.javascript.tools.**
-dontwarn java.beans.**
-keep class javax.script.** { *; }
-dontwarn javax.script.**
-keep class jdk.dynalink.** { *; }
-dontwarn jdk.dynalink.**

# Extractor internals (reflection-based timeago patterns, service registry)
-keep class org.schabi.newpipe.extractor.** { *; }
-keepclassmembers class org.schabi.newpipe.extractor.timeago.patterns.** { *; }

# protobuf-javalite generated messages (used by the YouTube extractor)
-keepclassmembers class * extends com.google.protobuf.GeneratedMessageLite {
    <fields>;
}

# Optional deps referenced by jsoup / OkHttp that are absent on Android
-dontwarn com.google.re2j.**
-dontwarn org.jspecify.annotations.**
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# Room entities (column names matter for schema export / future migrations)
-keep class com.privatestream.app.data.local.entity.** { *; }
