# MENUCHI :app module — R8/ProGuard rules.
# Minification is currently disabled (isMinifyEnabled = false); these rules keep the
# kotlinx.serialization models shipped by :core:common correct if it is enabled later.

-keepattributes *Annotation*, InnerClasses, Signature

# kotlinx.serialization runtime companions/serializers generated for :core:common models
-keepclassmembers class ir.menuchi.core.common.** {
    *** Companion;
}
-keepclasseswithmembers class ir.menuchi.core.common.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class ir.menuchi.core.common.**$$serializer { *; }
-keepclassmembers class ir.menuchi.core.common.**$$serializer { *** INSTANCE; }

-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers @kotlinx.serialization.Serializable class * {
    static ***$* Companions;
    static {
        *** Companion;
    }
}
