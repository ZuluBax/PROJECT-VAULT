package io.github.zulubax.projectvault.ui

import kotlinx.serialization.Serializable

/** Type-safe navigation routes, one per screen in spec §9. */
sealed interface Destination {
    @Serializable data object Onboarding : Destination
    @Serializable data object Unlock : Destination
    @Serializable data object Dashboard : Destination
    @Serializable data object AddAccount : Destination
    /** Carries only an opaque account id, never account data or secrets. */
    @Serializable data class AccountDetail(val accountId: String) : Destination
    @Serializable data object SecurityCentre : Destination
    @Serializable data object Settings : Destination
}
