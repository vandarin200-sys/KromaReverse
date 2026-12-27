package com.example.ui.update

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import com.example.update.UpdateChannel
import com.example.update.UpdateManager
import com.example.update.UpdateUiState
import kotlinx.coroutines.flow.StateFlow

/** Thin ViewModel wrapper around the process-wide [UpdateManager]. */
class UpdateViewModel(application: Application) : AndroidViewModel(application) {
    private val manager = UpdateManager.getInstance(application)

    val state: StateFlow<UpdateUiState> = manager.state
    val channel: StateFlow<UpdateChannel> = manager.channel
    val currentVersionName: String get() = manager.config.currentVersionName

    fun onAppOpened() = manager.onAppOpened()

    fun onHostResume() = manager.onHostResume()

    fun checkManually() = manager.checkManually()

    fun setChannel(channel: UpdateChannel) = manager.setChannel(channel)

    fun startDownload() = manager.startDownload()

    fun cancelDownload() = manager.cancelDownload()

    fun retry() = manager.retry()

    fun startInstall() = manager.startInstall()

    fun dismiss() = manager.dismiss()

    fun openInstallPermissionSettings() = manager.openInstallPermissionSettings()
}
