package app.projectvault.android.data

import app.projectvault.android.totp.ProvisioningData
import app.projectvault.android.vault.Account
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

interface AccountRepository {
    val accounts: StateFlow<List<Account>>
    fun add(data: ProvisioningData): Account
}

/**
 * TEMPORARY (Phase 2 only): accounts live in memory and vanish when the app closes. Nothing is
 * written to disk, so no secret is ever stored unencrypted. Phase 3 replaces this with the
 * encrypted vault behind the same interface.
 */
class InMemoryAccountRepository : AccountRepository {
    private val state = MutableStateFlow<List<Account>>(emptyList())
    override val accounts: StateFlow<List<Account>> = state.asStateFlow()

    override fun add(data: ProvisioningData): Account {
        val account = Account(UUID.randomUUID().toString(), data.issuer, data.accountName, data.parameters)
        state.update { it + account }
        return account
    }
}
