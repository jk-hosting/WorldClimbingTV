# Release shrinking/optimisation (R8).
#
# Optimised: the app (com.jk.worldclimbingtv), Compose and the rest of AndroidX, Kotlin and
# kotlinx (they ship their own consumer rules). Kept whole: the SmartTube engine
# (MediaServiceCore, SharedModules, its ExoPlayer fork, J2V8) and every library it brings
# (the packages below, taken from the release APK): they rely on reflection, annotations,
# JNI and generated code.

-dontobfuscate
-keepattributes Signature,*Annotation*,InnerClasses,EnclosingMethod,Exceptions,SourceFile,LineNumberTable

# Engine.
-keep class com.liskovsoft.** { *; }
-keep class com.google.** { *; }
-keep class com.eclipsesource.** { *; }
-keep class android.support.** { *; }

# dav1d decoder: libdav1dJNI.so binds to these names.
-keep class com.example.beam.dav1d.** { *; }

# Engine libraries.
-keep class com.fasterxml.** { *; }
-keep class com.florianingerl.** { *; }
-keep class com.grack.** { *; }
-keep class com.itkacher.** { *; }
-keep class com.jakewharton.** { *; }
-keep class com.jayway.** { *; }
-keep class com.localebro.** { *; }
-keep class net.minidev.** { *; }
-keep class okhttp3.** { *; }
-keep class okio.** { *; }
-keep class retrofit2.** { *; }
-keep class io.reactivex.** { *; }
-keep class org.reactivestreams.** { *; }
-keep class org.apache.** { *; }
-keep class org.brotli.** { *; }
-keep class org.chromium.** { *; }
-keep class org.conscrypt.** { *; }
-keep class org.objectweb.** { *; }
-keep class org.slf4j.** { *; }
-keep class org.xbill.** { *; }
-keep class org.codehaus.** { *; }
-keep class info.guardianproject.** { *; }
-keep class gen.** { *; }

# The app's enums are saved in Bundles (Serializable) by rememberSaveable.
-keepclassmembers enum com.jk.worldclimbingtv.** { *; }

# The engine references optional platforms/libraries it never uses here.
-dontwarn **
