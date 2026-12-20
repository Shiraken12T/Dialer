package dev.shiraken.aura

import android.app.Application
import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import dev.shiraken.aura.core.perf.PerformanceProfile
import dev.shiraken.aura.data.BlockedRepository
import dev.shiraken.aura.data.CallLogRepository
import dev.shiraken.aura.data.ContactsRepository
import dev.shiraken.aura.data.SettingsRepository

/** Manual dependency container: tiny app, no DI framework or reflection at startup. */
class AppContainer(context: Context) {
    val contacts = ContactsRepository(context)
    val callLog = CallLogRepository(context)
    val settings = SettingsRepository(context)
    val blocked = BlockedRepository(context)
    val performance: PerformanceProfile by lazy { PerformanceProfile.detect(context) }
}

class AuraApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        dev.shiraken.aura.data.DemoData.init(this)
        dev.shiraken.aura.data.ContactMeta.init(this)
        dev.shiraken.aura.data.CallPhotos.init(this)
        dev.shiraken.aura.data.CallReminders.init(this)
        dev.shiraken.aura.data.SpamList.init(this)
        dev.shiraken.aura.telecom.CallSurfaces.start(this)
        dev.shiraken.aura.update.Updater.checkInBackground(this)
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            runCatching { dev.shiraken.aura.data.ContactBackup.autoBackup(this@AuraApp) }
        }
    }
}

val Context.container: AppContainer get() = (applicationContext as AuraApp).container

object BuildConfigCompat {
    fun versionName(context: Context): String =
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "1.0"
}
