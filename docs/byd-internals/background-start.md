# Starting without BYD's switch

BYD's auto-start screen ("Disable background Apps", opened with `android.intent.action.BYD_APPSTARTMANAGEMENT`) keeps apps
from starting on their own, and every install or update sets an app's switch back to blocking. *Settings → Car → Start
without BYD's switch* (also offered on the setup's auto-start step) is the other way: the app starts although the switch stays
on. It is off unless switched on, and the app asks first.

> The method and the first table of timings come from another app of ours, on one vehicle (DiLink 5.1, Android 13). What
> has been checked for this app, on the same model, is listed at the end.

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
5. The watch asks only while the start-up service is listed, so switching it off and a force-stop are respected. A restart of
   the head unit ends the watch and the app starts it again; an install or update replaces it with the new code.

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

## Checked for this app

On a Leopard 5 (DiLink 5.1, Android 13), 18 and 19 December 2026:

| Case | What happened |
| --- | --- |
| Head unit restart (long press) | the start-up service started the app about 35 s after boot, with one greeting |
| Car switched off | BYD stopped the app; the watch ran on and asked for nothing while the car was off |
| Car left overnight | the same watch process was still running 14 hours later and started the app |
| Car switched on, four times | the watch started the app each time, 5 to 7 s before BYD's own boot broadcast reached it; the wheel button came back, and no wake greeted twice |

Whether BYD's switch was set to blocking during these runs cannot be told from the log: an app that is already running gets
the broadcast either way. On an Android 13 simulator with a fake car: an app update, a crash, a force-stop (respected),
switching the option off, and the allowlist (without it Android refuses the standby service).
