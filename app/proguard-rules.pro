# R8 / ProGuard configuration for H-Viewer
# Full R8 optimization is enabled via proguard-android-optimize.txt (no -dontoptimize).

-dontusemixedcaseclassnames

# Attributes required by Gson TypeToken, Kotlin/Compose metadata, and annotations
-keepattributes Signature, *Annotation*, InnerClasses, EnclosingMethod, Exceptions

# ---------------------------------------------------------------------------
# App classes requiring reflection, manifest entry, or XML instantiation
# ---------------------------------------------------------------------------
-keep class ml.puredark.hviewer.beans.** { *; }
-keep class ml.puredark.hviewer.HViewerApplication { *; }
-keep class ml.puredark.hviewer.ui.activities.** { *; }
-keep class ml.puredark.hviewer.ui.fragments.** { *; }
-keep class ml.puredark.hviewer.download.DownloadService { *; }
-keep class ml.puredark.hviewer.download.DownloadService$* { *; }
-keep class ml.puredark.hviewer.ui.customs.MorphLoadingView { *; }
-keep class ml.puredark.hviewer.ui.preferences.** { *; }
-dontwarn ml.puredark.hviewer.**

# WebView JavaScript bridges and WebViewClient callbacks
-keepclassmembers class * {
    public <init>(org.json.JSONObject);
    @android.webkit.JavascriptInterface <methods>;
}
-keepclassmembers class * extends android.webkit.WebViewClient {
    public void *(android.webkit.WebView, java.lang.String, android.graphics.Bitmap);
    public boolean *(android.webkit.WebView, java.lang.String);
    public void *(android.webkit.WebView, java.lang.String);
}

# Used by Gson backup/restore for List<Pair<SiteGroup/CollectionGroup, List<...>>>
-keep class androidx.core.util.Pair { *; }

# ---------------------------------------------------------------------------
# Serialization & Parsing (Gson, Jsoup, JsonPath)
# ---------------------------------------------------------------------------
-keep class com.google.gson.** { *; }
-keep class * extends com.google.gson.reflect.TypeToken { *; }
-keep class * implements com.google.gson.TypeAdapterFactory
-keep class * implements com.google.gson.JsonSerializer
-keep class * implements com.google.gson.JsonDeserializer

-keep public class org.jsoup.** {
    public *;
}

-keep class com.jayway.jsonpath.** { *; }
-dontwarn com.jayway.jsonpath.**

# ---------------------------------------------------------------------------
# Networking & DNS (OkHttp, Okio, HttpDns)
# ---------------------------------------------------------------------------
-keep class okhttp3.** { *; }
-keep interface okhttp3.** { *; }
-dontwarn okhttp3.**
-keep class okio.** { *; }
-dontwarn okio.**
-keep class com.sina.util.dnscache.** { *; }

# ---------------------------------------------------------------------------
# Video Player (IjkPlayer / GSYVideoPlayer)
# ---------------------------------------------------------------------------
-keep class tv.danmaku.ijk.media.player.** { *; }
-keep interface tv.danmaku.ijk.media.player.** { *; }
-dontwarn tv.danmaku.ijk.media.player.**
-keep class com.shuyu.gsyvideoplayer.** { *; }
-dontwarn com.shuyu.gsyvideoplayer.**

# ---------------------------------------------------------------------------
# Analytics (Umeng)
# ---------------------------------------------------------------------------
-keep class com.umeng.** { *; }
-keep public class * extends com.umeng.**
-dontwarn com.umeng.**

# ---------------------------------------------------------------------------
# QR Scanning (Google Code Scanner / ML Kit + ZXing fallback)
# ---------------------------------------------------------------------------
# ZXing embedded fallback scanner (AAR ships no consumer rules)
-keep class com.journeyapps.barcodescanner.** { *; }
-keep class com.google.zxing.** { *; }
-dontwarn com.journeyapps.barcodescanner.**
-dontwarn com.google.zxing.**

# Google Code Scanner (ML Kit via Play services): component registrars are
# discovered dynamically through the manifest, R8 full mode can strip them
# and startScan then hangs with no UI and no callback.
-keep class com.google.mlkit.** { *; }
-keep class com.google.android.gms.** { *; }
-dontwarn com.google.mlkit.**
-dontwarn com.google.android.gms.**

# ---------------------------------------------------------------------------
# Pattern Lock & Directory Chooser (legacy AARs without consumer rules)
# ---------------------------------------------------------------------------
-keep class me.zhanghai.android.patternlock.** { *; }
-dontwarn me.zhanghai.android.patternlock.**
-keep class net.rdrei.android.dirchooser.** { *; }
-dontwarn net.rdrei.android.dirchooser.**
-keep class com.gu.option.** { *; }
-dontwarn com.gu.option.**

# ---------------------------------------------------------------------------
# Bundled email jars (commons-email / JavaMail reflection handlers) & optional JDK refs
# ---------------------------------------------------------------------------
-keep class org.apache.** { *; }
-dontwarn org.apache.**
-keep class com.sun.mail.** { *; }
-dontwarn com.sun.mail.**

-dontwarn java.beans.**
-dontwarn com.fasterxml.jackson.**
-dontwarn org.json.**
-dontwarn java.lang.invoke.**
-dontwarn sun.misc.Unsafe
-dontwarn javax.annotation.**
-dontwarn kotlin.**
