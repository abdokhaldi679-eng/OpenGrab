# Regles ProGuard/R8 pour OpenGrab.

# kotlinx.serialization : serialiseurs generes a la compilation et references explicitement.
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**

# OkHttp / Conscrypt / BouncyCastle : classes optionnelles absentes de l'APK.
-dontwarn org.bouncycastle.**
-dontwarn org.conscrypt.**
-dontwarn org.openjsse.**
-dontwarn org.codehaus.mojo.animal_sniffer.**
-dontwarn javax.annotation.**
-dontwarn okhttp3.internal.platform.**
