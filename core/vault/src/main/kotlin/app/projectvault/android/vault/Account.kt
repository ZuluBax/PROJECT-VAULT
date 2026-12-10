package app.projectvault.android.vault

import app.projectvault.android.totp.TotpParameters

/**
 * One saved 2FA account. [id] is a random opaque identifier (safe to use in navigation);
 * the secret lives only inside [totp]. Its toString is inherited from [TotpParameters] and is redacted.
 */
data class Account(
    val id: String,
    val issuer: String,
    val accountName: String,
    val totp: TotpParameters,
    /** Index into the app's palette for the letter icon (0 until [COLOUR_COUNT]). */
    val colour: Int = 0,
) {
    companion object {
        const val COLOUR_COUNT = 8
    }

    /** What the list shows as the main label: the service, or the account name if there is no service. */
    val displayTitle: String get() = issuer.ifEmpty { accountName }
}
