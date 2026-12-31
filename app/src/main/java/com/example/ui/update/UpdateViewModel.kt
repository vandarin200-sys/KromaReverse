package com.example.ui.update

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.update.UpdateChannel
import com.example.update.UpdateManager
import com.example.update.UpdateUiState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Thin ViewModel wrapper around the process-wide [UpdateManager]. */
class UpdateViewModel(application: Application) : AndroidViewModel(application) {
    private val manager = UpdateManager.getInstance(application)

    val state: StateFlow<UpdateUiState> = manager.state
    val channel: StateFlow<UpdateChannel> = manager.channel
    val currentVersionName: String get() = manager.config.currentVersionName

    private val _hiddenInBackground = MutableStateFlow(false)
    val hiddenInBackground: StateFlow<Boolean> = _hiddenInBackground.asStateFlow()

    private var lastStateClass: Any = manager.state.value::class

    init {
        viewModelScope.launch {
            manager.state.collect { current ->
                val kind = current::class
                if (kind != lastStateClass) {
                    lastStateClass = kind
                    // Re-surface the dialog automatically when a background download completes,
                    // needs install permission, fails, or returns to idle/available.
                    if (current !is UpdateUiState.Downloading &&
                        current !is UpdateUiState.Verifying &&
                        current !is UpdateUiState.Installing
                    ) {
                        _hiddenInBackground.value = false
                    }
                }
            }
        }
    }

    fun onAppOpened() = manager.onAppOpened()

    fun onHostResume() = manager.onHostResume()

    fun checkManually() {
        _hiddenInBackground.value = false
        manager.checkManually()
    }

    fun setChannel(channel: UpdateChannel) = manager.setChannel(channel)

    fun startDownload() {
        _hiddenInBackground.value = false
        manager.startDownload()
    }

    fun cancelDownload() {
        _hiddenInBackground.value = false
        manager.cancelDownload()
    }

    fun retry() {
        _hiddenInBackground.value = false
        manager.retry()
    }

    fun startInstall() = manager.startInstall()

    /** Hides the update dialog without cancelling an active background download/install. */
    fun hideForBackground() {
        _hiddenInBackground.value = true
    }

    fun dismiss() {
        _hiddenInBackground.value = false
        manager.dismiss()
    }

    fun openInstallPermissionSettings() = manager.openInstallPermissionSettings()
}
