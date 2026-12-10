package app.projectvault.android.security

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.PersistableBundle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Copies a code to the clipboard marked as sensitive, then clears it after a delay (spec §2.1,
 * threat model R9).
 *
 * Best effort, by design of Android:
 * - "Sensitive" hides the content in Android 13+'s clipboard preview and keyboard suggestions.
 * - Clearing happens only while the app process is alive. If Android kills it first, the code stays
 *   until something else is copied (it expires within seconds anyway).
 * - From the background, Android 10+ hides the clipboard from us, so we can't check whether the user
 *   copied something else since. In that case we clear anyway: losing a later copy is better than
 *   leaving a code behind.
 */
class SensitiveClipboard(context: Context, private val scope: CoroutineScope) {
    private val clipboard = context.getSystemService(ClipboardManager::class.java)
    private var clearJob: Job? = null

    fun copy(code: String, clearAfterSeconds: Int) {
        val clip = ClipData.newPlainText(LABEL, code)
        clip.description.extras = PersistableBundle().apply {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
            } else {
                putBoolean("android.content.extra.IS_SENSITIVE", true) // same key, honoured by some older keyboards
            }
        }
        clipboard.setPrimaryClip(clip)
        clearJob?.cancel()
        clearJob = scope.launch {
            delay(clearAfterSeconds * 1000L)
            clearIfStillOurs()
        }
    }

    private fun clearIfStillOurs() {
        val description = runCatching { clipboard.primaryClipDescription }.getOrNull()
        if (description != null && description.label != LABEL) return // the user copied something else: leave it
        clipboard.clearPrimaryClip()
    }

    companion object {
        const val LABEL = "Project Vault code"
    }
}
