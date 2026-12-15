package com.batterypulse.app.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.batterypulse.app.R

const val MIN_DESIGN_MAH = 500
const val MAX_DESIGN_MAH = 30000

/**
 * Lets the user type the battery capacity (mAh) as a number. [current] is the saved value (0 = automatic),
 * [detected] is what the phone reports, if anything. [onSave] gets 0 for "use automatic".
 */
@Composable
fun DesignCapacityDialog(current: Int, detected: Int?, onSave: (Int) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf(if (current > 0) current.toString() else "") }
    val value = text.toIntOrNull()
    val valid = value != null && value in MIN_DESIGN_MAH..MAX_DESIGN_MAH

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.set_design_capacity)) },
        text = {
            Column {
                Text(
                    stringResource(R.string.design_dialog_hint), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = text,
                    onValueChange = { v -> text = v.filter { it.isDigit() }.take(5) },
                    label = { Text("mAh") },
                    singleLine = true,
                    isError = text.isNotEmpty() && !valid,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp)
                )
                if (text.isNotEmpty() && !valid) {
                    Text(
                        stringResource(R.string.design_range_error), style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 4.dp)
                    )
                }
                if (detected != null) {
                    Text(
                        stringResource(R.string.design_detected, detected), style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp)
                    )
                }
            }
        },
        confirmButton = {
            TextButton(enabled = valid, onClick = { onSave(value ?: 0) }) { Text(stringResource(R.string.action_save)) }
        },
        dismissButton = {
            Row {
                if (current > 0) {
                    TextButton(onClick = { onSave(0) }) { Text(stringResource(R.string.action_use_auto)) }
                }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
            }
        }
    )
}
