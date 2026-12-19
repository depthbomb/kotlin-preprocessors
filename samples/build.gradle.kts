plugins {
    kotlin("jvm") version "2.5.0"
    id("io.github.depthbomb.kotlin-preprocessors")
    application
}

kotlinDefinitions {
    definitionsObjectName.set("SamplesBuildConfig")
    define("APP_VERSION", providers.gradleProperty("appVersion").orElse("0.1.0"))
    define("DEBUG")
    define("BUILD_NUMBER") { 40 + 2 }
    activeProfile.set(providers.gradleProperty("appEnv").orElse("dev"))

    profile("dev") {
        define("API_BASE_URL", "https://dev-api.example.com")
    }
    profile("prod") {
        define("API_BASE_URL", "https://api.example.com")
    }

    sourceSet("test") {
        definitionsObjectName.set("SamplesTestConfig")
        define("API_BASE_URL", "https://fake-api.example.test")
        define("USE_FAKE_SERVER", true)
    }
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
