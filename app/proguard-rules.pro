# Add project specific ProGuard rules here.
# You can control the set of applied configuration files using the
# proguardFiles setting in build.gradle.
#
# For more details, see
#   http://developer.android.com/guide/developing/tools/proguard.html

# If your project uses WebView with JS, uncomment the following
# and specify the fully qualified class name to the JavaScript interface
# class:
#-keepclassmembers class fqcn.of.javascript.interface.for.webview {
#   public *;
#}

# Uncomment this to preserve the line number information for
# debugging stack traces.
#-keepattributes SourceFile,LineNumberTable

# If you keep the line number information, uncomment this to
# hide the original source file name.
#-renamesourcefileattribute SourceFile

# Keep native method owners so R8/ProGuard cannot rename classes that are
# referenced from C++ by mangled JNI symbol (Java_at_msd_friehs_1bicha_...).
-keepclasseswithmembers class at.msd.friehs_bicha.cdcsvparser.core.JniCoreNative {
    native <methods>;
}

-dontwarn org.bouncycastle.jsse.BCSSLParameters
-dontwarn org.bouncycastle.jsse.BCSSLSocket
-dontwarn org.bouncycastle.jsse.provider.BouncyCastleJsseProvider
-dontwarn org.conscrypt.Conscrypt$Version
-dontwarn org.conscrypt.Conscrypt
-dontwarn org.conscrypt.ConscryptHostnameVerifier
-dontwarn org.openjsse.javax.net.ssl.SSLParameters
-dontwarn org.openjsse.javax.net.ssl.SSLSocket
-dontwarn org.openjsse.net.ssl.OpenJSSE
# PdfBox-Android: the JPEG 2000 decoder is an optional separate library;
# statement PDFs carry no JPX images.
-dontwarn com.gemalto.jp2.**
# BouncyCastle is excluded (encrypted PDFs only).
-dontwarn org.bouncycastle.**
# kotlinx-datetime: only a TimeZone's toString() reads the tz-data version
# (no such class on Android); the app never prints a TimeZone.
-dontwarn java.time.zone.ZoneRulesProvider
