package app.projectvault.android.ui

import app.projectvault.android.ui.components.formatWait
import org.junit.Assert.assertEquals
import org.junit.Test

/** The countdown passes through 1 second and 1 minute; both must read as proper English. */
class FormatWaitTest {
    @Test fun singularAndPlural() {
        assertEquals("1 second", formatWait(1))
        assertEquals("30 seconds", formatWait(30))
        assertEquals("1 minute", formatWait(60))
        assertEquals("2 minutes", formatWait(61))
        assertEquals("15 minutes", formatWait(900))
    }
}
