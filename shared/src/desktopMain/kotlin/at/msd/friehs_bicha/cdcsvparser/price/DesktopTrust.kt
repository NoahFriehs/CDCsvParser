package at.msd.friehs_bicha.cdcsvparser.price

import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import java.io.File
import java.security.KeyStore
import java.security.cert.CertificateFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

/**
 * The certificate roots of the system beside Java's own: a packaged Java keeps
 * the list of its release, and a site that moved to a newer root fails there
 * while every browser on the same PC opens it.
 */
object DesktopTrust {
    private const val TAG = "DesktopTrust"

    /** Where Linux keeps its roots: Debian + Arch, Fedora, openSUSE. */
    private val SYSTEM_BUNDLES = listOf(
        "/etc/ssl/certs/ca-certificates.crt",
        "/etc/pki/tls/certs/ca-bundle.crt",
        "/etc/ssl/ca-bundle.pem",
    ).map(::File)

    val manager: X509TrustManager by lazy { managerFor(SYSTEM_BUNDLES) }

    val context: SSLContext by lazy {
        SSLContext.getInstance("TLS").apply { init(null, arrayOf(manager), null) }
    }

    /** Trusts Java's roots and those of the first of [bundles] (PEM) that can be read. */
    fun managerFor(bundles: List<File>): X509TrustManager {
        val own = managerOf(null)
        val system = bundles.firstNotNullOfOrNull(::read) ?: return own
        val store = KeyStore.getInstance(KeyStore.getDefaultType()).apply { load(null, null) }
        (own.acceptedIssuers.toList() + system).forEachIndexed { i, root -> store.setCertificateEntry("root$i", root) }
        return managerOf(store)
    }

    private fun read(bundle: File) = if (!bundle.isFile) {
        null
    } else {
        runCatching { bundle.inputStream().buffered().use { CertificateFactory.getInstance("X.509").generateCertificates(it) } }
            .onFailure { FileLog.w(TAG, "$bundle: unreadable, Java's own roots only: $it") }
            .getOrNull()?.takeIf { it.isNotEmpty() }
    }

    private fun managerOf(store: KeyStore?): X509TrustManager =
        TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
            .apply { init(store) }
            .trustManagers.filterIsInstance<X509TrustManager>().first()
}
