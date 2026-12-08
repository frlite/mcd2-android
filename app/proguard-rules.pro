# 无代码混淆；保留 JavaScript 接口（如果后续开启 minify，需要这些规则）
-keepclassmembers class com.frlite.mcd2.MainActivity$WebAppBridge {
    public *;
}
-keep class androidx.webkit.** { *; }
