package com.flowreader.app.ui.screens.reader.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.flowreader.app.R
import com.flowreader.app.core.designsystem.token.FlowSpacing
import com.flowreader.app.domain.model.GestureAction
import com.flowreader.app.domain.model.GestureSettings

/**
 * Localized label for a [GestureAction].
 *
 * The enum's own `displayName` predates the v53 in-app language switch and is a Chinese literal,
 * so it must not be used by UI that needs to follow the selected app language.
 */
@Composable
fun gestureActionLabel(action: GestureAction): String = stringResource(
    when (action) {
        GestureAction.PREVIOUS_PAGE -> R.string.gesture_action_previous_page
        GestureAction.NEXT_PAGE -> R.string.gesture_action_next_page
        GestureAction.TOGGLE_CONTROLS -> R.string.gesture_action_toggle_controls
        GestureAction.SHOW_SETTINGS -> R.string.gesture_action_show_settings
        GestureAction.SHOW_BOOKMARKS -> R.string.gesture_action_show_bookmarks
        GestureAction.SHOW_TOC -> R.string.gesture_action_show_toc
        GestureAction.ADD_BOOKMARK -> R.string.gesture_action_add_bookmark
        GestureAction.NONE -> R.string.gesture_action_none
    }
)

/**
 * Reader gesture guide: the gestures currently bound in [gestureSettings], plus the non-configurable
 * interactions (text selection, the progress slider, page-turn into the next chapter).
 *
 * Reachable from the reader overflow menu and from Settings → Gesture customization.
 */
@Composable
fun GestureGuideDialog(
    gestureSettings: GestureSettings,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.gesture_guide_title)) },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 440.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(FlowSpacing.xs)
            ) {
                Text(
                    text = stringResource(R.string.gesture_guide_intro),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                GestureGuideRow(stringResource(R.string.gesture_left_tap), gestureActionLabel(gestureSettings.leftTapAction))
                GestureGuideRow(stringResource(R.string.gesture_middle_tap), gestureActionLabel(gestureSettings.middleTapAction))
                GestureGuideRow(stringResource(R.string.gesture_right_tap), gestureActionLabel(gestureSettings.rightTapAction))
                GestureGuideRow(stringResource(R.string.gesture_swipe_left), gestureActionLabel(gestureSettings.swipeLeftAction))
                GestureGuideRow(stringResource(R.string.gesture_swipe_right), gestureActionLabel(gestureSettings.swipeRightAction))
                GestureGuideRow(stringResource(R.string.gesture_double_tap), gestureActionLabel(gestureSettings.doubleTapAction))
                HorizontalDivider(modifier = Modifier.padding(vertical = FlowSpacing.xs))
                Text(stringResource(R.string.gesture_guide_selection), style = MaterialTheme.typography.bodyMedium)
                Text(stringResource(R.string.gesture_guide_progress), style = MaterialTheme.typography.bodyMedium)
                Text(stringResource(R.string.gesture_guide_page_mode), style = MaterialTheme.typography.bodyMedium)
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_close))
            }
        }
    )
}

@Composable
private fun GestureGuideRow(gesture: String, action: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = gesture,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = action,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.primary,
            textAlign = TextAlign.End
        )
    }
}
