package com.tatiana.gymtracker.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp

/**
 * Weight / reps / notes inputs for one set. The text is held locally (keyed by [key]) so typing
 * never fights with the database; every change is reported through [onChange].
 */
@Composable
fun SetValueFields(
    key: Any,
    weight: Double,
    reps: Int,
    notes: String,
    notesPlaceholder: String,
    onChange: (weight: Double, reps: Int, notes: String) -> Unit,
    /** Trainer's target ("10–12", "max"), shown with the reps field. */
    target: String = "",
    extra: @Composable (Modifier) -> Unit = {},
) {
    var weightText by remember(key) { mutableStateOf(if (weight == 0.0) "" else formatWeight(weight)) }
    var repsText by remember(key) { mutableStateOf(if (reps == 0) "" else reps.toString()) }
    var notesText by remember(key) { mutableStateOf(notes) }

    LaunchedEffect(weight) {
        if ((weightText.replace(',', '.').toDoubleOrNull() ?: 0.0) != weight) {
            weightText = if (weight == 0.0) "" else formatWeight(weight)
        }
    }

    fun report() = onChange(
        weightText.replace(',', '.').toDoubleOrNull() ?: 0.0,
        repsText.toIntOrNull() ?: 0,
        notesText,
    )

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = weightText,
                onValueChange = { value ->
                    weightText = value.filter { it.isDigit() || it == '.' || it == ',' }
                    report()
                },
                label = { Text("Weight") },
                placeholder = { Text("0") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
                value = repsText,
                onValueChange = { value ->
                    repsText = value.filter(Char::isDigit)
                    report()
                },
                label = { Text(if (target.isNotEmpty()) "Reps · $target" else "Reps") },
                placeholder = { Text(target.ifEmpty { "0" }) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f),
            )
            extra(Modifier.weight(1f))
        }
        OutlinedTextField(
            value = notesText,
            onValueChange = {
                notesText = it
                report()
            },
            placeholder = { Text(notesPlaceholder) },
            modifier = Modifier.fillMaxWidth(),
            minLines = 1,
            maxLines = 3,
        )
    }
}
