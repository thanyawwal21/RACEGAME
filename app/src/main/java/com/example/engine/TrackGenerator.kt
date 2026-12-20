package com.example.engine

import com.example.model.ObstacleType
import com.example.model.PickupType
import com.example.model.PropKind
import com.example.model.RoadEntity
import com.example.model.TrackSegment
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/**
 * Generates a long marathon canyon track (1,200 segments per lap, 2 laps = 2,400 segments total).
 * Each lap uses an independent random seed so even Lap 2 reshapes curves, hills, bridges,
 * tunnels, obstacles, and pickups unpredictably on every single play.
 */
object TrackGenerator {
    const val SEGMENTS_PER_LAP = 1200
    const val TOTAL_LAPS = 2

    data class GeneratedLap(
        val seed: Long,
        val segments: List<TrackSegment>,
        val entities: MutableList<RoadEntity>
    )

    fun generateLap(seed: Long, lapNumber: Int): GeneratedLap {
        val rng = Random(seed)
        val segments = ArrayList<TrackSegment>(SEGMENTS_PER_LAP)
        val entities = mutableListOf<RoadEntity>()

        // Build macro zones so the marathon road feels richly varied & cohesive
        val curves = FloatArray(SEGMENTS_PER_LAP)
        val heights = FloatArray(SEGMENTS_PER_LAP)
        val bridges = BooleanArray(SEGMENTS_PER_LAP)
        val arches = BooleanArray(SEGMENTS_PER_LAP)

        var idx = 0
        var currentHeight = 0f
        while (idx < SEGMENTS_PER_LAP) {
            val zoneLen = rng.nextInt(38, 92).coerceAtMost(SEGMENTS_PER_LAP - idx)
            val isStartFinishStraight = idx < 35 || idx > SEGMENTS_PER_LAP - 35
            val targetCurve = if (isStartFinishStraight) 0f else (rng.nextFloat() * 2f - 1f) * 3.8f
            val targetSlope = if (isStartFinishStraight) 0f else (rng.nextFloat() * 2f - 1f) * 1.45f
            val isBridgeZone = !isStartFinishStraight && rng.nextFloat() < 0.24f
            val isArchZone = !isStartFinishStraight && !isBridgeZone && rng.nextFloat() < 0.14f

            val enterLen = (zoneLen / 4).coerceAtLeast(4)
            val exitLen = (zoneLen / 4).coerceAtLeast(4)
            val holdLen = (zoneLen - enterLen - exitLen).coerceAtLeast(1)

            for (step in 0 until zoneLen) {
                val segIdx = idx + step
                val ease = when {
                    step < enterLen -> smoothEase(step.toFloat() / enterLen)
                    step >= enterLen + holdLen -> smoothEase(1f - (step - enterLen - holdLen).toFloat() / exitLen)
                    else -> 1f
                }
                curves[segIdx] = targetCurve * ease
                currentHeight = (currentHeight + targetSlope * ease * 0.55f).coerceIn(-28f, 34f)
                // Gently return elevation toward 0 near lap boundary so Lap 1 -> Lap 2 transition is seamless
                if (segIdx > SEGMENTS_PER_LAP - 60) {
                    val t = (SEGMENTS_PER_LAP - segIdx) / 60f
                    currentHeight *= t
                }
                heights[segIdx] = currentHeight
                bridges[segIdx] = isBridgeZone
                arches[segIdx] = isArchZone && (step in (zoneLen / 2 - 4)..(zoneLen / 2 + 4))
            }
            idx += zoneLen
        }

        // Assemble TrackSegments with rich roadside scenery
        for (i in 0 until SEGMENTS_PER_LAP) {
            val isBridge = bridges[i]
            val isArch = arches[i]
            val propLeft = when {
                isArch -> PropKind.ARCH_TUNNEL
                isBridge && i % 10 == 0 -> PropKind.BRIDGE_PILLAR
                !isBridge && i % 42 == 12 -> PropKind.GRANDSTAND
                !isBridge && i % 5 == 0 -> PropKind.CANYON_ROCK_LEFT
                else -> null
            }
            val propRight = when {
                isBridge && i % 10 == 0 -> PropKind.BRIDGE_PILLAR
                !isBridge && i % 42 == 28 -> PropKind.GRANDSTAND
                !isBridge && i % 5 == 2 -> PropKind.CANYON_ROCK_RIGHT
                else -> null
            }
            val hasDrone = !isArch && (i % 65 == 22)
            segments.add(
                TrackSegment(
                    index = i,
                    curve = curves[i],
                    elevationY = heights[i],
                    isBridge = isBridge,
                    isArch = isArch,
                    propLeft = propLeft,
                    propRight = propRight,
                    hasDrone = hasDrone,
                    shoulderHueShift = sin(i * 0.08f) * 0.1f
                )
            )
        }

        // Populate balanced, well-paced obstacles and pickups along the marathon lap
        var entityId = lapNumber * 10000
        var s = 26 // keep starting grid clear
        val lanes = floatArrayOf(-0.62f, -0.22f, 0.22f, 0.62f)
        while (s < SEGMENTS_PER_LAP - 22) {
            val spacing = rng.nextInt(10, 19)
            s += spacing
            if (s >= SEGMENTS_PER_LAP - 20) break

            val roll = rng.nextFloat()
            when {
                // Speed-reducing obstacles: bumps, potholes, barriers (always leave at least 2 open lanes or jumpable!)
                roll < 0.44f -> {
                    val obsRoll = rng.nextFloat()
                    val obsType = when {
                        obsRoll < 0.38f -> ObstacleType.POTHOLE
                        obsRoll < 0.74f -> ObstacleType.RAISED_BUMP
                        else -> ObstacleType.ROAD_BARRIER
                    }
                    val lane = lanes[rng.nextInt(lanes.size)] + (rng.nextFloat() - 0.5f) * 0.10f
                    entities.add(
                        RoadEntity(
                            id = entityId++,
                            segmentIndex = s,
                            laneX = lane.coerceIn(-0.74f, 0.74f),
                            isObstacle = true,
                            obstacleType = obsType
                        )
                    )
                    // Occasional second obstacle in a non-blocking lane for exciting slaloms
                    if (rng.nextFloat() < 0.36f) {
                        val otherLane = lanes.filter { kotlin.math.abs(it - lane) > 0.38f }.random(rng)
                        val secondType = if (rng.nextBoolean()) ObstacleType.POTHOLE else ObstacleType.RAISED_BUMP
                        entities.add(
                            RoadEntity(
                                id = entityId++,
                                segmentIndex = s + rng.nextInt(0, 2),
                                laneX = otherLane,
                                isObstacle = true,
                                obstacleType = secondType
                            )
                        )
                    }
                }
                // Mystery Weapon Orb
                roll < 0.64f -> {
                    val lane = lanes[rng.nextInt(lanes.size)]
                    entities.add(
                        RoadEntity(
                            id = entityId++,
                            segmentIndex = s,
                            laneX = lane,
                            isObstacle = false,
                            pickupType = PickupType.WEAPON_ORB
                        )
                    )
                }
                // N2O Nitro Speed Boost
                roll < 0.84f -> {
                    val lane = lanes[rng.nextInt(lanes.size)]
                    entities.add(
                        RoadEntity(
                            id = entityId++,
                            segmentIndex = s,
                            laneX = lane,
                            isObstacle = false,
                            pickupType = PickupType.N2O_BOOST
                        )
                    )
                }
                // Growth Crystal Pyramid (+1 size up to +3)
                else -> {
                    val lane = lanes[rng.nextInt(lanes.size)]
                    entities.add(
                        RoadEntity(
                            id = entityId++,
                            segmentIndex = s,
                            laneX = lane,
                            isObstacle = false,
                            pickupType = PickupType.GROWTH_PYRAMID
                        )
                    )
                }
            }
        }

        return GeneratedLap(seed = seed, segments = segments, entities = entities)
    }

    private fun smoothEase(t: Float): Float {
        val c = t.coerceIn(0f, 1f)
        return (0.5f - 0.5f * kotlin.math.cos(c * PI.toFloat()))
    }
}
