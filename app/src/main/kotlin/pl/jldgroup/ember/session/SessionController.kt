package pl.jldgroup.ember.session

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import pl.jldgroup.ember.R
import pl.jldgroup.ember.audio.AudioRecorder
import pl.jldgroup.ember.audio.Wav
import pl.jldgroup.ember.net.AnthropicClient
import pl.jldgroup.ember.net.ApiResult
import pl.jldgroup.ember.net.Connectivity
import pl.jldgroup.ember.net.DeepSeekClient
import pl.jldgroup.ember.net.ElevenLabsBatch
import pl.jldgroup.ember.net.ElevenLabsRealtime
import pl.jldgroup.ember.net.TextAiClient
import pl.jldgroup.ember.net.UiText
import pl.jldgroup.ember.net.uiText
import pl.jldgroup.ember.settings.AiProvider
import pl.jldgroup.ember.settings.Prefs
import pl.jldgroup.ember.settings.ThemeMode
import pl.jldgroup.ember.settings.ToolbarAlignment
import pl.jldgroup.ember.settings.ToolbarItem
import java.io.File

/** What the IME can do to the focused text field. Implemented by EmberImeService. */
interface InputBridge {
    fun commitText(text: String)
    fun setComposingText(text: String)
    fun finishComposing()
    fun deleteBackspace()
    fun deleteLastChars(n: Int)
    fun getAllText(): String
    fun replaceAllText(text: String)
    /** Characters immediately left of the cursor (bounded, for spacing decisions). */
    fun textBeforeCursor(): String
    /** Characters immediately right of the cursor (bounded, for spacing decisions). */
    fun textAfterCursor(): String
    /** Changes whenever the user moves to another text field. */
    val fieldId: Int
}

enum class Phase { IDLE, RECORDING, PAUSED, PROCESSING }

data class UiState(
    val phase: Phase = Phase.IDLE,
    val processingLabel: String = "",
    val status: String? = null,           // transient toast-style message
    val autoTranslate: Boolean = false,
    val commandMode: Boolean = false,
    val targetLang: String = "en",
    val pendingReady: Int = 0,            // recovered texts waiting for insertion
    val pendingWaiting: Int = 0,          // recordings still waiting for network
    val visibleTools: Set<String> = ToolbarItem.allIds,
    val toolbarAlignment: ToolbarAlignment = ToolbarAlignment.JUSTIFY,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
)

/**
 * Orchestrates record → transcribe → (auto-translate) → insert, with a strict rule:
 * captured speech is NEVER lost. Audio is always on disk; every network failure either
 * falls back (realtime → batch) or parks the WAV in [PendingQueue].
 */
class SessionController(
    context: Context,
    private val prefs: Prefs,
    private val scope: CoroutineScope,
    private val bridge: InputBridge,
    private val connectivity: Connectivity,
) {
    private val appContext = context.applicationContext
    private val batch = ElevenLabsBatch { prefs.elevenLabsKey }
    private val deepSeek = DeepSeekClient { prefs.deepSeekKey }
    private val anthropic = AnthropicClient({ prefs.anthropicKey }, { prefs.claudeModel })

    /** Resolved per call, so switching the model in settings takes effect immediately. */
    private val ai: TextAiClient
        get() = when (prefs.aiProvider) {
            AiProvider.DEEPSEEK -> deepSeek
            AiProvider.ANTHROPIC -> anthropic
        }
    val pendingQueue = PendingQueue(appContext)

    /** Not the cache directory: the system may empty that while a recording is waiting. */
    private val recordingsDir = File(appContext.filesDir, "recordings").apply { mkdirs() }

    private val _state = MutableStateFlow(UiState(themeMode = prefs.themeMode))
    val state: StateFlow<UiState> = _state
    val amplitude = MutableStateFlow(0f)
    val recordSeconds = MutableStateFlow(0)

    private var recorder: AudioRecorder? = null
    private var realtime: ElevenLabsRealtime? = null
    @Volatile
    private var degraded = false
    private var sessionText = StringBuilder()   // transcript this session committed
    private var sessionPrefix = ""              // separator inserted ahead of the transcript
    /** A preview is on screen, so the server still owes a final version of it. */
    private var hasComposing = false
    /** What the server answers after a flush: true for any reply, false once the socket died. */
    private var flushReplies: Channel<Boolean>? = null
    private var statusJob: Job? = null
    private var pauseJob: Job? = null
    /** Whatever runs in the PROCESSING phase, so the user can call it off. */
    private var work: Job? = null
    private var lastRecoveryAt = 0L
    /** Captured when recording starts, so toggling the button mid-session can't confuse it. */
    private var commandSession = false
    /** The field the current session belongs to. */
    private var sessionField = 0
    /** Password or private field: nothing may be recorded or sent anywhere. */
    private var sensitiveField = false
    /** False once the outcome is decided, so in-flight socket callbacks stop writing text. */
    private var realtimeCommitsAllowed = false

    init {
        val startedAt = System.currentTimeMillis()
        scope.launch(Dispatchers.IO) {
            prefs.warmUp()
            val language = prefs.transcriptionLanguage
            pendingQueue.adoptOrphans(recordingsDir, language, startedAt)
            // where recordings lived up to 1.3.1
            pendingQueue.adoptOrphans(File(appContext.cacheDir, "recordings"), language, startedAt)
            refreshQueue()
        }
        scope.launch {
            // recordings parked for lack of signal go out the moment it returns
            connectivity.online.drop(1).collect { online ->
                if (online) withContext(Dispatchers.IO) { recoverPending(force = true) }
            }
        }
    }

    fun refreshFromPrefs() {
        _state.update { it.copy(
            autoTranslate = prefs.autoTranslate,
            commandMode = prefs.commandMode,
            targetLang = prefs.targetLanguage,
            visibleTools = prefs.visibleTools,
            toolbarAlignment = ToolbarAlignment.fromId(prefs.toolbarAlignment),
            themeMode = prefs.themeMode,
        ) }
    }

    /** Counting means listing a directory, so it stays off the main thread. */
    private suspend fun refreshQueue() = withContext(Dispatchers.IO) {
        val ready = pendingQueue.readyCount()
        val waiting = pendingQueue.count() - ready
        _state.update { it.copy(pendingReady = ready, pendingWaiting = waiting) }
    }

    fun toggleAutoTranslate() {
        prefs.autoTranslate = !prefs.autoTranslate
        refreshFromPrefs()
    }

    fun setTargetLanguage(code: String) {
        prefs.targetLanguage = code
        refreshFromPrefs()
    }

    fun toggleCommandMode() {
        prefs.commandMode = !prefs.commandMode
        refreshFromPrefs()
    }

    // ---------------- recording ----------------

    fun toggleRecord() {
        when (_state.value.phase) {
            Phase.IDLE -> startRecording()
            Phase.RECORDING, Phase.PAUSED -> stopRecording()
            Phase.PROCESSING -> {}
        }
    }

    private fun startRecording() {
        if (sensitiveField) {
            showStatus(uiText(R.string.status_password_no_recording))
            return
        }
        if (androidx.core.content.ContextCompat.checkSelfPermission(
                appContext, android.Manifest.permission.RECORD_AUDIO
            ) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            showStatus(uiText(R.string.status_grant_mic))
            appContext.startActivity(
                android.content.Intent(appContext, pl.jldgroup.ember.settings.SettingsActivity::class.java)
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            return
        }
        if (prefs.elevenLabsKey.isBlank()) {
            showStatus(uiText(R.string.status_add_elevenlabs_key))
            return
        }
        commandSession = prefs.commandMode
        if (commandSession && prefs.aiKey.isBlank()) {
            showStatus(uiText(R.string.status_command_needs_key, prefs.aiProvider.company))
            return
        }
        val wav = File(recordingsDir, "rec_${System.currentTimeMillis()}.wav")
        degraded = false
        realtimeCommitsAllowed = true
        sessionText = StringBuilder()
        hasComposing = false
        flushReplies = null
        sessionField = bridge.fieldId
        recordSeconds.value = 0

        // command mode always transcribes in one batch: nothing may appear in the field
        // while the user is still speaking the instruction
        val rt = if (prefs.useRealtime && !commandSession) newRealtime() else null
        realtime = rt

        // the microphone opens on its own thread, before anything else that takes time
        var bytes = 0L
        lateinit var rec: AudioRecorder
        rec = AudioRecorder(
            outFile = wav,
            onChunk = { chunk ->
                bytes += chunk.size
                recordSeconds.value = (bytes / Wav.BYTES_PER_SECOND).toInt()
                if (rt != null && !degraded) rt.sendAudio(chunk)
            },
            onAmplitude = { amplitude.value = it },
            onError = { reason -> onMain { onRecorderFailed(rec, reason) } },
        )
        recorder = rec
        rec.start()
        setPhase(Phase.RECORDING)
        rt?.connect()

        // a command is never inserted as text, so it needs no separator; for dictation,
        // separate from whatever the cursor sits against before a single word arrives
        sessionPrefix = if (commandSession) "" else Spacing.leading(bridge.textBeforeCursor())
        if (sessionPrefix.isNotEmpty()) bridge.commitText(sessionPrefix)
    }

    private fun newRealtime() = ElevenLabsRealtime(
        prefs.elevenLabsKey, prefs.transcriptionLanguage,
        object : ElevenLabsRealtime.Listener {
            override fun onPartial(text: String) = onMain {
                if (text.isNotEmpty() && realtimeCommitsAllowed) {
                    hasComposing = true
                    bridge.setComposingText(text)
                }
            }
            override fun onCommitted(text: String) = onMain {
                if (!realtimeCommitsAllowed) return@onMain
                if (text.isNotBlank()) {
                    hasComposing = false
                    val out = if (sessionText.isEmpty()) text else " $text"
                    sessionText.append(out)
                    bridge.commitText(out)
                }
                flushReplies?.trySend(true)
            }
            override fun onNothingToCommit() = onMain { flushReplies?.trySend(true) }
            override fun onFailure(reason: UiText) = onMain {
                if (!degraded && isActiveSession()) {
                    showStatus(uiText(R.string.status_live_interrupted, reason))
                }
                degraded = true
                // stop waiting for a segment the dead socket will never deliver
                flushReplies?.trySend(false)
            }
            override fun onClosedCleanly() = onMain { flushReplies?.trySend(false) }
        }
    )

    private fun onRecorderFailed(rec: AudioRecorder, reason: UiText) {
        if (recorder !== rec) return
        showStatus(uiText(R.string.status_mic, reason))
        // whatever was captured before the fault still gets transcribed
        stopRecording()
    }

    fun togglePause() {
        val rec = recorder ?: return
        if (rec.isPaused) {
            pauseJob?.cancel()
            rec.resume()
            setPhase(Phase.RECORDING)
        } else {
            rec.pause()
            setPhase(Phase.PAUSED)
            val rt = realtime ?: return
            pauseJob = scope.launch {
                while (isActive) {
                    delay(KEEP_ALIVE_MS)
                    rt.keepAlive()
                }
            }
        }
    }

    fun cancelRecording() {
        val rec = recorder ?: return
        recorder = null
        pauseJob?.cancel()
        realtimeCommitsAllowed = false
        realtime?.cancel(); realtime = null
        clearComposingPreview()
        eraseSessionText()
        dropSessionPrefix()
        setPhase(Phase.IDLE)
        scope.launch(Dispatchers.IO) { rec.stop()?.delete() }
    }

    /** Drops the uncommitted live preview without turning it into permanent text. */
    private fun clearComposingPreview() {
        if (hasComposing) {
            bridge.setComposingText("")
            bridge.finishComposing()
            hasComposing = false
        }
    }

    /**
     * Removes the separator when a session ends up contributing no text.
     * Only valid while the prefix is still the last thing before the cursor — callers must
     * delete any transcript committed after it first.
     */
    private fun dropSessionPrefix() {
        if (sessionPrefix.isNotEmpty()) {
            if (sameField()) bridge.deleteLastChars(sessionPrefix.length)
            sessionPrefix = ""
        }
    }

    /** Nothing may be deleted from, or written to, a field the user did not dictate into. */
    private fun sameField() = bridge.fieldId == sessionField

    /** Removes what this session has written so far. */
    private fun eraseSessionText() {
        if (sessionText.isNotEmpty() && sameField()) bridge.deleteLastChars(sessionText.length)
        sessionText = StringBuilder()
    }

    /** The user has moved on to another field: keep the text ready instead of dropping it there. */
    private suspend fun handOver(text: String) {
        if (text.isNotBlank()) {
            withContext(Dispatchers.IO) { pendingQueue.addText(text) }
            refreshQueue()
            showStatus(uiText(R.string.status_field_changed))
        }
        sessionText = StringBuilder()
        sessionPrefix = ""
        setPhase(Phase.IDLE)
    }

    private fun stopRecording() {
        val rec = recorder ?: return
        recorder = null
        pauseJob?.cancel()
        val rt = realtime
        realtime = null
        setPhase(Phase.PROCESSING, uiText(if (commandSession) R.string.working_listening else R.string.working_finishing))

        work = scope.launch {
            var wav: File? = null
            try {
                // the tail of the last word is still in the recorder's hands until this returns
                // (assigned inside: a cancelled withContext would throw the result away)
                withContext(NonCancellable + Dispatchers.IO) { wav = rec.stop() }
                finishRecording(wav, rt)
            } catch (e: CancellationException) {
                withContext(NonCancellable) {
                    rt?.cancel()
                    val recording = wav
                    if (recording != null && recording.exists()) {
                        park(recording, uiText(R.string.status_cancelled_queued))
                    } else {
                        showStatus(uiText(R.string.status_cancelled))
                    }
                    setPhase(Phase.IDLE)
                }
                throw e
            }
        }
    }

    private suspend fun finishRecording(wav: File?, rt: ElevenLabsRealtime?) {
        if (wav == null) {
            realtimeCommitsAllowed = false
            rt?.cancel()
            clearComposingPreview()
            dropSessionPrefix()
            setPhase(Phase.IDLE)
            return
        }
        if (rt != null && !degraded) {
            if (connectivity.whileOnline { awaitLastSegment(rt) } == true && !degraded) {
                rt.close()
                realtimeCommitsAllowed = false
                // the live preview only ever duplicates what was committed, so it is
                // wiped rather than finalised — finalising it would leave untracked text
                clearComposingPreview()
                wav.delete()
                afterTranscription(sessionText.toString())
                return
            }
            // the socket died or never returned the last segment → recover from disk
            degraded = true
        }
        // batch mode, or realtime died mid-session → recover from the on-disk WAV.
        // stop accepting late socket callbacks first: anything arriving now would be
        // written into the field after we already decided to replace it wholesale
        realtimeCommitsAllowed = false
        rt?.cancel()
        clearComposingPreview()
        setPhase(Phase.PROCESSING, uiText(if (commandSession) R.string.working_listening else R.string.working_transcribing))
        val transcribed = connectivity.whileOnline { batch.transcribe(wav, prefs.transcriptionLanguage) }
            ?: ApiResult.Err(uiText(R.string.err_offline), true)
        when (val r = transcribed) {
            is ApiResult.Ok -> {
                wav.delete()
                if (commandSession) {
                    executeCommand(r.value)
                    return
                }
                if (!sameField()) {
                    handOver(r.value)
                    return
                }
                // replace whatever partial text realtime managed to commit
                eraseSessionText()
                sessionText = StringBuilder(r.value)
                bridge.commitText(r.value)
                afterTranscription(r.value)
            }
            is ApiResult.Err -> {
                if (!r.audioAtFault) {
                    // say what actually failed, otherwise every API problem reads as "no signal"
                    park(
                        wav,
                        uiText(
                            if (commandSession) R.string.status_command_saved else R.string.status_recording_saved,
                            r.message,
                        )
                    )
                } else {
                    // nothing more is coming — keep whatever realtime committed
                    wav.delete()
                    if (sessionText.isEmpty()) {
                        dropSessionPrefix()
                    } else {
                        val tail = Spacing.trailing(sessionText.toString(), bridge.textAfterCursor())
                        if (tail.isNotEmpty()) bridge.commitText(tail)
                        sessionPrefix = ""
                    }
                    showStatus(r.message)
                }
                setPhase(Phase.IDLE)
            }
        }
    }

    /**
     * Flushes the socket and waits until the server has transcribed everything it was sent.
     * False means it did not, and the recording on disk has to be transcribed instead.
     */
    private suspend fun awaitLastSegment(rt: ElevenLabsRealtime): Boolean {
        val replies = Channel<Boolean>(Channel.UNLIMITED)
        flushReplies = replies
        if (!rt.flush()) return false
        return withTimeoutOrNull(FLUSH_TIMEOUT_MS) {
            if (!replies.receive()) return@withTimeoutOrNull false
            // the reply may belong to an earlier segment the server was just finishing, so
            // settle only once nothing is being previewed and nothing else follows
            while (true) {
                val quiet = if (hasComposing) PREVIEW_GRACE_MS else SETTLE_MS
                val more = withTimeoutOrNull(quiet) { replies.receive() }
                if (more == null) return@withTimeoutOrNull !hasComposing
                if (!more) return@withTimeoutOrNull false
            }
            @Suppress("UNREACHABLE_CODE") false
        } ?: false
    }

    /**
     * Queues the whole recording. Its text will be inserted later in one piece, so whatever
     * the live session already wrote has to go, or it would end up in the field twice.
     */
    private suspend fun park(wav: File, message: UiText) {
        realtimeCommitsAllowed = false
        clearComposingPreview()
        eraseSessionText()
        dropSessionPrefix()
        withContext(Dispatchers.IO) { pendingQueue.add(wav, prefs.transcriptionLanguage) }
        refreshQueue()
        showStatus(message)
    }

    /** Calls off whatever is being processed. Text stays as it is, a recording goes to the queue. */
    fun cancelProcessing() {
        if (_state.value.phase == Phase.PROCESSING) work?.cancel()
    }

    private suspend fun afterTranscription(text: String) {
        if (text.isBlank()) {
            dropSessionPrefix()
            setPhase(Phase.IDLE)
            return
        }
        if (!sameField()) {
            // the words are in the field they were spoken into; leave both fields alone
            sessionPrefix = ""
            setPhase(Phase.IDLE)
            return
        }
        var finalText = text
        if (prefs.autoTranslate) {
            setPhase(Phase.PROCESSING, uiText(R.string.working_translating, prefs.targetLanguage.uppercase()))
            when (val r = online { ai.translate(text, prefs.targetLanguage) }) {
                is ApiResult.Ok -> if (sameField()) {
                    bridge.deleteLastChars(text.length)
                    bridge.commitText(r.value)
                    finalText = r.value
                } else {
                    handOver(r.value)
                    return
                }
                is ApiResult.Err -> showStatus(uiText(R.string.status_translation_failed, r.message))
            }
        }
        // close the sentence so the next dictation starts clean
        if (sameField()) {
            val tail = Spacing.trailing(finalText, bridge.textAfterCursor())
            if (tail.isNotEmpty()) bridge.commitText(tail)
        }
        sessionPrefix = ""
        setPhase(Phase.IDLE)
    }

    /**
     * Command mode: the transcript is an instruction, not content. It goes to the AI model along
     * with whatever the field currently holds, and the answer fills or replaces the field.
     */
    private suspend fun executeCommand(command: String) {
        if (command.isBlank()) {
            showStatus(uiText(R.string.status_no_command))
            setPhase(Phase.IDLE)
            return
        }
        setPhase(Phase.PROCESSING, uiText(R.string.working_command))
        val fieldBefore = bridge.getAllText()
        when (val r = online { ai.runCommand(command, fieldBefore, prefs.commandPrompt) }) {
            is ApiResult.Ok -> {
                val result = r.value.trim()
                when {
                    result.isEmpty() -> showStatus(uiText(R.string.status_model_no_text))
                    !sameField() -> handOver(result)
                    fieldBefore.isBlank() -> {
                        val head = Spacing.leading(bridge.textBeforeCursor())
                        val tail = Spacing.trailing(result, bridge.textAfterCursor())
                        bridge.commitText(head + result + tail)
                    }
                    // guard against the field changing while the request was in flight
                    bridge.getAllText() == fieldBefore -> bridge.replaceAllText(result)
                    else -> showStatus(uiText(R.string.status_text_changed))
                }
            }
            is ApiResult.Err -> showStatus(uiText(R.string.status_command_failed, r.message))
        }
        setPhase(Phase.IDLE)
    }

    // ---------------- AI text ops ----------------

    /** A dead network is reported at once instead of after the request times out. */
    private suspend fun online(request: suspend () -> ApiResult<String>): ApiResult<String> =
        connectivity.whileOnline(request) ?: ApiResult.Err(uiText(R.string.err_offline), true)

    fun magicFix() = fieldOp(uiText(R.string.working_fixing)) { text -> ai.magicFix(text, prefs.magicPrompt) }

    fun translateField() = fieldOp(uiText(R.string.working_translating, prefs.targetLanguage.uppercase())) { text ->
        ai.translate(text, prefs.targetLanguage)
    }

    private fun fieldOp(label: UiText, op: suspend (String) -> ApiResult<String>) {
        if (_state.value.phase != Phase.IDLE) return
        if (sensitiveField) {
            showStatus(uiText(R.string.status_password_no_ai))
            return
        }
        val text = bridge.getAllText()
        if (text.isBlank()) { showStatus(uiText(R.string.status_field_empty)); return }
        setPhase(Phase.PROCESSING, label)
        work = scope.launch {
            try {
                when (val r = online { op(text) }) {
                    is ApiResult.Ok -> {
                        // guard against the field changing under us while the request ran
                        if (bridge.getAllText() == text) bridge.replaceAllText(r.value)
                        else showStatus(uiText(R.string.status_text_changed))
                    }
                    is ApiResult.Err -> showStatus(uiText(R.string.status_text_unchanged, r.message))
                }
            } catch (e: CancellationException) {
                showStatus(uiText(R.string.status_cancelled_unchanged))
                throw e
            } finally {
                setPhase(Phase.IDLE)
            }
        }
    }

    // ---------------- pending recovery ----------------

    fun onKeyboardShown(sensitiveField: Boolean = false) {
        this.sensitiveField = sensitiveField
        refreshFromPrefs()
        if (sensitiveField) return
        scope.launch(Dispatchers.IO) {
            ai.prewarm()
            batch.prewarm()
            refreshQueue()
            recoverPending()
        }
    }

    /** Focus moves around a lot; a failing recovery must not be retried on every move. */
    private suspend fun recoverPending(force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!force && now - lastRecoveryAt < RECOVERY_INTERVAL_MS) return
        if (pendingQueue.count() == pendingQueue.readyCount()) return
        lastRecoveryAt = now
        connectivity.whileOnline { pendingQueue.recover(batch) }
        refreshQueue()
    }

    fun insertRecoveredTexts() {
        val texts = pendingQueue.consumeTexts()
        if (texts.isEmpty()) return
        val body = texts.joinToString("\n\n")
        val head = Spacing.leading(bridge.textBeforeCursor())
        val tail = Spacing.trailing(body, bridge.textAfterCursor())
        bridge.commitText(head + body + tail)
        scope.launch { refreshQueue() }
        showStatus(uiText(R.string.status_recovered_inserted))
    }

    // ---------------- helpers ----------------

    fun deleteBackspace() = bridge.deleteBackspace()
    fun clearAll() = bridge.replaceAllText("")

    private fun isActiveSession() = _state.value.phase == Phase.RECORDING || _state.value.phase == Phase.PAUSED

    private fun setPhase(p: Phase, label: UiText? = null) {
        _state.update { it.copy(phase = p, processingLabel = label?.resolve(appContext).orEmpty()) }
        if (p == Phase.IDLE) amplitude.value = 0f
    }

    private fun showStatus(msg: UiText) {
        statusJob?.cancel()
        _state.update { it.copy(status = msg.resolve(appContext)) }
        statusJob = scope.launch { delay(4000); _state.update { it.copy(status = null) } }
    }

    private fun onMain(block: () -> Unit) { scope.launch(Dispatchers.Main.immediate) { block() } }

    /** The service is going away; a recording in progress must outlive it. */
    fun destroy() {
        realtimeCommitsAllowed = false
        realtime?.cancel()
        val rec = recorder ?: return
        recorder = null
        rec.stop()?.let { pendingQueue.add(it, prefs.transcriptionLanguage) }
    }

    private companion object {
        /** Generous: waiting beats re-transcribing the whole recording from scratch. */
        const val FLUSH_TIMEOUT_MS = 6_000L
        /** How long to let the server turn a preview that is still on screen into final text. */
        const val PREVIEW_GRACE_MS = 4_000L
        const val SETTLE_MS = 250L
        const val KEEP_ALIVE_MS = 5_000L
        const val RECOVERY_INTERVAL_MS = 20_000L
    }
}
