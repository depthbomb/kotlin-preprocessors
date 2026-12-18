import kotlincompile.definitions.SamplesBuildConfig
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class GeneratedDefinitionsTest {
    @Test
    fun `generated definitions are available`() {
        assertTrue(SamplesBuildConfig.DEBUG)
        assertEquals("0.1.0", SamplesBuildConfig.APP_VERSION)
        assertEquals(42, SamplesBuildConfig.BUILD_NUMBER)
    }
}
