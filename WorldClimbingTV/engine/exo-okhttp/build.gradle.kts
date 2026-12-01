plugins { id("com.android.library") }

// ExoPlayer's OkHttp data source (SmartTube's copy): pooled connections for media requests.
val src = (rootProject.extra["engineSrc"] as File).resolve("exoplayer-amzn-2.10.6/extensions/okhttp/src/main")

android {
    namespace = "com.google.android.exoplayer2.ext.okhttp"
    sourceSets.getByName("main").java.srcDir(src.resolve("java"))
}

dependencies {
    implementation(project(":engine:exo-core"))
    implementation("androidx.annotation:annotation:1.1.0")
    compileOnly("org.checkerframework:checker-qual:${rootProject.extra["checkerVersion"]}")
    api("com.squareup.okhttp3:okhttp:${rootProject.extra["okhttpVersion"]}")
}
