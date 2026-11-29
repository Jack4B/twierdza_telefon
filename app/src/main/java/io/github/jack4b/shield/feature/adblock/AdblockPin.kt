package io.github.jack4b.shield.feature.adblock

import androidx.compose.ui.res.stringResource
import io.github.jack4b.shield.R
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import io.github.jack4b.shield.data.adblock.FamilySettings
import io.github.jack4b.shield.data.adblock.Pin
import io.github.jack4b.shield.ui.theme.Spacing

/** Bramka PIN trybu rodzinnego: [guard] wykonuje akcję od razu albo po poprawnym PIN-ie. */
class PinGate(private val family: FamilySettings, private val request: (() -> Unit) -> Unit) {
    fun guard(action: () -> Unit) = if (family.locked) request(action) else action()
}

@Composable
fun rememberPinGate(family: FamilySettings): Pair<PinGate, @Composable () -> Unit> {
    var pending by remember { mutableStateOf<(() -> Unit)?>(null) }
    val gate = PinGate(family) { pending = it }
    val dialog: @Composable () -> Unit = {
        pending?.let { action ->
            PinDialog(
                title = stringResource(R.string.ab_27),
                message = stringResource(R.string.pin_1),
                onDismiss = { pending = null },
                onPin = { pin -> Pin.verify(pin, family.pin).also { ok -> if (ok) { pending = null; action() } } },
            )
        }
    }
    return gate to dialog
}

/** Okno PIN-u. [onPin] zwraca true, gdy PIN poprawny (wtedy okno się zamyka). */
@Composable
fun PinDialog(title: String, message: String, onDismiss: () -> Unit, confirmLabel: String = stringResource(R.string.action_unblock), onPin: (String) -> Boolean) {
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.Lock, null) },
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                Text(message, style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(
                    value = pin,
                    onValueChange = { if (it.length <= 8 && it.all(Char::isDigit)) { pin = it; error = false } },
                    label = { Text(stringResource(R.string.pin_label)) },
                    singleLine = true,
                    isError = error,
                    supportingText = { if (error) Text(stringResource(R.string.pin_2)) },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                )
            }
        },
        confirmButton = { TextButton(onClick = { if (!onPin(pin)) error = true }, enabled = pin.length >= 4) { Text(confirmLabel) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}
