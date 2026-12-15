package at.msd.friehs_bicha.cdcsvparser

import at.msd.friehs_bicha.cdcsvparser.core.CoreService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.lang.reflect.Modifier

/**
 * The JNI symbols are mangled from the JVM method names: an `internal`
 * native gets a `$module` suffix and no longer links (the C side is fixed).
 */
class JniNamesTest {

    private fun natives(cls: Class<*>) = cls.declaredMethods.filter { Modifier.isNative(it.modifiers) }

    @Test
    fun everyNativeKeepsItsPlainJvmName() {
        val all = natives(CoreService::class.java) + natives(CoreService.Companion::class.java)
        val mangled = all.filter { '$' in it.name }.map { it.name }
        assertTrue("mangled native names (make them private or public): $mangled", mangled.isEmpty())
        assertEquals(47, all.size)
    }

    /**
     * `getStaticPrice` is the one native called off the cpp-core thread
     * (stateless C++ table read). Pinned at the source level: the Kotlin
     * helper must call it directly, and the C++ entry must not log (the
     * log file is not synchronized).
     */
    @Test
    fun staticPriceIsTheOnlyNativeOffTheCoreThread() {
        val kotlin = File("src/main/java/at/msd/friehs_bicha/cdcsvparser/core/CoreService.kt").readText()
        val helper = kotlin.substringAfter("fun staticBaselinePrice(").substringBefore("private external fun")
        assertTrue("staticBaselinePrice must call the native directly", "getStaticPrice(symbol)" in helper)
        assertTrue("staticBaselinePrice must not hop the core thread", "onCoreThread" !in helper)

        val cpp = File("src/main/cpp/JniBridge.cpp").readText()
        val marker = "CoreService_00024Companion_getStaticPrice("
        assertTrue("the getStaticPrice JNI entry is in JniBridge.cpp", marker in cpp)
        val entry = cpp.substringAfter(marker).substringBefore("extern \"C\"")
        assertTrue("the getStaticPrice JNI entry must not use FileLog", "FileLog" !in entry)
    }
}
