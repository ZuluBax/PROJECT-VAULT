package app.projectvault.android.vault

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption

/**
 * Reads and atomically replaces the vault file (threat model R16/R17). On Android the directory is
 * `noBackupFilesDir`, which is never included in backups.
 *
 * A write goes: temp file → fsync → read back + caller's verification → atomic rename over the real
 * file. If anything fails, or the power goes, the real file is still the last good version.
 */
class VaultStore(private val directory: File) {
    val file = File(directory, "vault.pv")
    private val tempFile = File(directory, "vault.pv.tmp")

    /** Test seam: runs after the temp file is written and verified, just before it replaces the real file. */
    internal var beforeCommit: () -> Unit = {}

    fun exists(): Boolean = file.isFile

    fun read(): ByteArray {
        val size = file.length()
        if (size > MAX_FILE_SIZE) throw VaultCorruptedException("file too large")
        return file.readBytes()
    }

    fun write(bytes: ByteArray, verify: (ByteArray) -> Unit) {
        require(bytes.size <= MAX_FILE_SIZE) { "vault too large" }
        directory.mkdirs()
        try {
            FileOutputStream(tempFile).use { out ->
                out.write(bytes)
                out.fd.sync() // data is physically on storage before we rename
            }
            verify(tempFile.readBytes())
            beforeCommit()
            Files.move(tempFile.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } catch (e: Throwable) {
            tempFile.delete()
            throw e
        }
        syncDirectory()
    }

    /** A temp file can only be left by a crash mid-write. It was never committed, so it's discarded. */
    fun discardLeftovers() {
        tempFile.delete()
    }

    /** Erases the vault from disk (the wipe-after-failures feature). */
    fun delete() {
        file.delete()
        tempFile.delete()
    }

    /**
     * Makes the rename itself durable. Best effort: some file systems refuse to open a directory
     * for syncing. The rename is still atomic; at worst a power cut right now restores the previous
     * (valid) version.
     */
    private fun syncDirectory() {
        try {
            FileChannel.open(directory.toPath(), StandardOpenOption.READ).use { it.force(true) }
        } catch (_: IOException) {
            // see doc comment: durability hint only, never affects correctness
        }
    }

    companion object {
        const val MAX_FILE_SIZE = 16 * 1024 * 1024
    }
}
