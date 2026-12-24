package at.msd.friehs_bicha.cdcsvparser.core

/** When the cloud copy may follow the live model (pure, JVM-tested). */
object CloudSaveRule {

    /**
     * [landed] = the import (or deletion) before the save changed the model;
     * a failed one leaves the cloud copy alone. A model without [hasRows]
     * and [hasSheetEntries] is only uploaded when the user emptied it.
     */
    fun mayUpload(landed: Boolean, hasRows: Boolean, hasSheetEntries: Boolean, emptiedByUser: Boolean): Boolean =
        landed && (hasRows || hasSheetEntries || emptiedByUser)
}
