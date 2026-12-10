package app.projectvault.android

import android.app.Application
import app.projectvault.android.data.AccountRepository
import app.projectvault.android.data.InMemoryAccountRepository

/** Manual dependency injection (ADR 0003): every shared object is created here, once. */
class AppContainer {
    val accounts: AccountRepository = InMemoryAccountRepository()
    /** The device clock (spec §5: no network time). A function so tests can supply a fixed time. */
    val clock: () -> Long = { System.currentTimeMillis() / 1000 }
}

class ProjectVaultApplication : Application() {
    val container: AppContainer by lazy { AppContainer() }
}
