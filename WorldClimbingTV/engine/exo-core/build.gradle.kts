plugins { id("com.android.library") }

val src = (rootProject.extra["engineSrc"] as File).resolve("exoplayer-amzn-2.10.6/library/core/src/main")
val checker = rootProject.extra["checkerVersion"]

android {
    namespace = "com.google.android.exoplayer2.core"
    sourceSets.getByName("main").java.srcDir(src.resolve("java"))
}

dependencies {
    implementation(project(":engine:sharedutils"))
    implementation("androidx.annotation:annotation:1.1.0")
    compileOnly("org.checkerframework:checker-qual:$checker")
    compileOnly("org.checkerframework:checker-compat-qual:$checker")
}
