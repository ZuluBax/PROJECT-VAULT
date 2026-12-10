package app.projectvault.android.feature.dashboard

import app.projectvault.android.vault.Account
import java.text.Normalizer
import java.util.Locale

/** Search by service or account name, ignoring case and accents ("cafe" finds "Café"). Never looks at secrets. */
fun filterAccounts(accounts: List<Account>, query: String): List<Account> {
    val q = fold(query.trim())
    if (q.isEmpty()) return accounts
    return accounts.filter { fold(it.issuer).contains(q) || fold(it.accountName).contains(q) }
}

private val COMBINING_MARKS = Regex("\\p{Mn}+")

private fun fold(text: String): String =
    COMBINING_MARKS.replace(Normalizer.normalize(text, Normalizer.Form.NFD), "").lowercase(Locale.ROOT)
