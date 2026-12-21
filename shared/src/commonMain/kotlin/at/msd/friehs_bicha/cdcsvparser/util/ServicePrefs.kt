package at.msd.friehs_bicha.cdcsvparser.util

import at.msd.friehs_bicha.cdcsvparser.app.LlmSummary
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceHelper.CC_API_KEY
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceHelper.CG_API_KEY
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceHelper.CLOUD_KEY_MODEL
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceHelper.CLOUD_PASSWORD
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceHelper.LLM_API_KEY
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceHelper.LLM_BASE_URL
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceHelper.LLM_MODEL
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceHelper.LLM_PROVIDER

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
    var coinGeckoApiKey: String
        get() = secret(CG_API_KEY)
        set(value) = setSecret(CG_API_KEY, value)

    /** The user-supplied CryptoCompare API key ("" = unset: the deep source is then disabled). */
    var cryptoCompareApiKey: String
        get() = secret(CC_API_KEY)
        set(value) = setSecret(CC_API_KEY, value)

    /** The wrap-up summary's model provider; null = the summary is off. */
    var llmProvider: LlmSummary.Provider?
        get() = PreferenceStore.str(LLM_PROVIDER)?.let { name -> LlmSummary.Provider.entries.firstOrNull { it.name == name } }
        set(value) = PreferenceStore.write(LLM_PROVIDER, value?.name.orEmpty())

    var llmBaseUrl: String
        get() = PreferenceStore.str(LLM_BASE_URL).orEmpty()
        set(value) = PreferenceStore.write(LLM_BASE_URL, value)

    var llmModel: String
        get() = PreferenceStore.str(LLM_MODEL).orEmpty()
        set(value) = PreferenceStore.write(LLM_MODEL, value)

    /** The key for the summary endpoint ("" = none; a local server may need none). */
    var llmApiKey: String
        get() = secret(LLM_API_KEY)
        set(value) = setSecret(LLM_API_KEY, value)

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
     * it). Written only from the settings entry, which exists solely in
     * password mode.
     */
    var cloudPassword: String
        get() = secret(CLOUD_PASSWORD)
        set(value) = setSecret(CLOUD_PASSWORD, value)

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

    private fun setSecret(key: String, value: String) {
        PreferenceStore.awaitLoaded()
        if (SecretStore.set(key, value) && PreferenceStore.cachedString(key) != null) PreferenceStore.remove(key)
    }
}
