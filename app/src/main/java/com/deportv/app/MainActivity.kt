package com.deportv.app

import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.darkColorScheme
import com.deportv.app.data.SportEvent
import com.deportv.app.ui.*

private val DPAD = setOf(KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT)

class MainActivity : ComponentActivity() {
    private val vm: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Accent)) {
                val ctx = LocalContext.current
                var picking by remember { mutableStateOf<SportEvent?>(null) }
                var updateDismissed by remember { mutableStateOf<String?>(null) }
                var crash by remember { mutableStateOf(CrashLog.take(ctx)) }
                // Se conserva la posición de la portada al ir y volver de otras pantallas
                val homeList = rememberLazyListState()
                val open: (SportEvent) -> Unit = { e ->
                    if (e.channels.size == 1) play(ctx, vm.settings, e, e.channels.first()) else picking = e
                }
                BackHandler(enabled = vm.screen != Screen.HOME && !(vm.screen == Screen.SETUP && vm.settings.config == null)) {
                    vm.screen = Screen.HOME
                }
                when (vm.screen) {
                    Screen.SETUP -> SetupScreen(vm)
                    Screen.HOME -> HomeScreen(vm, homeList, open)
                    Screen.CHANNELS -> ChannelsScreen(vm)
                    Screen.GUIDE -> GuideScreen(vm, open)
                    Screen.SETTINGS -> SettingsScreen(vm)
                }
                vm.update?.let { rel ->
                    if (updateDismissed != rel.version && picking == null && vm.screen != Screen.SETUP)
                        UpdateDialog(vm) { updateDismissed = rel.version }
                }
                crash?.let { CrashDialog(it) { crash = null } }
                picking?.let { e ->
                    ChannelPicker(e, onPick = { c -> picking = null; play(ctx, vm.settings, e, c) }, onDismiss = { picking = null })
                }
            }
        }
    }

    private var lastRepeat = 0L

    /**
     * Al mantener pulsada una flecha, el mando manda ~20 pulsaciones por segundo y la Mi Box
     * no llega a dibujarlas todas: se acumulan y la lista "va a tirones" y sigue moviéndose al
     * soltar. Dejamos pasar como mucho una cada 110 ms para que el desplazamiento sea suave.
     */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount > 0 && event.keyCode in DPAD) {
            val t = event.eventTime
            if (t - lastRepeat < 110) return true
            lastRepeat = t
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onResume() {
        super.onResume()
        vm.onAppResumed()
    }
}
