@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package app.pub.ui

import android.text.format.DateFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.pub.core.AskSurface
import com.google.gson.JsonObject
import java.time.Instant

/**
 * The form of PUB's latest question as the builder screen holds it: the surface ([AskSurface], an A2UI v1.0 surface from
 * PUB's own catalog), what the user has entered so far, and what happens on a change and on a tap on one of its buttons.
 */
internal class AskFormState(
    val surface: AskSurface,
    /** The surface's data model with the user's entries. Never changed in place: [onChange] gets the next one. */
    val data: JsonObject,
    /** Whether an answer can be sent now (connected, a model chosen, nothing running). */
    val canSend: Boolean,
    val onChange: (JsonObject) -> Unit,
    val onAnswer: (AskSurface.Answer) -> Unit,
)

/**
 * Draws a form with PUB's own controls, top to bottom. All rules live in [AskSurface] (what a value may be, which checks
 * fail, what a button sends); this only maps each component of the catalog to a control. Styling is PUB's: the agent
 * chooses the components and their order, never colors, type or spacing.
 */
@Composable
internal fun AskForm(state: AskFormState, modifier: Modifier = Modifier) {
    val soleButton = state.surface.items.count { it.isButton } == 1
    Column(modifier.fillMaxWidth().testTag("ask-form"), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        state.surface.items.forEach { item ->
            key(item.id) {
                when (item.type) {
                    AskSurface.TEXT -> Text(item.text,
                        style = if (item.variant == "caption") MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium,
                        color = if (item.variant == "caption") MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
                    AskSurface.TEXT_FIELD -> FormText(item, state)
                    AskSurface.CHECK_BOX -> FormCheck(item, state)
                    AskSurface.CHOICE_PICKER -> FormChoices(item, state)
                    AskSurface.SLIDER -> FormSlider(item, state)
                    AskSurface.DATE_TIME -> FormMoment(item, state)
                    AskSurface.BUTTON -> FormButton(item, state, primary = soleButton || item.variant == "primary")
                }
            }
        }
    }
}

private fun tag(item: AskSurface.Component) = "ask-${item.id}"

/** The message of the input's first failing check. */
@Composable
private fun FormError(item: AskSurface.Component, state: AskFormState) {
    AskSurface.error(item, state.data)?.let {
        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, modifier = Modifier.testTag("${tag(item)}-error"))
    }
}

@Composable
private fun FormText(item: AskSurface.Component, state: AskFormState) {
    val text = AskSurface.text(item, state.data)
    val error = AskSurface.error(item, state.data)
    val long = item.variant == "longText"
    // What the field may hold now: its own limit, or less when the other answers leave less room in the message.
    val limit = state.surface.limit(item, state.data)
    val full = text.length >= limit
    // The count appears as the limit comes near, so a short answer is not followed around by numbers.
    val count = if (text.length * 5 >= limit * 4) "${text.length} / $limit" + (if (full) ". Full: anything longer is not kept." else "") else null
    OutlinedTextField(
        value = text,
        onValueChange = { state.onChange(state.surface.typed(item, state.data, it)) },
        label = { Text(item.label) },
        placeholder = if (item.placeholder.isEmpty()) null else ({ Text(item.placeholder, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .7f)) }),
        // An empty field that still needs a value says so quietly; a wrong value is marked as an error.
        isError = error != null && text.isNotBlank(),
        supportingText = if (error == null && count == null) null else ({
            Column {
                error?.let { Text(it) }
                count?.let {
                    Text(it, color = if (full) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("${tag(item)}-count"))
                }
            }
        }),
        textStyle = MaterialTheme.typography.bodyLarge,
        singleLine = !long,
        minLines = if (long) 3 else 1,
        maxLines = if (long) 8 else 1,
        keyboardOptions = if (item.variant == "number") KeyboardOptions(keyboardType = KeyboardType.Decimal)
            else KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        shape = MaterialTheme.shapes.medium,
        colors = OutlinedTextFieldDefaults.colors(unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow, focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier.fillMaxWidth().testTag(tag(item)),
    )
}

@Composable
private fun FormCheck(item: AskSurface.Component, state: AskFormState) {
    val checked = AskSurface.checked(item, state.data)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .toggleable(checked, role = Role.Checkbox) { state.onChange(AskSurface.withChecked(item, state.data, it)) }.testTag(tag(item)),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Checkbox(checked = checked, onCheckedChange = null)
            Text(item.label, style = MaterialTheme.typography.bodyLarge)
        }
        FormError(item, state)
    }
}

/** One choice or several, as chips or as a list with radio buttons or checkboxes. */
@Composable
private fun FormChoices(item: AskSurface.Component, state: AskFormState) {
    val chosen = AskSurface.chosen(item, state.data)
    val pick = { value: String -> state.onChange(AskSurface.withOption(item, state.data, value)) }
    Column(Modifier.fillMaxWidth().testTag(tag(item)), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(item.label, style = MaterialTheme.typography.labelLarge)
        if (item.chips) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item.options.forEach { option ->
                FilterChip(selected = option.value in chosen, onClick = { pick(option.value) }, label = { Text(option.label) },
                    modifier = Modifier.testTag("${tag(item)}-${option.value}"))
            }
        } else Column(if (item.multiple()) Modifier else Modifier.selectableGroup()) {
            item.options.forEach { option ->
                val selected = option.value in chosen
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    .selectable(selected, role = if (item.multiple()) Role.Checkbox else Role.RadioButton) { pick(option.value) }
                    .testTag("${tag(item)}-${option.value}"),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (item.multiple()) Checkbox(checked = selected, onCheckedChange = null) else RadioButton(selected = selected, onClick = null)
                    Text(option.label, style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
        FormError(item, state)
    }
}

@Composable
private fun FormSlider(item: AskSurface.Component, state: AskFormState) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(item.label, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
            Text(state.surface.display(item, state.data), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.testTag("${tag(item)}-value"))
        }
        // A2UI counts the divisions of the range; the Material slider counts the stops between its ends.
        Slider(value = AskSurface.number(item, state.data).toFloat(),
            onValueChange = { state.onChange(AskSurface.withNumber(item, state.data, it.toDouble())) },
            valueRange = item.min.toFloat()..item.max.toFloat(), steps = (item.steps - 1).coerceAtLeast(0),
            modifier = Modifier.fillMaxWidth().testTag(tag(item)))
        FormError(item, state)
    }
}

/** A date, a time or both, each picked in a dialog. With both, the date comes first: a time alone is not a moment. */
@Composable
private fun FormMoment(item: AskSurface.Component, state: AskFormState) {
    val value = AskSurface.text(item, state.data)
    val date = AskSurface.datePart(item, value)
    val time = AskSurface.timePart(item, value)
    var pickingDate by remember { mutableStateOf(false) }
    var pickingTime by remember { mutableStateOf(false) }
    var refused by remember { mutableStateOf(false) }
    val set = { moment: String ->
        val next = AskSurface.withMoment(item, state.data, moment)
        // The input's own range decides; a moment outside it changes nothing, and the user is told why.
        refused = next === state.data && moment != value
        if (!refused) state.onChange(next)
    }
    Column(Modifier.fillMaxWidth().testTag(tag(item)), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(item.label, style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (item.date) PubOutlinedButton(onClick = { pickingDate = true }, modifier = Modifier.testTag("${tag(item)}-date")) { Text(date.ifEmpty { "Choose a date" }) }
            if (item.time) PubOutlinedButton(onClick = { pickingTime = true }, enabled = !item.date || date.isNotEmpty(),
                modifier = Modifier.testTag("${tag(item)}-time")) { Text(time.ifEmpty { "Choose a time" }) }
            if (value.isNotEmpty()) PubTextButton(onClick = { set("") }) { Text("Clear") }
        }
        if (refused) Text("Not in the allowed range" + (if (item.earliest.isEmpty()) "" else ", from ${item.earliest.replace('T', ' ')}") +
            (if (item.latest.isEmpty()) "" else ", up to ${item.latest.replace('T', ' ')}"),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        FormError(item, state)
    }
    if (pickingDate) {
        val selectable = remember(item) {
            object : SelectableDates { override fun isSelectableDate(utcTimeMillis: Long) = AskSurface.allowsDate(item, AskSurface.isoDate(utcTimeMillis)) }
        }
        val picker = rememberDatePickerState(initialSelectedDateMillis = AskSurface.utcMillis(date), selectableDates = selectable)
        DatePickerDialog(onDismissRequest = { pickingDate = false },
            confirmButton = {
                PubTextButton(onClick = { picker.selectedDateMillis?.let { set(AskSurface.moment(item, AskSurface.isoDate(it), time)) }; pickingDate = false },
                    modifier = Modifier.testTag("ask-date-ok")) { Text("OK") }
            },
            dismissButton = { PubTextButton(onClick = { pickingDate = false }) { Text("Cancel") } }) { DatePicker(picker) }
    }
    if (pickingTime) {
        val picker = rememberTimePickerState(initialHour = time.take(2).toIntOrNull() ?: 12, initialMinute = time.takeLast(2).toIntOrNull() ?: 0,
            is24Hour = DateFormat.is24HourFormat(LocalContext.current))
        AlertDialog(onDismissRequest = { pickingTime = false },
            confirmButton = {
                PubTextButton(onClick = { set(AskSurface.moment(item, date, AskSurface.isoTime(picker.hour, picker.minute))); pickingTime = false },
                    modifier = Modifier.testTag("ask-time-ok")) { Text("OK") }
            },
            dismissButton = { PubTextButton(onClick = { pickingTime = false }) { Text("Cancel") } },
            text = { TimePicker(picker) })
    }
}

/**
 * A tap sends the answers. The button is held while one of its own checks fails, with the reason under it, and while
 * nothing can be sent (no connection to ChatGPT, or a turn is running).
 */
@Composable
private fun FormButton(item: AskSurface.Component, state: AskFormState, primary: Boolean) {
    val error = AskSurface.error(item, state.data)
    val enabled = state.canSend && error == null
    val send = { state.surface.answer(item, state.data, Instant.now().toString())?.let(state.onAnswer); Unit }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        when {
            primary -> PubButton(onClick = send, enabled = enabled, modifier = Modifier.fillMaxWidth().testTag(tag(item))) { Text(item.label) }
            item.variant == "borderless" -> PubTextButton(onClick = send, enabled = enabled, modifier = Modifier.testTag(tag(item))) { Text(item.label) }
            else -> PubOutlinedButton(onClick = send, enabled = enabled, modifier = Modifier.fillMaxWidth().testTag(tag(item))) { Text(item.label) }
        }
        error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.testTag("${tag(item)}-error")) }
    }
}
