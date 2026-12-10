# kotlinx.serialization keeps generated serializers; the generated client models are annotated.
-keepattributes *Annotation*, InnerClasses
-dontwarn org.slf4j.**
-keep class com.streamology.ott.generated.** { *; }
-keep class com.streamology.ott.client.** { *; }
