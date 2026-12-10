package app.projectvault.android.feature

import app.projectvault.android.feature.dashboard.filterAccounts
import app.projectvault.android.totp.Base32
import app.projectvault.android.totp.TotpParameters
import app.projectvault.android.vault.Account
import org.junit.Assert.assertEquals
import org.junit.Test

class AccountFilterTest {
    private fun acc(issuer: String, name: String) = Account(issuer + name, issuer, name, TotpParameters(Base32.decode("JBSWY3DPEHPK3PXP")))
    private val all = listOf(acc("Example Bank", "alice@example.com"), acc("Café Zürich", "bob"), acc("", "carol@mail.test"))

    @Test fun emptyOrBlankQueryShowsAll() {
        assertEquals(all, filterAccounts(all, ""))
        assertEquals(all, filterAccounts(all, "   "))
    }

    @Test fun matchesServiceOrAccountIgnoringCase() {
        assertEquals(listOf("Example Bank"), filterAccounts(all, "bank").map { it.issuer })
        assertEquals(listOf("Example Bank"), filterAccounts(all, "ALICE").map { it.issuer })
        assertEquals(listOf("carol@mail.test"), filterAccounts(all, "carol").map { it.accountName })
    }

    @Test fun accentsDoNotGetInTheWay() {
        assertEquals(listOf("Café Zürich"), filterAccounts(all, "cafe zurich").map { it.issuer })
    }

    @Test fun keepsOrder() {
        assertEquals(listOf("Example Bank", "Café Zürich"), filterAccounts(all, "e").map { it.issuer }.filter { it.isNotEmpty() })
    }
}
