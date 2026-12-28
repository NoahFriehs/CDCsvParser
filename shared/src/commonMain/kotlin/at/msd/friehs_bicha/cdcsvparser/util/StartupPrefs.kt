package at.msd.friehs_bicha.cdcsvparser.util

import at.msd.friehs_bicha.cdcsvparser.util.PreferenceHelper.KEEP_NOTHING
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceHelper.CLOUD_MIGRATED_ACCOUNTS
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceHelper.FAST_START_ENABLED
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceHelper.IS_APPMODEL_SAVED_LOCAL
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceHelper.IS_DATA_LOCAL
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceHelper.IS_FIRST_START
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceHelper.LAST_EDIT

/** How the app starts: the local model, fast start, the first start, the one-shot cloud check. */
object StartupPrefs {
    var isAppModelSavedLocal: Boolean
        get() = PreferenceStore.bool(IS_APPMODEL_SAVED_LOCAL, false)
        set(value) = PreferenceStore.write(IS_APPMODEL_SAVED_LOCAL, value)

    /** Whether the data is stored locally: the stored choice, else the fast-start default ([dataLocalDefault]). */
    var isDataLocal: Boolean
        get() = dataLocalDefault(PreferenceStore.bool(IS_DATA_LOCAL), fastStartEnabled)
        set(value) = PreferenceStore.write(IS_DATA_LOCAL, value)

    /** "Keep no data on this device"; [LocalData] is the live state. */
    var keepNothing: Boolean
        get() = PreferenceStore.bool(KEEP_NOTHING, false)
        set(value) = PreferenceStore.write(KEEP_NOTHING, value)

    /** When an entry was last made, changed or deleted by hand on this device (epoch ms); 0 = never. */
    var lastEditMs: Long
        get() = PreferenceStore.str(LAST_EDIT)?.toLongOrNull() ?: 0L
        set(value) = PreferenceStore.write(LAST_EDIT, value.toString())

    /**
     * One Settings switch sets both flags, and fast start needs the local
     * model: without a stored choice the local flag follows fast start
     * (else a fresh install, fast start on by default, never fast-starts
     * until Settings is opened once).
     */
    internal fun dataLocalDefault(stored: Boolean?, fastStart: Boolean): Boolean = stored ?: fastStart

    /**
     * Fast start: the stored choice, else on for a fresh install and off
     * for an install from before the default changed ([fastStartDefault]).
     * A read never writes: the fresh default is pinned when the first start
     * ends ([fastStartToPin]).
     */
    var fastStartEnabled: Boolean
        get() = fastStartDefault(PreferenceStore.bool(FAST_START_ENABLED), PreferenceStore.bool(IS_FIRST_START))
        set(value) = PreferenceStore.write(FAST_START_ENABLED, value)

    /**
     * The fast-start choice: [stored] when there is one; without one, on
     * while the install is fresh ([firstStart] not cleared yet) - an older
     * install past its first start keeps the old default, off.
     */
    internal fun fastStartDefault(stored: Boolean?, firstStart: Boolean?): Boolean =
        stored ?: (firstStart != false)

    /**
     * The fast-start value to store when the first-start flag goes from
     * [before] to [after]: the default that held so far, when nothing is
     * stored and the change would flip it; null = nothing to store.
     */
    internal fun fastStartToPin(stored: Boolean?, before: Boolean?, after: Boolean): Boolean? {
        if (stored != null) return null
        val now = fastStartDefault(null, before)
        return now.takeIf { it != fastStartDefault(null, after) }
    }

    var isFirstStart: Boolean
        get() = PreferenceStore.bool(IS_FIRST_START, true)
        set(value) {
            // Clearing the flag would flip an unchosen fast start's default: pin it first.
            fastStartToPin(PreferenceStore.bool(FAST_START_ENABLED), PreferenceStore.bool(IS_FIRST_START), value)?.let {
                PreferenceStore.write(FAST_START_ENABLED, it)
            }
            PreferenceStore.write(IS_FIRST_START, value)
        }

    /**
     * Whether the cloud document of the account [uid] is known to be
     * encrypted: the one-shot migration saw and handled it (signed-out
     * starts and failed fetches keep it unset, so the check retries on the
     * next launch), or this device wrote or loaded it that way. A plaintext
     * document is refused from then on.
     */
    fun cloudMigrationDoneFor(uid: String): Boolean = uid in migratedAccounts()

    fun markCloudMigrationDone(uid: String) =
        PreferenceStore.write(CLOUD_MIGRATED_ACCOUNTS, (migratedAccounts() + uid).joinToString(","))

    private fun migratedAccounts(): Set<String> {
        PreferenceStore.awaitLoaded()
        return PreferenceStore.cachedString(CLOUD_MIGRATED_ACCOUNTS).orEmpty().split(',').filterTo(linkedSetOf()) { it.isNotEmpty() }
    }

    private fun PreferenceStore.bool(key: String): Boolean? {
        awaitLoaded()
        return cachedBoolean(key)
    }
}
