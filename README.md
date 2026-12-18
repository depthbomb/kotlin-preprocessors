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
    id("io.github.depthbomb.kotlin-preprocessors") version "0.2.0"
}
```

## Define constants

```kotlin
kotlinDefinitions {
    definitionsObjectName.set("BuildConfig") // Optional; defaults to "BuildConfig"
    definitionsPackage.set("com.example.generated") // Optional; defaults to "kotlincompile.definitions"

    define("DEBUG") // Boolean shorthand -> true
    define("APP_VERSION", "1.2.3")
    define("BUILD_NUMBER", 42)
    define("ENABLE_EXPERIMENTAL", false)

    defineAll(
        mapOf(
            "API_TIMEOUT_MS" to 30_000L,
            "DEFAULT_ENV" to "prod",
        )
    )
}
```

This generates `<Name>.kt` in the configured package under
`build/generated/sources/kotlinDefinitions/main/kotlin/` and adds it to the `main` Kotlin source set:

```kotlin
import com.example.generated.BuildConfig

if (BuildConfig.DEBUG) {
    println("Debug mode")
}
```

Supported types: `Boolean`, `Byte`, `Short`, `Int`, `Long`, `Char`, `Float`, `Double`, and `String`. Because the
generated values are `const val`s, expressions such as `if (BuildConfig.DEBUG)` are folded by the compiler.

## Limitations

- Targets the Kotlin/JVM Gradle plugin (`org.jetbrains.kotlin.jvm`).

## Samples

See [`samples/`](samples/):

```bash
./gradlew -p samples test
./gradlew -p samples run
```

## Development

```bash
./gradlew build
```

## License

MIT (see [LICENSE](LICENSE)).
