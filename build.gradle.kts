plugins {
    id("io.github.depthbomb.gradle-plugin")
}

version = "0.2.0"
description = "Gradle plugin that generates Kotlin compile-time definition constants from Gradle build script values."

dependencies {
    compileOnly(libs.kotlin.gradle.plugin)
    implementation(libs.idea.ext.gradle.plugin)
}
