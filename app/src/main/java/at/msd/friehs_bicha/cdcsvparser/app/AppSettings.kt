package at.msd.friehs_bicha.cdcsvparser.app

import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.cloud_cipher_too_new
import at.msd.friehs_bicha.cdcsvparser.util.StringHelper
import at.msd.friehs_bicha.cdcsvparser.util.UiMessages

/**
 * App settings class.
 *
 * Stored in Firestore as plain primitives: enums are persisted by name and
 * every read uses safe casts, because Firestore returns 32-bit integers as
 * Int and cannot round-trip enum objects.
 */
class AppSettings(var userID: String, var appType: AppType, var useStrictType: Boolean) {

    constructor() : this("", AppType.Default, false)

    var hasCryptoTx: String = ""
    var hasCardTx: String = ""
    var dbVersion: String = "1.0.0"

    /** Names this write of the document; "" = written before revisions existed. */
    var revision: String = ""

    /**
     * returns the settings as a HashMap
     */
    fun toHashMap(): HashMap<String, Any> {
        val result = HashMap<String, Any>()
        result.put("userID", userID)
        result.put("appType", appType.name)
        result.put("useStrictType", useStrictType)
        result.put("hasCryptoTx", hasCryptoTx)
        result.put("hasCardTx", hasCardTx)
        result.put("dbVersion", dbVersion)
        result.put("revision", revision)
        return result
    }

    fun fromHashMap(map: HashMap<String, Any>): AppSettings {
        this.userID = map["userID"] as? String ?: ""
        // Older documents stored the enum object (round-trips as a Map) - the
        // safe cast falls back to [AppType.Default] for those.
        this.appType = (map["appType"] as? String)
            ?.let { name -> AppType.values().firstOrNull { it.name == name } }
            ?: AppType.Default
        this.useStrictType = map["useStrictType"] as? Boolean ?: false
        this.hasCryptoTx = map["hasCryptoTx"] as? String ?: ""
        this.hasCardTx = map["hasCardTx"] as? String ?: ""
        this.dbVersion = map["dbVersion"] as? String ?: "1.0.0"
        this.revision = map["revision"] as? String ?: ""
        return this
    }

    fun compareVersionsWithDefault(): Boolean {
        if (StringHelper.compareVersions(dbVersion, "1.0.0")) {
            // A document written by a newer version of the app.
            UiMessages.show(Res.string.cloud_cipher_too_new, long = true)
            return false
        }
        return true
    }
}
