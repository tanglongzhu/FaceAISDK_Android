-dontwarn kotlinx.parcelize.Parcelize

# Keep metadata used by Gson, EasyHttp and runtime reflection.
-keepattributes Signature
-keepattributes InnerClasses,EnclosingMethod
-keepattributes RuntimeVisibleAnnotations,RuntimeVisibleParameterAnnotations,AnnotationDefault

# App JSON models are parsed by Gson. Keep field names and generic signatures.
-keep class com.bbh.expo.faceai.model.** { *; }
-keep class com.google.gson.reflect.TypeToken { *; }
-keep class * extends com.google.gson.reflect.TypeToken { *; }
-keepclassmembers class * {
    @com.google.gson.annotations.SerializedName <fields>;
}

# EasyHttp reads request API fields by reflection, including @HttpRename values.
-keep class com.bbh.expo.faceai.http.AppRequestHandler { *; }
-keep class com.bbh.expo.faceai.http.AppRequestServer { *; }
-keep class com.bbh.expo.faceai.http.api.** { *; }
-keepclassmembers class * implements com.hjq.http.config.IRequestApi {
    <fields>;
}
-keep class * implements com.hjq.http.listener.OnHttpListener { *; }
-keep class * extends com.hjq.http.model.ResponseClass { *; }

# FaceAISDK exposes public Java APIs and native bridge classes used by JNI.
-keep class com.ai.face.** { *; }
-keep class com.ndk.face.** { *; }
-keep class com.silent.engine.** { *; }
-keep class com.face.libyuv.** { *; }
-keepclasseswithmembernames,includedescriptorclasses class * {
    native <methods>;
}

# UVC camera native callbacks and renderer callbacks are invoked reflectively/JNI-side.
-keep class com.herohan.uvcapp.** { *; }
-keep class com.serenegiant.usb.** { *; }
-keepclassmembers class * implements com.serenegiant.usb.IButtonCallback { *; }
-keepclassmembers class * implements com.serenegiant.usb.IFrameCallback { *; }
-keepclassmembers class * implements com.serenegiant.usb.IStatusCallback { *; }
-keepclassmembers class * implements com.serenegiant.opengl.IDrawer2D { *; }
-keepclassmembers class * implements com.serenegiant.opengl.renderer.IRendererHolder { *; }

# MMKV uses JNI callbacks and native handles.
-keepclasseswithmembers,includedescriptorclasses class com.tencent.mmkv.** {
    native <methods>;
    long nativeHandle;
    private static *** onMMKVCRCCheckFail(***);
    private static *** onMMKVFileLengthError(***);
    private static *** mmkvLogImp(...);
    private static *** onContentChangedByOuterProcess(***);
}

# Bugly crash reporting should keep stack upload and native crash classes intact.
-dontwarn com.tencent.bugly.**
-keep public class com.tencent.bugly.** { *; }

# Fix Missing class errors for com.vanniktech.maven.publish and Android Gradle Plugin APIs
-dontwarn com.vanniktech.maven.publish.**
-dontwarn com.android.build.api.**

# Fix Missing class errors for java.awt (used by Hutool)
-dontwarn java.awt.**
-dontwarn cn.hutool.**
