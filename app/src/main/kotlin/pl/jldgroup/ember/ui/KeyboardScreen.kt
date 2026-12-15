package pl.jldgroup.ember.ui

import android.content.res.Configuration
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import pl.jldgroup.ember.R
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import pl.jldgroup.ember.session.Phase
import pl.jldgroup.ember.session.SessionController
import pl.jldgroup.ember.session.UiState
import pl.jldgroup.ember.settings.TargetLanguage
import pl.jldgroup.ember.settings.ToolbarAlignment
import pl.jldgroup.ember.settings.ToolbarItem

/** Seven toolbar items have to fit a 400dp-wide phone with space between them. */
private val TOOLBAR_ITEM = 42.dp

@Composable
fun KeyboardScreen(
    controller: SessionController,
    onOpenSettings: () -> Unit,
    onDarkChanged: (Boolean) -> Unit,
) {
    val state by controller.state.collectAsState()
    val dark = state.themeMode.isDark()
    // the system draws its own buttons over the bottom edge and has to know the background
    LaunchedEffect(dark) { onDarkChanged(dark) }
    EmberTheme(state.themeMode) {
        Keyboard(state, controller, onOpenSettings)
    }
}

@Composable
private fun Keyboard(
    state: UiState,
    controller: SessionController,
    onOpenSettings: () -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val recordingActive = state.phase == Phase.RECORDING || state.phase == Phase.PAUSED
    var showLanguages by remember { mutableStateOf(false) }

    // a phone on its side has no room for the full height
    val compact = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    Box(
        Modifier
            .fillMaxWidth()
            .background(EmberColors.bgGradient)
            .height((if (compact) 190.dp else 264.dp) + bottomInset)
    ) {
        Column(Modifier.fillMaxSize().padding(bottom = bottomInset)) {
            Toolbar(state, controller, onOpenSettings, onPickLanguage = { showLanguages = true })
            Box(Modifier.fillMaxWidth().weight(1f)) {
                Row(
                    Modifier.align(Alignment.Center),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    SideButton(
                        visible = recordingActive,
                        icon = if (state.phase == Phase.PAUSED) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                        label = stringResource(if (state.phase == Phase.PAUSED) R.string.kb_resume else R.string.kb_pause),
                        onClick = { controller.togglePause() }
                    )
                    Spacer(Modifier.width(6.dp))
                    BlobButton(state.phase, controller, if (compact) 128.dp else 206.dp)
                    Spacer(Modifier.width(6.dp))
                    SideButton(
                        visible = recordingActive || state.phase == Phase.PROCESSING,
                        icon = Icons.Rounded.Close,
                        label = stringResource(if (recordingActive) R.string.kb_cancel_recording else R.string.kb_stop),
                        haptic = HapticFeedbackType.Reject,
                        onClick = {
                            if (recordingActive) controller.cancelRecording() else controller.cancelProcessing()
                        }
                    )
                }
                BottomLine(
                    state, controller, onOpenSettings,
                    Modifier.align(Alignment.BottomCenter).padding(bottom = 4.dp)
                )
            }
        }

        AnimatedVisibility(
            visible = showLanguages,
            enter = fadeIn(tween(160)) + slideInVertically(spring(stiffness = Spring.StiffnessMediumLow)) { it / 8 },
            exit = fadeOut(tween(120)),
        ) {
            LanguagePanel(
                current = state.targetLang,
                bottomInset = bottomInset,
                onPick = {
                    haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                    controller.setTargetLanguage(it)
                    showLanguages = false
                },
                onDismiss = { showLanguages = false },
            )
        }
    }
}

@Composable
private fun Toolbar(
    state: UiState,
    controller: SessionController,
    onOpenSettings: () -> Unit,
    onPickLanguage: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            // fixed height keeps the blob centred no matter how many buttons are shown
            .height(TOOLBAR_ITEM + 20.dp)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = when (state.toolbarAlignment) {
            ToolbarAlignment.START -> Arrangement.spacedBy(8.dp, Alignment.Start)
            ToolbarAlignment.CENTER -> Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
            ToolbarAlignment.END -> Arrangement.spacedBy(8.dp, Alignment.End)
            ToolbarAlignment.JUSTIFY -> Arrangement.SpaceBetween
        }
    ) {
        for (item in ToolbarItem.entries) {
            if (item.id !in state.visibleTools) continue
            when (item) {
                ToolbarItem.MAGIC ->
                    PillButton(Icons.Rounded.AutoAwesome, stringResource(item.label)) { controller.magicFix() }

                ToolbarItem.TRANSLATE ->
                    PillButton(Icons.Rounded.Translate, stringResource(item.label)) { controller.translateField() }

                ToolbarItem.AUTO_TRANSLATE -> AutoTranslateChip(
                    active = state.autoTranslate,
                    lang = state.targetLang,
                    onClick = { controller.toggleAutoTranslate() },
                    onLongClick = onPickLanguage
                )

                ToolbarItem.COMMAND -> PillButton(
                    Icons.Rounded.RecordVoiceOver, stringResource(item.label),
                    active = state.commandMode,
                ) { controller.toggleCommandMode() }

                ToolbarItem.BACKSPACE ->
                    RepeatingPillButton(Icons.AutoMirrored.Rounded.Backspace, stringResource(item.label)) {
                        controller.deleteBackspace()
                    }

                ToolbarItem.CLEAR ->
                    PillButton(Icons.Rounded.DeleteSweep, stringResource(item.label)) { controller.clearAll() }

                ToolbarItem.SETTINGS ->
                    PillButton(Icons.Rounded.Settings, stringResource(item.label)) { onOpenSettings() }
            }
        }
    }
}

private class BlobLabels(val record: String, val processing: String, val finish: String)

@Composable
private fun BlobButton(phase: Phase, controller: SessionController, size: Dp) {
    val recording = phase == Phase.RECORDING || phase == Phase.PAUSED
    val label = BlobLabels(
        stringResource(R.string.kb_record),
        stringResource(R.string.kb_processing),
        stringResource(R.string.kb_finish_recording),
    )
    Box(
        Modifier
            .size(size)
            .semantics {
                contentDescription = when (phase) {
                    Phase.IDLE -> label.record
                    Phase.PROCESSING -> label.processing
                    else -> label.finish
                }
            }
            .springyClick(
                haptic = when (phase) {
                    Phase.IDLE -> HapticFeedbackType.ToggleOn
                    Phase.PROCESSING -> null
                    else -> HapticFeedbackType.ToggleOff
                },
                pressedScale = 0.94f,
            ) { controller.toggleRecord() },
        contentAlignment = Alignment.Center
    ) {
        EmberBlob(
            phase = phase,
            level = { controller.amplitude.value },
            modifier = Modifier.fillMaxSize()
        )
        if (recording) {
            RecordingClock(controller, Modifier.align(Alignment.BottomCenter).padding(bottom = 2.dp))
        }
    }
}

/** One line under the blob, one message at a time: what happened, what runs, what waits. */
@Composable
private fun BottomLine(
    state: UiState,
    controller: SessionController,
    onOpenSettings: () -> Unit,
    modifier: Modifier,
) {
    val line = when {
        state.status != null -> Line.Status(state.status)
        state.phase == Phase.PROCESSING -> Line.Working(state.processingLabel)
        state.phase != Phase.IDLE -> Line.None
        state.pendingReady > 0 -> Line.Ready(state.pendingReady)
        state.pendingWaiting > 0 -> Line.Waiting(state.pendingWaiting)
        else -> Line.None
    }
    AnimatedContent(
        line,
        modifier,
        transitionSpec = {
            (fadeIn(tween(180)) + slideInVertically(spring(stiffness = Spring.StiffnessMediumLow)) { it / 2 })
                .togetherWith(fadeOut(tween(120)))
                .using(SizeTransform(clip = false))
        },
        contentAlignment = Alignment.BottomCenter,
        label = "line"
    ) { current ->
        when (current) {
            Line.None -> Spacer(Modifier.height(1.dp))
            is Line.Status -> LineText(
                current.text, EmberColors.onToast,
                Modifier.clip(CircleShape).background(EmberColors.toast)
            )
            is Line.Working -> LineText(
                current.label, EmberColors.ink,
                Modifier.clip(CircleShape).background(EmberColors.surface.copy(alpha = 0.85f))
            )
            is Line.Ready -> Row(
                Modifier
                    .springyClick(haptic = HapticFeedbackType.Confirm) { controller.insertRecoveredTexts() }
                    .clip(CircleShape)
                    .background(EmberColors.accentGradient)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.Download, null, tint = EmberColors.onAccent, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    pluralStringResource(R.plurals.kb_insert_recovered, current.count, current.count),
                    color = EmberColors.onAccent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold
                )
            }
            is Line.Waiting -> LineText(
                pluralStringResource(R.plurals.kb_waiting, current.count, current.count),
                EmberColors.inkSoft,
                Modifier
                    .springyClick { onOpenSettings() }
                    .clip(CircleShape)
                    .background(EmberColors.surface.copy(alpha = 0.7f))
            )
        }
    }
}

private sealed interface Line {
    data object None : Line
    data class Status(val text: String) : Line
    data class Working(val label: String) : Line
    data class Ready(val count: Int) : Line
    data class Waiting(val count: Int) : Line
}

@Composable
private fun LineText(text: String, color: Color, modifier: Modifier) {
    Text(
        text,
        color = color,
        fontSize = 13.sp,
        fontWeight = FontWeight.Medium,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .padding(horizontal = 16.dp)
            .then(modifier)
            .padding(horizontal = 14.dp, vertical = 7.dp)
    )
}

/** On its own, so a ticking second redraws two digits instead of the whole keyboard. */
@Composable
private fun RecordingClock(controller: SessionController, modifier: Modifier) {
    val seconds by controller.recordSeconds.collectAsState()
    Text(
        "%d:%02d".format(seconds / 60, seconds % 60),
        color = EmberColors.inkSoft,
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium,
        modifier = modifier
    )
}

/** Full-cover language shortlist; an IME has no Activity window, so it renders inline. */
@Composable
private fun LanguagePanel(
    current: String,
    bottomInset: Dp,
    onPick: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxSize()
            .background(EmberColors.bgGradient)
            .verticalScroll(rememberScrollState())
            .padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = bottomInset)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.kb_translation_language),
                fontSize = 14.sp, fontWeight = FontWeight.Bold, color = EmberColors.ink
            )
            Spacer(Modifier.weight(1f))
            Box(
                Modifier
                    .size(40.dp)
                    .springyClick(onClick = onDismiss),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Rounded.Close, stringResource(R.string.close),
                    tint = EmberColors.inkSoft, modifier = Modifier.size(18.dp)
                )
            }
        }
        TargetLanguage.entries.chunked(2).forEach { row ->
            Row(
                Modifier.fillMaxWidth().padding(bottom = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                row.forEach { lang ->
                    val active = lang.code.equals(current, ignoreCase = true)
                    Box(
                        Modifier
                            .weight(1f)
                            .springyClick(haptic = null, pressedScale = 0.95f) { onPick(lang.code) }
                            .height(34.dp)
                            .clip(RoundedCornerShape(50))
                            .then(
                                if (active) Modifier.background(EmberColors.accentGradient)
                                else Modifier.background(EmberColors.surface)
                            )
                            .border(
                                1.dp,
                                if (active) Color.Transparent else EmberColors.surfaceBorder,
                                RoundedCornerShape(50)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            lang.label,
                            color = if (active) EmberColors.onAccent else EmberColors.ink,
                            fontSize = 13.sp,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal
                        )
                    }
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

/** The raised round surface every toolbar button shares. */
@Composable
private fun Modifier.key(active: Boolean): Modifier = this
    .shadow(
        if (EmberColors.isDark) 0.dp else 6.dp, CircleShape,
        spotColor = EmberColors.accent.copy(alpha = 0.25f)
    )
    .clip(CircleShape)
    .then(
        if (active) Modifier.background(EmberColors.accentGradient)
        else Modifier.background(EmberColors.surface)
    )
    .border(1.dp, if (active) Color.Transparent else EmberColors.surfaceBorder, CircleShape)

@Composable
private fun PillButton(
    icon: ImageVector,
    contentDescription: String,
    active: Boolean = false,
    onClick: () -> Unit,
) {
    Box(
        Modifier
            .springyClick(onClick = onClick)
            .size(TOOLBAR_ITEM)
            .key(active),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            icon, contentDescription,
            tint = if (active) EmberColors.onAccent else EmberColors.ink,
            modifier = Modifier.size(20.dp)
        )
    }
}

/** Backspace: tap deletes one char, hold repeats with acceleration. */
@Composable
private fun RepeatingPillButton(
    icon: ImageVector,
    contentDescription: String,
    onTick: () -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    var held by remember { mutableStateOf(false) }
    val scale = animateFloatAsState(if (held) 0.88f else 1f, label = "held")
    Box(
        Modifier
            .graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
            }
            .size(TOOLBAR_ITEM)
            .key(active = false)
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        held = true
                        haptics.performHapticFeedback(HapticFeedbackType.VirtualKey)
                        onTick()
                        val repeater = scope.launch {
                            delay(420)
                            var interval = 220L
                            while (isActive) {
                                haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
                                onTick()
                                delay(interval)
                                if (interval > 60) interval -= 25
                            }
                        }
                        tryAwaitRelease()
                        repeater.cancel()
                        held = false
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription, tint = EmberColors.ink, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun AutoTranslateChip(
    active: Boolean,
    lang: String,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val tint = if (active) EmberColors.onAccent else EmberColors.ink
    Row(
        Modifier
            .springyClick(onLongClick = onLongClick, onClick = onClick)
            .height(TOOLBAR_ITEM)
            .key(active)
            .padding(horizontal = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Rounded.Translate, stringResource(R.string.auto_translate), tint = tint, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(5.dp))
        Text(lang.uppercase(), color = tint, fontSize = 13.sp, fontWeight = FontWeight.Bold)
    }
}

/**
 * Pause / cancel buttons that materialize out of a blur when recording starts.
 * The glow is a radial gradient painted INSIDE an oversized layer and the blur uses
 * content stays well inside it — nothing reaches the edge, so nothing gets clipped square.
 */
@Composable
private fun SideButton(
    visible: Boolean,
    icon: ImageVector,
    label: String,
    haptic: HapticFeedbackType = HapticFeedbackType.VirtualKey,
    onClick: () -> Unit,
) {
    val shown = animateFloatAsState(if (visible) 1f else 0f, tween(320), label = "side")
    val glow = EmberColors.glow
    // out of the tree once it has faded, so neither touch nor TalkBack can find it
    val present by remember { derivedStateOf { shown.value > 0f } }
    if (!present && !visible) {
        Spacer(Modifier.size(88.dp))
        return
    }
    Box(
        Modifier
            .size(88.dp)
            .graphicsLayer {
                val v = shown.value
                alpha = v
                scaleX = 0.7f + 0.3f * v
                scaleY = scaleX
                val radius = (1f - v) * 14.dp.toPx()
                renderEffect = if (radius > 0.5f) BlurEffect(radius, radius, TileMode.Decal) else null
            },
        contentAlignment = Alignment.Center
    ) {
        Box(
            Modifier
                .size(88.dp)
                .background(
                    Brush.radialGradient(
                        listOf(glow.copy(alpha = 0.22f), Color.Transparent)
                    )
                )
        )
        Box(
            (if (visible) Modifier.springyClick(haptic = haptic, onClick = onClick) else Modifier)
                .size(56.dp)
                .clip(CircleShape)
                .background(EmberColors.surface)
                .border(1.dp, EmberColors.surfaceBorder, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, label, tint = EmberColors.accentText, modifier = Modifier.size(26.dp))
        }
    }
}
