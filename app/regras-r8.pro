# Bibliotecas que o código nativo (JNI) chama pelo nome: não podem ser renomeadas nem removidas.
-keep class com.google.mediapipe.** { *; }
-keep class com.google.protobuf.** { *; }
-keep class com.google.mlkit.** { *; }
-keep class com.google.android.gms.internal.mlkit_vision_** { *; }
-dontwarn com.google.mediapipe.**
-dontwarn com.google.protobuf.**
-dontwarn javax.annotation.**
-dontwarn com.google.auto.value.**

# Relatório de travamento legível: mantém nomes de arquivo e linhas.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# O MediaPipe traz junto um gerador de código (AutoValue) que só roda no computador, nunca no celular.
-dontwarn javax.lang.model.**
-dontwarn autovalue.shaded.**
-dontwarn com.google.auto.**
-dontwarn javax.tools.**
-dontwarn javax.annotation.processing.**
