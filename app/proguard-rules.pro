# QingheLedger ProGuard / R8 rules

# Preserve Kotlin metadata required by moshi-kotlin reflection (KotlinJsonAdapterFactory)
-keep class kotlin.Metadata { *; }

# Keep Moshi reflection & generated adapters
-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod
-keep class com.squareup.moshi.** { *; }
-keep @com.squareup.moshi.JsonClass class * { *; }
-keepclassmembers @com.squareup.moshi.JsonClass class * {
    public <init>(...);
}
-keepclassmembers class kotlin.jvm.internal.DefaultConstructorMarker { *; }

# Preserve backup envelope, parsing rules, and Room entities serialized directly via Moshi
-keep class com.example.data.backup.LedgerBackupEnvelope { *; }
-keep class com.example.data.backup.ImportConflictMode { *; }
-keep class com.example.autocapture.ParsingRule { *; }
-keep class com.example.autocapture.ParsingRuleSet { *; }
-keep class com.example.data.db.**Entity { *; }
-keep class com.example.data.db.AccountDeltaProjection { *; }

# Keep line numbers & source files for readable release stack traces (with mapping.txt)
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# ML Kit offline Chinese OCR
-keep class com.google.mlkit.** { *; }
-dontwarn com.google.mlkit.**
-dontwarn com.google.android.gms.**

# Suppress benign warnings from optional / transitive references
-dontwarn com.google.errorprone.annotations.**
-dontwarn javax.annotation.**
-dontwarn org.jetbrains.annotations.**
