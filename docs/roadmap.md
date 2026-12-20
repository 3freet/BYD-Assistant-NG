# Roadmap

What is planned or only a lead so far. Nothing here is built or confirmed on our car unless it says so. The rule is the
same as for every other finding in [byd-internals](byd-internals/README.md): try it on the car, then document it from our
own observation.

## Leads to try on the car

One lead is left. It is a one-shot control in the vehicle HAL, not tried yet. It is a `_SET` id, so there may be no
state to read back; "worked" has to be judged from what the car does.

| Lead | What it might be | First test | Care |
| --- | --- | --- | --- |
| `SENSOR_WINDOWS_CLOSE_REQUEST_SET` (Sensor device, type 1043; write `1`) | Close every window at once | Parked, windows open a little, nothing in the way: one write, watch all four | A window that closes on a hand or a head. Only while parked and with the car's own anti-pinch confirmed to work; closing is a one-way request, so the model should ask first |

If it works it would join the vehicle commands as an ordinary registry entry (with its own safety notes).

## DiLink 5.0

On this generation the climate, bodywork, setting and instrument device classes refuse the vehicle helper (the ADB
shell) for want of a permission it cannot hold, so the helper calls the car's native service instead (see
[the native route](byd-internals/hal-and-permissions.md#the-native-route)). Still open:

| Item | What it needs |
| --- | --- |
| **Audio and light** | Neither device asks for that permission in the framework, so the helper may be able to use them; no result either way yet. |

## DiLink 3 and DiLink 4

The app looks every number up by name in the car's own table of features (see [platforms.md](byd-internals/platforms.md)),
and a command whose control the car does not name is not offered and never sent. It has been tried on DiLink 5.1 and
DiLink 3.0, not yet on a DiLink 4 car. Still open:

| Item | What it needs |
| --- | --- |
| **Drive modes on a car without `SETTING_PRESELECTED_DRIVING_MODE_SET`** | Built, not yet tried on a car that needs it: [the classic operation mode route](byd-internals/drive-modes.md#a-second-route-the-classic-operation-mode). |
| **The exterior speaker on a car without `ADAS_UE_BROADCAST_POSITION_SET`** | Not built. The Audio family (`AUDIO_EXTERIOR_SPEAKER_SWITCH_SET`, `_STATUS`, `_CONFIG` and `AUDIO_AVAS_AUDIO_SOURCE_TO_EXTERNAL_SPEAKER_SET`) is untried: what `_SWITCH_SET` does is not known (it may be the pedestrian-warning speaker's own switch, which must never be left off). Read the states first, then try parked with someone outside. |
| **Confirm it on a car** | Someone with a DiLink 4 car, parked, to try the window controls and send the app log (*Settings → App → View app log → Save to Downloads*, private details hidden). |
| **A DiLink 3 window that does not move** | A car may accept open/close without moving the glass while the percent control works; the app would not notice. Needs a car that does this. |
| **The generic call on DiLink 3** | If the helper cannot find the generic `set` there, commands would have to go through `autoservice`. Needs a car to confirm. |
| **Features verified on one car** | The drive mode, exterior speaker and instrument cluster stay off on a car whose numbers differ from the verified ones (see `ExteriorSpeakerSwitch.isOnThisCar`). |
| **A Toyota-protocol car** | It matches neither numbering the platform check knows, so it reads as not recognised; commands are still looked up by name. |

## Features planned

Ideas for the assistant itself, with a priority. None is built, and for each the first step is to check on the car what
it needs before promising it.

| Feature | What it would do | Priority |
| --- | --- | --- |
| **More AI models** | Today the assistant talks to one provider (Google's Gemini Live API), and its live voice, tools, memory and the greeting are built on it. Plan and add others, such as Claude and more, as a choice in the settings (a key per provider). To settle first: most other models have no live-audio API, so they would need speech in (a speech-to-text step), the model, and speech out, and the head unit has no speech engine of its own, so the voice would come from a cloud service; what each can do with the tools (car controls, memory, the greeting), and what it costs per conversation. | To plan |
| **Trip briefing** | Let the assistant brief the driver on recent trips and consumption ("how was my last trip?", "what did I use this week?") from a trip-recording app, linked through an Android intent whose name and reply are still to be defined. Everything stays on the device. | Medium |
| **Routines** | Saved, named routines ("arriving", "cool it down"): one phrase runs a set of controls together (A/C, seat ventilation, ambient light, windows). The model can already chain controls loosely; a saved routine is faster and predictable. Mostly app-side work, on the existing registry and memory. | Medium |
| **"How's the car?"** | A read-only tool for "are the doors locked and shut?", "is any window or the sunroof open?", "how much battery and fuel, and what range?", "is the parking brake on?", "what was my consumption?". The framework names the states (door lock and open states, a statistics device with battery, fuel and EV and fuel range, the parking brake); each reading is confirmed with the read-only probe on the car first, as the tyres were. No writes. | Very low |
| **AUX volume dip** | Turn the AUX input down while the assistant speaks, as the radio and Bluetooth music are. AUX has a volume of its own and no media session to say it is playing, so the app cannot tell when something is; it would have to be turned down whenever the assistant speaks, or by listening for sound on the input. Few cars have anything plugged in now. | Low |
| **Seat position profiles** | Save and restore seat positions by name, using the long-term memory the assistant already has. The seat-position ids exist, but this moves things in the cabin, so it is parked-only, with the car's own protection against trapping confirmed and a stop. Needs research on the car first. | Low |

## The greeting when the driver sits down

Built, off by default (*Settings → Assistant → When you get in*); how it works is in
[driver-presence.md](byd-internals/driver-presence.md#what-the-app-does-with-it). Still open:

- Whether the wake broadcast always comes before the driver is ready, and how long it takes after a night's sleep.
- A driver who arrives 10 to 30 minutes after a remote unlock.
- Sending the words before the headrest route and the cabin-noise reading are done, and holding the audio until they are.

## Discussion: the factory test controls ("simulate down")

**What it is.** The car's framework has a group of factory test controls. One of them, "simulate down", lets the head
unit feed a raw message into the car-side layer as if it had arrived from an ECU. Its siblings in the group are the
`TEST_CANIN_TEST_*` frames, shipping information and audio hardware tests. The car's own cluster-debug app can drive
this one from a component that any app on the unit may call, with a raw message as its only input.

**What we know and what we do not.** We know the name and that the entry point exists. We have never sent anything to
it, and nothing reads back from it. We do not know which way "down" points or how far a message goes (which networks,
which ECUs), whether the car checks gear, speed or ignition before it accepts one, whether the messages are checked
or rate-limited, or whether it only works in a factory mode.

**Where it stands in this project.** It is not a feature and it is not planned as one. Nothing in the app can reach
it: the vehicle helper runs the registry's commands, three command sets of its own (the drive mode, the passenger screen and the
instrument cluster: each a fixed list of actions, none of them a raw message) and read-only queries; the registry holds the audio, bodywork,
climate, light and setting groups and nothing from the test group, the drive, brake, radar, security and power groups are blocked
outright, and anything that does not resolve to a known group fails closed. That stays as it is:
- no tool for the assistant, no helper command and no registry entry that sends a raw message, whatever the use;
- no raw message sent from a car that is driven, and none at all without a reason that is written down first;
- the docs do not list the component, its inputs or the message format.

**Why it is here at all.**
- A raw-message path is a different kind of risk from everything else on this list. A misheard command to a window
  is an inconvenience; a wrong message to an ECU is whatever that ECU makes of it, possibly on the move. An assistant
  that acts on a voice has no business near it.
- The entry point is open to any app installed on the unit, which is a weakness in the firmware, not a feature to
  build on. If it is ever looked into further, the finding belongs with BYD first.
- The same group covers things that look harmless on their own (an audio hardware test, shipping data). They share
  the path, so they share the rule.

**What could be done safely.** Reading, not sending: working out from the car's own code which formats and which
checks exist would tell us how bad the exposure is, and would let us say so plainly if it is. Anything beyond that
would need a bench setup that is not a car in use, and a decision to make here first.

## The assistant's voice on its own audio channel

Built and on by default, on cars that have the stream (*Settings → Sound*); how it works is in
[voice-channel.md](byd-internals/voice-channel.md). Still open:

- AUX is not turned down (see the table above).
- Whether the car's own dip lowers the radio and Bluetooth music, the "pause" choice, the top of the volume curve in a
  very loud cabin, the headrest's Exclusive mode, and other models (it is offered only where the stream has the measured
  range).

## To check on a drive

- The voice volume on the motorway, with and without music, on the car's speakers and on the headrest.
- The reply cutting itself off over music and road noise (the "Barge-in" lines in the app log).
- The two switches under *Settings → Conversation → Music in the background*, both off by default.

## Ideas

- Cluster: put a video link's player on the cluster without the one-to-two second stop and rewind a player has
  when it changes screen (see [cluster-screen.md](byd-internals/cluster-screen.md): the cluster reports no
  touchscreen to apps; the passenger screen does not have this).
