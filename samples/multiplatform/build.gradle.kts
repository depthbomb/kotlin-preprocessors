plugins {
    kotlin("multiplatform") version "2.5.0"
    id("io.github.depthbomb.kotlin-preprocessors")
}

kotlin {
    jvm()
}

kotlinDefinitions {
    definitionsPackage.set("samples.multiplatform.generated")
    definitionsObjectName.set("SharedBuildConfig")
    define("APP_VERSION", providers.gradleProperty("appVersion").orElse("dev"))
    activeProfile.set(providers.gradleProperty("appEnv").orElse("dev"))

    profile("dev") {
        define("API_BASE_URL", "https://dev-api.example.com")
    }
    profile("prod") {
        define("API_BASE_URL", "https://api.example.com")
    }

    sourceSet("jvmMain") {
        definitionsObjectName.set("JvmBuildConfig")
        define("JVM_ONLY", true)
    }
}