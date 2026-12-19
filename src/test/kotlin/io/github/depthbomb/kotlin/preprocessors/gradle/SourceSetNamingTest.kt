package io.github.depthbomb.kotlin.preprocessors.gradle

import org.gradle.testkit.runner.GradleRunner
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertTrue

class SourceSetNamingTest {
    @Test
    fun `reports case insensitive source set name conflicts clearly`() {
        val projectDir = Files.createTempDirectory("kotlin-preprocessors-source-set-test").toFile()
        try {
            projectDir.resolve("settings.gradle.kts").writeText("rootProject.name = \"source-set-test\"\n")
            projectDir.resolve("build.gradle.kts").writeText(
                """
                plugins {
                    id("io.github.depthbomb.kotlin-preprocessors")
                }

                kotlinDefinitions {
                    sourceSet("foo") {}
                    sourceSet("Foo") {}
                }
                """.trimIndent() + "\n",
            )

            val result = GradleRunner.create()
                .withProjectDir(projectDir)
                .withPluginClasspath()
                .withArguments("tasks")
                .buildAndFail()

            assertTrue(
                result.output.contains("Source-set names must be unique ignoring case: 'Foo' conflicts with 'foo'"),
                result.output,
            )
        } finally {
            projectDir.deleteRecursively()
        }
    }
}