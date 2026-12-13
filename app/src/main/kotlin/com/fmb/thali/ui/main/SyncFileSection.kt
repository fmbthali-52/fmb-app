package com.fmb.thali.ui.main

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.fmb.thali.R
import com.fmb.thali.data.TiffinRepository
import com.fmb.thali.sync.SyncFileHelper
import com.fmb.thali.sync.SyncPayload
import com.fmb.thali.sync.SyncScope
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun SyncFileSection(
  scopeDescription: String,
  suggestedFileName: String,
  isBusy: Boolean,
  onShareFile: () -> Unit,
  onSaveFile: () -> Unit,
  onImportFile: () -> Unit,
) {
  Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
    Surface(
      shape = RoundedCornerShape(12.dp),
      color = MaterialTheme.colorScheme.surfaceContainerLow,
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Column(
        modifier = Modifier.padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        Text(
          text = "Zero-Server File Sync (.${SyncFileHelper.FILE_EXTENSION})",
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.SemiBold,
        )
        Text(
          text = "Send updates via WhatsApp, Google Drive, or Files without needing a server or the same Wi-Fi.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
          text = "Scope: $scopeDescription",
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.primary,
          fontWeight = FontWeight.Medium,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = "File: $suggestedFileName",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }

    Button(
      onClick = onShareFile,
      enabled = !isBusy,
      modifier = Modifier.fillMaxWidth(),
    ) {
      if (isBusy) {
        CircularProgressIndicator(
          modifier = Modifier.size(16.dp),
          strokeWidth = 2.dp,
          color = MaterialTheme.colorScheme.onPrimary,
        )
      } else {
        Icon(
          painter = painterResource(R.drawable.ic_file_sync),
          contentDescription = null,
          modifier = Modifier.size(18.dp),
        )
      }
      Spacer(modifier = Modifier.width(8.dp))
      Text("Share via WhatsApp / Drive")
    }

    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      OutlinedButton(
        onClick = onSaveFile,
        enabled = !isBusy,
        modifier = Modifier.weight(1f),
      ) {
        Text("Save to Device", maxLines = 1, overflow = TextOverflow.Ellipsis)
      }
      OutlinedButton(
        onClick = onImportFile,
        enabled = !isBusy,
        modifier = Modifier.weight(1f),
      ) {
        Text("Import .${SyncFileHelper.FILE_EXTENSION}", maxLines = 1, overflow = TextOverflow.Ellipsis)
      }
    }

    Text(
      text = "Tip: You can also tap a received .${SyncFileHelper.FILE_EXTENSION} file in WhatsApp, Drive, or Files to open and merge it directly into FMB Thali.",
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
  }
}

@Composable
internal fun SyncImportConfirmDialog(
  payload: SyncPayload,
  isMerging: Boolean,
  onConfirm: () -> Unit,
  onDismiss: () -> Unit,
) {
  AlertDialog(
    onDismissRequest = { if (!isMerging) onDismiss() },
    title = {
      Text(
        text = "Import Sync File?",
        fontWeight = FontWeight.Bold,
      )
    },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
          text = SyncFileHelper.describePayload(payload),
          style = MaterialTheme.typography.bodyMedium,
          fontWeight = FontWeight.Medium,
        )
        Text(
          text = "Only newer entries or missing people will be added or updated. Your newer local edits stay safe.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (isMerging) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            CircularProgressIndicator(
              modifier = Modifier.size(16.dp),
              strokeWidth = 2.dp,
            )
            Text(
              text = "Merging entries...",
              style = MaterialTheme.typography.bodySmall,
            )
          }
        }
      }
    },
    confirmButton = {
      Button(
        onClick = onConfirm,
        enabled = !isMerging,
      ) {
        Text("Merge Data")
      }
    },
    dismissButton = {
      TextButton(
        onClick = onDismiss,
        enabled = !isMerging,
      ) {
        Text("Cancel")
      }
    },
  )
}

internal suspend fun exportAndShareSyncFile(
  context: Context,
  repository: TiffinRepository,
  scope: SyncScope,
): Result<String> {
  return runCatching {
    val payload =
      repository.buildSyncPayload(
        scope = scope,
        deviceName = syncDeviceDisplayName(),
        twoWay = false,
      )
    val fileName = SyncFileHelper.buildSuggestedFileName(scope)
    val contentUri =
      withContext(Dispatchers.IO) {
        val exportsDir = File(context.cacheDir, "exports").apply { mkdirs() }
        exportsDir
          .listFiles { file ->
            file.isFile && file.extension.equals(SyncFileHelper.FILE_EXTENSION, ignoreCase = true)
          }
          ?.forEach { it.delete() }
        val syncFile = File(exportsDir, fileName)
        syncFile.outputStream().use { output ->
          SyncFileHelper.writePayload(output, payload)
        }
        FileProvider.getUriForFile(
          context,
          "${context.packageName}.fileprovider",
          syncFile,
        )
      }

    val shareIntent =
      Intent(Intent.ACTION_SEND).apply {
        type = "application/octet-stream"
        putExtra(Intent.EXTRA_SUBJECT, "FMB Thali Sync ($fileName)")
        putExtra(
          Intent.EXTRA_TEXT,
          "FMB Thali sync file. Open or import it inside FMB Thali -> Sync -> File.",
        )
        putExtra(Intent.EXTRA_STREAM, contentUri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
      }
    val chooser =
      Intent.createChooser(shareIntent, "Share FMB Sync File").apply {
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        if (context !is Activity) {
          addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
      }
    context.startActivity(chooser)

    "Prepared $fileName (${payload.members.size} people, ${payload.dailyLogs.size} daily entries, ${payload.monthlyPayments.size} monthly payments)."
  }
}

internal suspend fun exportSyncFileToUri(
  context: Context,
  repository: TiffinRepository,
  scope: SyncScope,
  targetUri: Uri,
): Result<String> {
  return runCatching {
    val payload =
      repository.buildSyncPayload(
        scope = scope,
        deviceName = syncDeviceDisplayName(),
        twoWay = false,
      )
    withContext(Dispatchers.IO) {
      val stream =
        context.contentResolver.openOutputStream(targetUri)
          ?: throw IOException("Could not open destination file for writing.")
      stream.use { output ->
        SyncFileHelper.writePayload(output, payload)
      }
    }
    "Saved sync file (${payload.members.size} people, ${payload.dailyLogs.size} daily entries, ${payload.monthlyPayments.size} monthly payments)."
  }
}

internal suspend fun readSyncPayloadFromUri(
  context: Context,
  sourceUri: Uri,
): Result<SyncPayload> {
  return withContext(Dispatchers.IO) {
    runCatching {
      val stream =
        context.contentResolver.openInputStream(sourceUri)
          ?: throw IOException("Could not open the selected sync file.")
      stream.use { input ->
        SyncFileHelper.readPayload(input).getOrThrow()
      }
    }
  }
}

internal suspend fun mergeImportedSyncPayload(
  repository: TiffinRepository,
  payload: SyncPayload,
): Result<String> {
  return runCatching {
    val mergeResult = repository.mergeSyncPayload(payload)
    val source = payload.deviceName.ifBlank { "Sync File" }
    "Imported from $source: ${mergeResult.summaryText()}"
  }
}

private fun syncDeviceDisplayName(): String = Build.MODEL.ifBlank { "Android Phone" }
