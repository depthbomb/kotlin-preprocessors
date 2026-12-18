plugins {
    kotlin("jvm") version "2.5.0"
    id("io.github.depthbomb.kotlin-preprocessors")
    application
}

kotlinDefinitions {
    definitionsObjectName.set("SamplesBuildConfig")
    define("DEBUG")
    define("APP_VERSION", "0.1.0")
    define("BUILD_NUMBER", 42)
}

dependencies {
    testImplementation(kotlin("test"))
}

tasks.test {
    useJUnitPlatform()
}

kotlin {
    jvmToolchain(25)
}

application {
    mainClass.set("MainKt")
}
