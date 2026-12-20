package com.example

import com.example.audio.SoundEngine
import com.example.engine.RaceSimulation
import com.example.engine.TrackGenerator
import com.example.model.CarModel
import com.example.model.LobbyParticipant
import com.example.model.PlayerInputState
import com.example.model.TimeOfDay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RaceSimulationTest {

    @Test
    fun lapGenerationIsLongAndDiffersBetweenLaps() {
        val lap1 = TrackGenerator.generateLap(101L, 1)
        val lap2 = TrackGenerator.generateLap(202L, 2)
        assertEquals(TrackGenerator.SEGMENTS_PER_LAP, lap1.segments.size)
        assertEquals(TrackGenerator.SEGMENTS_PER_LAP, lap2.segments.size)
        assertNotEquals(lap1.segments[150].curve, lap2.segments[150].curve)
        assertTrue(lap1.entities.size > 40)
    }

    @Test
    fun sizeChangesDoNotAffectSpeedAndRespectLimits() {
        val roster = listOf(
            LobbyParticipant(0, "P1", CarModel.GOLDEN_JUMPER, true),
            LobbyParticipant(1, "P2", CarModel.SHADOW_07, false),
            LobbyParticipant(2, "P3", CarModel.HOPPER_07, false),
            LobbyParticipant(3, "P4", CarModel.TURBO_08, false)
        )
        val sim = RaceSimulation(roster, 0, 111L, 222L, TimeOfDay.DAY, SoundEngine().apply { muted = true })
        // Skip countdown
        repeat(80) { sim.step(0.05f, PlayerInputState(), emptyMap()) }
        assertTrue(sim.raceStarted)

        val p1 = sim.racers[0]
        val p2 = sim.racers[1]
        p1.sizeLevel = 3
        p2.sizeLevel = -2
        p1.boostTimer = 0f
        p1.slowTimer = 0f
        p2.boostTimer = 0f
        p2.slowTimer = 0f
        val z1Start = p1.trackZ
        val z2Start = p2.trackZ
        sim.step(0.04f, PlayerInputState(), emptyMap())
        val dz1 = p1.trackZ - z1Start
        val dz2 = p2.trackZ - z2Start
        assertEquals(dz1, dz2, 0.01f)
        assertFalse(p1.eliminated)
    }
}
