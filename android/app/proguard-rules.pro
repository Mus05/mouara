# Mouara ships without minification for now; rules kept for when R8 is enabled.
-keepattributes *Annotation*, InnerClasses, Signature, EnclosingMethod
-keep class com.metrolist.innertubex.** { *; }
-keep class com.mouara.music.**$$serializer { *; }
-dontwarn org.slf4j.**
-dontwarn java.lang.management.**
