package at.msd.friehs_bicha.cdcsvparser.sync

import at.msd.friehs_bicha.cdcsvparser.price.DesktopTrust
import okhttp3.OkHttpClient

/** The connected sources' HTTP client before its timeouts, with the certificate roots the price calls trust. */
internal fun syncHttpClient(): OkHttpClient.Builder =
    OkHttpClient.Builder().sslSocketFactory(DesktopTrust.context.socketFactory, DesktopTrust.manager)
