package at.msd.friehs_bicha.cdcsvparser.shared

import kotlin.test.Test
import kotlin.test.assertEquals

class SharedMarkerTest {
    @Test
    fun moduleNameIsShared() {
        assertEquals("shared", SharedMarker.MODULE)
    }
}
