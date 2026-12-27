package at.msd.friehs_bicha.cdcsvparser.core

import kotlin.concurrent.Volatile

/** The user's account of the cloud backup. The sign-in answers arrive on the main thread, whatever is on screen by then. */
interface CloudAccount {
    val signedIn: Boolean

    /** How a sign-in ended. */
    enum class SignIn { OK, WRONG_CREDENTIALS, OFFLINE, TOO_MANY_TRIES, FAILED }

    fun signIn(email: String, password: String, onResult: (SignIn) -> Unit)

    /** [onResult]'s error = the service's own text, when it gave one. */
    fun signUp(email: String, password: String, onResult: (ok: Boolean, error: String?) -> Unit)

    fun sendPasswordReset(email: String, onResult: (ok: Boolean) -> Unit)

    fun signOut()

    /** Deletes the cloud document, then the account. */
    suspend fun delete(): Deletion

    /**
     * Rewrites the cloud document under [key] (not stored yet);
     * [oldPassword] reads it. True = the cloud holds no document under
     * another key any more, so [key] may be stored. Runs inside
     * [CloudBackup.exclusive].
     */
    suspend fun reEncrypt(oldPassword: String, key: CloudKey): Boolean

    enum class Deletion {
        NOT_SIGNED_IN,

        /** The service did not answer: nothing was deleted. */
        OFFLINE,
        FAILED,

        /** The account stays until the user signed in again. */
        NEEDS_SIGN_IN,
        DELETED,
    }
}

/** [CloudAccount.delete], never beside a save: its write would bring the deleted document back. */
suspend fun CloudAccount.deleteAlone(): CloudAccount.Deletion = CloudBackup.exclusive { delete() }

/** What the cloud document is encrypted under: [model] = one of the `ServicePrefs.KEY_MODEL_*`, [password] for the password model. */
class CloudKey(val model: String, val password: String)

/** Set at start; null = no cloud account on this platform (its screens are hidden). */
@Volatile
var cloudAccount: CloudAccount? = null

fun cloudSignedIn(): Boolean = cloudAccount?.signedIn == true
