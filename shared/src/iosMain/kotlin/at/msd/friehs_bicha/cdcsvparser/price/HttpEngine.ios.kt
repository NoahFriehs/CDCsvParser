package at.msd.friehs_bicha.cdcsvparser.price

import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.darwin.Darwin

/** No URL cache and no cookies: the app keeps its own caches, and OkHttp has neither by default. */
actual fun httpEngine(): HttpClientEngine = Darwin.create {
    configureSession {
        setURLCache(null)
        setHTTPCookieStorage(null)
    }
}
