package com.fmb.thali.ui.main

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.fmb.thali.data.DeletedMemberBackup
import com.fmb.thali.data.TiffinRepository
import com.fmb.thali.model.AppSection
import com.fmb.thali.model.DateFilterMode
import com.fmb.thali.model.MonthlyPaymentEntry
import com.fmb.thali.model.PaymentFilter
import com.fmb.thali.model.PaymentStatus
import com.fmb.thali.model.PaymentSummary
import com.fmb.thali.model.SortOption
import com.fmb.thali.model.StatusFilter
import com.fmb.thali.model.TiffinDailyLog
import com.fmb.thali.model.TiffinEntry
import com.fmb.thali.model.TiffinMonthlyPayment
import com.fmb.thali.model.TiffinStatus
import com.fmb.thali.model.TiffinSummary
import com.fmb.thali.util.DateTimeUtils
import com.fmb.thali.util.DawoodiBohraHijriCalendar
import com.fmb.thali.util.ExportFormatter
import com.fmb.thali.util.HijriMonthYear
import java.util.TimeZone
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class TiffinUiState(
  val isLoading: Boolean = true,
  val activeSection: AppSection = AppSection.DAILY_TIFFIN,
  val entries: List<TiffinEntry> = emptyList(),
  val summary: TiffinSummary = TiffinSummary(),
  val totalMembersCount: Int = 0,
  val totalLogsCount: Int = 0,
  val totalPaymentsCount: Int = 0,
  val hasLoggedEntriesForActiveDate: Boolean = false,
  val searchQuery: String = "",
  val statusFilter: StatusFilter = StatusFilter.ALL,
  val dateFilterMode: DateFilterMode = DateFilterMode.TODAY,
  val activeDateKey: String = DateTimeUtils.toDateKey(System.currentTimeMillis()),
  val activeHijriDateLabel: String = "",
  val activeHijriMonthKey: String = "",
  val sortOption: SortOption = SortOption.TIFFIN_NUMBER_ASC,
  // Monthly Hijri Money state
  val selectedHijriMonth: HijriMonthYear = HijriMonthYear(1448, 6),
  val paymentEntries: List<MonthlyPaymentEntry> = emptyList(),
  val paymentSummary: PaymentSummary = PaymentSummary(),
  val paymentFilter: PaymentFilter = PaymentFilter.ALL,
  val hasLoggedPaymentsForSelectedMonth: Boolean = false,
)

sealed interface TiffinMessage {
  data class Undoable(val message: String) : TiffinMessage
  data class Info(val message: String) : TiffinMessage
}

private sealed interface UndoableAction {
  data class RestoreLogState(
    val memberId: Long,
    val dateKey: String,
    val previousLog: TiffinDailyLog?,
  ) : UndoableAction

  data class RestorePaymentState(
    val memberId: Long,
    val hijriMonthKey: String,
    val previousPayment: TiffinMonthlyPayment?,
  ) : UndoableAction

  data class RestoreMember(val backup: DeletedMemberBackup) : UndoableAction
  data class RestoreDateLogs(val logs: List<TiffinDailyLog>) : UndoableAction
  data class RestoreMonthPayments(val payments: List<TiffinMonthlyPayment>) : UndoableAction
}

class TiffinViewModel(
  private val repository: TiffinRepository,
  private val nowProvider: () -> Long = { System.currentTimeMillis() },
  private val timeZoneProvider: () -> TimeZone = { TimeZone.getDefault() },
) : ViewModel() {

  private val activeSection = MutableStateFlow(AppSection.DAILY_TIFFIN)
  private val searchQuery = MutableStateFlow("")
  private val statusFilter = MutableStateFlow(StatusFilter.ALL)
  private val dateFilterMode = MutableStateFlow(DateFilterMode.TODAY)
  private val selectedDateKey = MutableStateFlow(
    DateTimeUtils.toDateKey(nowProvider(), timeZoneProvider())
  )
  private val sortOption = MutableStateFlow(SortOption.TIFFIN_NUMBER_ASC)

  private val selectedHijriMonth = MutableStateFlow(currentHijriMonth())
  private val paymentFilter = MutableStateFlow(PaymentFilter.ALL)

  private var pendingUndo: UndoableAction? = null

  private val _messages = Channel<TiffinMessage>(Channel.BUFFERED)
  val messages = _messages.receiveAsFlow()

  private val dailyFilterState =
    combine(
      activeSection,
      searchQuery,
      statusFilter,
      dateFilterMode,
      selectedDateKey,
    ) { section, query, status, dateMode, dateKey ->
      DailyCriteria(section, query, status, dateMode, dateKey)
    }

  private val extraFilterState =
    combine(
      sortOption,
      selectedHijriMonth,
      paymentFilter,
    ) { sort, hijriMonth, pFilter ->
      ExtraCriteria(sort, hijriMonth, pFilter)
    }

  val uiState: StateFlow<TiffinUiState> =
    combine(repository.snapshot, dailyFilterState, extraFilterState) { store, daily, extra ->
      val tz = timeZoneProvider()
      val todayKey = DateTimeUtils.toDateKey(nowProvider(), tz)
      val activeDateKey =
        when (daily.dateFilterMode) {
          DateFilterMode.TODAY -> todayKey
          DateFilterMode.SPECIFIC_DATE -> daily.selectedDateKey
          DateFilterMode.ALL_HISTORY -> todayKey
        }
      val activeHijriDate = DawoodiBohraHijriCalendar.fromDateKey(activeDateKey)
      val activeHijriMonthKey = activeHijriDate.monthKey

      val membersById = store.members.associateBy { it.id }
      val paymentsForActiveHijriMonth = store.payments
        .filter { it.hijriMonthKey == activeHijriMonthKey }
        .associateBy { it.memberId }

      val dateScoped: List<TiffinEntry> =
        if (daily.dateFilterMode == DateFilterMode.ALL_HISTORY) {
          store.logs.mapNotNull { log ->
            val member = membersById[log.memberId] ?: return@mapNotNull null
            val logHijriMonth = DawoodiBohraHijriCalendar.fromDateKey(log.dateKey).monthKey
            val payment = store.payments.firstOrNull {
              it.memberId == member.id && it.hijriMonthKey == logHijriMonth
            }
            TiffinEntry(
              memberId = member.id,
              memberSyncUid = member.syncUid,
              logId = log.id,
              dateKey = log.dateKey,
              name = member.name,
              tiffinNumber = member.tiffinNumber,
              status = log.status,
              dateTimeMillis = log.dateTimeMillis,
              note = log.note,
              hijriMonthKey = logHijriMonth,
              paymentStatus = payment?.status ?: PaymentStatus.NOT_RECEIVED,
              paymentAmount = payment?.amount ?: member.defaultAmount,
              paymentDateTimeMillis = payment?.paidAtMillis,
            )
          }
        } else {
          val logsForDay = store.logs
            .filter { it.dateKey == activeDateKey }
            .associateBy { it.memberId }
          store.members.map { member ->
            val log = logsForDay[member.id]
            val payment = paymentsForActiveHijriMonth[member.id]
            TiffinEntry(
              memberId = member.id,
              memberSyncUid = member.syncUid,
              logId = log?.id,
              dateKey = activeDateKey,
              name = member.name,
              tiffinNumber = member.tiffinNumber,
              status = log?.status ?: TiffinStatus.NOT_SUBMITTED,
              dateTimeMillis = log?.dateTimeMillis,
              note = log?.note ?: member.defaultNote,
              hijriMonthKey = activeHijriMonthKey,
              paymentStatus = payment?.status ?: PaymentStatus.NOT_RECEIVED,
              paymentAmount = payment?.amount ?: member.defaultAmount,
              paymentDateTimeMillis = payment?.paidAtMillis,
            )
          }
        }

      val hasLoggedForActiveDate =
        daily.dateFilterMode != DateFilterMode.ALL_HISTORY &&
          dateScoped.any { it.isLoggedForDate }

      val trimmedQuery = daily.searchQuery.trim()
      val searchScoped =
        if (trimmedQuery.isEmpty()) {
          dateScoped
        } else {
          dateScoped.filter { entry ->
            entry.name.contains(trimmedQuery, ignoreCase = true) ||
              entry.tiffinNumber.contains(trimmedQuery, ignoreCase = true) ||
              entry.note.contains(trimmedQuery, ignoreCase = true)
          }
        }

      val summary = computeSummary(searchScoped)

      val statusScoped =
        when (daily.statusFilter) {
          StatusFilter.ALL -> searchScoped
          StatusFilter.SUBMITTED -> searchScoped.filter { it.status == TiffinStatus.SUBMITTED }
          StatusFilter.NOT_SUBMITTED ->
            searchScoped.filter { it.status == TiffinStatus.NOT_SUBMITTED }
        }

      val sortedEntries = sortEntries(statusScoped, extra.sortOption)

      // Build Monthly Hijri Payments for selectedHijriMonth
      val targetMonthKey = extra.hijriMonth.monthKey
      val paymentsByMemberForMonth = store.payments
        .filter { it.hijriMonthKey == targetMonthKey }
        .associateBy { it.memberId }

      val allMonthlyEntries = store.members.map { member ->
        val payment = paymentsByMemberForMonth[member.id]
        MonthlyPaymentEntry(
          memberId = member.id,
          paymentId = payment?.id,
          hijriMonthKey = targetMonthKey,
          name = member.name,
          tiffinNumber = member.tiffinNumber,
          status = payment?.status ?: PaymentStatus.NOT_RECEIVED,
          amount = payment?.amount ?: member.defaultAmount,
          paidAtMillis = payment?.paidAtMillis,
          note = payment?.note ?: "",
        )
      }

      val searchMonthly =
        if (trimmedQuery.isEmpty()) {
          allMonthlyEntries
        } else {
          allMonthlyEntries.filter { entry ->
            entry.name.contains(trimmedQuery, ignoreCase = true) ||
              entry.tiffinNumber.contains(trimmedQuery, ignoreCase = true) ||
              entry.note.contains(trimmedQuery, ignoreCase = true) ||
              entry.amount.contains(trimmedQuery, ignoreCase = true)
          }
        }

      val paymentSummary = computePaymentSummary(searchMonthly)
      val filteredMonthly =
        when (extra.paymentFilter) {
          PaymentFilter.ALL -> searchMonthly
          PaymentFilter.RECEIVED -> searchMonthly.filter { it.status == PaymentStatus.RECEIVED }
          PaymentFilter.NOT_RECEIVED ->
            searchMonthly.filter { it.status == PaymentStatus.NOT_RECEIVED }
        }
      val sortedMonthly = sortPaymentEntries(filteredMonthly, extra.sortOption)

      TiffinUiState(
        isLoading = false,
        activeSection = daily.activeSection,
        entries = sortedEntries,
        summary = summary,
        totalMembersCount = store.members.size,
        totalLogsCount = store.logs.size,
        totalPaymentsCount = store.payments.size,
        hasLoggedEntriesForActiveDate = hasLoggedForActiveDate,
        searchQuery = daily.searchQuery,
        statusFilter = daily.statusFilter,
        dateFilterMode = daily.dateFilterMode,
        activeDateKey = activeDateKey,
        activeHijriDateLabel = activeHijriDate.formattedFull(),
        activeHijriMonthKey = activeHijriMonthKey,
        sortOption = extra.sortOption,
        selectedHijriMonth = extra.hijriMonth,
        paymentEntries = sortedMonthly,
        paymentSummary = paymentSummary,
        paymentFilter = extra.paymentFilter,
        hasLoggedPaymentsForSelectedMonth = allMonthlyEntries.any { it.isLoggedForMonth },
      )
    }.stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(5000),
      initialValue = TiffinUiState(
        isLoading = true,
        activeDateKey = DateTimeUtils.toDateKey(nowProvider(), timeZoneProvider()),
        selectedHijriMonth = currentHijriMonth(),
      ),
    )

  private fun currentHijriMonth(): HijriMonthYear {
    val hijri = DawoodiBohraHijriCalendar.fromMillis(nowProvider(), timeZoneProvider())
    return HijriMonthYear(hijri.year, hijri.month)
  }

  fun onSectionChange(section: AppSection) {
    activeSection.value = section
  }

  fun onSearchQueryChange(query: String) {
    searchQuery.value = query
  }

  fun onStatusFilterChange(filter: StatusFilter) {
    statusFilter.value = filter
  }

  fun onPaymentFilterChange(filter: PaymentFilter) {
    paymentFilter.value = filter
  }

  fun onSelectToday() {
    val todayKey = DateTimeUtils.toDateKey(nowProvider(), timeZoneProvider())
    selectedDateKey.value = todayKey
    dateFilterMode.value = DateFilterMode.TODAY
  }

  fun onSelectDateKey(dateKey: String) {
    val todayKey = DateTimeUtils.toDateKey(nowProvider(), timeZoneProvider())
    selectedDateKey.value = dateKey
    dateFilterMode.value =
      if (dateKey == todayKey) DateFilterMode.TODAY else DateFilterMode.SPECIFIC_DATE
  }

  fun onShiftDate(deltaDays: Int) {
    val tz = timeZoneProvider()
    val todayKey = DateTimeUtils.toDateKey(nowProvider(), tz)
    val baseKey =
      if (dateFilterMode.value == DateFilterMode.TODAY) todayKey else selectedDateKey.value
    val nextKey = DateTimeUtils.shiftDateKey(baseKey, deltaDays, tz)
    selectedDateKey.value = nextKey
    dateFilterMode.value =
      if (nextKey == todayKey) DateFilterMode.TODAY else DateFilterMode.SPECIFIC_DATE
  }

  fun onSelectHistory() {
    dateFilterMode.value = DateFilterMode.ALL_HISTORY
  }

  fun onShiftHijriMonth(deltaMonths: Int) {
    selectedHijriMonth.value = selectedHijriMonth.value.shifted(deltaMonths)
  }

  fun onSelectCurrentHijriMonth() {
    selectedHijriMonth.value = currentHijriMonth()
  }

  fun onSortOptionChange(option: SortOption) {
    sortOption.value = option
  }

  fun defaultSheetTimestampMillis(): Long {
    val tz = timeZoneProvider()
    val now = nowProvider()
    val state = uiState.value
    return if (state.dateFilterMode == DateFilterMode.SPECIFIC_DATE) {
      val (hour, minute) = DateTimeUtils.extractHourAndMinute(now, tz)
      DateTimeUtils.combineDateKeyAndTime(state.activeDateKey, hour, minute, tz)
    } else {
      now
    }
  }

  fun saveEntry(
    editingEntry: TiffinEntry?,
    name: String,
    tiffinNumber: String,
    status: TiffinStatus,
    dateTimeMillis: Long,
    note: String,
    paymentStatus: PaymentStatus = PaymentStatus.NOT_RECEIVED,
    paymentAmount: String = "",
  ) {
    val cleanName = name.trim()
    val cleanNumber = tiffinNumber.trim()
    val cleanNote = note.trim()
    val cleanAmount = paymentAmount.trim()
    if (cleanName.isEmpty() || cleanNumber.isEmpty()) return

    val tz = timeZoneProvider()
    val newDateKey = DateTimeUtils.toDateKey(dateTimeMillis, tz)
    val hijriMonthKey = DawoodiBohraHijriCalendar.fromDateKey(newDateKey).monthKey

    viewModelScope.launch {
      if (editingEntry == null) {
        repository.addMemberAndLog(
          name = cleanName,
          tiffinNumber = cleanNumber,
          status = status,
          dateKey = newDateKey,
          dateTimeMillis = dateTimeMillis,
          note = cleanNote,
          hijriMonthKey = hijriMonthKey,
          paymentStatus = paymentStatus,
          paymentAmount = cleanAmount,
        )
        _messages.send(
          TiffinMessage.Info("Added #$cleanNumber • $cleanName to daily tiffin list")
        )
      } else {
        repository.updateMemberAndLog(
          memberId = editingEntry.memberId,
          name = cleanName,
          tiffinNumber = cleanNumber,
          originalDateKey = editingEntry.dateKey,
          newDateKey = newDateKey,
          hadExistingLog = editingEntry.isLoggedForDate,
          status = status,
          dateTimeMillis = dateTimeMillis,
          note = cleanNote,
        )
        if (paymentStatus != editingEntry.paymentStatus || cleanAmount != editingEntry.paymentAmount) {
          repository.setPaymentForHijriMonth(
            memberId = editingEntry.memberId,
            hijriMonthKey = hijriMonthKey,
            status = paymentStatus,
            amount = cleanAmount,
            paidAtMillis = nowProvider(),
          )
        }
        _messages.send(TiffinMessage.Info("Updated #$cleanNumber • $cleanName (${status.label})"))
      }
    }
  }

  fun toggleEntryStatus(entry: TiffinEntry) {
    val tz = timeZoneProvider()
    val now = nowProvider()
    val newStatus = entry.status.toggled()
    val (hour, minute) = DateTimeUtils.extractHourAndMinute(now, tz)
    val stampedMillis = DateTimeUtils.combineDateKeyAndTime(entry.dateKey, hour, minute, tz)

    viewModelScope.launch {
      val (previousLog, _) = repository.setStatusForDate(
        memberId = entry.memberId,
        dateKey = entry.dateKey,
        status = newStatus,
        dateTimeMillis = stampedMillis,
        note = entry.note,
      )
      pendingUndo = UndoableAction.RestoreLogState(
        memberId = entry.memberId,
        dateKey = entry.dateKey,
        previousLog = previousLog,
      )
      _messages.send(
        TiffinMessage.Undoable("Marked #${entry.tiffinNumber} (${entry.name}) as ${newStatus.label}")
      )
    }
  }

  fun togglePaymentForMonth(
    memberId: Long,
    memberName: String,
    tiffinNumber: String,
    hijriMonthKey: String,
    currentStatus: PaymentStatus,
    amount: String,
  ) {
    val newStatus = currentStatus.toggled()
    val now = nowProvider()
    viewModelScope.launch {
      val (previous, _) = repository.setPaymentForHijriMonth(
        memberId = memberId,
        hijriMonthKey = hijriMonthKey,
        status = newStatus,
        amount = amount,
        paidAtMillis = now,
      )
      pendingUndo = UndoableAction.RestorePaymentState(
        memberId = memberId,
        hijriMonthKey = hijriMonthKey,
        previousPayment = previous,
      )
      val monthTitle = HijriMonthYear.parseMonthKey(hijriMonthKey)?.formattedTitle() ?: hijriMonthKey
      _messages.send(
        TiffinMessage.Undoable(
          "Marked #$tiffinNumber ($memberName) as ${newStatus.label} for $monthTitle"
        )
      )
    }
  }

  fun saveMonthlyPaymentDetails(
    memberId: Long,
    memberName: String,
    tiffinNumber: String,
    hijriMonthKey: String,
    status: PaymentStatus,
    amount: String,
    paidAtMillis: Long,
    note: String,
  ) {
    viewModelScope.launch {
      repository.setPaymentForHijriMonth(
        memberId = memberId,
        hijriMonthKey = hijriMonthKey,
        status = status,
        amount = amount,
        paidAtMillis = paidAtMillis,
        note = note,
      )
      _messages.send(
        TiffinMessage.Info("Saved #$tiffinNumber ($memberName) money: ${status.label}")
      )
    }
  }

  fun deleteMember(memberId: Long, name: String, tiffinNumber: String) {
    viewModelScope.launch {
      val deleted = repository.deleteMember(memberId)
      if (deleted != null) {
        pendingUndo = UndoableAction.RestoreMember(deleted)
        _messages.send(
          TiffinMessage.Undoable("Removed #$tiffinNumber ($name) from list")
        )
      }
    }
  }

  fun resetActiveDateToPending() {
    val state = uiState.value
    if (state.dateFilterMode == DateFilterMode.ALL_HISTORY) return
    val targetDateKey = state.activeDateKey
    viewModelScope.launch {
      val removedLogs = repository.resetDateLogs(targetDateKey)
      if (removedLogs.isNotEmpty()) {
        pendingUndo = UndoableAction.RestoreDateLogs(removedLogs)
        _messages.send(
          TiffinMessage.Undoable(
            "Reset ${DateTimeUtils.formatDateKeyFriendly(targetDateKey, nowProvider(), timeZoneProvider())} to Not Submitted"
          )
        )
      }
    }
  }

  fun resetSelectedHijriMonthPayments() {
    val targetMonth = uiState.value.selectedHijriMonth
    viewModelScope.launch {
      val removed = repository.resetMonthPayments(targetMonth.monthKey)
      if (removed.isNotEmpty()) {
        pendingUndo = UndoableAction.RestoreMonthPayments(removed)
        _messages.send(
          TiffinMessage.Undoable("Reset ${targetMonth.formattedTitle()} to Not Received")
        )
      }
    }
  }

  fun undoLastAction() {
    val action = pendingUndo ?: return
    pendingUndo = null
    viewModelScope.launch {
      when (action) {
        is UndoableAction.RestoreLogState ->
          repository.restoreDailyLogState(action.memberId, action.dateKey, action.previousLog)
        is UndoableAction.RestorePaymentState ->
          repository.restoreMonthlyPaymentState(
            action.memberId,
            action.hijriMonthKey,
            action.previousPayment,
          )
        is UndoableAction.RestoreMember ->
          repository.restoreMember(action.backup)
        is UndoableAction.RestoreDateLogs ->
          repository.restoreDateLogs(action.logs)
        is UndoableAction.RestoreMonthPayments ->
          repository.restoreMonthPayments(action.payments)
      }
    }
  }

  fun buildShareTextReport(): String {
    val state = uiState.value
    val tz = timeZoneProvider()
    return if (state.activeSection == AppSection.MONTHLY_PAYMENT) {
      ExportFormatter.formatMonthlyPaymentSummary(
        entries = state.paymentEntries,
        hijriMonthLabel = state.selectedHijriMonth.formattedTitle(),
        timeZone = tz,
      )
    } else {
      val scopeLabel =
        when (state.dateFilterMode) {
          DateFilterMode.TODAY ->
            "${state.activeHijriDateLabel} (${DateTimeUtils.formatDateKey(state.activeDateKey, tz)})"
          DateFilterMode.SPECIFIC_DATE ->
            "${state.activeHijriDateLabel} (${DateTimeUtils.formatDateKey(state.activeDateKey, tz)})"
          DateFilterMode.ALL_HISTORY -> "All History"
        }
      ExportFormatter.formatShareSummary(
        entries = state.entries,
        scopeLabel = scopeLabel,
        timeZone = tz,
      )
    }
  }

  fun buildCsvReport(): String {
    val state = uiState.value
    val tz = timeZoneProvider()
    return if (state.activeSection == AppSection.MONTHLY_PAYMENT) {
      ExportFormatter.formatMonthlyPaymentCsv(state.paymentEntries, tz)
    } else {
      ExportFormatter.formatCsv(state.entries, tz)
    }
  }

  private fun computeSummary(list: List<TiffinEntry>): TiffinSummary {
    var submitted = 0
    var notSubmitted = 0
    for (entry in list) {
      when (entry.status) {
        TiffinStatus.SUBMITTED -> submitted++
        TiffinStatus.NOT_SUBMITTED -> notSubmitted++
      }
    }
    return TiffinSummary(
      total = list.size,
      submitted = submitted,
      notSubmitted = notSubmitted,
    )
  }

  private fun computePaymentSummary(list: List<MonthlyPaymentEntry>): PaymentSummary {
    var received = 0
    var notReceived = 0
    var collected = 0.0
    for (entry in list) {
      when (entry.status) {
        PaymentStatus.RECEIVED -> {
          received++
          val numeric = entry.amount.replace(",", "").trim().toDoubleOrNull()
          if (numeric != null && numeric > 0.0) collected += numeric
        }
        PaymentStatus.NOT_RECEIVED -> notReceived++
      }
    }
    return PaymentSummary(
      total = list.size,
      received = received,
      notReceived = notReceived,
      collectedTotal = collected,
    )
  }

  private fun sortEntries(entries: List<TiffinEntry>, sortOption: SortOption): List<TiffinEntry> {
    return when (sortOption) {
      SortOption.TIFFIN_NUMBER_ASC ->
        entries.sortedWith { a, b ->
          val numCmp = DateTimeUtils.naturalTiffinNumberComparator.compare(a.tiffinNumber, b.tiffinNumber)
          if (numCmp != 0) numCmp else b.dateKey.compareTo(a.dateKey)
        }
      SortOption.NAME_ASC ->
        entries.sortedWith(
          compareBy<TiffinEntry> { it.name.lowercase() }
            .thenByDescending { it.dateKey }
        )
      SortOption.NEWEST_FIRST ->
        entries.sortedWith(
          compareByDescending<TiffinEntry> { it.dateTimeMillis ?: Long.MIN_VALUE }
            .thenByDescending { it.dateKey }
            .thenBy { it.memberId }
        )
      SortOption.OLDEST_FIRST ->
        entries.sortedWith(
          compareBy<TiffinEntry> { it.dateTimeMillis ?: Long.MAX_VALUE }
            .thenBy { it.dateKey }
            .thenBy { it.memberId }
        )
    }
  }

  private fun sortPaymentEntries(
    entries: List<MonthlyPaymentEntry>,
    sortOption: SortOption,
  ): List<MonthlyPaymentEntry> {
    return when (sortOption) {
      SortOption.TIFFIN_NUMBER_ASC ->
        entries.sortedWith { a, b ->
          DateTimeUtils.naturalTiffinNumberComparator.compare(a.tiffinNumber, b.tiffinNumber)
        }
      SortOption.NAME_ASC ->
        entries.sortedBy { it.name.lowercase() }
      SortOption.NEWEST_FIRST ->
        entries.sortedByDescending { it.paidAtMillis ?: Long.MIN_VALUE }
      SortOption.OLDEST_FIRST ->
        entries.sortedBy { it.paidAtMillis ?: Long.MAX_VALUE }
    }
  }

  private data class DailyCriteria(
    val activeSection: AppSection,
    val searchQuery: String,
    val statusFilter: StatusFilter,
    val dateFilterMode: DateFilterMode,
    val selectedDateKey: String,
  )

  private data class ExtraCriteria(
    val sortOption: SortOption,
    val hijriMonth: HijriMonthYear,
    val paymentFilter: PaymentFilter,
  )

  companion object {
    fun factory(repository: TiffinRepository): ViewModelProvider.Factory =
      object : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
          return TiffinViewModel(repository) as T
        }
      }
  }
}
