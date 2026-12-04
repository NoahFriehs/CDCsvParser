package at.msd.friehs_bicha.cdcsvparser.app

import android.content.Context
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceHelper
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Sends a [LlmSummary] request. Blocking - call it off the main thread.
 * Own client: a local model on a phone-class host can take a minute or two
 * for a few sentences, far past the price client's timeouts.
 */
object LlmClient {

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .readTimeout(180, TimeUnit.SECONDS)
        .callTimeout(240, TimeUnit.SECONDS)
        // A redirect would carry the x-api-key header (OkHttp strips only
        // Authorization) and the summary to a host the endpoint check never
        // saw: a 3xx is a failure instead.
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    /** The endpoint from Settings, or null when none is configured. */
    fun configured(context: Context): LlmSummary.Endpoint? {
        val provider = PreferenceHelper.getLlmProvider(context) ?: return null
        val model = PreferenceHelper.getLlmModel(context).ifBlank {
            if (provider == LlmSummary.Provider.ANTHROPIC) LlmSummary.ANTHROPIC_DEFAULT_MODEL else ""
        }
        return LlmSummary.Endpoint(
            provider = provider,
            baseUrl = PreferenceHelper.getLlmBaseUrl(context),
            model = model,
            apiKey = PreferenceHelper.getLlmApiKey(context),
        )
    }

    fun send(endpoint: LlmSummary.Endpoint, system: String, user: String): LlmSummary.Reply {
        val request = LlmSummary.request(endpoint, system, user)
            .getOrElse { return LlmSummary.Reply.Failed(it.message ?: "bad endpoint") }
        val http = Request.Builder()
            .url(request.url)
            .apply { request.headers.forEach { (k, v) -> header(k, v) } }
            .post(request.body.toRequestBody("application/json".toMediaType()))
            .build()
        return try {
            client.newCall(http).execute().use { response ->
                LlmSummary.parse(endpoint.provider, response.code, response.body.string())
            }
        } catch (e: IOException) {
            LlmSummary.Reply.Failed(e.message ?: e.javaClass.simpleName)
        } catch (e: IllegalArgumentException) {
            LlmSummary.Reply.Failed(e.message ?: "bad endpoint")
        }
    }
}
