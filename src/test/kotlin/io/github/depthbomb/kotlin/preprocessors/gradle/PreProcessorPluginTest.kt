package io.github.depthbomb.kotlin.preprocessors.gradle

import org.gradle.testkit.runner.GradleRunner
import org.gradle.testkit.runner.TaskOutcome
import java.nio.file.Files
import kotlin.test.*

class PreProcessorPluginTest {
    @Test
    fun `generates definitions with configuration cache and without Kotlin plugin`() {
        withTempProject { projectDir ->
            projectDir.resolve("settings.gradle.kts").writeText("rootProject.name = \"test-project\"\n")
            projectDir.resolve("build.gradle.kts").writeText(
                """
                plugins {
                    id("io.github.depthbomb.kotlin-preprocessors")
                }

                kotlinDefinitions {
                    definitionsObjectName.set("CustomConfig")
                    definitionsPackage.set("com.example.generated")
                    define("DEBUG")
                    define("VERSION", "1.0")
                    define("CALCULATED_NUMBER") { 40 + 2 }
                    defineAll(mapOf("ANSWER" to 42))
                }
                """.trimIndent() + "\n",
            )

            val result = GradleRunner.create()
                .withProjectDir(projectDir)
                .withPluginClasspath()
                .withArguments("generateKotlinDefinitions", "--configuration-cache", "--stacktrace")
                .build()

            assertEquals(TaskOutcome.SUCCESS, result.task(":generateKotlinDefinitions")?.outcome)
            val generated = projectDir.resolve(
                "build/generated/sources/kotlinDefinitions/main/kotlin/CustomConfig.kt",
            ).readText()
            assertTrue(generated.contains("package com.example.generated"))
            assertTrue(generated.contains("public object CustomConfig {"))
            assertTrue(generated.contains("public const val ANSWER: Int = 42"))
            assertTrue(generated.contains("public const val CALCULATED_NUMBER: Int = 42"))
            assertTrue(generated.contains("public const val DEBUG: Boolean = true"))
            assertTrue(generated.contains("public const val VERSION: String = \"1.0\""))

            val upToDate = GradleRunner.create()
                .withProjectDir(projectDir)
                .withPluginClasspath()
                .withArguments("generateKotlinDefinitions", "--configuration-cache", "--stacktrace")
                .build()
            assertEquals(TaskOutcome.UP_TO_DATE, upToDate.task(":generateKotlinDefinitions")?.outcome)
        }
    }

    @Test
    fun `resolves definitions that use providers exec and Java time`() {
        withTempProject { projectDir ->
            projectDir.resolve("settings.gradle.kts").writeText("rootProject.name = \"test-project\"\n")
            projectDir.resolve("build.gradle.kts").writeText(
                """
                import java.time.Instant

                plugins {
                    id("io.github.depthbomb.kotlin-preprocessors")
                }

                kotlinDefinitions {
                    define("APP_JAVA_VERSION") {
                        providers.exec {
                            commandLine("java", "-version")
                        }.standardError.asText.get().lineSequence().first().trim()
                    }
                    define("APP_BUILD_DATE") {
                        Instant.now().toString()
                    }
                }
                """.trimIndent() + "\n",
            )

            val result = GradleRunner.create()
                .withProjectDir(projectDir)
                .withPluginClasspath()
                .withArguments(
                    "generateKotlinDefinitions",
                    "--configuration-cache",
                    "--configuration-cache-problems=fail",
                    "--stacktrace",
                )
                .build()

            assertEquals(TaskOutcome.SUCCESS, result.task(":generateKotlinDefinitions")?.outcome)
            val generatedFile = projectDir.resolve(
                "build/generated/sources/kotlinDefinitions/main/kotlin/BuildConfig.kt",
            )
            val generated = generatedFile.readText()
            assertTrue(generated.contains("public const val APP_JAVA_VERSION: String = \""))
            assertTrue(generated.contains("public const val APP_BUILD_DATE: String = \""))

            val secondResult = GradleRunner.create()
                .withProjectDir(projectDir)
                .withPluginClasspath()
                .withArguments(
                    "generateKotlinDefinitions",
                    "--configuration-cache",
                    "--configuration-cache-problems=fail",
                    "--stacktrace",
                )
                .build()

            assertEquals(
                TaskOutcome.SUCCESS,
                secondResult.task(":generateKotlinDefinitions")?.outcome,
                secondResult.output
            )
            assertNotEquals(generated, generatedFile.readText(), secondResult.output)
        }
    }

    @Test
    fun `rejects unsupported values returned by definition lambdas`() {
        withTempProject { projectDir ->
            projectDir.resolve("settings.gradle.kts").writeText("rootProject.name = \"test-project\"\n")
            projectDir.resolve("build.gradle.kts").writeText(
                """
                plugins {
                    id("io.github.depthbomb.kotlin-preprocessors")
                }

                kotlinDefinitions {
                    define("UNSUPPORTED") { listOf(1, 2) }
                }
                """.trimIndent() + "\n",
            )

            val result = GradleRunner.create()
                .withProjectDir(projectDir)
                .withPluginClasspath()
                .withArguments("generateKotlinDefinitions")
                .buildAndFail()

            assertTrue(result.output.contains("Cannot create definition 'UNSUPPORTED'"))
            assertTrue(
                result.output.contains(
                    "Supported types are: Boolean, Byte, Short, Int, Long, Char, Float, Double, String.",
                ),
            )
        }
    }

    @Test
    fun `clears stale generated files when object name changes`() {
        withTempProject { projectDir ->
            projectDir.resolve("settings.gradle.kts").writeText("rootProject.name = \"test-project\"\n")
            val buildFile = projectDir.resolve("build.gradle.kts")
            buildFile.writeText(
                """
                plugins {
                    id("io.github.depthbomb.kotlin-preprocessors")
                }

                kotlinDefinitions {
                    definitionsObjectName.set("FirstConfig")
                    define("VALUE", 1)
                }
                """.trimIndent() + "\n",
            )

            GradleRunner.create()
                .withProjectDir(projectDir)
                .withPluginClasspath()
                .withArguments("generateKotlinDefinitions", "--stacktrace")
                .build()

            val generatedDir = projectDir.resolve("build/generated/sources/kotlinDefinitions/main/kotlin")
            assertTrue(generatedDir.resolve("FirstConfig.kt").isFile)

            buildFile.writeText(
                """
                plugins {
                    id("io.github.depthbomb.kotlin-preprocessors")
                }

                kotlinDefinitions {
                    definitionsObjectName.set("SecondConfig")
                    define("VALUE", 2)
                }
                """.trimIndent() + "\n",
            )

            GradleRunner.create()
                .withProjectDir(projectDir)
                .withPluginClasspath()
                .withArguments("generateKotlinDefinitions", "--stacktrace")
                .build()

            assertFalse(generatedDir.resolve("FirstConfig.kt").exists())
            val generated = generatedDir.resolve("SecondConfig.kt").readText()
            assertTrue(generated.contains("public const val VALUE: Int = 2"))
        }
    }

    @Test
    fun `uses provider values profiles and source set overrides as task inputs`() {
        withTempProject { projectDir ->
            projectDir.resolve("settings.gradle.kts").writeText("rootProject.name = \"test-project\"\n")
            projectDir.resolve("build.gradle.kts").writeText(
                """
                plugins {
                    id("io.github.depthbomb.kotlin-preprocessors")
                }

                kotlinDefinitions {
                    definitionsObjectName.set("MainConfig")
                    define("APP_VERSION", providers.gradleProperty("appVersion").orElse("dev"))
                    defineAll(mapOf("FROM_MAP" to providers.gradleProperty("mappedValue").orElse("map-default")))
                    define("ENDPOINT", "https://shared.example.com")
                    activeProfile.set(providers.gradleProperty("appEnv").orElse("dev"))

                    profile("dev") {
                        define("ENDPOINT", "https://dev.example.com")
                        define("PROFILE_ONLY", true)
                    }
                    profile("prod") {
                        define("ENDPOINT", "https://example.com")
                        define("PROFILE_ONLY", false)
                    }

                    sourceSet("test") {
                        definitionsObjectName.set("TestConfig")
                        definitionsPackage.set("sample.generated.test")
                        define("ENDPOINT", "https://test.example.com")
                        define("TEST_ONLY", true)
                    }
                }
                """.trimIndent() + "\n",
            )

            val arguments = listOf(
                "generateKotlinDefinitions",
                "generateKotlinDefinitionsForTest",
                "-PappVersion=2.4.1",
                "-PmappedValue=from-provider-map",
                "-PappEnv=prod",
                "--configuration-cache",
                "--warning-mode=all",
            )
            val result = GradleRunner.create()
                .withProjectDir(projectDir)
                .withPluginClasspath()
                .withArguments(arguments)
                .build()

            assertEquals(TaskOutcome.SUCCESS, result.task(":generateKotlinDefinitions")?.outcome)
            assertEquals(TaskOutcome.SUCCESS, result.task(":generateKotlinDefinitionsForTest")?.outcome)
            val main = projectDir.resolve(
                "build/generated/sources/kotlinDefinitions/main/kotlin/MainConfig.kt",
            ).readText()
            assertTrue(main.contains("public const val APP_VERSION: String = \"2.4.1\""))
            assertTrue(main.contains("public const val FROM_MAP: String = \"from-provider-map\""))
            assertTrue(main.contains("public const val ENDPOINT: String = \"https://example.com\""))
            assertTrue(main.contains("public const val PROFILE_ONLY: Boolean = false"))

            val test = projectDir.resolve(
                "build/generated/sources/kotlinDefinitions/test/kotlin/TestConfig.kt",
            ).readText()
            assertTrue(test.contains("package sample.generated.test"))
            assertTrue(test.contains("public const val ENDPOINT: String = \"https://test.example.com\""))
            assertTrue(test.contains("public const val PROFILE_ONLY: Boolean = false"))
            assertTrue(test.contains("public const val TEST_ONLY: Boolean = true"))

            val upToDate = GradleRunner.create()
                .withProjectDir(projectDir)
                .withPluginClasspath()
                .withArguments(arguments)
                .build()
            assertEquals(TaskOutcome.UP_TO_DATE, upToDate.task(":generateKotlinDefinitions")?.outcome)
            assertEquals(TaskOutcome.UP_TO_DATE, upToDate.task(":generateKotlinDefinitionsForTest")?.outcome)

            val changedArguments = arguments.map { argument ->
                when (argument) {
                    "-PappVersion=2.4.1" -> "-PappVersion=2.4.2"
                    "-PappEnv=prod" -> "-PappEnv=dev"
                    else -> argument
                }
            }
            val changedInputs = GradleRunner.create()
                .withProjectDir(projectDir)
                .withPluginClasspath()
                .withArguments(changedArguments)
                .build()
            assertEquals(TaskOutcome.SUCCESS, changedInputs.task(":generateKotlinDefinitions")?.outcome)
            assertEquals(TaskOutcome.SUCCESS, changedInputs.task(":generateKotlinDefinitionsForTest")?.outcome)
            val changedMain = projectDir.resolve(
                "build/generated/sources/kotlinDefinitions/main/kotlin/MainConfig.kt",
            ).readText()
            assertTrue(changedMain.contains("public const val APP_VERSION: String = \"2.4.2\""))
            assertTrue(changedMain.contains("public const val ENDPOINT: String = \"https://dev.example.com\""))
        }
    }

    @Test
    fun `does not resolve providers in inactive profiles`() {
        withTempProject { projectDir ->
            projectDir.resolve("settings.gradle.kts").writeText("rootProject.name = \"test-project\"\n")
            projectDir.resolve("build.gradle.kts").writeText(
                """
                plugins {
                    id("io.github.depthbomb.kotlin-preprocessors")
                }

                kotlinDefinitions {
                    activeProfile.set("dev")
                    profile("dev") {
                        define("VALUE", "dev")
                    }
                    profile("prod") {
                        define("UNUSED") {
                            println("INACTIVE_PROFILE_PROVIDER_EVALUATED")
                            "prod"
                        }
                    }
                }
                """.trimIndent() + "\n",
            )

            val result = GradleRunner.create()
                .withProjectDir(projectDir)
                .withPluginClasspath()
                .withArguments("generateKotlinDefinitions")
                .build()

            assertFalse(result.output.contains("INACTIVE_PROFILE_PROVIDER_EVALUATED"), result.output)
            val generated = projectDir.resolve(
                "build/generated/sources/kotlinDefinitions/main/kotlin/BuildConfig.kt",
            ).readText()
            assertTrue(generated.contains("public const val VALUE: String = \"dev\""))
        }
    }

    @Test
    fun `does not resolve shared providers replaced by source set definitions`() {
        withTempProject { projectDir ->
            projectDir.resolve("settings.gradle.kts").writeText("rootProject.name = \"test-project\"\n")
            projectDir.resolve("build.gradle.kts").writeText(
                """
                plugins {
                    id("io.github.depthbomb.kotlin-preprocessors")
                }

                kotlinDefinitions {
                    define("VALUE") {
                        println("OVERRIDDEN_SHARED_PROVIDER_EVALUATED")
                        "shared"
                    }
                    sourceSet("test") {
                        define("VALUE", "test")
                    }
                }
                """.trimIndent() + "\n",
            )

            val result = GradleRunner.create()
                .withProjectDir(projectDir)
                .withPluginClasspath()
                .withArguments("generateKotlinDefinitionsForTest")
                .build()

            assertFalse(result.output.contains("OVERRIDDEN_SHARED_PROVIDER_EVALUATED"), result.output)
            val generated = projectDir.resolve(
                "build/generated/sources/kotlinDefinitions/test/kotlin/BuildConfig.kt",
            ).readText()
            assertTrue(generated.contains("public const val VALUE: String = \"test\""))
        }
    }

    @Test
    fun `fails with a useful message when the selected profile is unknown`() {
        withTempProject { projectDir ->
            projectDir.resolve("settings.gradle.kts").writeText("rootProject.name = \"test-project\"\n")
            val buildFile = projectDir.resolve("build.gradle.kts")
            val buildScript = """
                plugins {
                    id("io.github.depthbomb.kotlin-preprocessors")
                }

                kotlinDefinitions {
                    activeProfile.set("dev")
                    profile("dev") {
                        define("DEBUG")
                    }
                }
                """.trimIndent() + "\n"
            buildFile.writeText(buildScript)

            GradleRunner.create()
                .withProjectDir(projectDir)
                .withPluginClasspath()
                .withArguments("generateKotlinDefinitions")
                .build()
            val generatedFile = projectDir.resolve(
                "build/generated/sources/kotlinDefinitions/main/kotlin/BuildConfig.kt",
            )
            val originalOutput = generatedFile.readText()

            buildFile.writeText(buildScript.replace("activeProfile.set(\"dev\")", "activeProfile.set(\"staging\")"))

            val result = GradleRunner.create()
                .withProjectDir(projectDir)
                .withPluginClasspath()
                .withArguments("generateKotlinDefinitions", "--stacktrace")
                .buildAndFail()

            assertTrue(result.output.contains("No Kotlin definitions profile named 'staging' is registered"))
            assertTrue(
                result.output.contains("Registered profiles: dev"),
                result.output,
            )
            assertEquals(originalOutput, generatedFile.readText())
        }
    }

    @Test
    fun `generated definitions are compiled in their Kotlin JVM source sets`() {
        withTempProject { projectDir ->
            projectDir.resolve("settings.gradle.kts").writeText("rootProject.name = \"jvm-source-sets\"\n")
            projectDir.resolve("build.gradle.kts").writeText(
                """
                plugins {
                    kotlin("jvm") version "2.5.0"
                    id("io.github.depthbomb.kotlin-preprocessors")
                }

                repositories {
                    mavenCentral()
                }

                kotlinDefinitions {
                    definitionsObjectName.set("MainDefinitions")
                    define("MAIN_VALUE", 1)
                    sourceSet("test") {
                        definitionsObjectName.set("TestDefinitions")
                        definitionsPackage.set("kotlincompile.tests")
                        define("TEST_VALUE", 2)
                    }
                }
                """.trimIndent() + "\n",
            )
            projectDir.resolve("src/main/kotlin/MainUse.kt").apply {
                parentFile.mkdirs()
                writeText(
                    "import kotlincompile.definitions.MainDefinitions\n" +
                            "fun mainValue(): Int = MainDefinitions.MAIN_VALUE\n",
                )
            }
            projectDir.resolve("src/test/kotlin/TestUse.kt").apply {
                parentFile.mkdirs()
                writeText(
                    "import kotlincompile.tests.TestDefinitions\n" +
                            "fun testValue(): Int = TestDefinitions.TEST_VALUE\n",
                )
            }

            val mainResult = GradleRunner.create()
                .withProjectDir(projectDir)
                .withPluginClasspath()
                .withArguments("compileKotlin", "--configuration-cache", "--warning-mode=all", "--stacktrace")
                .build()

            assertEquals(TaskOutcome.SUCCESS, mainResult.task(":generateKotlinDefinitions")?.outcome)
            assertNull(mainResult.task(":generateKotlinDefinitionsForTest"))
            assertEquals(TaskOutcome.SUCCESS, mainResult.task(":compileKotlin")?.outcome)

            val testResult = GradleRunner.create()
                .withProjectDir(projectDir)
                .withPluginClasspath()
                .withArguments("compileTestKotlin", "--configuration-cache", "--warning-mode=all", "--stacktrace")
                .build()

            assertEquals(TaskOutcome.UP_TO_DATE, testResult.task(":generateKotlinDefinitions")?.outcome)
            assertEquals(TaskOutcome.SUCCESS, testResult.task(":generateKotlinDefinitionsForTest")?.outcome)
            assertEquals(TaskOutcome.SUCCESS, testResult.task(":compileTestKotlin")?.outcome)
        }
    }

    @Test
    fun `generated definitions are compiled from Kotlin Multiplatform source sets`() {
        withTempProject { projectDir ->
            projectDir.resolve("settings.gradle.kts").writeText(
                """
                pluginManagement {
                    repositories {
                        gradlePluginPortal()
                        mavenCentral()
                    }
                }

                rootProject.name = "multiplatform-source-sets"
                """.trimIndent() + "\n",
            )
            projectDir.resolve("build.gradle.kts").writeText(
                """
                plugins {
                    kotlin("multiplatform") version "2.5.0"
                    id("io.github.depthbomb.kotlin-preprocessors")
                }

                repositories {
                    mavenCentral()
                }

                kotlin {
                    jvm()
                }

                kotlinDefinitions {
                    definitionsObjectName.set("SharedDefinitions")
                    define("SHARED_VALUE", 1)
                    sourceSet("jvmMain") {
                        definitionsObjectName.set("JvmDefinitions")
                        define("JVM_VALUE", 2)
                    }
                }
                """.trimIndent() + "\n",
            )
            projectDir.resolve("src/commonMain/kotlin/CommonUse.kt").apply {
                parentFile.mkdirs()
                writeText(
                    "import kotlincompile.definitions.SharedDefinitions\n" +
                            "fun commonValue(): Int = SharedDefinitions.SHARED_VALUE\n",
                )
            }
            projectDir.resolve("src/jvmMain/kotlin/JvmUse.kt").apply {
                parentFile.mkdirs()
                writeText(
                    "import kotlincompile.definitions.JvmDefinitions\n" +
                            "import kotlincompile.definitions.SharedDefinitions\n" +
                            "fun jvmValue(): Int = JvmDefinitions.JVM_VALUE + SharedDefinitions.SHARED_VALUE\n",
                )
            }

            val result = GradleRunner.create()
                .withProjectDir(projectDir)
                .withPluginClasspath()
                .withArguments("compileKotlinJvm", "--configuration-cache", "--warning-mode=all", "--stacktrace")
                .build()

            assertEquals(TaskOutcome.SUCCESS, result.task(":generateKotlinDefinitions")?.outcome)
            assertEquals(TaskOutcome.SUCCESS, result.task(":generateKotlinDefinitionsForJvmMain")?.outcome)
            assertEquals(TaskOutcome.SUCCESS, result.task(":compileKotlinJvm")?.outcome)
            assertTrue(
                projectDir.resolve(
                    "build/generated/sources/kotlinDefinitions/commonMain/kotlin/SharedDefinitions.kt",
                ).isFile,
            )
            assertTrue(
                projectDir.resolve(
                    "build/generated/sources/kotlinDefinitions/jvmMain/kotlin/JvmDefinitions.kt",
                ).isFile,
            )
        }
    }

    private fun withTempProject(block: (java.io.File) -> Unit) {
        val dir = Files.createTempDirectory("kotlin-preprocessors-plugin-test").toFile()
        try {
            block(dir)
        } finally {
            dir.deleteRecursively()
        }
    }
}
