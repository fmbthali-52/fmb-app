package com.fmb.thali.ui.main

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fmb.thali.R
import com.fmb.thali.cloud.CloudApiClient
import com.fmb.thali.cloud.CloudApiException
import com.fmb.thali.cloud.CloudAuthStore
import com.fmb.thali.cloud.CloudSession
import com.fmb.thali.cloud.FlavorConfig
import com.fmb.thali.data.TiffinRepository
import com.fmb.thali.model.AppSection
import com.fmb.thali.model.DateFilterMode
import com.fmb.thali.model.MonthlyPaymentEntry
import com.fmb.thali.model.PaymentFilter
import com.fmb.thali.model.PaymentStatus
import com.fmb.thali.model.PaymentSummary
import com.fmb.thali.model.SortOption
import com.fmb.thali.model.StatusFilter
import com.fmb.thali.model.TiffinEntry
import com.fmb.thali.model.TiffinStatus
import com.fmb.thali.model.TiffinSummary
import com.fmb.thali.ui.cloud.UserAdminSheet
import com.fmb.thali.ui.cloud.performAdminCloudSync
import com.fmb.thali.ui.theme.FMBThaliTheme
import com.fmb.thali.ui.theme.GoldHighlight
import com.fmb.thali.ui.theme.GoldSoftBorder
import com.fmb.thali.ui.theme.GoldSoftContainer
import com.fmb.thali.ui.theme.GoldText
import com.fmb.thali.ui.theme.LocalStatusPalette
import com.fmb.thali.ui.theme.NavyHeader
import com.fmb.thali.ui.theme.NavyHeaderElevated
import com.fmb.thali.util.DateTimeUtils
import com.fmb.thali.util.DawoodiBohraHijriCalendar
import com.fmb.thali.util.HijriMonthYear
import java.text.DecimalFormat
import kotlinx.coroutines.launch

@Composable
fun TiffinTrackerRoute(
  viewModel: TiffinViewModel,
  repository: TiffinRepository,
  onShareTextReport: (String) -> Unit,
  onShareCsvReport: (String) -> Unit,
  modifier: Modifier = Modifier,
  cloudSession: CloudSession? = null,
  cloudApi: CloudApiClient? = null,
  cloudAuthStore: CloudAuthStore? = null,
  onCloudSessionExpired: (String) -> Unit = {},
  onSwitchToCloudLogin: () -> Unit = {},
  onCheckAppUpdate: () -> Unit = {},
  onCloudLogout: () -> Unit = {},
) {
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val snackbarHostState = remember { SnackbarHostState() }
  val scope = rememberCoroutineScope()
  var showSyncSheet by remember { mutableStateOf(false) }
  var showUserAdminSheet by remember { mutableStateOf(false) }

  LaunchedEffect(viewModel) {
    viewModel.messages.collect { event ->
      val (text, canUndo) =
        when (event) {
          is TiffinMessage.Undoable -> event.message to true
          is TiffinMessage.Info -> event.message to false
        }
      snackbarHostState.currentSnackbarData?.dismiss()
      val result = snackbarHostState.showSnackbar(
        message = text,
        actionLabel = if (canUndo) "Undo" else null,
        duration = if (canUndo) SnackbarDuration.Long else SnackbarDuration.Short,
      )
      if (result == SnackbarResult.ActionPerformed && canUndo) {
        viewModel.undoLastAction()
      }
    }
  }

  TiffinTrackerScreen(
    uiState = uiState,
    snackbarHostState = snackbarHostState,
    onSectionChange = viewModel::onSectionChange,
    onSearchQueryChange = viewModel::onSearchQueryChange,
    onStatusFilterChange = viewModel::onStatusFilterChange,
    onPaymentFilterChange = viewModel::onPaymentFilterChange,
    onSelectToday = viewModel::onSelectToday,
    onSelectDateKey = viewModel::onSelectDateKey,
    onShiftDate = viewModel::onShiftDate,
    onSelectHistory = viewModel::onSelectHistory,
    onShiftHijriMonth = viewModel::onShiftHijriMonth,
    onSelectCurrentHijriMonth = viewModel::onSelectCurrentHijriMonth,
    onSortOptionChange = viewModel::onSortOptionChange,
    onSaveEntry = viewModel::saveEntry,
    onToggleEntryStatus = viewModel::toggleEntryStatus,
    onToggleEntryPayment = { entry ->
      viewModel.togglePaymentForMonth(
        memberId = entry.memberId,
        memberName = entry.name,
        tiffinNumber = entry.tiffinNumber,
        hijriMonthKey = entry.hijriMonthKey,
        currentStatus = entry.paymentStatus,
        amount = entry.paymentAmount,
      )
    },
    onToggleMonthlyPayment = { pEntry ->
      viewModel.togglePaymentForMonth(
        memberId = pEntry.memberId,
        memberName = pEntry.name,
        tiffinNumber = pEntry.tiffinNumber,
        hijriMonthKey = pEntry.hijriMonthKey,
        currentStatus = pEntry.status,
        amount = pEntry.amount,
      )
    },
    onSaveMonthlyPaymentDetails = { pEntry, status, amount, paidAtMillis, note ->
      viewModel.saveMonthlyPaymentDetails(
        memberId = pEntry.memberId,
        memberName = pEntry.name,
        tiffinNumber = pEntry.tiffinNumber,
        hijriMonthKey = pEntry.hijriMonthKey,
        status = status,
        amount = amount,
        paidAtMillis = paidAtMillis,
        note = note,
      )
    },
    onDeleteMember = { memberId, name, number ->
      viewModel.deleteMember(memberId, name, number)
    },
    onResetActiveDate = viewModel::resetActiveDateToPending,
    onResetSelectedHijriMonth = viewModel::resetSelectedHijriMonthPayments,
    onShareTextReport = { onShareTextReport(viewModel.buildShareTextReport()) },
    onShareCsvReport = { onShareCsvReport(viewModel.buildCsvReport()) },
    onOpenSync = { showSyncSheet = true },
    onOpenAccount = if (cloudSession != null) { { showUserAdminSheet = true } } else null,
    isCloudAdmin = cloudSession?.isCloudAdmin == true,
    modifier = modifier,
    defaultSheetTimestamp = viewModel::defaultSheetTimestampMillis,
  )

  if (showSyncSheet) {
    SyncSheet(
      repository = repository,
      initialDateKey = uiState.activeDateKey,
      todayDateKey = DateTimeUtils.toDateKey(System.currentTimeMillis()),
      totalMembers = uiState.totalMembersCount,
      totalLogs = uiState.totalLogsCount,
      totalPayments = uiState.totalPaymentsCount,
      onSyncCompletedMessage = { message ->
        scope.launch {
          snackbarHostState.currentSnackbarData?.dismiss()
          snackbarHostState.showSnackbar(message = message, duration = SnackbarDuration.Short)
        }
      },
      onDismiss = { showSyncSheet = false },
      cloudSession = cloudSession,
      onCloudSyncNow =
        if (cloudSession?.isCloudAdmin == true && cloudApi != null && cloudAuthStore != null) {
          {
            val res = performAdminCloudSync(cloudApi, cloudAuthStore, repository, cloudSession)
            val err = res.exceptionOrNull() as? CloudApiException
            if (err?.statusCode == 401) {
              showSyncSheet = false
              onCloudSessionExpired(err.message)
            }
            res
          }
        } else {
          null
        },
      onOpenCloudLogin = {
        showSyncSheet = false
        onSwitchToCloudLogin()
      },
    )
  }

  if (showUserAdminSheet && cloudSession != null && cloudApi != null && cloudAuthStore != null) {
    UserAdminSheet(
      session = cloudSession,
      cloudApi = cloudApi,
      authStore = cloudAuthStore,
      repository = repository,
      onSyncCompletedMessage = { message ->
        scope.launch {
          snackbarHostState.currentSnackbarData?.dismiss()
          snackbarHostState.showSnackbar(message = message, duration = SnackbarDuration.Short)
        }
      },
      onSessionExpired = { reason ->
        showUserAdminSheet = false
        onCloudSessionExpired(reason)
      },
      onSwitchToCloudLogin = {
        showUserAdminSheet = false
        onSwitchToCloudLogin()
      },
      onCheckAppUpdate = {
        showUserAdminSheet = false
        onCheckAppUpdate()
      },
      onLogout = {
        showUserAdminSheet = false
        onCloudLogout()
      },
      onDismiss = { showUserAdminSheet = false },
    )
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TiffinTrackerScreen(
  uiState: TiffinUiState,
  snackbarHostState: SnackbarHostState,
  onSectionChange: (AppSection) -> Unit,
  onSearchQueryChange: (String) -> Unit,
  onStatusFilterChange: (StatusFilter) -> Unit,
  onPaymentFilterChange: (PaymentFilter) -> Unit,
  onSelectToday: () -> Unit,
  onSelectDateKey: (String) -> Unit,
  onShiftDate: (Int) -> Unit,
  onSelectHistory: () -> Unit,
  onShiftHijriMonth: (Int) -> Unit,
  onSelectCurrentHijriMonth: () -> Unit,
  onSortOptionChange: (SortOption) -> Unit,
  onSaveEntry: (
    editingEntry: TiffinEntry?,
    name: String,
    tiffinNumber: String,
    status: TiffinStatus,
    dateTimeMillis: Long,
    note: String,
    paymentStatus: PaymentStatus,
    paymentAmount: String,
  ) -> Unit,
  onToggleEntryStatus: (TiffinEntry) -> Unit,
  onToggleEntryPayment: (TiffinEntry) -> Unit,
  onToggleMonthlyPayment: (MonthlyPaymentEntry) -> Unit,
  onSaveMonthlyPaymentDetails: (
    entry: MonthlyPaymentEntry,
    status: PaymentStatus,
    amount: String,
    paidAtMillis: Long,
    note: String,
  ) -> Unit,
  onDeleteMember: (memberId: Long, name: String, tiffinNumber: String) -> Unit,
  onResetActiveDate: () -> Unit,
  onResetSelectedHijriMonth: () -> Unit,
  onShareTextReport: () -> Unit,
  onShareCsvReport: () -> Unit,
  onOpenSync: () -> Unit,
  modifier: Modifier = Modifier,
  onOpenAccount: (() -> Unit)? = null,
  isCloudAdmin: Boolean = false,
  defaultSheetTimestamp: () -> Long = { System.currentTimeMillis() },
) {
  var showEntrySheet by remember { mutableStateOf(false) }
  var editingEntry by remember { mutableStateOf<TiffinEntry?>(null) }
  var editingPaymentEntry by remember { mutableStateOf<MonthlyPaymentEntry?>(null) }
  var sheetInitialTimestamp by remember { mutableLongStateOf(System.currentTimeMillis()) }

  var showSortMenu by remember { mutableStateOf(false) }
  var showShareMenu by remember { mutableStateOf(false) }
  var showHijriCalendarDialog by remember { mutableStateOf(false) }
  var pendingDeleteMember by remember { mutableStateOf<Triple<Long, String, String>?>(null) }
  var showResetConfirm by remember { mutableStateOf(false) }

  val todayDateKey = DateTimeUtils.toDateKey(System.currentTimeMillis())

  fun openNewEntrySheet() {
    editingEntry = null
    sheetInitialTimestamp = defaultSheetTimestamp()
    showEntrySheet = true
  }

  fun openEditEntrySheet(entry: TiffinEntry) {
    editingEntry = entry
    sheetInitialTimestamp =
      entry.dateTimeMillis ?: run {
        val (h, m) = DateTimeUtils.extractHourAndMinute(System.currentTimeMillis())
        DateTimeUtils.combineDateKeyAndTime(entry.dateKey, h, m)
      }
    showEntrySheet = true
  }

  val hasActiveItems =
    if (uiState.activeSection == AppSection.DAILY_TIFFIN) {
      uiState.entries.isNotEmpty()
    } else {
      uiState.paymentEntries.isNotEmpty()
    }
  val canResetCurrentScope =
    if (uiState.activeSection == AppSection.DAILY_TIFFIN) {
      uiState.hasLoggedEntriesForActiveDate
    } else {
      uiState.hasLoggedPaymentsForSelectedMonth
    }

  Scaffold(
    modifier = modifier.fillMaxSize(),
    containerColor = MaterialTheme.colorScheme.background,
    snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
    topBar = {
      TopAppBar(
        colors = TopAppBarDefaults.topAppBarColors(
          containerColor = NavyHeader,
          titleContentColor = GoldHighlight,
          actionIconContentColor = Color(0xFFF6EED4),
        ),
        title = {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Surface(
              shape = RoundedCornerShape(10.dp),
              color = NavyHeaderElevated,
              border = BorderStroke(1.dp, GoldHighlight.copy(alpha = 0.45f)),
              modifier = Modifier.size(34.dp),
            ) {
              Box(contentAlignment = Alignment.Center) {
                Icon(
                  painter = painterResource(
                    if (uiState.activeSection == AppSection.DAILY_TIFFIN) {
                      R.drawable.ic_tiffin_box
                    } else {
                      R.drawable.ic_payments
                    }
                  ),
                  contentDescription = null,
                  tint = GoldHighlight,
                  modifier = Modifier.size(20.dp),
                )
              }
            }
            Column {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                Text(
                  text = FlavorConfig.appDisplayName,
                  style = MaterialTheme.typography.titleMedium,
                  fontWeight = FontWeight.Bold,
                  color = GoldHighlight,
                )
                Surface(
                  shape = RoundedCornerShape(6.dp),
                  color = NavyHeaderElevated,
                  border = BorderStroke(0.8.dp, GoldHighlight.copy(alpha = 0.5f)),
                ) {
                  Text(
                    text = "v1.1",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = Color(0xFFF5ECD0),
                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                  )
                }
              }
              val subtitleText =
                if (uiState.activeSection == AppSection.MONTHLY_PAYMENT) {
                  "${uiState.selectedHijriMonth.arabicMonthName} • ${uiState.selectedHijriMonth.formattedTitle()}"
                } else if (uiState.dateFilterMode == DateFilterMode.ALL_HISTORY) {
                  "All Logged History"
                } else {
                  val hijriShort =
                    DawoodiBohraHijriCalendar.fromDateKey(uiState.activeDateKey).formattedShort()
                  "$hijriShort • ${DateTimeUtils.formatDateKey(uiState.activeDateKey)}"
                }
              Text(
                text = subtitleText,
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFFDAD4C4),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }
        },
        actions = {
          if (onOpenAccount != null) {
            IconButton(
              onClick = onOpenAccount,
              modifier = Modifier
                .size(40.dp)
                .testTag("account_button"),
            ) {
              Icon(
                painter = painterResource(R.drawable.ic_person),
                contentDescription = "Account and User Admin",
                tint = if (isCloudAdmin) GoldHighlight else Color(0xFFF6EED4),
              )
            }
          }

          IconButton(
            onClick = onOpenSync,
            modifier = Modifier
              .size(40.dp)
              .testTag("sync_button"),
          ) {
            Icon(
              painter = painterResource(R.drawable.ic_sync),
              contentDescription = "Sync via Cloud, File, Bluetooth or Wi-Fi",
            )
          }

          Box {
            IconButton(
              onClick = { showSortMenu = true },
              modifier = Modifier.size(40.dp),
            ) {
              Icon(
                painter = painterResource(R.drawable.ic_sort),
                contentDescription = "Sort entries",
              )
            }
            DropdownMenu(
              expanded = showSortMenu,
              onDismissRequest = { showSortMenu = false },
            ) {
              SortOption.entries.forEach { option ->
                DropdownMenuItem(
                  text = {
                    Text(
                      text = option.label,
                      fontWeight = if (uiState.sortOption == option) {
                        FontWeight.Bold
                      } else {
                        FontWeight.Normal
                      },
                    )
                  },
                  trailingIcon = {
                    if (uiState.sortOption == option) {
                      Icon(
                        painter = painterResource(R.drawable.ic_check_circle),
                        contentDescription = "Selected",
                        tint = GoldText,
                        modifier = Modifier.size(18.dp),
                      )
                    }
                  },
                  onClick = {
                    onSortOptionChange(option)
                    showSortMenu = false
                  },
                )
              }
            }
          }

          Box {
            IconButton(
              onClick = { showShareMenu = true },
              enabled = hasActiveItems || canResetCurrentScope,
            ) {
              Icon(
                painter = painterResource(R.drawable.ic_share),
                contentDescription = "Share, export, or reset",
              )
            }
            DropdownMenu(
              expanded = showShareMenu,
              onDismissRequest = { showShareMenu = false },
            ) {
              DropdownMenuItem(
                text = { Text("Share Text Summary") },
                enabled = hasActiveItems,
                onClick = {
                  showShareMenu = false
                  onShareTextReport()
                },
              )
              DropdownMenuItem(
                text = { Text("Export CSV File") },
                enabled = hasActiveItems,
                onClick = {
                  showShareMenu = false
                  onShareCsvReport()
                },
              )
              if (canResetCurrentScope) {
                DropdownMenuItem(
                  text = {
                    Text(
                      text = if (uiState.activeSection == AppSection.DAILY_TIFFIN) {
                        "Reset Day to Not Submitted"
                      } else {
                        "Reset Month to Not Received"
                      },
                      color = MaterialTheme.colorScheme.error,
                    )
                  },
                  onClick = {
                    showShareMenu = false
                    showResetConfirm = true
                  },
                )
              }
            }
          }
        },
      )
    },
    bottomBar = {
      Column {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, thickness = 0.8.dp)
        NavigationBar(
          containerColor = Color.White,
          tonalElevation = 0.dp,
        ) {
          val navColors = NavigationBarItemDefaults.colors(
            selectedIconColor = GoldText,
            selectedTextColor = GoldText,
            indicatorColor = GoldSoftContainer,
            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          NavigationBarItem(
            selected = uiState.activeSection == AppSection.DAILY_TIFFIN,
            onClick = { onSectionChange(AppSection.DAILY_TIFFIN) },
            colors = navColors,
            icon = {
              Icon(
                painter = painterResource(R.drawable.ic_tiffin_box),
                contentDescription = null,
                modifier = Modifier.size(22.dp),
              )
            },
            label = { Text("Daily Tiffins", fontWeight = FontWeight.SemiBold) },
            modifier = Modifier.testTag("nav_daily_tiffin"),
          )
          NavigationBarItem(
            selected = uiState.activeSection == AppSection.MONTHLY_PAYMENT,
            onClick = { onSectionChange(AppSection.MONTHLY_PAYMENT) },
            colors = navColors,
            icon = {
              Icon(
                painter = painterResource(R.drawable.ic_payments),
                contentDescription = null,
                modifier = Modifier.size(22.dp),
              )
            },
            label = { Text("Monthly Money", fontWeight = FontWeight.SemiBold) },
            modifier = Modifier.testTag("nav_monthly_money"),
          )
        }
      }
    },
    floatingActionButton = {
      FloatingActionButton(
        onClick = { openNewEntrySheet() },
        shape = RoundedCornerShape(16.dp),
        containerColor = NavyHeader,
        contentColor = GoldHighlight,
        elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 4.dp),
        modifier = Modifier
          .size(54.dp)
          .testTag("fab_add_tiffin"),
      ) {
        Icon(
          painter = painterResource(R.drawable.ic_add),
          contentDescription = "Add Tiffin",
          modifier = Modifier.size(26.dp),
        )
      }
    },
  ) { innerPadding ->
    Column(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding),
    ) {
      if (uiState.activeSection == AppSection.DAILY_TIFFIN) {
        SummaryDashboardRow(
          summary = uiState.summary,
          selectedFilter = uiState.statusFilter,
          onSelectFilter = onStatusFilterChange,
          modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
        )

        DateNavigationRow(
          dateFilterMode = uiState.dateFilterMode,
          activeDateKey = uiState.activeDateKey,
          onSelectToday = onSelectToday,
          onShiftDate = onShiftDate,
          onOpenHijriCalendar = { showHijriCalendarDialog = true },
          onSelectHistory = onSelectHistory,
          modifier = Modifier.padding(horizontal = 14.dp),
        )
      } else {
        PaymentSummaryDashboardRow(
          summary = uiState.paymentSummary,
          selectedFilter = uiState.paymentFilter,
          onSelectFilter = onPaymentFilterChange,
          modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
        )

        HijriMonthNavigationRow(
          hijriMonth = uiState.selectedHijriMonth,
          onShiftMonth = onShiftHijriMonth,
          onSelectCurrentMonth = onSelectCurrentHijriMonth,
          modifier = Modifier.padding(horizontal = 14.dp),
        )
      }

      CompactSearchField(
        value = uiState.searchQuery,
        onValueChange = onSearchQueryChange,
        placeholder = if (uiState.activeSection == AppSection.DAILY_TIFFIN) {
          "Search name or tiffin no..."
        } else {
          "Search name, tiffin no., or amount..."
        },
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 14.dp, vertical = 5.dp),
      )

      when {
        uiState.isLoading -> {
          Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
          ) {
            CircularProgressIndicator(color = GoldText)
          }
        }
        uiState.activeSection == AppSection.DAILY_TIFFIN -> {
          if (uiState.entries.isEmpty()) {
            EmptyEntriesView(
              hasAnyMembers = uiState.totalMembersCount > 0,
              isHistoryMode = uiState.dateFilterMode == DateFilterMode.ALL_HISTORY,
              hasActiveFilters =
                uiState.searchQuery.isNotBlank() ||
                  uiState.statusFilter != StatusFilter.ALL,
              onClearFilters = {
                onSearchQueryChange("")
                onStatusFilterChange(StatusFilter.ALL)
              },
              onSwitchToToday = onSelectToday,
              onAddEntry = { openNewEntrySheet() },
              modifier = Modifier.fillMaxSize(),
            )
          } else {
            LazyColumn(
              modifier = Modifier
                .fillMaxSize()
                .testTag("entries_list"),
              contentPadding = PaddingValues(
                start = 14.dp,
                end = 14.dp,
                top = 4.dp,
                bottom = 86.dp,
              ),
              verticalArrangement = Arrangement.spacedBy(9.dp),
            ) {
              items(uiState.entries, key = { it.listKey }) { entry ->
                TiffinEntryCard(
                  entry = entry,
                  showDatePrefix = uiState.dateFilterMode == DateFilterMode.ALL_HISTORY,
                  onClick = { openEditEntrySheet(entry) },
                  onToggleStatus = { onToggleEntryStatus(entry) },
                  onEdit = { openEditEntrySheet(entry) },
                  onRequestDelete = {
                    pendingDeleteMember = Triple(entry.memberId, entry.name, entry.tiffinNumber)
                  },
                  modifier = Modifier.animateItem(),
                )
              }
            }
          }
        }
        else -> {
          if (uiState.paymentEntries.isEmpty()) {
            EmptyEntriesView(
              hasAnyMembers = uiState.totalMembersCount > 0,
              isHistoryMode = false,
              hasActiveFilters =
                uiState.searchQuery.isNotBlank() ||
                  uiState.paymentFilter != PaymentFilter.ALL,
              onClearFilters = {
                onSearchQueryChange("")
                onPaymentFilterChange(PaymentFilter.ALL)
              },
              onSwitchToToday = {},
              onAddEntry = { openNewEntrySheet() },
              modifier = Modifier.fillMaxSize(),
            )
          } else {
            LazyColumn(
              modifier = Modifier
                .fillMaxSize()
                .testTag("payments_list"),
              contentPadding = PaddingValues(
                start = 14.dp,
                end = 14.dp,
                top = 4.dp,
                bottom = 86.dp,
              ),
              verticalArrangement = Arrangement.spacedBy(9.dp),
            ) {
              items(
                uiState.paymentEntries,
                key = { "pay_${it.memberId}_${it.hijriMonthKey}" },
              ) { pEntry ->
                MonthlyPaymentCard(
                  entry = pEntry,
                  hijriMonthTitle = uiState.selectedHijriMonth.formattedTitle(),
                  onClick = { editingPaymentEntry = pEntry },
                  onTogglePayment = { onToggleMonthlyPayment(pEntry) },
                  onEdit = { editingPaymentEntry = pEntry },
                  onRequestDelete = {
                    pendingDeleteMember = Triple(pEntry.memberId, pEntry.name, pEntry.tiffinNumber)
                  },
                  modifier = Modifier.animateItem(),
                )
              }
            }
          }
        }
      }
    }
  }

  if (showEntrySheet) {
    TiffinEntrySheet(
      editingEntry = editingEntry,
      initialDateTimeMillis = sheetInitialTimestamp,
      todayDateKey = todayDateKey,
      onDismiss = { showEntrySheet = false },
      onSave = { name, number, status, dtMillis, note, payStatus, payAmount ->
        onSaveEntry(editingEntry, name, number, status, dtMillis, note, payStatus, payAmount)
        showEntrySheet = false
      },
      onDelete = { entry ->
        showEntrySheet = false
        onDeleteMember(entry.memberId, entry.name, entry.tiffinNumber)
      },
    )
  }

  editingPaymentEntry?.let { target ->
    MonthlyPaymentEditDialog(
      entry = target,
      hijriMonthTitle = uiState.selectedHijriMonth.formattedTitle(),
      onDismiss = { editingPaymentEntry = null },
      onSave = { status, amount, paidAtMillis, note ->
        onSaveMonthlyPaymentDetails(target, status, amount, paidAtMillis, note)
        editingPaymentEntry = null
      },
    )
  }

  if (showHijriCalendarDialog) {
    HijriCalendarDialog(
      initialDateKey = uiState.activeDateKey,
      todayDateKey = todayDateKey,
      onSelectDateKey = { pickedKey ->
        onSelectDateKey(pickedKey)
        showHijriCalendarDialog = false
      },
      onDismiss = { showHijriCalendarDialog = false },
    )
  }

  pendingDeleteMember?.let { (memberId, name, number) ->
    AlertDialog(
      onDismissRequest = { pendingDeleteMember = null },
      title = { Text("Remove From Tiffin List?") },
      text = {
        Text("Remove #$number ($name) from your daily list, payment tracker, and history?")
      },
      confirmButton = {
        TextButton(
          onClick = {
            pendingDeleteMember = null
            onDeleteMember(memberId, name, number)
          },
          colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
        ) {
          Text("Remove")
        }
      },
      dismissButton = {
        TextButton(onClick = { pendingDeleteMember = null }) {
          Text("Cancel")
        }
      },
    )
  }

  if (showResetConfirm) {
    val isDaily = uiState.activeSection == AppSection.DAILY_TIFFIN
    val targetLabel =
      if (isDaily) {
        DateTimeUtils.formatDateKeyFriendly(uiState.activeDateKey)
      } else {
        uiState.selectedHijriMonth.formattedTitle()
      }
    AlertDialog(
      onDismissRequest = { showResetConfirm = false },
      title = { Text("Reset $targetLabel?") },
      text = {
        Text(
          if (isDaily) {
            "Mark all tiffins for $targetLabel back to Not Submitted?"
          } else {
            "Mark all monthly money entries for $targetLabel back to Not Received?"
          }
        )
      },
      confirmButton = {
        TextButton(
          onClick = {
            showResetConfirm = false
            if (isDaily) onResetActiveDate() else onResetSelectedHijriMonth()
          },
          colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
        ) {
          Text("Reset")
        }
      },
      dismissButton = {
        TextButton(onClick = { showResetConfirm = false }) {
          Text("Cancel")
        }
      },
    )
  }
}

@Composable
private fun CompactSearchField(
  value: String,
  onValueChange: (String) -> Unit,
  placeholder: String,
  modifier: Modifier = Modifier,
) {
  Surface(
    modifier = modifier.height(40.dp),
    shape = RoundedCornerShape(11.dp),
    color = Color.White,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    shadowElevation = 0.5.dp,
  ) {
    Row(
      modifier = Modifier
        .fillMaxSize()
        .padding(horizontal = 12.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Icon(
        painter = painterResource(R.drawable.ic_search),
        contentDescription = null,
        tint = GoldText,
        modifier = Modifier.size(17.dp),
      )
      Box(
        modifier = Modifier.weight(1f),
        contentAlignment = Alignment.CenterStart,
      ) {
        if (value.isEmpty()) {
          Text(
            text = placeholder,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        BasicTextField(
          value = value,
          onValueChange = onValueChange,
          singleLine = true,
          textStyle = MaterialTheme.typography.bodySmall.copy(
            color = MaterialTheme.colorScheme.onSurface,
            fontSize = 13.5.sp,
          ),
          cursorBrush = SolidColor(NavyHeader),
          modifier = Modifier
            .fillMaxWidth()
            .testTag("search_input"),
        )
      }
      if (value.isNotEmpty()) {
        IconButton(
          onClick = { onValueChange("") },
          modifier = Modifier.size(24.dp),
        ) {
          Icon(
            painter = painterResource(R.drawable.ic_close),
            contentDescription = "Clear search",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(16.dp),
          )
        }
      }
    }
  }
}

@Composable
private fun SummaryDashboardRow(
  summary: TiffinSummary,
  selectedFilter: StatusFilter,
  onSelectFilter: (StatusFilter) -> Unit,
  modifier: Modifier = Modifier,
) {
  val statusPalette = LocalStatusPalette.current
  Row(
    modifier = modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    SummaryStatCard(
      label = "Total",
      count = summary.total,
      selected = selectedFilter == StatusFilter.ALL,
      containerColor = Color.White,
      selectedContainerColor = GoldSoftContainer,
      contentColor = NavyHeader,
      selectedContentColor = GoldText,
      borderColor = GoldSoftBorder,
      onClick = { onSelectFilter(StatusFilter.ALL) },
      modifier = Modifier
        .weight(1f)
        .testTag("filter_all"),
    )
    SummaryStatCard(
      label = "Submitted",
      count = summary.submitted,
      selected = selectedFilter == StatusFilter.SUBMITTED,
      containerColor = Color.White,
      selectedContainerColor = statusPalette.submittedContainer,
      contentColor = statusPalette.submittedContent,
      selectedContentColor = statusPalette.submittedContent,
      borderColor = statusPalette.submittedBorder,
      onClick = { onSelectFilter(StatusFilter.SUBMITTED) },
      modifier = Modifier
        .weight(1f)
        .testTag("filter_submitted"),
    )
    SummaryStatCard(
      label = "Not Submitted",
      count = summary.notSubmitted,
      selected = selectedFilter == StatusFilter.NOT_SUBMITTED,
      containerColor = Color.White,
      selectedContainerColor = statusPalette.notSubmittedContainer,
      contentColor = statusPalette.notSubmittedContent,
      selectedContentColor = statusPalette.notSubmittedContent,
      borderColor = statusPalette.notSubmittedBorder,
      onClick = { onSelectFilter(StatusFilter.NOT_SUBMITTED) },
      modifier = Modifier
        .weight(1f)
        .testTag("filter_not_submitted"),
    )
  }
}

@Composable
private fun PaymentSummaryDashboardRow(
  summary: PaymentSummary,
  selectedFilter: PaymentFilter,
  onSelectFilter: (PaymentFilter) -> Unit,
  modifier: Modifier = Modifier,
) {
  val statusPalette = LocalStatusPalette.current
  Column(
    modifier = modifier.fillMaxWidth(),
    verticalArrangement = Arrangement.spacedBy(5.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      SummaryStatCard(
        label = "Total",
        count = summary.total,
        selected = selectedFilter == PaymentFilter.ALL,
        containerColor = Color.White,
        selectedContainerColor = GoldSoftContainer,
        contentColor = NavyHeader,
        selectedContentColor = GoldText,
        borderColor = GoldSoftBorder,
        onClick = { onSelectFilter(PaymentFilter.ALL) },
        modifier = Modifier.weight(1f),
      )
      SummaryStatCard(
        label = "Received",
        count = summary.received,
        selected = selectedFilter == PaymentFilter.RECEIVED,
        containerColor = Color.White,
        selectedContainerColor = statusPalette.submittedContainer,
        contentColor = statusPalette.submittedContent,
        selectedContentColor = statusPalette.submittedContent,
        borderColor = statusPalette.submittedBorder,
        onClick = { onSelectFilter(PaymentFilter.RECEIVED) },
        modifier = Modifier.weight(1f),
      )
      SummaryStatCard(
        label = "Not Received",
        count = summary.notReceived,
        selected = selectedFilter == PaymentFilter.NOT_RECEIVED,
        containerColor = Color.White,
        selectedContainerColor = statusPalette.notSubmittedContainer,
        contentColor = statusPalette.notSubmittedContent,
        selectedContentColor = statusPalette.notSubmittedContent,
        borderColor = statusPalette.notSubmittedBorder,
        onClick = { onSelectFilter(PaymentFilter.NOT_RECEIVED) },
        modifier = Modifier.weight(1f),
      )
    }

    if (summary.collectedTotal > 0.0) {
      val formatted = DecimalFormat("#,##0.##").format(summary.collectedTotal)
      Surface(
        shape = RoundedCornerShape(8.dp),
        color = statusPalette.submittedContainer,
        border = BorderStroke(0.8.dp, statusPalette.submittedBorder),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Text(
          text = "Collected this Hijri month: $formatted",
          style = MaterialTheme.typography.labelSmall,
          fontWeight = FontWeight.SemiBold,
          color = statusPalette.submittedContent,
          textAlign = TextAlign.Center,
          modifier = Modifier.padding(vertical = 4.dp, horizontal = 8.dp),
        )
      }
    }
  }
}

@Composable
private fun SummaryStatCard(
  label: String,
  count: Int,
  selected: Boolean,
  containerColor: Color,
  selectedContainerColor: Color,
  contentColor: Color,
  selectedContentColor: Color,
  borderColor: Color,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    modifier = modifier.clickable(onClick = onClick),
    shape = RoundedCornerShape(11.dp),
    color = if (selected) selectedContainerColor else containerColor,
    border = if (selected) {
      BorderStroke(1.5.dp, borderColor)
    } else {
      BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    },
    shadowElevation = if (selected) 1.dp else 0.5.dp,
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp),
      horizontalArrangement = Arrangement.Center,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = count.toString(),
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        color = if (selected) selectedContentColor else contentColor,
      )
      Spacer(modifier = Modifier.width(5.dp))
      Text(
        text = label,
        style = MaterialTheme.typography.labelSmall,
        fontSize = 11.sp,
        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
        color = if (selected) selectedContentColor else MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
private fun DateNavigationRow(
  dateFilterMode: DateFilterMode,
  activeDateKey: String,
  onSelectToday: () -> Unit,
  onShiftDate: (Int) -> Unit,
  onOpenHijriCalendar: () -> Unit,
  onSelectHistory: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val hijriShort = DawoodiBohraHijriCalendar.fromDateKey(activeDateKey).formattedShort()
  val chipColors = FilterChipDefaults.filterChipColors(
    containerColor = Color.White,
    labelColor = MaterialTheme.colorScheme.onSurface,
    iconColor = GoldText,
    selectedContainerColor = GoldSoftContainer,
    selectedLabelColor = GoldText,
    selectedLeadingIconColor = GoldText,
  )
  val chipBorder = FilterChipDefaults.filterChipBorder(
    enabled = true,
    selected = false,
    borderColor = MaterialTheme.colorScheme.outlineVariant,
    selectedBorderColor = GoldSoftBorder,
    selectedBorderWidth = 1.2.dp,
  )

  LazyRow(
    modifier = modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(5.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    if (dateFilterMode != DateFilterMode.ALL_HISTORY) {
      item {
        IconButton(
          onClick = { onShiftDate(-1) },
          modifier = Modifier
            .size(32.dp)
            .testTag("prev_day_button"),
        ) {
          Icon(
            painter = painterResource(R.drawable.ic_chevron_left),
            contentDescription = "Previous day",
            tint = NavyHeader,
          )
        }
      }
    }

    item {
      val centerLabel =
        if (dateFilterMode == DateFilterMode.ALL_HISTORY) {
          "Today"
        } else {
          DateTimeUtils.formatDayNavLabel(activeDateKey)
        }
      val isDaySelected = dateFilterMode != DateFilterMode.ALL_HISTORY
      FilterChip(
        selected = isDaySelected,
        onClick = onSelectToday,
        colors = chipColors,
        border = FilterChipDefaults.filterChipBorder(
          enabled = true,
          selected = isDaySelected,
          borderColor = MaterialTheme.colorScheme.outlineVariant,
          selectedBorderColor = GoldSoftBorder,
          selectedBorderWidth = 1.2.dp,
        ),
        label = {
          Text(
            text = centerLabel,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (isDaySelected) FontWeight.SemiBold else FontWeight.Normal,
          )
        },
        modifier = Modifier
          .height(32.dp)
          .testTag("chip_today"),
      )
    }

    if (dateFilterMode != DateFilterMode.ALL_HISTORY) {
      item {
        IconButton(
          onClick = { onShiftDate(1) },
          modifier = Modifier
            .size(32.dp)
            .testTag("next_day_button"),
        ) {
          Icon(
            painter = painterResource(R.drawable.ic_chevron_right),
            contentDescription = "Next day",
            tint = NavyHeader,
          )
        }
      }
    }

    item {
      val dateLabel =
        if (dateFilterMode == DateFilterMode.SPECIFIC_DATE) {
          hijriShort
        } else {
          "Hijri Calendar"
        }
      FilterChip(
        selected = dateFilterMode == DateFilterMode.SPECIFIC_DATE,
        onClick = onOpenHijriCalendar,
        colors = chipColors,
        border = FilterChipDefaults.filterChipBorder(
          enabled = true,
          selected = dateFilterMode == DateFilterMode.SPECIFIC_DATE,
          borderColor = MaterialTheme.colorScheme.outlineVariant,
          selectedBorderColor = GoldSoftBorder,
          selectedBorderWidth = 1.2.dp,
        ),
        leadingIcon = {
          Icon(
            painter = painterResource(R.drawable.ic_calendar),
            contentDescription = null,
            modifier = Modifier.size(15.dp),
          )
        },
        label = { Text(dateLabel, style = MaterialTheme.typography.labelMedium) },
        modifier = Modifier
          .height(32.dp)
          .testTag("chip_hijri_calendar"),
      )
    }

    item {
      FilterChip(
        selected = dateFilterMode == DateFilterMode.ALL_HISTORY,
        onClick = onSelectHistory,
        colors = chipColors,
        border = chipBorder,
        leadingIcon = {
          Icon(
            painter = painterResource(R.drawable.ic_history),
            contentDescription = null,
            modifier = Modifier.size(15.dp),
          )
        },
        label = { Text("History", style = MaterialTheme.typography.labelMedium) },
        modifier = Modifier
          .height(32.dp)
          .testTag("chip_history"),
      )
    }
  }
}

@Composable
private fun HijriMonthNavigationRow(
  hijriMonth: HijriMonthYear,
  onShiftMonth: (Int) -> Unit,
  onSelectCurrentMonth: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val gregorianSpan =
    DawoodiBohraHijriCalendar.gregorianRangeLabelForHijriMonth(hijriMonth.year, hijriMonth.month)

  Surface(
    shape = RoundedCornerShape(12.dp),
    color = GoldSoftContainer,
    border = BorderStroke(1.dp, GoldSoftBorder),
    modifier = modifier.fillMaxWidth(),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 4.dp, vertical = 2.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      IconButton(
        onClick = { onShiftMonth(-1) },
        modifier = Modifier
          .size(34.dp)
          .testTag("prev_hijri_month"),
      ) {
        Icon(
          painter = painterResource(R.drawable.ic_chevron_left),
          contentDescription = "Previous Hijri month",
          tint = GoldText,
        )
      }
      Column(
        modifier = Modifier
          .weight(1f)
          .clickable(onClick = onSelectCurrentMonth),
        horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        Text(
          text = hijriMonth.formattedTitle(),
          style = MaterialTheme.typography.labelLarge,
          fontWeight = FontWeight.Bold,
          color = GoldText,
          textAlign = TextAlign.Center,
        )
        Text(
          text = gregorianSpan,
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          textAlign = TextAlign.Center,
        )
      }
      IconButton(
        onClick = { onShiftMonth(1) },
        modifier = Modifier
          .size(34.dp)
          .testTag("next_hijri_month"),
      ) {
        Icon(
          painter = painterResource(R.drawable.ic_chevron_right),
          contentDescription = "Next Hijri month",
          tint = GoldText,
        )
      }
    }
  }
}

@Composable
private fun TiffinEntryCard(
  entry: TiffinEntry,
  showDatePrefix: Boolean,
  onClick: () -> Unit,
  onToggleStatus: () -> Unit,
  onEdit: () -> Unit,
  onRequestDelete: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val statusPalette = LocalStatusPalette.current
  val isSubmitted = entry.status == TiffinStatus.SUBMITTED
  val statusBg =
    if (isSubmitted) statusPalette.submittedContainer else statusPalette.notSubmittedContainer
  val statusFg =
    if (isSubmitted) statusPalette.submittedContent else statusPalette.notSubmittedContent
  val statusBorder =
    if (isSubmitted) statusPalette.submittedBorder else statusPalette.notSubmittedBorder

  val hijriShort = DawoodiBohraHijriCalendar.fromDateKey(entry.dateKey).formattedShort()

  var showItemMenu by remember { mutableStateOf(false) }

  Surface(
    modifier = modifier
      .fillMaxWidth()
      .clickable(onClick = onClick),
    shape = RoundedCornerShape(16.dp),
    color = Color.White,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    shadowElevation = 1.dp,
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(start = 12.dp, top = 12.dp, bottom = 12.dp, end = 8.dp),
      verticalAlignment = Alignment.Top,
    ) {
      Surface(
        shape = RoundedCornerShape(12.dp),
        color = GoldSoftContainer,
        border = BorderStroke(1.dp, GoldSoftBorder),
        modifier = Modifier
          .padding(top = 2.dp)
          .widthIn(min = 66.dp),
      ) {
        Column(
          modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
        ) {
          Text(
            text = "TIFFIN",
            style = MaterialTheme.typography.labelSmall,
            color = GoldText.copy(alpha = 0.8f),
          )
          Text(
            text = "#${entry.tiffinNumber}",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = NavyHeader,
            maxLines = 1,
          )
        }
      }

      Spacer(modifier = Modifier.width(12.dp))

      Column(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = entry.name,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = NavyHeader,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
          )

          Box {
            IconButton(
              onClick = { showItemMenu = true },
              modifier = Modifier.size(30.dp),
            ) {
              Icon(
                painter = painterResource(R.drawable.ic_more_vert),
                contentDescription = "Entry actions",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(19.dp),
              )
            }
            DropdownMenu(
              expanded = showItemMenu,
              onDismissRequest = { showItemMenu = false },
            ) {
              DropdownMenuItem(
                text = { Text("Edit") },
                leadingIcon = {
                  Icon(
                    painter = painterResource(R.drawable.ic_edit),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                  )
                },
                onClick = {
                  showItemMenu = false
                  onEdit()
                },
              )
              DropdownMenuItem(
                text = { Text("Remove from list", color = MaterialTheme.colorScheme.error) },
                leadingIcon = {
                  Icon(
                    painter = painterResource(R.drawable.ic_delete),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(18.dp),
                  )
                },
                onClick = {
                  showItemMenu = false
                  onRequestDelete()
                },
              )
            }
          }
        }

        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
          Icon(
            painter = painterResource(R.drawable.ic_access_time),
            contentDescription = null,
            tint = GoldText,
            modifier = Modifier.size(14.dp),
          )
          val timeText =
            when {
              entry.dateTimeMillis != null && showDatePrefix ->
                "$hijriShort • ${DateTimeUtils.formatFriendlyDateTime(entry.dateTimeMillis)}"
              entry.dateTimeMillis != null ->
                "$hijriShort (${DateTimeUtils.formatDate(entry.dateTimeMillis)}) • ${DateTimeUtils.formatTime(entry.dateTimeMillis)}"
              else ->
                "$hijriShort (${DateTimeUtils.formatDateKey(entry.dateKey)}) • Tap to mark"
            }
          Text(
            text = timeText,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
        }

        if (entry.note.isNotBlank()) {
          Text(
            text = entry.note,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
        }

        Surface(
          onClick = onToggleStatus,
          shape = RoundedCornerShape(14.dp),
          color = statusBg,
          border = BorderStroke(1.2.dp, statusBorder),
          modifier = Modifier
            .fillMaxWidth()
            .testTag("toggle_status_${entry.memberId}"),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
          ) {
            Icon(
              painter = painterResource(
                if (isSubmitted) R.drawable.ic_check_circle else R.drawable.ic_pending
              ),
              contentDescription = null,
              tint = statusFg,
              modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
              text = entry.status.label,
              style = MaterialTheme.typography.labelLarge,
              fontWeight = FontWeight.Bold,
              color = statusFg,
            )
          }
        }
      }
    }
  }
}

@Composable
private fun MonthlyPaymentCard(
  entry: MonthlyPaymentEntry,
  hijriMonthTitle: String,
  onClick: () -> Unit,
  onTogglePayment: () -> Unit,
  onEdit: () -> Unit,
  onRequestDelete: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val statusPalette = LocalStatusPalette.current
  val isReceived = entry.status == PaymentStatus.RECEIVED
  val statusBg =
    if (isReceived) statusPalette.submittedContainer else statusPalette.notSubmittedContainer
  val statusFg =
    if (isReceived) statusPalette.submittedContent else statusPalette.notSubmittedContent
  val statusBorder =
    if (isReceived) statusPalette.submittedBorder else statusPalette.notSubmittedBorder

  var showItemMenu by remember { mutableStateOf(false) }

  Surface(
    modifier = modifier
      .fillMaxWidth()
      .clickable(onClick = onClick),
    shape = RoundedCornerShape(16.dp),
    color = Color.White,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    shadowElevation = 1.dp,
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(start = 12.dp, top = 12.dp, bottom = 12.dp, end = 8.dp),
      verticalAlignment = Alignment.Top,
    ) {
      Surface(
        shape = RoundedCornerShape(12.dp),
        color = GoldSoftContainer,
        border = BorderStroke(1.dp, GoldSoftBorder),
        modifier = Modifier
          .padding(top = 2.dp)
          .widthIn(min = 66.dp),
      ) {
        Column(
          modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
        ) {
          Text(
            text = "TIFFIN",
            style = MaterialTheme.typography.labelSmall,
            color = GoldText.copy(alpha = 0.8f),
          )
          Text(
            text = "#${entry.tiffinNumber}",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = NavyHeader,
            maxLines = 1,
          )
        }
      }

      Spacer(modifier = Modifier.width(12.dp))

      Column(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = entry.name,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = NavyHeader,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
          )

          Box {
            IconButton(
              onClick = { showItemMenu = true },
              modifier = Modifier.size(30.dp),
            ) {
              Icon(
                painter = painterResource(R.drawable.ic_more_vert),
                contentDescription = "Payment actions",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(19.dp),
              )
            }
            DropdownMenu(
              expanded = showItemMenu,
              onDismissRequest = { showItemMenu = false },
            ) {
              DropdownMenuItem(
                text = { Text("Edit Amount / Note") },
                leadingIcon = {
                  Icon(
                    painter = painterResource(R.drawable.ic_edit),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                  )
                },
                onClick = {
                  showItemMenu = false
                  onEdit()
                },
              )
              DropdownMenuItem(
                text = { Text("Remove from list", color = MaterialTheme.colorScheme.error) },
                leadingIcon = {
                  Icon(
                    painter = painterResource(R.drawable.ic_delete),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(18.dp),
                  )
                },
                onClick = {
                  showItemMenu = false
                  onRequestDelete()
                },
              )
            }
          }
        }

        val subtitle =
          if (entry.paidAtMillis != null && isReceived) {
            val hijriPaid = DawoodiBohraHijriCalendar.fromMillis(entry.paidAtMillis).formattedShort()
            "Paid $hijriPaid (${DateTimeUtils.formatDate(entry.paidAtMillis)}) • ${DateTimeUtils.formatTime(entry.paidAtMillis)}"
          } else {
            "Pending for $hijriMonthTitle"
          }
        Text(
          text = subtitle,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )

        if (entry.note.isNotBlank()) {
          Text(
            text = entry.note,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
        }

        Row(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Surface(
            onClick = onTogglePayment,
            shape = RoundedCornerShape(20.dp),
            color = statusBg,
            border = BorderStroke(1.dp, statusBorder),
            modifier = Modifier.testTag("toggle_monthly_pay_${entry.memberId}"),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
              Icon(
                painter = painterResource(
                  if (isReceived) R.drawable.ic_check_circle else R.drawable.ic_pending
                ),
                contentDescription = null,
                tint = statusFg,
                modifier = Modifier.size(15.dp),
              )
              Text(
                text = entry.status.label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = statusFg,
              )
            }
          }

          if (entry.amount.isNotBlank()) {
            Surface(
              shape = RoundedCornerShape(16.dp),
              color = GoldSoftContainer,
              border = BorderStroke(0.8.dp, GoldSoftBorder),
              onClick = onEdit,
            ) {
              Text(
                text = "Amt: ${entry.amount}",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = GoldText,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun EmptyEntriesView(
  hasAnyMembers: Boolean,
  isHistoryMode: Boolean,
  hasActiveFilters: Boolean,
  onClearFilters: () -> Unit,
  onSwitchToToday: () -> Unit,
  onAddEntry: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Column(
    modifier = modifier.padding(32.dp),
    verticalArrangement = Arrangement.Center,
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Surface(
      shape = RoundedCornerShape(24.dp),
      color = GoldSoftContainer,
      border = BorderStroke(1.dp, GoldSoftBorder),
      modifier = Modifier.size(72.dp),
    ) {
      Box(contentAlignment = Alignment.Center) {
        Icon(
          painter = painterResource(R.drawable.ic_tiffin_box),
          contentDescription = null,
          tint = GoldText,
          modifier = Modifier.size(38.dp),
        )
      }
    }
    Spacer(modifier = Modifier.height(16.dp))
    Text(
      text = when {
        !hasAnyMembers -> "Your daily tiffin list is empty"
        isHistoryMode && !hasActiveFilters -> "No logged entries yet"
        else -> "No matching entries"
      },
      style = MaterialTheme.typography.titleMedium,
      fontWeight = FontWeight.Bold,
      color = NavyHeader,
      textAlign = TextAlign.Center,
    )
    Spacer(modifier = Modifier.height(6.dp))
    Text(
      text = when {
        !hasAnyMembers ->
          "Tap + to add each person and tiffin number once. Daily tiffins reset each day and monthly money resets each Hijri month automatically."
        isHistoryMode && !hasActiveFilters ->
          "Mark a tiffin on Today's list to record submissions with Hijri & Gregorian date and time."
        else ->
          "Try clearing the search or switching status filter."
      },
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      textAlign = TextAlign.Center,
    )
    Spacer(modifier = Modifier.height(18.dp))
    when {
      hasActiveFilters ->
        OutlinedButton(onClick = onClearFilters) {
          Text("Clear Filters")
        }
      isHistoryMode && hasAnyMembers ->
        OutlinedButton(onClick = onSwitchToToday) {
          Text("Go to Today's List")
        }
      else ->
        OutlinedButton(onClick = onAddEntry) {
          Text("Add First Tiffin")
        }
    }
  }
}

@Preview(showBackground = true, showSystemUi = true)
@Composable
private fun TiffinTrackerScreenPreview() {
  val now = System.currentTimeMillis()
  val todayKey = DateTimeUtils.toDateKey(now)
  val hijriToday = DawoodiBohraHijriCalendar.fromDateKey(todayKey)
  val sample = listOf(
    TiffinEntry(
      memberId = 1L,
      logId = 10L,
      dateKey = todayKey,
      name = "Farazdaq Bhai Saifee",
      tiffinNumber = "DC-14",
      status = TiffinStatus.SUBMITTED,
      dateTimeMillis = now - 30 * 60_000L,
      hijriMonthKey = hijriToday.monthKey,
      paymentStatus = PaymentStatus.RECEIVED,
      paymentAmount = "1500",
    ),
    TiffinEntry(
      memberId = 2L,
      logId = null,
      dateKey = todayKey,
      name = "Fatema Ben",
      tiffinNumber = "208",
      status = TiffinStatus.NOT_SUBMITTED,
      dateTimeMillis = null,
      hijriMonthKey = hijriToday.monthKey,
      paymentStatus = PaymentStatus.NOT_RECEIVED,
    ),
  )
  FMBThaliTheme {
    TiffinTrackerScreen(
      uiState = TiffinUiState(
        isLoading = false,
        entries = sample,
        summary = TiffinSummary(total = 2, submitted = 1, notSubmitted = 1),
        totalMembersCount = 2,
        activeDateKey = todayKey,
        activeHijriDateLabel = hijriToday.formattedFull(),
        activeHijriMonthKey = hijriToday.monthKey,
      ),
      snackbarHostState = remember { SnackbarHostState() },
      onSectionChange = {},
      onSearchQueryChange = {},
      onStatusFilterChange = {},
      onPaymentFilterChange = {},
      onSelectToday = {},
      onSelectDateKey = {},
      onShiftDate = {},
      onSelectHistory = {},
      onShiftHijriMonth = {},
      onSelectCurrentHijriMonth = {},
      onSortOptionChange = {},
      onSaveEntry = { _, _, _, _, _, _, _, _ -> },
      onToggleEntryStatus = {},
      onToggleEntryPayment = {},
      onToggleMonthlyPayment = {},
      onSaveMonthlyPaymentDetails = { _, _, _, _, _ -> },
      onDeleteMember = { _, _, _ -> },
      onResetActiveDate = {},
      onResetSelectedHijriMonth = {},
      onShareTextReport = {},
      onShareCsvReport = {},
      onOpenSync = {},
    )
  }
}
