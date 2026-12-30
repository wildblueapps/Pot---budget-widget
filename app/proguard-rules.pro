# Keep Room entities & DAOs
-keep class com.budgetwidget.app.data.** { *; }

# Keep OkHttp / Kotlin coroutines
-dontwarn okhttp3.**
-dontwarn okio.**
-keepattributes Signature, InnerClasses, EnclosingMethod
