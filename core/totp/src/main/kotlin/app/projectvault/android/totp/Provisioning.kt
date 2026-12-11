package app.projectvault.android.totp

/** Reasons new-account data is rejected. Messages are shown to the user and never contain the secret. */
enum class ProvisioningError(val userMessage: String) {
    NOT_OTPAUTH("This isn't a two-factor authentication setup code."),
    HOTP_NOT_SUPPORTED("Counter-based (HOTP) codes aren't supported. Only time-based (TOTP) codes are."),
    MIGRATION_NOT_SUPPORTED("This is an export code from another authenticator app. To bring all its accounts in, use Add account → Import from another app."),
    MALFORMED("This setup code is damaged or badly formatted."),
    TOO_LONG("This setup code is too long to be valid."),
    DUPLICATE_PARAMETER("This setup code contains conflicting settings."),
    SECRET_MISSING("Enter the secret key."),
    SECRET_INVALID_CHARACTERS("The secret key can only contain the letters A to Z and the numbers 2 to 7."),
    SECRET_INCOMPLETE("The secret key looks incomplete. Check that you copied all of it."),
    SECRET_TOO_SHORT("The secret key is too short to be secure."),
    SECRET_TOO_LONG("The secret key is too long."),
    NAME_MISSING("Enter a service name or an account name."),
    ISSUER_TOO_LONG("The service name is too long (maximum ${ProvisioningLimits.MAX_ISSUER_LENGTH} characters)."),
    ACCOUNT_TOO_LONG("The account name is too long (maximum ${ProvisioningLimits.MAX_ACCOUNT_LENGTH} characters)."),
    NAME_HAS_HIDDEN_CHARACTERS("Names can't contain hidden or control characters."),
    ALGORITHM_UNSUPPORTED("Unsupported algorithm. Use SHA1, SHA256 or SHA512."),
    DIGITS_UNSUPPORTED("Codes must be 6 or 8 digits long."),
    PERIOD_UNSUPPORTED("The time period must be between ${TotpParameters.PERIOD_RANGE.first} and ${TotpParameters.PERIOD_RANGE.last} seconds."),
}

object ProvisioningLimits {
    const val MAX_ISSUER_LENGTH = 128
    const val MAX_ACCOUNT_LENGTH = 256
    const val MAX_URI_LENGTH = 2048
}

/** A validated new account, ready for preview and saving. */
data class ProvisioningData(val issuer: String, val accountName: String, val parameters: TotpParameters)

sealed interface ProvisioningResult {
    data class Valid(val data: ProvisioningData) : ProvisioningResult
    data class Invalid(val errors: List<ProvisioningError>) : ProvisioningResult
}

/** Single place where every new account is checked, whether typed in or scanned (threat model R19). */
object ProvisioningValidator {
    fun validate(
        issuer: String,
        accountName: String,
        secret: String,
        algorithm: OtpAlgorithm = OtpAlgorithm.SHA1,
        digits: Int = TotpParameters.DEFAULT_DIGITS,
        periodSeconds: Int = TotpParameters.DEFAULT_PERIOD_SECONDS,
    ): ProvisioningResult {
        val errors = mutableListOf<ProvisioningError>()
        val cleanIssuer = issuer.trim()
        val cleanAccount = accountName.trim()

        errors += nameErrors(cleanIssuer, cleanAccount)
        if (digits !in TotpParameters.ALLOWED_DIGITS) errors += ProvisioningError.DIGITS_UNSUPPORTED
        if (periodSeconds !in TotpParameters.PERIOD_RANGE) errors += ProvisioningError.PERIOD_UNSUPPORTED

        val secretBytes = decodeSecret(secret, errors)
        try {
            if (errors.isNotEmpty() || secretBytes == null) return ProvisioningResult.Invalid(errors)
            return ProvisioningResult.Valid(
                ProvisioningData(cleanIssuer, cleanAccount, TotpParameters(secretBytes, algorithm, digits, periodSeconds)),
            )
        } finally {
            secretBytes?.fill(0) // TotpParameters keeps its own copy
        }
    }

    /** Same checks, for a secret that's already raw bytes (e.g. Google Authenticator exports). */
    fun validate(
        issuer: String,
        accountName: String,
        secret: ByteArray,
        algorithm: OtpAlgorithm,
        digits: Int,
        periodSeconds: Int,
    ): ProvisioningResult {
        val errors = mutableListOf<ProvisioningError>()
        val cleanIssuer = issuer.trim()
        val cleanAccount = accountName.trim()
        errors += nameErrors(cleanIssuer, cleanAccount)
        if (digits !in TotpParameters.ALLOWED_DIGITS) errors += ProvisioningError.DIGITS_UNSUPPORTED
        if (periodSeconds !in TotpParameters.PERIOD_RANGE) errors += ProvisioningError.PERIOD_UNSUPPORTED
        when {
            secret.isEmpty() -> errors += ProvisioningError.SECRET_MISSING
            secret.size < TotpParameters.MIN_SECRET_BYTES -> errors += ProvisioningError.SECRET_TOO_SHORT
            secret.size > TotpParameters.MAX_SECRET_BYTES -> errors += ProvisioningError.SECRET_TOO_LONG
        }
        if (errors.isNotEmpty()) return ProvisioningResult.Invalid(errors)
        return ProvisioningResult.Valid(ProvisioningData(cleanIssuer, cleanAccount, TotpParameters(secret, algorithm, digits, periodSeconds)))
    }

    /** Name rules on their own. Also used to re-check names read back from the vault file. */
    fun nameErrors(issuer: String, accountName: String): List<ProvisioningError> = buildList {
        if (issuer.isEmpty() && accountName.isEmpty()) add(ProvisioningError.NAME_MISSING)
        if (issuer.length > ProvisioningLimits.MAX_ISSUER_LENGTH) add(ProvisioningError.ISSUER_TOO_LONG)
        if (accountName.length > ProvisioningLimits.MAX_ACCOUNT_LENGTH) add(ProvisioningError.ACCOUNT_TOO_LONG)
        if (hasHiddenCharacters(issuer) || hasHiddenCharacters(accountName)) add(ProvisioningError.NAME_HAS_HIDDEN_CHARACTERS)
    }

    /** Accepts the ways people paste secrets: spaces, dashes, lower case, padding. */
    private fun decodeSecret(typed: String, errors: MutableList<ProvisioningError>): ByteArray? {
        val normalised = typed.filterNot { it == ' ' || it == '-' || it == '\t' }.uppercase().trimEnd('=')
        if (normalised.isEmpty()) {
            errors += ProvisioningError.SECRET_MISSING
            return null
        }
        // Cheap length check before decoding, so a huge paste can't waste memory.
        if (normalised.length > TotpParameters.MAX_SECRET_BYTES * 8 / 5 + 1) {
            errors += ProvisioningError.SECRET_TOO_LONG
            return null
        }
        if (normalised.all { it in 'A'..'Z' || it in '2'..'7' } && normalised.length % 8 in setOf(1, 3, 6)) {
            errors += ProvisioningError.SECRET_INCOMPLETE // a valid alphabet but an impossible length: usually a cut-off paste
            return null
        }
        val bytes = try {
            Base32.decode(normalised)
        } catch (_: Base32Exception) {
            errors += ProvisioningError.SECRET_INVALID_CHARACTERS
            return null
        }
        return when {
            bytes.size < TotpParameters.MIN_SECRET_BYTES -> { bytes.fill(0); errors += ProvisioningError.SECRET_TOO_SHORT; null }
            bytes.size > TotpParameters.MAX_SECRET_BYTES -> { bytes.fill(0); errors += ProvisioningError.SECRET_TOO_LONG; null }
            else -> bytes
        }
    }

    /**
     * Control characters and invisible direction/format marks let a name look like a different
     * service in the account list (e.g. U+202E reverses the text after it). Ordinary letters in
     * any language are fine.
     */
    private fun hasHiddenCharacters(text: String): Boolean = text.any { c ->
        Character.isISOControl(c) || Character.getType(c) == Character.FORMAT.toInt() ||
            Character.getType(c) == Character.LINE_SEPARATOR.toInt() || Character.getType(c) == Character.PARAGRAPH_SEPARATOR.toInt()
    }
}

/** Parses `otpauth://totp/...` provisioning links (the text inside 2FA QR codes). */
object OtpAuthUriParser {
    private const val SCHEME = "otpauth://"

    fun parse(uri: String): ProvisioningResult {
        if (uri.length > ProvisioningLimits.MAX_URI_LENGTH) return invalid(ProvisioningError.TOO_LONG)
        if (uri.startsWith("otpauth-migration:", ignoreCase = true)) return invalid(ProvisioningError.MIGRATION_NOT_SUPPORTED)
        if (!uri.startsWith(SCHEME, ignoreCase = true)) return invalid(ProvisioningError.NOT_OTPAUTH)

        val rest = uri.substring(SCHEME.length).substringBefore('#')
        val slash = rest.indexOf('/')
        if (slash < 0) return invalid(ProvisioningError.MALFORMED)
        when (rest.substring(0, slash).lowercase()) {
            "totp" -> Unit
            "hotp" -> return invalid(ProvisioningError.HOTP_NOT_SUPPORTED)
            else -> return invalid(ProvisioningError.MALFORMED)
        }

        val afterType = rest.substring(slash + 1)
        val rawLabel = afterType.substringBefore('?')
        val rawQuery = if ('?' in afterType) afterType.substringAfter('?') else ""

        val label = percentDecode(rawLabel, plusIsSpace = false) ?: return invalid(ProvisioningError.MALFORMED)
        val params = mutableMapOf<String, String>()
        for (pair in rawQuery.split('&')) {
            if (pair.isEmpty()) continue
            val name = percentDecode(pair.substringBefore('='), plusIsSpace = true)?.lowercase() ?: return invalid(ProvisioningError.MALFORMED)
            val value = percentDecode(pair.substringAfter('=', ""), plusIsSpace = true) ?: return invalid(ProvisioningError.MALFORMED)
            if (params.put(name, value) != null) return invalid(ProvisioningError.DUPLICATE_PARAMETER)
        }

        // Label is "Issuer:account" or just "account" (Google Key URI Format).
        val labelIssuer = if (':' in label) label.substringBefore(':') else ""
        val account = if (':' in label) label.substringAfter(':') else label
        val issuer = params["issuer"] ?: labelIssuer

        val algorithm = when (val a = params["algorithm"]?.uppercase()) {
            null -> OtpAlgorithm.SHA1
            else -> OtpAlgorithm.entries.firstOrNull { it.uriName == a } ?: return invalid(ProvisioningError.ALGORITHM_UNSUPPORTED)
        }
        val digits = params["digits"]?.let { it.toIntOrNull() ?: return invalid(ProvisioningError.DIGITS_UNSUPPORTED) }
            ?: TotpParameters.DEFAULT_DIGITS
        val period = params["period"]?.let { it.toIntOrNull() ?: return invalid(ProvisioningError.PERIOD_UNSUPPORTED) }
            ?: TotpParameters.DEFAULT_PERIOD_SECONDS

        return ProvisioningValidator.validate(issuer, account, params["secret"] ?: "", algorithm, digits, period)
    }

    private fun invalid(error: ProvisioningError) = ProvisioningResult.Invalid(listOf(error))

    /** Strict UTF-8 percent-decoding. Returns null for broken escapes or invalid UTF-8. */
    private fun percentDecode(text: String, plusIsSpace: Boolean): String? {
        val bytes = java.io.ByteArrayOutputStream(text.length)
        var i = 0
        while (i < text.length) {
            val c = text[i]
            when {
                c == '%' -> {
                    if (i + 2 >= text.length) return null
                    val hi = Character.digit(text[i + 1], 16)
                    val lo = Character.digit(text[i + 2], 16)
                    if (hi < 0 || lo < 0) return null
                    bytes.write(hi * 16 + lo)
                    i += 3
                    continue
                }
                c == '+' && plusIsSpace -> bytes.write(' '.code)
                else -> bytes.write(c.toString().toByteArray(Charsets.UTF_8))
            }
            i++
        }
        val decoder = Charsets.UTF_8.newDecoder()
            .onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
            .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT)
        return try {
            decoder.decode(java.nio.ByteBuffer.wrap(bytes.toByteArray())).toString()
        } catch (_: java.nio.charset.CharacterCodingException) {
            null
        }
    }
}
