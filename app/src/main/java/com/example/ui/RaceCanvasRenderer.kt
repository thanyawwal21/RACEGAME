package com.example.ui

import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.engine.RaceSimulation
import com.example.model.CarModel
import com.example.model.ObstacleType
import com.example.model.PickupType
import com.example.model.PropKind
import com.example.model.RacerState
import com.example.model.TimeOfDay
import com.example.model.WeaponType
import com.example.ui.theme.BodyFont
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

class GameSpriteAtlas(context: Context) {
    val skyDay: ImageBitmap = decode(context, R.drawable.img_sky_canyon_day)
    val skyNight: ImageBitmap = decode(context, R.drawable.img_sky_canyon_night)
    val pickupNitro: ImageBitmap = decode(context, R.drawable.spr_pickup_nitro)
    val pickupPyramid: ImageBitmap = decode(context, R.drawable.spr_pickup_pyramid)
    val pickupOrb: ImageBitmap = decode(context, R.drawable.spr_pickup_weapon_orb)

    private val carSprites = HashMap<Int, ImageBitmap>()

    init {
        CarModel.entries.forEach { car ->
            carSprites[car.rearRes] = decode(context, car.rearRes)
            carSprites[car.frontRes] = decode(context, car.frontRes)
            carSprites[car.jumpRes] = decode(context, car.jumpRes)
            carSprites[car.weaponRearRes] = decode(context, car.weaponRearRes)
            carSprites[car.weaponFrontRes] = decode(context, car.weaponFrontRes)
            carSprites[car.weaponJumpRes] = decode(context, car.weaponJumpRes)
        }
    }

    fun carRear(racer: RacerState): ImageBitmap {
        val armed = racer.activeWeapon != null && racer.weaponAmmo > 0
        val res = if (racer.jumpY > 0.25f) {
            if (armed) racer.carModel.weaponJumpRes else racer.carModel.jumpRes
        } else {
            if (armed) racer.carModel.weaponRearRes else racer.carModel.rearRes
        }
        return carSprites[res] ?: carSprites.values.first()
    }

    fun carFront(racer: RacerState): ImageBitmap {
        val armed = racer.activeWeapon != null && racer.weaponAmmo > 0
        val res = if (armed) racer.carModel.weaponFrontRes else racer.carModel.frontRes
        return carSprites[res] ?: carSprites.values.first()
    }

    private fun decode(context: Context, resId: Int): ImageBitmap {
        val bmp = BitmapFactory.decodeResource(context.resources, resId)
        return bmp.asImageBitmap()
    }
}

@Composable
fun rememberGameSpriteAtlas(): GameSpriteAtlas {
    val context = LocalContext.current
    return remember { GameSpriteAtlas(context) }
}

private data class ProjectedRow(
    val segIndex: Int,
    val screenX: Float,
    val screenY: Float,
    val halfWidth: Float,
    val scale: Float
)

@Composable
fun RaceCanvasView(
    simulation: RaceSimulation,
    frameTick: Long,
    atlas: GameSpriteAtlas,
    modifier: Modifier = Modifier
) {
    val textMeasurer = rememberTextMeasurer()

    Canvas(modifier = modifier.fillMaxSize()) {
        // Trigger redraw on each simulation frame
        @Suppress("UNUSED_EXPRESSION")
        frameTick

        renderMainPerspective(
            sim = simulation,
            atlas = atlas,
            textMeasurer = textMeasurer
        )
    }
}

@Composable
fun RearViewMirrorCanvas(
    simulation: RaceSimulation,
    frameTick: Long,
    atlas: GameSpriteAtlas,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.fillMaxSize()) {
        @Suppress("UNUSED_EXPRESSION")
        frameTick

        renderRearMirrorPerspective(
            sim = simulation,
            atlas = atlas
        )
    }
}

private fun DrawScope.renderMainPerspective(
    sim: RaceSimulation,
    atlas: GameSpriteAtlas,
    textMeasurer: TextMeasurer
) {
    val w = size.width
    val h = size.height
    val isNight = sim.timeOfDay == TimeOfDay.NIGHT
    val local = sim.localRacer()
    val camZ = (local.trackZ - 2.3f).coerceAtLeast(0f)
    val baseIdx = floor(camZ).toInt().coerceIn(0, sim.allSegments.lastIndex)
    val baseFrac = camZ - baseIdx
    val baseSeg = sim.allSegments[baseIdx]

    // 1. Parallax Canyon Horizon Sky
    val horizonY = h * 0.43f
    val skyBmp = if (isNight) atlas.skyNight else atlas.skyDay
    val parallaxOffset = ((baseSeg.curve * 45f) % w)
    val skyH = horizonY + h * 0.10f
    drawImage(
        image = skyBmp,
        dstOffset = IntOffset((-parallaxOffset * 0.15f).toInt() - (w * 0.1f).toInt(), 0),
        dstSize = IntSize((w * 1.25f).toInt(), skyH.toInt().coerceAtLeast(1))
    )

    // Ground fill below horizon
    drawRect(
        brush = Brush.verticalGradient(
            colors = if (isNight) {
                listOf(Color(0xFF171E30), Color(0xFF0A0F1B))
            } else {
                listOf(Color(0xFFB3633D), Color(0xFF6B3620))
            },
            startY = horizonY,
            endY = h
        ),
        topLeft = Offset(0f, horizonY),
        size = Size(w, h - horizonY)
    )

    // 2. Project segments forward
    val drawDist = 90
    val camHeight = 2.65f + local.jumpY * 0.35f
    val fovScale = w * 0.72f
    val playerScreenXOffset = local.laneX

    val projected = ArrayList<ProjectedRow>(drawDist)
    var xAcc = -baseSeg.curve * baseFrac
    var dxAcc = 0f

    for (n in 1..drawDist) {
        val segIdx = (baseIdx + n).coerceAtMost(sim.allSegments.lastIndex)
        val seg = sim.allSegments[segIdx]
        val dz = (n - baseFrac).coerceAtLeast(0.45f)
        val scale = (1.15f / dz)
        dxAcc += seg.curve * 0.042f
        xAcc += dxAcc

        val relY = (seg.elevationY - baseSeg.elevationY) * 0.14f - camHeight
        val screenY = horizonY - (relY * scale * h * 0.42f)
        val screenX = w * 0.5f + (xAcc - playerScreenXOffset) * scale * fovScale
        val halfWidth = scale * w * 0.52f

        projected.add(ProjectedRow(segIdx, screenX, screenY, halfWidth, scale))
    }

    // Draw road strips back-to-front with proper hill clipping
    var clipBottomY = h
    val rowClipped = BooleanArray(projected.size)

    for (i in projected.lastIndex downTo 1) {
        val far = projected[i]
        val near = projected[i - 1]
        if (near.screenY <= far.screenY) {
            rowClipped[i] = true
            continue
        }
        val seg = sim.allSegments[near.segIndex]
        val y1 = far.screenY.coerceAtMost(clipBottomY)
        val y2 = near.screenY.coerceAtMost(clipBottomY)
        if (y2 <= horizonY) continue

        val stripeAlt = (near.segIndex / 2) % 2 == 0

        // Canyon terrain or Gorge under bridge
        val terrainColor = when {
            seg.isBridge -> if (isNight) Color(0xFF060912) else Color(0xFF47251A)
            stripeAlt -> if (isNight) Color(0xFF1A2236) else Color(0xFFB56942)
            else -> if (isNight) Color(0xFF141B2D) else Color(0xFFA25A36)
        }
        drawRect(
            color = terrainColor,
            topLeft = Offset(0f, y1),
            size = Size(w, (y2 - y1).coerceAtLeast(1f))
        )

        // Bridge pillars underneath
        if (seg.isBridge && near.segIndex % 8 == 0) {
            val pillarW = near.halfWidth * 0.16f
            drawRect(
                color = if (isNight) Color(0xFF283246) else Color(0xFF6B655E),
                topLeft = Offset(near.screenX - near.halfWidth * 0.72f, y2),
                size = Size(pillarW, (h - y2).coerceAtLeast(0f))
            )
            drawRect(
                color = if (isNight) Color(0xFF283246) else Color(0xFF6B655E),
                topLeft = Offset(near.screenX + near.halfWidth * 0.56f, y2),
                size = Size(pillarW, (h - y2).coerceAtLeast(0f))
            )
        }

        // Rumble curbs
        val curbColor = if (stripeAlt) {
            if (isNight) Color(0xFF00E5FF) else Color(0xFFD93829)
        } else {
            if (isNight) Color(0xFF1E2D45) else Color(0xFFF0EDE6)
        }
        drawQuad(
            x1 = far.screenX, w1 = far.halfWidth * 1.12f, y1 = y1,
            x2 = near.screenX, w2 = near.halfWidth * 1.12f, y2 = y2,
            color = curbColor
        )

        // Asphalt surface
        val asphaltColor = when {
            seg.isArch -> if (isNight) Color(0xFF121722) else Color(0xFF292B32)
            stripeAlt -> if (isNight) Color(0xFF212938) else Color(0xFF42454D)
            else -> if (isNight) Color(0xFF1B2230) else Color(0xFF393C44)
        }
        drawQuad(
            x1 = far.screenX, w1 = far.halfWidth, y1 = y1,
            x2 = near.screenX, w2 = near.halfWidth, y2 = y2,
            color = asphaltColor
        )

        // Double yellow center lines
        val centerLineW1 = (far.halfWidth * 0.022f).coerceAtLeast(1f)
        val centerLineW2 = (near.halfWidth * 0.022f).coerceAtLeast(1f)
        val yellowCol = if (isNight) Color(0xFFFFC107).copy(alpha = 0.85f) else Color(0xFFF6C22E)
        drawQuad(far.screenX - centerLineW1 * 1.8f, centerLineW1, y1, near.screenX - centerLineW2 * 1.8f, centerLineW2, y2, yellowCol)
        drawQuad(far.screenX + centerLineW1 * 1.8f, centerLineW1, y1, near.screenX + centerLineW2 * 1.8f, centerLineW2, y2, yellowCol)

        // Dashed lane dividers
        if (stripeAlt) {
            val dashCol = Color.White.copy(alpha = if (isNight) 0.50f else 0.72f)
            drawQuad(far.screenX - far.halfWidth * 0.5f, centerLineW1, y1, near.screenX - near.halfWidth * 0.5f, centerLineW2, y2, dashCol)
            drawQuad(far.screenX + far.halfWidth * 0.5f, centerLineW1, y1, near.screenX + near.halfWidth * 0.5f, centerLineW2, y2, dashCol)
        }

        // Guardrails (+ glowing neon strip in Night mode)
        val railCol = if (isNight) Color(0xFF00E5FF) else Color(0xFFC5CCD6)
        val railW1 = (far.halfWidth * 0.045f).coerceAtLeast(1.5f)
        val railW2 = (near.halfWidth * 0.045f).coerceAtLeast(1.5f)
        val railH = (near.halfWidth * 0.09f).coerceAtLeast(2f)
        drawQuad(far.screenX - far.halfWidth * 1.15f, railW1, y1 - railH * 0.6f, near.screenX - near.halfWidth * 1.15f, railW2, y2 - railH, railCol)
        drawQuad(far.screenX + far.halfWidth * 1.15f, railW1, y1 - railH * 0.6f, near.screenX + near.halfWidth * 1.15f, railW2, y2 - railH, railCol)

        // Stone Archway / Tunnel span overhead
        if (seg.isArch && near.segIndex % 2 == 0) {
            val archH = near.halfWidth * 0.95f
            val archCol = if (isNight) Color(0xFF2B2026) else Color(0xFF9C5438)
            drawRect(
                color = archCol,
                topLeft = Offset(near.screenX - near.halfWidth * 1.38f, y2 - archH),
                size = Size(near.halfWidth * 0.24f, archH)
            )
            drawRect(
                color = archCol,
                topLeft = Offset(near.screenX + near.halfWidth * 1.14f, y2 - archH),
                size = Size(near.halfWidth * 0.24f, archH)
            )
            drawRect(
                color = archCol,
                topLeft = Offset(near.screenX - near.halfWidth * 1.38f, y2 - archH),
                size = Size(near.halfWidth * 2.76f, archH * 0.26f)
            )
        }
    }

    // 3. Draw roadside scenic props, road entities, cars, projectiles, particles back-to-front
    val timeSec = sim.raceElapsedMs / 1000f

    // Group entities by segment for fast lookup
    val minVisSeg = baseIdx
    val maxVisSeg = (baseIdx + drawDist).coerceAtMost(sim.allSegments.lastIndex)
    val entitiesBySeg = sim.entities
        .filter { it.active && it.segmentIndex in minVisSeg..maxVisSeg }
        .groupBy { it.segmentIndex }

    for (i in projected.lastIndex downTo 0) {
        val row = projected[i]
        val seg = sim.allSegments[row.segIndex]
        val scale = row.scale

        // Roadside rocks, grandstands, drones
        drawScenicProps(row, seg.propLeft, seg.propRight, seg.hasDrone, isNight, timeSec)

        // Road Obstacles & Pickups
        entitiesBySeg[row.segIndex]?.forEach { entity ->
            val ex = row.screenX + entity.laneX * row.halfWidth
            val spritePx = (row.halfWidth * 0.34f).coerceIn(10f, 190f)
            if (entity.isObstacle) {
                drawObstacle(ex, row.screenY, spritePx, entity.obstacleType ?: ObstacleType.RAISED_BUMP, isNight)
            } else {
                val bob = sin(timeSec * 5f + entity.id) * spritePx * 0.10f
                val bmp = when (entity.pickupType) {
                    PickupType.N2O_BOOST -> atlas.pickupNitro
                    PickupType.GROWTH_PYRAMID -> atlas.pickupPyramid
                    PickupType.WEAPON_ORB -> atlas.pickupOrb
                    null -> atlas.pickupNitro
                }
                // Ground glow shadow
                val glowColor = when (entity.pickupType) {
                    PickupType.N2O_BOOST -> Color(0xFF00E5FF)
                    PickupType.GROWTH_PYRAMID -> Color(0xFF00E676)
                    PickupType.WEAPON_ORB -> Color(0xFFB347FF)
                    null -> Color.White
                }
                drawOval(
                    color = glowColor.copy(alpha = 0.35f),
                    topLeft = Offset(ex - spritePx * 0.45f, row.screenY - spritePx * 0.14f),
                    size = Size(spritePx * 0.9f, spritePx * 0.28f)
                )
                drawImage(
                    image = bmp,
                    dstOffset = IntOffset((ex - spritePx * 0.5f).toInt(), (row.screenY - spritePx * 1.05f + bob).toInt()),
                    dstSize = IntSize(spritePx.toInt().coerceAtLeast(2), spritePx.toInt().coerceAtLeast(2))
                )
            }
        }
    }

    // 4. Project & depth-sort Racers + Projectiles + Particles
    val sortedRacers = sim.racers
        .filter { !it.eliminated && it.trackZ >= camZ - 0.5f && it.trackZ <= camZ + drawDist }
        .sortedByDescending { it.trackZ }

    for (racer in sortedRacers) {
        val dz = (racer.trackZ - camZ).coerceAtLeast(0.55f)
        val pRow = sampleRow(projected, baseIdx, racer.trackZ) ?: continue
        val rx = pRow.screenX + racer.laneX * pRow.halfWidth
        val groundY = pRow.screenY
        val baseCarPx = (pRow.halfWidth * 0.54f * racer.sizeScale).coerceIn(18f, 340f)
        val jumpOffsetPx = racer.jumpY * pRow.scale * h * 0.13f
        val carTopY = groundY - baseCarPx * 0.88f - jumpOffsetPx

        // Night headlights beam
        if (isNight) {
            val beamPath = Path().apply {
                moveTo(rx - baseCarPx * 0.28f, groundY - baseCarPx * 0.25f)
                lineTo(rx - baseCarPx * 0.65f, groundY - baseCarPx * 1.45f)
                lineTo(rx + baseCarPx * 0.65f, groundY - baseCarPx * 1.45f)
                lineTo(rx + baseCarPx * 0.28f, groundY - baseCarPx * 0.25f)
                close()
            }
            drawPath(
                path = beamPath,
                brush = Brush.verticalGradient(
                    colors = listOf(Color(0x00FFF59D), Color(0x45FFF59D)),
                    startY = groundY - baseCarPx * 1.45f,
                    endY = groundY
                )
            )
        }

        // Dynamic ground shadow (shrinks slightly as car jumps higher)
        val shadowFactor = (1f - racer.jumpY * 0.11f).coerceIn(0.45f, 1f)
        drawOval(
            color = Color.Black.copy(alpha = 0.52f * shadowFactor),
            topLeft = Offset(rx - baseCarPx * 0.44f * shadowFactor, groundY - baseCarPx * 0.11f),
            size = Size(baseCarPx * 0.88f * shadowFactor, baseCarPx * 0.22f * shadowFactor)
        )

        // Nitro boost aura
        if (racer.boostTimer > 0f) {
            drawCircle(
                color = Color(0xFF00E5FF).copy(alpha = 0.32f),
                radius = baseCarPx * 0.48f,
                center = Offset(rx, groundY - baseCarPx * 0.36f - jumpOffsetPx)
            )
        }
        // Hit / Growth flash ring
        if (racer.hitFlashTimer > 0f) {
            drawCircle(
                color = Color(0xFFFF2E54).copy(alpha = 0.42f),
                radius = baseCarPx * 0.55f,
                center = Offset(rx, groundY - baseCarPx * 0.42f - jumpOffsetPx)
            )
        } else if (racer.growFlashTimer > 0f) {
            drawCircle(
                color = Color(0xFF00E676).copy(alpha = 0.42f),
                radius = baseCarPx * 0.58f,
                center = Offset(rx, groundY - baseCarPx * 0.42f - jumpOffsetPx)
            )
        }

        val carBmp = atlas.carRear(racer)
        val tiltDeg = racer.steerVisual * 6.5f
        withTransform({
            rotate(degrees = tiltDeg, pivot = Offset(rx, carTopY + baseCarPx * 0.5f))
        }) {
            drawImage(
                image = carBmp,
                dstOffset = IntOffset((rx - baseCarPx * 0.5f).toInt(), carTopY.toInt()),
                dstSize = IntSize(baseCarPx.toInt().coerceAtLeast(4), baseCarPx.toInt().coerceAtLeast(4))
            )
        }

        // Duplicate car rule: show small clear player name ONLY when 2+ players picked the same car
        if (racer.carModel in sim.duplicatedCarModels) {
            val tagLayout = textMeasurer.measure(
                text = racer.name,
                style = TextStyle(
                    fontFamily = BodyFont,
                    fontSize = (11f * (baseCarPx / 180f).coerceIn(0.8f, 1.15f)).sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
            )
            val padX = 10f
            val padY = 4f
            val boxW = tagLayout.size.width + padX * 2f
            val boxH = tagLayout.size.height + padY * 2f
            val tagX = rx - boxW * 0.5f
            val tagY = (carTopY - boxH - 6f).coerceAtLeast(8f)
            drawRoundRect(
                color = Color(0xCC0A101E),
                topLeft = Offset(tagX, tagY),
                size = Size(boxW, boxH),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(12f, 12f)
            )
            drawRoundRect(
                color = racer.carModel.accentColor,
                topLeft = Offset(tagX, tagY),
                size = Size(boxW, boxH),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(12f, 12f),
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2f)
            )
            drawText(
                textLayoutResult = tagLayout,
                topLeft = Offset(tagX + padX, tagY + padY)
            )
        }
        @Suppress("UNUSED_VARIABLE")
        val unusedDz = dz
    }

    // 5. Active Projectiles
    for (proj in sim.projectiles) {
        if (!proj.active) continue
        val pRow = sampleRow(projected, baseIdx, proj.trackZ) ?: continue
        val px = pRow.screenX + proj.laneX * pRow.halfWidth
        val py = pRow.screenY - pRow.halfWidth * 0.24f
        val rad = (pRow.halfWidth * 0.085f).coerceIn(4f, 34f)
        drawProjectile(px, py, rad, proj.weaponType)
    }

    // 6. Particles
    for (pt in sim.particles) {
        val pRow = sampleRow(projected, baseIdx, pt.trackZ) ?: continue
        val px = pRow.screenX + pt.laneX * pRow.halfWidth
        val py = pRow.screenY - pt.heightY * pRow.scale * h * 0.14f
        val alpha = (pt.life / pt.maxLife).coerceIn(0f, 1f)
        val r = (pt.size * pRow.scale * 2.4f).coerceIn(2f, 24f)
        drawCircle(color = pt.color.copy(alpha = alpha), radius = r, center = Offset(px, py))
    }
}

private fun DrawScope.renderRearMirrorPerspective(
    sim: RaceSimulation,
    atlas: GameSpriteAtlas
) {
    val w = size.width
    val h = size.height
    val isNight = sim.timeOfDay == TimeOfDay.NIGHT
    val local = sim.localRacer()
    val camZ = local.trackZ

    // Sky strip
    val horizonY = h * 0.36f
    val skyBmp = if (isNight) atlas.skyNight else atlas.skyDay
    drawImage(
        image = skyBmp,
        dstOffset = IntOffset(0, 0),
        dstSize = IntSize(w.toInt().coerceAtLeast(1), (horizonY + 8f).toInt().coerceAtLeast(1))
    )
    drawRect(
        color = if (isNight) Color(0xFF141B2D) else Color(0xFF9C5435),
        topLeft = Offset(0f, horizonY),
        size = Size(w, h - horizonY)
    )

    // Simple rear-looking perspective road
    val drawDist = 55
    val rows = ArrayList<ProjectedRow>(drawDist)
    val baseIdx = floor(camZ).toInt().coerceIn(0, sim.allSegments.lastIndex)
    var xAcc = 0f
    var dxAcc = 0f
    for (n in 1..drawDist) {
        val idx = (baseIdx - n).coerceAtLeast(0)
        val seg = sim.allSegments[idx]
        val scale = 1.1f / n.toFloat()
        dxAcc -= seg.curve * 0.03f
        xAcc += dxAcc
        val screenY = horizonY + (scale * h * 0.62f)
        val screenX = w * 0.5f + (xAcc - local.laneX) * scale * w * 0.55f
        val halfWidth = scale * w * 0.54f
        rows.add(ProjectedRow(idx, screenX, screenY, halfWidth, scale))
    }

    for (i in rows.lastIndex downTo 1) {
        val far = rows[i]
        val near = rows[i - 1]
        if (near.screenY <= far.screenY) continue
        val stripeAlt = (near.segIndex / 2) % 2 == 0
        val roadCol = if (stripeAlt) {
            if (isNight) Color(0xFF232B3B) else Color(0xFF454850)
        } else {
            if (isNight) Color(0xFF1B2230) else Color(0xFF393C44)
        }
        drawQuad(far.screenX, far.halfWidth, far.screenY, near.screenX, near.halfWidth, near.screenY, roadCol)
        val centerCol = Color(0xFFF6C22E)
        drawQuad(far.screenX, (far.halfWidth * 0.03f).coerceAtLeast(1f), far.screenY, near.screenX, (near.halfWidth * 0.03f).coerceAtLeast(1f), near.screenY, centerCol)
    }

    // Draw approaching cars behind player using FRONT sprites!
    val behindRacers = sim.racers
        .filter { !it.eliminated && it.id != local.id && it.trackZ < camZ && it.trackZ > camZ - 65f }
        .sortedBy { it.trackZ }

    for (opp in behindRacers) {
        val dz = (camZ - opp.trackZ).coerceAtLeast(1.2f)
        val scale = (1.1f / dz).coerceIn(0.06f, 0.9f)
        val rx = w * 0.5f + (-opp.laneX + local.laneX) * scale * w * 0.52f
        val groundY = horizonY + scale * h * 0.62f
        val carPx = (scale * w * 0.50f * opp.sizeScale).coerceIn(10f, h * 0.72f)
        val jumpPx = opp.jumpY * scale * h * 0.14f

        if (isNight) {
            drawCircle(
                color = Color(0x88FFF59D),
                radius = carPx * 0.16f,
                center = Offset(rx - carPx * 0.22f, groundY - carPx * 0.35f - jumpPx)
            )
            drawCircle(
                color = Color(0x88FFF59D),
                radius = carPx * 0.16f,
                center = Offset(rx + carPx * 0.22f, groundY - carPx * 0.35f - jumpPx)
            )
        }
        drawImage(
            image = atlas.carFront(opp),
            dstOffset = IntOffset((rx - carPx * 0.5f).toInt(), (groundY - carPx * 0.92f - jumpPx).toInt()),
            dstSize = IntSize(carPx.toInt().coerceAtLeast(4), carPx.toInt().coerceAtLeast(4))
        )
    }

    // Incoming projectiles behind player
    for (proj in sim.projectiles) {
        if (!proj.active) continue
        if (proj.trackZ < camZ && proj.trackZ > camZ - 65f) {
            val dz = (camZ - proj.trackZ).coerceAtLeast(1.2f)
            val scale = (1.1f / dz).coerceIn(0.08f, 0.9f)
            val px = w * 0.5f + (-proj.laneX + local.laneX) * scale * w * 0.52f
            val py = horizonY + scale * h * 0.52f
            drawProjectile(px, py, (scale * 22f).coerceIn(3f, 18f), proj.weaponType)
        }
    }
}

private fun sampleRow(projected: List<ProjectedRow>, baseIdx: Int, targetZ: Float): ProjectedRow? {
    val rel = targetZ - baseIdx
    val idx = floor(rel).toInt() - 1
    if (idx < 0 || idx >= projected.size - 1) return projected.getOrNull(idx.coerceIn(0, projected.lastIndex))
    val frac = (rel - floor(rel)).coerceIn(0f, 1f)
    val a = projected[idx]
    val b = projected[idx + 1]
    return ProjectedRow(
        segIndex = a.segIndex,
        screenX = a.screenX + (b.screenX - a.screenX) * frac,
        screenY = a.screenY + (b.screenY - a.screenY) * frac,
        halfWidth = a.halfWidth + (b.halfWidth - a.halfWidth) * frac,
        scale = a.scale + (b.scale - a.scale) * frac
    )
}

private fun DrawScope.drawQuad(x1: Float, w1: Float, y1: Float, x2: Float, w2: Float, y2: Float, color: Color) {
    val path = Path().apply {
        moveTo(x1 - w1, y1)
        lineTo(x1 + w1, y1)
        lineTo(x2 + w2, y2)
        lineTo(x2 - w2, y2)
        close()
    }
    drawPath(path = path, color = color)
}

private fun DrawScope.drawScenicProps(
    row: ProjectedRow,
    propLeft: PropKind?,
    propRight: PropKind?,
    hasDrone: Boolean,
    isNight: Boolean,
    timeSec: Float
) {
    val rockCol = if (isNight) Color(0xFF221A26) else Color(0xFF9E4E34)
    val rockHi = if (isNight) Color(0xFF33283A) else Color(0xFFC46D4B)
    val propW = row.halfWidth * 0.45f
    val propH = row.halfWidth * 0.65f

    if (propLeft == PropKind.CANYON_ROCK_LEFT) {
        val lx = row.screenX - row.halfWidth * 1.48f
        val path = Path().apply {
            moveTo(lx - propW, row.screenY)
            lineTo(lx - propW * 0.35f, row.screenY - propH)
            lineTo(lx + propW * 0.25f, row.screenY - propH * 0.72f)
            lineTo(lx + propW * 0.5f, row.screenY)
            close()
        }
        drawPath(path, rockCol)
        drawRect(rockHi, Offset(lx - propW * 0.3f, row.screenY - propH * 0.85f), Size(propW * 0.25f, propH * 0.6f))
    } else if (propLeft == PropKind.GRANDSTAND) {
        val lx = row.screenX - row.halfWidth * 1.55f
        drawRect(
            color = if (isNight) Color(0xFF2B3548) else Color(0xFF6B7280),
            topLeft = Offset(lx - propW * 0.6f, row.screenY - propH * 0.6f),
            size = Size(propW * 1.1f, propH * 0.6f)
        )
        drawRect(
            color = if (isNight) Color(0xFF00E5FF) else Color(0xFFFFB800),
            topLeft = Offset(lx - propW * 0.6f, row.screenY - propH * 0.66f),
            size = Size(propW * 1.1f, propH * 0.12f)
        )
    }

    if (propRight == PropKind.CANYON_ROCK_RIGHT) {
        val rx = row.screenX + row.halfWidth * 1.48f
        val path = Path().apply {
            moveTo(rx - propW * 0.5f, row.screenY)
            lineTo(rx - propW * 0.1f, row.screenY - propH * 0.85f)
            lineTo(rx + propW * 0.45f, row.screenY - propH * 1.05f)
            lineTo(rx + propW, row.screenY)
            close()
        }
        drawPath(path, rockCol)
    } else if (propRight == PropKind.GRANDSTAND) {
        val rx = row.screenX + row.halfWidth * 1.55f
        drawRect(
            color = if (isNight) Color(0xFF2B3548) else Color(0xFF6B7280),
            topLeft = Offset(rx - propW * 0.5f, row.screenY - propH * 0.6f),
            size = Size(propW * 1.1f, propH * 0.6f)
        )
        drawRect(
            color = if (isNight) Color(0xFF00E5FF) else Color(0xFFFFB800),
            topLeft = Offset(rx - propW * 0.5f, row.screenY - propH * 0.66f),
            size = Size(propW * 1.1f, propH * 0.12f)
        )
    }

    if (hasDrone && row.scale < 0.3f) {
        val bob = sin(timeSec * 3.5f + row.segIndex) * row.halfWidth * 0.08f
        val dx = row.screenX + row.halfWidth * 0.95f
        val dy = row.screenY - row.halfWidth * 0.85f + bob
        val dw = (row.halfWidth * 0.16f).coerceAtLeast(6f)
        drawOval(Color(0xFFCBD5E1), Offset(dx - dw * 0.5f, dy - dw * 0.25f), Size(dw, dw * 0.5f))
        drawCircle(if (isNight) Color(0xFF00E676) else Color(0xFFFF385C), radius = (dw * 0.18f).coerceAtLeast(2f), center = Offset(dx, dy))
    }
}

private fun DrawScope.drawObstacle(
    cx: Float,
    groundY: Float,
    sizePx: Float,
    type: ObstacleType,
    isNight: Boolean
) {
    when (type) {
        ObstacleType.POTHOLE -> {
            // Cracked dark sinkhole with orange safety rim
            drawOval(
                color = Color(0xFF5D4037),
                topLeft = Offset(cx - sizePx * 0.58f, groundY - sizePx * 0.20f),
                size = Size(sizePx * 1.16f, sizePx * 0.34f)
            )
            drawOval(
                color = Color(0xFF0B0E14),
                topLeft = Offset(cx - sizePx * 0.46f, groundY - sizePx * 0.15f),
                size = Size(sizePx * 0.92f, sizePx * 0.24f)
            )
            // Small warning cone beside pothole
            val coneW = sizePx * 0.22f
            val coneH = sizePx * 0.34f
            val conePath = Path().apply {
                moveTo(cx + sizePx * 0.44f, groundY - coneH)
                lineTo(cx + sizePx * 0.44f - coneW * 0.5f, groundY)
                lineTo(cx + sizePx * 0.44f + coneW * 0.5f, groundY)
                close()
            }
            drawPath(conePath, Color(0xFFFF6D00))
        }
        ObstacleType.RAISED_BUMP -> {
            // Angled ramp / speed bump with hazard chevrons
            drawOval(
                color = Color.Black.copy(alpha = 0.45f),
                topLeft = Offset(cx - sizePx * 0.55f, groundY - sizePx * 0.08f),
                size = Size(sizePx * 1.1f, sizePx * 0.16f)
            )
            val rampPath = Path().apply {
                moveTo(cx - sizePx * 0.52f, groundY)
                lineTo(cx - sizePx * 0.40f, groundY - sizePx * 0.26f)
                lineTo(cx + sizePx * 0.40f, groundY - sizePx * 0.26f)
                lineTo(cx + sizePx * 0.52f, groundY)
                close()
            }
            drawPath(rampPath, Color(0xFFFFB800))
            drawRect(
                color = Color(0xFF1A1E26),
                topLeft = Offset(cx - sizePx * 0.24f, groundY - sizePx * 0.23f),
                size = Size(sizePx * 0.48f, sizePx * 0.10f)
            )
        }
        ObstacleType.ROAD_BARRIER -> {
            // Construction hazard barrier with legs and flashing top beacons
            val bw = sizePx * 1.05f
            val bh = sizePx * 0.52f
            drawRect(
                color = Color(0xFF374151),
                topLeft = Offset(cx - bw * 0.44f, groundY - bh),
                size = Size(bw * 0.10f, bh)
            )
            drawRect(
                color = Color(0xFF374151),
                topLeft = Offset(cx + bw * 0.34f, groundY - bh),
                size = Size(bw * 0.10f, bh)
            )
            drawRect(
                color = Color(0xFFFFB800),
                topLeft = Offset(cx - bw * 0.5f, groundY - bh * 0.92f),
                size = Size(bw, bh * 0.48f)
            )
            // Hazard stripes
            drawRect(
                color = Color(0xFF111827),
                topLeft = Offset(cx - bw * 0.32f, groundY - bh * 0.92f),
                size = Size(bw * 0.18f, bh * 0.48f)
            )
            drawRect(
                color = Color(0xFF111827),
                topLeft = Offset(cx + bw * 0.12f, groundY - bh * 0.92f),
                size = Size(bw * 0.18f, bh * 0.48f)
            )
            // Glowing warning beacons
            val beaconCol = if (isNight) Color(0xFFFF5722) else Color(0xFFFF9800)
            drawCircle(beaconCol, radius = (sizePx * 0.09f).coerceAtLeast(3f), center = Offset(cx - bw * 0.38f, groundY - bh))
            drawCircle(beaconCol, radius = (sizePx * 0.09f).coerceAtLeast(3f), center = Offset(cx + bw * 0.38f, groundY - bh))
        }
    }
}

private fun DrawScope.drawProjectile(cx: Float, cy: Float, radius: Float, weapon: WeaponType) {
    when (weapon) {
        WeaponType.CROSSBOW_ARROW -> {
            drawCircle(Color(0x66FFD54F), radius = radius * 1.4f, center = Offset(cx, cy))
            val path = Path().apply {
                moveTo(cx, cy - radius * 1.2f)
                lineTo(cx - radius * 0.65f, cy + radius * 0.8f)
                lineTo(cx + radius * 0.65f, cy + radius * 0.8f)
                close()
            }
            drawPath(path, Color(0xFFFFD54F))
        }
        WeaponType.SHADOW_CANNON -> {
            drawCircle(Color(0x997C4DFF), radius = radius * 1.45f, center = Offset(cx, cy))
            drawCircle(Color(0xFF140D24), radius = radius * 0.9f, center = Offset(cx, cy))
            drawCircle(Color(0xFFE0B0FF), radius = radius * 0.35f, center = Offset(cx, cy))
        }
        WeaponType.ELECTRIC_BOLT -> {
            drawCircle(Color(0x8800E5FF), radius = radius * 1.6f, center = Offset(cx, cy))
            drawCircle(Color.White, radius = radius * 0.7f, center = Offset(cx, cy))
        }
        WeaponType.FLAME_BLAST -> {
            drawCircle(Color(0xAAFF5722), radius = radius * 1.6f, center = Offset(cx, cy))
            drawCircle(Color(0xFFFFEB3B), radius = radius * 0.78f, center = Offset(cx, cy))
        }
    }
}
