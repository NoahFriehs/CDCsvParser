package at.msd.friehs_bicha.cdcsvparser.ui.activity

import org.junit.Assert.assertEquals
import org.junit.Test

/** Which files another app may hand over: only `content:` ones that are not this app's own. */
class SharedIntentTest {

    private val own = "at.msd.friehs_bicha.cdcsvparser"
    private fun accepted(scheme: String?, authority: String?) = SharedIntent.fromAnotherApp(scheme, authority, own)

    @Test
    fun anotherAppsFileIsTaken() {
        assertEquals(true, accepted("content", "com.android.providers.downloads.documents"))
        // Another user's or the work profile's file carries the user in front.
        assertEquals(true, accepted("content", "10@com.android.providers.media.documents"))
    }

    @Test
    fun ownFilesAndPathsAreNot() {
        assertEquals(false, accepted("content", "$own.resources"))
        assertEquals(false, accepted("content", "0@$own.resources"))
        assertEquals(false, accepted("file", ""))
        assertEquals(false, accepted("content", null))
        assertEquals(false, accepted(null, null))
    }
}
