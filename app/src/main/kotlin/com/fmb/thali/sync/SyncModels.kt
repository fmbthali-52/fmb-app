package com.fmb.thali.sync

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
enum class SyncScopeType {
  ALL_DATA,
  PARTICULAR_DAY,
}

sealed interface SyncScope {
  data object AllData : SyncScope
  data class ParticularDay(val dateKey: String) : SyncScope
}

@Serializable
data class SyncMemberDto(
  val syncUid: String,
  val name: String,
  val tiffinNumber: String,
  val defaultNote: String = "",
  val defaultAmount: String = "",
  val createdAtMillis: Long = 0L,
  val updatedAtMillis: Long = 0L,
)

@Serializable
data class SyncDailyLogDto(
  val memberSyncUid: String,
  val dateKey: String,
  val status: String,
  val dateTimeMillis: Long,
  val note: String = "",
  val updatedAtMillis: Long = 0L,
)

@Serializable
data class SyncMonthlyPaymentDto(
  val memberSyncUid: String,
  val hijriMonthKey: String,
  val status: String,
  val amount: String = "",
  val paidAtMillis: Long,
  val note: String = "",
  val updatedAtMillis: Long = 0L,
)

@Serializable
data class SyncMemberDeletionDto(
  val syncUid: String,
  val deletedAtMillis: Long,
)

@Serializable
data class SyncPayload(
  val protocolVersion: Int = 1,
  val deviceName: String,
  val scopeType: SyncScopeType,
  val dateKey: String? = null,
  val twoWay: Boolean = true,
  val generatedAtMillis: Long,
  val members: List<SyncMemberDto> = emptyList(),
  val dailyLogs: List<SyncDailyLogDto> = emptyList(),
  val monthlyPayments: List<SyncMonthlyPaymentDto> = emptyList(),
  val deletedMembers: List<SyncMemberDeletionDto> = emptyList(),
)

data class SyncMergeResult(
  val membersAdded: Int = 0,
  val membersUpdated: Int = 0,
  val membersDeleted: Int = 0,
  val dailyLogsAdded: Int = 0,
  val dailyLogsUpdated: Int = 0,
  val paymentsAdded: Int = 0,
  val paymentsUpdated: Int = 0,
) {
  val totalChanges: Int
    get() = membersAdded + membersUpdated + membersDeleted +
      dailyLogsAdded + dailyLogsUpdated + paymentsAdded + paymentsUpdated

  fun summaryText(): String {
    if (totalChanges == 0) return "Already up to date (0 new changes)."
    val parts = mutableListOf<String>()
    if (membersAdded + membersUpdated > 0) {
      parts.add("${membersAdded + membersUpdated} people")
    }
    if (membersDeleted > 0) {
      parts.add("$membersDeleted removed")
    }
    if (dailyLogsAdded + dailyLogsUpdated > 0) {
      parts.add("${dailyLogsAdded + dailyLogsUpdated} daily entries")
    }
    if (paymentsAdded + paymentsUpdated > 0) {
      parts.add("${paymentsAdded + paymentsUpdated} monthly payments")
    }
    return "Synced ${parts.joinToString(", ")}."
  }
}

object SyncCodec {
  private val json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
  }

  fun encode(payload: SyncPayload): String = json.encodeToString(payload)

  fun decode(raw: String): SyncPayload = json.decodeFromString(raw)
}
