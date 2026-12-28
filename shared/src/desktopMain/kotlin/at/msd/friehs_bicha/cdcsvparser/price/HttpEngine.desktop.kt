package at.msd.friehs_bicha.cdcsvparser.price

import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.okhttp.OkHttp

actual fun httpEngine(): HttpClientEngine = OkHttp.create {
    config { sslSocketFactory(DesktopTrust.context.socketFactory, DesktopTrust.manager) }
}
