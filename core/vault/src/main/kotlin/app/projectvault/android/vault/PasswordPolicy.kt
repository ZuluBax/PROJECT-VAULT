package app.projectvault.android.vault

/** Spec §2.3: at least 12 characters, no low maximum (the 4,096 cap only stops absurd pastes). */
object PasswordPolicy {
    const val MIN_LENGTH = 12
    const val MAX_LENGTH = 4096

    fun check(password: CharSequence) {
        val length = Character.codePointCount(password, 0, password.length) // emoji etc. count as one character
        if (length < MIN_LENGTH) throw PasswordPolicyException(PasswordPolicyException.Reason.TOO_SHORT)
        if (length > MAX_LENGTH) throw PasswordPolicyException(PasswordPolicyException.Reason.TOO_LONG)
    }
}
