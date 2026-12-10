package app.projectvault.android.data

import app.projectvault.android.totp.ProvisioningData
import app.projectvault.android.vault.Account
import kotlinx.coroutines.flow.StateFlow

/** What the account screens need. Implemented by [VaultController] (encrypted, on disk). */
interface AccountRepository {
    val accounts: StateFlow<List<Account>>
    /** Encrypts and saves to disk before returning. */
    suspend fun add(data: ProvisioningData): Account
}
