package com.bydassistantng.service

import android.accessibilityservice.AccessibilityService
import android.content.Context
import androidx.annotation.StringRes
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import com.bydassistantng.audio.AudioRecorder
import com.bydassistantng.audio.Earcon
import com.bydassistantng.audio.Earcons
import com.bydassistantng.audio.LiveBroadcast
import com.bydassistantng.audio.VoiceSpeaker
import com.bydassistantng.audio.TextToSpeechEngine
import com.bydassistantng.data.CoreFeatures
import com.bydassistantng.data.PreferencesRepository
import com.bydassistantng.gemini.ConversationController
import com.bydassistantng.gemini.LiveConversationController
import com.bydassistantng.gemini.StartFailure
import com.bydassistantng.gemini.TurnStatus
import com.bydassistantng.greeting.GreetResult
import com.bydassistantng.greeting.GreetingHost
import com.bydassistantng.ui.EXTRA_REQUEST_MIC_PERMISSION
import com.bydassistantng.ui.MainActivity
import com.bydassistantng.R
import com.bydassistantng.util.AdbHelper
import com.bydassistantng.util.AppLanguage
import com.bydassistantng.util.AppLogger
import com.bydassistantng.util.WheelKeys
import com.bydassistantng.util.hasMicPermission
import com.bydassistantng.vehicle.ShellHelperVehicleController
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

private const val TAG = "WheelKeyService"
private const val RECORDED_AUDIO_MIME_TYPE = "audio/m4a"
private const val CLASSIC_ANSWER_SHOWN_MS = 8_000L
private const val OFFLINE_SHOWN_MS = 8_000L

// With the live broadcast armed, the helper that holds the exterior switch is started this long into a press, in case it becomes a hold.
private const val PREPARE_BROADCAST_AFTER_MS = 300L

// While the live broadcast is armed the exterior speaker's helper is kept ready: it takes a second to start, this unit sends the hold as one event
// at its mark (nothing earlier to start it on), and the helper switches nothing until a broadcast starts. It closes itself after three idle minutes.
private const val KEEP_HELPER_READY_MS = 150_000L

// The banner of a broadcast stays up for the longest one (the banner's own stale timeout is shorter), and a note after it a moment.
private const val BROADCAST_BANNER_MS = 65_000L
private const val NOTE_SHOWN_MS = 4_000L

/**
 * Starts and stops a voice turn from the steering-wheel mic button, and hosts that turn.
 *
 * This is how DiLink button-mapper apps do it: an accessibility service that asks for `flagRequestFilterKeyEvents`, so the system hands it
 * every hardware key before any app sees it. Returning true from [onKeyEvent] consumes the key.
 * Being an accessibility service also means the system binds it by itself at boot and keeps it
 * alive, so there is no foreground service, boot receiver or overlay permission to maintain — and
 * the platform lets accessibility services capture the mic while another app is in front.
 *
 * Which key triggers is a preference (default: the mic button's short press); see [WheelKeys].
 * Anything else listening on the same key (e.g. a button-mapper's own mapping) still fires too —
 * accessibility services are all notified — so that mapping has to be removed there.
 */
@AndroidEntryPoint
class WheelKeyService : AccessibilityService(), GreetingHost {

    @Inject lateinit var preferencesRepository: PreferencesRepository
    @Inject lateinit var audioRecorder: AudioRecorder
    @Inject lateinit var conversationController: ConversationController
    @Inject lateinit var liveConversationController: LiveConversationController
    @Inject lateinit var ttsEngine: TextToSpeechEngine
    @Inject lateinit var earcons: Earcons
    @Inject lateinit var liveBroadcast: LiveBroadcast
    @Inject lateinit var carLink: ShellHelperVehicleController

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val handler = Handler(Looper.getMainLooper())
    internal val banner by lazy { StatusBanner(this) }
    private val broadcastChoices by lazy { BroadcastChoices(this) }
    private val broadcastMeter by lazy { BroadcastMeter(this) }
    private var startJob: Job? = null

    @Volatile private var triggerKeyCode = WheelKeys.MIC_SHORT_PRESS

    // What decides whether holding the mic button broadcasts (see [liveArmed]).
    private val holdDetector = MicHoldDetector()
    @Volatile private var liveSettingOn = false
    @Volatile private var exteriorSettingOn = false
    @Volatile private var vehicleControlOn = CoreFeatures.VEHICLE_CONTROL_DEFAULT
    private val prepareBroadcast = Runnable { if (holdDetector.inProgress && liveArmed) liveBroadcast.prepare() }
    private val holdElapsed = Runnable {
        if (holdDetector.onTimer(SystemClock.uptimeMillis()) == MicHoldDetector.Outcome.HOLD) startBroadcast()
    }

    // The status banner and the messages follow the app language, which can differ from the device's.
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLanguage.wrap(newBase))
    }

    /** A string in the app language as it is now (it may have been changed since this service started). */
    private fun text(@StringRes id: Int, vararg args: Any): String = AppLanguage.string(this, id, *args)

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        scope.launch { preferencesRepository.triggerKeyCode.collect { triggerKeyCode = it } }
        scope.launch { preferencesRepository.liveBroadcastEnabled.collect { liveSettingOn = it } }
        scope.launch { preferencesRepository.exteriorSpeakerEnabled.collect { exteriorSettingOn = it } }
        scope.launch { preferencesRepository.vehicleControlEnabled.collect { vehicleControlOn = it } }
        scope.launch { liveBroadcast.events.collect { handleBroadcastEvent(it) } }
        // Where the music goes and how loud the voice is during a broadcast are remembered between broadcasts, and the choices that hover over the
        // screen show what is in effect.
        scope.launch { preferencesRepository.liveBroadcastMusicMode.collect { liveBroadcast.setMusicMode(it) } }
        scope.launch { preferencesRepository.liveBroadcastLoudness.collect { liveBroadcast.setLoudness(it) } }
        scope.launch { combine(liveBroadcast.musicShown, liveBroadcast.loudness) { music, loudness -> music to loudness }.collect { broadcastChoices.update(it.first, it.second) } }
        // What the last four seconds of the broadcast were like, for the card under the banner.
        scope.launch { liveBroadcast.levels.collect { broadcastMeter.push(it) } }
        scope.launch {
            combine(preferencesRepository.liveBroadcastEnabled, preferencesRepository.exteriorSpeakerEnabled, preferencesRepository.vehicleControlEnabled) { a, b, c -> a && b && c }
                .collectLatest { armed ->
                    while (armed && isActive) {
                        // Not once the car's "Allow USB debugging?" prompt was declined or left unanswered: asking again by itself would put it
                        // up on the screen every few minutes. The next press of the button asks (and a yes starts this up again).
                        if (liveArmed && !liveBroadcast.isActive && !AdbHelper.isRefused) liveBroadcast.prepare()
                        delay(KEEP_HELPER_READY_MS)
                    }
                }
        }
        // A route that an earlier run left on (the app was killed in the middle of a broadcast: the helper that held it goes with it, without
        // switching it off) is put back, whatever the settings are now. Nothing happens when nothing was left.
        liveBroadcast.recoverLeftRoute()
        // So is a window, sunroof or sunshade target left in the car: the helper clears them as it starts (see TargetRelease),
        // so it is started now rather than at the next car command.
        scope.launch { if (preferencesRepository.vehicleControlEnabled.first() && !AdbHelper.isRefused) carLink.warmUp() }
        AppLogger.log(TAG, "Connected, watching key $triggerKeyCode")
    }

    // Key filtering is all this service is for; it has no use for window/content events.
    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    override fun onKeyEvent(event: KeyEvent): Boolean {
        keyCaptureListener?.let { listener ->
            // "Press the button you want to use": takes the next key instead of acting on it.
            if (event.action == KeyEvent.ACTION_DOWN) {
                keyCaptureListener = null
                AppLogger.log(TAG, "Captured key ${event.keyCode} for the trigger setting")
                listener(event.keyCode)
            }
            return true
        }

        // While the live broadcast is armed, the mic button is told apart as a short press or a hold (see [MicHoldDetector]).
        if (liveArmed && (event.keyCode == WheelKeys.MIC_SHORT_PRESS || event.keyCode == WheelKeys.MIC_LONG_PRESS)) {
            return onMicButtonKey(event)
        }

        if (event.keyCode != triggerKeyCode) return false
        // Consumed on both down and up so nothing else reacts to half of the press; only the
        // initial down starts something (holding the button would otherwise auto-repeat).
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
            AppLogger.log(TAG, "Trigger key ${event.keyCode} pressed")
            onTriggerPressed()
        }
        return true
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        keyCaptureListener = null
        liveBroadcast.stop()
        handler.removeCallbacksAndMessages(null)
        banner.release()
        broadcastChoices.hide()
        broadcastMeter.hide()
        audioRecorder.cancel()
        liveConversationController.close()
        scope.cancel()
        super.onDestroy()
    }

    // ── Greeting ─────────────────────────────────────────────────────────────────────────────

    override val busy: Boolean
        get() = liveConversationController.inConversation || audioRecorder.isRecording || startJob?.isActive == true || liveBroadcast.isActive

    /**
     * Opens a conversation with the assistant speaking first (see [com.bydassistantng.greeting.GreetingCoordinator]).
     * Nobody asked for it, so a failure is only logged: no error tone, no banner left behind.
     */
    override suspend fun greet(opening: String, speaker: VoiceSpeaker): GreetResult = withContext(Dispatchers.Main) {
        if (busy) return@withContext GreetResult.NO
        if (!hasMicPermission()) {
            AppLogger.log(TAG, "Greeting skipped: the microphone permission is off")
            return@withContext GreetResult.NO
        }
        if (!preferencesRepository.onboardingCompleted.first()) return@withContext GreetResult.NO
        banner.show(BannerMode.CONNECTING)
        // Registered as the turn being started, so a press while it connects is ignored as for any other start.
        val start = scope.async { liveConversationController.start(opening, speaker) { status -> handleStatus(status) } }
        startJob = start
        if (start.await()) return@withContext GreetResult.STARTED
        banner.hide()
        when (liveConversationController.lastStartFailure) {
            StartFailure.NO_API_KEY, StartFailure.API_KEY_REJECTED -> GreetResult.NO
            else -> GreetResult.LATER
        }
    }

    // ── Voice turn ───────────────────────────────────────────────────────────────────────────

    // ── Live broadcast ───────────────────────────────────────────────────────────────────────

    /**
     * Whether holding the mic button broadcasts. It needs the setting, the exterior speaker (on this car and switched on) and
     * vehicle control, and the assistant's trigger to be the mic button's short press (the default): the hold is then the
     * same button's other gesture. With the long press as the assistant's trigger the hold has no meaning left.
     */
    private val liveArmed: Boolean
        get() = liveSettingOn && exteriorSettingOn && vehicleControlOn && liveBroadcast.isAvailable &&
            triggerKeyCode == WheelKeys.MIC_SHORT_PRESS

    /** A key event of the mic button while the broadcast is armed. Always consumed: the unit's other handlers must not see half a gesture. */
    private fun onMicButtonKey(event: KeyEvent): Boolean {
        val down = event.action == KeyEvent.ACTION_DOWN
        val now = SystemClock.uptimeMillis()
        // The raw timeline is logged (a button press is rare): how the unit sends a hold decides how the detector has to read it.
        AppLogger.log(TAG, "Mic button key ${event.keyCode} ${if (down) "down" else "up"}, repeat ${event.repeatCount}, held ${event.eventTime - event.downTime} ms")

        if (liveBroadcast.isActive) {
            // A press ends a broadcast; while it is being put away (its tail and the route's release) a press is swallowed.
            if (down && event.repeatCount == 0 && liveBroadcast.isBroadcasting) liveBroadcast.stop()
            holdDetector.reset()
            cancelHoldTimers()
            return true
        }

        holdDetector.expireStale(now)
        when (holdDetector.onKey(event.keyCode, down, event.repeatCount, now)) {
            MicHoldDetector.Outcome.PRESS -> {
                cancelHoldTimers()
                onTriggerPressed()
            }
            MicHoldDetector.Outcome.HOLD -> {
                cancelHoldTimers()
                startBroadcast()
            }
            MicHoldDetector.Outcome.NONE -> {
                if (down && event.repeatCount == 0 && holdDetector.inProgress) {
                    // The helper that holds the exterior switch is started while the button is still down, so that it is ready at the mark.
                    handler.removeCallbacks(prepareBroadcast)
                    handler.removeCallbacks(holdElapsed)
                    handler.postDelayed(prepareBroadcast, PREPARE_BROADCAST_AFTER_MS)
                    handler.postDelayed(holdElapsed, MicHoldDetector.HOLD_MS)
                } else if (!down) {
                    cancelHoldTimers()
                }
            }
        }
        return true
    }

    private fun cancelHoldTimers() {
        handler.removeCallbacks(prepareBroadcast)
        handler.removeCallbacks(holdElapsed)
    }

    /** The button has been held: start broadcasting, unless the assistant is in the middle of something. */
    private fun startBroadcast() {
        AppLogger.log(TAG, "Mic button held for ${MicHoldDetector.HOLD_MS} ms — live broadcast")
        if (liveConversationController.inConversation || audioRecorder.isRecording || startJob?.isActive == true) {
            AppLogger.log(TAG, "Live broadcast not started: the assistant is in a turn")
            return
        }
        // Nothing to connect to: the banner is the broadcast's own from the first moment.
        banner.show(BannerMode.BROADCASTING, detail = text(R.string.banner_live_press_to_stop), shownMs = BROADCAST_BANNER_MS)
        when (liveBroadcast.start()) {
            null -> Unit
            LiveBroadcast.Refusal.NO_MIC_PERMISSION -> signalFailure(text(R.string.err_mic_off))
            LiveBroadcast.Refusal.BUSY -> {
                AppLogger.log(TAG, "Live broadcast not started: one is still being put away")
                banner.hide()
            }
            LiveBroadcast.Refusal.NOT_ON_THIS_CAR -> banner.hide()
        }
    }

    /** Debug builds: shows (or hides) the choices without a broadcast, to look at them and to try a tap. Nothing is played. */
    internal fun showChoicesForDebug(show: Boolean, musicChoice: Boolean) {
        if (show) showChoices(musicChoice) else broadcastChoices.hide()
    }

    /**
     * Debug builds: shows the level meter for [seconds] with made-up levels (a voice in bursts, an echo that follows it, and at the end a squeal), to
     * look at it. Nothing is played and nothing is switched.
     */
    internal fun showMeterDemoForDebug(seconds: Int) {
        scope.launch {
            banner.show(BannerMode.BROADCASTING, detail = text(R.string.banner_live_press_to_stop), shownMs = seconds * 1000L + 1500L)
            broadcastMeter.show()
            val random = java.util.Random(7)
            var voice = -90f
            var echo = -90f
            var burstLeft = 0
            var pauseLeft = 6
            val frames = seconds * 10
            for (i in 0 until frames) {
                if (burstLeft > 0) {
                    burstLeft--
                    voice = -34f + random.nextFloat() * 14f
                    if (burstLeft == 0) pauseLeft = 3 + random.nextInt(8)
                } else {
                    pauseLeft--
                    voice = -62f - random.nextFloat() * 8f
                    if (pauseLeft <= 0) burstLeft = 3 + random.nextInt(9)
                }
                echo = if (voice > -50f) -66f + random.nextFloat() * 6f else (echo * 0.9f - 7f).coerceAtLeast(-85f)
                val mic = if (voice > -50f) voice + 17f else -60f
                val squeal = i > frames - 14
                broadcastMeter.push(LiveBroadcast.LevelFrame(mic, voice, if (squeal) -42f else echo, !(voice > -50f), squeal))
                delay(100)
            }
            broadcastMeter.hide()
            banner.hide()
        }
    }

    /** The small choices under the meter, with what is in effect picked. */
    private fun showChoices(musicChoice: Boolean) {
        broadcastChoices.show(
            musicChoice,
            liveBroadcast.musicShown.value,
            liveBroadcast.loudness.value,
            onMusic = { mode ->
                liveBroadcast.setMusicMode(mode)
                scope.launch { preferencesRepository.setLiveBroadcastMusicMode(mode) }
            },
            onLoudness = { level ->
                liveBroadcast.setLoudness(level)
                scope.launch { preferencesRepository.setLiveBroadcastLoudness(level) }
            },
        )
    }

    private fun handleBroadcastEvent(event: LiveBroadcast.Event) {
        if (event is LiveBroadcast.Event.Stopped) {
            broadcastChoices.hide()
            broadcastMeter.hide()
        }
        when (event) {
            is LiveBroadcast.Event.Live -> {
                banner.show(BannerMode.BROADCASTING, detail = text(R.string.banner_live_press_to_stop), shownMs = BROADCAST_BANNER_MS)
                broadcastMeter.show()
                showChoices(event.musicChoice)
            }
            // The user's own end is answered at once, not when the car has been put back: what the broadcast showed goes away with the press.
            is LiveBroadcast.Event.Ending -> if (event.reason == LiveBroadcast.StopReason.USER || event.reason == LiveBroadcast.StopReason.SETTINGS_OFF) {
                banner.hide()
                broadcastChoices.hide()
                broadcastMeter.hide()
            }
            is LiveBroadcast.Event.Stopped -> when (event.reason) {
                LiveBroadcast.StopReason.USER, LiveBroadcast.StopReason.SETTINGS_OFF -> banner.hide()
                LiveBroadcast.StopReason.TIME_LIMIT ->
                    banner.show(BannerMode.CONNECTING, labelOverride = text(R.string.live_stopped_time), shownMs = NOTE_SHOWN_MS)
                LiveBroadcast.StopReason.FEEDBACK -> banner.show(BannerMode.ERROR, detail = text(R.string.live_err_feedback))
                LiveBroadcast.StopReason.ROUTE_LOST, LiveBroadcast.StopReason.ROUTE_FAILED ->
                    banner.show(BannerMode.ERROR, detail = text(R.string.live_err_route))
                LiveBroadcast.StopReason.MIC_LOST, LiveBroadcast.StopReason.MIC_FAILED ->
                    banner.show(BannerMode.ERROR, detail = text(R.string.err_cant_record))
            }
        }
    }

    /**
     * A press starts a conversation, or ends the one in progress — whatever the assistant is doing at
     * that moment (listening, thinking or speaking). Decided from what is actually running rather than
     * a separately tracked flag, since a conversation can also end on its own (silence, "stop").
     */
    internal fun onTriggerPressed() {
        when {
            liveConversationController.inConversation -> liveConversationController.endConversation()
            audioRecorder.isRecording -> {
                val file = audioRecorder.stop()
                if (file == null) signalFailure(text(R.string.err_no_audio)) else runClassicTurn(file)
            }
            // Connecting takes up to a few seconds; a second press in that window must not start a
            // second session on top of the first.
            startJob?.isActive == true -> AppLogger.log(TAG, "Press ignored: a turn is still connecting")
            else -> startNewTurn()
        }
    }

    private fun startNewTurn() {
        // A service can't show a runtime-permission dialog, so if the grant has lapsed (a one-time
        // "Only this time" grant auto-revokes — seen on a head unit) the only thing that can
        // fix it is the app's own screen. Say so and try to open it, rather than failing with a
        // vague "could not start recording".
        if (!hasMicPermission()) {
            signalFailure(text(R.string.err_mic_off))
            runCatching {
                startActivity(
                    Intent(this, MainActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK
                        putExtra(EXTRA_REQUEST_MIC_PERMISSION, true)
                    },
                )
            }.onFailure { AppLogger.logError(TAG, "Could not open the app to request the mic permission", it) }
            return
        }

        // Straight away, so the press is acknowledged before the connection (up to a few seconds) is up.
        banner.show(BannerMode.CONNECTING)
        startJob = scope.launch {
            if (!preferencesRepository.onboardingCompleted.first()) {
                signalFailure(text(R.string.err_finish_setup))
                return@launch
            }

            val liveStarted = liveConversationController.start { status -> handleStatus(status) }
            if (liveStarted) {
                // The Live controller plays the listening tone itself (and the others).
                banner.show(BannerMode.LISTENING)
                return@launch
            }

            // Some failures have an answer the classic pipeline can't improve on — it needs the same
            // internet and key, and would first record 15 seconds of the user talking before saying so.
            val failure = liveConversationController.lastStartFailure
            if (failure != StartFailure.OTHER && failure != StartFailure.NONE) {
                AppLogger.log(TAG, "Live unavailable ($failure) — telling the user instead of falling back")
                signalFailure(liveConversationController.lastStartMessage, offline = failure == StartFailure.NO_NETWORK)
                return@launch
            }

            // The older mode answers in text, which is only heard through the platform's speech engine. A unit without one (this
            // head unit has none) would record the driver for several seconds and then say nothing: say it could not connect.
            if (!ttsEngine.canSpeak()) {
                AppLogger.log(TAG, "Live unavailable ($failure) and this unit cannot speak a text — telling the driver instead of recording")
                signalFailure(liveConversationController.lastStartMessage)
                return@launch
            }

            AppLogger.log(TAG, "Live unavailable this turn, falling back to the classic pipeline")
            val file = audioRecorder.start(onMaxDurationReached = { onTriggerPressed() }, onSilenceDetected = { onTriggerPressed() })
            if (file == null) {
                signalFailure(text(R.string.err_cant_record))
                return@launch
            }
            earcons.play(Earcon.LISTENING)
            banner.show(BannerMode.LISTENING, labelOverride = text(R.string.banner_listening_press_to_stop))
        }
    }

    private fun runClassicTurn(file: File) {
        earcons.play(Earcon.THINKING)
        banner.show(BannerMode.THINKING)
        scope.launch {
            // Speaking happens AFTER runTurn() returns, never from inside its callback: the
            // callback runs while ConversationController's turn mutex is still held, and a hung TTS
            // engine must never be able to block every subsequent voice turn behind it.
            var toSpeak: TurnStatus.Speaking? = null
            conversationController.runTurn(file, RECORDED_AUDIO_MIME_TYPE) { status ->
                handleStatus(status)
                if (status is TurnStatus.Speaking) toSpeak = status
            }
            file.delete()
            // The classic path has no "done" event: leave the answer up long enough to read, then clear it.
            handler.postDelayed({ banner.hide() }, CLASSIC_ANSWER_SHOWN_MS)
            // The classic path only ever gets text back — Live produces real audio output itself,
            // so only this fallback path still needs a local TTS call.
            toSpeak?.let { ttsEngine.speak(it.text, it.language) }
        }
    }

    /** Mirrors what the assistant is doing onto the banner. Called from background threads. */
    private fun handleStatus(status: TurnStatus) {
        when (status) {
            TurnStatus.Listening -> banner.show(BannerMode.LISTENING)
            TurnStatus.Thinking -> banner.show(BannerMode.THINKING)
            is TurnStatus.DispatchingCommand -> banner.show(BannerMode.THINKING, labelOverride = status.displayName)
            is TurnStatus.Speaking -> banner.show(BannerMode.SPEAKING, detail = status.text)
            // The controller already played its error tone for a Live failure.
            is TurnStatus.Failed -> banner.show(BannerMode.ERROR, detail = status.message)
            TurnStatus.Done -> banner.hide()
        }
    }

    // A driver can't be expected to look at the screen, so failures get a tone as well as the banner.
    private fun signalFailure(message: String, offline: Boolean = false) {
        earcons.play(if (offline) Earcon.OFFLINE else Earcon.ERROR)
        // Longer when it says what to do about it: a driver glances at this, and has to read two languages.
        banner.show(BannerMode.ERROR, detail = message, shownMs = if (offline) OFFLINE_SHOWN_MS else null)
    }

    companion object {
        @Volatile var instance: WheelKeyService? = null
            private set

        @Volatile private var keyCaptureListener: ((Int) -> Unit)? = null

        /** Hands [onKey] the next hardware key pressed (and swallows it) instead of triggering a
         * turn — the "press the button you want to use" flow in Settings. Runs on the main thread.
         * Returns false if the service isn't running, in which case no key can be seen at all. */
        fun beginKeyCapture(onKey: (Int) -> Unit): Boolean {
            if (instance == null) return false
            keyCaptureListener = onKey
            return true
        }

        fun cancelKeyCapture() {
            keyCaptureListener = null
        }

        /** Starts or ends a turn exactly as a press of the mic button does, for the app's own START_TURN entry point.
         * Returns false when the accessibility service is not running, in which case there is nothing to start it with. */
        fun startTurnFromApp(): Boolean {
            val service = instance ?: return false
            service.handler.post { service.onTriggerPressed() }
            return true
        }
    }
}
