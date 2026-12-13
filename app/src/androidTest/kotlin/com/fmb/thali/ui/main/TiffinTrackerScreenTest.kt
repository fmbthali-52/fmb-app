package com.fmb.thali.ui.main

import androidx.activity.ComponentActivity
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.remember
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.fmb.thali.cloud.FlavorConfig
import com.fmb.thali.model.PaymentStatus
import com.fmb.thali.model.TiffinEntry
import com.fmb.thali.model.TiffinStatus
import com.fmb.thali.model.TiffinSummary
import com.fmb.thali.ui.theme.FMBThaliTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class TiffinTrackerScreenTest {

  @get:Rule
  val composeTestRule = createAndroidComposeRule<ComponentActivity>()

  @Test
  fun entriesAndSummary_areDisplayedAndToggled() {
    var toggledEntry: TiffinEntry? = null
    val sampleEntries = listOf(
      TiffinEntry(
        memberId = 1L,
        logId = 10L,
        dateKey = "2026-12-03",
        name = "Hussain Bhai",
        tiffinNumber = "104",
        status = TiffinStatus.SUBMITTED,
        dateTimeMillis = 1_796_290_000_000L,
        hijriMonthKey = "1448-06",
        paymentStatus = PaymentStatus.RECEIVED,
        paymentAmount = "1500",
      ),
      TiffinEntry(
        memberId = 2L,
        logId = null,
        dateKey = "2026-12-03",
        name = "Fatema Ben",
        tiffinNumber = "205",
        status = TiffinStatus.NOT_SUBMITTED,
        dateTimeMillis = null,
        hijriMonthKey = "1448-06",
      ),
    )

    composeTestRule.setContent {
      FMBThaliTheme {
        TiffinTrackerScreen(
          uiState = TiffinUiState(
            isLoading = false,
            entries = sampleEntries,
            summary = TiffinSummary(total = 2, submitted = 1, notSubmitted = 1),
            totalMembersCount = 2,
            activeDateKey = "2026-12-03",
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
          onToggleEntryStatus = { toggledEntry = it },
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

    composeTestRule.onNodeWithText(FlavorConfig.appDisplayName).assertIsDisplayed()
    composeTestRule.onNodeWithText("Hussain Bhai").assertIsDisplayed()
    composeTestRule.onNodeWithText("#104").assertIsDisplayed()
    composeTestRule.onNodeWithText("Fatema Ben").assertIsDisplayed()
    composeTestRule.onNodeWithText("#205").assertIsDisplayed()

    composeTestRule.onNodeWithTag("toggle_status_2").performClick()
    assertEquals(2L, toggledEntry?.memberId)
  }

  @Test
  fun addEntrySheet_validatesAndSubmitsEntry() {
    var savedName = ""
    var savedNumber = ""
    var savedStatus: TiffinStatus? = null

    composeTestRule.setContent {
      FMBThaliTheme {
        TiffinTrackerScreen(
          uiState = TiffinUiState(isLoading = false, activeDateKey = "2026-12-03"),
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
          onSaveEntry = { _, name, number, status, _, _, _, _ ->
            savedName = name
            savedNumber = number
            savedStatus = status
          },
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

    composeTestRule.onNodeWithTag("fab_add_tiffin").performClick()
    composeTestRule.onNodeWithTag("save_entry_button").performClick()
    composeTestRule.onNodeWithText("Please enter a name").assertIsDisplayed()

    composeTestRule.onNodeWithTag("input_name").performTextInput("Murtaza Ali")
    composeTestRule.onNodeWithTag("input_tiffin_number").performTextInput("308")
    composeTestRule.onNodeWithTag("save_entry_button").performClick()

    assertEquals("Murtaza Ali", savedName)
    assertEquals("308", savedNumber)
    assertEquals(TiffinStatus.NOT_SUBMITTED, savedStatus)
  }
}
