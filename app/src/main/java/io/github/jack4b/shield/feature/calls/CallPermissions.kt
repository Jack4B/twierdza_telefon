package io.github.jack4b.shield.feature.calls

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect

/** Stan systemowych zgód potrzebnych Call Shield — odświeżany przy każdym powrocie na ekran. */
class CallShieldAccess(
    val roleAvailable: Boolean,
    val roleHeld: Boolean,
    val contactsGranted: Boolean,
    val notificationsGranted: Boolean,
    /** Prosi o rolę filtra połączeń; po zgodzie — o powiadomienia (Android 13+). */
    val requestRole: () -> Unit,
    val requestContacts: () -> Unit,
    val requestNotifications: () -> Unit,
)

@Composable
fun rememberCallShieldAccess(onRoleGranted: () -> Unit = {}, onContactsResult: (Boolean) -> Unit = {}): CallShieldAccess {
    val context = LocalContext.current
    var roleHeld by remember { mutableStateOf(CallScreeningRole.isHeld(context)) }
    var contacts by remember { mutableStateOf(Contacts.hasPermission(context)) }
    var notifications by remember { mutableStateOf(notificationsGranted(context)) }

    val notificationsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        notifications = it
    }
    val contactsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        contacts = it
        onContactsResult(it)
    }
    val requestNotifications = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationsLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    val roleLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        roleHeld = CallScreeningRole.isHeld(context)
        if (roleHeld) {
            onRoleGranted()
            if (!notificationsGranted(context)) requestNotifications()
        }
    }

    LifecycleResumeEffect(Unit) {
        roleHeld = CallScreeningRole.isHeld(context)
        contacts = Contacts.hasPermission(context)
        notifications = notificationsGranted(context)
        onPauseOrDispose {}
    }

    return CallShieldAccess(
        roleAvailable = remember { CallScreeningRole.isAvailable(context) },
        roleHeld = roleHeld,
        contactsGranted = contacts,
        notificationsGranted = notifications,
        requestRole = { roleLauncher.launch(CallScreeningRole.requestIntent(context)) },
        requestContacts = { contactsLauncher.launch(Manifest.permission.READ_CONTACTS) },
        requestNotifications = requestNotifications,
    )
}

private fun notificationsGranted(context: Context): Boolean =
    Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
