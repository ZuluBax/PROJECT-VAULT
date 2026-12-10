package app.projectvault.android.ui.components

import app.projectvault.android.data.AuthOutcome
import app.projectvault.android.vault.PasswordPolicy
import app.projectvault.android.vault.PasswordPolicyException

/** Plain-English text for each outcome. Wrong-password text never says which part was wrong. */
fun AuthOutcome.message(): String? = when (this) {
    AuthOutcome.Success -> null
    AuthOutcome.WrongPassword -> "Incorrect password."
    is AuthOutcome.Throttled -> "Too many wrong attempts. Try again in ${formatWait(seconds)}."
    is AuthOutcome.WeakPassword -> reasons.firstOrNull() ?: "Choose a stronger password."
    is AuthOutcome.PasswordRejected -> when (reason) {
        PasswordPolicyException.Reason.TOO_SHORT -> "Use at least ${PasswordPolicy.MIN_LENGTH} characters. A few random words works well."
        PasswordPolicyException.Reason.TOO_LONG -> "That password is too long (maximum ${PasswordPolicy.MAX_LENGTH} characters)."
    }
    AuthOutcome.Damaged -> "The vault file is damaged or was changed, so it can't be opened safely. Restore it from a backup."
    AuthOutcome.NewerVersion -> "This vault was made by a newer version of Project Vault. Update the app."
    AuthOutcome.OutOfMemory -> "Your phone ran short of memory. Close other apps and try again."
    AuthOutcome.BiometricUnavailable -> "Fingerprint unlock didn't work. Use your password."
    AuthOutcome.Wiped -> "Too many wrong attempts. For your security, this vault has been erased. Restore from a backup to get your accounts back."
}

fun formatWait(seconds: Long): String = if (seconds < 60) "$seconds seconds" else "${(seconds + 59) / 60} minutes"
