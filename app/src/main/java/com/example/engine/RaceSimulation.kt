package com.example.engine

import androidx.compose.ui.graphics.Color
import com.example.audio.SoundEngine
import com.example.model.CarModel
import com.example.model.LobbyParticipant
import com.example.model.ObstacleType
import com.example.model.ParticleEffect
import com.example.model.PickupType
import com.example.model.PlayerInputState
import com.example.model.Projectile
import com.example.model.RacerState
import com.example.model.RoadEntity
import com.example.model.TimeOfDay
import com.example.model.TrackSegment
import com.example.model.WeaponType
import kotlin.math.abs
import kotlin.random.Random

/**
 * Full 60Hz racing physics, jumping, symmetric speed pickups/obstacles,
 * size-changing weapons & growth pyramids, and Newtonian car-to-car collision simulation.
 */
class RaceSimulation(
    participants: List<LobbyParticipant>,
    val localSlotIndex: Int,
    val lap1Seed: Long,
    val lap2Seed: Long,
    val timeOfDay: TimeOfDay,
    private val soundEngine: SoundEngine
) {
    companion object {
        const val BASE_SPEED = 42.0f          // Equal continuous speed for all cars regardless of size
        const val SPEED_DELTA = 0.28f         // Exact symmetric boost/slow ratio (+28% / -28%)
        const val EFFECT_DURATION = 2.0f      // Seconds for boost or slow
        const val STEER_ACCEL = 5.8f
        const val STEER_DAMPING = 7.4f
        const val MAX_LATERAL_V = 1.65f
        const val JUMP_VELOCITY = 15.8f
        const val GRAVITY = 44.0f
        const val PROJECTILE_SPEED = 92.0f
        const val PROJECTILE_HIT_Z = 2.2f
        const val PROJECTILE_HIT_X = 0.20f
        const val TOTAL_TRACK_SEGMENTS = TrackGenerator.SEGMENTS_PER_LAP * TrackGenerator.TOTAL_LAPS
    }

    private val lap1 = TrackGenerator.generateLap(lap1Seed, lapNumber = 1)
    private val lap2 = TrackGenerator.generateLap(lap2Seed, lapNumber = 2)

    val allSegments: List<TrackSegment> = buildList(TOTAL_TRACK_SEGMENTS) {
        addAll(lap1.segments)
        lap2.segments.forEach { seg ->
            add(seg.copy(index = seg.index + TrackGenerator.SEGMENTS_PER_LAP))
        }
    }

    val entities: MutableList<RoadEntity> = buildList {
        addAll(lap1.entities)
        lap2.entities.forEach { e ->
            add(e.copy(segmentIndex = e.segmentIndex + TrackGenerator.SEGMENTS_PER_LAP))
        }
    }.toMutableList()

    val racers: MutableList<RacerState> = participants.mapIndexed { i, p ->
        val startLanes = floatArrayOf(-0.54f, -0.18f, 0.18f, 0.54f)
        RacerState(
            slotIndex = p.slotIndex,
            id = "racer_${p.slotIndex}",
            name = p.name,
            carModel = p.carModel,
            isHuman = p.isHuman,
            isLocalPlayer = (p.slotIndex == localSlotIndex),
            peerId = p.peerId,
            trackZ = 4f + (3 - i) * 0.6f,
            laneX = startLanes[i % 4],
            sizeLevel = 0
        )
    }.toMutableList()

    val projectiles = mutableListOf<Projectile>()
    val particles = mutableListOf<ParticleEffect>()

    var countdownTimer = 3.2f
        private set
    var raceStarted = false
        private set
    var raceElapsedMs = 0L
        private set
    var raceFinished = false
        private set
    var lastAnnouncement: String? = null
        private set
    var announcementTimer = 0f
        private set

    private var nextProjectileId = 1
    private var nextParticleId = 1
    private var finishedCount = 0
    private var lastBeepSecond = 4
    private var localLapNotified = 1
    private val rng = Random(lap1Seed xor lap2Seed)

    // True only when two or more racers share the same car model (per user rule)
    val duplicatedCarModels: Set<CarModel> = racers
        .groupingBy { it.carModel }
        .eachCount()
        .filterValues { it >= 2 }
        .keys

    fun localRacer(): RacerState = racers.firstOrNull { it.isLocalPlayer } ?: racers.first()

    fun rankedRacers(): List<RacerState> = racers.sortedWith(
        compareBy<RacerState> { it.eliminated }
            .thenBy { if (it.finished) it.finishRank else Int.MAX_VALUE }
            .thenByDescending { it.trackZ }
    )

    fun step(dtRaw: Float, localInput: PlayerInputState, remoteInputs: Map<Int, PlayerInputState>) {
        val dt = dtRaw.coerceIn(0.001f, 0.05f)

        if (announcementTimer > 0f) {
            announcementTimer = (announcementTimer - dt).coerceAtLeast(0f)
            if (announcementTimer <= 0f) lastAnnouncement = null
        }

        // Countdown phase
        if (!raceStarted) {
            countdownTimer -= dt
            val sec = kotlin.math.ceil(countdownTimer).toInt().coerceAtLeast(0)
            if (sec in 1..3 && sec < lastBeepSecond) {
                lastBeepSecond = sec
                soundEngine.playCountdownBeep()
            }
            if (countdownTimer <= 0f) {
                raceStarted = true
                soundEngine.playGoSignal()
                announce("انطلق! — GO!")
            }
            return
        }

        if (raceFinished) {
            updateParticles(dt)
            return
        }

        raceElapsedMs += (dt * 1000f).toLong()

        // Respawn pickups slowly if needed? Keep marathon single-pass clean, only tick timers
        for (racer in racers) {
            if (racer.eliminated || racer.finished) continue

            val input = when {
                racer.isLocalPlayer -> localInput
                racer.isHuman -> remoteInputs[racer.slotIndex] ?: PlayerInputState()
                else -> computeAiInput(racer)
            }

            updateRacer(racer, input, dt)
        }

        // Newtonian car-to-car collisions (no shrink, no slow!)
        resolveCarCollisions()

        // Projectiles flight & hits
        updateProjectiles(dt)

        // Particles
        updateParticles(dt)

        // Check if race is complete (all non-eliminated racers finished OR <= 1 survivor left in combat)
        val activeRacers = racers.filter { !it.eliminated }
        val remainingUnfinished = activeRacers.count { !it.finished }
        val local = localRacer()
        if ((local.finished || local.eliminated) && !raceFinished) {
            // Let race finish once local player finishes or is destroyed, OR all active finish
            if (remainingUnfinished == 0 || local.eliminated || activeRacers.size <= 1) {
                concludeRace()
            }
        }
        if (activeRacers.size <= 1 && racers.size > 1) {
            activeRacers.firstOrNull()?.let { survivor ->
                if (!survivor.finished) {
                    finishedCount++
                    survivor.finished = true
                    survivor.finishRank = finishedCount
                    survivor.finishTimeMs = raceElapsedMs
                }
            }
            concludeRace()
        }
    }

    private fun updateRacer(racer: RacerState, input: PlayerInputState, dt: Float) {
        if (racer.boostTimer > 0f) racer.boostTimer = (racer.boostTimer - dt).coerceAtLeast(0f)
        if (racer.slowTimer > 0f) racer.slowTimer = (racer.slowTimer - dt).coerceAtLeast(0f)
        if (racer.fireCooldown > 0f) racer.fireCooldown = (racer.fireCooldown - dt).coerceAtLeast(0f)
        if (racer.hitFlashTimer > 0f) racer.hitFlashTimer = (racer.hitFlashTimer - dt).coerceAtLeast(0f)
        if (racer.growFlashTimer > 0f) racer.growFlashTimer = (racer.growFlashTimer - dt).coerceAtLeast(0f)

        // Equal base speed regardless of car size; only boost/slow alter speed symmetrically
        var speedMult = 1.0f
        if (racer.boostTimer > 0f) speedMult += SPEED_DELTA
        if (racer.slowTimer > 0f) speedMult -= SPEED_DELTA
        val forwardSpeed = BASE_SPEED * speedMult.coerceAtLeast(0.55f)
        val prevZ = racer.trackZ
        racer.trackZ += forwardSpeed * dt

        // Nitro exhaust particles
        if (racer.boostTimer > 0f && rng.nextFloat() < 0.65f) {
            spawnParticles(racer.trackZ - 0.5f, racer.laneX, racer.jumpY + 0.15f, Color(0xFF00E5FF), 2, 0.32f)
        }

        // Lateral steering
        val steerDir = (if (input.steerRight) 1f else 0f) - (if (input.steerLeft) 1f else 0f)
        if (steerDir != 0f) {
            racer.lateralVx += steerDir * STEER_ACCEL * dt
        } else {
            racer.lateralVx -= racer.lateralVx * (STEER_DAMPING * dt).coerceAtMost(1f)
        }
        racer.lateralVx = racer.lateralVx.coerceIn(-MAX_LATERAL_V, MAX_LATERAL_V)
        racer.laneX += racer.lateralVx * dt
        racer.steerVisual = (racer.lateralVx / MAX_LATERAL_V).coerceIn(-1f, 1f)

        // Road guardrail bounce
        if (racer.laneX < -0.82f) {
            racer.laneX = -0.82f
            racer.lateralVx = abs(racer.lateralVx) * 0.35f
        } else if (racer.laneX > 0.82f) {
            racer.laneX = 0.82f
            racer.lateralVx = -abs(racer.lateralVx) * 0.35f
        }

        // Jump physics
        if (input.jumpPressed && racer.jumpY <= 0.01f) {
            racer.jumpVy = JUMP_VELOCITY
            if (racer.isLocalPlayer) soundEngine.playJump()
            spawnParticles(racer.trackZ, racer.laneX, 0.05f, Color(0xFFFFD54F), 5, 0.28f)
        }
        if (racer.jumpY > 0f || racer.jumpVy > 0f) {
            racer.jumpY += racer.jumpVy * dt
            racer.jumpVy -= GRAVITY * dt
            if (racer.jumpY <= 0f) {
                racer.jumpY = 0f
                racer.jumpVy = 0f
            }
        }

        // Firing weapon strictly straight Forward (+1) or Backward (-1) with zero angle
        if (racer.activeWeapon != null && racer.weaponAmmo > 0 && racer.fireCooldown <= 0f) {
            val fireDir = when {
                input.fireForwardPressed -> 1
                input.fireBackwardPressed -> -1
                else -> 0
            }
            if (fireDir != 0) {
                val weapon = racer.activeWeapon!!
                projectiles.add(
                    Projectile(
                        id = nextProjectileId++,
                        ownerId = racer.id,
                        weaponType = weapon,
                        trackZ = racer.trackZ + fireDir * 2.1f,
                        laneX = racer.laneX,
                        direction = fireDir
                    )
                )
                racer.weaponAmmo--
                racer.fireCooldown = 0.32f
                if (racer.weaponAmmo <= 0) racer.activeWeapon = null
                if (racer.isLocalPlayer || abs(racer.trackZ - localRacer().trackZ) < 45f) {
                    soundEngine.playWeaponFire(weapon)
                }
            }
        }

        // Road entity collisions (obstacles & pickups)
        checkRoadEntities(racer, prevZ)

        // Lap 2 announcement for local player
        if (racer.isLocalPlayer && localLapNotified == 1 && racer.trackZ >= TrackGenerator.SEGMENTS_PER_LAP) {
            localLapNotified = 2
            soundEngine.playLapFanfare()
            announce("اللفة الأخيرة! مسار متجدد عشوائياً!")
        }

        // Finish line check
        if (racer.trackZ >= TOTAL_TRACK_SEGMENTS && !racer.finished) {
            finishedCount++
            racer.finished = true
            racer.finishRank = finishedCount
            racer.finishTimeMs = raceElapsedMs
            if (racer.isLocalPlayer) {
                soundEngine.playLapFanfare()
                announce("خط النهاية! المركز #$finishedCount")
            }
        }
    }

    private fun checkRoadEntities(racer: RacerState, prevZ: Float) {
        val minZ = minOf(prevZ, racer.trackZ) - 0.8f
        val maxZ = maxOf(prevZ, racer.trackZ) + 0.8f
        val hitHalfWidth = 0.16f + (racer.sizeScale - 1f) * 0.04f

        for (e in entities) {
            if (!e.active) continue
            val ez = e.segmentIndex.toFloat()
            if (ez < minZ || ez > maxZ) continue
            if (abs(e.laneX - racer.laneX) > hitHalfWidth) continue

            if (e.isObstacle) {
                val clearanceNeeded = when (e.obstacleType) {
                    ObstacleType.POTHOLE -> 0.55f
                    ObstacleType.RAISED_BUMP -> 0.72f
                    ObstacleType.ROAD_BARRIER -> 1.15f
                    null -> 0.7f
                }
                if (racer.jumpY >= clearanceNeeded) {
                    // Clean jump clear!
                    continue
                }
                e.active = false
                racer.slowTimer = EFFECT_DURATION
                racer.boostTimer = 0f
                racer.hitFlashTimer = 0.35f
                if (racer.isLocalPlayer) {
                    soundEngine.playObstacleHit()
                    announce("عثرة! تباطؤ مؤقت")
                }
                spawnParticles(ez, e.laneX, 0.2f, Color(0xFFFF9800), 10, 0.45f)
            } else {
                e.active = false
                when (e.pickupType) {
                    PickupType.N2O_BOOST -> {
                        racer.boostTimer = EFFECT_DURATION
                        racer.slowTimer = 0f
                        if (racer.isLocalPlayer) {
                            soundEngine.playBoost()
                            announce("دفعة نيترو N₂O!")
                        }
                        spawnParticles(ez, e.laneX, 0.3f, Color(0xFF00E5FF), 12, 0.5f)
                    }
                    PickupType.GROWTH_PYRAMID -> {
                        if (racer.sizeLevel < 3) {
                            racer.sizeLevel = (racer.sizeLevel + 1).coerceAtMost(3)
                        }
                        racer.growFlashTimer = 0.45f
                        if (racer.isLocalPlayer) {
                            soundEngine.playPyramidPickup()
                            announce("هرم النمو! الحجم ${sizeLabel(racer.sizeLevel)}")
                        }
                        spawnParticles(ez, e.laneX, 0.5f, Color(0xFF00E676), 14, 0.55f)
                    }
                    PickupType.WEAPON_ORB -> {
                        val weapons = WeaponType.entries
                        val chosen = weapons[rng.nextInt(weapons.size)]
                        racer.activeWeapon = chosen
                        racer.weaponAmmo = 3
                        if (racer.isLocalPlayer) {
                            soundEngine.playWeaponOrbPickup()
                            announce("سلاح مفاجئ: ${chosen.labelAr}")
                        }
                        spawnParticles(ez, e.laneX, 0.5f, Color(0xFFB347FF), 14, 0.55f)
                    }
                    null -> Unit
                }
            }
        }
    }

    /**
     * Real Newtonian 1D lateral collision physics based on car mass (sizeScale) and lateral momentum.
     * Collisions never shrink cars and never reduce forward racing speed.
     */
    private fun resolveCarCollisions() {
        for (i in 0 until racers.size) {
            val a = racers[i]
            if (a.eliminated || a.finished) continue
            for (j in i + 1 until racers.size) {
                val b = racers[j]
                if (b.eliminated || b.finished) continue

                if (abs(a.trackZ - b.trackZ) < 2.1f && abs(a.jumpY - b.jumpY) < 1.1f) {
                    val minDist = 0.21f * (a.sizeScale + b.sizeScale) * 0.5f
                    val dx = b.laneX - a.laneX
                    if (abs(dx) < minDist) {
                        val nx = if (dx >= 0f) 1f else -1f
                        val overlap = minDist - abs(dx)
                        val m1 = a.physicsMass
                        val m2 = b.physicsMass
                        val invM1 = 1f / m1
                        val invM2 = 1f / m2
                        val invSum = invM1 + invM2

                        // Separate proportional to inverse mass (lighter car yields more)
                        a.laneX = (a.laneX - nx * overlap * (invM1 / invSum)).coerceIn(-0.82f, 0.82f)
                        b.laneX = (b.laneX + nx * overlap * (invM2 / invSum)).coerceIn(-0.82f, 0.82f)

                        // Impulse along contact normal
                        val relVel = (b.lateralVx - a.lateralVx) * nx
                        if (relVel < 0.2f) {
                            val restitution = 0.72f
                            val impulseMag = -(1f + restitution) * (relVel - 0.55f) / invSum
                            a.lateralVx = (a.lateralVx - impulseMag * invM1 * nx).coerceIn(-2.4f, 2.4f)
                            b.lateralVx = (b.lateralVx + impulseMag * invM2 * nx).coerceIn(-2.4f, 2.4f)

                            if (a.isLocalPlayer || b.isLocalPlayer) {
                                soundEngine.playCarCollision()
                            }
                            spawnParticles(
                                (a.trackZ + b.trackZ) * 0.5f,
                                (a.laneX + b.laneX) * 0.5f,
                                0.3f,
                                Color(0xFFFFD54F),
                                6,
                                0.3f
                            )
                        }
                    }
                }
            }
        }
    }

    private fun updateProjectiles(dt: Float) {
        val iterator = projectiles.iterator()
        while (iterator.hasNext()) {
            val p = iterator.next()
            if (!p.active) {
                iterator.remove()
                continue
            }
            p.trackZ += p.direction * PROJECTILE_SPEED * dt
            p.lifeSeconds -= dt
            if (p.lifeSeconds <= 0f || p.trackZ < 0f || p.trackZ > TOTAL_TRACK_SEGMENTS) {
                iterator.remove()
                continue
            }

            // Trail particle
            if (rng.nextFloat() < 0.45f) {
                spawnParticles(p.trackZ, p.laneX, 0.45f, p.weaponType.color, 1, 0.18f)
            }

            // Check hit on any active rival car
            for (target in racers) {
                if (target.id == p.ownerId || target.eliminated || target.finished) continue
                if (abs(target.trackZ - p.trackZ) <= PROJECTILE_HIT_Z &&
                    abs(target.laneX - p.laneX) <= PROJECTILE_HIT_X * target.sizeScale.coerceAtLeast(0.8f) &&
                    target.jumpY < 1.35f
                ) {
                    p.active = false
                    applyWeaponHit(target, p.weaponType)
                    break
                }
            }
        }
    }

    private fun applyWeaponHit(target: RacerState, weaponType: WeaponType) {
        // Every weapon reduces size by exact same step (-1), and 3 hits from medium (0 -> -1 -> -2 -> -3) destroys!
        target.sizeLevel -= 1
        target.hitFlashTimer = 0.5f
        spawnParticles(target.trackZ, target.laneX, 0.5f, weaponType.color, 16, 0.55f)

        if (target.sizeLevel <= -3) {
            target.eliminated = true
            soundEngine.playExplosion()
            spawnParticles(target.trackZ, target.laneX, 0.6f, Color(0xFFFF5722), 34, 0.9f)
            spawnParticles(target.trackZ, target.laneX, 0.7f, Color(0xFFFFD54F), 20, 0.75f)
            announce("تم تدمير ${target.name}!")
        } else {
            if (target.isLocalPlayer || abs(target.trackZ - localRacer().trackZ) < 55f) {
                soundEngine.playShrinkHit()
            }
            if (target.isLocalPlayer) {
                announce("إصابة! تقلص حجمك (${sizeLabel(target.sizeLevel)})")
            }
        }
    }

    private fun computeAiInput(bot: RacerState): PlayerInputState {
        var steerLeft = false
        var steerRight = false
        var jump = false
        var fireFwd = false
        var fireBack = false

        // Scan upcoming entities within next 24 segments
        val upcomingObstacle = entities.firstOrNull { e ->
            e.active && e.isObstacle &&
                e.segmentIndex > bot.trackZ && e.segmentIndex < bot.trackZ + 18f &&
                abs(e.laneX - bot.laneX) < 0.25f
        }
        if (upcomingObstacle != null) {
            if (upcomingObstacle.segmentIndex - bot.trackZ < 7.5f && bot.jumpY <= 0.01f) {
                jump = true
            } else if (upcomingObstacle.laneX > bot.laneX) {
                steerLeft = true
            } else {
                steerRight = true
            }
        } else {
            // Seek nearby beneficial pickup (Pyramid if small, Weapon Orb, or N2O)
            val pickup = entities.firstOrNull { e ->
                e.active && !e.isObstacle &&
                    e.segmentIndex > bot.trackZ + 2f && e.segmentIndex < bot.trackZ + 28f &&
                    abs(e.laneX - bot.laneX) < 0.55f
            }
            if (pickup != null) {
                if (pickup.laneX < bot.laneX - 0.07f) steerLeft = true
                else if (pickup.laneX > bot.laneX + 0.07f) steerRight = true
            }
        }

        // Fire weapon if an opponent is lined up straight ahead or straight behind
        if (bot.activeWeapon != null && bot.weaponAmmo > 0 && bot.fireCooldown <= 0f) {
            for (other in racers) {
                if (other.id == bot.id || other.eliminated || other.finished) continue
                if (abs(other.laneX - bot.laneX) < 0.16f) {
                    val dz = other.trackZ - bot.trackZ
                    if (dz in 4f..65f) {
                        fireFwd = true
                        break
                    } else if (dz in -65f..-4f) {
                        fireBack = true
                        break
                    }
                }
            }
        }

        return PlayerInputState(
            steerLeft = steerLeft,
            steerRight = steerRight,
            jumpPressed = jump,
            fireForwardPressed = fireFwd,
            fireBackwardPressed = fireBack
        )
    }

    private fun spawnParticles(z: Float, x: Float, y: Float, color: Color, count: Int, life: Float) {
        if (particles.size > 160) return
        repeat(count) {
            particles.add(
                ParticleEffect(
                    id = nextParticleId++,
                    trackZ = z + (rng.nextFloat() - 0.5f) * 0.4f,
                    laneX = x + (rng.nextFloat() - 0.5f) * 0.12f,
                    heightY = y,
                    vx = (rng.nextFloat() - 0.5f) * 1.4f,
                    vy = rng.nextFloat() * 4.5f + 1.5f,
                    vz = (rng.nextFloat() - 0.5f) * 8f,
                    color = color,
                    size = rng.nextFloat() * 9f + 5f,
                    life = life,
                    maxLife = life
                )
            )
        }
    }

    private fun updateParticles(dt: Float) {
        val it = particles.iterator()
        while (it.hasNext()) {
            val pt = it.next()
            pt.life -= dt
            if (pt.life <= 0f) {
                it.remove()
                continue
            }
            pt.laneX += pt.vx * dt
            pt.heightY = (pt.heightY + pt.vy * dt).coerceAtLeast(0f)
            pt.vy -= 12f * dt
            pt.trackZ += pt.vz * dt
        }
    }

    private fun concludeRace() {
        raceFinished = true
        // Assign remaining placements by distance
        val remaining = racers.filter { !it.finished }
            .sortedWith(compareBy<RacerState> { it.eliminated }.thenByDescending { it.trackZ })
        for (r in remaining) {
            finishedCount++
            r.finishRank = finishedCount
            r.finishTimeMs = raceElapsedMs
        }
    }

    private fun announce(text: String) {
        lastAnnouncement = text
        announcementTimer = 2.2f
    }

    private fun sizeLabel(level: Int): String = when (level) {
        3 -> "عملاق +3"
        2 -> "كبير +2"
        1 -> "فوق المتوسط +1"
        0 -> "متوسط"
        -1 -> "صغير -1"
        -2 -> "حرج -2!"
        else -> "مدمر"
    }
}
