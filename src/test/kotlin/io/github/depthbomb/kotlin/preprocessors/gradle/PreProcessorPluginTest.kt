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

    private fun withTempProject(block: (java.io.File) -> Unit) {
        val dir = Files.createTempDirectory("kotlin-preprocessors-plugin-test").toFile()
        try {
            block(dir)
        } finally {
            dir.deleteRecursively()
        }
    }
}
