package at.msd.friehs_bicha.cdcsvparser.sync

import at.msd.friehs_bicha.cdcsvparser.app.AppType
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The import entry points take the fallback type as an AppType ORDINAL
 * (CoreService.importFile reads it with AppType.safeFromOrdinal): a synced
 * file must hand over its own type, not the core's mode number.
 */
class SyncRunnerModeTest {

    @Test
    fun everySourceImportsAsItsOwnType() {
        for (kind in SyncStore.Kind.entries) {
            val mode = SyncRunner.importModeOf(kind) ?: error("no import mode for $kind")
            assertEquals(kind.name, SyncRunner.typeOf(kind), AppType.safeFromOrdinal(mode))
        }
    }
}
