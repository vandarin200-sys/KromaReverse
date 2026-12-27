package com.example.ui.update

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ui.theme.AccentCoral
import com.example.ui.theme.AccentCoralSoft
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.InkSecondary
import com.example.ui.theme.StudioCard
import com.example.ui.theme.StudioCardElevated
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
) {
    if (!state.showsDialog()) return
    val mandatory = when (state) {
        is UpdateUiState.Available -> state.metadata.mandatory
        is UpdateUiState.ReadyToInstall -> state.metadata.mandatory
        else -> false
    }
    val canDismiss = when (state) {
        is UpdateUiState.Available, is UpdateUiState.ReadyToInstall -> !mandatory
        is UpdateUiState.Checking,
        is UpdateUiState.Downloading,
        is UpdateUiState.Verifying,
        is UpdateUiState.Installing,
        -> false

        else -> true
    }
    val header = headerFor(state)

    AlertDialog(
        onDismissRequest = { if (canDismiss) onDismiss() },
        containerColor = StudioSheet,
        shape = RoundedCornerShape(20.dp),
        icon = {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(AccentCoralSoft),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = header.second,
                    contentDescription = null,
                    tint = AccentCoral,
                    modifier = Modifier.size(22.dp)
                )
            }
        },
        title = {
            Text(
                text = header.first,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = InkPrimary
            )
        },
        text = {
            AnimatedContent(
                targetState = state,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "update_dialog_content"
            ) { current ->
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    when (current) {
                        is UpdateUiState.Available -> AvailableContent(current, appName, currentVersionName)
                        is UpdateUiState.Checking -> CheckingContent()
                        is UpdateUiState.Downloading -> DownloadingContent(current.progress)
                        is UpdateUiState.Verifying -> VerifyingContent(current.metadata)
                        is UpdateUiState.ReadyToInstall -> ReadyContent(current.metadata)
                        is UpdateUiState.NeedInstallPermission -> PermissionContent(current.metadata)
                        is UpdateUiState.Installing -> InstallingContent(current.metadata)
                        is UpdateUiState.Completed -> CompletedContent(current.versionName)
                        is UpdateUiState.UpToDate -> UpToDateContent(current.currentVersionName, current.note)
                        is UpdateUiState.Error -> ErrorContent(current.message)
                        else -> Unit
                    }
                }
            }
        },
        confirmButton = {
            when (state) {
                is UpdateUiState.Available -> {
                    Button(
                        onClick = onUpdateNow,
                        colors = ButtonDefaults.buttonColors(containerColor = AccentCoral)
                    ) {
                        Text("Update Sekarang", color = StudioSheet, fontWeight = FontWeight.Bold)
                    }
                }

                is UpdateUiState.Downloading -> {
                    TextButton(onClick = onCancelDownload) { Text("Batalkan", color = InkSecondary) }
                }

                is UpdateUiState.ReadyToInstall -> {
                    Button(
                        onClick = onInstall,
                        colors = ButtonDefaults.buttonColors(containerColor = AccentCoral)
                    ) {
                        Text("Pasang Sekarang", color = StudioSheet, fontWeight = FontWeight.Bold)
                    }
                }

                is UpdateUiState.NeedInstallPermission -> {
                    Button(
                        onClick = onOpenInstallSettings,
                        colors = ButtonDefaults.buttonColors(containerColor = AccentCoral)
                    ) {
                        Text("Izinkan Pemasangan", color = StudioSheet, fontWeight = FontWeight.Bold)
                    }
                }

                is UpdateUiState.Completed, is UpdateUiState.UpToDate -> {
                    TextButton(onClick = onDismiss) { Text("Tutup", color = AccentCoral) }
                }

                is UpdateUiState.Error -> {
                    if (state.metadata != null && state.retryable) {
                        Button(
                            onClick = onRetry,
                            colors = ButtonDefaults.buttonColors(containerColor = AccentCoral)
                        ) {
                            Text("Coba Lagi", color = StudioSheet, fontWeight = FontWeight.Bold)
                        }
                    } else if (state.metadata == null && state.retryable) {
                        TextButton(onClick = onCheckAgain) { Text("Periksa Lagi", color = AccentCoral) }
                    } else {
                        TextButton(onClick = onDismiss) { Text("Tutup", color = AccentCoral) }
                    }
                }

                else -> Unit
            }
        },
        dismissButton = {
            when (state) {
                is UpdateUiState.Available -> {
                    if (!state.metadata.mandatory) {
                        TextButton(onClick = onLater) { Text("Nanti", color = InkSecondary) }
                    }
                }

                is UpdateUiState.ReadyToInstall -> {
                    if (!state.metadata.mandatory) {
                        TextButton(onClick = onDismiss) { Text("Nanti", color = InkSecondary) }
                    }
                }

                is UpdateUiState.NeedInstallPermission -> {
                    TextButton(onClick = onDismiss) { Text("Batal", color = InkSecondary) }
                }

                is UpdateUiState.Error -> {
                    if (state.metadata != null && state.retryable) {
                        TextButton(onClick = onDismiss) { Text("Tutup", color = InkSecondary) }
                    }
                }

                else -> Unit
            }
        }
    )
}

private fun headerFor(state: UpdateUiState): Pair<String, ImageVector> = when (state) {
    is UpdateUiState.Available -> "Pembaruan Tersedia" to Icons.Rounded.SystemUpdate
    is UpdateUiState.Checking -> "Memeriksa Pembaruan" to Icons.Rounded.SystemUpdate
    is UpdateUiState.Downloading -> "Mengunduh Pembaruan" to Icons.Rounded.CloudDownload
    is UpdateUiState.Verifying -> "Memverifikasi APK" to Icons.Rounded.CloudDownload
    is UpdateUiState.ReadyToInstall -> "Siap Dipasang" to Icons.Rounded.CheckCircle
    is UpdateUiState.NeedInstallPermission -> "Izin Pemasangan" to Icons.Rounded.SystemUpdate
    is UpdateUiState.Installing -> "Konfirmasi Pemasangan" to Icons.Rounded.SystemUpdate
    is UpdateUiState.Completed -> "Pembaruan Selesai" to Icons.Rounded.CheckCircle
    is UpdateUiState.UpToDate -> "Sudah Versi Terbaru" to Icons.Rounded.CheckCircle
    is UpdateUiState.Error -> "Pembaruan Gagal" to Icons.Rounded.ErrorOutline
    else -> "" to Icons.Rounded.SystemUpdate
}

@Composable
private fun AvailableContent(state: UpdateUiState.Available, appName: String, currentVersionName: String) {
    val metadata = state.metadata
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(appName, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold), color = InkPrimary)
        InfoRow("Versi saat ini", "v$currentVersionName")
        InfoRow("Versi terbaru", "v${metadata.version} · ${channelLabel(metadata.releaseType.wireName)}")
        InfoRow("Tanggal rilis", metadata.publishedAt)
        if (metadata.mandatory) {
            Spacer(Modifier.height(2.dp))
            Text(
                text = "Pembaruan wajib — tidak dapat ditunda.",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = AccentCoral
            )
        }
    }
    Spacer(Modifier.height(2.dp))
    Text("Catatan Rilis", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold), color = InkSecondary)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 170.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(StudioCard)
            .verticalScroll(rememberScrollState())
            .padding(10.dp)
    ) {
        Text(
            text = metadata.releaseNotes.ifBlank { "Tidak ada catatan rilis." },
            style = MaterialTheme.typography.bodySmall,
            color = InkPrimary
        )
    }
}

@Composable
private fun CheckingContent() {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        CircularProgressIndicator(modifier = Modifier.size(18.dp), color = AccentCoral, strokeWidth = 2.dp)
        Text("Menghubungi GitHub Releases…", style = MaterialTheme.typography.bodySmall, color = InkSecondary)
    }
}

@Composable
private fun DownloadingContent(progress: UpdateDownloadProgress) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        LinearProgressIndicator(
            progress = { progress.fraction },
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(50)),
            color = AccentCoral,
            trackColor = StudioCardElevated
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(
                text = "${progress.percent}%",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = InkPrimary
            )
            Text(
                text = "${formatBytes(progress.bytesPerSecond)}/dtk",
                style = MaterialTheme.typography.labelMedium,
                color = AccentCoral
            )
        }
        Text(
            text = if (progress.totalBytes > 0) {
                "${formatBytes(progress.downloadedBytes)} / ${formatBytes(progress.totalBytes)}"
            } else {
                formatBytes(progress.downloadedBytes)
            },
            style = MaterialTheme.typography.bodySmall,
            color = InkSecondary
        )
        Text(
            text = "Unduhan dapat dilanjutkan jika koneksi terputus.",
            style = MaterialTheme.typography.labelSmall,
            color = InkMuted
        )
    }
}

@Composable
private fun VerifyingContent(metadata: UpdateMetadata) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        CircularProgressIndicator(modifier = Modifier.size(18.dp), color = AccentCoral, strokeWidth = 2.dp)
        Text(
            text = "Memeriksa SHA-256, tanda tangan, dan paket APK v${metadata.version}…",
            style = MaterialTheme.typography.bodySmall,
            color = InkSecondary
        )
    }
}

@Composable
private fun ReadyContent(metadata: UpdateMetadata) {
    Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = AccentCoral, modifier = Modifier.size(28.dp))
    Text(
        text = "APK berhasil diverifikasi.",
        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
        color = InkPrimary
    )
    Text(
        text = "SHA-256, nama paket, versi, dan tanda tangan cocok dengan aplikasi ini. Versi ${metadata.version} siap dipasang.",
        style = MaterialTheme.typography.bodySmall,
        color = InkSecondary
    )
}

@Composable
private fun PermissionContent(metadata: UpdateMetadata) {
    Text(
        text = "Aktifkan izin \"Izinkan dari sumber ini\" untuk KromaReverse, lalu kembali ke aplikasi.",
        style = MaterialTheme.typography.bodySmall,
        color = InkSecondary
    )
    Text(
        text = "Setelah izin aktif, pemasangan v${metadata.version} dilanjutkan otomatis.",
        style = MaterialTheme.typography.labelSmall,
        color = InkMuted
    )
}

@Composable
private fun InstallingContent(metadata: UpdateMetadata) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        CircularProgressIndicator(modifier = Modifier.size(18.dp), color = AccentCoral, strokeWidth = 2.dp)
        Text(
            text = "Konfirmasi pemasangan v${metadata.version} di dialog sistem Android.",
            style = MaterialTheme.typography.bodySmall,
            color = InkSecondary
        )
    }
    Text(
        text = "Aplikasi akan ditutup dan diperbarui setelah kamu menyetujui.",
        style = MaterialTheme.typography.labelSmall,
        color = InkMuted
    )
}

@Composable
private fun CompletedContent(versionName: String) {
    Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = AccentCoral, modifier = Modifier.size(28.dp))
    Text(
        text = "Versi terbaru: v$versionName",
        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
        color = InkPrimary
    )
    Text(
        text = "Status: pembaruan berhasil dipasang.",
        style = MaterialTheme.typography.bodySmall,
        color = InkSecondary
    )
}

@Composable
private fun UpToDateContent(currentVersionName: String, note: String?) {
    Text(
        text = "Kamu sudah memakai versi terbaru (v$currentVersionName).",
        style = MaterialTheme.typography.bodySmall,
        color = InkSecondary
    )
    if (!note.isNullOrBlank()) {
        Text(text = note, style = MaterialTheme.typography.labelSmall, color = InkMuted)
    }
}

@Composable
private fun ErrorContent(message: String) {
    Text(text = message, style = MaterialTheme.typography.bodySmall, color = InkSecondary)
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = InkMuted)
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
            color = InkPrimary
        )
    }
}

private fun channelLabel(releaseType: String): String =
    if (releaseType.equals("beta", ignoreCase = true)) "Beta" else "Stable"

private fun formatBytes(bytes: Long): String {
    if (bytes < 0) return "-"
    if (bytes < 1024) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
    val mb = kb / 1024.0
    return String.format(Locale.US, "%.2f MB", mb)
}
