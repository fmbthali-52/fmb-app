package com.fmb.thali.ui.cloud

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.fmb.thali.R
import com.fmb.thali.cloud.CloudConfig
import com.fmb.thali.cloud.FlavorConfig
import com.fmb.thali.ui.theme.GoldHighlight
import com.fmb.thali.ui.theme.GoldSoftBorder
import com.fmb.thali.ui.theme.GoldSoftContainer
import com.fmb.thali.ui.theme.NavyHeader
import com.fmb.thali.ui.theme.NavyHeaderElevated

@Composable
fun CloudLoginScreen(
  initialServerUrl: String,
  isBusy: Boolean,
  errorMessage: String?,
  onLogin: (serverUrl: String, username: String, password: String) -> Unit,
  onUseOfflineAdmin: (serverUrl: String) -> Unit,
) {
  val isMemberOnly = FlavorConfig.isMemberOnly
  val bakedServerUrl = CloudConfig.bakedServerUrl()
  var serverUrl by remember(initialServerUrl, bakedServerUrl) {
    mutableStateOf(bakedServerUrl.ifBlank { initialServerUrl })
  }
  var showServerField by remember(bakedServerUrl, isMemberOnly) {
    mutableStateOf(!isMemberOnly && bakedServerUrl.isBlank())
  }
  var username by remember { mutableStateOf("") }
  var password by remember { mutableStateOf("") }
  var showPassword by remember { mutableStateOf(false) }

  val canSubmit = !isBusy &&
    serverUrl.trim().isNotEmpty() &&
    username.trim().isNotEmpty() &&
    password.isNotEmpty()

  Column(
    modifier = Modifier
      .fillMaxSize()
      .background(MaterialTheme.colorScheme.background)
      .verticalScroll(rememberScrollState()),
  ) {
    // Navy brand header matching main app theme
    Surface(
      color = NavyHeader,
      modifier = Modifier.fillMaxWidth(),
    ) {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .statusBarsPadding()
          .padding(horizontal = 24.dp, vertical = 28.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          Surface(
            shape = RoundedCornerShape(14.dp),
            color = NavyHeaderElevated,
            border = BorderStroke(1.dp, GoldHighlight.copy(alpha = 0.5f)),
            modifier = Modifier.size(46.dp),
          ) {
            Box(contentAlignment = Alignment.Center) {
              Icon(
                painter = painterResource(R.drawable.ic_tiffin_box),
                contentDescription = null,
                tint = GoldHighlight,
                modifier = Modifier.size(26.dp),
              )
            }
          }
          Column {
            Text(
              text = FlavorConfig.appDisplayName,
              style = MaterialTheme.typography.headlineSmall,
              fontWeight = FontWeight.Bold,
              color = GoldHighlight,
            )
            Text(
              text = if (isMemberOnly) {
                "View Your Thaali Status"
              } else {
                "Cloudflare Sync • Admin Sign In"
              },
              style = MaterialTheme.typography.bodySmall,
              color = Color(0xFFDAD4C4),
            )
          }
        }
      }
    }

    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 20.dp, vertical = 20.dp)
        .navigationBarsPadding()
        .imePadding(),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      Surface(
        shape = RoundedCornerShape(18.dp),
        color = Color.White,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shadowElevation = 2.dp,
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(
          modifier = Modifier.padding(18.dp),
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          Text(
            text = "Sign In",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = NavyHeader,
          )
          Text(
            text = when {
              isMemberOnly -> "Sign in with the Username and Password / PIN given by Admin."
              showServerField -> "Enter your Cloudflare Worker URL and your Admin login."
              else -> "Enter your Username and Password / PIN to sign in."
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )

          if (!isMemberOnly) {
            if (showServerField) {
              OutlinedTextField(
                value = serverUrl,
                onValueChange = { serverUrl = it },
                label = { Text("Cloud Server URL") },
                placeholder = { Text("https://fmb-thali-sync.yourname.workers.dev") },
                singleLine = true,
                enabled = !isBusy,
                keyboardOptions = KeyboardOptions(
                  keyboardType = KeyboardType.Uri,
                  imeAction = ImeAction.Next,
                ),
                modifier = Modifier.fillMaxWidth(),
              )
            } else {
              Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Text(
                  text = "Connected Server Configured",
                  style = MaterialTheme.typography.labelMedium,
                  color = MaterialTheme.colorScheme.primary,
                  fontWeight = FontWeight.Medium,
                )
                TextButton(onClick = { showServerField = true }, enabled = !isBusy) {
                  Text("Server Settings")
                }
              }
            }
          }

          OutlinedTextField(
            value = username,
            onValueChange = { username = it },
            label = { Text("Username") },
            placeholder = {
              Text(if (isMemberOnly) "Enter your username" else "admin")
            },
            singleLine = true,
            enabled = !isBusy,
            keyboardOptions = KeyboardOptions(
              keyboardType = KeyboardType.Ascii,
              imeAction = ImeAction.Next,
            ),
            modifier = Modifier.fillMaxWidth(),
          )

          OutlinedTextField(
            value = password,
            onValueChange = { password = it },
            label = { Text("Password / PIN") },
            singleLine = true,
            enabled = !isBusy,
            visualTransformation =
              if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = {
              TextButton(onClick = { showPassword = !showPassword }) {
                Text(if (showPassword) "Hide" else "Show")
              }
            },
            keyboardOptions = KeyboardOptions(
              keyboardType = KeyboardType.Password,
              imeAction = ImeAction.Done,
            ),
            keyboardActions = KeyboardActions(
              onDone = {
                if (canSubmit) onLogin(serverUrl, username, password)
              },
            ),
            modifier = Modifier.fillMaxWidth(),
          )

          if (!errorMessage.isNullOrBlank()) {
            Surface(
              shape = RoundedCornerShape(12.dp),
              color = MaterialTheme.colorScheme.errorContainer,
              modifier = Modifier.fillMaxWidth(),
            ) {
              Text(
                text = errorMessage,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(12.dp),
              )
            }
          }

          Button(
            onClick = { onLogin(serverUrl, username, password) },
            enabled = canSubmit,
            modifier = Modifier
              .fillMaxWidth()
              .height(48.dp),
          ) {
            if (isBusy) {
              CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.dp,
                color = MaterialTheme.colorScheme.onPrimary,
              )
              Spacer(modifier = Modifier.width(10.dp))
            }
            Text("Sign In", fontWeight = FontWeight.SemiBold)
          }

          Surface(
            shape = RoundedCornerShape(12.dp),
            color = GoldSoftContainer,
            border = BorderStroke(1.dp, GoldSoftBorder),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Text(
              text = if (isMemberOnly) {
                "See your Thaali name, tiffin number, daily submission status, and monthly Hijri payment status."
              } else {
                "• FMB Admin manages all Thaalis, payments, User Logins & Cloud Sync.\n" +
                  "• Syncs automatically every 2 minutes while open."
              },
              style = MaterialTheme.typography.bodySmall,
              color = NavyHeader,
              modifier = Modifier.padding(12.dp),
            )
          }
        }
      }

      if (!isMemberOnly) {
        HorizontalDivider()

        OutlinedButton(
          onClick = { onUseOfflineAdmin(serverUrl) },
          enabled = !isBusy,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Text("Use Offline Admin (This Device Only)")
        }
        Text(
          text = "Keeps working completely offline with local storage, Wi-Fi, Bluetooth, and .fmbsync files.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
  }
}
