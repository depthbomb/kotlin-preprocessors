package io.github.depthbomb.kotlin.preprocessors.gradle

import org.gradle.testkit.runner.GradleRunner
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class GenerateDefinitionsFailureTest {
    @Test
    fun `preserves the last generated source when definitions are invalid`() {
        val projectDir = Files.createTempDirectory("kotlin-preprocessors-failure-test").toFile()
        try {
            projectDir.resolve("settings.gradle.kts").writeText("rootProject.name = \"test-project\"\n")
            val buildFile = projectDir.resolve("build.gradle.kts")
            buildFile.writeText(buildScript("define(\"VALUE\", 1)"))

            GradleRunner.create()
                .withProjectDir(projectDir)
                .withPluginClasspath()
                .withArguments("generateKotlinDefinitions")
                .build()

            val generatedFile = projectDir.resolve(
                "build/generated/sources/kotlinDefinitions/main/kotlin/BuildConfig.kt",
            )
            val originalOutput = generatedFile.readText()
            buildFile.writeText(buildScript("define(\"INVALID-NAME\", 2)"))

            val result = GradleRunner.create()
                .withProjectDir(projectDir)
                .withPluginClasspath()
                .withArguments("generateKotlinDefinitions")
                .buildAndFail()

            assertTrue(result.output.contains("Definition name must be a valid Kotlin identifier"))
            assertTrue(generatedFile.exists(), "The previous generated source should remain after a failed run")
            assertEquals(originalOutput, generatedFile.readText())
        } finally {
            projectDir.deleteRecursively()
        }
    }

    private fun buildScript(definition: String): String =
        """
        plugins {
            id("io.github.depthbomb.kotlin-preprocessors")
        }

        kotlinDefinitions {
            $definition
        }
        """.trimIndent() + "\n"
}