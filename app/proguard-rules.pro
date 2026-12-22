# Keep kotlinx.serialization metadata and the small local-only DTO/rule classes that are
# serialized to JSON (settings, records, rule pack).
-keepattributes *Annotation*, InnerClasses, Signature, Exceptions
-keep,allowobfuscation,allowshrinking class kotlinx.serialization.**

-keep class com.example.splashskipper.rules.** { *; }
-keepclassmembers class com.example.splashskipper.rules.** { *; }
-keep class com.example.splashskipper.data.** { *; }
-keepclassmembers class com.example.splashskipper.data.** { *; }
