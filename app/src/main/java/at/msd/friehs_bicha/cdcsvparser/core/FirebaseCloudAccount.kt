package at.msd.friehs_bicha.cdcsvparser.core

import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import at.msd.friehs_bicha.cdcsvparser.util.CloudMigration
import at.msd.friehs_bicha.cdcsvparser.util.FirebaseUtil
import com.google.android.gms.tasks.Tasks
import com.google.firebase.Firebase
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.firestore.firestore
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** [CloudAccount] over Firebase Auth and the user's Firestore document. */
object FirebaseCloudAccount : CloudAccount {

    private const val TAG = "Settings-DeleteUser"
    private const val DELETE_TIMEOUT_S = 20L

    private val auth: FirebaseAuth get() = FirebaseAuth.getInstance()

    override val signedIn: Boolean get() = auth.currentUser != null

    override fun signIn(email: String, password: String, onResult: (CloudAccount.SignIn) -> Unit) {
        auth.signInWithEmailAndPassword(email, password).addOnCompleteListener { task ->
            onResult(
                when {
                    task.isSuccessful -> CloudAccount.SignIn.OK
                    task.exception is FirebaseNetworkException -> CloudAccount.SignIn.OFFLINE
                    task.exception is FirebaseTooManyRequestsException -> CloudAccount.SignIn.TOO_MANY_TRIES
                    task.exception is FirebaseAuthInvalidCredentialsException || task.exception is FirebaseAuthInvalidUserException ->
                        CloudAccount.SignIn.WRONG_CREDENTIALS
                    else -> CloudAccount.SignIn.FAILED
                },
            )
        }
    }

    override fun signUp(email: String, password: String, onResult: (ok: Boolean, error: String?) -> Unit) {
        auth.createUserWithEmailAndPassword(email, password).addOnCompleteListener { task ->
            onResult(task.isSuccessful && signedIn, task.exception?.message)
        }
    }

    override fun sendPasswordReset(email: String, onResult: (ok: Boolean) -> Unit) {
        auth.sendPasswordResetEmail(email).addOnCompleteListener { onResult(it.isSuccessful) }
    }

    override fun signOut() = auth.signOut()

    /**
     * The document delete needs the user's auth, and an account that cannot
     * be deleted (re-authentication needed) must not keep a document nobody
     * can reach. A retry after signing in again re-runs both (the document
     * delete is idempotent).
     */
    override suspend fun delete(): CloudAccount.Deletion = withContext(Dispatchers.IO) {
        val user = auth.currentUser
        if (user == null) {
            FileLog.e(TAG, "deleteUser: user is null")
            return@withContext CloudAccount.Deletion.NOT_SIGNED_IN
        }
        try {
            Tasks.await(FirebaseUtil.deleteUserDoc(user.uid, Firebase.firestore), DELETE_TIMEOUT_S, TimeUnit.SECONDS)
            FileLog.d(TAG, "User deleted from database.")
        } catch (e: TimeoutException) {
            FileLog.w(TAG, "Document delete not acknowledged: offline")
            return@withContext CloudAccount.Deletion.OFFLINE
        } catch (e: Exception) {
            if (FirebaseUtil.isOffline(e.cause)) {
                FileLog.w(TAG, "Document not deleted: offline")
                return@withContext CloudAccount.Deletion.OFFLINE
            }
            FileLog.e(TAG, "User could not be deleted from database: $e")
            return@withContext CloudAccount.Deletion.FAILED
        }
        try {
            Tasks.await(user.delete(), DELETE_TIMEOUT_S, TimeUnit.SECONDS)
            FileLog.d(TAG, "User account deleted.")
            CloudAccount.Deletion.DELETED
        } catch (e: Exception) {
            FileLog.d(TAG, e.toString())
            if (e.toString().contains("requires recent authentication")) {
                FileLog.d(TAG, "User needs to reauthenticate.")
                CloudAccount.Deletion.NEEDS_SIGN_IN
            } else {
                CloudAccount.Deletion.FAILED
            }
        }
    }

    override suspend fun reEncrypt(oldPassword: String, key: CloudKey): Boolean =
        CloudMigration.reEncrypt(oldPassword, key).keyLanded
}
