package com.fmb.thali.sync

import com.fmb.thali.util.DateTimeUtils
import com.fmb.thali.util.DawoodiBohraHijriCalendar
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.TimeZone

object SyncFileHelper {

  const val FILE_EXTENSION = "fmbsync"
  private const val MAX_FILE_BYTES = 16 * 1024 * 1024 // 16 MB

  fun buildSuggestedFileName(
    scope: SyncScope,
    nowMillis: Long = System.currentTimeMillis(),
    timeZone: TimeZone = TimeZone.getDefault(),
  ): String {
    return when (scope) {
      SyncScope.AllData -> {
        val date = DateTimeUtils.toDateKey(nowMillis, timeZone)
        "FMB-Thali-All-$date.$FILE_EXTENSION"
      }
      is SyncScope.ParticularDay -> {
        "FMB-Thali-${scope.dateKey}.$FILE_EXTENSION"
      }
    }
  }

  fun writePayload(output: OutputStream, payload: SyncPayload) {
    val json = SyncCodec.encode(payload)
    output.write(json.toByteArray(Charsets.UTF_8))
    output.flush()
  }

  fun readPayload(input: InputStream, maxBytes: Int = MAX_FILE_BYTES): Result<SyncPayload> {
    return runCatching {
      val buffer = ByteArray(8192)
      val out = ByteArrayOutputStream()
      var totalRead = 0
      while (true) {
        val count = input.read(buffer)
        if (count == -1) break
        totalRead += count
        if (totalRead > maxBytes) {
          throw IOException("Sync file is too large (over ${maxBytes / (1024 * 1024)} MB).")
        }
        out.write(buffer, 0, count)
      }
      val raw = out.toString(Charsets.UTF_8.name()).trim()
      if (raw.isEmpty()) {
        throw IllegalArgumentException("Sync file is empty.")
      }
      val payload = try {
        SyncCodec.decode(raw)
      } catch (_: Exception) {
        throw IllegalArgumentException("This file is not a valid FMB Thali sync (.fmbsync) file.")
      }
      if (payload.protocolVersion < 1) {
        throw IllegalArgumentException("Unsupported sync file version.")
      }
      payload
    }
  }

  fun describePayload(payload: SyncPayload): String {
    val source = payload.deviceName.ifBlank { "Another Phone" }
    val scopeDesc =
      if (payload.scopeType == SyncScopeType.PARTICULAR_DAY && !payload.dateKey.isNullOrBlank()) {
        val hijri = DawoodiBohraHijriCalendar.fromDateKey(payload.dateKey).formattedShort()
        "$hijri (${DateTimeUtils.formatDateKey(payload.dateKey)})"
      } else {
        "All Data"
      }
    return "From $source • $scopeDesc\n" +
      "${payload.members.size} people, ${payload.dailyLogs.size} daily entries, ${payload.monthlyPayments.size} monthly payments"
  }
}
