package at.msd.friehs_bicha.cdcsvparser.util

import at.msd.friehs_bicha.cdcsvparser.app.LlmContext
import at.msd.friehs_bicha.cdcsvparser.app.LlmSummary
import at.msd.friehs_bicha.cdcsvparser.core.CloudKey
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceHelper.CC_API_KEY
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceHelper.CG_API_KEY
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceHelper.CLOUD_BACKUP_AT
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceHelper.CLOUD_BACKUP_STATE
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceHelper.CLOUD_KEY_MODEL
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceHelper.CLOUD_PASSWORD
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceHelper.CLOUD_REVISIONS
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceHelper.LLM_API_KEY
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceHelper.LLM_BASE_URL
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceHelper.LLM_CONTEXT
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceHelper.LLM_MODEL
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceHelper.LLM_PROVIDER
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.SupervisorJob

/**
 * The outside services: the price API keys, the summary model's endpoint
 * and the cloud document key. Every key and the cloud password live in
 * [SecretStore] (outside the backed-up settings), never in the DataStore.
 */
object ServicePrefs {

    /** The cloud document's key models: the device key, or one derived from the cloud password. */
    const val KEY_MODEL_KEYSTORE = "keystore"
    const val KEY_MODEL_PASSWORD = "password"
    /** The user-supplied CoinGecko API key ("" = unset: the build-time key or keyless). */
    val coinGeckoApiKey: String get() = secret(CG_API_KEY)

    /** false = not stored: the old key is still the one in force (the same for every key below). */
    fun storeCoinGeckoApiKey(value: String): Boolean = setSecret(CG_API_KEY, value)

    /** The user-supplied CryptoCompare API key ("" = unset: the deep source is then disabled). */
    val cryptoCompareApiKey: String get() = secret(CC_API_KEY)

    fun storeCryptoCompareApiKey(value: String): Boolean = setSecret(CC_API_KEY, value)

    /**
     * The wrap-up summary's model provider; null = the summary is off. Each
     * provider has its own address, model and key: one shared set sent the
     * Anthropic key to whatever server was typed next.
     */
    var llmProvider: LlmSummary.Provider?
        get() = PreferenceStore.str(LLM_PROVIDER)?.let { name -> LlmSummary.Provider.entries.firstOrNull { it.name == name } }
        set(value) {
            // The old shared key could not be moved: the new provider would be sent the other one's.
            if (!splitSharedLlmValues() && value != null) return
            PreferenceStore.write(LLM_PROVIDER, value?.name.orEmpty())
        }

    var llmBaseUrl: String
        get() = llmText(LLM_BASE_URL)
        set(value) = setLlmText(LLM_BASE_URL, value)

    var llmModel: String
        get() = llmText(LLM_MODEL)
        set(value) = setLlmText(LLM_MODEL, value)

    /** The context size as typed, in tokens; "" = automatic. */
    var llmContext: String
        get() = llmText(LLM_CONTEXT)
        set(value) = setLlmText(LLM_CONTEXT, value)

    /** The context size the user set; null = none, or one too small to work with. */
    val llmContextTokens: Int? get() = llmContext.toIntOrNull()?.takeIf { it >= LlmContext.SMALLEST }

    /** Every provider's own address, model and context size, by their stored keys (never an API key). */
    val llmTextKeys: Set<String> = LlmSummary.Provider.entries
        .flatMap { provider -> listOf(LLM_BASE_URL, LLM_MODEL, LLM_CONTEXT).map { ofProvider(it, provider) } }.toSet()

    /** The key for the summary endpoint ("" = none; a local server may need none). */
    val llmApiKey: String
        get() = SecretStore.get(ofProvider(LLM_API_KEY)).ifEmpty { secret(LLM_API_KEY) }

    /** The key as it is typed in Settings: one write per key, off the main thread, also when the page is left. */
    val llmKeyTyping = StoreAfterPause(CoroutineScope(SupervisorJob() + Dispatchers.IO))

    /** The same for the two price sources. */
    val coinGeckoKeyTyping = StoreAfterPause(CoroutineScope(SupervisorJob() + Dispatchers.IO))
    val cryptoCompareKeyTyping = StoreAfterPause(CoroutineScope(SupervisorJob() + Dispatchers.IO))

    private val keyTypings = listOf(llmKeyTyping, coinGeckoKeyTyping, cryptoCompareKeyTyping)

    /** Stores a key typed just now: the process ends. */
    fun storeTypedKeys() = keyTypings.forEach { it.flush() }

    /** Drops what is still waiting: the keys were wiped. */
    fun dropTypedKeys() = keyTypings.forEach { it.drop() }

    fun storeLlmApiKey(value: String): Boolean {
        if (llmProvider != null) splitSharedLlmValues()
        return setSecret(ofProvider(LLM_API_KEY), value)
    }

    // The shared value of an older install is still the selected provider's: every change below splits it first.
    private fun llmText(key: String): String = (PreferenceStore.str(ofProvider(key)) ?: PreferenceStore.str(key)).orEmpty()

    private fun setLlmText(key: String, value: String) {
        if (llmProvider != null) splitSharedLlmValues()
        PreferenceStore.write(ofProvider(key), value)
    }

    private fun ofProvider(key: String, provider: LlmSummary.Provider? = llmProvider): String =
        if (provider == null) key else "${key}_${provider.name.lowercase()}"

    /** An older install kept one set of values: it moves to the provider it was entered for; false = the key could not be moved. */
    private fun splitSharedLlmValues(): Boolean {
        val key = secret(LLM_API_KEY)
        val url = PreferenceStore.str(LLM_BASE_URL)
        val model = PreferenceStore.str(LLM_MODEL)
        if (key.isEmpty() && url == null && model == null) return true
        val owner = llmProvider
            // Switched off: only Anthropic works without an address.
            ?: if (url.isNullOrBlank() || key.startsWith("sk-ant-")) LlmSummary.Provider.ANTHROPIC else LlmSummary.Provider.LOCAL
        if (key.isNotEmpty()) {
            if (!SecretStore.set(ofProvider(LLM_API_KEY, owner), key)) return false
            SecretStore.set(LLM_API_KEY, "")
        }
        url?.let { PreferenceStore.write(ofProvider(LLM_BASE_URL, owner), it) }
        model?.let { PreferenceStore.write(ofProvider(LLM_MODEL, owner), it) }
        PreferenceStore.remove(LLM_BASE_URL)
        PreferenceStore.remove(LLM_MODEL)
        return true
    }

    /**
     * The key model for the cloud documents ("keystore" or "password");
     * anything else (incl. unset) reads as the default, the device-bound
     * keystore model.
     */
    var cloudKeyModel: String
        get() = if (PreferenceStore.str(CLOUD_KEY_MODEL) == KEY_MODEL_PASSWORD) {
            KEY_MODEL_PASSWORD
        } else {
            KEY_MODEL_KEYSTORE
        }
        set(value) = PreferenceStore.write(CLOUD_KEY_MODEL, value)

    /**
     * The cloud password in password mode ("" = unset; setting "" clears
     * it).
     */
    var cloudPassword: String
        get() = secret(CLOUD_PASSWORD)
        set(value) { setSecret(CLOUD_PASSWORD, value) }

    /** The key the cloud document is written under from now on; false = the password could not be stored (nothing changed). */
    fun storeCloudKey(key: CloudKey): Boolean {
        if (key.model == KEY_MODEL_PASSWORD && !setSecret(CLOUD_PASSWORD, key.password)) return false
        cloudKeyModel = key.model
        return true
    }

    var cloudBackupState: String
        get() = PreferenceStore.str(CLOUD_BACKUP_STATE).orEmpty()
        set(value) = PreferenceStore.write(CLOUD_BACKUP_STATE, value)

    /** When this device last wrote the cloud backup (epoch ms); 0 = not known. */
    var cloudBackupAt: Long
        get() = PreferenceStore.str(CLOUD_BACKUP_AT)?.toLongOrNull() ?: 0L
        set(value) = PreferenceStore.write(CLOUD_BACKUP_AT, value.toString())

    /** The revisions of [uid]'s cloud document this device loaded or wrote; none for another account. */
    fun cloudRevisions(uid: String): List<String> {
        val stored = PreferenceStore.str(CLOUD_REVISIONS)?.split('\n') ?: return emptyList()
        return if (stored.first() == uid) stored.drop(1) else emptyList()
    }

    /** The document now is [revision] (it was loaded, or its write was acknowledged). */
    fun setCloudRevision(uid: String, revision: String) = PreferenceStore.write(CLOUD_REVISIONS, "$uid\n$revision")

    /** Before a write: its answer can get lost although the write landed. */
    fun addCloudRevision(uid: String, revision: String) {
        val all = cloudRevisions(uid) + revision
        // The first one is the last answer from the cloud: only the tries after it are given up.
        val known = if (all.size <= MAX_CLOUD_REVISIONS) all else all.take(1) + all.takeLast(MAX_CLOUD_REVISIONS - 1)
        PreferenceStore.write(CLOUD_REVISIONS, (listOf(uid) + known).joinToString("\n"))
    }

    private const val MAX_CLOUD_REVISIONS = 10

    /**
     * A secret from [SecretStore]. An older install kept it in the
     * (backed-up) settings in plain text: the first read moves it over.
     */
    private fun secret(key: String): String {
        val plain = PreferenceStore.str(key)
        if (plain != null) {
            // The plain copy goes only once the secrets file holds the value.
            val moved = plain.isEmpty() || SecretStore.get(key).isNotEmpty() || SecretStore.set(key, plain)
            if (!moved) return plain
            PreferenceStore.remove(key)
        }
        return SecretStore.get(key)
    }

    /** false = not stored: the old value is still the one in force. */
    private fun setSecret(key: String, value: String): Boolean {
        PreferenceStore.awaitLoaded()
        if (!SecretStore.set(key, value)) return false
        if (PreferenceStore.cachedString(key) != null) PreferenceStore.remove(key)
        return true
    }
}
