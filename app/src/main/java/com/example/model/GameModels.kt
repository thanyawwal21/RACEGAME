package com.example.model

import androidx.annotation.DrawableRes
import androidx.compose.ui.graphics.Color
import com.example.R

enum class CarModel(
    val id: String,
    val displayName: String,
    val arabicTag: String,
    val accentColor: Color,
    val signatureWeapon: WeaponType,
    @DrawableRes val rearRes: Int,
    @DrawableRes val frontRes: Int,
    @DrawableRes val jumpRes: Int,
    @DrawableRes val weaponRearRes: Int,
    @DrawableRes val weaponFrontRes: Int,
    @DrawableRes val weaponJumpRes: Int
) {
    GOLDEN_JUMPER(
        id = "golden",
        displayName = "GOLDEN JUMPER",
        arabicTag = "الذهبية القافزة",
        accentColor = Color(0xFFFFB800),
        signatureWeapon = WeaponType.CROSSBOW_ARROW,
        rearRes = R.drawable.spr_car_gold_rear,
        frontRes = R.drawable.spr_car_gold_front,
        jumpRes = R.drawable.spr_car_gold_jump,
        weaponRearRes = R.drawable.spr_car_gold_wpn_rear,
        weaponFrontRes = R.drawable.spr_car_gold_wpn_front,
        weaponJumpRes = R.drawable.spr_car_gold_wpn_jump
    ),
    SHADOW_07(
        id = "black",
        displayName = "SHADOW 07",
        arabicTag = "الظل الأسود 07",
        accentColor = Color(0xFF9EAAC4),
        signatureWeapon = WeaponType.SHADOW_CANNON,
        rearRes = R.drawable.spr_car_black_rear,
        frontRes = R.drawable.spr_car_black_front,
        jumpRes = R.drawable.spr_car_black_jump,
        weaponRearRes = R.drawable.spr_car_black_wpn_rear,
        weaponFrontRes = R.drawable.spr_car_black_wpn_front,
        weaponJumpRes = R.drawable.spr_car_black_wpn_jump
    ),
    HOPPER_07(
        id = "blue",
        displayName = "HOPPER 07",
        arabicTag = "الزرقاء الصاعقة",
        accentColor = Color(0xFF00E5FF),
        signatureWeapon = WeaponType.ELECTRIC_BOLT,
        rearRes = R.drawable.spr_car_blue_rear,
        frontRes = R.drawable.spr_car_blue_front,
        jumpRes = R.drawable.spr_car_blue_jump,
        weaponRearRes = R.drawable.spr_car_blue_wpn_rear,
        weaponFrontRes = R.drawable.spr_car_blue_wpn_front,
        weaponJumpRes = R.drawable.spr_car_blue_wpn_jump
    ),
    TURBO_08(
        id = "red",
        displayName = "TURBO 08",
        arabicTag = "الحمراء النارية 08",
        accentColor = Color(0xFFFF385C),
        signatureWeapon = WeaponType.FLAME_BLAST,
        rearRes = R.drawable.spr_car_red_rear,
        frontRes = R.drawable.spr_car_red_front,
        jumpRes = R.drawable.spr_car_red_jump,
        weaponRearRes = R.drawable.spr_car_red_wpn_rear,
        weaponFrontRes = R.drawable.spr_car_red_wpn_front,
        weaponJumpRes = R.drawable.spr_car_red_wpn_jump
    )
}

enum class WeaponType(val labelAr: String, val color: Color) {
    CROSSBOW_ARROW("سهم ذهبي", Color(0xFFFFD54F)),
    SHADOW_CANNON("مدفع الظلال", Color(0xFFB388FF)),
    ELECTRIC_BOLT("شحنة كهربائية", Color(0xFF00E5FF)),
    FLAME_BLAST("لهب حارق", Color(0xFFFF5722))
}

enum class PlayMode(
    val labelAr: String,
    val subtitleAr: String,
    val humanSlots: Int,
    val aiSlots: Int
) {
    SOLO_3_AI("فردي ضد 3 كمبيوتر", "انطلق فوراً ضد 3 منافسين أذكياء", 1, 3),
    DUO_PEERJS("زوجي (PeerJS) + 2 كمبيوتر", "لاعبان عبر الإنترنت + 2 كمبيوتر", 2, 2),
    TRIO_PEERJS("ثلاثي (PeerJS) + 1 كمبيوتر", "3 لاعبين عبر الإنترنت + 1 كمبيوتر", 3, 1),
    QUAD_PEERJS("رباعي كامل (PeerJS)", "4 لاعبين أصدقاء بدون كمبيوتر", 4, 0)
}

enum class TimeOfDay(val labelAr: String) {
    DAY("نهاري مشمس"),
    NIGHT("ليلي نيون")
}

enum class ObstacleType {
    RAISED_BUMP,
    POTHOLE,
    ROAD_BARRIER
}

enum class PickupType {
    N2O_BOOST,
    GROWTH_PYRAMID,
    WEAPON_ORB
}

enum class PropKind {
    CANYON_ROCK_LEFT,
    CANYON_ROCK_RIGHT,
    GRANDSTAND,
    DRONE,
    ARCH_TUNNEL,
    BRIDGE_PILLAR
}

data class TrackSegment(
    val index: Int,
    val curve: Float,
    val elevationY: Float,
    val isBridge: Boolean,
    val isArch: Boolean,
    val propLeft: PropKind?,
    val propRight: PropKind?,
    val hasDrone: Boolean,
    val shoulderHueShift: Float
)

data class RoadEntity(
    val id: Int,
    val segmentIndex: Int,
    val laneX: Float, // -0.78f .. 0.78f
    val isObstacle: Boolean,
    val obstacleType: ObstacleType? = null,
    val pickupType: PickupType? = null,
    var active: Boolean = true,
    var respawnTimer: Float = 0f
)

data class RacerState(
    val slotIndex: Int,
    val id: String,
    val name: String,
    val carModel: CarModel,
    val isHuman: Boolean,
    val isLocalPlayer: Boolean,
    val peerId: String? = null,
    var trackZ: Float = 0f,       // continuous distance in segment units
    var laneX: Float = 0f,        // -0.82f .. 0.82f
    var lateralVx: Float = 0f,
    var jumpY: Float = 0f,        // height above road
    var jumpVy: Float = 0f,
    var sizeLevel: Int = 0,       // -3 (destroyed), -2..0..+3
    var eliminated: Boolean = false,
    var boostTimer: Float = 0f,
    var slowTimer: Float = 0f,
    var activeWeapon: WeaponType? = null,
    var weaponAmmo: Int = 0,
    var fireCooldown: Float = 0f,
    var hitFlashTimer: Float = 0f,
    var growFlashTimer: Float = 0f,
    var steerVisual: Float = 0f,
    var finished: Boolean = false,
    var finishRank: Int = 0,
    var finishTimeMs: Long = 0L
) {
    val sizeScale: Float
        get() = when (sizeLevel.coerceIn(-3, 3)) {
            -3 -> 0.40f
            -2 -> 0.66f
            -1 -> 0.82f
            0 -> 1.00f
            1 -> 1.20f
            2 -> 1.40f
            else -> 1.60f
        }

    val physicsMass: Float
        get() = when (sizeLevel.coerceIn(-2, 3)) {
            -2 -> 0.55f
            -1 -> 0.78f
            0 -> 1.00f
            1 -> 1.38f
            2 -> 1.85f
            else -> 2.45f
        }
}

data class Projectile(
    val id: Int,
    val ownerId: String,
    val weaponType: WeaponType,
    var trackZ: Float,
    val laneX: Float,
    val direction: Int, // +1 forward, -1 backward (strictly zero angle)
    var lifeSeconds: Float = 2.6f,
    var active: Boolean = true
)

data class ParticleEffect(
    val id: Int,
    var trackZ: Float,
    var laneX: Float,
    var heightY: Float,
    var vx: Float,
    var vy: Float,
    var vz: Float,
    val color: Color,
    var size: Float,
    var life: Float,
    val maxLife: Float
)

data class PlayerInputState(
    val steerLeft: Boolean = false,
    val steerRight: Boolean = false,
    val jumpPressed: Boolean = false,
    val fireForwardPressed: Boolean = false,
    val fireBackwardPressed: Boolean = false
)

data class LobbyParticipant(
    val slotIndex: Int,
    val name: String,
    val carModel: CarModel,
    val isHuman: Boolean,
    val peerId: String? = null,
    val ready: Boolean = true
)

sealed interface PeerStatus {
    data object Idle : PeerStatus
    data object ConnectingSignaling : PeerStatus
    data class Hosting(val hostPeerId: String, val connectedGuests: Int) : PeerStatus
    data class ConnectedToHost(val hostPeerId: String) : PeerStatus
    data class Error(val message: String) : PeerStatus
}
