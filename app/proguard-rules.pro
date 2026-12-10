-dontwarn javax.naming.**
-dontwarn javax.security.**
-dontwarn java.lang.invoke.**
-dontwarn org.bouncycastle.**
-dontwarn okhttp3.**
-dontwarn okio.**

# Keep BouncyCastle security providers and JSSE classes instantiated via reflection
-keep class org.bouncycastle.jce.provider.BouncyCastleProvider { *; }
-keep class org.bouncycastle.jsse.provider.BouncyCastleJsseProvider { *; }
-keep class org.bouncycastle.jcajce.provider.** { *; }
-keep class org.bouncycastle.jsse.provider.** { *; }
-keep class org.bouncycastle.tls.** { *; }
-keep class org.bouncycastle.crypto.** { *; }
-keep class org.bouncycastle.asn1.** { *; }
-keep class org.bouncycastle.math.ec.** { *; }

# Keep OkHttp / Okio
-keep class okhttp3.** { *; }
-keep interface okhttp3.** { *; }
-keep class okio.** { *; }
