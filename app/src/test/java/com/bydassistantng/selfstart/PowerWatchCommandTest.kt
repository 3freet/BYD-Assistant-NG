package com.bydassistantng.selfstart

import com.bydassistantng.service.SelfStartService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PowerWatchCommandTest {
    private val apk = "/data/app/~~x==/com.bydassistantng-y==/base.apk"

    @Test
    fun eachBuildHasAWatchOfItsOwnWithANameShortEnough() {
        assertEquals("bydng_watch", PowerWatchCommand.name("com.bydassistantng"))
        assertEquals("bydng_watch_dev", PowerWatchCommand.name("com.bydassistantng.dev"))
        assertTrue(PowerWatchCommand.name("com.bydassistantng.dev").length <= 15)
    }

    @Test
    fun theWatchRunsFromTheInstalledAppInASessionOfItsOwn() {
        val command = PowerWatchCommand.start(apk, "com.bydassistantng", "19.123")
        assertTrue(
            command,
            command.contains(
                "CLASSPATH='$apk' setsid nohup app_process /system/bin --nice-name=bydng_watch " +
                    "${PowerWatch::class.java.name} com.bydassistantng 19.123 ",
            ),
        )
        // A watch of this version that already runs is left alone; any other is stopped before the new one starts.
        assertTrue(command, command.startsWith("if [ -n \"\$(pidof bydng_watch)\" ] && [ \"\$(cat /data/local/tmp/bydng_watch.version 2>/dev/null)\" = '19.123' ]"))
        assertTrue(command, command.indexOf("kill \$P") in 0 until command.indexOf("CLASSPATH="))
        assertTrue(command, command.contains(PowerWatchCommand.RUNNING))
    }

    @Test
    fun stoppingItAlsoForgetsItsVersion() {
        val command = PowerWatchCommand.stop("com.bydassistantng")
        assertTrue(command, command.contains("kill \$P") && command.contains("rm -f /data/local/tmp/bydng_watch.version"))
        assertFalse(command, command.contains("bydng_watch_dev"))
    }

    @Test
    fun onlyTheAdbShellMayAskForAStart() {
        assertTrue(SelfStart.isAllowedCaller(2000))
        listOf(0, 1000, 10123, 1010123).forEach { assertFalse("uid $it", SelfStart.isAllowedCaller(it)) }
    }

    @Test
    fun theListNamesTheServiceTheAppHas() {
        assertEquals(SelfStartService::class.java.name, SelfStart.SERVICE_CLASS)
    }
}
