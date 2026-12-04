package com.bydassistantng.vehicle

/**
 * A single known vehicle control, as listed in `vehicle_commands.json`.
 * [deviceType]/[featureId] follow the BYD HAL's "generic feature route"
 * (`AbsBYDAutoDevice.set(deviceType, int[]{featureId}, int[]{value})`) and are used when
 * [invocation] is [VehicleInvocation.GenericFeatureSet]. [featureId] is also reused as the
 * property `id` argument when [invocation] is [VehicleInvocation.AcBinderProperty] — the same BYD
 * signal-numbering scheme shows up in both invocation surfaces. [NamedMethod][VehicleInvocation.NamedMethod]
 * commands don't have a hex feature code, so both are null there.
 */
data class VehicleCommand(
    val id: String,
    val domain: VehicleDomain,
    val deviceType: Int? = null,
    val featureId: Int? = null,
    /** What the car's own table of features (`BYDAutoFeatureIds`) calls [featureId], as `Group.NAME`. The name is what
     * stays the same from car to car; the number may not. Null where the number is not one of the car's feature numbers. */
    val featureName: String? = null,
    val displayName: String,
    /** Short names for the status banner (the long [displayName] is written for the model). */
    val label: String? = null,
    val labelAr: String? = null,
    val labelRu: String? = null,
    val labelPl: String? = null,
    val labelId: String? = null,
    val invocation: VehicleInvocation,
    val parameter: VehicleParameter,
    /** For [VehicleInvocation.GenericFeatureSet]: the *state* id that reports what [featureId] (a
     * control id) did, on the same device. When set, a dispatch only reports success once the car
     * reads back the value that was sent — the HAL accepts a set it doesn't understand without any
     * error, so "accepted" alone proves nothing. Null = no known read-back; reported as sent only. */
    val stateFeatureId: Int? = null,
    /** What the car's own table calls [stateFeatureId], as `Group.NAME`. */
    val stateFeatureName: String? = null,
    /** Added to the value before it is sent to (and compared with) the car, for controls whose
     * signal isn't what the car's own screen shows — e.g. the fridge's cooling set-point reads 13..25
     * for the −6..6 °C on its screen. The value users and the model deal in is always the screen one. */
    val valueOffset: Int = 0,
    /** The value users and the model deal in runs the other way round from the car's signal: the signal is
     * [valueOffset] minus the value (a window is spoken of as a percent *closed*, the car counts percent open). */
    val inverted: Boolean = false,
    /** For [VehicleInvocation.NamedMethod] with a [stateFeatureId]: added to the value to get what the
     * state should read once the method took effect (the method's argument is not always the number the
     * state holds — the ambient brightness argument is 0..5 while the state is 1..6). */
    val stateOffset: Int = 0,
    /** How far the read-back may be from the value sent and still count as arrived (a window stops a
     * percent or two off its target). */
    val stateTolerance: Int = 0,
    /** The state travels to the target over seconds (a window), so verification also accepts "has
     * started moving toward it" rather than waiting for arrival. */
    val gradual: Boolean = false,
    /** A state that must hold before the command is sent, or it is refused without touching the car. */
    val requires: StateRequirement? = null,
    /** For particular values, a different control and value to send instead (massage "off" is a mode
     * write, not an intensity of 0). The read-back still expects the value's normal state. */
    val overrides: List<ValueOverride> = emptyList(),
    /** Nothing is sent unless the car answers a read of [stateFeatureId] first: a car that is not a recognised DiLink 5 may
     * name this control without it being wired to anything, and would otherwise be told "sent" (see
     * [CommandEntryDto.requiresReadbackElsewhere]). */
    val requiresReadback: Boolean = false,
    /**
     * For a [VehicleInvocation.NamedMethod] that writes one feature (the climate device's typed setters): that feature, so the
     * same value can be written straight to the car's native service when the car refuses the helper the device class (see
     * [NativeAutoservice]). It is what the typed method writes, and the state read back is [stateFeatureId].
     */
    val nativeFeatureId: Int? = null,
    /** What the car's own table calls [nativeFeatureId], as `Group.NAME`. */
    val nativeFeatureName: String? = null,
    /**
     * Set where [featureId] is a target position the car keeps until it is cleared (a window, the sunroof, the sunshade): the
     * value that clears it, written to the same feature shortly after the target, as BYD's own apps do (see [TargetRelease]).
     * Left in place, such a target can move the part again later, with the car parked and locked.
     */
    val releaseValue: Int? = null,
)

/** What the car's signal is for the value a user speaks of, and the other way round. */
fun VehicleCommand.signalFor(value: Int): Int = if (inverted) valueOffset - value else value + valueOffset

fun VehicleCommand.valueFor(signal: Int): Int = if (inverted) valueOffset - signal else signal - valueOffset

/**
 * Whether the command reaches the car's own systems through the vehicle helper (the ADB shell identity). The one
 * plain Android call is [VehicleInvocation.AudioStreamVolume]; it runs inside the app, with no ADB link, and is
 * offered whether or not vehicle control is switched on.
 */
val VehicleCommand.needsCarLink: Boolean get() = invocation !is VehicleInvocation.AudioStreamVolume

/** When the command's value is [whenValue], send [sendValue] to [featureId] (the car's [featureName]) rather than the usual. */
data class ValueOverride(val whenValue: Int, val featureId: Int, val sendValue: Int, val featureName: String? = null)

/**
 * The name to show for this command in the language with this tag ("ar", "ru", "pl", "id"/"in"; any other is English), falling back to
 * [VehicleCommand.displayName].
 */
fun VehicleCommand.labelFor(languageTag: String): String = when (languageTag) {
    "ar" -> labelAr
    "ru" -> labelRu
    "pl" -> labelPl
    // Android reports Indonesian as "in" (its legacy code); "id" is the current one.
    "id", "in" -> labelId
    else -> label
} ?: displayName

/** [featureId] (a state id on the command's device, the car's [featureName]) must currently read [equals]. [message] is what
 * the user hears when it doesn't. */
data class StateRequirement(val featureId: Int, val equals: Int, val message: String, val featureName: String? = null)

sealed interface VehicleParameter {
    /** e.g. open/close/stop/half/breath -> 1/2/3/4/5. */
    data class FixedEnum(val options: Map<String, Int>) : VehicleParameter

    /** e.g. AC temperature 17..33 °C. */
    data class Range(val min: Int, val max: Int, val unit: String? = null) : VehicleParameter
}

sealed interface VehicleInvocation {
    /** `AbsBYDAutoDevice.set(deviceType, int[]{featureId}, int[]{value})` — documented as `protected`. */
    data object GenericFeatureSet : VehicleInvocation

    /**
     * A named typed setter on a device singleton, e.g. `setSeatHeatingState1(seat, level)`.
     * [paramTypes] is the reflection signature (e.g. `["int", "int"]`) used to look up the method.
     * [argsTemplate] is the actual call arguments with exactly one `null` marking the position the
     * dispatch-time value fills.
     *
     * An on/off control that has a method for each ([offMethodName]: the climate device's `start` and `stop`) has no value
     * slot: the value chooses the method, 0 calling [offMethodName] and anything else [methodName], both with the same
     * arguments.
     */
    data class NamedMethod(
        val deviceClass: String,
        val methodName: String,
        val paramTypes: List<String>,
        val argsTemplate: List<Int?>,
        val offMethodName: String? = null,
    ) : VehicleInvocation {
        init {
            val slots = if (offMethodName == null) 1 else 0
            require(argsTemplate.count { it == null } == slots) {
                "argsTemplate must have exactly $slots null (the dispatch-time value slot): $argsTemplate"
            }
            require(paramTypes.size == argsTemplate.size) {
                "paramTypes and argsTemplate must be the same length"
            }
        }

        /** The method that carries out [value]. */
        fun methodFor(value: Int): String = if (offMethodName != null && value == 0) offMethodName else methodName
    }

    /**
     * A/C climate controls, through BYD's own `com.byd.ac` service (the same one its A/C screen
     * uses): resolve the named sub-binder of the `"byd_airconditioning"` system service, then
     * `setBydAutoAcValue(PropertyValue(propertyId, area, value))`.
     *
     * [propertyId] is the A/C service's own id space (`com.byd.ac.PropertyIds.AirConditioner`, e.g.
     * 101 = power, 103 = fan) — NOT the HAL feature id in [VehicleCommand.featureId], which is a
     * different numbering and is silently ignored here. [area] must be one the service answers for:
     * 256 is the front/driver zone; with 0 or -1 every call is accepted and nothing happens.
     * See [ReflectionVehicleController] for the transaction codes and Parcel shape.
     */
    data class AcBinderProperty(
        val subServiceKey: String,
        val interfaceDescriptor: String,
        val propertyId: Int,
        val area: Int,
    ) : VehicleInvocation

    /**
     * A one-call command on a system service that takes `(command, value)` and answers with a status int
     * (the dashcam's `IBYDCDRService.setCommand`): resolve [serviceName] with `ServiceManager`, then one
     * transaction [transactionCode] on [interfaceDescriptor] carrying [commandCode] and the value.
     *
     * The answer is the service's own verdict, so no state needs reading back: a code in [successCodes]
     * is success, anything else is a failure worded by [failureMessages] (keyed by the code as text) or
     * the bare code.
     */
    data class BinderCommand(
        val serviceName: String,
        val interfaceDescriptor: String,
        val transactionCode: Int,
        val commandCode: Int,
        val successCodes: Set<Int>,
        val failureMessages: Map<Int, String> = emptyMap(),
    ) : VehicleInvocation

    /**
     * An Android audio stream's volume index, the way the car's own volume control sets it (`AudioManager`,
     * stream 3 is media). The car's volume *is* this stream (0..39 on the car this was checked on); the
     * legacy `AUDIO_VOLUME_SET` feature is accepted by the HAL and changes nothing. Confirmed by reading the
     * stream back.
     */
    data class AudioStreamVolume(val stream: Int) : VehicleInvocation
}
