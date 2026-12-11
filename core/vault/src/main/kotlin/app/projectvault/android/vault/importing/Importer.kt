package app.projectvault.android.vault.importing

import app.projectvault.android.crypto.AesGcm
import app.projectvault.android.crypto.AuthenticationFailedException
import app.projectvault.android.crypto.ImportKdf
import app.projectvault.android.crypto.KdfOutOfMemoryException
import app.projectvault.android.crypto.KdfParametersRejectedException
import app.projectvault.android.totp.OtpAlgorithm
import app.projectvault.android.totp.ProvisioningData
import app.projectvault.android.totp.ProvisioningError
import app.projectvault.android.totp.ProvisioningResult
import app.projectvault.android.totp.ProvisioningValidator
import app.projectvault.android.totp.TotpParameters
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.util.Base64
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

enum class ImportFormat(val label: String) { GOOGLE_AUTHENTICATOR("Google Authenticator"), AEGIS("Aegis"), TWOFAS("2FAS") }

enum class SkipReason(val userMessage: String) {
    NOT_TOTP("Project Vault only supports time-based codes (this is a counter-based or Steam code)"),
    UNSUPPORTED_SETTINGS("uses settings Project Vault doesn't support (algorithm, code length or time period)"),
    INVALID_SECRET("the secret key is missing or invalid"),
    INVALID_NAME("the name is missing, too long or contains hidden characters"),
}

class SkippedEntry(val label: String, val reason: SkipReason)

/** Google Authenticator splits big exports over several QR codes: this is "code [index+1] of [size]". */
data class ImportBatch(val index: Int, val size: Int, val id: Int)

class ImportResult(val format: ImportFormat, val accounts: List<ProvisioningData>, val skipped: List<SkippedEntry>, val batch: ImportBatch?) {
    /** Wipes the imported secrets from memory. */
    fun wipe() = accounts.forEach { it.parameters.wipe() }
}

class ImportFailure(val kind: Kind) : Exception("import failed: $kind") {
    enum class Kind { NOT_RECOGNISED, NEEDS_PASSWORD, WRONG_PASSWORD, DAMAGED, TOO_LARGE, UNSUPPORTED_VERSION, NOT_ENOUGH_MEMORY }
}

/**
 * Reads exports from other authenticators. Formats were taken from the source, not from memory:
 *  - Aegis: docs/vault.md + docs/decrypt.py in github.com/beemdevelopment/Aegis (scrypt + AES-256-GCM).
 *  - 2FAS: BackupKeyGeneratorPbkdf / CipherAes / DataEncrypted in github.com/twofas/2fas-android
 *    (PBKDF2-HMAC-SHA256, 10,000 rounds, AES-GCM, "data:salt:iv" in Base64).
 *  - Google Authenticator: otpauth-migration QR payload (google_auth.proto as published in the Aegis repo).
 * Everything is hostile input: size and count limits, strict parsing, and every account passes the same
 * [ProvisioningValidator] as a scanned QR code. Nothing is written anywhere here.
 */
object Importer {
    const val MAX_FILE_SIZE = 5 * 1024 * 1024
    const val MAX_ENTRIES = 1000
    private val json = Json { isLenient = false }

    // ---------------------------------------------------------------- files (Aegis, 2FAS)

    fun isEncryptedFile(bytes: ByteArray): Boolean = runCatching {
        val root = parseRoot(bytes)
        when (detect(root)) {
            ImportFormat.AEGIS -> root["db"] is JsonPrimitive
            ImportFormat.TWOFAS -> (root["servicesEncrypted"] as? JsonPrimitive)?.contentOrNull()?.isNotBlank() == true
            else -> false
        }
    }.getOrDefault(false)

    fun readFile(bytes: ByteArray, password: CharSequence?): ImportResult {
        val root = parseRoot(bytes)
        return when (detect(root)) {
            ImportFormat.AEGIS -> readAegis(root, password)
            ImportFormat.TWOFAS -> readTwoFas(root, password)
            else -> fail(ImportFailure.Kind.NOT_RECOGNISED)
        }
    }

    private fun parseRoot(bytes: ByteArray): JsonObject {
        if (bytes.size > MAX_FILE_SIZE) fail(ImportFailure.Kind.TOO_LARGE)
        val text = try {
            Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString()
        } catch (_: CharacterCodingException) {
            fail(ImportFailure.Kind.NOT_RECOGNISED)
        }
        return try {
            json.parseToJsonElement(text) as? JsonObject ?: fail(ImportFailure.Kind.NOT_RECOGNISED)
        } catch (e: ImportFailure) {
            throw e
        } catch (_: Exception) {
            fail(ImportFailure.Kind.NOT_RECOGNISED)
        }
    }

    private fun detect(root: JsonObject): ImportFormat? = when {
        "header" in root && "db" in root -> ImportFormat.AEGIS
        "schemaVersion" in root && ("services" in root || "servicesEncrypted" in root) -> ImportFormat.TWOFAS
        else -> null
    }

    private fun readAegis(root: JsonObject, password: CharSequence?): ImportResult {
        if (root.int("version") != 1) fail(ImportFailure.Kind.UNSUPPORTED_VERSION)
        val db: JsonObject = when (val raw = root["db"]) {
            is JsonObject -> raw
            is JsonPrimitive -> decryptAegis(root.obj("header"), raw.content, password)
            else -> fail(ImportFailure.Kind.DAMAGED)
        }
        if (db.int("version") !in 1..3) fail(ImportFailure.Kind.UNSUPPORTED_VERSION)
        val entries = db.array("entries")
        if (entries.size > MAX_ENTRIES) fail(ImportFailure.Kind.TOO_LARGE)
        val out = Collector(ImportFormat.AEGIS)
        for (e in entries) {
            val entry = e as? JsonObject ?: fail(ImportFailure.Kind.DAMAGED)
            val issuer = entry.string("issuer") ?: ""
            val name = entry.string("name") ?: ""
            val info = entry["info"] as? JsonObject ?: fail(ImportFailure.Kind.DAMAGED)
            if (entry.string("type")?.lowercase() != "totp") { out.skip(issuer, name, SkipReason.NOT_TOTP); continue }
            out.add(issuer, name, info.string("secret"), info.string("algo"), info.int("digits") ?: 6, info.int("period") ?: 30)
        }
        return out.result(null)
    }

    /** Aegis: scrypt(password) unwraps the master key from a password slot; the master key decrypts db. */
    private fun decryptAegis(header: JsonObject, dbBase64: String, password: CharSequence?): JsonObject {
        if (password == null) fail(ImportFailure.Kind.NEEDS_PASSWORD)
        val slots = (header["slots"] as? JsonArray ?: fail(ImportFailure.Kind.DAMAGED)).mapNotNull { it as? JsonObject }.filter { it.int("type") == 1 }
        if (slots.isEmpty() || slots.size > 16) fail(ImportFailure.Kind.DAMAGED)
        val pw = password.toString().toByteArray(Charsets.UTF_8)
        try {
            var master: ByteArray? = null
            for (slot in slots) {
                val kek = try {
                    ImportKdf.scrypt(pw, hex(slot.string("salt")), slot.int("n") ?: 0, slot.int("r") ?: 0, slot.int("p") ?: 0, 32)
                } catch (_: KdfParametersRejectedException) {
                    fail(ImportFailure.Kind.DAMAGED)
                } catch (_: KdfOutOfMemoryException) {
                    fail(ImportFailure.Kind.NOT_ENOUGH_MEMORY)
                }
                val params = slot.obj("key_params")
                master = try {
                    AesGcm.open(kek, hex(params.string("nonce")), hex(slot.string("key")) + hex(params.string("tag")), ByteArray(0))
                } catch (_: AuthenticationFailedException) {
                    null
                } finally {
                    kek.fill(0)
                }
                if (master != null) break
            }
            val key = master ?: fail(ImportFailure.Kind.WRONG_PASSWORD)
            val params = header.obj("params")
            val content = try {
                AesGcm.open(key, hex(params.string("nonce")), base64(dbBase64) + hex(params.string("tag")), ByteArray(0))
            } catch (_: AuthenticationFailedException) {
                fail(ImportFailure.Kind.DAMAGED)
            } finally {
                key.fill(0)
            }
            try {
                return parseRoot(content)
            } finally {
                content.fill(0)
            }
        } finally {
            pw.fill(0)
        }
    }

    private fun readTwoFas(root: JsonObject, password: CharSequence?): ImportResult {
        if ((root.int("schemaVersion") ?: 0) !in 1..10) fail(ImportFailure.Kind.UNSUPPORTED_VERSION)
        val encrypted = root.string("servicesEncrypted")
        val services: JsonArray = if (!encrypted.isNullOrBlank()) decryptTwoFas(encrypted, password) else root.array("services")
        if (services.size > MAX_ENTRIES) fail(ImportFailure.Kind.TOO_LARGE)
        val out = Collector(ImportFormat.TWOFAS)
        for (s in services) {
            val service = s as? JsonObject ?: fail(ImportFailure.Kind.DAMAGED)
            val otp = service["otp"] as? JsonObject ?: JsonObject(emptyMap())
            val issuer = otp.string("issuer")?.takeIf { it.isNotBlank() } ?: service.string("name") ?: ""
            val account = otp.string("account")?.takeIf { it.isNotBlank() }
                ?: otp.string("label")?.substringAfter(':', "")?.trim() ?: ""
            if ((otp.string("tokenType") ?: "TOTP").uppercase() != "TOTP") { out.skip(issuer, account, SkipReason.NOT_TOTP); continue }
            out.add(issuer, account, service.string("secret"), otp.string("algorithm"), otp.int("digits") ?: 6, otp.int("period") ?: 30)
        }
        return out.result(null)
    }

    /** 2FAS: PBKDF2-HMAC-SHA256 (10,000 rounds) → AES-GCM over the services JSON; stored "data:salt:iv". */
    private fun decryptTwoFas(encrypted: String, password: CharSequence?): JsonArray {
        if (password == null) fail(ImportFailure.Kind.NEEDS_PASSWORD)
        val parts = encrypted.split(":")
        if (parts.size != 3) fail(ImportFailure.Kind.DAMAGED)
        val (data, salt, iv) = parts.map { base64(it) }
        val pw = password.toString().toCharArray()
        val key = try {
            ImportKdf.pbkdf2Sha256(pw, salt, 10_000, 32)
        } finally {
            pw.fill('\u0000')
        }
        val plain = try {
            AesGcm.open(key, iv, data, ByteArray(0))
        } catch (_: AuthenticationFailedException) {
            fail(ImportFailure.Kind.WRONG_PASSWORD)
        } catch (_: IllegalArgumentException) {
            fail(ImportFailure.Kind.DAMAGED)
        } finally {
            key.fill(0)
        }
        try {
            val text = String(plain, Charsets.UTF_8)
            return json.parseToJsonElement(text) as? JsonArray ?: fail(ImportFailure.Kind.DAMAGED)
        } catch (e: ImportFailure) {
            throw e
        } catch (_: Exception) {
            fail(ImportFailure.Kind.DAMAGED)
        } finally {
            plain.fill(0)
        }
    }

    // ---------------------------------------------------------------- Google Authenticator QR

    fun readGoogleMigration(uri: String): ImportResult {
        if (uri.length > 8192) fail(ImportFailure.Kind.TOO_LARGE)
        val prefix = "otpauth-migration://offline?"
        if (!uri.startsWith(prefix, ignoreCase = true)) fail(ImportFailure.Kind.NOT_RECOGNISED)
        val data = uri.substring(prefix.length).split('&').firstOrNull { it.startsWith("data=") }?.substringAfter("data=")
            ?: fail(ImportFailure.Kind.DAMAGED)
        // Base64 in a URL: '+' may arrive unescaped or as %2B; a raw space means a '+' was form-decoded on the way.
        val payload = base64((percentDecode(data) ?: fail(ImportFailure.Kind.DAMAGED)).replace(' ', '+'))
        val reader = ProtoReader(payload)
        val otps = mutableListOf<ByteArray>()
        var batchSize = 1
        var batchIndex = 0
        var batchId = 0
        while (reader.hasMore()) {
            when (val f = reader.field()) {
                ProtoReader.Field(1, 2) -> { otps += reader.bytes(); if (otps.size > MAX_ENTRIES) fail(ImportFailure.Kind.TOO_LARGE) }
                ProtoReader.Field(3, 0) -> batchSize = reader.varint().toInt()
                ProtoReader.Field(4, 0) -> batchIndex = reader.varint().toInt()
                ProtoReader.Field(5, 0) -> batchId = reader.varint().toInt()
                else -> reader.skip(f)
            }
        }
        if (otps.isEmpty() || batchSize !in 1..100 || batchIndex !in 0 until batchSize) fail(ImportFailure.Kind.DAMAGED)
        val out = Collector(ImportFormat.GOOGLE_AUTHENTICATOR)
        for (o in otps) {
            val r = ProtoReader(o)
            var secret = ByteArray(0); var name = ""; var issuer = ""; var algo = 0L; var digits = 0L; var type = 0L
            while (r.hasMore()) {
                when (val f = r.field()) {
                    ProtoReader.Field(1, 2) -> secret = r.bytes()
                    ProtoReader.Field(2, 2) -> name = r.string()
                    ProtoReader.Field(3, 2) -> issuer = r.string()
                    ProtoReader.Field(4, 0) -> algo = r.varint()
                    ProtoReader.Field(5, 0) -> digits = r.varint()
                    ProtoReader.Field(6, 0) -> type = r.varint()
                    else -> r.skip(f)
                }
            }
            // Google stores the label "Issuer:account" in name; keep just the account part.
            val account = if (issuer.isNotEmpty() && name.startsWith("$issuer:")) name.substringAfter(':').trim()
            else if (issuer.isEmpty() && ':' in name) name.substringAfter(':').trim() else name
            val effectiveIssuer = if (issuer.isEmpty() && ':' in name) name.substringBefore(':').trim() else issuer
            if (type != 2L) { out.skip(effectiveIssuer, account, SkipReason.NOT_TOTP); secret.fill(0); continue }
            val alg = when (algo) { 0L, 1L -> OtpAlgorithm.SHA1; 2L -> OtpAlgorithm.SHA256; 3L -> OtpAlgorithm.SHA512; else -> null }
            val dig = when (digits) { 0L, 1L -> 6; 2L -> 8; else -> -1 }
            if (alg == null) { out.skip(effectiveIssuer, account, SkipReason.UNSUPPORTED_SETTINGS); secret.fill(0); continue }
            out.addRaw(effectiveIssuer, account, secret, alg, dig, 30)
            secret.fill(0)
        }
        return out.result(ImportBatch(batchIndex, batchSize, batchId))
    }

    // ---------------------------------------------------------------- shared helpers

    /** Turns raw entries into validated accounts or skip notes. */
    private class Collector(private val format: ImportFormat) {
        val accounts = mutableListOf<ProvisioningData>()
        val skipped = mutableListOf<SkippedEntry>()

        fun skip(issuer: String, name: String, reason: SkipReason) { skipped += SkippedEntry(label(issuer, name), reason) }

        fun add(issuer: String, name: String, secret: String?, algo: String?, digits: Int, period: Int) {
            val alg = OtpAlgorithm.entries.firstOrNull { it.uriName == (algo ?: "SHA1").uppercase() }
            if (alg == null) { skip(issuer, name, SkipReason.UNSUPPORTED_SETTINGS); return }
            if (secret.isNullOrBlank()) { skip(issuer, name, SkipReason.INVALID_SECRET); return }
            take(issuer, name, ProvisioningValidator.validate(issuer, name, secret, alg, digits, period))
        }

        fun addRaw(issuer: String, name: String, secret: ByteArray, alg: OtpAlgorithm, digits: Int, period: Int) =
            take(issuer, name, ProvisioningValidator.validate(issuer, name, secret, alg, digits, period))

        private fun take(issuer: String, name: String, r: ProvisioningResult) {
            when (r) {
                is ProvisioningResult.Valid -> accounts += r.data
                is ProvisioningResult.Invalid -> skip(issuer, name, reasonFor(r.errors))
            }
        }

        private fun reasonFor(errors: List<ProvisioningError>): SkipReason = when {
            errors.any { it.name.startsWith("SECRET") } -> SkipReason.INVALID_SECRET
            errors.any { it in setOf(ProvisioningError.DIGITS_UNSUPPORTED, ProvisioningError.PERIOD_UNSUPPORTED, ProvisioningError.ALGORITHM_UNSUPPORTED) } -> SkipReason.UNSUPPORTED_SETTINGS
            else -> SkipReason.INVALID_NAME
        }

        fun result(batch: ImportBatch?) = ImportResult(format, accounts.toList(), skipped.toList(), batch)

        private fun label(issuer: String, name: String): String =
            listOf(issuer, name).filter { it.isNotBlank() }.joinToString(" – ").take(80).ifEmpty { "(unnamed)" }
    }

    private fun fail(kind: ImportFailure.Kind): Nothing = throw ImportFailure(kind)

    private fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull()
    private fun JsonObject.int(key: String): Int? = (this[key] as? JsonPrimitive)?.takeIf { !it.isString }?.intOrNull
    private fun JsonObject.obj(key: String): JsonObject = this[key] as? JsonObject ?: fail(ImportFailure.Kind.DAMAGED)
    private fun JsonObject.array(key: String): JsonArray = this[key] as? JsonArray ?: fail(ImportFailure.Kind.DAMAGED)
    private fun JsonPrimitive.contentOrNull(): String? = if (this is JsonNull) null else content

    private fun hex(s: String?): ByteArray {
        if (s == null || s.length % 2 != 0 || s.length > 4096) fail(ImportFailure.Kind.DAMAGED)
        return try { ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() } } catch (_: NumberFormatException) { fail(ImportFailure.Kind.DAMAGED) }
    }

    /** Accepts standard Base64 with or without padding and line breaks (2FAS writes Android-style Base64). */
    private fun base64(s: String): ByteArray = try {
        Base64.getMimeDecoder().decode(s)
    } catch (_: IllegalArgumentException) {
        fail(ImportFailure.Kind.DAMAGED)
    }

    private fun percentDecode(s: String): String? {
        val out = java.io.ByteArrayOutputStream()
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c == '%') {
                if (i + 2 >= s.length) return null
                val hi = Character.digit(s[i + 1], 16); val lo = Character.digit(s[i + 2], 16)
                if (hi < 0 || lo < 0) return null
                out.write(hi * 16 + lo); i += 3
            } else {
                out.write(c.code and 0xff); i++
            }
        }
        return String(out.toByteArray(), Charsets.US_ASCII)
    }
}

/** Minimal, strict protobuf reader (only what the Google export needs). Any overrun → DAMAGED. */
internal class ProtoReader(private val data: ByteArray) {
    data class Field(val number: Int, val wireType: Int)
    private var pos = 0

    fun hasMore() = pos < data.size
    private fun damaged(): Nothing = throw ImportFailure(ImportFailure.Kind.DAMAGED)

    fun varint(): Long {
        var result = 0L
        for (shift in 0 until 64 step 7) {
            if (pos >= data.size) damaged()
            val b = data[pos++].toInt() and 0xff
            result = result or ((b and 0x7f).toLong() shl shift)
            if (b and 0x80 == 0) return result
        }
        damaged()
    }

    fun field(): Field {
        val key = varint()
        val number = (key ushr 3).toInt()
        if (number <= 0) damaged()
        return Field(number, (key and 7).toInt())
    }

    fun bytes(): ByteArray {
        val len = varint()
        if (len < 0 || len > data.size - pos) damaged()
        return data.copyOfRange(pos, pos + len.toInt()).also { pos += len.toInt() }
    }

    fun string(): String {
        val raw = bytes()
        if (raw.size > 1024) damaged()
        return try {
            Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(raw)).toString()
        } catch (_: CharacterCodingException) {
            damaged()
        }
    }

    fun skip(f: Field) {
        when (f.wireType) {
            0 -> varint()
            1 -> { if (data.size - pos < 8) damaged(); pos += 8 }
            2 -> bytes()
            5 -> { if (data.size - pos < 4) damaged(); pos += 4 }
            else -> damaged() // groups (3/4) and unknown types aren't used by this format
        }
    }
}
