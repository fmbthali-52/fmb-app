package com.fmb.thali.ui.main

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.fmb.thali.R
import com.fmb.thali.ui.theme.GoldSoftBorder
import com.fmb.thali.ui.theme.GoldSoftContainer
import com.fmb.thali.ui.theme.GoldText
import com.fmb.thali.ui.theme.NavyHeader
import com.fmb.thali.util.DawoodiBohraHijriCalendar
import com.fmb.thali.util.HijriDate
import com.fmb.thali.util.HijriMonthYear
import java.text.DateFormatSymbols
import java.util.Locale

@Composable
fun HijriCalendarDialog(
  initialDateKey: String,
  todayDateKey: String,
  onSelectDateKey: (String) -> Unit,
  onDismiss: () -> Unit,
) {
  val initialHijri = remember(initialDateKey) { DawoodiBohraHijriCalendar.fromDateKey(initialDateKey) }
  val todayHijri = remember(todayDateKey) { DawoodiBohraHijriCalendar.fromDateKey(todayDateKey) }

  var viewingMonth by remember(initialHijri) {
    mutableStateOf(HijriMonthYear(initialHijri.year, initialHijri.month))
  }
  var selectedHijri by remember(initialHijri) { mutableStateOf(initialHijri) }

  val monthLength = DawoodiBohraHijriCalendar.monthLength(viewingMonth.year, viewingMonth.month)
  val firstWeekdayOffset =
    DawoodiBohraHijriCalendar.firstDayOfWeekInMonth(viewingMonth.year, viewingMonth.month)
  val gregorianSpan =
    DawoodiBohraHijriCalendar.gregorianRangeLabelForHijriMonth(viewingMonth.year, viewingMonth.month)
  val shortMonths = remember { DateFormatSymbols(Locale.ENGLISH).shortMonths }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = "Dawoodi Bohra Hijri Calendar",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
          )
          TextButton(
            onClick = {
              selectedHijri = todayHijri
              viewingMonth = HijriMonthYear(todayHijri.year, todayHijri.month)
            },
          ) {
            Text("Today")
          }
        }

        Surface(
          shape = RoundedCornerShape(16.dp),
          color = GoldSoftContainer,
          border = BorderStroke(1.dp, GoldSoftBorder),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            IconButton(
              onClick = { viewingMonth = viewingMonth.shifted(-1) },
              modifier = Modifier.size(36.dp),
            ) {
              Icon(
                painter = painterResource(R.drawable.ic_chevron_left),
                contentDescription = "Previous Hijri month",
                tint = NavyHeader,
              )
            }
            Column(
              modifier = Modifier.weight(1f),
              horizontalAlignment = Alignment.CenterHorizontally,
            ) {
              Text(
                text = "${viewingMonth.arabicMonthName} ${viewingMonth.year} هـ",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = GoldText,
                textAlign = TextAlign.Center,
              )
              Text(
                text = "${viewingMonth.formattedTitle()} • $gregorianSpan",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
              )
            }
            IconButton(
              onClick = { viewingMonth = viewingMonth.shifted(1) },
              modifier = Modifier.size(36.dp),
            ) {
              Icon(
                painter = painterResource(R.drawable.ic_chevron_right),
                contentDescription = "Next Hijri month",
                tint = NavyHeader,
              )
            }
          }
        }
      }
    },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(modifier = Modifier.fillMaxWidth()) {
          listOf("S", "M", "T", "W", "T", "F", "S").forEachIndexed { index, label ->
            Text(
              text = label,
              style = MaterialTheme.typography.labelSmall,
              fontWeight = FontWeight.Bold,
              color = if (index == 0) {
                MaterialTheme.colorScheme.error
              } else {
                MaterialTheme.colorScheme.secondary
              },
              textAlign = TextAlign.Center,
              modifier = Modifier.weight(1f),
            )
          }
        }

        Spacer(modifier = Modifier.height(2.dp))

        val totalCells = firstWeekdayOffset + monthLength
        val rows = (totalCells + 6) / 7

        for (row in 0 until rows) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
          ) {
            for (col in 0 until 7) {
              val cellIndex = row * 7 + col
              val hijriDay = cellIndex - firstWeekdayOffset + 1
              if (hijriDay !in 1..monthLength) {
                Box(modifier = Modifier.weight(1f).aspectRatio(0.95f))
              } else {
                val cellHijri = HijriDate(viewingMonth.year, viewingMonth.month, hijriDay)
                val (_, gMonth, gDay) = DawoodiBohraHijriCalendar.toGregorian(cellHijri)
                val gregLabel =
                  if (hijriDay == 1 || gDay == 1) {
                    "$gDay ${shortMonths[(gMonth - 1).coerceIn(0, 11)]}"
                  } else {
                    gDay.toString()
                  }
                val isSelected = cellHijri == selectedHijri
                val isToday = cellHijri == todayHijri

                Surface(
                  modifier = Modifier
                    .weight(1f)
                    .aspectRatio(0.95f)
                    .clickable { selectedHijri = cellHijri },
                  shape = RoundedCornerShape(8.dp),
                  color = when {
                    isSelected -> MaterialTheme.colorScheme.primaryContainer
                    isToday -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f)
                    else -> MaterialTheme.colorScheme.surfaceContainerLowest
                  },
                  border = when {
                    isSelected -> BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
                    isToday -> BorderStroke(1.dp, MaterialTheme.colorScheme.secondary)
                    else -> BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant)
                  },
                ) {
                  Column(
                    modifier = Modifier.padding(2.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                    horizontalAlignment = Alignment.CenterHorizontally,
                  ) {
                    Text(
                      text = gregLabel,
                      style = MaterialTheme.typography.labelSmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                      maxLines = 1,
                    )
                    Text(
                      text = hijriDay.toString(),
                      style = MaterialTheme.typography.bodyMedium,
                      fontWeight = if (isSelected || isToday) FontWeight.Bold else FontWeight.Medium,
                      color = when {
                        isSelected -> MaterialTheme.colorScheme.onPrimaryContainer
                        col == 0 -> MaterialTheme.colorScheme.error
                        else -> MaterialTheme.colorScheme.onSurface
                      },
                    )
                  }
                }
              }
            }
          }
        }
      }
    },
    confirmButton = {
      TextButton(
        onClick = {
          onSelectDateKey(DawoodiBohraHijriCalendar.toGregorianDateKey(selectedHijri))
        },
      ) {
        Text("Select ${selectedHijri.formattedShort()}")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text("Cancel")
      }
    },
  )
}
