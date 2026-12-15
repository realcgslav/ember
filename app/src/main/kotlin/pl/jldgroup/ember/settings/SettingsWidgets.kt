package pl.jldgroup.ember.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import pl.jldgroup.ember.R
import pl.jldgroup.ember.net.ApiResult
import pl.jldgroup.ember.net.UiText
import pl.jldgroup.ember.net.asString
import pl.jldgroup.ember.session.PendingItem
import pl.jldgroup.ember.ui.EmberColors
import pl.jldgroup.ember.ui.springyClick
import java.text.Collator
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val FieldShape = RoundedCornerShape(14.dp)

@Composable
internal fun SectionTitle(text: String) {
    Text(
        text,
        fontSize = 13.sp, fontWeight = FontWeight.Bold, color = EmberColors.inkSoft,
        modifier = Modifier.padding(top = 22.dp, bottom = 8.dp, start = 4.dp)
    )
}

@Composable
internal fun Card(content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(22.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(EmberColors.surface)
            .border(1.dp, EmberColors.surfaceBorder, shape)
            .padding(16.dp)
    ) { content() }
}

@Composable
internal fun Label(text: String) {
    Text(text, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = EmberColors.inkSoft)
}

@Composable
internal fun Hint(text: String) {
    Text(text, fontSize = 13.sp, lineHeight = 18.sp, color = EmberColors.inkSoft)
}

@Composable
internal fun Divider() {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp)
            .height(1.dp)
            .background(EmberColors.surfaceBorder)
    )
}

@Composable
internal fun TextAction(label: String, onClick: () -> Unit) {
    Text(
        label,
        color = EmberColors.accentText, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.springyClick(pressedScale = 0.96f, onClick = onClick).padding(vertical = 6.dp)
    )
}

@Composable
internal fun ActionButton(label: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        (if (enabled) Modifier.springyClick(pressedScale = 0.97f, onClick = onClick) else Modifier)
            .fillMaxWidth()
            .height(48.dp)
            .clip(CircleShape)
            .background(if (enabled) EmberColors.accentGradient else SolidColor(EmberColors.surfaceBorder)),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            color = if (enabled) EmberColors.onAccent else EmberColors.inkSoft,
            fontSize = 15.sp, fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
internal fun ResultRow(service: String, result: ApiResult<UiText>) {
    val (text, ok) = when (result) {
        is ApiResult.Ok -> result.value.asString() to true
        is ApiResult.Err -> result.message.asString() to false
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Icon(
            if (ok) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
            stringResource(if (ok) R.string.result_ok else R.string.result_error),
            tint = if (ok) EmberColors.success else EmberColors.accentText,
            modifier = Modifier.size(18.dp)
        )
        Spacer(Modifier.width(8.dp))
        Text("$service: $text", fontSize = 13.sp, color = EmberColors.ink)
    }
}

/** A row of exclusive choices. */
@Composable
internal fun <T> ChipRow(
    options: List<T>,
    selected: T?,
    label: @Composable (T) -> String,
    onPick: (T) -> Unit,
) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        options.forEach { option ->
            val active = option == selected
            Box(
                Modifier
                    .weight(1f)
                    .springyClick(haptic = HapticFeedbackType.SegmentTick, pressedScale = 0.95f) { onPick(option) }
                    .height(40.dp)
                    .clip(CircleShape)
                    .then(
                        if (active) Modifier.background(EmberColors.accentGradient)
                        else Modifier.background(EmberColors.bgTop)
                    )
                    .border(1.dp, if (active) Color.Transparent else EmberColors.surfaceBorder, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    label(option),
                    color = if (active) EmberColors.onAccent else EmberColors.ink,
                    fontSize = 13.sp,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
internal fun OptionRow(title: String, subtitle: String?, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                title,
                fontSize = 15.sp,
                color = if (selected) EmberColors.accentText else EmberColors.ink,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            )
            if (!subtitle.isNullOrEmpty()) Text(subtitle, fontSize = 12.sp, color = EmberColors.inkSoft)
        }
        if (selected) {
            Spacer(Modifier.width(8.dp))
            Icon(
                Icons.Rounded.CheckCircle, stringResource(R.string.option_selected),
                tint = EmberColors.accentText, modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
internal fun PickerRow(title: String, value: String, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .springyClick(pressedScale = 0.98f, onClick = onClick)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = EmberColors.ink)
            Text(value, fontSize = 13.sp, color = EmberColors.inkSoft)
        }
        Icon(Icons.Rounded.ChevronRight, null, tint = EmberColors.inkSoft, modifier = Modifier.size(22.dp))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SpeechLanguageSheet(selected: String, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    val locale = LocalConfiguration.current.locales[0]
    val all = remember(locale) {
        val collator = Collator.getInstance(locale)
        SpeechLanguages.all.map { it.code to it.label(locale) }.sortedWith(compareBy(collator) { it.second })
    }
    var query by remember { mutableStateOf("") }
    val shown = remember(query) {
        val q = query.trim()
        if (q.isEmpty()) all
        else all.filter { (code, label) -> label.contains(q, ignoreCase = true) || code.startsWith(q, ignoreCase = true) }
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = EmberColors.bgTop,
        contentColor = EmberColors.ink,
    ) {
        Column(Modifier.fillMaxHeight(0.86f).padding(horizontal = 16.dp)) {
            Text(stringResource(R.string.speech_language), fontSize = 20.sp, fontWeight = FontWeight.Bold, color = EmberColors.ink)
            Spacer(Modifier.height(10.dp))
            Field(query, { query = it }, stringResource(R.string.search))
            Spacer(Modifier.height(8.dp))
            LazyColumn(Modifier.fillMaxWidth()) {
                if (query.isBlank()) item(key = "auto") {
                    OptionRow(stringResource(R.string.auto_detect), null, selected.isBlank()) { onPick("") }
                }
                items(shown, key = { it.first }) { (code, label) ->
                    OptionRow(label, null, selected == code) { onPick(code) }
                }
            }
        }
    }
}

@Composable
internal fun QueueRow(item: PendingItem, onDelete: () -> Unit) {
    val stamp = remember(item.createdAt) {
        SimpleDateFormat("d MMM, HH:mm", Locale.getDefault()).format(Date(item.createdAt))
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(
                if (item.ready) stringResource(R.string.queue_ready) else stringResource(R.string.queue_waiting, item.seconds),
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = if (item.ready) EmberColors.accentText else EmberColors.ink
            )
            Text(stamp, fontSize = 12.sp, color = EmberColors.inkSoft)
            if (item.preview.isNotBlank()) {
                Text(
                    item.preview,
                    fontSize = 12.sp, color = EmberColors.inkSoft,
                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        Box(
            Modifier.size(44.dp).springyClick(haptic = HapticFeedbackType.Reject, onClick = onDelete),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Rounded.Delete, stringResource(R.string.delete), tint = EmberColors.inkSoft, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
internal fun SwitchRow(title: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, fontSize = 15.sp, color = EmberColors.ink, modifier = Modifier.weight(1f))
        EmberSwitch(checked, onChange)
    }
}

@Composable
internal fun ToggleRow(
    icon: ImageVector?,
    title: String,
    subtitle: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) {
            Icon(icon, null, tint = EmberColors.accent, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = EmberColors.ink)
            Text(subtitle, fontSize = 13.sp, color = EmberColors.inkSoft)
        }
        Spacer(Modifier.width(8.dp))
        EmberSwitch(checked, onChange)
    }
}

@Composable
private fun EmberSwitch(checked: Boolean, onChange: (Boolean) -> Unit) {
    val haptics = LocalHapticFeedback.current
    Switch(
        checked = checked,
        onCheckedChange = {
            haptics.performHapticFeedback(if (it) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
            onChange(it)
        },
        colors = SwitchDefaults.colors(
            checkedTrackColor = EmberColors.accent,
            checkedThumbColor = EmberColors.onAccent,
            uncheckedTrackColor = EmberColors.bgTop,
            uncheckedThumbColor = EmberColors.inkSoft,
            uncheckedBorderColor = EmberColors.inkSoft,
        )
    )
}

@Composable
internal fun SetupRow(icon: ImageVector, title: String, done: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().springyClick(pressedScale = 0.98f, onClick = onClick).padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = EmberColors.accent, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(12.dp))
        Text(title, fontSize = 15.sp, color = EmberColors.ink, modifier = Modifier.weight(1f))
        if (done) Icon(Icons.Rounded.CheckCircle, stringResource(R.string.done), tint = EmberColors.success, modifier = Modifier.size(22.dp))
        else Text(stringResource(R.string.set_up), color = EmberColors.accentText, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
    }
}

@Composable
internal fun Field(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    secret: Boolean = false,
    minLines: Int = 1,
    enabled: Boolean = true,
) {
    var show by remember { mutableStateOf(false) }
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        enabled = enabled,
        label = { Text(label, fontSize = 13.sp) },
        singleLine = minLines == 1,
        minLines = minLines,
        visualTransformation = if (secret && !show) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = if (secret) KeyboardOptions(keyboardType = KeyboardType.Password) else KeyboardOptions.Default,
        trailingIcon = if (secret && value.isNotEmpty()) {
            {
                Text(
                    stringResource(if (show) R.string.hide else R.string.show),
                    color = EmberColors.accentText, fontSize = 13.sp,
                    modifier = Modifier.clickable { show = !show }.padding(horizontal = 10.dp, vertical = 12.dp)
                )
            }
        } else null,
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = EmberColors.accent,
            focusedLabelColor = EmberColors.accentText,
            unfocusedBorderColor = EmberColors.surfaceBorder,
            disabledBorderColor = EmberColors.surfaceBorder,
            cursorColor = EmberColors.accent,
            focusedTextColor = EmberColors.ink,
            unfocusedTextColor = EmberColors.ink,
        ),
        shape = FieldShape,
        modifier = Modifier.fillMaxWidth()
    )
}
