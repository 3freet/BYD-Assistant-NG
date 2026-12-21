package com.bydassistantng.selfstart

import org.junit.Assert.assertEquals
import org.junit.Test

class StartedByTest {
    @Test
    fun onlyTheForceStopArgumentMakesAForceStopAndAnythingElseIsTheCarComingOn() {
        assertEquals(StartedBy.FORCE_STOP, StartedBy.forArgument("force_stop"))
        assertEquals(StartedBy.CAR_ON, StartedBy.forArgument(null))
        assertEquals(StartedBy.CAR_ON, StartedBy.forArgument(""))
        assertEquals(StartedBy.CAR_ON, StartedBy.forArgument("after a wake"))
    }
}
