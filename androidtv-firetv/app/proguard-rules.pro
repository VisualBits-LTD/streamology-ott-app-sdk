# kotlinx.serialization keeps generated serializers; the generated client models are @Serializable.
-keepattributes *Annotation*, InnerClasses
-keep,includedescriptorclasses class live.streamology.ott.generated.**$$serializer { *; }
-keepclassmembers class live.streamology.ott.generated.** { *** Companion; }
-keepclasseswithmembers class live.streamology.ott.generated.** { kotlinx.serialization.KSerializer serializer(...); }
