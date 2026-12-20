# kotlin-preprocessors

Gradle plugin that generates Kotlin `const val` definitions from build script values, such as feature flags, versions,
and build numbers.

## Requirements

- Gradle 9.x
- Kotlin Gradle plugin 2.x
- JDK 25+

## Apply the plugin

```kotlin
plugins {
    kotlin("jvm") version "2.5.0"
    id("io.github.depthbomb.kotlin-preprocessors") version "0.3.0"
}
```

## Define constants

```kotlin
kotlinDefinitions {
    definitionsObjectName.set("BuildConfig") // Optional; defaults to "BuildConfig"
    definitionsPackage.set("com.example.generated") // Optional; defaults to "kotlincompile.definitions"

    define("DEBUG") // Boolean shorthand -> true
    define("APP_VERSION", providers.gradleProperty("appVersion").orElse("dev"))
    define("BUILD_NUMBER") { 40 + 2 }
    activeProfile.set(providers.gradleProperty("appEnv").orElse("dev"))

    profile("dev") {
        define("API_BASE_URL", "https://dev-api.example.com")
    }
    profile("prod") {
        define("API_BASE_URL", "https://api.example.com")
    }

    sourceSet("test") {
        definitionsObjectName.set("TestBuildConfig")
        define("API_BASE_URL", "https://fake-api.example.test")
        define("USE_FAKE_SERVER", true)
    }
}
```

Provider-backed values remain connected to Gradle task inputs. Select a profile with `-PappEnv=prod`; it defaults to
`dev`. Values are applied in this order: shared definitions, active profile, then source-set-specific definitions.
Unknown profiles fail generation.

Use a lambda for values computed from build logic. It is evaluated lazily when task inputs are resolved and must return
a supported constant type. Tasks using lambdas skip configuration-cache reuse because their results may change between
builds. Prefer Gradle providers when possible to keep configuration-cache compatibility. Generated values are Kotlin
`const val`s, so the compiler can inline them.

The plugin generates `<Name>.kt` under `build/generated/sources/kotlinDefinitions/<sourceSet>/kotlin/` and adds it to
that source set. In the example, `test` gets a separate `TestBuildConfig` with shared values and its own API URL.

```kotlin
import com.example.generated.BuildConfig

if (BuildConfig.DEBUG) {
    println("Debug mode")
}
```

Supported types are `Boolean`, `Byte`, `Short`, `Int`, `Long`, `Char`, `Float`, `Double`, and `String`. Gradle provider
values and `defineAll` are supported too. Do not put secrets in generated definitions.

## Kotlin Multiplatform

For Kotlin Multiplatform, the default definitions object is generated in `commonMain`. Configure a source set when a
target needs its own object:

```kotlin
plugins {
    kotlin("multiplatform") version "2.5.0"
    id("io.github.depthbomb.kotlin-preprocessors") version "0.3.0"
}

kotlin {
    jvm()
}

kotlinDefinitions {
    definitionsObjectName.set("SharedBuildConfig")
    define("APP_VERSION", providers.gradleProperty("appVersion").orElse("dev"))

    sourceSet("jvmMain") {
        definitionsObjectName.set("JvmBuildConfig")
        define("JVM_ONLY", true)
    }
}
```

`SharedBuildConfig` is available in `commonMain`, and `JvmBuildConfig` in `jvmMain`. Each configured source set gets its
own task and output directory.

## Limitations

- Supports Kotlin/JVM and Kotlin Multiplatform Gradle plugins.
- Configured non-default source sets must exist in the applied Kotlin plugin.

## Samples

Run the samples from [`samples/`](samples/):

```bash
./gradlew -p samples test
./gradlew -p samples run
./gradlew -p samples run -PappEnv=prod -PappVersion=1.2.3
./gradlew -p samples/multiplatform compileKotlinJvm
```

## Development

Run `./gradlew build` to build and test the plugin. The JVM sample computes `BUILD_NUMBER` with a lambda;
unsupported lambda return types fail generation.

