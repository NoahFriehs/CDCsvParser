package at.msd.friehs_bicha.cdcsvparser.util

import at.msd.friehs_bicha.cdcsvparser.app.AppType
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceHelper.TYPE_KEY
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceHelper.USE_STRICT_TYPE_KEY

/** Which parser the app uses for an import. */
object AppTypePrefs {
    /**
     * The selected app type, persisted by name (stable across enum
     * re-orderings). Installs from before that change stored the ordinal
     * under the same key, so the integer value is still honored.
     */
    var selectedType: AppType
        get() {
            val name = PreferenceStore.str(TYPE_KEY)
            if (name != null) {
                return AppType.values().firstOrNull { it.name == name } ?: AppType.CdCsvParser
            }
            val legacyOrdinal = PreferenceStore.cachedInt(TYPE_KEY) ?: -1
            return AppType.values().getOrElse(legacyOrdinal) { AppType.CdCsvParser }
        }
        set(value) = PreferenceStore.write(TYPE_KEY, value.name)

    var useStrictType: Boolean
        get() = PreferenceStore.bool(USE_STRICT_TYPE_KEY, false)
        set(value) = PreferenceStore.write(USE_STRICT_TYPE_KEY, value)
}
