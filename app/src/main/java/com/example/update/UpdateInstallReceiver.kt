package com.example.update

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/** In-process event bus for PackageInstaller session status callbacks. */
object UpdateInstallBus {
    sealed class Event {
        data class UserActionRequired(val packageName: String?) : Event()

        data class Failed(val message: String) : Event()

        data object Succeeded : Event()
    }

    private val _events = MutableSharedFlow<Event>(extraBufferCapacity = 8)
    val events: SharedFlow<Event> = _events.asSharedFlow()

    fun emit(event: Event) {
        _events.tryEmit(event)
    }
}

/**
 * Receives PackageInstaller session status. On `STATUS_PENDING_USER_ACTION` it opens the
 * Android confirmation dialog (the app is in the foreground when the user taps Install).
 */
class UpdateInstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_INSTALL_STATUS) return
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirmIntent = if (Build.VERSION.SDK_INT >= 33) {
                    intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_INTENT) as? Intent
                }
                if (confirmIntent == null) {
                    UpdateInstallBus.emit(UpdateInstallBus.Event.Failed("Konfirmasi instalasi Android tidak tersedia."))
                    return
                }
                UpdateInstallBus.emit(UpdateInstallBus.Event.UserActionRequired(confirmIntent.data?.schemeSpecificPart))
                try {
                    context.startActivity(confirmIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                } catch (_: Exception) {
                    UpdateInstallBus.emit(UpdateInstallBus.Event.Failed("Tidak dapat membuka dialog konfirmasi instalasi Android."))
                }
            }

            PackageInstaller.STATUS_SUCCESS -> UpdateInstallBus.emit(UpdateInstallBus.Event.Succeeded)

            else -> {
                val message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
                    ?.takeIf { it.isNotBlank() }
                UpdateInstallBus.emit(
                    UpdateInstallBus.Event.Failed(
                        message ?: "Instalasi dibatalkan atau gagal (kode $status)."
                    )
                )
            }
        }
    }

    companion object {
        const val ACTION_INSTALL_STATUS = "com.example.update.INSTALL_STATUS"
    }
}
