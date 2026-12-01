plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.android")
}

val src = (rootProject.extra["engineSrc"] as File).resolve("SharedModules/sharedutils/src/main")
val okhttp = rootProject.extra["okhttpVersion"]
val cronet = rootProject.extra["cronetVersion"]

android {
    namespace = "com.liskovsoft.sharedutils"
    sourceSets.getByName("main").apply {
        java.srcDir(src.resolve("java"))
        res.srcDir(src.resolve("res"))
    }
}

dependencies {
    implementation(project(":engine:commons-io"))
    implementation("androidx.appcompat:appcompat:1.2.0")
    implementation("androidx.preference:preference:1.1.0")
    implementation("com.squareup.okhttp3:okhttp:$okhttp")
    implementation("com.squareup.okhttp3:okhttp-dnsoverhttps:$okhttp")
    implementation("com.squareup.okhttp3:logging-interceptor:$okhttp")
    implementation("com.squareup.okhttp3:okhttp-brotli:4.1.0")
    implementation("com.localebro:okhttpprofiler:1.0.8") { exclude(group = "com.squareup.okhttp3", module = "okhttp") }
    implementation("org.chromium.net:cronet-api:$cronet")
    implementation("org.chromium.net:cronet-embedded:$cronet")
    implementation("com.google.code.gson:gson:${rootProject.extra["gsonVersion"]}")
    implementation("io.reactivex.rxjava2:rxandroid:${rootProject.extra["rxAndroidVersion"]}")
    implementation("io.reactivex.rxjava2:rxjava:${rootProject.extra["rxJavaVersion"]}")
    implementation("com.jakewharton:disklrucache:2.0.2")
    implementation("info.guardianproject.netcipher:netcipher:2.1.0")
    implementation("androidx.core:core-ktx:1.12.0")
    implementation("dnsjava:dnsjava:2.1.9")
}
