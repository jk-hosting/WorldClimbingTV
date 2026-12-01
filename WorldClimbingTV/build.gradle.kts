plugins {
    id("com.android.application") version "8.2.2" apply false
    id("com.android.library") version "8.2.2" apply false
    id("org.jetbrains.kotlin.android") version "1.9.22" apply false
    id("com.google.protobuf") version "0.9.4" apply false
}

// SmartTube engine pins (SharedModules/constants.gradle and exoplayer-amzn constants.gradle).
extra["okhttpVersion"] = "3.12.13"
extra["cronetVersion"] = "105.5195.68"
extra["rxJavaVersion"] = "2.2.21"
extra["rxAndroidVersion"] = "2.1.1"
extra["gsonVersion"] = "2.8.2"
extra["checkerVersion"] = "2.5.0"
extra["protobufVersion"] = "3.17.3"

val engineSrc: File = rootDir.resolve("../SmartTube")
extra["engineSrc"] = engineSrc

subprojects {
    // Build outputs go to /tmp, same as Beam.
    val projectPath = project.path.replace(':', '/')
    layout.buildDirectory.set(File("/tmp/WorldClimbingTVBuild$projectPath"))

    configurations.all {
        // The engine is written against OkHttp 3.12 (SmartTube forces the same version).
        resolutionStrategy.force("com.squareup.okhttp3:okhttp:${rootProject.extra["okhttpVersion"]}")
        resolutionStrategy.force("org.chromium.net:cronet-api:${rootProject.extra["cronetVersion"]}")
    }

    if (path.startsWith(":engine:")) {
        pluginManager.withPlugin("com.android.library") {
            extensions.configure<com.android.build.gradle.LibraryExtension> {
                compileSdk = 34
                defaultConfig { minSdk = 26 }
                compileOptions {
                    sourceCompatibility = JavaVersion.VERSION_1_8
                    targetCompatibility = JavaVersion.VERSION_1_8
                }
                // Upstream manifests still carry package="..." (rejected by AGP 8), so every
                // engine module uses this empty one; the app manifest declares the permissions.
                sourceSets.getByName("main").manifest.srcFile(rootDir.resolve("engine/AndroidManifest.xml"))
                lint {
                    abortOnError = false
                    checkReleaseBuilds = false
                }
            }
        }
        pluginManager.withPlugin("org.jetbrains.kotlin.android") {
            tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>().configureEach {
                kotlinOptions.jvmTarget = "1.8"
            }
        }
        tasks.withType<JavaCompile>().configureEach {
            options.compilerArgs.addAll(listOf("-Xlint:none", "-nowarn"))
        }
    }
}
