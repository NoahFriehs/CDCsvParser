package at.msd.friehs_bicha.cdcsvparser.price

import io.ktor.client.engine.HttpClientEngine

/** A fresh engine of the platform's HTTP stack. */
expect fun httpEngine(): HttpClientEngine
