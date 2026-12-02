package dev.xvreye.app

import android.os.Bundle
import androidx.fragment.app.FragmentActivity
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import dev.xvreye.app.ui.ChannelCounts
import dev.xvreye.app.ui.DeviceHomeScreen
import dev.xvreye.app.ui.DeviceListScreen
import dev.xvreye.app.ui.LiveScreen
import dev.xvreye.app.ui.PlaybackScreen

private val DarkScheme = darkColorScheme()
private val LightScheme = lightColorScheme()

/** The chosen theme (Prefs.theme): lives here so the settings sheet changes it at once. */
object ThemeState { var mode by mutableStateOf("SYSTEM") }

/** App lock state: locked at a cold start and after [GRACE_MS] in the background, when the lock is on in the settings. */
object AppLock { var locked by mutableStateOf(false) }
private const val GRACE_MS = 30_000L
private const val AUTH = BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL

class MainActivity : FragmentActivity() {
    private var leftAt = 0L
    private var prompting = false
    override fun onStart() {
        super.onStart(); Net.start()
        if (Prefs.appLock(this) && leftAt != 0L && android.os.SystemClock.elapsedRealtime() - leftAt > GRACE_MS) AppLock.locked = true
    }
    override fun onStop() { super.onStop(); Net.stop(); leftAt = android.os.SystemClock.elapsedRealtime() }

    /** Can the phone authenticate at all (a biometric or a screen lock is set up)? */
    fun lockAvailable() = BiometricManager.from(this).canAuthenticate(AUTH) == BiometricManager.BIOMETRIC_SUCCESS

    /** Ask the phone to authenticate the user (biometrics, or PIN/pattern/password). [done] gets true on success. */
    fun authenticate(title: String, done: (Boolean) -> Unit) {
        if (prompting) return
        if (!lockAvailable()) { done(false); return }
        prompting = true
        val prompt = BiometricPrompt(this, ContextCompat.getMainExecutor(this), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) { prompting = false; done(true) }
            override fun onAuthenticationError(code: Int, msg: CharSequence) { prompting = false; done(false) }
        })
        prompt.authenticate(BiometricPrompt.PromptInfo.Builder().setTitle(title).setAllowedAuthenticators(AUTH).build())
    }

    override fun attachBaseContext(newBase: android.content.Context) { super.attachBaseContext(Langs.wrap(newBase)) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Tr.app = Langs.wrap(applicationContext)
        ThemeState.mode = Prefs.theme(this)
        AppLock.locked = Prefs.appLock(this) && !(Prefs.appLock(this) && !lockAvailable())   // no screen lock on the phone any more: do not lock the user out
        val store = DeviceStore(this)
        Net.init(this)
        dev.xvreye.app.net.Aspects.init(this)
        store.all().forEach { if (it.channels > 0) ChannelCounts.byDevice[it.id] = it.channels }
        setContent {
            val dark = when (ThemeState.mode) { "LIGHT" -> false; "DARK" -> true; else -> isSystemInDarkTheme() }
            // transparent system bars with icons that stay readable on the chosen theme
            SideEffect {
                val bar = if (dark) SystemBarStyle.dark(android.graphics.Color.TRANSPARENT) else SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
                enableEdgeToEdge(statusBarStyle = bar, navigationBarStyle = bar)
                androidx.core.view.WindowCompat.getInsetsController(window, window.decorView).apply { isAppearanceLightStatusBars = !dark; isAppearanceLightNavigationBars = !dark }
            }
            MaterialTheme(colorScheme = if (dark) DarkScheme else LightScheme) {
              if (AppLock.locked) LockScreen(this@MainActivity) else {
                var devices by remember { mutableStateOf(store.all()) }
                fun update(l: List<Device>) { devices = l; store.save(l) }
                fun find(id: String?) = devices.first { it.id == id }
                val nav = rememberNavController()
                NavHost(nav, startDestination = "devices") {
                    composable("devices") {
                        DeviceListScreen(devices, onOpen = { nav.navigate("device/${it.id}") },
                            onSave = { d -> update(if (devices.any { it.id == d.id }) devices.map { if (it.id == d.id) d else it } else devices + d) },
                            onDelete = { d -> update(devices - d) })
                    }
                    composable("device/{id}") { e ->
                        val d = find(e.arguments?.getString("id"))
                        DeviceHomeScreen(d, onBack = { nav.popBackStack() },
                            onLive = { ch -> nav.navigate("live/${d.id}/$ch") },
                            onPlayback = { ch -> nav.navigate("play/${d.id}/$ch") },
                            onCount = { n -> if (d.channels != n) update(devices.map { if (it.id == d.id) it.copy(channels = n) else it }) },
                            onOwnPasswordChanged = { pw -> update(devices.map { if (it.id == d.id) it.copy(password = pw) else it }) })
                    }
                    composable("live/{id}/{ch}") { e ->
                        LiveScreen(find(e.arguments?.getString("id")), e.arguments?.getString("ch")!!.toInt(), onBack = { nav.popBackStack() })
                    }
                    composable("play/{id}/{ch}") { e ->
                        PlaybackScreen(find(e.arguments?.getString("id")), e.arguments?.getString("ch")!!.toInt(), onBack = { nav.popBackStack() })
                    }
                }
              }
            }
        }
    }
}

@androidx.compose.runtime.Composable
private fun LockScreen(a: MainActivity) {
    var failed by remember { mutableStateOf(false) }
    fun ask() { a.authenticate(t(R.string.unlock_title)) { ok -> if (ok) AppLock.locked = false else failed = true } }
    LaunchedEffect(Unit) { ask() }
    androidx.compose.material3.Surface(Modifier.fillMaxSize()) {
        androidx.compose.foundation.layout.Column(Modifier.fillMaxSize().padding(32.dp), Arrangement.Center, Alignment.CenterHorizontally) {
            androidx.compose.material3.Icon(Icons.Filled.Lock, null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(16.dp))
            androidx.compose.material3.Text(t(R.string.locked_title), style = MaterialTheme.typography.titleLarge)
            if (failed) androidx.compose.material3.Text(t(R.string.auth_failed), color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp))
            Spacer(Modifier.height(24.dp))
            androidx.compose.material3.Button({ failed = false; ask() }) { androidx.compose.material3.Text(t(R.string.unlock)) }
        }
    }
}
