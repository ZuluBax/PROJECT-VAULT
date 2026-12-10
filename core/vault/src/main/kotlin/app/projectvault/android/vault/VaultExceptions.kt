package app.projectvault.android.vault

/** Everything the vault can report. Messages are generic on purpose: they never include data. */
sealed class VaultException(message: String) : Exception(message)

/** Wrong password, OR the password slot was altered: the two can't be told apart (by design of GCM). */
class WrongPasswordException : VaultException("incorrect password")

/** The file is damaged or was tampered with. Nothing from it was accepted. */
class VaultCorruptedException(reason: String) : VaultException("vault damaged: $reason")

/** Written by a newer version of the app. */
class UnsupportedVaultVersionException : VaultException("vault made by a newer app version")

class VaultAlreadyExistsException : VaultException("a vault already exists")

class NoVaultException : VaultException("no vault exists yet")

/** Password rules from spec §2.3. */
class PasswordPolicyException(val reason: Reason) : VaultException("password rejected: $reason") {
    enum class Reason { TOO_SHORT, TOO_LONG }
}

/** The password is too weak or too common to protect the vault. [reasons] are shown to the user. */
class WeakPasswordException(val reasons: List<String>) : VaultException("password too weak")

/** The phone couldn't spare the memory for Argon2id. */
class NotEnoughMemoryException : VaultException("not enough memory to unlock")
