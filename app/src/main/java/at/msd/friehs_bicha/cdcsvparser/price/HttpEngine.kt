package at.msd.friehs_bicha.cdcsvparser.price

import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.okhttp.OkHttp

/** A fresh engine of the platform's HTTP stack. */
fun httpEngine(): HttpClientEngine = OkHttp.create()
