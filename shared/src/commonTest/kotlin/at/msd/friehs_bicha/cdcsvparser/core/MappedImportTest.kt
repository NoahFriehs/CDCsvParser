package at.msd.friehs_bicha.cdcsvparser.core

import at.msd.friehs_bicha.cdcsvparser.app.MappingProfile
import kotlin.test.Test
import kotlin.test.assertEquals

class MappedImportTest {

    private val new = MappingProfile("new", "new")
    private val saved = MappingProfile("saved", "saved")
    private val kept = MappingProfile("kept", "kept")

    @Test
    fun theNewestProfileWins() {
        assertEquals(new, MappedImport.choose(new, { saved }, { kept }))
        assertEquals(saved, MappedImport.choose(null, { saved }, { kept }))
    }

    @Test
    fun aFileWhoseProfileWasDeletedReadsThroughTheOneItWasImportedWith() {
        assertEquals(kept, MappedImport.choose(null, { null }, { kept }))
        assertEquals(null, MappedImport.choose(null, { null }, { null }))
    }
}
