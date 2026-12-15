package pl.jldgroup.ember.settings

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import pl.jldgroup.ember.session.PendingQueue
import pl.jldgroup.ember.ui.EmberTheme
import pl.jldgroup.ember.ui.isDark

class SettingsActivity : ComponentActivity() {

    private lateinit var prefs: Prefs
    private var setup by mutableStateOf(SetupState(imeEnabled = true, micGranted = true))
    private var themeMode by mutableStateOf(ThemeMode.SYSTEM)

    private val micPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { refreshSetup() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        prefs = Prefs(this)
        themeMode = prefs.themeMode
        val queue = PendingQueue(this)
        val version = versionLabel()
        setContent {
            val dark = themeMode.isDark()
            LaunchedEffect(dark) {
                val style = if (dark) SystemBarStyle.dark(Color.TRANSPARENT)
                else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                enableEdgeToEdge(style, style)
            }
            EmberTheme(themeMode) {
                SettingsScreen(
                    prefs = prefs,
                    queue = queue,
                    version = version,
                    setup = setup,
                    themeMode = themeMode,
                    onThemeMode = { themeMode = it; prefs.themeMode = it },
                    onEnableIme = { startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)) },
                    onGrantMic = { micPermission.launch(Manifest.permission.RECORD_AUDIO) },
                    onOpenLink = ::openLink,
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshSetup()
    }

    private fun refreshSetup() {
        val imm = getSystemService(InputMethodManager::class.java)
        setup = SetupState(
            imeEnabled = imm.enabledInputMethodList.any { it.packageName == packageName },
            micGranted = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }

    /** e.g. "1.0.0 (1)" — the build number matters when APKs are passed around by hand. */
    private fun versionLabel(): String = runCatching {
        val info = packageManager.getPackageInfo(packageName, 0)
        "${info.versionName} (${info.longVersionCode})"
    }.getOrDefault("")

    private fun openLink(uri: String) {
        runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(uri))) }
    }
}
