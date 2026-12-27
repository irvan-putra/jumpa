plugins {
    id("com.android.application")
    jacoco
}

val appVersionName = "0.1.1"
val appVersionCode = 2

base {
    archivesName.set("jumpa-v$appVersionName")
}

android {
    namespace = "com.vanipy.jumpa"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.vanipy.jumpa"
        minSdk = 26
        targetSdk = 34
        versionCode = appVersionCode
        versionName = appVersionName
    }

    signingConfigs {
        create("release") {
            val ks = System.getenv("JUMPA_KEYSTORE_FILE")
            if (ks != null) {
                storeFile = file(ks)
                storePassword = System.getenv("JUMPA_STORE_PASSWORD")
                keyAlias = System.getenv("JUMPA_KEY_ALIAS")
                keyPassword = System.getenv("JUMPA_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            if (System.getenv("JUMPA_KEYSTORE_FILE") != null) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    buildFeatures {
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            // Robolectric defines the app's classes in its own sandbox classloader, which reports no
            // source location; without this every class a Robolectric test exercises is measured as
            // if it never ran. jdk.internal.* is out because the JDK's loader is not this app's code.
            all {
                it.extensions.configure<org.gradle.testing.jacoco.plugins.JacocoTaskExtension> {
                    setIncludeNoLocationClasses(true)
                    setExcludes(listOf("jdk.internal.*"))
                }
                // Use Google's Maven Central mirror for Robolectric's runtime framework download.
                it.systemProperty("robolectric.dependency.repo.id", "central-mirror")
                it.systemProperty(
                    "robolectric.dependency.repo.url",
                    "https://maven-central.storage-download.googleapis.com/maven2",
                )
                // A bundle built from resolved artifacts makes these tests work without a network.
                val bundle = project.findProperty("robolectricBundleDir") as String?
                if (bundle != null) {
                    it.systemProperty(
                        "robolectric.dependency.dir",
                        rootProject.file(bundle).absolutePath,
                    )
                }
            }
        }
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
    // Local-only JVM tests (Robolectric); never shipped in the APK.
    testImplementation("org.robolectric:robolectric:4.14.1")
}

// ---- coverage ------------------------------------------------------------------------------
// The measured classes are the ones the build actually writes, read from the directories rather
// than a guessed single path: Kotlin puts its output under tmp/kotlin-classes, Java under
// intermediates/javac. R and BuildConfig are generated from the manifest and resources, not
// written in this repo, so they are the only classes left out.
jacoco { toolVersion = "0.8.16" }

// The tooling comes from cacah, our fork of JaCoCo, pinned to the tag v0.8.17-cacah.9 so the
// version a measurement came from can be read back later. It differs from upstream only in three
// filters for bytecode the Kotlin and Compose compilers write and no call site can reach; nothing
// of ours is excluded. https://github.com/irvan-putra/cacah
//
// The agent stays on upstream. Filtering happens when the report is built, in core and report; the
// agent only records probes and applies no filter. The agent cacah publishes on JitPack does not
// instrument this app's own classes - the exec comes back with the library classes and none of
// com.vanipy - so pinning it empties the measurement while the build stays green.
configurations.configureEach {
    if (name.startsWith("jacoco")) {
        resolutionStrategy.eachDependency {
            if (requested.group == "org.jacoco" && requested.name != "org.jacoco.agent") {
                useTarget("com.github.irvan-putra.cacah:${requested.name}:v0.8.17-cacah.9")
            }
        }
    }
}

val appClasses = files(
    fileTree(layout.buildDirectory.dir("tmp/kotlin-classes/debug")) {
        include("com/vanipy/jumpa/**")
        exclude("**/R.class", "**/R\$*.class", "**/BuildConfig.class")
    },
    fileTree(layout.buildDirectory.dir("intermediates/javac/debug/compileDebugJavaWithJavac/classes")) {
        include("com/vanipy/jumpa/**")
        exclude("**/R.class", "**/R\$*.class", "**/BuildConfig.class")
    }
)

// Both layouts AGP has used for the unit-test execution data, listed together: an empty
// executionData set makes the report task skip silently, which reads as "nothing to report".
val unitData = fileTree(layout.buildDirectory) {
    include("outputs/unit_test_code_coverage/debugUnitTest/**/*.exec")
    include("jacoco/testDebugUnitTest.exec")
}

tasks.register<JacocoReport>("jacocoTestReport") {
    dependsOn("testDebugUnitTest")
    classDirectories.setFrom(appClasses)
    sourceDirectories.setFrom(files("src/main/java"))
    executionData.setFrom(unitData)
    reports {
        xml.required.set(true)
        html.required.set(true)
        csv.required.set(true)
    }
}
