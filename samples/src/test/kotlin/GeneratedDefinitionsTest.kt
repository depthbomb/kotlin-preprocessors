import kotlincompile.definitions.SamplesBuildConfig
import kotlincompile.definitions.SamplesTestConfig
import kotlin.test.*

class GeneratedDefinitionsTest {
    @Test
    fun `generated definitions are available`() {
        assertTrue(SamplesBuildConfig.DEBUG)
        assertTrue(SamplesBuildConfig.APP_VERSION.isNotBlank())
        assertEquals(42, SamplesBuildConfig.BUILD_NUMBER)
        assertTrue(
            SamplesBuildConfig.API_BASE_URL in setOf(
                "https://dev-api.example.com",
                "https://api.example.com",
            ),
        )
        assertEquals("https://fake-api.example.test", SamplesTestConfig.API_BASE_URL)
        assertTrue(SamplesTestConfig.USE_FAKE_SERVER)
    }
}
