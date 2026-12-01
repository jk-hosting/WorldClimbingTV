plugins { id("com.android.library") }

val src = (rootProject.extra["engineSrc"] as File).resolve("exoplayer-amzn-2.10.6/library/ui/src/main")

android {
    namespace = "com.google.android.exoplayer2.ui"
    sourceSets.getByName("main").apply {
        java.srcDir(src.resolve("java"))
        res.srcDir(src.resolve("res"))
    }
}

dependencies {
    implementation(project(":engine:sharedutils"))
    implementation(project(":engine:exo-core"))
    implementation("androidx.media:media:1.0.1")
    implementation("androidx.annotation:annotation:1.1.0")
    compileOnly("org.checkerframework:checker-qual:${rootProject.extra["checkerVersion"]}")
}
