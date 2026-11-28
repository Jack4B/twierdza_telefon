package io.github.jack4b.shield.feature.messages

import android.content.ActivityNotFoundException
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect

class MessageAccessState(
    val granted: Boolean,
    val openSettings: () -> Unit,
    val openAppInfo: () -> Unit,
)

/** Stan dostępu do powiadomień, odświeżany przy powrocie z ustawień systemu. */
@Composable
fun rememberMessageAccess(): MessageAccessState {
    val context = LocalContext.current
    var granted by remember { mutableStateOf(NotificationAccess.isGranted(context)) }
    LifecycleResumeEffect(Unit) {
        granted = NotificationAccess.isGranted(context)
        onPauseOrDispose {}
    }
    return MessageAccessState(
        granted = granted,
        openSettings = {
            try {
                context.startActivity(NotificationAccess.settingsIntent(context))
            } catch (_: ActivityNotFoundException) {
                context.startActivity(NotificationAccess.listIntent())
            }
        },
        openAppInfo = { context.startActivity(NotificationAccess.appInfoIntent(context)) },
    )
}
