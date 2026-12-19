plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
    alias(libs.plugins.room)
}

android {
    namespace = "com.stashoptimizer.data"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        minSdk = 26
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        consumerProguardFiles("consumer-rules.pro")
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    testOptions {
        unitTests {
            isReturnDefaultValues = true
            // Robolectric tests read the bundled assets/gamedata-sources.json.
            isIncludeAndroidResources = true
            all {
                // Robolectric can't download its Android runtime into a home folder whose path has a space.
                if (System.getProperty("user.home").contains(' ') && File("C:/Users/Public").isDirectory) {
                    it.systemProperty("maven.repo.local", "C:/Users/Public/robolectric-m2")
                }
            }
        }
    }
}

room {
    schemaDirectory("$projectDir/schemas")
}

dependencies {
    api(project(":core"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    // Hilt 2.61 bundles a kotlin-metadata reader that stops at Kotlin 2.4; give it one that reads 2.5.
    ksp(libs.kotlin.metadata.jvm)
    implementation(libs.androidx.hilt.work)
    ksp(libs.androidx.hilt.compiler)

    api(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)

    api(libs.work.runtime.ktx)
    implementation(libs.datastore.preferences)
    implementation(libs.tink.android)

    implementation(libs.retrofit)
    implementation(libs.okhttp)
    api(libs.kotlinx.serialization.json)
    api(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
}
