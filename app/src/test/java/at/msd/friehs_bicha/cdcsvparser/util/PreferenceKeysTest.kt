package at.msd.friehs_bicha.cdcsvparser.util

import android.content.ContextWrapper
import android.util.Log
import at.msd.friehs_bicha.cdcsvparser.app.AppType
import at.msd.friehs_bicha.cdcsvparser.app.LlmSummary
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * The stored settings by their literal key names: an install keeps its
 * values only while every getter reads the same key with the same default
 * and every setter writes it.
 */
class PreferenceKeysTest {
    private val context = ContextWrapper(null)

    @Before
    fun setUp() = PreferenceStore.resetForTest()

    @After
    fun tearDown() = PreferenceStore.resetForTest()

    @Test
    fun defaultsOfAnEmptyStore() {
        PreferenceStore.applyLoaded(emptyMap())
        assertEquals(AppType.CdCsvParser, PreferenceHelper.getSelectedType(context))
        assertFalse(PreferenceHelper.getUseStrictType(context))
        assertFalse(PreferenceHelper.getIsAppModelSavedLocal(context))
        assertTrue(PreferenceHelper.getFastStartEnabled(context))
        assertTrue(PreferenceHelper.getIsDataLocal(context))
        assertFalse(PreferenceHelper.getDeltaBasis30d(context))
        assertFalse(PreferenceHelper.getAllocationExpanded(context))
        assertEquals("", PreferenceHelper.getChartBenchmark(context))
        assertNull(PreferenceHelper.getChartInterval(context))
        assertEquals("", PreferenceHelper.getChartPart(context))
        assertNull(PreferenceHelper.getAssistantConsentHost(context))
        assertFalse(PreferenceHelper.getPrivacyMode(context))
        assertTrue(PreferenceHelper.getSecureScreens(context))
        assertTrue(PreferenceHelper.getWrapUpHideSmall(context))
        assertEquals("1", PreferenceHelper.getWrapUpMinPercent(context))
        assertEquals("EUR", PreferenceHelper.getDisplayCurrency(context))
        assertEquals("log/CDCsvParser.log", PreferenceHelper.getLogFilename(context))
        assertEquals(Log.DEBUG, PreferenceHelper.getMaxLogLevel(context))
        assertTrue(PreferenceHelper.getIsFirstStart(context))
        assertNull(PreferenceHelper.getLlmProvider(context))
        assertEquals("", PreferenceHelper.getLlmBaseUrl(context))
        assertEquals("", PreferenceHelper.getLlmModel(context))
        assertEquals(CoreCipher.KEY_MODEL_KEYSTORE, PreferenceHelper.getCloudKeyModel(context))
        assertFalse(PreferenceHelper.getCloudMigrationCompleted(context))
        assertEquals(emptyList<String>(), PreferenceHelper.getModelFiles(context))
        assertFalse(PreferenceHelper.hasModelFilesRecord(context))
        assertNull(PreferenceHelper.getFileType(context, "a.csv"))
        assertEquals(emptyList<String>(), PreferenceHelper.getCombinedSelection(context))
        assertEquals(emptySet<String>(), PreferenceHelper.getPartialImportedFiles(context))
    }

    @Test
    fun gettersReadTheStoredKeys() {
        PreferenceStore.applyLoaded(
            mapOf(
                "app_type" to AppType.values().last().name,
                "use_strict_app_type" to true,
                "is_appmodel_saved_local" to true,
                "fast_start_enabled" to false,
                "is_data_local" to true,
                "delta_basis_30d" to true,
                "allocation_expanded" to true,
                "chart_benchmark" to "BTC",
                "chart_interval" to "YEAR",
                "chart_part" to "CRYPTO",
                "assistant_consent_host" to "example.org",
                "privacy_mode" to true,
                "secure_screens" to false,
                "wrapup_hide_small" to false,
                "wrapup_min_percent" to "2.5",
                "display_currency" to "USD",
                "LOG_FILENAME" to "log/x.log",
                "MAX_LOG_LEVEL" to Log.ERROR,
                "IS_FIRST_START" to false,
                "llm_provider" to LlmSummary.Provider.entries.first().name,
                "llm_base_url" to "http://host:8080",
                "llm_model" to "qwen",
                "cloud_key_model" to CoreCipher.KEY_MODEL_PASSWORD,
                "cloud_migration_completed" to true,
                "model_files" to "a.csv, b.csv",
                "file_types" to "a.csv=${AppType.values().last().name}",
            )
        )
        assertEquals(AppType.values().last(), PreferenceHelper.getSelectedType(context))
        assertTrue(PreferenceHelper.getUseStrictType(context))
        assertTrue(PreferenceHelper.getIsAppModelSavedLocal(context))
        assertFalse(PreferenceHelper.getFastStartEnabled(context))
        assertTrue(PreferenceHelper.getIsDataLocal(context))
        assertTrue(PreferenceHelper.getDeltaBasis30d(context))
        assertTrue(PreferenceHelper.getAllocationExpanded(context))
        assertEquals("BTC", PreferenceHelper.getChartBenchmark(context))
        assertEquals("YEAR", PreferenceHelper.getChartInterval(context))
        assertEquals("CRYPTO", PreferenceHelper.getChartPart(context))
        assertEquals("example.org", PreferenceHelper.getAssistantConsentHost(context))
        assertTrue(PreferenceHelper.getPrivacyMode(context))
        assertFalse(PreferenceHelper.getSecureScreens(context))
        assertFalse(PreferenceHelper.getWrapUpHideSmall(context))
        assertEquals("2.5", PreferenceHelper.getWrapUpMinPercent(context))
        assertEquals("USD", PreferenceHelper.getDisplayCurrency(context))
        assertEquals("log/x.log", PreferenceHelper.getLogFilename(context))
        assertEquals(Log.ERROR, PreferenceHelper.getMaxLogLevel(context))
        assertFalse(PreferenceHelper.getIsFirstStart(context))
        assertEquals(LlmSummary.Provider.entries.first(), PreferenceHelper.getLlmProvider(context))
        assertEquals("http://host:8080", PreferenceHelper.getLlmBaseUrl(context))
        assertEquals("qwen", PreferenceHelper.getLlmModel(context))
        assertEquals(CoreCipher.KEY_MODEL_PASSWORD, PreferenceHelper.getCloudKeyModel(context))
        assertTrue(PreferenceHelper.getCloudMigrationCompleted(context))
        assertEquals(listOf("a.csv", "b.csv"), PreferenceHelper.getModelFiles(context))
        assertTrue(PreferenceHelper.hasModelFilesRecord(context))
        assertEquals(AppType.values().last(), PreferenceHelper.getFileType(context, "a.csv"))
    }

    @Test
    fun aLegacyOrdinalTypeStillReads() {
        PreferenceStore.applyLoaded(mapOf("app_type" to 1))
        assertEquals(AppType.values()[1], PreferenceHelper.getSelectedType(context))
    }

    @Test
    fun settersWriteTheSameKeys() {
        PreferenceStore.applyLoaded(emptyMap())
        PreferenceHelper.setSelectedType(context, AppType.values().last())
        PreferenceHelper.setUseStrictType(context, true)
        PreferenceHelper.setIsAppModelSavedLocal(context, true)
        PreferenceHelper.setIsDataLocal(context, false)
        PreferenceHelper.setFastStartEnabled(context, false)
        PreferenceHelper.setDeltaBasis30d(context, true)
        PreferenceHelper.setAllocationExpanded(context, true)
        PreferenceHelper.setChartBenchmark(context, "ETH")
        PreferenceHelper.setChartInterval(context, "MONTH")
        PreferenceHelper.setChartPart(context, "STOCK")
        PreferenceHelper.setAssistantConsentHost(context, "h")
        PreferenceHelper.setPrivacyMode(context, true)
        PreferenceHelper.setSecureScreens(context, false)
        PreferenceHelper.setWrapUpHideSmall(context, false)
        PreferenceHelper.setWrapUpMinPercent(context, "3")
        PreferenceHelper.setDisplayCurrency(context, "CHF")
        PreferenceHelper.setLogFilename(context, "l")
        PreferenceHelper.setMaxLogLevel(context, Log.WARN)
        PreferenceHelper.setIsFirstStart(context, false)
        PreferenceHelper.setLlmProvider(context, null)
        PreferenceHelper.setLlmBaseUrl(context, "u")
        PreferenceHelper.setLlmModel(context, "m")
        PreferenceHelper.setCloudKeyModel(context, "password")
        PreferenceHelper.setCloudMigrationCompleted(context)
        PreferenceHelper.setModelFiles(context, listOf("x", "x", "y"))
        PreferenceHelper.setFileType(context, "f", AppType.values().last())

        assertEquals(AppType.values().last().name, PreferenceStore.cachedString("app_type"))
        assertEquals(true, PreferenceStore.cachedBoolean("use_strict_app_type"))
        assertEquals(true, PreferenceStore.cachedBoolean("is_appmodel_saved_local"))
        assertEquals(false, PreferenceStore.cachedBoolean("is_data_local"))
        assertEquals(false, PreferenceStore.cachedBoolean("fast_start_enabled"))
        assertEquals(true, PreferenceStore.cachedBoolean("delta_basis_30d"))
        assertEquals(true, PreferenceStore.cachedBoolean("allocation_expanded"))
        assertEquals("ETH", PreferenceStore.cachedString("chart_benchmark"))
        assertEquals("MONTH", PreferenceStore.cachedString("chart_interval"))
        assertEquals("STOCK", PreferenceStore.cachedString("chart_part"))
        assertEquals("h", PreferenceStore.cachedString("assistant_consent_host"))
        assertEquals(true, PreferenceStore.cachedBoolean("privacy_mode"))
        assertEquals(false, PreferenceStore.cachedBoolean("secure_screens"))
        assertEquals(false, PreferenceStore.cachedBoolean("wrapup_hide_small"))
        assertEquals("3", PreferenceStore.cachedString("wrapup_min_percent"))
        assertEquals("CHF", PreferenceStore.cachedString("display_currency"))
        assertEquals("l", PreferenceStore.cachedString("LOG_FILENAME"))
        assertEquals(Log.WARN, PreferenceStore.cachedInt("MAX_LOG_LEVEL"))
        assertEquals(false, PreferenceStore.cachedBoolean("IS_FIRST_START"))
        assertEquals("", PreferenceStore.cachedString("llm_provider"))
        assertEquals("u", PreferenceStore.cachedString("llm_base_url"))
        assertEquals("m", PreferenceStore.cachedString("llm_model"))
        assertEquals("password", PreferenceStore.cachedString("cloud_key_model"))
        assertEquals(true, PreferenceStore.cachedBoolean("cloud_migration_completed"))
        assertEquals("x,y", PreferenceStore.cachedString("model_files"))
        assertEquals("f=${AppType.values().last().name}", PreferenceStore.cachedString("file_types"))
    }
}
