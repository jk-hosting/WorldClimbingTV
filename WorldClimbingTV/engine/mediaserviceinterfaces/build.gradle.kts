plugins { id("com.android.library") }

val src = (rootProject.extra["engineSrc"] as File).resolve("MediaServiceCore/mediaserviceinterfaces/src/main")

android {
    namespace = "com.liskovsoft.mediaserviceinterfaces"
    sourceSets.getByName("main").apply {
        java.srcDir(src.resolve("java"))
        res.srcDir(src.resolve("res"))
    }
}

dependencies {
    implementation(project(":engine:sharedutils"))
    implementation("io.reactivex.rxjava2:rxandroid:${rootProject.extra["rxAndroidVersion"]}")
    implementation("io.reactivex.rxjava2:rxjava:${rootProject.extra["rxJavaVersion"]}")
    implementation("androidx.annotation:annotation:1.1.0")
}
