package com.safeguard.parentalcontrol.presentation.setup

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Language
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.safeguard.parentalcontrol.R
import com.safeguard.parentalcontrol.presentation.designsystem.HarisLogo
import com.safeguard.parentalcontrol.util.Constants

/**
 * Monitoring disclosure + consent screen.
 *
 * Shown once during child-device setup, BEFORE any permission is requested. It tells
 * the setting-up parent exactly what SafeGuard collects and asks for an affirmative,
 * unambiguous acknowledgement (Google Play Prominent Disclosure & Consent). Consent is
 * recorded as a flag that every monitoring service checks before it may run, so
 * monitoring can never begin until the parent has accepted this screen.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConsentScreen(
    onConsentGranted: () -> Unit,
    onNavigateToPrivacyPolicy: () -> Unit = {},
    viewModel: ConsentViewModel = hiltViewModel()
) {
    var acknowledged by remember { mutableStateOf(false) }

    // Cancel (or system Back) on the consent shows a defined "not set up" state instead of an
    // empty back stack or an app exit (feature 018, US5 / FR-017). Purely visual: it starts and
    // requests nothing, and "Review consent" returns to the consent.
    var declined by rememberSaveable { mutableStateOf(false) }
    BackHandler(enabled = !declined) { declined = true }

    if (declined) {
        ConsentDeclinedContent(onReviewConsent = { declined = false })
        return
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.consent_title)) }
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
                text = stringResource(R.string.consent_heading),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = stringResource(R.string.consent_intro),
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(24.dp))

            DisclosureItem(
                icon = Icons.Default.Chat,
                title = stringResource(R.string.consent_messages_title),
                detail = stringResource(R.string.consent_messages_detail)
            )
            DisclosureItem(
                icon = Icons.Default.BarChart,
                title = stringResource(R.string.consent_screentime_title),
                detail = stringResource(R.string.consent_screentime_detail)
            )
            // Photos are only disclosed while the gallery scan actually runs; telling the parent
            // images are scanned when they are not would make the disclosure untrue.
            if (Constants.GALLERY_SCAN_ENABLED) {
                DisclosureItem(
                    icon = Icons.Default.Image,
                    title = stringResource(R.string.consent_photos_title),
                    detail = stringResource(R.string.consent_photos_detail)
                )
            }
            DisclosureItem(
                icon = Icons.Default.Language,
                title = stringResource(R.string.consent_web_title),
                detail = stringResource(R.string.consent_web_detail)
            )

            Spacer(modifier = Modifier.height(16.dp))

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                )
            ) {
                Text(
                    text = stringResource(R.string.consent_ondevice_notice),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp)
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            TextButton(onClick = onNavigateToPrivacyPolicy) {
                Text(stringResource(R.string.consent_privacy_link))
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Checkbox(
                    checked = acknowledged,
                    onCheckedChange = { acknowledged = it }
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.consent_checkbox_label),
                    style = MaterialTheme.typography.bodyMedium
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            Button(
                onClick = {
                    viewModel.grantConsent()
                    onConsentGranted()
                },
                enabled = acknowledged,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(R.string.consent_accept_button))
            }

            Spacer(modifier = Modifier.height(8.dp))

            TextButton(onClick = { declined = true }) {
                Text(stringResource(R.string.common_cancel))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ConsentDeclinedContent(onReviewConsent: () -> Unit) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.consent_title)) }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            HarisLogo(size = 64.dp)

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = stringResource(R.string.consent_declined_title),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = stringResource(R.string.consent_declined_body),
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(24.dp))

            Button(
                onClick = onReviewConsent,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(R.string.consent_declined_review))
            }
        }
    }
}

@Composable
internal fun DisclosureItem(
    icon: ImageVector,
    title: String?,
    detail: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.Top
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(28.dp),
            tint = MaterialTheme.colorScheme.primary
        )
        Spacer(modifier = Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            if (title != null) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(2.dp))
            }
            Text(
                text = detail,
                // Title-less rows (the VPN disclosure's bullets) carry the whole statement in the
                // detail, so it is shown at body size and full contrast rather than as a caption.
                style = if (title != null) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium,
                color = if (title != null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
            )
        }
    }
}
