package io.github.depthbomb.kotlin.preprocessors.codegen

import java.nio.file.Files
import kotlin.test.*

class GeneratePreProcessorsTest {
    @Test
    fun `generates all supported constant types`() {
        val generated = generate(
            mapOf(
                "BOOL" to true,
                "BYTE" to (-128).toByte(),
                "SHORT" to (-32768).toShort(),
                "INT_MIN" to Int.MIN_VALUE,
                "INT_MAX" to Int.MAX_VALUE,
                "LONG_MIN" to Long.MIN_VALUE,
                "LONG_MAX" to Long.MAX_VALUE,
                "CHAR" to 'A',
                "FLOAT" to 1.5f,
                "DOUBLE" to 1.5,
                "STRING" to "value",
            ),
            "TestConfig",
        )

        assertTrue(generated.contains("package kotlincompile.definitions"))
        assertTrue(generated.contains("public object TestConfig {"))
        assertProperty(generated, "BOOL", "Boolean", "true")
        assertProperty(generated, "BYTE", "Byte", "-128")
        assertProperty(generated, "SHORT", "Short", "-32768")
        assertProperty(generated, "INT_MIN", "Int", "-2147483648")
        assertProperty(generated, "INT_MAX", "Int", "2147483647")
        assertProperty(generated, "LONG_MIN", "Long", "Long.MIN_VALUE")
        assertProperty(generated, "LONG_MAX", "Long", "9223372036854775807L")
        assertProperty(generated, "CHAR", "Char", "'A'")
        assertProperty(generated, "FLOAT", "Float", "1.5f")
        assertProperty(generated, "DOUBLE", "Double", "1.5")
        assertProperty(generated, "STRING", "String", "\"value\"")
    }

    @Test
    fun `emits special floating point values as constants`() {
        val generated = generate(
            mapOf(
                "FLOAT_NAN" to Float.NaN,
                "FLOAT_INF" to Float.POSITIVE_INFINITY,
                "FLOAT_NINF" to Float.NEGATIVE_INFINITY,
                "FLOAT_MIN" to Float.MIN_VALUE,
                "FLOAT_MAX" to Float.MAX_VALUE,
                "DOUBLE_NAN" to Double.NaN,
                "DOUBLE_INF" to Double.POSITIVE_INFINITY,
                "DOUBLE_NINF" to Double.NEGATIVE_INFINITY,
                "DOUBLE_MIN" to Double.MIN_VALUE,
                "DOUBLE_MAX" to Double.MAX_VALUE,
            ),
        )

        assertProperty(generated, "FLOAT_NAN", "Float", "Float.NaN")
        assertProperty(generated, "FLOAT_INF", "Float", "Float.POSITIVE_INFINITY")
        assertProperty(generated, "FLOAT_NINF", "Float", "Float.NEGATIVE_INFINITY")
        assertProperty(generated, "FLOAT_MIN", "Float", "1.4E-45f")
        assertProperty(generated, "FLOAT_MAX", "Float", "3.4028235E38f")
        assertProperty(generated, "DOUBLE_NAN", "Double", "Double.NaN")
        assertProperty(generated, "DOUBLE_INF", "Double", "Double.POSITIVE_INFINITY")
        assertProperty(generated, "DOUBLE_NINF", "Double", "Double.NEGATIVE_INFINITY")
        assertProperty(generated, "DOUBLE_MIN", "Double", "4.9E-324")
        assertProperty(generated, "DOUBLE_MAX", "Double", "1.7976931348623157E308")
    }

    @Test
    fun `generates definitions in the configured package`() {
        val generated = generate(mapOf("VALUE" to 1), definitionsPackage = "com.example.build")

        assertTrue(generated.contains("package com.example.build"))
    }

    @Test
    fun `escapes char literals`() {
        val cases = mapOf(
            "QUOTE" to '\'',
            "BACKSLASH" to '\\',
            "NEWLINE" to '\n',
            "CARRIAGE_RETURN" to '\r',
            "TAB" to '\t',
            "BACKSPACE" to '\b',
            "NUL" to '\u0000',
            "DEL" to '\u007f',
            "LINE_SEPARATOR" to '\u2028',
            "SURROGATE" to '\ud800',
        )
        val generated = generate(cases.mapKeys { "CHAR_${it.key}" }.mapValues { it.value })

        assertProperty(generated, "CHAR_QUOTE", "Char", "'\\''")
        assertProperty(generated, "CHAR_BACKSLASH", "Char", "'\\\\'")
        assertProperty(generated, "CHAR_NEWLINE", "Char", "'\\n'")
        assertProperty(generated, "CHAR_CARRIAGE_RETURN", "Char", "'\\r'")
        assertProperty(generated, "CHAR_TAB", "Char", "'\\t'")
        assertProperty(generated, "CHAR_BACKSPACE", "Char", "'\\b'")
        assertProperty(generated, "CHAR_NUL", "Char", "'\\u0000'")
        assertProperty(generated, "CHAR_DEL", "Char", "'\\u007f'")
        assertProperty(generated, "CHAR_LINE_SEPARATOR", "Char", "'\\u2028'")
        assertProperty(generated, "CHAR_SURROGATE", "Char", "'\\ud800'")
    }

    @Test
    fun `escapes string literals`() {
        val generated = generate(mapOf("TEXT" to "\$foo\"\\\n\r\t\b\u0000\u2028"))

        assertProperty(
            generated,
            "TEXT",
            "String",
            "\"\\\$foo\\\"\\\\\\n\\r\\t\\b\\u0000\\u2028\"",
        )
    }

    @Test
    fun `emits definitions in key order`() {
        val generated = generate(mapOf("ZED" to 1, "ALPHA" to 2, "MIDDLE" to 3))

        val alphaIndex = generated.indexOf("const val ALPHA")
        val middleIndex = generated.indexOf("const val MIDDLE")
        val zedIndex = generated.indexOf("const val ZED")
        assertTrue(alphaIndex in 0 until middleIndex)
        assertTrue(middleIndex < zedIndex)
    }

    @Test
    fun `writes large definition sets across output buffer boundaries`() {
        val definitions = (0 until 500).associate { index -> "VALUE_${index.toString().padStart(3, '0')}" to index }
        val generated = generate(definitions)
        val propertyLines = generated.lineSequence().filter { it.startsWith("  public const val ") }.toList()
        val expectedLines = (0 until 500).map { index ->
            "  public const val VALUE_${index.toString().padStart(3, '0')}: Int = $index"
        }

        assertEquals(expectedLines, propertyLines)
        assertEquals(definitions.size - 1, generated.split("\n\n  public const val ").size - 1)
    }

    @Test
    fun `backticks keyword identifiers`() {
        val generated = generate(mapOf("class" to 1), "object")

        assertTrue(generated.contains("public object `object` {"))
        assertProperty(generated, "class", "Int", "1", escapedName = "`class`")
    }

    @Test
    fun `generates unicode identifiers`() {
        val generated = generate(mapOf("ÅVALUE" to 1), "ÅConfig", "com.exämple")

        assertTrue(generated.contains("package com.exämple"))
        assertTrue(generated.contains("public object ÅConfig {"))
        assertProperty(generated, "ÅVALUE", "Int", "1")
    }

    @Test
    fun `leaves existing files untouched`() {
        withTempDir { dir ->
            val existing = dir.resolve("Existing.kt")
            existing.writeText("keep me")

            generateDefinitionsFile(dir, mapOf("VALUE" to 1), "TestConfig")

            assertEquals("keep me", existing.readText())
            assertTrue(dir.resolve("TestConfig.kt").isFile)
        }
    }

    @Test
    fun `rejects invalid identifiers`() {
        withTempDir { dir ->
            for (invalid in listOf("", "_", "___", "1BAD", "BAD-NAME", "BAD NAME", "BAD.NAME")) {
                assertFailsWith<IllegalArgumentException> {
                    generateDefinitionsFile(dir, mapOf("VALUE" to 1), invalid)
                }
                assertFailsWith<IllegalArgumentException> {
                    generateDefinitionsFile(dir, mapOf(invalid to 1), "TestConfig")
                }
            }
        }
    }

    @Test
    fun `rejects invalid package names`() {
        withTempDir { dir ->
            val invalidPackageNames = listOf(
                "",
                ".example",
                "example.",
                "com..example",
                "com._",
                "com.__",
                "com.example-name",
                "com.1example",
            )
            for (invalid in invalidPackageNames) {
                assertFailsWith<IllegalArgumentException> {
                    generateDefinitionsFile(dir, mapOf("VALUE" to 1), "TestConfig", invalid)
                }
            }
        }
    }

    @Test
    fun `rejects unsupported value types`() {
        withTempDir { dir ->
            val error = assertFailsWith<IllegalArgumentException> {
                generateDefinitionsFile(dir, mapOf("LIST" to listOf(1, 2)), "TestConfig")
            }
            assertTrue(error.message!!.contains("Cannot create definition 'LIST'"))
        }
    }

    private fun generate(
        definitions: Map<String, Any>,
        objectName: String = "TestConfig",
        definitionsPackage: String = "kotlincompile.definitions",
    ): String = withTempDir { dir ->
        val file = generateDefinitionsFile(dir, definitions, objectName, definitionsPackage)
        assertEquals("$objectName.kt", file.name)
        file.readText()
    }

    private fun assertProperty(
        generated: String,
        name: String,
        type: String,
        literal: String,
        escapedName: String = name,
    ) {
        val line = generated.lineSequence().firstOrNull { it.contains("const val $escapedName:") }
        assertEquals("  public const val $escapedName: $type = $literal", line)
    }

    private fun <T> withTempDir(block: (java.io.File) -> T): T {
        val dir = Files.createTempDirectory("kotlin-preprocessors-test").toFile()
        return try {
            block(dir)
        } finally {
            dir.deleteRecursively()
        }
    }
}
