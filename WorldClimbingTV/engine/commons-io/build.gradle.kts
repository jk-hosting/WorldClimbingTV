plugins { id("com.android.library") }

val src = (rootProject.extra["engineSrc"] as File).resolve("SharedModules/commons-io-2.8.0/src/main")

android {
    namespace = "org.apache.commons.commonsio"
    sourceSets.getByName("main").java.srcDir(src.resolve("java"))
}
