package com.fmb.thali.ui.main

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimeInput
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.fmb.thali.R
import com.fmb.thali.model.MonthlyPaymentEntry
import com.fmb.thali.model.PaymentStatus
import com.fmb.thali.model.TiffinEntry
import com.fmb.thali.model.TiffinStatus
import com.fmb.thali.ui.theme.LocalStatusPalette
import com.fmb.thali.util.DateTimeUtils
import com.fmb.thali.util.DawoodiBohraHijriCalendar

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TiffinEntrySheet(
  editingEntry: TiffinEntry?,
  initialDateTimeMillis: Long,
  todayDateKey: String,
  onDismiss: () -> Unit,
  onSave: (
    name: String,
    tiffinNumber: String,
    status: TiffinStatus,
    dateTimeMillis: Long,
    note: String,
    paymentStatus: PaymentStatus,
    paymentAmount: String,
  ) -> Unit,
  onDelete: ((TiffinEntry) -> Unit)? = null,
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  val statusPalette = LocalStatusPalette.current

  var name by remember(editingEntry) { mutableStateOf(editingEntry?.name ?: "") }
  var tiffinNumber by remember(editingEntry) {
    mutableStateOf(editingEntry?.tiffinNumber ?: "")
  }
  var status by remember(editingEntry) {
    mutableStateOf(editingEntry?.status ?: TiffinStatus.NOT_SUBMITTED)
  }
  var paymentStatus by remember(editingEntry) {
    mutableStateOf(editingEntry?.paymentStatus ?: PaymentStatus.NOT_RECEIVED)
  }
  var paymentAmount by remember(editingEntry) {
    mutableStateOf(editingEntry?.paymentAmount ?: "")
  }
  var dateTimeMillis by remember(editingEntry, initialDateTimeMillis) {
    mutableLongStateOf(editingEntry?.dateTimeMillis ?: initialDateTimeMillis)
  }
  var note by remember(editingEntry) { mutableStateOf(editingEntry?.note ?: "") }

  var showValidationErrors by remember { mutableStateOf(false) }
  var showHijriDatePicker by remember { mutableStateOf(false) }
  var showTimePicker by remember { mutableStateOf(false) }
  var showDeleteConfirm by remember { mutableStateOf(false) }

  val isNameError = showValidationErrors && name.isBlank()
  val isNumberError = showValidationErrors && tiffinNumber.isBlank()
  val currentHijri = DawoodiBohraHijriCalendar.fromMillis(dateTimeMillis)

  fun attemptSave() {
    if (name.isBlank() || tiffinNumber.isBlank()) {
      showValidationErrors = true
      return
    }
    onSave(name, tiffinNumber, status, dateTimeMillis, note, paymentStatus, paymentAmount)
  }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .verticalScroll(rememberScrollState())
        .navigationBarsPadding()
        .imePadding()
        .padding(horizontal = 20.dp)
        .padding(bottom = 24.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = if (editingEntry == null) "Add Tiffin to List" else "Edit Tiffin Entry",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
          )
          Text(
            text = if (editingEntry == null) {
              "Saved permanently — daily tiffins & monthly Hijri money stay synced"
            } else {
              "Updates person details, ${currentHijri.formattedShort()} status & money"
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        if (editingEntry != null && onDelete != null) {
          IconButton(
            onClick = { showDeleteConfirm = true },
            modifier = Modifier.testTag("sheet_delete_button"),
          ) {
            Icon(
              painter = painterResource(R.drawable.ic_delete),
              contentDescription = "Remove from list",
              tint = MaterialTheme.colorScheme.error,
            )
          }
        }
      }

      Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
          text = "Tiffin Status",
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val statusOptions = listOf(TiffinStatus.SUBMITTED, TiffinStatus.NOT_SUBMITTED)
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
          statusOptions.forEachIndexed { index, option ->
            val selected = status == option
            val activeBg =
              if (option == TiffinStatus.SUBMITTED) {
                statusPalette.submittedContainer
              } else {
                statusPalette.notSubmittedContainer
              }
            val activeText =
              if (option == TiffinStatus.SUBMITTED) {
                statusPalette.submittedContent
              } else {
                statusPalette.notSubmittedContent
              }
            SegmentedButton(
              selected = selected,
              onClick = { status = option },
              shape = SegmentedButtonDefaults.itemShape(index = index, count = statusOptions.size),
              colors = SegmentedButtonDefaults.colors(
                activeContainerColor = activeBg,
                activeContentColor = activeText,
              ),
              icon = {
                Icon(
                  painter = painterResource(
                    if (option == TiffinStatus.SUBMITTED) {
                      R.drawable.ic_check_circle
                    } else {
                      R.drawable.ic_pending
                    }
                  ),
                  contentDescription = null,
                  modifier = Modifier.size(18.dp),
                )
              },
              label = {
                Text(
                  text = option.label,
                  fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                )
              },
            )
          }
        }
      }

      OutlinedTextField(
        value = name,
        onValueChange = { name = it },
        label = { Text("Name *") },
        placeholder = { Text("e.g. Hussain Bhai") },
        singleLine = true,
        isError = isNameError,
        supportingText = if (isNameError) {
          { Text("Please enter a name") }
        } else {
          null
        },
        keyboardOptions = KeyboardOptions(
          capitalization = KeyboardCapitalization.Words,
          imeAction = ImeAction.Next,
        ),
        modifier = Modifier
          .fillMaxWidth()
          .testTag("input_name"),
      )

      OutlinedTextField(
        value = tiffinNumber,
        onValueChange = { tiffinNumber = it },
        label = { Text("Tiffin Number *") },
        placeholder = { Text("e.g. 104 or C-14") },
        singleLine = true,
        isError = isNumberError,
        supportingText = if (isNumberError) {
          { Text("Please enter a tiffin number") }
        } else {
          null
        },
        keyboardOptions = KeyboardOptions(
          capitalization = KeyboardCapitalization.Characters,
          imeAction = ImeAction.Next,
        ),
        modifier = Modifier
          .fillMaxWidth()
          .testTag("input_tiffin_number"),
      )

      Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = "Date & Time (${currentHijri.formattedShort()})",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          TextButton(
            onClick = { dateTimeMillis = System.currentTimeMillis() },
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
            modifier = Modifier.height(28.dp),
          ) {
            Icon(
              painter = painterResource(R.drawable.ic_history),
              contentDescription = null,
              modifier = Modifier.size(15.dp),
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text("Set to Now", style = MaterialTheme.typography.labelMedium)
          }
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          DateTimeFieldCard(
            label = "Date (Hijri / Eng)",
            value = "${currentHijri.formattedShort()}\n${DateTimeUtils.formatDate(dateTimeMillis)}",
            iconRes = R.drawable.ic_calendar,
            onClick = { showHijriDatePicker = true },
            modifier = Modifier
              .weight(1.25f)
              .testTag("picker_date"),
          )
          DateTimeFieldCard(
            label = "Time",
            value = DateTimeUtils.formatTime(dateTimeMillis),
            iconRes = R.drawable.ic_access_time,
            onClick = { showTimePicker = true },
            modifier = Modifier
              .weight(0.85f)
              .testTag("picker_time"),
          )
        }
      }

      Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
          text = "Money Status (${currentHijri.formattedMonthYear()})",
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val paymentOptions = listOf(PaymentStatus.RECEIVED, PaymentStatus.NOT_RECEIVED)
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
          paymentOptions.forEachIndexed { index, option ->
            val selected = paymentStatus == option
            val activeBg =
              if (option == PaymentStatus.RECEIVED) {
                statusPalette.submittedContainer
              } else {
                statusPalette.notSubmittedContainer
              }
            val activeText =
              if (option == PaymentStatus.RECEIVED) {
                statusPalette.submittedContent
              } else {
                statusPalette.notSubmittedContent
              }
            SegmentedButton(
              selected = selected,
              onClick = { paymentStatus = option },
              shape = SegmentedButtonDefaults.itemShape(index = index, count = paymentOptions.size),
              colors = SegmentedButtonDefaults.colors(
                activeContainerColor = activeBg,
                activeContentColor = activeText,
              ),
              label = {
                Text(
                  text = option.label,
                  fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                )
              },
            )
          }
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        OutlinedTextField(
          value = paymentAmount,
          onValueChange = { paymentAmount = it },
          label = { Text("Amount (opt.)") },
          placeholder = { Text("e.g. 1500") },
          singleLine = true,
          keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Number,
            imeAction = ImeAction.Next,
          ),
          modifier = Modifier.weight(0.9f),
        )
        OutlinedTextField(
          value = note,
          onValueChange = { note = it },
          label = { Text("Note (optional)") },
          placeholder = { Text("e.g. Left at gate") },
          singleLine = true,
          keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.Sentences,
            imeAction = ImeAction.Done,
          ),
          keyboardActions = KeyboardActions(onDone = { attemptSave() }),
          modifier = Modifier
            .weight(1.3f)
            .testTag("input_note"),
        )
      }

      Spacer(modifier = Modifier.height(2.dp))

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        OutlinedButton(
          onClick = onDismiss,
          modifier = Modifier.weight(1f),
        ) {
          Text("Cancel")
        }
        Button(
          onClick = { attemptSave() },
          modifier = Modifier
            .weight(1.4f)
            .testTag("save_entry_button"),
        ) {
          Text(if (editingEntry == null) "Save to List" else "Update Entry")
        }
      }
    }
  }

  if (showHijriDatePicker) {
    HijriCalendarDialog(
      initialDateKey = DateTimeUtils.toDateKey(dateTimeMillis),
      todayDateKey = todayDateKey,
      onSelectDateKey = { pickedKey ->
        val (hour, minute) = DateTimeUtils.extractHourAndMinute(dateTimeMillis)
        dateTimeMillis = DateTimeUtils.combineDateKeyAndTime(pickedKey, hour, minute)
        showHijriDatePicker = false
      },
      onDismiss = { showHijriDatePicker = false },
    )
  }

  if (showTimePicker) {
    val (initialHour, initialMinute) = remember(dateTimeMillis) {
      DateTimeUtils.extractHourAndMinute(dateTimeMillis)
    }
    val timePickerState = rememberTimePickerState(
      initialHour = initialHour,
      initialMinute = initialMinute,
      is24Hour = false,
    )
    var useKeyboardInput by remember { mutableStateOf(false) }

    AlertDialog(
      onDismissRequest = { showTimePicker = false },
      title = {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text("Select Time", style = MaterialTheme.typography.titleMedium)
          TextButton(onClick = { useKeyboardInput = !useKeyboardInput }) {
            Text(if (useKeyboardInput) "Clock" else "Keyboard")
          }
        }
      },
      text = {
        if (useKeyboardInput) {
          TimeInput(state = timePickerState)
        } else {
          TimePicker(state = timePickerState)
        }
      },
      confirmButton = {
        TextButton(
          onClick = {
            val utcDate = DateTimeUtils.localMillisToUtcDatePickerMillis(dateTimeMillis)
            dateTimeMillis = DateTimeUtils.combineUtcDateAndLocalTime(
              utcDateMillis = utcDate,
              hourOfDay = timePickerState.hour,
              minute = timePickerState.minute,
            )
            showTimePicker = false
          }
        ) {
          Text("OK")
        }
      },
      dismissButton = {
        TextButton(onClick = { showTimePicker = false }) {
          Text("Cancel")
        }
      },
    )
  }

  if (showDeleteConfirm && editingEntry != null && onDelete != null) {
    AlertDialog(
      onDismissRequest = { showDeleteConfirm = false },
      title = { Text("Remove From Tiffin List?") },
      text = {
        Text("Remove #${editingEntry.tiffinNumber} (${editingEntry.name}) from the permanent list and history?")
      },
      confirmButton = {
        Button(
          onClick = {
            showDeleteConfirm = false
            onDelete(editingEntry)
          },
          colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.error,
            contentColor = MaterialTheme.colorScheme.onError,
          ),
        ) {
          Text("Remove")
        }
      },
      dismissButton = {
        TextButton(onClick = { showDeleteConfirm = false }) {
          Text("Cancel")
        }
      },
    )
  }
}

@Composable
fun MonthlyPaymentEditDialog(
  entry: MonthlyPaymentEntry,
  hijriMonthTitle: String,
  onDismiss: () -> Unit,
  onSave: (
    status: PaymentStatus,
    amount: String,
    paidAtMillis: Long,
    note: String,
  ) -> Unit,
) {
  val statusPalette = LocalStatusPalette.current
  var status by remember(entry) { mutableStateOf(entry.status) }
  var amount by remember(entry) { mutableStateOf(entry.amount) }
  var note by remember(entry) { mutableStateOf(entry.note) }
  val paidAtMillis = remember(entry) { entry.paidAtMillis ?: System.currentTimeMillis() }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = {
      Column {
        Text(
          text = "#${entry.tiffinNumber} • ${entry.name}",
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.Bold,
        )
        Text(
          text = hijriMonthTitle,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        val options = listOf(PaymentStatus.RECEIVED, PaymentStatus.NOT_RECEIVED)
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
          options.forEachIndexed { index, option ->
            val selected = status == option
            SegmentedButton(
              selected = selected,
              onClick = { status = option },
              shape = SegmentedButtonDefaults.itemShape(index = index, count = options.size),
              colors = SegmentedButtonDefaults.colors(
                activeContainerColor = if (option == PaymentStatus.RECEIVED) {
                  statusPalette.submittedContainer
                } else {
                  statusPalette.notSubmittedContainer
                },
                activeContentColor = if (option == PaymentStatus.RECEIVED) {
                  statusPalette.submittedContent
                } else {
                  statusPalette.notSubmittedContent
                },
              ),
              label = { Text(option.label, style = MaterialTheme.typography.labelMedium) },
            )
          }
        }
        OutlinedTextField(
          value = amount,
          onValueChange = { amount = it },
          label = { Text("Amount (optional)") },
          placeholder = { Text("e.g. 1500") },
          singleLine = true,
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
          modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
          value = note,
          onValueChange = { note = it },
          label = { Text("Note (optional)") },
          placeholder = { Text("e.g. Cash / UPI") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
      }
    },
    confirmButton = {
      TextButton(
        onClick = { onSave(status, amount, paidAtMillis, note) }
      ) {
        Text("Save")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text("Cancel")
      }
    },
  )
}

@Composable
private fun DateTimeFieldCard(
  label: String,
  value: String,
  iconRes: Int,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    modifier = modifier.clickable(onClick = onClick),
    shape = RoundedCornerShape(12.dp),
    color = MaterialTheme.colorScheme.surfaceContainerLow,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Icon(
        painter = painterResource(iconRes),
        contentDescription = label,
        tint = MaterialTheme.colorScheme.primary,
        modifier = Modifier.size(20.dp),
      )
      Column {
        Text(
          text = label,
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
          text = value,
          style = MaterialTheme.typography.bodySmall,
          fontWeight = FontWeight.SemiBold,
        )
      }
    }
  }
}
