package at.msd.friehs_bicha.cdcsvparser.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield

/** Work that must not run beside, or after the end of, other work. */
class JobOrderTest {

    private class FakeAccount(val log: MutableList<String>) : CloudAccount {
        override val signedIn = true
        override fun signIn(email: String, password: String, onResult: (CloudAccount.SignIn) -> Unit) = Unit
        override fun signUp(email: String, password: String, onResult: (ok: Boolean, error: String?) -> Unit) = Unit
        override fun sendPasswordReset(email: String, onResult: (ok: Boolean) -> Unit) = Unit
        override fun signOut() = Unit
        override suspend fun reEncrypt(oldPassword: String, key: CloudKey) = false
        override suspend fun delete(): CloudAccount.Deletion {
            log += "deleted"
            return CloudAccount.Deletion.DELETED
        }
    }

    @Test
    fun anAccountIsDeletedAfterTheSaveThatRuns() = runBlocking {
        val log = mutableListOf<String>()
        val answer = CompletableDeferred<Unit>()
        val save = launch(start = CoroutineStart.UNDISPATCHED) {
            CloudBackup.exclusive {
                answer.await()
                log += "written"
            }
        }
        val deletion = async(start = CoroutineStart.UNDISPATCHED) { FakeAccount(log).deleteAlone() }
        yield()
        answer.complete(Unit)
        save.join()
        assertEquals(CloudAccount.Deletion.DELETED, deletion.await())
        assertEquals(listOf("written", "deleted"), log)
    }

    /** The check latches what it reports: a turn that is over must not take alerts nobody will see. */
    @Test
    fun aPassThatRanOutOfTimeChecksNoAlerts() = runBlocking {
        var checks = 0
        val refreshing = CompletableDeferred<Unit>()
        val pass = launch {
            BackgroundPass.run(
                refresh = {
                    refreshing.complete(Unit)
                    // Blocking network: a cancel does not stop it.
                    kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) { repeat(5) { yield() } }
                    true
                },
                check = { listOf("FIRED").also { checks++ } },
                send = { it.size },
            )
        }
        refreshing.await()
        pass.cancelAndJoin()
        assertEquals(0, checks)
    }

    @Test
    fun everyAlertThatWasTakenIsSent() = runBlocking {
        val sent = mutableListOf<String>()
        lateinit var pass: kotlinx.coroutines.Job
        pass = launch {
            BackgroundPass.run(
                refresh = { true },
                check = { listOf("a", "b") },
                send = { lines ->
                    lines.forEach {
                        pass.cancel()
                        yield()
                        sent += it
                    }
                    lines.size
                },
            )
        }
        pass.join()
        assertEquals(listOf("a", "b"), sent)
    }
}
