package at.msd.friehs_bicha.cdcsvparser

import at.msd.friehs_bicha.cdcsvparser.core.CoreService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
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
        assertEquals(42, all.size)
    }
}
