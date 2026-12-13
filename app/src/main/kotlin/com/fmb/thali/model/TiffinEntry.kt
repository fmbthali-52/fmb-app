package com.fmb.thali.model

enum class TiffinStatus(
  val storageValue: String,
  val label: String,
) {
  SUBMITTED("SUBMITTED", "Submitted"),
  NOT_SUBMITTED("NOT_SUBMITTED", "Not Submitted");

  fun toggled(): TiffinStatus =
    when (this) {
      SUBMITTED -> NOT_SUBMITTED
      NOT_SUBMITTED -> SUBMITTED
    }

  companion object {
    fun fromStorageValue(raw: String): TiffinStatus =
      entries.firstOrNull { it.storageValue == raw } ?: NOT_SUBMITTED
  }
}

enum class PaymentStatus(
  val storageValue: String,
  val label: String,
) {
  RECEIVED("RECEIVED", "Received"),
  NOT_RECEIVED("NOT_RECEIVED", "Not Received");

  fun toggled(): PaymentStatus =
    when (this) {
      RECEIVED -> NOT_RECEIVED
      NOT_RECEIVED -> RECEIVED
    }

  companion object {
    fun fromStorageValue(raw: String): PaymentStatus =
      entries.firstOrNull { it.storageValue == raw } ?: NOT_RECEIVED
  }
}

data class TiffinMember(
  val id: Long = 0L,
  val syncUid: String = "",
  val name: String,
  val tiffinNumber: String,
  val defaultNote: String = "",
  val defaultAmount: String = "",
  val createdAtMillis: Long = 0L,
  val updatedAtMillis: Long = 0L,
)

data class TiffinDailyLog(
  val id: Long = 0L,
  val memberId: Long,
  val dateKey: String,
  val status: TiffinStatus,
  val dateTimeMillis: Long,
  val note: String = "",
  val updatedAtMillis: Long = dateTimeMillis,
)

data class TiffinMonthlyPayment(
  val id: Long = 0L,
  val memberId: Long,
  val hijriMonthKey: String,
  val status: PaymentStatus,
  val amount: String = "",
  val paidAtMillis: Long,
  val note: String = "",
  val updatedAtMillis: Long = paidAtMillis,
)

data class TiffinEntry(
  val memberId: Long,
  val memberSyncUid: String = "",
  val logId: Long? = null,
  val dateKey: String,
  val name: String,
  val tiffinNumber: String,
  val status: TiffinStatus,
  val dateTimeMillis: Long?,
  val note: String = "",
  val hijriMonthKey: String = "",
  val paymentStatus: PaymentStatus = PaymentStatus.NOT_RECEIVED,
  val paymentAmount: String = "",
  val paymentDateTimeMillis: Long? = null,
) {
  val isLoggedForDate: Boolean
    get() = logId != null

  val listKey: String
    get() = if (logId != null) "log_${logId}" else "member_${memberId}_${dateKey}"
}

data class MonthlyPaymentEntry(
  val memberId: Long,
  val paymentId: Long? = null,
  val hijriMonthKey: String,
  val name: String,
  val tiffinNumber: String,
  val status: PaymentStatus,
  val amount: String = "",
  val paidAtMillis: Long? = null,
  val note: String = "",
) {
  val isLoggedForMonth: Boolean
    get() = paymentId != null
}

enum class AppSection(val label: String) {
  DAILY_TIFFIN("Daily Tiffins"),
  MONTHLY_PAYMENT("Monthly Money"),
}

enum class StatusFilter(val label: String) {
  ALL("All"),
  SUBMITTED("Submitted"),
  NOT_SUBMITTED("Not Submitted"),
}

enum class PaymentFilter(val label: String) {
  ALL("All"),
  RECEIVED("Received"),
  NOT_RECEIVED("Not Received"),
}

enum class DateFilterMode(val label: String) {
  TODAY("Today"),
  SPECIFIC_DATE("Pick Date"),
  ALL_HISTORY("History"),
}

enum class SortOption(val label: String) {
  TIFFIN_NUMBER_ASC("Tiffin No. (Low–High)"),
  NAME_ASC("Name (A–Z)"),
  NEWEST_FIRST("Newest Logged"),
  OLDEST_FIRST("Oldest Logged"),
}

data class TiffinSummary(
  val total: Int = 0,
  val submitted: Int = 0,
  val notSubmitted: Int = 0,
)

data class PaymentSummary(
  val total: Int = 0,
  val received: Int = 0,
  val notReceived: Int = 0,
  val collectedTotal: Double = 0.0,
)
