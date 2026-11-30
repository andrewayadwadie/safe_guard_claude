package com.safeguard.parentalcontrol.presentation.setup

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Public
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.safeguard.parentalcontrol.R
import com.safeguard.parentalcontrol.presentation.designsystem.HarisLogo

/**
 * Dedicated Safe Browsing (VPN) disclosure (feature 018, Google Play VpnService policy).
 *
 * Separate from the general monitoring consent. "Agree & continue" is the only way to set the VPN
 * consent flag and the only way to reach Android's VPN dialog; "Not now" (and system Back) leaves
 * Safe Browsing off. Text is the approved wording, verbatim.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VpnDisclosureScreen(
    origin: String,
    onDone: () -> Unit,
    viewModel: VpnDisclosureViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    val vpnDialogLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        viewModel.onVpnDialogResult(result.resultCode == Activity.RESULT_OK)
    }

    LaunchedEffect(Unit) {
        viewModel.onShown(origin)
    }

    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            when (event) {
                is VpnDisclosureEvent.LaunchVpnDialog -> vpnDialogLauncher.launch(event.intent)
                is VpnDisclosureEvent.Done -> onDone()
            }
        }
    }

    BackHandler {
        viewModel.onNotNow(origin)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.vpn_disclosure_title)) }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            HarisLogo(size = 64.dp)

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = stringResource(R.string.vpn_disclosure_title),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = stringResource(R.string.vpn_disclosure_intro),
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(24.dp))

            DisclosureItem(
                icon = Icons.Default.PhoneAndroid,
                title = null,
                detail = stringResource(R.string.vpn_disclosure_point_local)
            )
            DisclosureItem(
                icon = Icons.Default.Dns,
                title = null,
                detail = stringResource(R.string.vpn_disclosure_point_dns_only)
            )
            DisclosureItem(
                icon = Icons.Default.NotificationsActive,
                title = null,
                detail = stringResource(R.string.vpn_disclosure_point_blocked_alert)
            )
            DisclosureItem(
                icon = Icons.Default.Public,
                title = null,
                detail = stringResource(R.string.vpn_disclosure_point_public_dns)
            )
            DisclosureItem(
                icon = Icons.Default.Block,
                title = null,
                detail = stringResource(R.string.vpn_disclosure_point_no_ads)
            )

            Spacer(modifier = Modifier.height(24.dp))

            Button(
                onClick = { viewModel.onAgree(origin) },
                enabled = !uiState.isLaunchingVpnDialog,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(R.string.vpn_disclosure_agree))
            }

            Spacer(modifier = Modifier.height(8.dp))

            TextButton(
                onClick = { viewModel.onNotNow(origin) },
                enabled = !uiState.isLaunchingVpnDialog
            ) {
                Text(stringResource(R.string.vpn_disclosure_not_now))
            }
        }
    }
}
