package at.msd.friehs_bicha.cdcsvparser.core

import kotlin.concurrent.Volatile

/** The user's account of the cloud backup. The sign-in answers arrive on the main thread, whatever is on screen by then. */
interface CloudAccount {
    val signedIn: Boolean

    fun signIn(email: String, password: String, onResult: (ok: Boolean) -> Unit)

    /** [onResult]'s error = the service's own text, when it gave one. */
    fun signUp(email: String, password: String, onResult: (ok: Boolean, error: String?) -> Unit)

    fun sendPasswordReset(email: String, onResult: (ok: Boolean) -> Unit)

    fun signOut()

    /** Deletes the cloud document, then the account. */
    suspend fun delete(): Deletion

    /**
     * Rewrites the cloud document under the key settings in force ([newPassword]
     * = one not stored yet); [oldPassword] reads it. True = the cloud holds no
     * document under the old password any more.
     */
    suspend fun reEncrypt(oldPassword: String, newPassword: String? = null): Boolean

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

/** Set at start; null = no cloud account on this platform (its screens are hidden). */
@Volatile
var cloudAccount: CloudAccount? = null

fun cloudSignedIn(): Boolean = cloudAccount?.signedIn == true
