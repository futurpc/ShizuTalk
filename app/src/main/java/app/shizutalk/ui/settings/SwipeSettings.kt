package app.shizutalk.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import app.shizutalk.R
import app.shizutalk.data.SwipeAction
import app.shizutalk.ui.SwipeActionDialog
import app.shizutalk.ui.choice

@Composable
fun SwipeSection() {
    val settings = observedSettings()
    val backupOn = observedDrive().active
    var picking by remember { mutableStateOf<Boolean?>(null) }
    val off = stringResource(R.string.swipe_backup_off)
    @Composable
    fun summary(action: SwipeAction): String =
        if (action == SwipeAction.BACKUP && !backupOn) stringResource(action.choice()) + " · " + off else stringResource(action.choice())
    Section(stringResource(R.string.swipe_section))
    Group {
        ClickRow(stringResource(R.string.swipe_right), summary(settings.swipeRight)) { picking = true }
        ClickRow(stringResource(R.string.swipe_left), summary(settings.swipeLeft)) { picking = false }
    }
    picking?.let { right ->
        SwipeActionDialog(
            title = stringResource(if (right) R.string.swipe_right else R.string.swipe_left),
            current = if (right) settings.swipeRight else settings.swipeLeft,
            backupOn = backupOn,
            onPick = {
                if (right) settings.swipeRight = it else settings.swipeLeft = it
                picking = null
            },
            onDismiss = { picking = null },
        )
    }
}
