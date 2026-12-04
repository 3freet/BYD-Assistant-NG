# Contributing to BYD Assistant NG

Thank you for helping. The most valuable contributions are **confirmations from other vehicles**, new
**verified controls**, **translations**, and bug reports with a log. Please read
[docs/byd-internals](docs/byd-internals/README.md) before touching anything that talks to the car.

## Ground rules

- **Safety first.** Anything that affects driving — engine, gearbox, motor, brakes, driver assistance, radar,
  the security system, power — stays unreachable. A command in one of those domains is rejected when the
  registry loads, and a unit test guards it. The only exceptions are the three experimental, opt-in features
  described in [SECURITY.md](SECURITY.md) (the exterior speaker switch, the drive-mode request and the instrument
  cluster's map type); each is one feature id with fixed values, outside the registry, behind the car check and the
  user's own switch. Do not add a fourth without discussing it first.
- **Your own vehicle only.** A control must come from what *you* observed on *your* head unit, using the
  read-only method in [research-method.md](docs/byd-internals/research-method.md). Do not paste ids, tables or
  data taken from other apps, leaked documents or someone else's proprietary files.
- **Parked, and read-back.** Test controls only while parked. A control is only "verified" when the car's state
  was read back and matched; say how you restored what you changed.
- **No personal data.** No API keys, transcripts, logs with what was said, locations, VINs, device serials or
  network addresses in code, issues or screenshots.

## Branches and releases

Two branches:

| Branch | Purpose | What happens |
| --- | --- | --- |
| `main` | Development. Open pull requests against it | Every push runs unit tests and lint ([ci.yml](.github/workflows/ci.yml)); adding the release notes of the next beta also builds that beta (below) |
| `stable` | What has been released | Pushing to it runs the tests and lint, builds and signs the app, and puts the **release** `v<version>` on GitHub as a draft, to be published after a last look ([stable.yml](.github/workflows/stable.yml)) |

**Pre-releases** are built from `main` when the release notes of the next beta are pushed
([beta.yml](.github/workflows/beta.yml)). The notes are a file that is read and approved before anything is published, and
the page of the release is that file, as it is:

1. `tools/new_release_notes.sh beta` writes `release-notes/v<version>-beta.<N>.md` for the next beta, with the commits
   since the previous release as bullets under a comment.
2. Read the lines: keep them, reword them, or drop the ones of little weight (see [release-notes/README.md](release-notes/README.md)).
   Show the result to the maintainer, then delete the comment; the check refuses the file while it is there.
3. Commit the file and push `main`. **Adding that file starts the build.** The workflow first checks the file and the beta
   number and stops within seconds when they are wrong. It then tests, builds, signs and publishes `v<version>-beta.<N>`
   (numbered from the existing tags) with the file as the page and a *Full Changelog* link under it. Nothing is edited on
   GitHub afterwards.

To see a build and its page without publishing, push the file to another branch, or press *Run workflow* for "Build Beta" in
the Actions tab with `dry_run` (it builds and signs the app and shows the page, but keeps no APK to download: only a real build on `main`
does, and it is published anyway). To change the text of a beta that is out, change its file on `main` and run the workflow with
`notes_only` and the tag: the notes go onto the release, nothing is built.

**To release:** test a beta on a vehicle, then:

1. `tools/new_release_notes.sh stable` writes `release-notes/v<version>.md` from the commits since the previous release and
   the notes of the betas. Make it the page of the release (a longer list of what is new, if you want one), show it to the
   maintainer, delete the comment, and push it to `main`.
2. Fast-forward `stable` to the commit you tested:

```bash
git push origin main:stable
```

The workflow ([stable.yml](.github/workflows/stable.yml)) first checks, within seconds, that the notes exist and that **the app
is the one of the newest beta** (nothing under `app/` or in the Gradle files changed since it): a release is the build of what was
tested. It then tests, builds and signs, and puts the release on GitHub as a **draft** with the notes file as its page.
Nobody can see a draft and the app cannot offer it. Look at the page and the APK, then publish it:

```bash
gh release edit v<version> --draft=false --latest
```

A run by hand (*Run workflow* for "Build Stable") can be a `dry_run`, which does everything but create the draft (and keeps no APK to
download: the draft holds it, and nobody can see a draft); in the rare
case of a release with no tested beta, or with changes since it, it can use `allow_changes`.

**What a release holds** is two files, both named after its version, so the name is the same for every build of that version and says
nothing of the day it was built: the APK (`BYDAssistantNG-1.3.0-beta.1.apk`, `BYDAssistantNG-1.3.0.apk`) and the R8 mapping of that
build (`BYDAssistantNG-<version>-mapping.txt.gz`, 3 MB packed, 43 MB as text), which turns an obfuscated crash trace of it back into
readable code:

```bash
gunzip BYDAssistantNG-<version>-mapping.txt.gz
$ANDROID_HOME/cmdline-tools/latest/bin/retrace BYDAssistantNG-<version>-mapping.txt trace.txt
```

A workflow artifact is deleted after 90 days and an asset of a release is not, so the mapping is kept on the release, next to the APK it
belongs to. `tools/stage_release_assets.sh` puts the two files together in both workflows and stops the run, before anything is published,
when the APK is not named after the tag or the mapping is missing. The app's update check only looks for the file that ends in `.apk`.
A debug build keeps its version code and the time it was made in its name, so that the ones lying around on a disk can be told apart.

A version can be published once: raise `appVersionName` in `app/build.gradle.kts` first (`major.minor.patch`, each
0-99), or the workflow stops at once with a message saying so. The Android `versionCode` is computed from the name, so
it always rises with the version and a beta (`1.2.0-beta.3`) always sorts below the release it leads up to
(`1.2.0`). Raise the version **right after** publishing a stable release, before the next beta: the beta workflow
refuses to build a beta of a version that is already released.

### How the app updates itself

The app checks the GitHub releases of the repository it was built for (`-Passistant.updateRepo`) and offers the newest
build on the **channel** the user follows (Settings → Advanced): *Stable* sees only releases, *Beta* sees betas and
releases alike, whichever is newer. It never offers a build that is not newer than the installed one, so switching
channel cannot downgrade.

- The release notes shown under *What's new* are the page of the release, which is the file `release-notes/<tag>.md` of
  that beta or stable release (see above) with the *Full Changelog* link the app leaves out.
- An update is downloaded only from the repository's own release assets, checked against the size and SHA-256 GitHub
  recorded for the file, and checked to be the same package signed by the same key as the installed app, before it is
  handed to the installer.
- It installs over the same loopback ADB connection the vehicle helper uses (`cat apk | pm install -r -S <size>`),
  then starts the app again; without ADB it opens the system installer.
- A local `assembleDebug` build installs as `com.bydassistantng.dev` and does not update itself. To try the whole flow
  without publishing anything, use the debug-only `DebugUpdateReceiver` (see its header comment).

### Signing secrets (maintainers)

The `beta` and `stable` workflows refuse to run without these repository secrets, so a release can never be signed
with the throwaway debug key:

| Secret | Value |
| --- | --- |
| `KEYSTORE_BASE64` | the keystore, base64-encoded (`base64 -i release.jks`) |
| `KEY_ALIAS` | the key's alias |
| `KEY_PASSWORD` | the password (used for both the key and the keystore) |

```bash
keytool -genkeypair -v -storetype PKCS12 -keystore release.jks -alias bydassistant \
        -keyalg RSA -keysize 4096 -validity 10000
```

Keep the keystore somewhere safe and **out of the repository** (`*.jks` is ignored). Losing it means existing
installs can no longer be updated.

## Building and testing

JDK 21 and the Android SDK are required.

```bash
./gradlew testDebugUnitTest lintRelease    # what CI runs
./gradlew installDebug                     # installs as com.bydassistantng.dev, for the main user only (see below)
./gradlew assembleRelease                  # minified (R8) — also test this one on a vehicle
```

Pass `-Passistant.updateRepo=owner/repo` to enable the in-app update check and the project link in *About*.

Install for the main user only (`installDebug` does; by hand, `adb install -r --user 0`). On the car a plain
`adb install` also puts a copy of the app into its second Android user (999, the passenger screen's), whose copy has
an ADB key of its own and makes the car ask "Allow USB debugging?" at every boot. The app does nothing in another user
(`AppUser`), but remove an existing copy with `adb shell pm uninstall --user 999 <package>`; `--user 0` alone does not.

## Experimental car features

The exterior speaker, drive modes and the instrument cluster are in every build. They need the car's framework to
name the feature with the confirmed id (`CarFeatureIds`) and the user's switch in Settings, under Car (`OptInFeatures`
holds the defaults, which are off). The vehicle helper answers `drivemode set <n>`
itself; the model is never offered it as a registry command. Unit tests guard the exact ids and values; keep them
in step with [exterior-speaker.md](docs/byd-internals/exterior-speaker.md) and
[drive-modes.md](docs/byd-internals/drive-modes.md) if you change either.

## Adding a vehicle control

1. **Find it** with the [research method](docs/byd-internals/research-method.md): operate the native control while
   recording, identify the state ids and values, find the matching `…_SET` control (or the A/C property).
2. **Add an entry** to `app/src/main/resources/vehicle_commands.json`:

   | Field | Meaning |
   | --- | --- |
   | `id`, `domain` | e.g. `seat.driver.heating`, `SETTING`. The part before the first dot is the **family** (the function the model calls, here `seat`) and the rest its **setting** (`driver.heating`); keep to the existing families unless there really is a new part of the car. A blocked domain is dropped at load time |
   | `displayName` | A description for the model (long is fine) |
   | `label`, `labelAr`, `labelRu`, `labelPl`, `labelId` | Short names for the status banner, in English, Arabic, Russian, Polish and Indonesian |
   | `deviceType`, `featureId` | The device and the **control** id (generic route), or the A/C `propertyId` and `area` |
   | `stateFeatureId` | The **state** id to read back. Required for anything you can read |
   | `parameter` | `fixedEnum` (`options`) or `range` (`min`, `max`, `unit`) in the units a user speaks |
   | `valueOffset` | Added to the value before it is sent, when the car's signal differs from the screen |
   | `requires` | A state that must hold first, else the command is refused without touching the car |
   | `overrides` | A different control/value for one particular value (massage "off") |
   | `stateTolerance`, `gradual` | For slow movers such as windows |

3. **Add a test** in `VehicleCommandRegistryTest` for anything that is not obvious (ids, values, offsets).
4. **Regenerate the reference:** `python3 tools/gen_command_docs.py`.
5. **Verify on a vehicle** and describe it in the pull request: model, model year, software version, what you
   observed, and how you restored the state.

## Translations

All text is in `app/src/main/res/values/strings.xml`; Arabic (`values-ar`), Russian (`values-ru`), Polish (`values-pl`) and Indonesian (`values-in`, the legacy code Android still uses for Indonesian) are there already.
To add a language:

- add `values-<code>/strings.xml` with the **same keys and placeholders**, and add it to `StringResourcesTest.kt`, which
  checks each translation by name;
- add the command labels to the registry (`label<Code>` in `vehicle_commands.json`, `labelFor` in `VehicleCommand.kt`);
- add it to the app language choices (`AppLanguageChoice`) and to the two lists that show them, in
  `AppLanguageSelector.kt` and `SettingsPanesCar.kt`;
- if the assistant is to speak it, add it to `AssistantLanguage` and the prompt in `ConversationShared.kt`, to
  `AppLanguage.spokenName` (the greeting's language), to the words `AppMatcher.kt` ignores in an app's name (its words
  for "open", "app" and the like) and to `AutoReplyLanguage.kt`, which tells the on-device voice what a reply is
  written in when the reply language is Auto;
- add it where the READMEs list the languages.

Brand names such as the app name are not translated.

The README exists in English ([README.md](README.md)), Arabic ([README.ar.md](README.ar.md)), Russian
([README.ru.md](README.ru.md)) and Polish ([README.pl.md](README.pl.md)); each links to the others at the top. When you
change a feature description in one, change the others too — the translated ones name the settings exactly as the app's
own strings do.

## Code style

Kotlin official style. Comments explain *why* — what was measured, what failed — not what the next line does.
New behaviour needs a unit test where it can have one; the audio and protocol logic is written so that it can.
Keep commits small and the messages plain.

## Reporting problems

Open an issue with: the vehicle model and year, the head-unit software version, the app version (*About*), what
you did and what happened. Do **not** attach the app log without reading it first: it can contain what you said
and where you asked to navigate. Security problems: see [SECURITY.md](SECURITY.md).

## Licence

The project is licensed under the GNU General Public License, version 3 ([LICENSE](LICENSE)). By contributing you agree
that your contribution is licensed the same way.
