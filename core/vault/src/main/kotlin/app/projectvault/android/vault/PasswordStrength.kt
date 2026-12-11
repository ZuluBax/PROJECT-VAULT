package app.projectvault.android.vault

import java.util.zip.GZIPInputStream

/**
 * Rates a master/backup password and decides whether it is too weak to allow. The password is the
 * single thing protecting the vault (see docs/PENTEST.md), so weak or common choices are rejected.
 *
 * This is a heuristic (not cryptography): a bundled list of the 10,000 most common passwords plus
 * simple pattern checks and a rough entropy estimate. It never sends anything anywhere.
 */
object PasswordStrength {
    enum class Strength { VERY_WEAK, WEAK, FAIR, GOOD, STRONG }

    data class Assessment(val strength: Strength, val blocked: Boolean, val reasons: List<String>)

    private val leet = mapOf('@' to 'a', '4' to 'a', '8' to 'b', '3' to 'e', '1' to 'i', '!' to 'i',
        '0' to 'o', '$' to 's', '5' to 's', '7' to 't', '+' to 't', '9' to 'g')

    /** Loaded once from the gzipped resource; lowercased entries. */
    private val common: Set<String> by lazy {
        runCatching {
            GZIPInputStream(javaClass.getResourceAsStream("/passwords/common.txt.gz")!!).bufferedReader()
                .useLines { it.map(String::trim).filter(String::isNotEmpty).toHashSet() }
        }.getOrDefault(emptySet())
    }

    private fun deLeet(s: String) = s.map { leet[it] ?: it }.joinToString("")
    private fun stripTrail(s: String) = s.trimEnd('0', '1', '2', '3', '4', '5', '6', '7', '8', '9', '!', '.', '*', '#', '_', '-', ' ')

    fun isCommon(password: String): Boolean {
        val lower = password.lowercase()
        // Try the raw password and several light normalisations (leetspeak, trailing digits/symbols),
        // so "P@ssw0rd1234" is caught as the common password "password".
        val candidates = linkedSetOf(lower, deLeet(lower), stripTrail(lower), deLeet(stripTrail(lower)), stripTrail(deLeet(lower)))
        return candidates.any { it.length >= 4 && it in common }
    }

    fun evaluate(password: CharSequence): Assessment {
        val p = password.toString()
        val length = p.codePointCount(0, p.length)
        val reasons = mutableListOf<String>()

        if (length < PasswordPolicy.MIN_LENGTH) reasons += "Use at least ${PasswordPolicy.MIN_LENGTH} characters."
        if (length > PasswordPolicy.MAX_LENGTH) reasons += "That password is too long."
        val patterned = isTrivialPattern(p)
        if (patterned) reasons += "This password is too simple or repetitive. Add more variety, or use a few random words."
        val common = length >= PasswordPolicy.MIN_LENGTH && isCommon(p)
        if (common) reasons += "This is a common password that attackers try first. Please choose something unique."

        val strength = score(p, length, patterned || common)
        // Hard block: below the length floor, a known-common password, or a trivial pattern.
        val blocked = length !in PasswordPolicy.MIN_LENGTH..PasswordPolicy.MAX_LENGTH || common || patterned
        return Assessment(strength, blocked, reasons)
    }

    private fun isTrivialPattern(p: String): Boolean {
        if (p.isEmpty()) return true
        if (p.toSet().size <= 2) return true // one or two distinct characters
        // a short unit repeated to fill the whole password (e.g. "123123123123", "abcabcabc")
        for (unit in 1..p.length / 2) if (p.length % unit == 0 && p == p.substring(0, unit).repeat(p.length / unit)) return true
        // mostly a run of consecutive code points (abcdef / 123456 / 123456789012 / fedcba): weak.
        val diffs = (1 until p.length).map { p[it].code - p[it - 1].code }
        if (diffs.size >= 4) {
            val up = diffs.count { it == 1 }; val down = diffs.count { it == -1 }
            if (maxOf(up, down) >= diffs.size - 1) return true
        }
        return false
    }

    private fun score(p: String, length: Int, weak: Boolean): Strength {
        if (weak || length < PasswordPolicy.MIN_LENGTH) return Strength.VERY_WEAK
        var classes = 0
        if (p.any { it.isLowerCase() }) classes++
        if (p.any { it.isUpperCase() }) classes++
        if (p.any { it.isDigit() }) classes++
        if (p.any { !it.isLetterOrDigit() }) classes++
        val words = p.trim().split(Regex("[\\s_-]+")).filter { it.length >= 3 }.size
        // Rough bits of entropy: length x variety, with a bonus for multi-word passphrases.
        val perChar = when (classes) { 1 -> 2.5; 2 -> 3.5; 3 -> 4.5; else -> 5.5 }
        val distinct = p.toSet().size.toDouble() / length
        val bits = length * perChar * (0.5 + 0.5 * distinct) + if (words >= 3) 15 else 0
        return when {
            bits >= 90 -> Strength.STRONG
            bits >= 65 -> Strength.GOOD
            bits >= 45 -> Strength.FAIR
            else -> Strength.WEAK
        }
    }
}
