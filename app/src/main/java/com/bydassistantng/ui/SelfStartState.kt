package com.bydassistantng.ui

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.bydassistantng.selfstart.SelfStart
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** What the UI needs to show and switch "Start without BYD's switch". */
@Stable
class SelfStartSetup internal constructor(private val context: Context, private val scope: CoroutineScope) {
    var on by mutableStateOf(SelfStart.isInPlace(context))
        private set
    var busy by mutableStateOf(false)
        private set
    var failed by mutableStateOf(false)
        private set

    fun refresh() {
        on = SelfStart.isInPlace(context)
    }

    fun enable() {
        if (busy) return
        busy = true
        failed = false
        scope.launch {
            val ok = SelfStart.enable(context)
            busy = false
            failed = !ok
            refresh()
        }
    }

    fun disable() {
        if (busy) return
        busy = true
        failed = false
        scope.launch {
            SelfStart.disable(context)
            busy = false
            refresh()
        }
    }
}

/** Re-reads the state on every resume, since a force-stop can change it outside the app. */
@Composable
fun rememberSelfStartSetup(): SelfStartSetup {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val setup = remember { SelfStartSetup(context, scope) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) setup.refresh() }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    return setup
}
