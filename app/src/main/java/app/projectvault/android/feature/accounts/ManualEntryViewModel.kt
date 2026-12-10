package app.projectvault.android.feature.accounts

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch
import app.projectvault.android.data.AccountRepository
import app.projectvault.android.totp.OtpAlgorithm
import app.projectvault.android.totp.ProvisioningData
import app.projectvault.android.totp.ProvisioningError
import app.projectvault.android.totp.ProvisioningResult
import app.projectvault.android.totp.ProvisioningValidator
import app.projectvault.android.totp.TotpParameters

/**
 * Holds the manual-entry form. Deliberately a plain ViewModel with NO SavedStateHandle and no
 * rememberSaveable: Android writes saved state to disk when it kills a background app, and the
 * typed secret must never reach disk. If the app is killed mid-entry the user simply retypes it.
 */
class ManualEntryViewModel(private val repository: AccountRepository) : ViewModel() {
    var issuer by mutableStateOf("")
    var accountName by mutableStateOf("")
    /** Secure-field state: the field blocks copying its text out (cut/copy menus are disabled). */
    val secret = TextFieldState()
    var algorithm by mutableStateOf(OtpAlgorithm.SHA1)
    var digits by mutableIntStateOf(TotpParameters.DEFAULT_DIGITS)
    var periodText by mutableStateOf(TotpParameters.DEFAULT_PERIOD_SECONDS.toString())

    var errors by mutableStateOf<List<ProvisioningError>>(emptyList())
        private set
    var preview by mutableStateOf<ProvisioningData?>(null)
        private set

    fun check() {
        val period = periodText.trim().toIntOrNull() ?: -1
        when (val result = ProvisioningValidator.validate(issuer, accountName, secret.text.toString(), algorithm, digits, period)) {
            is ProvisioningResult.Valid -> { errors = emptyList(); preview = result.data }
            is ProvisioningResult.Invalid -> { errors = result.errors; preview = null }
        }
    }

    fun editAgain() { preview = null }

    var saving by mutableStateOf(false)
        private set

    /** Encrypts and writes to disk, then calls [onSaved] on success. */
    fun save(onSaved: () -> Unit) {
        val data = preview ?: return
        if (saving) return
        saving = true
        viewModelScope.launch {
            try {
                repository.add(data)
                clear()
                onSaved()
            } finally {
                saving = false
            }
        }
    }

    private fun clear() {
        secret.clearText()
        preview = null
    }

    override fun onCleared() = clear()
}
