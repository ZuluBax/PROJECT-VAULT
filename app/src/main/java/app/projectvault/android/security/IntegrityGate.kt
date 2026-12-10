package app.projectvault.android.security

import app.projectvault.android.keystore.DeviceIntegrity
import app.projectvault.android.keystore.IntegrityVerdict
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Owner's decision (2026-12-10, ADR 0011): the RELEASE app refuses to open on a phone whose security chip
 * can't vouch for a locked bootloader and verified system (the usual signs of a rooted phone).
 * Debug builds only warn, because emulators can never pass and every automated test runs on them.
 * The check runs on every app start, never sends anything anywhere, and never deletes the vault.
 */
class IntegrityGate(private val checker: () -> IntegrityVerdict, val enforce: Boolean, private val scope: CoroutineScope) {
    sealed interface State {
        data object Checking : State
        data class Done(val verdict: IntegrityVerdict) : State
    }

    private val _state = MutableStateFlow<State>(State.Checking)
    val state: StateFlow<State> = _state.asStateFlow()

    fun check() {
        _state.value = State.Checking
        scope.launch(Dispatchers.Default) { _state.value = State.Done(checker()) }
    }

    companion object {
        fun forDevice(enforce: Boolean, scope: CoroutineScope) = IntegrityGate({ DeviceIntegrity().check() }, enforce, scope)
    }
}
