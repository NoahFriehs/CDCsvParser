package at.msd.friehs_bicha.cdcsvparser.ui.platform

import java.io.File
import java.lang.reflect.Modifier
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertNull

class WindowsFileDialogTest {

    /** The library's entry is found by this name, and only Windows ever looks for it. */
    @Test
    fun theNativeKeepsTheNameItsLibraryHas() {
        val native = WindowsFileDialog::class.java.declaredMethods.single { Modifier.isNative(it.modifiers) }
        assertEquals("nativeShow", native.name)
        val symbol = "Java_" + WindowsFileDialog::class.java.name.replace("_", "_1").replace('.', '_') + "_" + native.name
        assertContains(File("../desktopApp/windows/FileDialogs.cpp").readText(), "$symbol(")
    }

    @Test
    fun elsewhereAwtsDialogIsAsked() {
        if (!System.getProperty("os.name").startsWith("Windows")) assertNull(WindowsFileDialog.show(null, null))
    }
}
