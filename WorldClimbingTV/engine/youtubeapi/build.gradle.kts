plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.android")
}

val src = (rootProject.extra["engineSrc"] as File).resolve("MediaServiceCore/youtubeapi/src/main")
val cronet = rootProject.extra["cronetVersion"]

android {
    namespace = "com.liskovsoft.youtubeapi"
    sourceSets.getByName("main").apply {
        java.srcDir(src.resolve("java"))
        res.srcDir(src.resolve("res"))
        assets.srcDir(src.resolve("assets"))
    }
}

dependencies {
    implementation(project(":engine:commons-io"))
    implementation(project(":engine:sharedutils"))
    implementation(project(":engine:mediaserviceinterfaces"))
    implementation(project(":engine:j2v8"))
    implementation("com.squareup.retrofit2:retrofit:2.5.0")
    implementation("com.squareup.retrofit2:converter-gson:2.5.0")
    implementation("com.google.code.gson:gson:${rootProject.extra["gsonVersion"]}")
    implementation("com.jayway.jsonpath:json-path:2.4.0")
    implementation("com.google.net.cronet:cronet-okhttp:0.1.0")
    implementation("org.chromium.net:cronet-api:$cronet")
    implementation("io.reactivex.rxjava2:rxandroid:${rootProject.extra["rxAndroidVersion"]}")
    implementation("io.reactivex.rxjava2:rxjava:${rootProject.extra["rxJavaVersion"]}")
    implementation("androidx.annotation:annotation:1.1.0")
    implementation("androidx.core:core-ktx:1.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.7.3")
    implementation("com.github.florianingerl.util:regex:1.1.11")
    implementation("androidx.webkit:webkit:1.11.0")
    implementation("com.grack:nanojson:1.7")
}
