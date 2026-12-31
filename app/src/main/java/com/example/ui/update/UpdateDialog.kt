package com.example.ui.update

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.ui.theme.AccentCoral
import com.example.ui.theme.AccentSage
import com.example.ui.theme.AccentSageSoft
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.InkSecondary
import com.example.ui.theme.NumericReadoutStyle
import com.example.ui.theme.StudioBackdrop
import com.example.ui.theme.StudioCard
import com.example.ui.theme.StudioCardElevated
import com.example.ui.theme.StudioDivider
import com.example.ui.theme.StudioSheet
import com.example.update.UpdateDownloadProgress
import com.example.update.UpdateMetadata
import com.example.update.UpdateUiState
import java.util.Locale

/** True for every state that should present the update dialog. */
fun UpdateUiState.showsDialog(): Boolean = this !is UpdateUiState.Idle

@Composable
fun UpdateDialog(
    state: UpdateUiState,
    appName: String,
    currentVersionName: String,
    onUpdateNow: () -> Unit,
    onLater: () -> Unit,
    onCancelDownload: () -> Unit,
    onRetry: () -> Unit,
    onInstall: () -> Unit,
    onOpenInstallSettings: () -> Unit,
    onDismiss: () -> Unit,
    onCheckAgain: () -> Unit,
    onHideToBackground: () -> Unit = onDismiss,
) {
    if (!state.showsDialog()) return
    val mandatory = when (state) {
        is UpdateUiState.Available -> state.metadata.mandatory
        is UpdateUiState.ReadyToInstall -> state.metadata.mandatory
        else -> false
    }
    val canHideToBackground = when (state) {
        is UpdateUiState.Downloading,
        is UpdateUiState.Verifying,
        is UpdateUiState.Installing,
        -> true

        else -> false
    }
    val canDismiss = when (state) {
        is UpdateUiState.Available, is UpdateUiState.ReadyToInstall -> !mandatory
        is UpdateUiState.Downloading,
        is UpdateUiState.Verifying,
        is UpdateUiState.Installing,
        -> false

        else -> true
    }
    val allowClose = canDismiss || canHideToBackground
    val closeAction: () -> Unit = if (canHideToBackground) onHideToBackground else onDismiss

    Dialog(
        onDismissRequest = { if (allowClose) closeAction() },
        properties = DialogProperties(
            dismissOnBackPress = allowClose,
            dismissOnClickOutside = allowClose,
            usePlatformDefaultWidth = false
        )
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .widthIn(max = 380.dp)
                .testTag("update_dialog"),
            shape = RoundedCornerShape(14.dp),
            color = StudioSheet,
            border = BorderStroke(1.dp, StudioDivider),
            tonalElevation = 0.dp
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Restrained left-aligned header with explicit Close button
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 18.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = titleFor(state),
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontSize = 15.5.sp,
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = InkPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (allowClose) {
                        IconButton(
                            onClick = closeAction,
                            modifier = Modifier.testTag("update_dialog_close")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Tutup",
                                tint = InkSecondary,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    } else {
                        Spacer(Modifier.height(48.dp))
                    }
                }

                HorizontalDivider(color = StudioDivider)

                // Key transition by state kind only so live progress updates never cross-fade/ghost text.
                AnimatedContent(
                    targetState = state::class,
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "update_dialog_stage"
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        when (state) {
                            is UpdateUiState.Available -> AvailableContent(state.metadata, appName, currentVersionName)
                            is UpdateUiState.Checking -> CheckingContent()
                            is UpdateUiState.Downloading -> DownloadingContent(state.progress)
                            is UpdateUiState.Verifying -> VerifyingContent()
                            is UpdateUiState.ReadyToInstall -> ReadyContent(state.metadata)
                            is UpdateUiState.NeedInstallPermission -> PermissionContent()
                            is UpdateUiState.Installing -> InstallingContent()
                            is UpdateUiState.Completed -> CompletedContent(state.versionName)
                            is UpdateUiState.UpToDate -> UpToDateContent(state.currentVersionName)
                            is UpdateUiState.Error -> ErrorContent(state.message)
                            else -> Unit
                        }
                    }
                }

                val hasActions = when (state) {
                    is UpdateUiState.Checking,
                    is UpdateUiState.Verifying,
                    is UpdateUiState.Installing -> false
                    else -> true
                }
                if (hasActions) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 14.dp, end = 14.dp, bottom = 14.dp, top = 2.dp),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        UpdateActions(
                            state = state,
                            onUpdateNow = onUpdateNow,
                            onLater = onLater,
                            onCancelDownload = onCancelDownload,
                            onRetry = onRetry,
                            onInstall = onInstall,
                            onOpenInstallSettings = onOpenInstallSettings,
                            onDismiss = onDismiss,
                            onCheckAgain = onCheckAgain
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun UpdateActions(
    state: UpdateUiState,
    onUpdateNow: () -> Unit,
    onLater: () -> Unit,
    onCancelDownload: () -> Unit,
    onRetry: () -> Unit,
    onInstall: () -> Unit,
    onOpenInstallSettings: () -> Unit,
    onDismiss: () -> Unit,
    onCheckAgain: () -> Unit,
) {
    when (state) {
        is UpdateUiState.Available -> {
            if (!state.metadata.mandatory) {
                SecondaryTextAction("Nanti", onLater, "update_later_btn")
                Spacer(Modifier.width(6.dp))
            }
            PrimaryGreenAction("Perbarui", onUpdateNow, "update_now_btn")
        }

        is UpdateUiState.Downloading -> {
            SecondaryTextAction("Batalkan", onCancelDownload, "update_cancel_btn")
        }

        is UpdateUiState.ReadyToInstall -> {
            if (!state.metadata.mandatory) {
                SecondaryTextAction("Nanti", onDismiss, "update_later_btn")
                Spacer(Modifier.width(6.dp))
            }
            PrimaryGreenAction("Pasang", onInstall, "update_install_btn")
        }

        is UpdateUiState.NeedInstallPermission -> {
            SecondaryTextAction("Batal", onDismiss, "update_cancel_btn")
            Spacer(Modifier.width(6.dp))
            PrimaryGreenAction("Buka Pengaturan", onOpenInstallSettings, "update_permission_btn")
        }

        is UpdateUiState.Completed, is UpdateUiState.UpToDate -> {
            SecondaryTextAction("Tutup", onDismiss, "update_done_btn")
        }

        is UpdateUiState.Error -> {
            if (state.metadata != null && state.retryable) {
                SecondaryTextAction("Tutup", onDismiss, "update_error_close_btn")
                Spacer(Modifier.width(6.dp))
                PrimaryGreenAction("Coba Lagi", onRetry, "update_retry_btn")
            } else if (state.metadata == null && state.retryable) {
                SecondaryTextAction("Tutup", onDismiss, "update_error_close_btn")
                Spacer(Modifier.width(6.dp))
                PrimaryGreenAction("Periksa Lagi", onCheckAgain, "update_recheck_btn")
            } else {
                SecondaryTextAction("Tutup", onDismiss, "update_error_close_btn")
            }
        }

        else -> Unit
    }
}

@Composable
private fun PrimaryGreenAction(label: String, onClick: () -> Unit, testTag: String) {
    Button(
        onClick = onClick,
        shape = RoundedCornerShape(9.dp),
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 0.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = AccentSage,
            contentColor = StudioBackdrop
        ),
        modifier = Modifier.height(40.dp).testTag(testTag)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge.copy(
                fontSize = 13.5.sp,
                fontWeight = FontWeight.SemiBold
            ),
            maxLines = 1
        )
    }
}

@Composable
private fun SecondaryTextAction(label: String, onClick: () -> Unit, testTag: String) {
    TextButton(
        onClick = onClick,
        shape = RoundedCornerShape(9.dp),
        modifier = Modifier.height(40.dp).testTag(testTag)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge.copy(
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Medium
            ),
            color = InkSecondary,
            maxLines = 1
        )
    }
}

private fun titleFor(state: UpdateUiState): String = when (state) {
    is UpdateUiState.Available -> "Pembaruan Tersedia"
    is UpdateUiState.Checking -> "Memeriksa Pembaruan"
    is UpdateUiState.Downloading -> "Mengunduh Pembaruan"
    is UpdateUiState.Verifying -> "Memverifikasi"
    is UpdateUiState.ReadyToInstall -> "Siap Dipasang"
    is UpdateUiState.NeedInstallPermission -> "Izin Pemasangan"
    is UpdateUiState.Installing -> "Memasang Pembaruan"
    is UpdateUiState.Completed -> "Pembaruan Selesai"
    is UpdateUiState.UpToDate -> "Sudah Terbaru"
    is UpdateUiState.Error -> "Pembaruan Gagal"
    else -> ""
}

@Composable
private fun AvailableContent(
    metadata: UpdateMetadata,
    appName: String,
    currentVersionName: String
) {
    val cleanNotes = remember(metadata.releaseNotes) { cleanReleaseNotes(metadata.releaseNotes) }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = appName,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = InkPrimary
            )
            if (metadata.mandatory) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(AccentSageSoft)
                        .padding(horizontal = 7.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = "Wajib",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = AccentSage
                    )
                }
            }
        }

        // Compact single-line version diff instead of redundant key-value table
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = "v$currentVersionName",
                style = NumericReadoutStyle.copy(fontSize = 12.5.sp),
                color = InkMuted
            )
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                contentDescription = null,
                tint = InkMuted,
                modifier = Modifier.size(13.dp)
            )
            Text(
                text = "v${metadata.version}",
                style = NumericReadoutStyle.copy(fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold),
                color = AccentSage
            )
            if (metadata.releaseType.wireName.equals("beta", ignoreCase = true)) {
                Text("· Beta", style = MaterialTheme.typography.labelSmall, color = InkMuted)
            }
            if (metadata.publishedAt.isNotBlank()) {
                Text("· ${metadata.publishedAt}", style = MaterialTheme.typography.labelSmall, color = InkMuted)
            }
        }
    }

    if (cleanNotes.isNotEmpty()) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = "Perubahan",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium
                ),
                color = InkSecondary
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 172.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(StudioCard)
                    .border(1.dp, StudioDivider, RoundedCornerShape(10.dp))
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                cleanNotes.forEach { line ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Text(
                            text = "•",
                            style = MaterialTheme.typography.bodySmall,
                            color = AccentSage
                        )
                        Text(
                            text = line,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontSize = 12.5.sp,
                                lineHeight = 17.sp
                            ),
                            color = InkPrimary,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CheckingContent() {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        CircularProgressIndicator(
            modifier = Modifier.size(18.dp),
            color = AccentSage,
            strokeWidth = 2.dp
        )
        Text(
            text = "Memeriksa pembaruan…",
            style = MaterialTheme.typography.bodySmall,
            color = InkSecondary
        )
    }
}

@Composable
private fun DownloadingContent(progress: UpdateDownloadProgress) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        LinearProgressIndicator(
            progress = { progress.fraction.coerceIn(0f, 1f) },
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(50)),
            color = AccentSage,
            trackColor = StudioCardElevated
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "${progress.percent}%",
                style = NumericReadoutStyle.copy(fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold),
                color = InkPrimary
            )
            Text(
                text = if (progress.totalBytes > 0) {
                    "${formatBytes(progress.downloadedBytes)} / ${formatBytes(progress.totalBytes)}"
                } else {
                    formatBytes(progress.downloadedBytes)
                },
                style = NumericReadoutStyle.copy(fontSize = 12.sp),
                color = InkSecondary
            )
        }
        if (progress.bytesPerSecond > 0L) {
            Text(
                text = "${formatBytes(progress.bytesPerSecond)}/dtk",
                style = NumericReadoutStyle.copy(fontSize = 11.5.sp),
                color = AccentSage
            )
        }
    }
}

@Composable
private fun VerifyingContent() {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        CircularProgressIndicator(
            modifier = Modifier.size(18.dp),
            color = AccentSage,
            strokeWidth = 2.dp
        )
        Text(
            text = "Memverifikasi paket…",
            style = MaterialTheme.typography.bodySmall,
            color = InkSecondary
        )
    }
}

@Composable
private fun ReadyContent(metadata: UpdateMetadata) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = Icons.Rounded.CheckCircleOutline,
            contentDescription = null,
            tint = AccentSage,
            modifier = Modifier.size(20.dp)
        )
        Text(
            text = "Versi ${metadata.version} siap dipasang.",
            style = MaterialTheme.typography.bodyMedium,
            color = InkPrimary
        )
    }
}

@Composable
private fun PermissionContent() {
    Text(
        text = "Izinkan pemasangan aplikasi dari sumber ini untuk melanjutkan.",
        style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
        color = InkSecondary
    )
}

@Composable
private fun InstallingContent() {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        CircularProgressIndicator(
            modifier = Modifier.size(18.dp),
            color = AccentSage,
            strokeWidth = 2.dp
        )
        Text(
            text = "Konfirmasi pemasangan di dialog sistem.",
            style = MaterialTheme.typography.bodySmall,
            color = InkSecondary
        )
    }
}

@Composable
private fun CompletedContent(versionName: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = Icons.Rounded.CheckCircleOutline,
            contentDescription = null,
            tint = AccentSage,
            modifier = Modifier.size(20.dp)
        )
        Text(
            text = "Berhasil diperbarui ke v$versionName.",
            style = MaterialTheme.typography.bodyMedium,
            color = InkPrimary
        )
    }
}

@Composable
private fun UpToDateContent(currentVersionName: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = Icons.Rounded.CheckCircleOutline,
            contentDescription = null,
            tint = AccentSage,
            modifier = Modifier.size(20.dp)
        )
        Text(
            text = "Versi v$currentVersionName adalah yang terbaru.",
            style = MaterialTheme.typography.bodySmall,
            color = InkSecondary
        )
    }
}

@Composable
private fun ErrorContent(message: String) {
    Row(
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = Icons.Rounded.ErrorOutline,
            contentDescription = null,
            tint = AccentCoral,
            modifier = Modifier.size(18.dp).padding(top = 1.dp)
        )
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
            color = InkSecondary
        )
    }
}

/**
 * Strips raw GitHub markdown headers, horizontal rules, commit hashes, and technical scope
 * prefixes so release notes read like concise, user-facing changelog bullets.
 */
private fun cleanReleaseNotes(raw: String): List<String> {
    if (raw.isBlank()) return emptyList()
    val hashSuffix = Regex("\\s*\\([0-9a-fA-F]{6,10}\\)\\s*$")
    val bulletPrefix = Regex("^[-*•]\\s*")
    val scopePrefix = Regex("^(ui|fix|feat|text|brush|chore|refactor|perf|docs)\\s*:\\s*", RegexOption.IGNORE_CASE)
    return raw.lineSequence()
        .map { it.trim() }
        .filter { line ->
            line.isNotEmpty() &&
                !line.startsWith("#") &&
                !line.matches(Regex("^[-*_]{3,}$"))
        }
        .map { line ->
            line.replace(bulletPrefix, "")
                .replace(hashSuffix, "")
                .replace(scopePrefix, "")
                .trim()
        }
        .filter { it.isNotEmpty() }
        .map { item -> item.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else it.toString() } }
        .toList()
}

private fun formatBytes(bytes: Long): String {
    if (bytes < 0) return "-"
    if (bytes < 1024) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
    val mb = kb / 1024.0
    return String.format(Locale.US, "%.2f MB", mb)
}
