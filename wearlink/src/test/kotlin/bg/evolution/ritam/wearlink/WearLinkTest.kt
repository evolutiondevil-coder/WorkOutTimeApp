package bg.evolution.ritam.wearlink

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WearLinkTest {
    @Test fun snapshotRoundTrip() {
        val s = Snapshot(
            activity = "RUN", status = LinkStatus.RUNNING, activeMs = 1_267_400, phase = LinkPhase.WORK,
            phaseLeftMs = 41_700, phaseDurationMs = 60_000, round = 3, rounds = 10, timeEveryMs = 60_000,
            distanceM = 4182.5, paceNow = 296, paceAvg = 303, targetPace = 300, paceZone = LinkPaceZone.ON_TARGET,
            heartRate = 154, jumps = 0, laps = 2, lastLapMs = 290_000,
            speaking = "Четири километра. Време от старта: двадесет минути.",
        )
        assertEquals(s, Snapshot.decode(s.encode()))
    }

    @Test fun unknownVersionIsIgnored() {
        val bytes = Snapshot().encode().also { it[0] = 9 }
        assertNull(Snapshot.decode(bytes))
        assertNull(Snapshot.decode(byteArrayOf(1, 2)))
    }

    @Test fun commands() {
        val all = listOf(Command.Start("ROPE"), Command.Pause, Command.Resume, Command.Lap, Command.Finish, Command.SkipCountdown)
        for (c in all) assertEquals(c, Command.decode(c.encode()))
        assertNull(Command.decode("start:SWIM".toByteArray()))
        assertNull(Command.decode("dance".toByteArray()))
    }

    @Test fun heartRate() {
        assertEquals(154, HeartRateMessage.decode(HeartRateMessage.encode(154)))
        assertNull(HeartRateMessage.decode("0".toByteArray()))
        assertNull(HeartRateMessage.decode("x".toByteArray()))
    }
}
