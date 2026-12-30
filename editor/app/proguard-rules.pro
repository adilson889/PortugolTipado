# ============================================================
# proguard-rules.pro — PortugolTipado
# ============================================================

# ---------- WebView: ponte JS <-> Kotlin ----------
# Mantém os métodos anotados com @JavascriptInterface.
# Sem isto, o R8 renomeia-os e o JavaScript do WebView deixa de os encontrar.
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}

# ---------- Pontos de entrada Android ----------
# O R8 já faz isto por defeito, mas deixar explícito é boa prática.
-keep public class * extends android.app.Activity
-keep public class * extends android.app.Service
-keep public class * extends android.content.BroadcastReceiver
-keep public class * extends android.content.ContentProvider
-keep public class * extends android.app.Application

# ---------- WorkManager e Room (criados por reflexão) ----------
-keep class * extends androidx.work.ListenableWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}
-keep class * extends androidx.work.InputMerger { <init>(); }
-keep class * extends androidx.room.RoomDatabase { <init>(); }
-keep class * implements androidx.startup.Initializer { <init>(); }

# ---------- Avisos de classes que não existem no Android ----------
-dontwarn kotlinx.coroutines.**
-dontwarn org.jetbrains.annotations.**

# ---------- Stack traces legíveis ----------
# Preserva o número da linha para os crashes serem rastreáveis.
-keepattributes SourceFile, LineNumberTable
-renamesourcefileattribute SourceFile