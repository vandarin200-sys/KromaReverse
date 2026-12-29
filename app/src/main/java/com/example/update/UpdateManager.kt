package com.example.update

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import com.example.BuildConfig
import com.example.security.ApkSignatureInspector
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Coordinates the whole auto-update flow: startup/manual/periodic checks, resumable download
 * with progress and cancel, APK verification, and PackageInstaller hand-off.
 *
 * A [Mutex] per phase and a single download job guarantee that check/download/install work
 * never runs twice at the same time.
 */
class UpdateManager internal constructor(
    context: Context,
    val config: UpdateConfig,
    val preferences: UpdatePreferences,
    private val fetcher: UpdateMetadataFetcher,
    private val transport: UpdateTransport,
    private val embeddedPublicKeyBase64: String,
    private val appSignerKeyProvider: () -> String?,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
) {
    private val appContext = context.applicationContext
    private val inspector = ApkSignatureInspector(appContext)
    private val installer = UpdateInstaller(appContext, ioDispatcher)

    private val _state = MutableStateFlow<UpdateUiState>(UpdateUiState.Idle)
    val state: StateFlow<UpdateUiState> = _state.asStateFlow()

    private val _channel = MutableStateFlow(preferences.channel)
    val channel: StateFlow<UpdateChannel> = _channel.asStateFlow()

    private val checkMutex = Mutex()
    private val downloadMutex = Mutex()
    private var downloadJob: Job? = null
    private var eventsJob: Job? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private var started = false
    private var activeMetadata: UpdateMetadata? = null
    private var activeApkPath: String? = null

    /** Called once when the app UI opens: collects install results, detects a completed update, schedules WorkManager, and auto-checks. */
    fun onAppOpened() {
        if (started) return
        started = true
        eventsJob = scope.launch {
            UpdateInstallBus.events.collect { onInstallEvent(it) }
        }
        val completed = preferences.consumeCompletedUpdate(config.currentVersionCode, config.currentVersionName)
        if (completed != null) {
            cleanupDownloadedApks()
            _state.value = UpdateUiState.Completed(completed.versionName)
        }
        UpdateWorkScheduler.schedule(appContext)
        registerNetworkCallback()
        scope.launch {
            restorePendingUpdate()
            performCheck(manual = false)
        }
    }

    /** Runs a background update check as soon as an internet connection becomes available. */
    private fun registerNetworkCallback() {
        if (networkCallback != null) return
        try {
            val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
            val callback = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    scope.launch { checkForBackgroundNotification() }
                }
            }
            cm.registerDefaultNetworkCallback(callback)
            networkCallback = callback
        } catch (_: Throwable) {
            // Network callbacks are optional; WorkManager still checks in the background.
        }
    }

    /**
     * Used by the "Unduh" action on the update notification: checks the latest release and
     * makes it available for download without opening the app UI.
     * Returns true when an update is available and the download can start.
     */
    suspend fun checkAndStartDownloadFromNotification(): Boolean {
        if (!checkMutex.tryLock()) return false
        return try {
            when (val result = createChecker().check(preferences.channel)) {
                is UpdateCheckResult.Available -> {
                    val metadata = result.metadata
                    if (metadata.versionCode <= config.currentVersionCode) return false
                    preferences.lastCheckedAtMs = System.currentTimeMillis()
                    activeMetadata = metadata
                    _state.value = UpdateUiState.Available(metadata, config.currentVersionName, config.currentVersionCode)
                    true
                }
                else -> false
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        } finally {
            checkMutex.unlock()
        }
    }

    /** Called when the host returns to the foreground (e.g. back from the "install unknown apps" screen). */
    fun onHostResume() {
        val current = _state.value
        if (current is UpdateUiState.NeedInstallPermission && installer.canRequestPackageInstalls()) {
            startInstall()
            return
        }
        if (current is UpdateUiState.Idle || current is UpdateUiState.Available) {
            scope.launch { restorePendingUpdate() }
        }
    }

    /**
     * Restores a verified download that was saved before the process died or when the app went
     * to the background. Prevents downloading the same APK again after granting install permission.
     */
    private suspend fun restorePendingUpdate() {
        val current = _state.value
        if (current is UpdateUiState.Downloading || current is UpdateUiState.Verifying ||
            current is UpdateUiState.Installing || current is UpdateUiState.ReadyToInstall ||
            current is UpdateUiState.NeedInstallPermission
        ) return
        val metadata = preferences.pendingMetadata ?: return
        if (metadata.versionCode <= config.currentVersionCode) {
            preferences.pendingApkPath?.let { runCatching { File(it).delete() } }
            preferences.clearPendingUpdate()
            cleanupDownloadedApks()
            return
        }
        if (preferences.skippedVersionCode == metadata.versionCode) return
        val apk = resolvePendingApk(metadata) ?: return
        val reason = withContext(ioDispatcher) { validateApkForInstall(metadata, apk) }
        if (reason != null) {
            runCatching { apk.delete() }
            preferences.clearPendingUpdate()
            return
        }
        val state = if (installer.canRequestPackageInstalls()) {
            UpdateUiState.ReadyToInstall(metadata, apk.absolutePath)
        } else {
            UpdateUiState.NeedInstallPermission(metadata, apk.absolutePath)
        }
        activeMetadata = metadata
        activeApkPath = apk.absolutePath
        _state.value = state
    }

    /** Returns an existing APK file for [metadata] that matches its size, or null. */
    private fun resolvePendingApk(metadata: UpdateMetadata): File? {
        val candidates = listOfNotNull(
            preferences.pendingApkPath?.let { File(it) },
            activeApkPath?.let { File(it) },
            File(File(appContext.filesDir, "updates"), "kroma-${metadata.versionCode}.apk"),
        )
        return candidates.firstOrNull { file ->
            file.isFile && file.length() > 0L &&
                (metadata.apkSize <= 0L || file.length() == metadata.apkSize)
        }
    }

    fun checkManually() {
        scope.launch { performCheck(manual = true) }
    }

    fun setChannel(value: UpdateChannel) {
        preferences.channel = value
        _channel.value = value
        val current = _state.value
        if (current is UpdateUiState.Available && !value.accepts(current.metadata.releaseType)) {
            _state.value = UpdateUiState.Idle
        }
    }

    fun startDownload() {
        val metadata = (_state.value as? UpdateUiState.Available)?.metadata ?: return
        startDownloadFor(metadata)
    }

    fun cancelDownload() {
        val job = downloadJob ?: return
        if (job.isActive) job.cancel()
    }

    fun retry() {
        val error = _state.value as? UpdateUiState.Error ?: return
        val metadata = error.metadata
        if (metadata == null) {
            if (error.retryable) checkManually()
            return
        }
        val apk = resolvePendingApk(metadata) ?: activeApkPath?.let { File(it) }
        if (apk != null && apk.isFile) {
            val reason = validateApkForInstall(metadata, apk)
            if (reason == null) {
                preferences.pendingMetadata = metadata
                preferences.pendingApkPath = apk.absolutePath
                activeMetadata = metadata
                activeApkPath = apk.absolutePath
                _state.value = if (installer.canRequestPackageInstalls()) {
                    UpdateUiState.ReadyToInstall(metadata, apk.absolutePath)
                } else {
                    UpdateUiState.NeedInstallPermission(metadata, apk.absolutePath)
                }
                startInstall()
                return
            }
        }
        startDownloadFor(metadata)
    }

    fun startInstall() {
        val current = _state.value
        val metadata: UpdateMetadata
        val apkPath: String
        when (current) {
            is UpdateUiState.ReadyToInstall -> {
                metadata = current.metadata
                apkPath = current.apkPath
            }

            is UpdateUiState.NeedInstallPermission -> {
                metadata = current.metadata
                apkPath = current.apkPath
            }

            else -> return
        }
        scope.launch {
            when (val result = installer.install(metadata, File(apkPath))) {
                InstallStartResult.Started -> _state.value = UpdateUiState.Installing(metadata)
                InstallStartResult.NeedsPermission -> _state.value = UpdateUiState.NeedInstallPermission(metadata, apkPath)
                is InstallStartResult.Rejected -> _state.value = UpdateUiState.Error(
                    result.reason,
                    retryable = true,
                    metadata = metadata
                )
            }
        }
    }

    fun openInstallPermissionSettings() {
        installer.openInstallPermissionSettings()
    }

    fun dismiss() {
        when (val current = _state.value) {
            is UpdateUiState.Available -> {
                if (current.metadata.mandatory) return
                preferences.skippedVersionCode = current.metadata.versionCode
                _state.value = UpdateUiState.Idle
            }

            is UpdateUiState.ReadyToInstall -> {
                if (current.metadata.mandatory) return
                preferences.skippedVersionCode = current.metadata.versionCode
                preferences.pendingApkPath?.let { runCatching { File(it).delete() } }
                preferences.clearPendingUpdate()
                _state.value = UpdateUiState.Idle
            }

            is UpdateUiState.NeedInstallPermission -> {
                _state.value = UpdateUiState.ReadyToInstall(current.metadata, current.apkPath)
            }

            is UpdateUiState.Error, is UpdateUiState.Completed, is UpdateUiState.UpToDate -> {
                _state.value = UpdateUiState.Idle
            }

            else -> Unit
        }
    }

    /** Periodic background check (WorkManager). Returns false when a retryable failure happened. */
    suspend fun checkForBackgroundNotification(): Boolean {
        if (!checkMutex.tryLock()) return true
        return try {
            val checker = createChecker()
            when (val result = checker.check(preferences.channel)) {
                is UpdateCheckResult.Available -> {
                    val metadata = result.metadata
                    preferences.lastCheckedAtMs = System.currentTimeMillis()
                    if (metadata.versionCode > preferences.lastNotifiedVersionCode &&
                        preferences.skippedVersionCode != metadata.versionCode
                    ) {
                        if (UpdateNotifier.notifyUpdateAvailable(appContext, metadata.version)) {
                            preferences.lastNotifiedVersionCode = metadata.versionCode
                        }
                    }
                    true
                }

                is UpdateCheckResult.UpToDate -> {
                    preferences.lastCheckedAtMs = System.currentTimeMillis()
                    true
                }

                is UpdateCheckResult.Failed -> !result.retryable
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        } finally {
            checkMutex.unlock()
        }
    }

    private fun createChecker(): UpdateChecker = UpdateChecker(
        config = config,
        fetcher = fetcher,
        embeddedPublicKeyBase64 = embeddedPublicKeyBase64,
        appSignerKeyProvider = appSignerKeyProvider,
        ioDispatcher = ioDispatcher,
    )

    private fun canStartCheck(current: UpdateUiState): Boolean = when (current) {
        is UpdateUiState.Checking,
        is UpdateUiState.Downloading,
        is UpdateUiState.Verifying,
        is UpdateUiState.ReadyToInstall,
        is UpdateUiState.NeedInstallPermission,
        is UpdateUiState.Installing,
        -> false

        else -> true
    }

    private suspend fun performCheck(manual: Boolean) {
        val current = _state.value
        if (!manual && current !is UpdateUiState.Idle && current !is UpdateUiState.Completed) return
        if (manual && !canStartCheck(current)) return
        if (!checkMutex.tryLock()) return
        try {
            if (manual) _state.value = UpdateUiState.Checking
            when (val result = createChecker().check(preferences.channel)) {
                is UpdateCheckResult.Available -> {
                    preferences.lastCheckedAtMs = System.currentTimeMillis()
                    val metadata = result.metadata
                    if (!manual && preferences.skippedVersionCode == metadata.versionCode) {
                        _state.value = UpdateUiState.Idle
                    } else {
                        _state.value = UpdateUiState.Available(metadata, config.currentVersionName, config.currentVersionCode)
                    }
                }

                is UpdateCheckResult.UpToDate -> {
                    preferences.lastCheckedAtMs = System.currentTimeMillis()
                    _state.value = if (manual) {
                        UpdateUiState.UpToDate(config.currentVersionName, result.note)
                    } else {
                        UpdateUiState.Idle
                    }
                }

                is UpdateCheckResult.Failed -> {
                    _state.value = if (manual) {
                        UpdateUiState.Error(result.message, result.retryable)
                    } else {
                        UpdateUiState.Idle
                    }
                }
            }
        } catch (e: CancellationException) {
            if (manual) _state.value = UpdateUiState.Idle
            throw e
        } catch (e: Exception) {
            if (manual) {
                val detail = e.message?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName.ifBlank { "kesalahan tidak dikenal" }
                _state.value = UpdateUiState.Error(
                    "Gagal memeriksa pembaruan: $detail.",
                    retryable = true
                )
            }
        } finally {
            checkMutex.unlock()
        }
    }

    private fun startDownloadFor(metadata: UpdateMetadata) {
        if (!downloadMutex.tryLock()) return
        downloadJob = scope.launch {
            try {
                activeMetadata = metadata
                val target = File(File(appContext.filesDir, "updates"), "kroma-${metadata.versionCode}.apk")
                activeApkPath = target.absolutePath

                // Reuse an APK that was already downloaded and verified (e.g. after returning
                // from the install permission screen or after the app was restarted).
                val existing = resolvePendingApk(metadata)
                if (existing != null) {
                    val existingReason = withContext(ioDispatcher) { validateApkForInstall(metadata, existing) }
                    if (existingReason == null) {
                        val state = if (installer.canRequestPackageInstalls()) {
                            UpdateUiState.ReadyToInstall(metadata, existing.absolutePath)
                        } else {
                            UpdateUiState.NeedInstallPermission(metadata, existing.absolutePath)
                        }
                        preferences.pendingMetadata = metadata
                        preferences.pendingApkPath = existing.absolutePath
                        activeApkPath = existing.absolutePath
                        _state.value = state
                        return@launch
                    }
                }

                _state.value = UpdateUiState.Downloading(metadata, UpdateDownloadProgress(0, metadata.apkSize, 0))
                val downloader = UpdateDownloader(
                    transport = transport,
                    verifyFile = { file, sha, size -> NativeUpdateCore.verifyFile(file, sha, size) },
                    freeBytes = { path -> NativeUpdateHelper.availableBytes(path) },
                    apkContainerCheck = { file -> NativeUpdateHelper.looksLikeApk(file) },
                    ioDispatcher = ioDispatcher,
                )
                val result = withContext(ioDispatcher) {
                    downloader.download(metadata, target) { progress ->
                        val cur = _state.value
                        if (cur is UpdateUiState.Downloading) {
                            _state.value = cur.copy(progress = progress)
                        }
                    }
                }
                when (result) {
                    is DownloadResult.Failed -> {
                        _state.value = UpdateUiState.Error(result.message, result.retryable, metadata = metadata)
                    }

                    is DownloadResult.Success -> {
                        _state.value = UpdateUiState.Verifying(metadata)
                        withContext(ioDispatcher) { verifyDownloadedApk(metadata, result.file) }
                    }
                }
            } catch (e: CancellationException) {
                val cur = _state.value
                if (cur is UpdateUiState.Downloading || cur is UpdateUiState.Verifying) {
                    _state.value = UpdateUiState.Available(metadata, config.currentVersionName, config.currentVersionCode)
                }
                throw e
            } catch (e: Exception) {
                val detail = e.message?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName.ifBlank { "kesalahan tidak dikenal" }
                _state.value = UpdateUiState.Error(
                    "Unduhan gagal: $detail.",
                    retryable = true,
                    metadata = metadata
                )
            } finally {
                downloadMutex.unlock()
            }
        }
    }

    private fun verifyDownloadedApk(metadata: UpdateMetadata, apkFile: File) {
        val reason = validateApkForInstall(metadata, apkFile)
        if (reason != null) {
            runCatching { apkFile.delete() }
            preferences.clearPendingUpdate()
            _state.value = UpdateUiState.Error(reason, retryable = true, metadata = metadata)
            return
        }
        activeMetadata = metadata
        activeApkPath = apkFile.absolutePath
        preferences.pendingMetadata = metadata
        preferences.pendingApkPath = apkFile.absolutePath
        _state.value = UpdateUiState.ReadyToInstall(metadata, apkFile.absolutePath)
    }

    /** Returns a rejection reason, or null when the APK is safe to hand to the PackageInstaller. */
    private fun validateApkForInstall(metadata: UpdateMetadata, apkFile: File): String? {
        if (!apkFile.isFile || apkFile.length() <= 0L) return "File APK tidak ditemukan."
        if (!NativeUpdateCore.verifyFile(apkFile, metadata.sha256, metadata.apkSize)) {
            return "SHA-256 APK tidak cocok. Silakan unduh ulang pembaruan."
        }
        if (!NativeUpdateHelper.looksLikeApk(apkFile)) return "File APK rusak atau bukan paket Android yang valid."
        val inspection = inspector.inspectApk(apkFile) ?: return "APK tidak dapat dibaca oleh sistem."
        if (inspection.packageName != appContext.packageName || inspection.packageName != metadata.packageName) {
            return "Nama paket APK tidak cocok dengan aplikasi ini."
        }
        val installed = installer.installedVersionCode()
        if (inspection.versionCode <= installed) {
            return "APK bukan versi yang lebih baru dari aplikasi terpasang (perlindungan downgrade)."
        }
        if (inspection.versionCode.toInt() != metadata.versionCode) {
            return "Versi APK tidak cocok dengan metadata pembaruan."
        }
        if (!inspector.isSameSigner(inspection.signerDigests)) {
            return "Tanda tangan APK tidak cocok dengan aplikasi terpasang."
        }
        return null
    }

    /** Deletes APK files left in app-private update storage after a successful update. */
    private fun cleanupDownloadedApks() {
        runCatching {
            File(appContext.filesDir, "updates").listFiles()?.forEach { it.delete() }
        }
    }

    private fun onInstallEvent(event: UpdateInstallBus.Event) {
        val metadata = activeMetadata
        when (event) {
            is UpdateInstallBus.Event.UserActionRequired -> Unit
            is UpdateInstallBus.Event.Succeeded -> {
                preferences.skippedVersionCode = 0
                preferences.lastNotifiedVersionCode = 0
                activeApkPath?.let { runCatching { File(it).delete() } }
                activeApkPath = null
                cleanupDownloadedApks()
                preferences.clearPendingUpdate()
                _state.value = UpdateUiState.Completed(metadata?.version ?: config.currentVersionName)
            }

            is UpdateInstallBus.Event.Failed -> {
                _state.value = UpdateUiState.Error(
                    "Instalasi gagal: ${event.message}",
                    retryable = true,
                    metadata = metadata
                )
            }
        }
    }

    companion object {
        @Volatile
        private var instance: UpdateManager? = null

        fun getInstance(context: Context): UpdateManager {
            return instance ?: synchronized(this) {
                instance ?: createDefault(context.applicationContext).also { instance = it }
            }
        }

        private fun createDefault(appContext: Context): UpdateManager {
            val config = UpdateConfig(
                repoOwner = BuildConfig.UPDATE_REPO_OWNER,
                repoName = BuildConfig.UPDATE_REPO_NAME,
                packageName = appContext.packageName,
                currentVersionName = BuildConfig.VERSION_NAME,
                currentVersionCode = BuildConfig.VERSION_CODE,
            )
            val inspector = ApkSignatureInspector(appContext)
            val userAgent = "KromaReverse-Updater/${BuildConfig.VERSION_NAME}"
            return UpdateManager(
                context = appContext,
                config = config,
                preferences = UpdatePreferences(appContext),
                fetcher = UpdateHttpClient(transport = HttpUrlConnectionTransport(userAgent = userAgent)),
                transport = HttpUrlConnectionTransport(userAgent = userAgent),
                embeddedPublicKeyBase64 = BuildConfig.UPDATE_PUBLIC_KEY_BASE64,
                appSignerKeyProvider = { inspector.installedPublicKeyBase64() },
            )
        }
    }
}
