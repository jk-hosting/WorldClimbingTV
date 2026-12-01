plugins { id("com.android.library") }

val src = (rootProject.extra["engineSrc"] as File).resolve("exoplayer-amzn-2.10.6/library/dash/src/main")

android {
    namespace = "com.google.android.exoplayer2.source.dash"
    sourceSets.getByName("main").java.srcDir(src.resolve("java"))
}

dependencies {
    implementation(project(":engine:exo-core"))
    implementation(project(":engine:mediaserviceinterfaces"))
    implementation(project(":engine:sharedutils"))
    implementation(project(":engine:youtubeapi"))
    implementation("androidx.annotation:annotation:1.1.0")
    compileOnly("org.checkerframework:checker-qual:${rootProject.extra["checkerVersion"]}")
}
