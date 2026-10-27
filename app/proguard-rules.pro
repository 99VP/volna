# R8: релизная сборка.
# NewPipeExtractor местами ходит через reflection/ServiceLoader.
-keep class org.schabi.newpipe.** { *; }
-keep class org.jsoup.** { *; }
-keep class com.grack.nanojson.** { *; }
-keep class org.mozilla.javascript.** { *; }
-keep class org.yaml.snakeyaml.** { *; }

# Нужно для читаемых stack trace и сериализации.
-keepattributes Signature,InnerClasses,EnclosingMethod,*Annotation*
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

-dontwarn org.mozilla.javascript.**
-dontwarn javax.annotation.**
-dontwarn org.jsoup.**
-dontwarn org.slf4j.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.brotli.**
# SnakeYAML умеет работать с JavaBeans, которых нет в Android.
-dontwarn java.beans.**
-dontwarn javax.script.**
