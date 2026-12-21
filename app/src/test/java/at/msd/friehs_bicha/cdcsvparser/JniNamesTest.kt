package at.msd.friehs_bicha.cdcsvparser

import at.msd.friehs_bicha.cdcsvparser.core.CoreService
import at.msd.friehs_bicha.cdcsvparser.core.JniCoreNative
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
    fun theTwoNativesKeepTheirPlainJvmNames() {
        val natives = natives(JniCoreNative::class.java).map { it.name }.sorted()
        assertEquals(listOf("nativeCall", "nativeStaticPrice"), natives)
        val cpp = File("src/main/cpp/JniBridge.cpp").readText()
        for (name in natives) {
            assertTrue("$name has its JNI entry", "core_JniCoreNative_$name(" in cpp)
        }
        assertEquals(2, Regex("""JNICALL\s+Java_""").findAll(cpp).count())
    }

    @Test
    fun coreServiceDeclaresNoNative() {
        val all = natives(CoreService::class.java) + natives(CoreService.Companion::class.java)
        assertTrue("natives belong to JniCoreNative: ${all.map { it.name }}", all.isEmpty())
    }

    /**
     * The static price is the one native called off the cpp-core thread
     * (stateless C++ table read). Pinned at the source level: the Kotlin
     * helper must call it directly, and the C++ entry must not log (the
     * log file is not synchronized).
     */
    @Test
    fun staticPriceIsTheOnlyNativeOffTheCoreThread() {
        val kotlin = File("../shared/src/commonMain/kotlin/at/msd/friehs_bicha/cdcsvparser/core/CoreService.kt").readText()
        val helper = kotlin.substringAfter("fun staticBaselinePrice(").substringBefore("/**")
        assertTrue("staticBaselinePrice must call the codec directly", "codec.staticPrice(symbol)" in helper)
        assertTrue("staticBaselinePrice must not hop the core thread", "onCoreThread" !in helper)

        val cpp = File("src/main/cpp/JniBridge.cpp").readText()
        val entry = cpp.substringAfter("JniCoreNative_nativeStaticPrice(")
        assertTrue("the static price JNI entry must not use FileLog", "FileLog" !in entry)
        assertTrue("the static price JNI entry reads the plain-C table", "nfc_static_price(" in entry)

        val nfcore = File("src/main/cpp/nfcore.cpp").readText()
        val price = nfcore.substringAfter("double nfc_static_price(")
        assertTrue("nfc_static_price must not log", "FileLog" !in price)
    }
}
