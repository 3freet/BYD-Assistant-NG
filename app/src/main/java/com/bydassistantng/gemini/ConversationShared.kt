package com.bydassistantng.gemini

import android.content.Context
import com.bydassistantng.R
import com.bydassistantng.apps.AppLauncherTool
import com.bydassistantng.apps.CloseAppTool
import com.bydassistantng.audio.PlaySoundOutsideTool
import com.bydassistantng.audio.SoundEffect
import com.bydassistantng.audio.SpeakOutsideTool
import com.bydassistantng.memory.ForgetMemoryTool
import com.bydassistantng.memory.MemoryContext
import com.bydassistantng.memory.MemoryFacts
import com.bydassistantng.memory.RecentExchanges
import com.bydassistantng.memory.RememberTool
import com.bydassistantng.data.ArabicDialect
import com.bydassistantng.data.AssistantLanguage
import com.bydassistantng.media.MediaControlTool
import com.bydassistantng.media.PlayMediaTool
import com.bydassistantng.navigation.NavigationTool
import com.bydassistantng.navigation.SavePlaceTool
import com.bydassistantng.util.AppLanguage
import com.bydassistantng.util.AppLogger
import com.bydassistantng.vehicle.VolumeTool
import com.bydassistantng.passenger.PassengerScreenTool
import com.bydassistantng.vehicle.InAppVehicleController
import com.bydassistantng.vehicle.ReadCarTool
import com.bydassistantng.vehicle.needsCarLink
import com.bydassistantng.vehicle.DriveMode
import com.bydassistantng.vehicle.SetDriveModeTool
import com.bydassistantng.cluster.ClusterOptions
import com.bydassistantng.cluster.ClusterScreenTool
import com.bydassistantng.vehicle.CommandAnswers
import com.bydassistantng.vehicle.SunroofTool
import com.bydassistantng.vehicle.CommandLookup
import com.bydassistantng.vehicle.VehicleCommandRegistry
import com.bydassistantng.vehicle.valuesText
import com.bydassistantng.vehicle.VehicleController
import com.bydassistantng.vehicle.VehicleDispatchError
import com.bydassistantng.vehicle.VehicleDispatchResult
import com.bydassistantng.vehicle.VehicleQuery
import com.bydassistantng.vehicle.VehicleRepeatGuard
import com.bydassistantng.vehicle.labelFor
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

private const val TAG = "VehicleDispatch"

/** The media action as the banner words it, in the app language (the model's own word if unknown). */
private fun mediaActionText(context: Context, action: String): String = when (action) {
    "play" -> AppLanguage.string(context, R.string.media_play)
    "pause" -> AppLanguage.string(context, R.string.media_pause)
    "next" -> AppLanguage.string(context, R.string.media_next)
    "previous" -> AppLanguage.string(context, R.string.media_previous)
    "stop" -> AppLanguage.string(context, R.string.media_stop)
    else -> action
}

/** The functions the model may call this turn. Navigation, opening apps and media keys are always offered
 * (they only open an app or press a media key); the vehicle commands only when the user has explicitly
 * armed vehicle control — without that, the model structurally cannot emit a call to one. With
 * [webSearch] the model may also look things up on Google (a Live API tool, answered by the server).
 * [exteriorSpeaker] offers speaking through the car's exterior speaker, in a conversation with vehicle
 * control armed and only in a build that has one; [soundEffects] are the ready-made sounds it can play.
 * [memoryTools] offers remembering and forgetting facts, in a conversation with long-term memory on.
 * [driveModes] offers changing the car's drive mode, like the exterior speaker only in a build that can; [driveModeOptions] are the
 * modes the car's route can be asked for (all of them on the Leopard's, Eco, Normal and Sport on the classic one).
 * [clusterScreen] offers putting an app on the instrument cluster (experimental: a car that has it, with its
 * switch on). [favoritePlaces] are the names of the user's favorite places, which navigation can be asked for by name (their
 * addresses stay on the car); saving where the car is now as one is always offered. */
fun assistantTools(
    vehicleControlEnabled: Boolean,
    conversation: Boolean = false,
    webSearch: Boolean = false,
    exteriorSpeaker: Boolean = false,
    soundEffects: List<SoundEffect> = emptyList(),
    memoryTools: Boolean = false,
    driveModes: Boolean = false,
    clusterScreen: Boolean = false,
    driveModeOptions: List<DriveMode> = DriveMode.entries,
    favoritePlaces: List<String> = emptyList(),
): List<GeminiTool> {
    val declarations = buildList {
        add(NavigationTool.declarationFor(favoritePlaces))
        add(SavePlaceTool.declaration)
        add(AppLauncherTool.declaration)
        add(CloseAppTool.declaration)
        add(MediaControlTool.declaration)
        add(PlayMediaTool.declaration)
        add(VolumeTool.declaration)
        if (conversation) add(endConversationDeclaration)
        // Not operated, for safety: declared so that asking for it gets that answer (see SunroofTool).
        add(SunroofTool.declaration)
        // Only when the user has long-term memory switched on, in a conversation.
        if (conversation && memoryTools) {
            add(RememberTool.declaration)
            add(ForgetMemoryTool.declaration)
        }
        // The commands that are plain Android calls (the media volume) are offered whatever the switch says; the
        // ones that reach the car's own systems through the ADB helper only when vehicle control is armed.
        addAll(VehicleCommandRegistry.functionDeclarations(carLink = vehicleControlEnabled))
        if (vehicleControlEnabled) {
            add(ReadCarTool.declaration)
            add(PassengerScreenTool.declaration)
            // Needs a build that can switch the exterior speaker, and counts as controlling the car.
            if (conversation && exteriorSpeaker) {
                add(SpeakOutsideTool.declaration)
                if (soundEffects.isNotEmpty()) add(PlaySoundOutsideTool.declaration(soundEffects))
            }
            // Needs a build that can ask the car for a drive mode, and counts as controlling the car.
            if (conversation && driveModes) add(SetDriveModeTool.declarationFor(driveModeOptions))
            // An experimental feature with its Advanced settings switch on; it turns BYD Maps on and off by itself.
            if (conversation && clusterScreen) add(ClusterScreenTool.declaration)
        }
    }
    return buildList {
        add(GeminiTool(functionDeclarations = declarations))
        if (webSearch) add(GeminiTool(googleSearch = JsonObject(emptyMap())))
    }
}

/** Shared between [ConversationController] (classic request/response) and
 * [LiveConversationController] (WebSocket session) — both need to resolve a Gemini function call
 * and dispatch it identically; only how they get the call and send back the response differs by
 * protocol. Navigation is handled here; everything else is a
 * [com.bydassistantng.vehicle.VehicleCommand]. */
object VehicleFunctionDispatcher {
    // The model sometimes repeats a command it was told was accepted; the car gets it once (see VehicleRepeatGuard).
    private val repeatGuard = VehicleRepeatGuard()

    /** The user asked something new: asking for the same command again is on purpose, not a repeat. */
    fun newUserTurn() = repeatGuard.reset()

    suspend fun dispatch(
        functionCall: GeminiFunctionCall,
        vehicleControlEnabled: Boolean,
        reflectionController: VehicleController,
        context: Context,
        cluster: ClusterOptions = ClusterOptions.OFF,
        onDispatching: suspend (displayName: String) -> Unit,
    ): JsonObject {
        if (functionCall.name == SunroofTool.FUNCTION_NAME) {
            AppLogger.log(TAG, "The sunroof was asked for: not supported, nothing sent")
            return SunroofTool.answer()
        }
        if (functionCall.name == NavigationTool.FUNCTION_NAME) {
            return NavigationTool.handle(context, functionCall, onDispatching)
        }
        if (functionCall.name == SavePlaceTool.FUNCTION_NAME) {
            // The Car Link, which can read where the car is, only when the user has it on (it is the vehicle-control link).
            return SavePlaceTool.handle(context, functionCall, carLink = reflectionController.takeIf { vehicleControlEnabled }, onDispatching)
        }

        if (functionCall.name == AppLauncherTool.FUNCTION_NAME) {
            // An app that is on the instrument cluster has its gauges put back before it is taken off.
            return AppLauncherTool.handle(
                context, functionCall, onDispatching,
                beforeLaunch = { pkg -> ClusterScreenTool.leaving(reflectionController, pkg) },
            )
        }
        if (functionCall.name == CloseAppTool.FUNCTION_NAME) {
            return CloseAppTool.handle(
                context, functionCall, onDispatching,
                closedElsewhere = { pkg -> ClusterScreenTool.closeIfOnCluster(reflectionController, pkg, cluster) },
            )
        }
        if (functionCall.name == PlayMediaTool.FUNCTION_NAME) {
            return PlayMediaTool.handle(context, functionCall, onDispatching)
        }
        if (functionCall.name == MediaControlTool.FUNCTION_NAME) {
            val action = (functionCall.args["action"] as? JsonPrimitive)?.content.orEmpty()
            onDispatching(AppLanguage.string(context, R.string.banner_media, mediaActionText(context, action)))
            return MediaControlTool.handle(context, functionCall)
        }

        if (functionCall.name == ReadCarTool.FUNCTION_NAME) {
            return readCar(functionCall, vehicleControlEnabled, reflectionController, context, onDispatching)
        }

        if (functionCall.name == PassengerScreenTool.FUNCTION_NAME) {
            return PassengerScreenTool.handle(
                context, functionCall, reflectionController, vehicleControlEnabled, onDispatching,
                beforeLaunch = { pkg -> ClusterScreenTool.leaving(reflectionController, pkg) },
            )
        }
        if (functionCall.name == ClusterScreenTool.FUNCTION_NAME) {
            return ClusterScreenTool.handle(context, functionCall, reflectionController, vehicleControlEnabled, cluster, onDispatching)
        }
        if (functionCall.name == VolumeTool.FUNCTION_NAME) {
            onDispatching(AppLanguage.string(context, R.string.banner_volume))
            return VolumeTool.read(context)
        }
        // A vehicle control is a family function (`seat`, `window`, …) naming one of its settings.
        val setting = (functionCall.args["setting"] as? JsonPrimitive)?.content
        val command = when (val lookup = VehicleCommandRegistry.resolve(functionCall.name, setting, vehicleControlEnabled)) {
            is CommandLookup.Found -> lookup.command
            CommandLookup.UnknownFunction -> return buildJsonObject { put("error", "Unknown command '${functionCall.name}'") }
            is CommandLookup.UnknownSetting -> return buildJsonObject {
                put("status", "error")
                put("error", "INVALID_ARGUMENT")
                val available = lookup.settings.joinToString(", ")
                put(
                    "detail",
                    when {
                        lookup.settings.isEmpty() -> "${functionCall.name} is not available."
                        setting.isNullOrBlank() -> "${functionCall.name} needs a setting: $available."
                        else -> "Unknown setting '$setting' for ${functionCall.name}. Settings: $available."
                    },
                )
            }
        }

        onDispatching(command.labelFor(AppLanguage.locale(context).language))

        val rawValue = (functionCall.args["value"] as? JsonPrimitive)?.content
        val resolvedValue = VehicleCommandRegistry.resolveValue(command, rawValue)
        val result = if (resolvedValue == null) {
            VehicleDispatchResult.Failure(
                VehicleDispatchError.INVALID_ARGUMENT,
                "Could not resolve value '$rawValue' for ${command.id}. Use: ${command.valuesText()}.",
            )
        } else {
            // A functionCall reaching here at all already implies vehicleControlEnabled was true
            // when tools were declared — this check is a second, independent gate against that
            // same fact, the same "two layers, not one" posture VehicleSafety itself documents,
            // rather than a currently-reachable branch.
            val controller = when {
                // A plain Android call: no ADB link and no vehicle-control switch involved.
                !command.needsCarLink -> InAppVehicleController(context)
                vehicleControlEnabled -> reflectionController
                // Only reachable if the model calls a command it was not given: nothing is sent, and the answer says where to switch it on.
                else -> return SwitchedOffFeatures.toolAnswer(SwitchedOff(SwitchableFeature.VEHICLE_CONTROL, SettingsPaths.of(context, SwitchableFeature.VEHICLE_CONTROL)))
            }
            repeatGuard.dispatch(command.id, resolvedValue) {
                try {
                    controller.dispatch(command, resolvedValue)
                } catch (e: IllegalStateException) {
                    // VehicleSafety.assertDispatchAllowed rejecting a blocked domain — unreachable in
                    // practice since blocked domains are never in the registry Gemini was given
                    // functions for, but the hard gate stays authoritative over that assumption.
                    VehicleDispatchResult.Blocked(e.message ?: "blocked")
                }
            }
        }
        AppLogger.log(TAG, "dispatch ${command.id}(value=$rawValue -> $resolvedValue) -> $result")
        return result.toResponseJson()
    }

    /** Reading the car's sensors is gated by the same switch as control: the helper is the same ADB-shell power. */
    private suspend fun readCar(
        call: GeminiFunctionCall,
        vehicleControlEnabled: Boolean,
        controller: VehicleController,
        context: Context,
        onDispatching: suspend (String) -> Unit,
    ): JsonObject {
        val what = ReadCarTool.what(call)
            ?: return buildJsonObject {
                put("status", "error")
                put("error", "Unknown reading. Use one of: ${ReadCarTool.What.entries.joinToString { it.word }}.")
            }
        val banner = when (what) {
            ReadCarTool.What.TYRES -> R.string.banner_tyres
            ReadCarTool.What.OUTSIDE_TEMPERATURE -> R.string.banner_outside_temperature
            ReadCarTool.What.INSIDE_TEMPERATURE -> R.string.banner_inside_temperature
            ReadCarTool.What.AIR_QUALITY -> R.string.banner_air_quality
        }
        onDispatching(AppLanguage.string(context, banner))
        if (!vehicleControlEnabled) return SwitchedOffFeatures.toolAnswer(SwitchedOff(SwitchableFeature.VEHICLE_CONTROL, SettingsPaths.of(context, SwitchableFeature.VEHICLE_CONTROL)))
        return when (val result = controller.query(what.query)) {
            is VehicleDispatchResult.Success -> {
                AppLogger.log(TAG, "read_car ${what.word} -> ${result.note}")
                ReadCarTool.report(what, result.note) ?: buildJsonObject {
                    put("status", "error")
                    put("error", "The car's answer could not be read.")
                }
            }
            else -> {
                AppLogger.log(TAG, "read_car ${what.word} -> $result")
                result.toResponseJson()
            }
        }
    }

    private fun VehicleDispatchResult.toResponseJson(): JsonObject = buildJsonObject {
        when (this@toResponseJson) {
            is VehicleDispatchResult.Success -> {
                put("status", "ok")
                CommandAnswers.forModel(note)?.let { put("note", it) }
            }
            is VehicleDispatchResult.Blocked -> {
                put("status", "blocked")
                put("reason", reason)
            }
            is VehicleDispatchResult.Failure -> {
                put("status", "error")
                put("error", error.name)
                detail?.let { put("detail", it) }
            }
        }
    }
}

/** Called by the model when the user says they're finished, to end a continuing conversation. */
const val END_CONVERSATION_FUNCTION = "end_conversation"

private val endConversationDeclaration = GeminiFunctionDeclaration(
    name = END_CONVERSATION_FUNCTION,
    description = "End the voice conversation: stop listening. Call this when the user says they are finished — " +
        "e.g. stop, that's all, thanks, goodbye, cancel — in English, Arabic, Russian, Polish or Indonesian (e.g. sudah, cukup, itu saja, terima kasih, selesai, batal).",
)

/** Shared system prompt for both the classic and Live conversation paths. [conversation] is the Live
 * path, where the assistant keeps listening after every reply until told to stop. [dialect] only matters
 * when the assistant answers in Arabic; [webSearch] says Google Search is available this session.
 * [switchedOff] are the features this car has and the user has left off in Settings, with where to switch each on, and
 * [notOnThisCar] those the car does not have at all: asked for one, the assistant says so instead of a vague refusal
 * (see [SwitchedOffFeatures]); the same on every car and for every way a feature reaches it. [navigationAppPath] is where in
 * Settings the maps app that navigation opens is chosen ([SettingsPaths.navigationApp]): asked to use or remember another one,
 * the assistant says where it is chosen instead of promising what it cannot do. [favoritePlacesPath] is where the favorite
 * places are kept ([SettingsPaths.favoritePlaces]): the assistant goes to them by name and never asks for their addresses. */
fun voiceAssistantSystemPrompt(
    language: AssistantLanguage,
    conversation: Boolean = false,
    dialect: ArabicDialect = ArabicDialect.MATCH,
    webSearch: Boolean = false,
    memory: MemoryContext = MemoryContext(),
    musicHint: Boolean = false,
    switchedOff: List<SwitchedOff> = emptyList(),
    notOnThisCar: List<SwitchableFeature> = emptyList(),
    navigationAppPath: String? = null,
    favoritePlacesPath: String? = null,
): String {
    // A fixed language is a firm rule and is said twice (here and again at the very end): a model that listens in many
    // languages, and was told only once, tends to answer in whichever it heard, which an unclear word can make the wrong one.
    val languageInstruction = when (language) {
        AssistantLanguage.AUTO -> "Reply in whichever language the user spoke — English, Arabic, Russian, Polish or Indonesian."
        AssistantLanguage.ENGLISH ->
            "Always reply in English. This is a firm rule: whatever language the user speaks, or seems to speak " +
                "(Arabic, Russian, Polish, Indonesian, Spanish, anything else), your reply is in English."
        AssistantLanguage.ARABIC ->
            "Always reply in Arabic. This is a firm rule: whatever language the user speaks, or seems to speak " +
                "(English, Russian, Polish, Indonesian, Spanish, anything else), your reply is in Arabic."
        AssistantLanguage.RUSSIAN ->
            "Always reply in Russian. This is a firm rule: whatever language the user speaks, or seems to speak " +
                "(English, Arabic, Polish, Indonesian, Spanish, anything else), your reply is in Russian."
        AssistantLanguage.POLISH ->
            "Always reply in Polish. This is a firm rule: whatever language the user speaks, or seems to speak " +
                "(English, Arabic, Russian, Indonesian, Spanish, anything else), your reply is in Polish."
        AssistantLanguage.INDONESIAN ->
            "Always reply in Indonesian. This is a firm rule: whatever language the user speaks, or seems to speak " +
                "(English, Arabic, Russian, Polish, Malay, anything else), your reply is in Indonesian."
    }
    val languageReminder = when (language) {
        AssistantLanguage.AUTO -> ""
        AssistantLanguage.ENGLISH ->
            " Remember: every reply is in English, whatever language you think you heard. If you could not make out " +
                "what was said, ask the user in English to say it again."
        AssistantLanguage.ARABIC ->
            " Remember: every reply is in Arabic, whatever language you think you heard. If you could not make out " +
                "what was said, ask the user in Arabic to say it again."
        AssistantLanguage.RUSSIAN ->
            " Remember: every reply is in Russian, whatever language you think you heard. If you could not make out " +
                "what was said, ask the user in Russian to say it again."
        AssistantLanguage.POLISH ->
            " Remember: every reply is in Polish, whatever language you think you heard. If you could not make out " +
                "what was said, ask the user in Polish to say it again."
        AssistantLanguage.INDONESIAN ->
            " Remember: every reply is in Indonesian, whatever language you think you heard. If you could not make out " +
                "what was said, ask the user in Indonesian to say it again."
    }
    // Only said when it can matter: an assistant fixed to English or Russian never speaks Arabic.
    val dialectInstruction = dialect.promptName
        ?.takeIf { language == AssistantLanguage.AUTO || language == AssistantLanguage.ARABIC }
        ?.let { " When you reply in Arabic, speak $it — not another dialect." }
        .orEmpty()
    // Indonesian read word for word from English sounds stiff in a car; say how it should sound. Only said when the
    // assistant may answer in it.
    val indonesianInstruction = if (language == AssistantLanguage.AUTO || language == AssistantLanguage.INDONESIAN) {
        " When you reply in Indonesian, speak natural, everyday Bahasa Indonesia, polite but not stiff: address the " +
            "user as \"Anda\", use the words Indonesian drivers use (AC, jok, jendela, kaca, setir, ban, lampu, " +
            "bagasi) and do not translate word for word from English. Understand informal Indonesian and Jakarta slang " +
            "too (e.g. \"nyalain\", \"matiin\", \"gedein\", \"kecilin\", \"dong\", \"ya\"), and regional accents."
    } else ""
    // The speech recognizer behind the Live API can't be told which language to expect (the native-audio
    // models choose it themselves), so say it here: what this user speaks, and what they mostly ask about,
    // so an unclear word is heard as the car command it most likely was.
    val listeningHint = " The user speaks Arabic (in any dialect), Russian, Polish, Indonesian and English, and sometimes mixes " +
        "them in one sentence. Most requests are about the car — windows, seats (heating, ventilation, massage), " +
        "the fridge, the A/C, lights, tyre pressure, navigation, music — so when a word is unclear, prefer the reading that is a " +
        "car or assistant request over an unrelated phrase."
    val searchInstruction = if (webSearch) {
        " For questions about current information — news, weather, sports results, prices, opening hours — " +
            "use Google Search, then answer in one or two spoken sentences without reading out links or sources."
    } else ""
    // Memory, when the user has it on: what it knows, how to add to it, and what was just said.
    val memoryInstruction = buildString {
        if (memory.tools) {
            append(
                " You have a memory. When the user asks you to remember something, call remember with one short " +
                    "sentence; when they ask you to forget something, call forget_memory. At most once in a " +
                    "conversation, and only for a clearly lasting preference or fact (never a one-off request), " +
                    "you may offer in one short sentence to remember it, and call remember only if they agree.",
            )
        }
        MemoryFacts.promptSection(memory.facts)?.let { append(" $it") }
        RecentExchanges.promptSection(memory.recent)?.let { append(" $it") }
    }
    // Features the user can switch on in Settings, and those the car does not have: what to say when asked for one.
    val switchedOffInstruction = SwitchedOffFeatures.promptSection(switchedOff, notOnThisCar).orEmpty()
    // navigate_to has no say in which app opens: the user chooses it in Settings. Without this, "always use <app>" would be
    // saved with remember (its description invites a lasting preference) and then not kept.
    val navigationAppInstruction = navigationAppPath?.let {
        " The maps app that navigate_to opens is chosen by the user in $it, and you cannot change it or remember another " +
            "one: when the user asks to navigate in a particular app, or to always use one, still call navigate_to if they " +
            "asked to go somewhere, and tell them it is chosen in $it; do not call remember for it."
    }.orEmpty()
    // Favorite places go by name only: their addresses stay on the car, and a saved one beats an address in the memory.
    val favoritePlacesInstruction = favoritePlacesPath?.let {
        " The user's favorite places are kept on the car by name: to go to one, call navigate_to with its name as saved_place, " +
            "never ask for or say its address, and use it rather than an address remembered about the user. When the user asks " +
            "to save this place, or where the car is now, under a name, call save_place. When the user asks to go to a place " +
            "by a name that is not saved (such as home), say they can save it by asking you to save where the car is under " +
            "that name when they are there, or in $it."
    }.orEmpty()
    // Opt-in: music with singing can reach the microphone, and the model takes sung words for someone speaking to it.
    val musicInstruction = if (musicHint) {
        " Music may be playing in the car. Sung words and other music are not the driver speaking to you: ignore them, and " +
            "answer only when a person speaks to you."
    } else ""
    return "You are a concise voice assistant built into a car's head unit. $languageInstruction$dialectInstruction$indonesianInstruction " +
        "Keep replies short — they will be read aloud.$listeningHint When the user asks to be taken somewhere, call " +
        "navigate_to with the place name instead of describing the route.$navigationAppInstruction$favoritePlacesInstruction When the user asks to open an app, call " +
        "open_app, and to close or quit an app, call close_app; for play, pause, next or previous on the music, " +
        "call media_control. When the user asks you to " +
        "control something in the car and a matching function is available, call that function instead " +
        "of describing the action in words. If no matching function is available, say plainly that you cannot do " +
        "that rather than pretending to have done it, and do not say that the system or the car does not allow it." +
        "$searchInstruction$memoryInstruction$musicInstruction$switchedOffInstruction" +
        (
            if (conversation) {
                " This is an ongoing conversation: after you answer, the user may keep talking, so answer " +
                    "and wait. When the user says they are finished, call end_conversation and say a very short goodbye."
            } else {
                ""
            }
            ) +
        languageReminder
}

/**
 * Whether a spoken reply (as its transcript) is in the language the user fixed, as far as its letters say: a heuristic,
 * for the log only. Null when there is nothing to say (the language is automatic, or the reply has no letters).
 */
object ReplyLanguage {
    fun matches(language: AssistantLanguage, reply: String): Boolean? {
        val letters = reply.filter { it.isLetter() }
        if (letters.isEmpty()) return null
        val arabic = letters.count { it in '\u0600'..'\u06FF' || it in '\u0750'..'\u077F' || it in '\uFB50'..'\uFDFF' || it in '\uFE70'..'\uFEFF' }
        val cyrillic = letters.count { it in '\u0400'..'\u052F' }
        return when (language) {
            AssistantLanguage.AUTO -> null
            // Names and a few English words inside an Arabic reply are fine; a reply with no Arabic at all is not.
            AssistantLanguage.ARABIC -> arabic > 0
            // Any Arabic, other scripts, or accented letters (Spanish, French...) are not English.
            AssistantLanguage.ENGLISH -> letters.all { it.code < 0x80 }
            // Names and a few English words inside a Russian reply are fine; a reply with no Cyrillic at all is not.
            AssistantLanguage.RUSSIAN -> cyrillic > 0
            // Polish is written in the Latin script, like English and Spanish, so its letters cannot prove it (a short
            // reply may have no accented letter at all): only a reply in another script is certainly not Polish.
            AssistantLanguage.POLISH -> arabic == 0 && cyrillic == 0
            // Indonesian is written in plain Latin letters, so, as with Polish, only another script rules it out.
            AssistantLanguage.INDONESIAN -> arabic == 0 && cyrillic == 0
        }
    }
}
