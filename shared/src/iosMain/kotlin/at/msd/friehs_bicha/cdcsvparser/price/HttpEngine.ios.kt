package at.msd.friehs_bicha.cdcsvparser.price

import io.ktor.client.engine.HttpClientEngine

actual fun httpEngine(): HttpClientEngine = throw NotImplementedError("No iOS HTTP engine yet")
