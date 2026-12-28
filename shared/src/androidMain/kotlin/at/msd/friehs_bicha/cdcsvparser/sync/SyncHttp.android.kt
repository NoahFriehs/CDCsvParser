package at.msd.friehs_bicha.cdcsvparser.sync

import okhttp3.OkHttpClient

/** The connected sources' HTTP client before its timeouts, with the system's certificates. */
internal fun syncHttpClient(): OkHttpClient.Builder =
    OkHttpClient.Builder()
