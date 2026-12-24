package at.msd.friehs_bicha.cdcsvparser.core

import kotlin.test.Test
import kotlin.test.assertEquals

class CloudSaveRuleTest {

    private fun mayUpload(landed: Boolean = true, rows: Boolean = true, sheet: Boolean = false, emptied: Boolean = false) =
        CloudSaveRule.mayUpload(landed, rows, sheet, emptied)

    @Test
    fun anImportThatLandedIsUploaded() {
        assertEquals(true, mayUpload())
        assertEquals(true, mayUpload(rows = false, sheet = true))
    }

    @Test
    fun aFailedImportLeavesTheCloudCopyAlone() {
        assertEquals(false, mayUpload(landed = false))
        assertEquals(false, mayUpload(landed = false, rows = false, emptied = true))
    }

    @Test
    fun anEmptyModelIsOnlyUploadedWhenTheUserEmptiedIt() {
        assertEquals(false, mayUpload(rows = false))
        assertEquals(true, mayUpload(rows = false, emptied = true))
    }
}
