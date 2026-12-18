import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.dsl.KotlinJvmProjectExtension

plugins {
    id("org.jetbrains.kotlin.jvm")
    `java-gradle-plugin`
}

group = "io.github.depthbomb"

extensions.configure<KotlinJvmProjectExtension> {
    jvmToolchain {
        languageVersion.set(JavaLanguageVersion.of(25))
        vendor.set(JvmVendorSpec.AMAZON)
    }
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_11)
        freeCompilerArgs.add("-Xjdk-release=11")
    }
    explicitApi()
}

tasks.withType<JavaCompile>().configureEach {
    options.release.set(11)
}

dependencies {
    // Dependencies are declared in the root build.gradle.kts so precompiled script accessors see them consistently.
    testImplementation(kotlin("test"))
    testImplementation(gradleTestKit())
}

tasks.withType<Jar>().configureEach {
    from(rootProject.file("LICENSE")) {
        into("META-INF")
    }
}

tasks.withType<Test>().configureEach {
    useJUnitPlatform()
}

gradlePlugin {
    plugins {
        create("preProcessorPlugin") {
            id = "io.github.depthbomb.kotlin-preprocessors"
            implementationClass = "io.github.depthbomb.kotlin.preprocessors.gradle.PreProcessorPlugin"
            displayName = "Kotlin Preprocessors"
            description = "Generate Kotlin compile-time definition constants from Gradle build script values."
        }
    }
}
