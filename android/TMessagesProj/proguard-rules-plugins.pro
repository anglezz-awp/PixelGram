# Plugin engine & exteraHook rules
# Arbitrary plugins and plugins-pysdk resolve Telegram/Android/exteraGram classes,
# methods, and fields by name via Chaquopy and exteraHook (Xposed/LSPlant).
-dontoptimize
-dontobfuscate

-keep,allowshrinking class ** {
    *;
}

-keep class com.exteragram.messenger.api.** { *; }
-keep class com.exteragram.messenger.plugins.** { *; }
-keep class com.exteragram.messenger.ExteraConfig { *; }
-keep class com.exteragram.messenger.ExteraConfigKt { *; }
-keep class com.exteragram.messenger.utils.** { *; }
-keep class !org.telegram.messenger.R,!org.telegram.messenger.R$*,org.telegram.messenger.* { *; }
-keep class org.telegram.tgnet.** { *; }
-keep class org.telegram.tlgen.** { *; }
-keep class org.telegram.messenger.R
-keep class org.telegram.messenger.R$* { public static <fields>; }
-keep class org.telegram.ui.ChatActivity { *; }
-keep class org.telegram.ui.Components.ChatAttachAlert { *; }
-keep class org.telegram.ui.Components.ChatAttachAlert$ButtonsAdapter { *; }
-keep class org.telegram.ui.Components.glass.GlassTabView { *; }
-keep class org.telegram.ui.ActionBar.BottomSheet { *; }
-keep class de.robv.android.xposed.** { *; }
-keep class com.exteragram.hook.** { *; }
-keep class com.chaquo.python.** { *; }
-keep class android_utils.** { *; }
-keep class client_utils.** { *; }
-keep class org.mvel2.** { *; }
-dontwarn org.mvel2.**
-keep class okhttp3.** { *; }
-keep class com.google.android.material.** { *; }
-keep class com.android.dx.** { *; }
-keep class kotlin.** { *; }
-keep class ** extends com.exteragram.messenger.preferences.BasePreferencesActivity {
    <init>();
}
-keep class com.exteragram.messenger.security.SensitiveRequestSwitch {
    private static native <methods>;
}
-dontwarn androidx.car.app.SurfaceCallback
-dontwarn androidx.car.app.SurfaceContainer
-dontwarn java.awt.Component
-dontwarn javax.script.**
-dontwarn okhttp3.**
-dontwarn okio.**
