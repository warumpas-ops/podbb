-dontwarn javax.naming.**
-dontwarn javax.security.**
-dontwarn java.lang.invoke.**
-dontwarn org.bouncycastle.**
-dontwarn okhttp3.**
-dontwarn okio.**

-keepattributes Signature,InnerClasses,EnclosingMethod,*Annotation*

# Keep BouncyCastle security providers, JSSE, TLS, and JCA/Crypto classes (exclude unused PQC)
-keep class org.bouncycastle.jce.** { *; }
-keep class org.bouncycastle.jsse.** { *; }
-keep class org.bouncycastle.tls.** { *; }
-keep class org.bouncycastle.jcajce.** { *; }
-keep class org.bouncycastle.crypto.** { *; }
-keep class org.bouncycastle.asn1.** { *; }
-keep class org.bouncycastle.math.** { *; }
-keep class org.bouncycastle.util.** { *; }

# Keep OkHttp / Okio
-keep class okhttp3.** { *; }
-keep interface okhttp3.** { *; }
-keep class okio.** { *; }
