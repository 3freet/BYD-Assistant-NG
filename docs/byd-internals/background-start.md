# Starting without BYD's switch

BYD's auto-start screen ("Disable background Apps", opened with `android.intent.action.BYD_APPSTARTMANAGEMENT`) keeps apps
from starting on their own, and every install or update sets an app's switch back to blocking. *Settings → Car → Start
without BYD's switch* (also offered on the setup's auto-start step) is the other way: the app starts although the switch stays
on. It is off unless switched on, and the app asks first.

> The method and the table of timings come from another app of ours, on one vehicle (DiLink 5.1, Android 13).

## How it works

1. **A start-up accessibility service that does nothing** (`SelfStartService`, separate from the wheel button's, so either can
   be on without the other): no events, no window content, not an accessibility tool. Android binds it after a boot and after
   an update, and BYD's switch does not stop that. Bound, it starts a `START_STICKY` foreground service (`StandbyService`).
2. **Switching it on** takes `pm grant <app> android.permission.WRITE_SECURE_SETTINGS` once, over the loopback ADB connection.
   The app then appends its own entry to `enabled_accessibility_services` and sets `accessibility_enabled`; every other entry
   is left as it is, and switching it off takes out only ours. A force-stop removes the entry, and the app puts it back the
   next time it runs. An entry that is listed but not bound is left alone.
3. **The car being switched on.** Each time the car is switched off BYD kills the apps ("quickboot"), and Android does not bind
   the service again afterwards. Processes of the ADB shell are left running, so a small one is started over ADB
   (`PowerWatch`, `app_process` on the app's APK, in a session of its own, named `bydng_watch`). Once a second it reads
   `BODYWORK_POWER_LEVEL` (0 off, 1 to 4 on) from the car's `autoservice`. When the power comes on, or the head unit has
   slept, it looks after 3 s (only while the power reads on), and again at 15 s and 60 s if needed, then asks the app to start
   with `content call --uri content://<app>.selfstart --method start`. The provider (`SelfStartProvider`) answers only the
   shell (uid 2000). A provider rather than a broadcast, because BYD drops broadcasts to apps that are not running.
4. **The battery-saving allowlist** (`dumpsys deviceidle whitelist +<app>`, over ADB). Android 12 and later refuse a
   foreground service started from the background for an app that targets it, and the watch's call starts the app from the
   background (checked: refused without the allowlist, allowed with it). The other app, which targets Android 10, does not
   need this. Switching off takes the app off the list only if the app put it there.
5. **After a force stop.** BYD's app switcher force-stops an app that is swiped away, which also takes its accessibility
   entries out of Android's list, so neither Android nor the next wake would start it again. While the car is on, the watch
   looks every 5 s whether the app's process exists and whether the start-up entry is listed. Gone and unlisted is a force
   stop (the ignition-off kill, a crash and an update leave the entry), and the watch asks the provider again, with
   `--arg force_stop`, up to three times 30 s apart. The app puts its entries back as it starts, and does not take this for
   a wake, so the greeting does not speak again. Switching the option off is respected: it stops the watch, and the provider
   answers only while the option is on. To keep a force stop final, switch the option off. A restart of the head unit ends
   the watch and the app starts it again; an install or update replaces it with the new code.

Once started this way the app does what a wake broadcast makes it do: the wheel button's service is put back and the greeting
is told that the car is on. Announcements within two minutes are one wake, since where BYD's broadcast still arrives it comes
some 20 s after the screens.

The watch writes one line when it starts and one per wake to `/data/local/tmp/bydng_watch.out`.

## Measured on the car (BYD's switch blocking), by the app the method comes from

| Case | Started by | How soon |
| --- | --- | --- |
| Head unit reboot | the accessibility service | about 30 s after boot |
| App update | the accessibility service | |
| Ignition off and on | the shell watch | about 4 to 6.5 s after the screen came on |
| App crash with the service unbound | Android restarting the sticky service | about 1 s |

Not tried there: the car left overnight.
