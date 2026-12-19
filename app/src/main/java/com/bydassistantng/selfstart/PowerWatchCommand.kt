package com.bydassistantng.selfstart

/** The ADB shell commands that start and stop the [PowerWatch] process. Pure text, so they can be checked without a car. */
internal object PowerWatchCommand {
    private const val DIR = "/data/local/tmp"

    /** What the start command prints when a watch of the wanted version runs. */
    const val RUNNING = "watch-running"

    private val WATCH_CLASS = "com.bydassistantng.selfstart.PowerWatch"

    /** The watch's process name (15 characters at most), one per build, so a development and a release watch stay apart. */
    fun name(packageName: String): String = if (packageName.endsWith(".dev")) "bydng_watch_dev" else "bydng_watch"

    /** Where the running watch writes which version it is. */
    fun versionFile(packageName: String): String = "$DIR/${name(packageName)}.version"

    private fun outputFile(packageName: String) = "$DIR/${name(packageName)}.out"

    /**
     * Starts the watch from the installed [apk], unless this [version] of it already runs (an older one is stopped first), in
     * a session of its own so that it outlives the connection that starts it. Prints [RUNNING] when one is running.
     */
    fun start(apk: String, packageName: String, version: String): String {
        val name = name(packageName)
        val versionFile = versionFile(packageName)
        val output = outputFile(packageName)
        return "if [ -n \"\$(pidof $name)\" ] && [ \"\$(cat $versionFile 2>/dev/null)\" = '$version' ]; then echo $RUNNING; exit 0; fi; " +
            "${stop(packageName)}; " +
            "CLASSPATH='$apk' setsid nohup app_process /system/bin --nice-name=$name $WATCH_CLASS $packageName $version " +
            "> $output 2>&1 < /dev/null & " +
            // It writes its version once it is watching; a busy head unit can take some seconds to start it.
            "i=0; while [ \$i -lt 15 ] && [ ! -f $versionFile ]; do sleep 1; i=\$((i+1)); done; " +
            "[ -n \"\$(pidof $name)\" ] && [ -f $versionFile ] && echo $RUNNING; head -n 5 $output"
    }

    fun stop(packageName: String): String =
        "P=\$(pidof ${name(packageName)}); [ -n \"\$P\" ] && kill \$P; rm -f ${versionFile(packageName)}"

    /**
     * Puts the app on the battery-saving allowlist. Android 12 and later refuse to start a foreground service from the
     * background for an app targeting it, and being on this list is one of the ways it allows it.
     */
    fun allowInBackground(packageName: String): String = "dumpsys deviceidle whitelist +$packageName > /dev/null"

    fun stopAllowingInBackground(packageName: String): String = "dumpsys deviceidle whitelist -$packageName > /dev/null"
}
