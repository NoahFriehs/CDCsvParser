package at.msd.friehs_bicha.cdcsvparser

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test

/** The mapping editor shows a file's rows and opens over any page, also over one that is not protected itself. */
class MappingEditorSecureTest {

    @Test
    fun `the editor protects the screen itself`() {
        val source = listOf(File(HOST), File("..", HOST)).first { it.isFile }.readText()
        val body = source.substringAfter("fun MappingHost(")
        val guard = body.indexOf("SecureWhileShown()")
        assertEquals("SecureWhileShown() before the dialog", true, guard in 0 until body.indexOf("MappingDialog("))
    }

    private companion object {
        const val HOST = "shared/src/commonMain/kotlin/at/msd/friehs_bicha/cdcsvparser/ui/nav/MappingHost.kt"
    }
}
