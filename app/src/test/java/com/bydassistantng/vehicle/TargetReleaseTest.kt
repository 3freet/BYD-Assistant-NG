package com.bydassistantng.vehicle

import java.lang.reflect.InvocationTargetException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** A position target must never be left in the car (issue #8): whatever happens to it, it is cleared afterwards. */
class TargetReleaseTest {
    private val ok = VehicleDispatchResult.Success("HAL returned 0")
    private val no = VehicleDispatchResult.Failure(VehicleDispatchError.INVOCATION_FAILED, "HAL returned error code -1")
    private val writes = ArrayList<Int>()
    private val times = ArrayList<Long>()

    private fun write(answer: (Int) -> VehicleDispatchResult): (Int) -> VehicleDispatchResult = { value ->
        writes += value
        times += System.nanoTime()
        answer(value)
    }

    @Test
    fun theTargetIsClearedAfterTheWaitBydUses() = runBlocking {
        val sent = TargetRelease.writeThenClear(30, 255, write { ok })
        assertEquals(listOf(30, 255), writes)
        assertTrue((times[1] - times[0]) / 1_000_000 >= TargetRelease.AFTER_MS)
        assertEquals(ok, sent.result)
        assertNull(sent.notCleared)
    }

    @Test
    fun aTargetTheCarRefusedIsClearedAllTheSame() = runBlocking {
        val sent = TargetRelease.writeThenClear(30, 255, write { if (it == 255) ok else no })
        assertEquals(listOf(30, 255), writes)
        assertEquals(no, sent.result)
        assertNull(sent.notCleared)
    }

    @Test
    fun aWriteThatThrowsIsClearedAllTheSameAndTheErrorStillComesOut() {
        val boom = IllegalStateException("the car's service died")
        val thrown = assertThrows(IllegalStateException::class.java) {
            runBlocking { TargetRelease.writeThenClear(30, 255, write { if (it == 255) ok else throw boom }) }
        }
        assertEquals(boom, thrown)
        assertEquals(listOf(30, 255), writes)
    }

    @Test
    fun aCommandCutOffWhileItWaitsStillClears() = runBlocking {
        val job = launch { TargetRelease.writeThenClear(30, 255, write { ok }) }
        delay(TargetRelease.AFTER_MS / 3)
        job.cancel()
        job.join()
        assertTrue(job.isCancelled)
        assertEquals(listOf(30, 255), writes)
    }

    @Test
    fun theClearingIsTriedAgainAndAFailureIsSaid() = runBlocking {
        val sent = TargetRelease.writeThenClear(30, 255, write { if (it == 255) no else ok })
        assertEquals(listOf(30, 255, 255, 255), writes)
        assertEquals(ok, sent.result)
        assertTrue(sent.notCleared.orEmpty().contains("-1"))
    }

    @Test
    fun oneBadAnswerToTheClearingIsNotTheLast() {
        var tries = 0
        assertNull(TargetRelease.clear(255, write { if (++tries == 1) throw RuntimeException("busy") else ok }))
        assertEquals(listOf(255, 255), writes)
    }

    @Test
    fun aRefusalOfTheDeviceClassIsPassedOnSoTheOtherWayToTheCarIsTaken() {
        // The way the car says it, wrapped as it arrives from the reflective call.
        val refusal = InvocationTargetException(SecurityException("Neither user 2000 nor current process has android.permission.BYDAUTO_BODYWORK_COMMON."))
        assertThrows(InvocationTargetException::class.java) { TargetRelease.clear(255, write { throw refusal }) }
        assertEquals(listOf(255), writes)
    }

    @Test
    fun aClearedTargetIsOnlyInTheLogAndAFailedClearingReachesTheAssistant() {
        val confirmed = VehicleDispatchResult.Success("under way: now at 100, heading for 70 [native]")
        val cleared = TargetRelease.annotate(confirmed, null) as VehicleDispatchResult.Success
        assertEquals("under way: now at 100, heading for 70 [native] [target cleared]", cleared.note)
        assertEquals(CommandAnswers.forModel("under way: now at 100, heading for 70 [native]"), CommandAnswers.forModel(cleared.note))

        val left = TargetRelease.annotate(confirmed, "no") as VehicleDispatchResult.Success
        assertTrue(left.note!!.endsWith(TargetRelease.NOT_CLEARED_TAG))
        val said = CommandAnswers.forModel(left.note)!!
        assertTrue(said, said.startsWith("On its way") && said.endsWith(CommandAnswers.NOT_CLEARED_NOTE))
        assertFalse(said.contains("["))

        // Without a read-back (the sunroof and the sunshade) the answer is still that it was sent.
        val sunroof = TargetRelease.annotate(ok, null) as VehicleDispatchResult.Success
        assertEquals(CommandAnswers.UNCHECKED_NOTE, CommandAnswers.forModel(sunroof.note))
        // A command the car did not carry out says so as before; a failed clearing is added to what it says.
        assertEquals(no, TargetRelease.annotate(no, null))
        val both = TargetRelease.annotate(no, "no") as VehicleDispatchResult.Failure
        assertTrue(both.detail!!.endsWith(TargetRelease.NOT_CLEARED_TAG))
    }

    @Test
    fun theHelpersCommandCannotBeAControlsId() {
        assertTrue(VehicleCommandRegistry.known.none { it.id == TargetRelease.HELPER_COMMAND })
        assertFalse(Regex("[A-Za-z0-9_.]+").matches(TargetRelease.HELPER_COMMAND))
    }

    @Test
    fun aCancellationThrownByTheWriteComesOutAfterTheClearing() {
        assertThrows(CancellationException::class.java) {
            runBlocking { TargetRelease.writeThenClear(30, 255, write { if (it == 255) ok else throw CancellationException("stop") }) }
        }
        assertEquals(listOf(30, 255), writes)
    }
}
