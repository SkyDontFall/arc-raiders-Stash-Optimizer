plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}
java { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }
dependencies {
    implementation(libs.kotlinx.serialization.json)
    testImplementation(libs.junit)
}
// Builds the bundled offline snapshot: ./gradlew :core:buildSnapshot -PmfDir=... -Pcommunity=... -Parctracker=... -Pout=...
tasks.register<JavaExec>("buildSnapshot") {
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("app.stashopt.core.SnapshotToolKt")
    args(
        (project.findProperty("mfDir") ?: "") as String,
        (project.findProperty("community") ?: "") as String,
        (project.findProperty("arctracker") ?: "") as String,
        (project.findProperty("out") ?: "") as String,
    )
}
