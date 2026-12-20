package com.flowreader.app.ui.components

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.flowreader.app.R
import com.flowreader.app.core.designsystem.token.FlowSpacing

/**
 * The app usage guide: a compact, scrollable overview of importing, reading, searching, notes,
 * backup and privacy.
 *
 * Shown once on first launch from `LibraryScreen` (the `onboarding_completed` DataStore flag) and
 * on demand from Library overflow, Settings and — in reader terms — the reader's gesture guide.
 */
@Composable
fun UsageGuideDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.usage_guide_title)) },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 440.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(FlowSpacing.md)
            ) {
                UsageGuideSection(
                    title = R.string.usage_guide_import_title,
                    body = R.string.usage_guide_import_body
                )
                UsageGuideSection(
                    title = R.string.usage_guide_reading_title,
                    body = R.string.usage_guide_reading_body
                )
                UsageGuideSection(
                    title = R.string.usage_guide_search_title,
                    body = R.string.usage_guide_search_body
                )
                UsageGuideSection(
                    title = R.string.usage_guide_notes_title,
                    body = R.string.usage_guide_notes_body
                )
                UsageGuideSection(
                    title = R.string.usage_guide_data_title,
                    body = R.string.usage_guide_data_body
                )
                UsageGuideSection(
                    title = R.string.usage_guide_privacy_title,
                    body = R.string.usage_guide_privacy_body
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_dismiss))
            }
        }
    )
}

@Composable
private fun UsageGuideSection(@StringRes title: Int, @StringRes body: Int) {
    Column(verticalArrangement = Arrangement.spacedBy(FlowSpacing.xs)) {
        Text(
            text = stringResource(title),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary
        )
        Text(
            text = stringResource(body),
            style = MaterialTheme.typography.bodyMedium
        )
    }
}
