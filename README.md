# kotlin-preprocessors

Gradle plugin that generates Kotlin `const val` definitions from Gradle build script values, enabling compiler-inlined
build-time constants such as feature flags, version strings, and build numbers.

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

The provider-backed version stays connected to Gradle task inputs. Select a profile with `-PappEnv=prod`; if no
property is supplied, the example uses the `dev` profile. Shared values are overlaid by the active profile, then by
source-set-specific values. Unknown profile names fail the generation task.

Use a lambda when a definition needs to be computed from build logic. Gradle evaluates it lazily when resolving the
generation task's inputs, and its result must be one of the supported constant types. The generated value is still a
Kotlin `const val`, so the Kotlin compiler can inline it just like a literal or provider-backed value.

The plugin generates `<Name>.kt` under
`build/generated/sources/kotlinDefinitions/<sourceSet>/kotlin/` and adds it to that Kotlin source set. The test source
set above gets a separate `TestBuildConfig`, including shared values, with its API URL replaced by the test value.

```kotlin
import com.example.generated.BuildConfig

if (BuildConfig.DEBUG) {
    println("Debug mode")
}
```

Supported resolved types are `Boolean`, `Byte`, `Short`, `Int`, `Long`, `Char`, `Float`, `Double`, and `String`. Values
from Gradle providers and values in `defineAll` are supported too. Because generated values are `const val`s,
expressions such as `if (BuildConfig.DEBUG)` are folded by the compiler. Do not put secrets in generated definitions.

## Kotlin Multiplatform

For Kotlin Multiplatform, the default definitions object is generated into `commonMain`, so shared code can use it. Add
source-set-specific definitions when a target needs its own object:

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

`SharedBuildConfig` is available in `commonMain`; `JvmBuildConfig` is available in `jvmMain`. Each configured source
set gets a distinct task and output directory.

## Limitations

- Supports Kotlin/JVM and Kotlin Multiplatform Gradle plugins.
- Configured non-default source sets must exist in the applied Kotlin plugin.

## Samples

See [`samples/`](samples/):

```bash
./gradlew -p samples test
./gradlew -p samples run
./gradlew -p samples run -PappEnv=prod -PappVersion=1.2.3
./gradlew -p samples/multiplatform compileKotlinJvm
```

## Development

Run `./gradlew build` to build and test the plugin.

The JVM sample computes `BUILD_NUMBER` with a lambda in `samples/build.gradle.kts`.
Unsupported lambda return types fail the generation task.

