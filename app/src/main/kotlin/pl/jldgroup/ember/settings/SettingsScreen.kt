package pl.jldgroup.ember.settings

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.annotation.StringRes
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import pl.jldgroup.ember.R
import pl.jldgroup.ember.net.AnthropicClient
import pl.jldgroup.ember.net.ApiResult
import pl.jldgroup.ember.net.DeepSeekClient
import pl.jldgroup.ember.net.UiText
import pl.jldgroup.ember.net.ElevenLabsBatch
import pl.jldgroup.ember.session.PendingItem
import pl.jldgroup.ember.session.PendingQueue
import pl.jldgroup.ember.session.Phase
import pl.jldgroup.ember.ui.EmberBlob
import pl.jldgroup.ember.ui.EmberColors

data class SetupState(val imeEnabled: Boolean, val micGranted: Boolean) {
    val done: Boolean get() = imeEnabled && micGranted
}

@Composable
fun SettingsScreen(
    prefs: Prefs,
    queue: PendingQueue,
    version: String,
    setup: SetupState,
    themeMode: ThemeMode,
    onThemeMode: (ThemeMode) -> Unit,
    onEnableIme: () -> Unit,
    onGrantMic: () -> Unit,
    onOpenLink: (String) -> Unit,
) {
    // decrypting the keys takes a moment, so the first frame does not wait for it
    val ready by produceState(false) {
        withContext(Dispatchers.IO) { prefs.warmUp() }
        value = true
    }
    var sheet by rememberSaveable { mutableStateOf<String?>(null) }
    var sttLang by remember { mutableStateOf(prefs.transcriptionLanguage) }
    val navigation = WindowInsets.navigationBars.asPaddingValues()

    Box(Modifier.fillMaxSize().background(EmberColors.bgGradient)) {
        LazyColumn(
            // the top inset stays outside, otherwise content scrolls up underneath the status bar
            Modifier.fillMaxSize().statusBarsPadding().imePadding(),
            contentPadding = PaddingValues(
                start = 20.dp, end = 20.dp, bottom = navigation.calculateBottomPadding() + 32.dp
            ),
        ) {
            item(key = "header") { Header(version) }
            // once everything is granted there is nothing left to do here
            if (!setup.done) section(R.string.section_setup) {
                SetupRow(Icons.Rounded.Keyboard, stringResource(R.string.setup_enable_ime), setup.imeEnabled, onEnableIme)
                Divider()
                SetupRow(Icons.Rounded.Mic, stringResource(R.string.setup_mic), setup.micGranted, onGrantMic)
            }
            item(key = "ai") { AiSection(prefs, ready) }
            item(key = "queue") { QueueSection(queue) }
            section(R.string.section_transcription) {
                var realtime by remember { mutableStateOf(prefs.useRealtime) }
                ToggleRow(
                    icon = Icons.Rounded.Bolt,
                    title = stringResource(R.string.live),
                    subtitle = stringResource(if (realtime) R.string.live_on else R.string.live_off),
                    checked = realtime,
                ) { realtime = it; prefs.useRealtime = it }
                Divider()
                PickerRow(
                    stringResource(R.string.speech_language),
                    SpeechLanguages.labelOf(sttLang, LocalConfiguration.current.locales[0])
                        ?: stringResource(R.string.auto_detect),
                ) { sheet = SHEET_SPEECH }
            }
            section(R.string.section_translation) {
                var targetLang by remember { mutableStateOf(prefs.targetLanguage) }
                var autoTranslate by remember { mutableStateOf(prefs.autoTranslate) }
                Field(
                    targetLang, { targetLang = it; prefs.targetLanguage = it },
                    stringResource(R.string.target_language_hint)
                )
                Spacer(Modifier.height(12.dp))
                ToggleRow(
                    icon = null,
                    title = stringResource(R.string.auto_translate_title),
                    subtitle = stringResource(R.string.auto_translate_subtitle),
                    checked = autoTranslate,
                ) { autoTranslate = it; prefs.autoTranslate = it }
            }
            section(R.string.section_appearance) {
                Label(stringResource(R.string.theme))
                Spacer(Modifier.height(8.dp))
                ChipRow(ThemeMode.entries, themeMode, { stringResource(it.label) }, onThemeMode)
                Divider()
                ToolbarSettings(prefs)
            }
            section(R.string.section_magic) {
                var prompt by remember { mutableStateOf(prefs.magicPrompt) }
                PromptEditor(
                    stringResource(R.string.magic_hint),
                    prompt, Prefs.DEFAULT_MAGIC_PROMPT,
                ) { prompt = it; prefs.magicPrompt = it }
            }
            section(R.string.command_mode) {
                var prompt by remember { mutableStateOf(prefs.commandPrompt) }
                PromptEditor(
                    stringResource(R.string.command_hint),
                    prompt, Prefs.DEFAULT_COMMAND_PROMPT,
                ) { prompt = it; prefs.commandPrompt = it }
            }
            section(R.string.section_about) { About(version, onOpenLink) }
        }
    }

    if (sheet == SHEET_SPEECH) {
        SpeechLanguageSheet(
            selected = sttLang,
            onPick = { sttLang = it; prefs.transcriptionLanguage = it; sheet = null },
            onDismiss = { sheet = null },
        )
    }
}

private const val SHEET_SPEECH = "speech"

private fun LazyListScope.section(@StringRes title: Int, content: @Composable () -> Unit) {
    item(key = title) {
        SectionTitle(stringResource(title))
        Card(content)
    }
}

@Composable
private fun Header(version: String) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth().height(190.dp), contentAlignment = Alignment.Center) {
            EmberBlob(phase = Phase.IDLE, level = { 0f }, modifier = Modifier.size(170.dp))
            Text(
                "Ember",
                fontSize = 34.sp, fontWeight = FontWeight.Bold, color = EmberColors.ink,
                modifier = Modifier.align(Alignment.BottomCenter)
            )
        }
        Text(
            stringResource(R.string.tagline),
            fontSize = 14.sp, color = EmberColors.inkSoft,
            modifier = Modifier.padding(top = 4.dp)
        )
        Text(
            stringResource(R.string.version, version),
            fontSize = 12.sp, color = EmberColors.inkSoft,
            modifier = Modifier.padding(top = 6.dp, bottom = 8.dp)
        )
    }
}

@Composable
private fun AiSection(prefs: Prefs, ready: Boolean) {
    var elKey by remember(ready) { mutableStateOf(if (ready) prefs.elevenLabsKey else "") }
    var dsKey by remember(ready) { mutableStateOf(if (ready) prefs.deepSeekKey else "") }
    var anKey by remember(ready) { mutableStateOf(if (ready) prefs.anthropicKey else "") }
    var provider by remember(ready) { mutableStateOf(if (ready) prefs.aiProvider else null) }
    var claudeModel by remember { mutableStateOf(prefs.claudeModel) }

    Column {
        SectionTitle(stringResource(R.string.section_keys))
        Card {
            // an edit made before the keys are loaded would overwrite them
            Field(elKey, { elKey = it; prefs.elevenLabsKey = it }, stringResource(R.string.key_label, "ElevenLabs"), secret = true, enabled = ready)
            Spacer(Modifier.height(12.dp))
            Field(
                dsKey, { dsKey = it; prefs.deepSeekKey = it; provider = prefs.aiProvider },
                stringResource(R.string.key_label, "DeepSeek"), secret = true, enabled = ready
            )
            Spacer(Modifier.height(12.dp))
            Field(
                anKey, { anKey = it; prefs.anthropicKey = it; provider = prefs.aiProvider },
                stringResource(R.string.key_label, "Anthropic"), secret = true, enabled = ready
            )
            Spacer(Modifier.height(16.dp))
            ConnectionTest(prefs, provider, dsKey.isNotBlank(), anKey.isNotBlank())
        }

        SectionTitle(stringResource(R.string.section_model))
        Card {
            Column(Modifier.animateContentSize()) {
                Hint(stringResource(R.string.model_hint))
                Spacer(Modifier.height(10.dp))
                ChipRow(AiProvider.entries, provider, { it.label }) { provider = it; prefs.aiProvider = it }
                if (provider == AiProvider.ANTHROPIC) {
                    Spacer(Modifier.height(6.dp))
                    ClaudeModel.entries.forEach { model ->
                        OptionRow(model.label, stringResource(model.hint), selected = claudeModel == model) {
                            claudeModel = model
                            prefs.claudeModel = model
                        }
                    }
                }
                val keyMissing = ready && when (provider) {
                    AiProvider.DEEPSEEK -> dsKey.isBlank()
                    AiProvider.ANTHROPIC -> anKey.isBlank()
                    null -> false
                }
                if (keyMissing) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        stringResource(R.string.add_key_for_model, provider?.company.orEmpty()),
                        fontSize = 12.sp, color = EmberColors.accentText
                    )
                }
            }
        }
    }
}

@Composable
private fun ConnectionTest(prefs: Prefs, provider: AiProvider?, hasDeepSeek: Boolean, hasAnthropic: Boolean) {
    val elevenLabs = remember { ElevenLabsBatch { prefs.elevenLabsKey } }
    val deepSeek = remember { DeepSeekClient { prefs.deepSeekKey } }
    val anthropic = remember { AnthropicClient({ prefs.anthropicKey }, { prefs.claudeModel }) }
    val scope = rememberCoroutineScope()
    var testing by remember { mutableStateOf(false) }
    var results by remember { mutableStateOf(emptyMap<String, ApiResult<UiText>>()) }

    Column(Modifier.animateContentSize()) {
        ActionButton(
            label = stringResource(if (testing) R.string.testing else R.string.test_connection),
            enabled = !testing,
        ) {
            testing = true
            results = emptyMap()
            scope.launch {
                coroutineScope {
                    fun check(name: String, test: suspend () -> ApiResult<UiText>) =
                        launch { test().let { results = results + (name to it) } }
                    check("ElevenLabs") { elevenLabs.testConnection() }
                    // a provider the user does not use is not a failure worth reporting
                    if (hasDeepSeek || provider == AiProvider.DEEPSEEK) check("DeepSeek") { deepSeek.testConnection() }
                    if (hasAnthropic || provider == AiProvider.ANTHROPIC) check("Anthropic") { anthropic.testConnection() }
                }
                testing = false
            }
        }
        listOf("ElevenLabs", "DeepSeek", "Anthropic").forEach { name ->
            results[name]?.let {
                Spacer(Modifier.height(10.dp))
                ResultRow(name, it)
            }
        }
        if (results.values.any { it is ApiResult.Err && it.retryable }) {
            Spacer(Modifier.height(10.dp))
            Hint(stringResource(R.string.network_hint))
        }
    }
}

@Composable
private fun QueueSection(queue: PendingQueue) {
    val scope = rememberCoroutineScope()
    var items by remember { mutableStateOf(emptyList<PendingItem>()) }
    LaunchedEffect(Unit) { items = withContext(Dispatchers.IO) { queue.list() } }

    fun change(action: () -> Unit) {
        scope.launch {
            items = withContext(Dispatchers.IO) {
                action()
                queue.list()
            }
        }
    }

    Column {
        SectionTitle(stringResource(R.string.section_queue))
        Card {
            Column(Modifier.animateContentSize()) {
                if (items.isEmpty()) {
                    Hint(stringResource(R.string.queue_empty))
                } else {
                    items.forEachIndexed { index, item ->
                        if (index > 0) Divider()
                        QueueRow(item) { change { queue.delete(item.id) } }
                    }
                    Spacer(Modifier.height(12.dp))
                    TextAction(stringResource(R.string.queue_clear)) { change { queue.clearAll() } }
                }
            }
        }
    }
}

@Composable
private fun ToolbarSettings(prefs: Prefs) {
    var visibleTools by remember { mutableStateOf(prefs.visibleTools) }
    var alignment by remember { mutableStateOf(ToolbarAlignment.fromId(prefs.toolbarAlignment)) }
    Label(stringResource(R.string.toolbar_alignment))
    Spacer(Modifier.height(8.dp))
    ChipRow(ToolbarAlignment.entries, alignment, { stringResource(it.label) }) {
        alignment = it
        prefs.toolbarAlignment = it.id
    }
    Divider()
    Label(stringResource(R.string.visible_buttons))
    Spacer(Modifier.height(4.dp))
    ToolbarItem.entries.forEach { item ->
        SwitchRow(stringResource(item.label), checked = item.id in visibleTools) { on ->
            visibleTools = if (on) visibleTools + item.id else visibleTools - item.id
            prefs.visibleTools = visibleTools
        }
    }
    if (ToolbarItem.SETTINGS.id !in visibleTools) {
        Spacer(Modifier.height(6.dp))
        Hint(stringResource(R.string.settings_from_icon))
    }
}

@Composable
private fun PromptEditor(hint: String, value: String, default: String, onChange: (String) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.animateContentSize()) {
        Hint(hint)
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextAction(
                stringResource(
                    when {
                        open -> R.string.prompt_hide
                        value == default -> R.string.prompt_show
                        else -> R.string.prompt_show_custom
                    }
                )
            ) { open = !open }
            if (value != default) TextAction(stringResource(R.string.prompt_reset)) { onChange(default) }
        }
        if (open) {
            Spacer(Modifier.height(10.dp))
            Field(value, onChange, stringResource(R.string.system_prompt), minLines = 5)
        }
    }
}

@Composable
private fun About(version: String, onOpenLink: (String) -> Unit) {
    Text("Ember $version", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = EmberColors.ink)
    Spacer(Modifier.height(4.dp))
    Text("JLD Group, Łukasz Dudzic", fontSize = 13.sp, color = EmberColors.inkSoft)
    Spacer(Modifier.height(6.dp))
    listOf(
        "lukaszdudzic.pl" to "https://lukaszdudzic.pl",
        "hello@lukaszdudzic.pl" to "mailto:hello@lukaszdudzic.pl",
    ).forEach { (label, uri) ->
        Text(
            label,
            fontSize = 13.sp, fontWeight = FontWeight.Medium, color = EmberColors.accentText,
            modifier = Modifier.clickable { onOpenLink(uri) }.padding(vertical = 6.dp)
        )
    }
    Spacer(Modifier.height(8.dp))
    Hint(stringResource(R.string.privacy_note))
}
