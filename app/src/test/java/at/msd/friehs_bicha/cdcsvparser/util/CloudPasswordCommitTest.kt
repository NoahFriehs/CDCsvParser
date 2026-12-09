package at.msd.friehs_bicha.cdcsvparser.util

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * A typed cloud password is stored only after an outcome that leaves no
 * cloud document under the old password; otherwise the stored password
 * must stay the document's key.
 */
class CloudPasswordCommitTest {

    @Test
    fun `only outcomes without a document under the old password store the new one`() {
        val landed = CloudMigration.Outcome.entries.filter { it.passwordLanded }.toSet()
        assertEquals(
            setOf(
                CloudMigration.Outcome.RE_ENCRYPTED,
                CloudMigration.Outcome.PENDING,
                CloudMigration.Outcome.SIGNED_OUT,
                CloudMigration.Outcome.NO_DOCUMENT,
                CloudMigration.Outcome.ALREADY_UNDER_NEW,
            ),
            landed,
        )
    }
}
