# BYD Assistant NG

**English** · [العربية](README.ar.md) · [Русский](README.ru.md) · [Polski](README.pl.md)

A hands-free voice assistant for **BYD DiLink head units**, built on Google's **Gemini Live** API. Press the
microphone button on the steering wheel, talk naturally in Arabic, Russian, Polish, Indonesian or English, and it can
answer, navigate, open apps, control the media player, operate the car's comfort controls and — on request — speak
through the exterior speaker or change the drive mode.

> **Unofficial.** This is an independent, community project. It is not affiliated with, endorsed by or
> supported by BYD or Google. "BYD", "DiLink" and "Gemini" are trademarks of their respective owners.
> You use it entirely at your own responsibility — see [Safety](#safety).

> Began as a fork of [Assistant](https://github.com/kangrio/Assistant) by [@kangrio](https://github.com/kangrio) — thank you!

| English | العربية (right-to-left) |
| --- | --- |
| ![Home, English](docs/images/home-en.png) | ![Home, Arabic](docs/images/home-ar.png) |
| ![Settings, English](docs/images/settings-en.png) | ![Settings, Arabic](docs/images/settings-ar.png) |

## What it does

- **Natural conversation** with Gemini Live: speak, it answers aloud, and you can talk over it to interrupt.
- **Steering-wheel button** starts and ends a conversation (an accessibility service that watches that one key).
  The car's own voice assistant answers the same button, so one press can start both: turning on the wheel button
  switches it off (except on DiLink 3.0, where the button can report another code), and the setup and *Settings* switch
  it off in one tap (*Settings* turns it back on). Nothing is uninstalled.
- **Start without BYD's switch** (off by default; *Settings → Car*, also offered in the setup): the head unit's
  *Disable background Apps* switch keeps apps from starting by themselves, and every install or update sets it back.
  With this on, the assistant starts after a restart, after an update and each time the car is switched on anyway. It
  adds a second accessibility service that does nothing and a small helper over ADB that waits for the car to be
  switched on. How and why: [background-start.md](docs/byd-internals/background-start.md).
- **Voice channel** (on by default, on cars that have it; *Settings → Voice channel*): the assistant's replies and
  tones play on the car's own voice stream, with a volume of their own, apart from the music. While a conversation
  lasts the music is turned down (by half by default; or the car's own dip, paused, or left alone), and the voice
  follows how loud the cabin is, with a slider to move it up or down. On a car with a driver's headrest speaker the
  voice can come from that speaker only (*Settings → Sound → Speaker*): the car's headrest sound is put on
  Interactive and the assistant speaks on the navigation channel (its volume follows the cabin noise, and the
  navigation volume is put back) while the conversation lasts; the headrest sound goes back as it was after. How and why:
  [voice-channel.md](docs/byd-internals/voice-channel.md).
- **Status banner** on screen shows whether the mic is live, the assistant is thinking, or it is speaking.
- **Tap sound**: every tap in the app ticks with the head unit's own touch sound, like the rest of the car's screens.
- **Navigation** ("take me to …"), **open any installed app** by name, **close an app you installed** ("close
  YouTube": it stops completely; the car's own apps and this one are never closed), and **play / pause / next /
  previous**.
- **Play something in an app**: "play <song> on Spotify", "a video about <topic> on YouTube", or "put on something
  moody" and it picks one. It uses Android's standard play-from-search request, so it works with any installed
  app that supports it; it cannot pick from an app's home screen.
- **Play your own library** (Spotify and YouTube): "play my favorites" starts your Liked Songs (liked videos on
  YouTube), "play music from my playlists" starts your most recent playlist, and "play my <name> playlist" (or
  "my watch later") starts that one.
- **Web search** through Google Search (optional; needs a paid Gemini plan — see below).
- **Vehicle control** (on by default; switch it off in Settings): A/C (power, temperature, fan, air direction,
  air source, ventilation, compressor, auto, defrost), windows (open/close or any position), sunshade,
  trunk, volume, seat heating / ventilation / massage, steering-wheel heating, the cabin light and the fridge, and
  from the cabin and dashcam: ambient light colour and brightness, mirror auto-fold and tilt in reverse, media
  mute, navigation volume and sound staging, and the dashcam ("save this clip", "take a photo", audio on or off).
  **The sunroof is not supported:** for safety reasons the assistant does not operate it.
  The full list, with ids and what is verified, is in
  [vehicle-commands.md](docs/byd-internals/vehicle-commands.md); how the new ones were found is in
  [cabin-and-dashcam.md](docs/byd-internals/cabin-and-dashcam.md).
- **Passenger screen** ("open YouTube on the passenger screen", "close it", "turn the passenger screen off"): opens
  and closes apps on the front-passenger screen, sends it home or back, switches its backlight and sets its
  brightness ("make the passenger screen brighter", "set it to 40 percent"). Same switch as vehicle control. See [passenger-screen.md](docs/byd-internals/passenger-screen.md).
- **Volume** ("what's the volume?", "set the volume to 12", "turn it up a bit"): reads and sets the media volume,
  and relative changes start from the real value. Both run inside the app, so they need neither ADB nor the
  vehicle-control switch; the tools that reach the car's own systems are the ones that need it.
- **Air quality** ("how's the air in the car?"): the car's PM2.5 sensors, inside and outside, with the car's own
  rating. Read-only; same switch as vehicle control.
- **Outside and inside temperature** ("how hot is it outside?", "how warm is it in the car?"): the outside one is read from
  the instrument cluster, the inside one from the A/C's cabin sensor (see
  [cabin-and-dashcam.md](docs/byd-internals/cabin-and-dashcam.md)); same switch as vehicle control.
- **Tyre pressure** ("how are my tyres?"): reads each wheel's pressure, the car's own low/high and leak warnings
  and the temperature, and answers in the unit you ask for. Read-only, but it uses the same switch as vehicle
  control. See [tyres.md](docs/byd-internals/tyres.md).
- **Greeting when you get in** (off by default; *Settings → Assistant → Greet me when I get in*): when the car wakes up,
  you sit in the driver's seat and the driver's door shuts, the assistant says a warm good morning, afternoon or
  evening, tells you the time and the outside temperature, and stops. It asks nothing, and it never speaks unprompted
  for any other reason. It has its own speaker setting (the driver's headrest by default), a button that plays it on
  demand, and with long-term memory on you can tell the assistant how you want to be greeted. It reads the seat and the
  door over ADB, and needs this app's toggle switched **off** on the head unit's auto-start screen, or *Start without
  BYD's switch* on. A driver who arrives late is still greeted, for up to 30 minutes after the car wakes. How and why:
  [driver-presence.md](docs/byd-internals/driver-presence.md).
- **Memory**: *short-term* memory carries the last few exchanges into the next conversation for ten minutes, so a
  follow-up such as "do the same for the passenger" works; *long-term* memory keeps what you ask it to
  remember ("remember that I like the cabin at 21 degrees") or add by hand, and you can read, delete or clear
  the list in Settings. Each can be switched off. It is stored on the device only (see [Privacy](#privacy)).
- **Wait after you stop speaking**: a slider (0.4–1.5 s, 0.8 s by default) for how long the assistant waits in
  silence before it decides you have finished — shorter answers sooner, longer lets you pause mid-sentence.
- **How easily it hears you**: a slider (*Settings → Conversation*, three steps either side of the middle) for how firm
  a sound has to be before the assistant takes it for you speaking, both when it starts listening and when you talk
  over it. For music with singing in the background there are two optional switches, both **off by default**:
  one learns how loud the music and the cabin are just before you speak and sends only what is clearly louder, the
  other tells the assistant that music may be playing and that sung words are not you.
- **English, Arabic, Russian, Polish and Indonesian**: the whole app is translated, including full right-to-left layout for Arabic.
  *App language* (screens and messages) and *Reply language* (what the assistant answers in) are separate settings,
  as are the assistant's voice and, for Arabic, its dialect.

### Experimental features (off by default)

These reach further into the car than the comfort controls, so they are **off until you switch them on** under
*Settings → Car → Experimental features*, each with its own confirmation. They are only offered on
a car whose framework names the feature the way it was confirmed on the development vehicle. Everything about how they work is in [docs/byd-internals](docs/byd-internals/README.md).

- **Exterior speaker**: "tell the person outside I'm coming" makes the assistant's reply come out of the car's
  exterior speaker (nobody in the cabin hears it), and "play a doorbell outside" plays one of nine short effects
  (doorbell, chime, bell, beeps, alarm, horn, whistle, bird, cat). Three volume levels (low, medium, high), set in
  *Settings → Car* or asked for by voice ("say it loudly"). How and why:
  [exterior-speaker.md](docs/byd-internals/exterior-speaker.md).
- **Live microphone broadcast**: hold the microphone button on the steering wheel for a second and what you say in the cabin comes out of the exterior speaker, live, so you can talk to people outside; press the button again to stop (it also stops by itself after 55 seconds). A small card under the status pill shows how loud the voice going out is, and how much feedback there is, over the last four seconds; small choices under it let you pick where the music goes (paused, outside with you, or inside the cabin over the slower route) and how loud the exterior speaker is. It has its own switch under the exterior speaker's, with its own confirmation. How it works and what keeps it from squealing: [exterior-speaker.md](docs/byd-internals/exterior-speaker.md#the-live-microphone-broadcast).
- **Drive modes**: "switch to sand mode" (also snow, mud, mountain, rock, auto, eco, sport, and "exit" to leave an
  off-road mode). The assistant asks the car the way the car's own screen does, then reports the mode the car says
  it is really in — the car decides, and it is refused above 80 km/h. Wade, warp, custom and traction modes are not
  offered. It combines with other requests: "sand mode and play some music". On an older car that has only the
  classic operation mode it offers Eco, Normal, Sport, Snow, Mud and Sand, whichever of them the car has (not tried on a car yet). How and why:
  [drive-modes.md](docs/byd-internals/drive-modes.md).
- **Instrument cluster**: "put YouTube on the instrument cluster", "open the <title> video on YouTube on the
  cluster", "take it off the cluster". The app is shown in the middle of the display behind the steering wheel, where
  BYD's map is shown (the speed and the warning lights stay), an app that is already open is moved there with its
  task, and the gauges come back when the app leaves (taken off, moved to another screen, closed or crashed).
  **Anything shown there is in the driver's view, so use it only while the car is parked.** It turns BYD's
  navigation app on while it works
  (*Keep BYD Maps disabled afterwards* turns it off again). Only tried on one car (a Fangchengbao Leopard 5): it may
  not work on yours, may leave the map showing, or may stop working after a car software update. **Experimental, and
  entirely at your own risk.** How and why: [cluster-screen.md](docs/byd-internals/cluster-screen.md).

## Requirements

- A BYD DiLink head unit (arm64) running Android 10 or newer. Vehicle control was developed and tested on a single
  vehicle and firmware (DiLink 5.1); other models may behave differently. On any car the app looks each control
  up by name in the car's own table of features, uses that car's number for it and offers only what the car has
  ([platforms](docs/byd-internals/platforms.md)). Where each generation stands: **DiLink 5.1** (Android 13) has
  been checked on a car. **DiLink 5.0** (Android 12) is known from one owner's log, from a BYD Song Plus: the assistant,
  apps, navigation, media and tyre pressure work there, but the car's controls (windows, seats, A/C, drive mode) did not
  in its first logs, because that car's software refuses the vehicle helper (it asks for a runtime permission that the ADB
  shell cannot hold). A way round it, calling the car's own service directly, is built; it is not
  confirmed on a DiLink 5.0 car yet ([details](docs/byd-internals/platforms.md#status)). **DiLink 3.0** (Android 10) is known from
  one owner's log, and there that way worked: the car took the window, cabin-light and A/C commands, and the A/C reported its
  new settings. The drive modes and the exterior speaker are not offered on that car, because its software has no names for
  them. **DiLink 4** has not been tried on a car yet.
- A **Gemini API key** from [Google AI Studio](https://aistudio.google.com/).
- An internet connection for the head unit (for example a phone hotspot).
- **ADB debugging** switched on in the head unit. It is used locally, over the loopback interface, to switch the
  steering-wheel service on and to run the helper process that talks to the vehicle services (the vehicle
  permissions are signature-level, so an ordinary app process cannot hold them). If the unit asks to authorise
  debugging, allow it. See [SECURITY.md](SECURITY.md) for what that implies.

## Installing

1. Download the APK from the project's **Releases** page and install it on the head unit (a file manager, or
   `adb install -r --user 0`). Allow installs from unknown sources if asked. Install it for the main user only: a plain
   `adb install` also puts a copy into the car's second Android user (the passenger screen's), which the car then asks
   to allow as a new ADB computer at every boot. If that has happened, remove the copy with
   `adb shell pm uninstall --user 999 com.bydassistantng` (the main user's app is not touched).
2. Open the app and follow the setup: grant the microphone, enter your Gemini API key, and turn on the
   steering-wheel button. You can run it again later from *Settings → App*; what you leave as it is stays.
3. On BYD firmware, open the head unit's **auto-start** screen (Settings → Car → *Open auto-start settings*) and
   switch this app's toggle **off**: the head unit starts the app by itself only when its toggle is off. Without it the
   system can close the app when the car sleeps, which turns the button off. To leave that switch alone, turn on *Start
   without BYD's switch* instead (on the same setup step, or under *Settings → Car*).
4. *Vehicle control* is on by default; switch it off in Settings if you only want to talk. The experimental
   features under *Settings → Car* stay off until you turn them on.

### Updates

The app looks for a newer version on GitHub about every six hours and shows a notice on the home screen (and a quiet
notification) when there is one. *Settings → Updates* shows what is new and installs it when you confirm: the app
downloads the file, checks it is this app, signed by the same key and intact, then installs it and starts again. Do it
while parked, since a conversation in progress ends. *Settings → App* switches between the **Stable**
channel (tested releases) and the **Beta** channel (newest builds first), and turns the automatic check off.

## Privacy

- What you say is streamed to the Gemini API to produce the reply. Nothing is sent anywhere else, and there is
  no analytics or tracking.
- With **Web search** on, the questions you ask are also sent to Google Search.
- The update check asks GitHub for the project's list of releases (nothing about you or the car is sent). Turn it
  off under *Settings → App*.
- With the voice channel's **cabin-noise volume** on, a second microphone listens to the cabin for as long as a
  conversation lasts. The app keeps only the sound level of the last few seconds, in memory: no audio from it is
  recorded, stored or sent.
- The API key is stored encrypted on the device. Logs stay on the device until you choose to share or save one.
  Then what you said and asked for, places, keys, e-mail addresses, phone numbers and network addresses are hidden
  by default (a switch shows the whole log), so you can read exactly what leaves before it does.
- **Memory** is kept on the device (not in a cloud backup). What it holds — the remembered facts and, for ten
  minutes, the last few exchanges — is sent to Gemini as part of the instructions of the next conversation, so
  the assistant can use it. Switch either memory off, or clear it, in Settings.

## Safety

Vehicle control is used entirely **at your own risk**: use it while it is safe to do so and check that the car did
what you asked. Anything that affects driving — engine, gearbox, motor, brakes, driver assistance, radar,
security and power systems — is deliberately not reachable: those commands are excluded from the command list,
never offered to the model, and refused again at dispatch time. Commands confirm their effect by reading the
car's state back, and report honestly when the car did not apply them.

There are exactly **three deliberate exceptions**, all experimental and off by default: the exterior speaker
switch, the drive-mode request and the instrument cluster's map type. Each is outside the command list, and is
used only when the car's framework names it as it was confirmed, and after you switch it on and accept the
warning. See [SECURITY.md](SECURITY.md).

## Web search

Google only allows search grounding on a **paid Gemini plan** (billing enabled on the API key's project). The
setting is off by default; on a free key Google refuses the session, and the app retries without search.

## Documentation

| | |
| --- | --- |
| [docs/byd-internals](docs/byd-internals/README.md) | How the app reaches the car's internals, the ids and values found, the research method, and what did **not** work |
| [docs/roadmap.md](docs/roadmap.md) | What is planned, and the leads that have not been tried on a car yet |
| [docs/architecture.md](docs/architecture.md) | How the app is put together |
| [tools/probes](tools/probes) | The read-only probes used to explore a head unit |
| [CONTRIBUTING.md](CONTRIBUTING.md) | Branches, releases, adding a control, translations |
| [SECURITY.md](SECURITY.md) | What the app can do, what it stores, and how to report a vulnerability |

## Building

Requires JDK 21 and the Android SDK.

```bash
./gradlew assembleDebug          # debug build (installs next to a release build as ".dev")
./gradlew testDebugUnitTest      # unit tests
./gradlew lintRelease            # lint
```

Optional build settings:

- `-Passistant.updateRepo=owner/repo` (or the `ASSISTANT_UPDATE_REPO` environment variable): the GitHub
  repository whose releases the in-app updater checks. Without it the app never checks for updates and hides
  the Updates section. (A debug build never updates itself.)
- A release signing key goes in `app/signing.properties` (not tracked). Never commit keystores or passwords.

## Branches

`main` is development; adding the release notes of the next beta to it (a file in `release-notes/`) publishes a pre-release,
and pushing to `stable` prepares a release, which is published after a last look. See [CONTRIBUTING.md](CONTRIBUTING.md).

## Project layout

| Path | What is there |
| --- | --- |
| `gemini/` | Live API client, the conversation state machine, tool wiring, failure handling |
| `audio/` | Mic and speaker I/O, end-of-speech detection, talk-over (barge-in) detection, the exterior speaker, the voice channel (the voice stream, the music dip and the cabin-noise volume) |
| `vehicle/` | Command registry (`resources/vehicle_commands.json`), safety gate, the helper process, drive modes |
| `memory/` | Short-term and long-term memory and the tools that edit it |
| `service/` | The steering-wheel accessibility service and the status banner |
| `apps/`, `media/`, `navigation/` | The open-app, close-app, media and navigation tools |
| `passenger/` | The passenger screen: its tool, helper command and parsing (apps, backlight, brightness) |
| `cluster/` | Experimental: putting an app on the instrument cluster |
| `res/values`, `res/values-ar`, `res/values-ru`, `res/values-pl`, `res/values-in` | English, Arabic, Russian, Polish and Indonesian strings — a unit test keeps them in step |

## Acknowledgements

BYD Assistant NG began as a fork of **[Assistant](https://github.com/kangrio/Assistant)** by
**[@kangrio](https://github.com/kangrio)**, an Android utility for BYD DiLink head units. Most of it has been rewritten
since — the Gemini Live conversation, vehicle control, memory and the rest are new — but a few foundations still
trace back to it: the local-ADB helper that grants the app its permissions, the way the head unit's auto-start
screen is opened, and the Gradle build setup. Huge thanks to @kangrio for the groundwork, and for sharing it under
the MIT licence. The original licence notice is kept in [NOTICE.md](NOTICE.md).

## License

BYD Assistant NG is free software, licensed under the **GNU General Public License, version 3** ([LICENSE](LICENSE)).
You may use, study, change and share it under those terms; changes you distribute must stay under the same licence.
It comes with no warranty — see [Safety](#safety).
It is based on Assistant by @kangrio, which is MIT-licensed; its notice is in [NOTICE.md](NOTICE.md).
