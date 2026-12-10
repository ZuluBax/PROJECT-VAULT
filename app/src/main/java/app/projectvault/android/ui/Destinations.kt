package app.projectvault.android.ui

import kotlinx.serialization.Serializable

/**
 * Type-safe navigation routes for the unlocked app. (Setup and unlock sit outside navigation, in
 * [ProjectVaultApp], so they can never be "navigated back" past.)
 * Rule: routes may carry opaque ids only, never secrets. Android can save navigation arguments
 * to disk when it kills the app in the background.
 */
sealed interface Destination {
    @Serializable data object Dashboard : Destination
    @Serializable data object AddAccount : Destination
    @Serializable data object ManualEntry : Destination
    @Serializable data object ScanQr : Destination
    @Serializable data class AccountDetail(val accountId: String) : Destination
    @Serializable data object SecurityCentre : Destination
    @Serializable data object Settings : Destination
    @Serializable data object BackupRestore : Destination
    @Serializable data object Import : Destination
    @Serializable data object SecurityReport : Destination
}
