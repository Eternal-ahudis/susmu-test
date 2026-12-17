# Общие правила и атрибуты для Kotlin / Compose
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod,SourceFile,LineNumberTable
-keep class kotlin.Metadata { *; }

# Доменные модели и API-контракты (kotlinx.serialization)
-keepattributes RuntimeVisibleAnnotations,RuntimeInvisibleAnnotations
-keepclassmembers class * {
    @kotlinx.serialization.SerialName <fields>;
}
-if @kotlinx.serialization.Serializable class **
-keepclassmembers class <1> {
    static <1>$Companion Companion;
}
-keepclassmembers class *$$serializer {
    <fields>;
    <methods>;
}
-keep class ru.susmu.test.core.model.** { *; }
-keep class kotlinx.serialization.** { *; }
-dontwarn kotlinx.serialization.**

# Ktor Server (CIO), Ktor Client (CIO), WebSockets и Coroutines
-keep class io.ktor.** { *; }
-keep class kotlinx.coroutines.** { *; }
-dontwarn io.ktor.**
-dontwarn org.slf4j.**
-dontwarn io.netty.**
-dontwarn org.eclipse.jetty.**
-dontwarn com.typesafe.config.**
-dontwarn java.lang.instrument.**
-dontwarn sun.misc.Unsafe

# Room (сущности, DAO, БД)
-keep class * extends androidx.room.RoomDatabase { *; }
-keep @androidx.room.Entity class * { *; }
-keep @androidx.room.Dao interface * { *; }
-keep class ru.susmu.test.core.storage.db.** { *; }
-dontwarn androidx.room.**

# Koin DI и ViewModel
-keep class org.koin.** { *; }
-keep class ru.susmu.test.di.** { *; }
-keep class * extends androidx.lifecycle.ViewModel {
    <init>(...);
}
-dontwarn org.koin.**

# WorkManager
-keep class * extends androidx.work.ListenableWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters, ...);
}
-keep class * extends androidx.work.CoroutineWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters, ...);
}
-keep class ru.susmu.test.core.client.PendingSubmissionWorker { *; }

# PdfBox-Android (PDF-импорт)
-keep class com.tom_roush.pdfbox.** { *; }
-keep class com.tom_roush.fontbox.** { *; }
-dontwarn com.tom_roush.**
-dontwarn org.bouncycastle.**
-dontwarn org.apache.commons.**
-dontwarn java.awt.**
-dontwarn javax.imageio.**

# ML Kit Barcode Scanning, CameraX и ZXing
-keep class com.google.mlkit.** { *; }
-keep class com.google.android.gms.** { *; }
-keep class androidx.camera.** { *; }
-keep class com.google.zxing.** { *; }
-dontwarn com.google.mlkit.**
-dontwarn com.google.android.gms.**
-dontwarn com.google.android.play.core.**
