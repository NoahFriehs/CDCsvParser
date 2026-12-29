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
        assertEquals(AppType.CdCsvParser, AppTypePrefs.selectedType)
        assertFalse(AppTypePrefs.useStrictType)
        assertFalse(StartupPrefs.isAppModelSavedLocal)
        assertTrue(StartupPrefs.fastStartEnabled)
        assertTrue(StartupPrefs.isDataLocal)
        assertFalse(UiPrefs.deltaBasis30d)
        assertFalse(UiPrefs.allocationExpanded)
        assertEquals("", UiPrefs.chartBenchmark)
        assertNull(UiPrefs.chartInterval)
        assertEquals("", UiPrefs.chartPart)
        assertNull(UiPrefs.assistantConsentHost)
        assertFalse(UiPrefs.privacyMode)
        assertTrue(UiPrefs.secureScreens)
        assertTrue(UiPrefs.wrapUpHideSmall)
        assertEquals("1", UiPrefs.wrapUpMinPercent)
        assertEquals("EUR", UiPrefs.displayCurrency)
        assertEquals("log/CDCsvParser.log", LogPrefs.logFilename)
        assertEquals(Log.DEBUG, LogPrefs.maxLogLevel)
        assertTrue(StartupPrefs.isFirstStart)
        assertNull(ServicePrefs.llmProvider)
        assertEquals("", ServicePrefs.llmBaseUrl)
        assertEquals("", ServicePrefs.llmModel)
        assertNull(ServicePrefs.llmContextTokens)
        assertEquals(ServicePrefs.KEY_MODEL_KEYSTORE, ServicePrefs.cloudKeyModel)
        assertFalse(StartupPrefs.cloudMigrationDoneFor("a"))
        assertEquals(emptyList<String>(), ImportPrefs.modelFiles)
        assertFalse(ImportPrefs.hasModelFilesRecord)
        assertNull(ImportPrefs.fileType("a.csv"))
        assertEquals(emptyList<String>(), ImportPrefs.combinedSelection)
        assertEquals(emptySet<String>(), ImportPrefs.partialImportedFiles)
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
                "cloud_key_model" to ServicePrefs.KEY_MODEL_PASSWORD,
                "cloud_migrated_accounts" to "a",
                "model_files" to "a.csv, b.csv",
                "file_types" to "a.csv=${AppType.values().last().name}",
            )
        )
        assertEquals(AppType.values().last(), AppTypePrefs.selectedType)
        assertTrue(AppTypePrefs.useStrictType)
        assertTrue(StartupPrefs.isAppModelSavedLocal)
        assertFalse(StartupPrefs.fastStartEnabled)
        assertTrue(StartupPrefs.isDataLocal)
        assertTrue(UiPrefs.deltaBasis30d)
        assertTrue(UiPrefs.allocationExpanded)
        assertEquals("BTC", UiPrefs.chartBenchmark)
        assertEquals("YEAR", UiPrefs.chartInterval)
        assertEquals("CRYPTO", UiPrefs.chartPart)
        assertEquals("example.org", UiPrefs.assistantConsentHost)
        assertTrue(UiPrefs.privacyMode)
        assertFalse(UiPrefs.secureScreens)
        assertFalse(UiPrefs.wrapUpHideSmall)
        assertEquals("2.5", UiPrefs.wrapUpMinPercent)
        assertEquals("USD", UiPrefs.displayCurrency)
        assertEquals("log/x.log", LogPrefs.logFilename)
        assertEquals(Log.ERROR, LogPrefs.maxLogLevel)
        assertFalse(StartupPrefs.isFirstStart)
        assertEquals(LlmSummary.Provider.entries.first(), ServicePrefs.llmProvider)
        assertEquals("http://host:8080", ServicePrefs.llmBaseUrl)
        assertEquals("qwen", ServicePrefs.llmModel)
        assertEquals(ServicePrefs.KEY_MODEL_PASSWORD, ServicePrefs.cloudKeyModel)
        assertTrue(StartupPrefs.cloudMigrationDoneFor("a"))
        assertFalse(StartupPrefs.cloudMigrationDoneFor("b"))
        assertEquals(listOf("a.csv", "b.csv"), ImportPrefs.modelFiles)
        assertTrue(ImportPrefs.hasModelFilesRecord)
        assertEquals(AppType.values().last(), ImportPrefs.fileType("a.csv"))
    }

    @Test
    fun aLegacyOrdinalTypeStillReads() {
        PreferenceStore.applyLoaded(mapOf("app_type" to 1))
        assertEquals(AppType.values()[1], AppTypePrefs.selectedType)
    }

    @Test
    fun settersWriteTheSameKeys() {
        PreferenceStore.applyLoaded(emptyMap())
        AppTypePrefs.selectedType = AppType.values().last()
        AppTypePrefs.useStrictType = true
        StartupPrefs.isAppModelSavedLocal = true
        StartupPrefs.isDataLocal = false
        StartupPrefs.fastStartEnabled = false
        UiPrefs.deltaBasis30d = true
        UiPrefs.allocationExpanded = true
        UiPrefs.chartBenchmark = "ETH"
        UiPrefs.setChartInterval("MONTH")
        UiPrefs.chartPart = "STOCK"
        UiPrefs.setAssistantConsentHost("h")
        UiPrefs.privacyMode = true
        UiPrefs.secureScreens = false
        UiPrefs.wrapUpHideSmall = false
        UiPrefs.wrapUpMinPercent = "3"
        UiPrefs.displayCurrency = "CHF"
        LogPrefs.logFilename = "l"
        LogPrefs.maxLogLevel = Log.WARN
        StartupPrefs.isFirstStart = false
        ServicePrefs.llmProvider = null
        ServicePrefs.llmBaseUrl = "u"
        ServicePrefs.llmModel = "m"
        ServicePrefs.llmContext = "8192"
        ServicePrefs.cloudKeyModel = "password"
        StartupPrefs.markCloudMigrationDone("a")
        StartupPrefs.markCloudMigrationDone("b")
        ImportPrefs.modelFiles = listOf("x", "x", "y")
        ImportPrefs.setFileType("f", AppType.values().last())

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
        assertEquals("8192", PreferenceStore.cachedString("llm_context"))
        assertEquals(8192, ServicePrefs.llmContextTokens)
        ServicePrefs.llmContext = "100"
        assertNull(ServicePrefs.llmContextTokens)
        assertEquals("password", PreferenceStore.cachedString("cloud_key_model"))
        assertEquals("a,b", PreferenceStore.cachedString("cloud_migrated_accounts"))
        assertEquals("x,y", PreferenceStore.cachedString("model_files"))
        assertEquals("f=${AppType.values().last().name}", PreferenceStore.cachedString("file_types"))
    }

    @Test
    fun aFileKeepsItsProfileUntilItIsDeleted() {
        PreferenceStore.applyLoaded(emptyMap())
        val line = "MP;u1;My bank;d=%3B|c.date=Datum|c.amount=Betrag"
        ImportPrefs.setFileProfile("a.csv", line)
        ImportPrefs.setFileProfile("b.csv", line)
        assertEquals(line, ImportPrefs.fileProfile("a.csv"))
        ImportPrefs.forgetFileProfiles(listOf("a.csv", "never.csv"))
        assertNull(ImportPrefs.fileProfile("a.csv"))
        assertEquals(line, ImportPrefs.fileProfile("b.csv"))
    }

    @Test
    fun manyTriesWithoutAConnectionKeepTheRevisionTheCloudHolds() {
        PreferenceStore.applyLoaded(emptyMap())
        ServicePrefs.setCloudRevision("u1", "R0")
        repeat(15) { ServicePrefs.addCloudRevision("u1", "try$it") }
        val known = ServicePrefs.cloudRevisions("u1")
        assertEquals("R0", known.first())
        assertEquals("try14", known.last())
        assertEquals(10, known.size)
    }

    @Test
    fun theKnownCloudRevisionsBelongToOneAccount() {
        PreferenceStore.applyLoaded(emptyMap())
        assertEquals(emptyList<String>(), ServicePrefs.cloudRevisions("u1"))
        ServicePrefs.setCloudRevision("u1", "")
        assertEquals(listOf(""), ServicePrefs.cloudRevisions("u1"))
        ServicePrefs.addCloudRevision("u1", "r1")
        assertEquals(listOf("", "r1"), ServicePrefs.cloudRevisions("u1"))
        assertEquals(emptyList<String>(), ServicePrefs.cloudRevisions("u2"))
        ServicePrefs.addCloudRevision("u2", "r2")
        assertEquals(listOf("r2"), ServicePrefs.cloudRevisions("u2"))
        assertEquals(emptyList<String>(), ServicePrefs.cloudRevisions("u1"))
    }

    /** The Anthropic key must never go to the server on the LAN, nor the LAN address to Anthropic. */
    @Test
    fun eachModelProviderHasItsOwnAddressModelAndKey() {
        val sealed = java.util.concurrent.atomic.AtomicReference<ByteArray>()
        val dir = kotlin.io.path.createTempDirectory("llm").toString()
        SecretStore.fileProvider = { kotlinx.io.files.Path(dir, SecretStore.FILE) }
        SecretStore.cipherProvider = {
            object : SecretCipher {
                override fun seal(plain: ByteArray) = plain.also(sealed::set)
                override fun open(sealed: ByteArray) = sealed
            }
        }
        SecretStore.dropCache()
        // An install from before the split: one set of values, Anthropic selected.
        PreferenceStore.applyLoaded(mapOf("llm_provider" to "ANTHROPIC", "llm_model" to "claude-x"))
        SecretStore.set("llm_api_key", "sk-ant-1")
        assertEquals("sk-ant-1", ServicePrefs.llmApiKey)
        ServicePrefs.llmProvider = LlmSummary.Provider.LOCAL
        assertEquals("", ServicePrefs.llmApiKey)
        assertEquals("", ServicePrefs.llmModel)
        ServicePrefs.llmBaseUrl = "http://192.168.1.20:8080/v1"
        ServicePrefs.llmProvider = LlmSummary.Provider.ANTHROPIC
        assertEquals("", ServicePrefs.llmBaseUrl)
        assertEquals("claude-x", ServicePrefs.llmModel)
        assertEquals("sk-ant-1", ServicePrefs.llmApiKey)
        ServicePrefs.llmProvider = LlmSummary.Provider.LOCAL
        assertEquals("http://192.168.1.20:8080/v1", ServicePrefs.llmBaseUrl)
        SecretStore.dropCache()
    }

    /** The key could not be moved to its own provider: it must not go to the other one. */
    @Test
    fun aKeyThatCannotBeMovedKeepsItsProvider() {
        val dir = kotlin.io.path.createTempDirectory("llm2").toString()
        var full = false
        SecretStore.fileProvider = { kotlinx.io.files.Path(dir, SecretStore.FILE) }
        SecretStore.cipherProvider = {
            object : SecretCipher {
                override fun seal(plain: ByteArray) = if (full) error("no space") else plain
                override fun open(sealed: ByteArray) = sealed
            }
        }
        SecretStore.dropCache()
        PreferenceStore.applyLoaded(mapOf("llm_provider" to "ANTHROPIC"))
        SecretStore.set("llm_api_key", "sk-ant-1")
        full = true
        ServicePrefs.llmProvider = LlmSummary.Provider.LOCAL
        assertEquals(LlmSummary.Provider.ANTHROPIC, ServicePrefs.llmProvider)
        assertEquals("sk-ant-1", ServicePrefs.llmApiKey)
        // Switching the feature off sends nothing anywhere: always possible.
        ServicePrefs.llmProvider = null
        assertEquals(null, ServicePrefs.llmProvider)
        SecretStore.dropCache()
    }
}
