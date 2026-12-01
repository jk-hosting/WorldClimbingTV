plugins { id("com.android.library") }

val src = (rootProject.extra["engineSrc"] as File).resolve("SharedModules/j2v8/src/main")

android {
    namespace = "com.eclipsesource.v8"
    sourceSets.getByName("main").apply {
        java.srcDir(src.resolve("java"))
        jniLibs.srcDir(src.resolve("jniLibs"))
        resources.srcDir(src.resolve("resources"))
    }
}
