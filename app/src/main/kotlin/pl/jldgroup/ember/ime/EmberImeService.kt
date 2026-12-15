package pl.jldgroup.ember.ime

import android.content.Intent
import android.inputmethodservice.InputMethodService
import android.text.InputType
import android.view.View
import android.view.WindowInsetsController
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.ExtractedTextRequest
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import pl.jldgroup.ember.net.Connectivity
import pl.jldgroup.ember.session.InputBridge
import pl.jldgroup.ember.session.SessionController
import pl.jldgroup.ember.settings.Prefs
import pl.jldgroup.ember.settings.SettingsActivity
import pl.jldgroup.ember.ui.KeyboardScreen

class EmberImeService : InputMethodService(),
    LifecycleOwner, ViewModelStoreOwner, SavedStateRegistryOwner, InputBridge {

    private val lifecycleRegistry = LifecycleRegistry(this)
    private val store = ViewModelStore()
    private val savedStateController = SavedStateRegistryController.create(this)

    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val viewModelStore: ViewModelStore get() = store
    override val savedStateRegistry: SavedStateRegistry get() = savedStateController.savedStateRegistry

    private lateinit var scope: CoroutineScope
    private lateinit var prefs: Prefs
    private lateinit var controller: SessionController
    private lateinit var connectivity: Connectivity

    override var fieldId = 0
        private set

    override fun onCreate() {
        super.onCreate()
        savedStateController.performRestore(null)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        prefs = Prefs(this)
        connectivity = Connectivity(this).apply { start() }
        controller = SessionController(this, prefs, scope, this, connectivity)
    }

    override fun onCreateInputView(): View {
        window?.window?.decorView?.let { decor ->
            decor.setViewTreeLifecycleOwner(this)
            decor.setViewTreeViewModelStoreOwner(this)
            decor.setViewTreeSavedStateRegistryOwner(this)
        }
        // the Recomposer only runs from RESUMED — without this the keyboard renders empty
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        return ComposeView(this).apply {
            // the keyboard has a dark theme of its own; the system inverting it would ruin both
            isForceDarkAllowed = false
            setViewTreeLifecycleOwner(this@EmberImeService)
            setViewTreeViewModelStoreOwner(this@EmberImeService)
            setViewTreeSavedStateRegistryOwner(this@EmberImeService)
            setContent {
                KeyboardScreen(
                    controller = controller,
                    onOpenSettings = {
                        startActivity(Intent(this@EmberImeService, SettingsActivity::class.java).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        })
                    },
                    onDarkChanged = ::matchSystemButtons,
                )
            }
        }
    }

    /** The hide and switch buttons the system draws over the keyboard must stay visible. */
    private fun matchSystemButtons(dark: Boolean) {
        val light = WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
        window?.window?.insetsController?.setSystemBarsAppearance(if (dark) 0 else light, light)
    }

    private var lastField: EditorInfo? = null

    override fun onStartInput(attribute: EditorInfo?, restarting: Boolean) {
        super.onStartInput(attribute, restarting)
        // hiding and reopening the keyboard starts input again in the very same field
        val previous = lastField
        val same = restarting || (
            previous != null && attribute != null && previous.packageName == attribute.packageName &&
                previous.fieldId == attribute.fieldId && previous.inputType == attribute.inputType &&
                previous.hintText?.toString() == attribute.hintText?.toString()
            )
        if (!same && attribute != null && attribute.inputType != InputType.TYPE_NULL) fieldId++
        if (attribute != null && attribute.inputType != InputType.TYPE_NULL) lastField = attribute
    }

    override fun onStartInputView(editorInfo: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(editorInfo, restarting)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        controller.onKeyboardShown(isSensitiveField(editorInfo))
    }

    /**
     * Password boxes and fields flagged as private must never reach a speech or AI service.
     * Everything this keyboard does is remote, so in those fields it does nothing at all.
     */
    private fun isSensitiveField(info: EditorInfo?): Boolean {
        if (info == null) return false
        // apps set this on private-browsing and similar fields to mean "do not take this anywhere"
        if (info.imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING != 0) return true
        val variation = info.inputType and InputType.TYPE_MASK_VARIATION
        return when (info.inputType and InputType.TYPE_MASK_CLASS) {
            InputType.TYPE_CLASS_TEXT ->
                variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                    variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
                    variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
            InputType.TYPE_CLASS_NUMBER ->
                variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD
            else -> false
        }
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        super.onFinishInputView(finishingInput)
        if (lifecycleRegistry.currentState.isAtLeast(Lifecycle.State.CREATED)) {
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        }
    }

    override fun onDestroy() {
        controller.destroy()
        connectivity.stop()
        // the framework finishes the open input view from here, so the lifecycle has to be
        // alive until it returns: moving DESTROYED back to PAUSED throws and kills the process
        super.onDestroy()
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        store.clear()
        scope.cancel()
    }

    // never fullscreen-extract on landscape — the keyboard is the whole UI
    override fun onEvaluateFullscreenMode(): Boolean = false

    // always offer the view, even when the host thinks a hardware keyboard is attached
    // (super still runs: it registers the observer for the "show with hardware keyboard" setting)
    override fun onEvaluateInputViewShown(): Boolean {
        super.onEvaluateInputViewShown()
        return true
    }

    // ---------------- InputBridge ----------------

    override fun commitText(text: String) {
        currentInputConnection?.commitText(text, 1)
    }

    override fun setComposingText(text: String) {
        currentInputConnection?.setComposingText(text, 1)
    }

    override fun finishComposing() {
        currentInputConnection?.finishComposingText()
    }

    override fun deleteBackspace() {
        val ic = currentInputConnection ?: return
        val selected = ic.getSelectedText(0)
        if (!selected.isNullOrEmpty()) ic.commitText("", 1)
        else ic.deleteSurroundingText(1, 0)
    }

    override fun deleteLastChars(n: Int) {
        if (n > 0) currentInputConnection?.deleteSurroundingText(n, 0)
    }

    override fun textBeforeCursor(): String =
        currentInputConnection?.getTextBeforeCursor(64, 0)?.toString() ?: ""

    override fun textAfterCursor(): String =
        currentInputConnection?.getTextAfterCursor(64, 0)?.toString() ?: ""

    override fun getAllText(): String {
        val ic = currentInputConnection ?: return ""
        val extracted = ic.getExtractedText(ExtractedTextRequest(), 0)
        if (extracted?.text != null) return extracted.text.toString()
        val before = ic.getTextBeforeCursor(100_000, 0) ?: ""
        val after = ic.getTextAfterCursor(100_000, 0) ?: ""
        return "$before$after"
    }

    override fun replaceAllText(text: String) {
        val ic = currentInputConnection ?: return
        ic.beginBatchEdit()
        val extracted = ic.getExtractedText(ExtractedTextRequest(), 0)
        if (extracted?.text != null) {
            ic.setSelection(0, extracted.text.length)
            ic.commitText(text, 1)
        } else {
            val before = ic.getTextBeforeCursor(100_000, 0)?.length ?: 0
            val after = ic.getTextAfterCursor(100_000, 0)?.length ?: 0
            ic.deleteSurroundingText(before, after)
            ic.commitText(text, 1)
        }
        ic.endBatchEdit()
    }
}
