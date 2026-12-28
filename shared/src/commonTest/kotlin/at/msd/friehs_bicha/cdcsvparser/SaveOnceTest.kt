package at.msd.friehs_bicha.cdcsvparser

import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.SaveOnce
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** A second tap on Save while the core is busy must not store a second entry. */
class SaveOnceTest {

    @Test
    fun aSecondTapWhileSavingDoesNothing() {
        val core = CompletableDeferred<Unit>()
        var stored = 0
        val save = SaveOnce(CoroutineScope(Dispatchers.Unconfined))
        repeat(3) { save { core.await(); stored++ } }
        assertTrue(save.saving)
        core.complete(Unit)
        assertEquals(1, stored)
        assertFalse(save.saving)
        save { stored++ }
        assertEquals(2, stored, "the next save runs again")
    }
}
