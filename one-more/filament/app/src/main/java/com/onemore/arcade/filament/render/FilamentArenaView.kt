package com.onemore.arcade.filament.render

import android.content.Context
import android.opengl.Matrix
import android.view.Choreographer
import android.view.Surface
import android.view.SurfaceView
import com.google.android.filament.Camera
import com.google.android.filament.ColorGrading
import com.google.android.filament.Colors
import com.google.android.filament.Engine
import com.google.android.filament.EntityManager
import com.google.android.filament.IndirectLight
import com.google.android.filament.LightManager
import com.google.android.filament.MaterialInstance
import com.google.android.filament.Renderer
import com.google.android.filament.Scene
import com.google.android.filament.Skybox
import com.google.android.filament.SwapChain
import com.google.android.filament.ToneMapper
import com.google.android.filament.TransformManager
import com.google.android.filament.View
import com.google.android.filament.Viewport
import com.google.android.filament.android.UiHelper
import com.google.android.filament.gltfio.AssetLoader
import com.google.android.filament.gltfio.FilamentAsset
import com.google.android.filament.gltfio.FilamentInstance
import com.google.android.filament.gltfio.Gltfio
import com.google.android.filament.gltfio.ResourceLoader
import com.google.android.filament.gltfio.UbershaderProvider
import com.onemore.arcade.filament.core.ActorKind
import com.onemore.arcade.filament.core.ArenaLayout
import com.onemore.arcade.filament.core.ArenaObstacle
import com.onemore.arcade.filament.core.ArsenalCatalog
import com.onemore.arcade.filament.core.BossAttackShape
import com.onemore.arcade.filament.core.Catalog
import com.onemore.arcade.filament.core.RunSimulation
import com.onemore.arcade.filament.core.TerrainHeight
import com.onemore.arcade.filament.core.Vec2
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

data class BeamFx(
    val x1: Float, val y1: Float, val z1: Float,
    val x2: Float, val y2: Float, val z2: Float,
    var age: Float = 0f,
    val life: Float = 0.14f,
    val thickness: Float = 1.0f,
    val r: Float = 1.0f,
    val g: Float = 0.86f,
    val b: Float = 0.44f,
)

data class RingFx(
    val x: Float, val y: Float, val z: Float,
    val maxRadius: Float,
    var age: Float = 0f,
    val life: Float = 0.34f,
    val r: Float = 1.0f,
    val g: Float = 0.72f,
    val b: Float = 0.25f,
)

class FilamentArenaController(
    private val context: Context,
    private val catalog: Catalog,
    private val onFrameStep: (dt: Float, fps: Float) -> Unit,
    private val onFirstFramesOk: () -> Unit = {},
) : Choreographer.FrameCallback {

    companion object {
        @Volatile private var libsLoaded = false
        fun ensureInit() {
            if (!libsLoaded) {
                synchronized(this) {
                    if (!libsLoaded) {
                        com.google.android.filament.Filament.init()
                        Gltfio.init()
                        libsLoaded = true
                    }
                }
            }
        }

        private const val CLIP_IDLE = 0
        private const val CLIP_RUN = 1
        private const val CLIP_RUN_SHOOT = 2
        private const val CLIP_SHOOT = 3
        private const val CLIP_HIT = 4
        private const val CLIP_DEATH = 5
        private const val CLIP_ATTACK = 6
        private const val CLIP_INSPECT = 7
        private const val CLIP_OPEN = 8
        private const val CLIP_SLOT_COUNT = 9

        const val SHOWCASE_HUB = 0
        const val SHOWCASE_ARMORY = 1
        const val SHOWCASE_CASE = 2

        private val HAND_BONE_PRIORITY = arrayOf(
            "Weapon",
            "mixamorig:RightHand",
            "Hand.R",
            "Fist.R",
            "Palm.R",
            "PalmI.R",
            "LowerArm.R",
        )

        private val CLIP_KEYWORDS = arrayOf(
            arrayOf("Idle_Gun_Pointing", "Idle_Gun", "Idle", "idle"),
            arrayOf("Run_Gun", "Running", "Run", "run", "Walking", "Walk", "walk"),
            arrayOf("Run_Shoot", "Run_Gun", "Running", "Run", "run", "Walking"),
            arrayOf("Fire", "Gun_Shoot", "Idle_Shoot", "Shoot", "Idle_Gun_Pointing", "Idle_Gun", "Idle"),
            arrayOf("Hit", "HitRecieve", "HitReact"),
            arrayOf("Fall", "Death", "Dead"),
            arrayOf("Punch", "Kick", "Shoot", "Attack"),
            arrayOf("Inspect", "Idle", "idle"),
            arrayOf("Open", "Attack", "Idle"),
        )
    }

    private data class BiomeTheme(
        val sky: FloatArray,
        val fog: FloatArray,
        val sunColor: FloatArray,
        val sunIntensity: Float,
        val sunDir: FloatArray,
        val rimColor: FloatArray,
        val rimIntensity: Float,
        val bounceColor: FloatArray,
        val bounceIntensity: Float,
        val iblSh: FloatArray,
        val iblIntensity: Float,
        val exposure: Float,
        val contrast: Float,
        val saturation: Float,
        val fogDist: Float,
        val fogDensity: Float,
    )

    private val biomeThemes = arrayOf(
        // 0: Forest Crossing — sunlit golden-hour woodland clearing with warm sun & bright leafy bounce
        BiomeTheme(
            sky = floatArrayOf(0.24f, 0.34f, 0.30f, 1f),
            fog = floatArrayOf(0.32f, 0.40f, 0.34f),
            sunColor = floatArrayOf(1.0f, 0.93f, 0.80f),
            sunIntensity = 148000f,
            sunDir = norm3(0.54f, -0.78f, -0.34f),
            rimColor = floatArrayOf(0.70f, 0.86f, 1.0f),
            rimIntensity = 36000f,
            bounceColor = floatArrayOf(0.52f, 0.64f, 0.44f),
            bounceIntensity = 16000f,
            iblSh = shBands(0.66f, 0.72f, 0.62f, 0.24f, 0.28f, 0.30f),
            iblIntensity = 54000f,
            exposure = 0.50f, contrast = 1.07f, saturation = 1.05f,
            fogDist = 34f, fogDensity = 0.0065f,
        ),
        // 1: City Depot — crisp late-afternoon tactical sunlight + cool steel sky fill
        BiomeTheme(
            sky = floatArrayOf(0.16f, 0.21f, 0.29f, 1f),
            fog = floatArrayOf(0.24f, 0.30f, 0.38f),
            sunColor = floatArrayOf(1.0f, 0.90f, 0.74f),
            sunIntensity = 145000f,
            sunDir = norm3(0.56f, -0.78f, -0.36f),
            rimColor = floatArrayOf(0.48f, 0.78f, 1.0f),
            rimIntensity = 40000f,
            bounceColor = floatArrayOf(0.48f, 0.52f, 0.58f),
            bounceIntensity = 15500f,
            iblSh = shBands(0.58f, 0.66f, 0.76f, 0.26f, 0.24f, 0.22f),
            iblIntensity = 52000f,
            exposure = 0.46f, contrast = 1.09f, saturation = 1.08f,
            fogDist = 33f, fogDensity = 0.0075f,
        ),
        // 2: Solar Desert — bright golden sun + warm sand bounce
        BiomeTheme(
            sky = floatArrayOf(0.34f, 0.26f, 0.18f, 1f),
            fog = floatArrayOf(0.48f, 0.37f, 0.26f),
            sunColor = floatArrayOf(1.0f, 0.90f, 0.68f),
            sunIntensity = 156000f,
            sunDir = norm3(0.50f, -0.84f, -0.32f),
            rimColor = floatArrayOf(1.0f, 0.80f, 0.56f),
            rimIntensity = 36000f,
            bounceColor = floatArrayOf(0.84f, 0.64f, 0.42f),
            bounceIntensity = 18500f,
            iblSh = shBands(0.74f, 0.62f, 0.46f, 0.28f, 0.22f, 0.16f),
            iblIntensity = 52000f,
            exposure = 0.38f, contrast = 1.09f, saturation = 1.12f,
            fogDist = 32f, fogDensity = 0.0085f,
        ),
        // 3: Glacial Shelf — bright arctic blue-white sun + crisp glacial cyan sky
        BiomeTheme(
            sky = floatArrayOf(0.20f, 0.32f, 0.42f, 1f),
            fog = floatArrayOf(0.32f, 0.46f, 0.58f),
            sunColor = floatArrayOf(0.94f, 0.97f, 1.0f),
            sunIntensity = 148000f,
            sunDir = norm3(0.46f, -0.80f, -0.44f),
            rimColor = floatArrayOf(0.46f, 0.86f, 1.0f),
            rimIntensity = 42000f,
            bounceColor = floatArrayOf(0.56f, 0.78f, 0.94f),
            bounceIntensity = 19000f,
            iblSh = shBands(0.62f, 0.76f, 0.88f, 0.22f, 0.32f, 0.40f),
            iblIntensity = 56000f,
            exposure = 0.36f, contrast = 1.08f, saturation = 1.08f,
            fogDist = 30f, fogDensity = 0.0090f,
        ),
        // 4: Volcano Core — warm ember sun + atmospheric obsidian & magma bounce
        BiomeTheme(
            sky = floatArrayOf(0.22f, 0.11f, 0.09f, 1f),
            fog = floatArrayOf(0.32f, 0.16f, 0.12f),
            sunColor = floatArrayOf(1.0f, 0.78f, 0.52f),
            sunIntensity = 142000f,
            sunDir = norm3(0.48f, -0.76f, -0.42f),
            rimColor = floatArrayOf(1.0f, 0.42f, 0.18f),
            rimIntensity = 54000f,
            bounceColor = floatArrayOf(0.95f, 0.34f, 0.14f),
            bounceIntensity = 22000f,
            iblSh = shBands(0.66f, 0.38f, 0.30f, 0.36f, 0.18f, 0.12f),
            iblIntensity = 50000f,
            exposure = 0.44f, contrast = 1.11f, saturation = 1.14f,
            fogDist = 28f, fogDensity = 0.010f,
        ),
    )

    private fun norm3(x: Float, y: Float, z: Float): FloatArray {
        val len = sqrt(x * x + y * y + z * z).coerceAtLeast(0.0001f)
        return floatArrayOf(x / len, y / len, z / len)
    }

    // Properly oriented 3-band SH for Filament Y-up coordinates:
    // L00 (0): ambient, L1-1 (1): Y vertical sky-to-ground gradient, L10 (2): Z, L11 (3): X, L20 (6): zenith contrast
    private fun shBands(r0: Float, g0: Float, b0: Float, r1: Float, g1: Float, b1: Float): FloatArray = floatArrayOf(
        r0, g0, b0,
        r1, g1, b1,
        r1 * 0.22f, g1 * 0.22f, b1 * 0.22f,
        r1 * 0.18f, g1 * 0.18f, b1 * 0.18f,
        0f, 0f, 0f,
        0f, 0f, 0f,
        r1 * 0.14f, g1 * 0.14f, b1 * 0.14f,
        0f, 0f, 0f,
        0f, 0f, 0f,
    )

    private class PooledModel(
        val asset: FilamentAsset,
        val instances: Array<FilamentInstance>,
        val inScene: BooleanArray,
        val instanceMaterials: Array<Array<MaterialInstance>>,
        val hasBaseColor: Array<BooleanArray>,
        val hasEmissive: Array<BooleanArray>,
        val clipIndices: IntArray,
        val clipDurations: FloatArray,
        val hasAnimations: Boolean,
        val handBoneEntities: IntArray,
        var usedThisFrame: Int = 0,
        val castShadows: Boolean,
        val receiveShadows: Boolean,
    )

    private var engine: Engine? = null
    private var renderer: Renderer? = null
    private var scene: Scene? = null
    private var view: View? = null
    private var camera: Camera? = null
    private var cameraEntity: Int = 0
    private var swapChain: SwapChain? = null
    private var uiHelper: UiHelper? = null
    private var materialProvider: UbershaderProvider? = null
    private var assetLoader: AssetLoader? = null
    private var resourceLoader: ResourceLoader? = null

    private var sunLightEntity: Int = 0
    private var rimLightEntity: Int = 0
    private var bounceLightEntity: Int = 0
    private var flashTimer: Float = 0f
    private var flashMaxLife: Float = 0.14f
    private var flashR: Float = 1f
    private var flashG: Float = 0.82f
    private var flashB: Float = 0.42f
    private var dynResEverConfigured: Boolean = false

    private var skybox: Skybox? = null
    private var indirectLight: IndirectLight? = null
    private var colorGrading: ColorGrading? = null

    private val pools = HashMap<String, PooledModel>()
    private val failedModels = HashSet<String>()
    private val styleRgbCache = HashMap<Int, FloatArray>()
    private val heroRgbCache = HashMap<Int, FloatArray>()
    private val hexRgbCache = HashMap<String, FloatArray>()
    private val matTrans = FloatArray(16)
    private val matRot = FloatArray(16)
    private val matOut = FloatArray(16)
    private val tmpHandMat = FloatArray(16)
    private val tmpFloat3 = FloatArray(3)
    private val bounceDir = norm3(0f, 0.90f, 0.34f)

    // Dynamic scene state driven by MainActivity
    @Volatile var simulation: RunSimulation? = null
    @Volatile var activeBiome: Int = 1
    @Volatile var showcaseHeroId: Int = 0
    @Volatile var showcaseWeaponId: Int = 0
    @Volatile var showcaseCaseId: Int = 0
    @Volatile var showcaseMode: Int = SHOWCASE_HUB
    @Volatile var isInCombat: Boolean = false
    @Volatile var qualityTier: Int = 2 // 0=Low, 1=High, 2=Max
    @Volatile var rayTracingEnabled: Boolean = false // Experimental SSCT cone-traced micro-shadows (opt-in in Settings)
    @Volatile var dynamicResEnabled: Boolean = false // Experimental Dynamic Resolution (opt-in in Settings)
    @Volatile var cameraShakeEnabled: Boolean = true // Accessibility toggle (game-feel skill)
    @Volatile var targetFps: Int = 60
    @Volatile var useBlenderArenas: Boolean = true

    // Live 3D Case-Opening animation state
    @Volatile private var caseOpenActive = false
    @Volatile private var caseOpenTime = 0f
    @Volatile private var caseRewardWeaponId = 0
    @Volatile private var caseRewardHex = "#38BDF8"
    @Volatile var lastMuzzleX = 0f
    @Volatile var lastMuzzleY = 1.2f
    @Volatile var lastMuzzleZ = 0f
    @Volatile var hasLiveMuzzle = false

    private var appliedBiome = -1
    private var appliedQuality = -1
    private var appliedRayTracing = false
    private var appliedDynRes = false
    private var appliedInCombat = false
    private var cachedDecorRunId = ""
    private var cachedDecor: List<DecorPlaced> = emptyList()
    private var cachedFoliage: List<FoliagePlaced> = emptyList()
    private var renderedFrames = 0
    private var notifiedBootOk = false
    @Volatile var showcaseDragYaw: Float = 0f

    private data class DecorPlaced(
        val model: String,
        val x: Float,
        val y: Float,
        val z: Float,
        val yaw: Float,
        val scale: Float,
    )

    private data class FoliagePlaced(
        val model: String,
        val x: Float,
        val y: Float,
        val z: Float,
        val yaw: Float,
        val sx: Float,
        val sy: Float,
        val sz: Float,
    )
    private var attachedSurfaceView: SurfaceView? = null
    private var choreographerRunning = false
    private var lastFrameNanos = 0L
    private var fpsSmooth = 60f
    private var camX = 0f
    private var camZ = 0f
    private var camInit = false
    private var shakeAmp = 0f // trauma in [0..1], rendered as trauma^2 with summed sines (game-feel)
    private var shakeClock = 0f
    private var hitStopTimer = 0f
    private var heroPopTimer = 0f
    private var showcaseTime = 0f
    private var animTime = 0f
    private var deathAnimTime = 0f
    private var lastPlayerX = 0f
    private var lastPlayerZ = 0f
    private var playerPosInit = false
    private var hurtAnimTimer = 0f
    private var shotAnimTimer = 0f
    private var visualYaw = 0f
    private var vehYaw = 0f
    private var lastEchoX = 0f
    private var lastEchoZ = 0f
    private var echoPosInit = false
    private var echoYaw = 0f
    private var aimYaw = 0f
    private var aimOverrideTimer = 0f

    private data class DecorProp(
        val model: String,
        val x: Float,
        val z: Float,
        val yaw: Float,
        val scale: Float,
    )

    private val biomeDecor: Array<List<DecorProp>> = Array(5) { b -> generateBiomeDecor(b) }

    private fun generateBiomeDecor(biome: Int): List<DecorProp> {
        val list = ArrayList<DecorProp>()
        val rng = java.util.Random(4099L + biome * 7919L)
        val bnd = catalog.bounds.coerceAtLeast(72f)
        // Outer perimeter ring framing the expanded 224x224m arena boundary
        val perimCount = if (biome == 0) 144 else 68
        for (i in 0 until perimCount) {
            val side = i % 4
            val t = ((i / 4).toFloat() / (perimCount / 4).coerceAtLeast(1)) * 2f - 1f
            val jitter = (rng.nextFloat() - 0.5f) * 5.0f
            val edge = (bnd + 1.5f) + rng.nextFloat() * 8.5f
            val span = bnd + 2.0f
            val (x, z) = when (side) {
                0 -> (t * span + jitter) to -edge
                1 -> (t * span + jitter) to edge
                2 -> -edge to (t * span + jitter)
                else -> edge to (t * span + jitter)
            }
            val yaw = rng.nextFloat() * (PI * 2.0).toFloat()
            val (model, scale) = when (biome) {
                0 -> if (i % 3 != 0) "tree" to (2.1f + rng.nextFloat() * 1.5f)
                else (if (rng.nextBoolean()) "forest" else "rock") to (1.5f + rng.nextFloat() * 1.0f)
                1 -> (if (i % 2 == 0) "ruin" else "city") to (1.8f + rng.nextFloat() * 1.2f)
                2 -> (if (i % 3 == 0) "cactus" else "desert") to (1.5f + rng.nextFloat() * 1.1f)
                3 -> (if (i % 2 == 0) "ice_spire" else "ice") to (1.7f + rng.nextFloat() * 1.3f)
                else -> (if (i % 3 == 0) "lava_vent" else "volcano") to (1.6f + rng.nextFloat() * 1.2f)
            }
            val lim = bnd + 12f
            list.add(DecorProp(model, x.coerceIn(-lim, lim), z.coerceIn(-lim, lim), yaw, scale))
        }
        // Natural woodland pine & rock scatter across expanded outer arena (44..bounds-4m)
        val scatterCount = if (biome == 0) 96 else 38
        val outerSpan = (bnd - 48f).coerceAtLeast(24f)
        for (i in 0 until scatterCount) {
            val ang = (i.toFloat() / scatterCount) * (PI * 2.0).toFloat() + rng.nextFloat() * 0.25f
            val rad = 44f + rng.nextFloat() * outerSpan
            val x = cos(ang) * rad
            val z = sin(ang) * rad
            val yaw = rng.nextFloat() * (PI * 2.0).toFloat()
            val (model, scale) = when (biome) {
                0 -> if (i % 4 != 0) "tree" to (1.65f + rng.nextFloat() * 1.25f) else "rock" to (1.0f + rng.nextFloat() * 0.65f)
                1 -> "city" to (1.25f + rng.nextFloat() * 0.65f)
                2 -> (if (i % 2 == 0) "cactus" else "desert") to (1.15f + rng.nextFloat() * 0.7f)
                3 -> "ice_spire" to (1.35f + rng.nextFloat() * 0.85f)
                else -> "lava_vent" to (1.25f + rng.nextFloat() * 0.75f)
            }
            list.add(DecorProp(model, x, z, yaw, scale))
        }
        // Subtle low non-obstructing ground flora & rock scatter outside Command Base (18.5..44m)
        val midCount = if (biome == 0) 32 else 18
        for (i in 0 until midCount) {
            val ang = (i.toFloat() / midCount) * (PI * 2.0).toFloat() + rng.nextFloat() * 0.45f
            val rad = 18.5f + rng.nextFloat() * 25.5f
            val x = cos(ang) * rad
            val z = sin(ang) * rad
            val yaw = rng.nextFloat() * (PI * 2.0).toFloat()
            val (model, scale) = when (biome) {
                0 -> "rock" to (0.42f + rng.nextFloat() * 0.34f)
                1 -> "city" to (0.45f + rng.nextFloat() * 0.28f)
                2 -> (if (i % 3 == 0) "cactus" else "desert") to (0.55f + rng.nextFloat() * 0.35f)
                3 -> "ice" to (0.48f + rng.nextFloat() * 0.32f)
                else -> "rock" to (0.45f + rng.nextFloat() * 0.32f)
            }
            list.add(DecorProp(model, x, z, yaw, scale))
        }
        return list
    }

    private fun buildBiomeFoliage(biome: Int, arena: ArenaLayout?, bounds: Float): List<FoliagePlaced> {
        val out = ArrayList<FoliagePlaced>(1600)
        val rng = java.util.Random(9103L + biome * 6271L)
        val lim = (bounds - 5f).coerceAtLeast(64f)
        val baseClearSq = 14.2f * 14.2f // Keep grass/crystals strictly outside the Command Base concrete apron!
        fun gy(x: Float, z: Float): Float =
            arena?.surfaceHeight(x, z, bounds) ?: TerrainHeight.sample(biome, x, z, bounds)
        fun isFree(x: Float, z: Float, clear: Float): Boolean =
            arena == null || arena.isFree(Vec2(x, z), clear)

        when (biome) {
            0 -> {
                val step = 5.0f
                var gx = -lim
                while (gx <= lim) {
                    var gz = -lim
                    while (gz <= lim) {
                        val x = gx + (rng.nextFloat() - 0.5f) * 3.4f
                        val z = gz + (rng.nextFloat() - 0.5f) * 3.4f
                        if (x * x + z * z >= baseClearSq && isFree(x, z, 1.55f)) {
                            val pw = TerrainHeight.pathWeight(0, x, z)
                            val clearing = sin(x * 0.09f) * cos(z * 0.09f) + 0.5f * sin((x - z) * 0.06f)
                            if (pw < 0.45f && (clearing > -0.28f || pw > 0.12f)) {
                                val sxz = 0.88f + rng.nextFloat() * 0.36f
                                val sy = 0.80f + rng.nextFloat() * 0.38f
                                val yaw = rng.nextFloat() * (PI * 2.0).toFloat()
                                out.add(FoliagePlaced("grass_forest", x, gy(x, z) - 0.03f, z, yaw, sxz, sy, sxz))
                            }
                        }
                        gz += step
                    }
                    gx += step
                }
                val obstacles = arena?.obstacles.orEmpty()
                for (obs in obstacles) {
                    val perObs = 5
                    for (k in 0 until perObs) {
                        val ang = (k.toFloat() / perObs) * (PI * 2.0).toFloat() + rng.nextFloat() * 0.5f
                        val lx = cos(ang) * (obs.width * 0.5f + 1.05f + rng.nextFloat() * 1.4f)
                        val lz = sin(ang) * (obs.depth * 0.5f + 1.05f + rng.nextFloat() * 1.4f)
                        val wp = obs.toWorld(Vec2(lx, lz))
                        if (wp.x * wp.x + wp.y * wp.y >= baseClearSq && isFree(wp.x, wp.y, 0.90f) && TerrainHeight.pathWeight(0, wp.x, wp.y) < 0.4f) {
                            val s = 0.82f + rng.nextFloat() * 0.40f
                            out.add(FoliagePlaced("grass_fern", wp.x, gy(wp.x, wp.y) - 0.03f, wp.y, rng.nextFloat() * (PI * 2.0).toFloat(), s, s, s))
                        }
                    }
                }
            }

            1 -> {
                val obstacles = arena?.obstacles.orEmpty()
                for (obs in obstacles) {
                    val perObs = 4
                    for (k in 0 until perObs) {
                        val side = k % 4
                        val t = (rng.nextFloat() - 0.5f) * 1.5f
                        val lx = when (side) {
                            0 -> obs.width * 0.5f + 0.52f
                            1 -> -(obs.width * 0.5f + 0.52f)
                            else -> t * obs.width * 0.45f
                        }
                        val lz = when (side) {
                            2 -> obs.depth * 0.5f + 0.52f
                            3 -> -(obs.depth * 0.5f + 0.52f)
                            else -> t * obs.depth * 0.45f
                        }
                        val wp = obs.toWorld(Vec2(lx, lz))
                        if (wp.x * wp.x + wp.y * wp.y >= baseClearSq && isFree(wp.x, wp.y, 0.28f) && TerrainHeight.pathWeight(1, wp.x, wp.y) < 0.15f) {
                            val s = 0.72f + rng.nextFloat() * 0.36f
                            val yaw = (obs.yaw * PI / 180.0).toFloat() + (if (side < 2) (PI * 0.5).toFloat() else 0f)
                            out.add(FoliagePlaced("grass_urban", wp.x, gy(wp.x, wp.y) - 0.03f, wp.y, yaw, s, s, s))
                        }
                    }
                }
                val step = 12.0f
                var gx = -lim
                while (gx <= lim) {
                    var gz = -lim
                    while (gz <= lim) {
                        val x = gx + (rng.nextFloat() - 0.5f) * 4.5f
                        val z = gz + (rng.nextFloat() - 0.5f) * 4.5f
                        if (x * x + z * z >= baseClearSq && rng.nextFloat() < 0.42f && isFree(x, z, 0.85f) && TerrainHeight.pathWeight(1, x, z) < 0.10f) {
                            val s = 0.70f + rng.nextFloat() * 0.34f
                            out.add(FoliagePlaced("grass_urban", x, gy(x, z) - 0.03f, z, rng.nextFloat() * (PI * 2.0).toFloat(), s, s, s))
                        }
                        gz += step
                    }
                    gx += step
                }
            }

            2 -> {
                val step = 7.8f
                var gx = -lim
                while (gx <= lim) {
                    var gz = -lim
                    while (gz <= lim) {
                        val x = gx + (rng.nextFloat() - 0.5f) * 4.4f
                        val z = gz + (rng.nextFloat() - 0.5f) * 4.4f
                        if (x * x + z * z >= baseClearSq && isFree(x, z, 1.35f) && TerrainHeight.pathWeight(2, x, z) < 0.35f) {
                            val h = TerrainHeight.sample(2, x, z, bounds)
                            if (h < 0.45f && rng.nextFloat() < 0.72f) {
                                val s = 0.78f + rng.nextFloat() * 0.42f
                                out.add(FoliagePlaced("grass_desert", x, gy(x, z) - 0.03f, z, rng.nextFloat() * (PI * 2.0).toFloat(), s, s, s))
                            }
                        }
                        gz += step
                    }
                    gx += step
                }
            }

            3 -> {
                val step = 9.5f
                var gx = -lim
                while (gx <= lim) {
                    var gz = -lim
                    while (gz <= lim) {
                        val x = gx + (rng.nextFloat() - 0.5f) * 5.0f
                        val z = gz + (rng.nextFloat() - 0.5f) * 5.0f
                        if (x * x + z * z >= baseClearSq && isFree(x, z, 1.40f) && TerrainHeight.pathWeight(3, x, z) < 0.40f && rng.nextFloat() < 0.65f) {
                            val s = 0.76f + rng.nextFloat() * 0.44f
                            out.add(FoliagePlaced("crystal_glacier", x, gy(x, z) - 0.05f, z, rng.nextFloat() * (PI * 2.0).toFloat(), s, s, s))
                        }
                        gz += step
                    }
                    gx += step
                }
            }

            else -> {
                val step = 9.5f
                var gx = -lim
                while (gx <= lim) {
                    var gz = -lim
                    while (gz <= lim) {
                        val x = gx + (rng.nextFloat() - 0.5f) * 5.0f
                        val z = gz + (rng.nextFloat() - 0.5f) * 5.0f
                        if (x * x + z * z >= baseClearSq && isFree(x, z, 1.40f) && TerrainHeight.pathWeight(4, x, z) < 0.30f && rng.nextFloat() < 0.65f) {
                            val s = 0.78f + rng.nextFloat() * 0.42f
                            out.add(FoliagePlaced("ember_volcano", x, gy(x, z) - 0.05f, z, rng.nextFloat() * (PI * 2.0).toFloat(), s, s, s))
                        }
                        gz += step
                    }
                    gx += step
                }
            }
        }
        return out
    }

    private val beams = ArrayList<BeamFx>(32)
    private val rings = ArrayList<RingFx>(24)

    fun triggerHurtAnim(heavy: Boolean = false) {
        hurtAnimTimer = 0.28f
        addShake(if (heavy) 0.58f else 0.26f)
    }

    fun aimToward(dx: Float, dz: Float) {
        if (dx * dx + dz * dz > 0.01f) {
            aimYaw = atan2(dx, dz)
            aimOverrideTimer = 0.22f
        }
    }

    fun attach(surfaceView: SurfaceView) {
        ensureInit()
        if (attachedSurfaceView === surfaceView && engine != null) return
        detach()
        attachedSurfaceView = surfaceView

        val eng = Engine.create()
        engine = eng
        renderer = eng.createRenderer()
        scene = eng.createScene()
        view = eng.createView().apply {
            isFrustumCullingEnabled = true
        }
        cameraEntity = EntityManager.get().create()
        camera = eng.createCamera(cameraEntity).apply {
            setExposure(16f, 1f / 125f, 100f)
        }
        view?.scene = scene
        view?.camera = camera

        val mp = UbershaderProvider(eng)
        materialProvider = mp
        assetLoader = AssetLoader(eng, mp, EntityManager.get())
        resourceLoader = ResourceLoader(eng, true)

        sunLightEntity = EntityManager.get().create()
        rimLightEntity = EntityManager.get().create()
        bounceLightEntity = EntityManager.get().create()
        dynResEverConfigured = false

        val helper = UiHelper(UiHelper.ContextErrorPolicy.DONT_CHECK)
        helper.renderCallback = object : UiHelper.RendererCallback {
            override fun onNativeWindowChanged(surface: Surface) {
                val e = engine ?: return
                swapChain?.let { e.destroySwapChain(it) }
                swapChain = e.createSwapChain(surface, helper.swapChainFlags)
            }

            override fun onDetachedFromSurface() {
                val e = engine ?: return
                swapChain?.let {
                    e.destroySwapChain(it)
                    e.flushAndWait()
                }
                swapChain = null
            }

            override fun onResized(width: Int, height: Int) {
                val w = max(1, width)
                val h = max(1, height)
                view?.viewport = Viewport(0, 0, w, h)
                val aspect = w.toDouble() / h.toDouble()
                camera?.setProjection(36.0, aspect, 0.5, 160.0, Camera.Fov.VERTICAL)
            }
        }
        helper.attachTo(surfaceView)
        uiHelper = helper

        appliedBiome = -1
        appliedQuality = -1
        applyBiomeAndQuality(activeBiome, qualityTier, isInCombat)
        startLoop()
    }

    fun startLoop() {
        if (!choreographerRunning) {
            choreographerRunning = true
            lastFrameNanos = 0L
            Choreographer.getInstance().postFrameCallback(this)
        }
    }

    fun stopLoop() {
        if (choreographerRunning) {
            choreographerRunning = false
            Choreographer.getInstance().removeFrameCallback(this)
        }
    }

    private fun parseHexRgbArr(hex: String): FloatArray {
        val clean = hex.trim().removePrefix("#")
        if (clean.length != 6) return floatArrayOf(1.0f, 0.86f, 0.44f)
        val v = clean.toIntOrNull(16) ?: return floatArrayOf(1.0f, 0.86f, 0.44f)
        return floatArrayOf(
            ((v shr 16) and 0xFF) / 255f,
            ((v shr 8) and 0xFF) / 255f,
            (v and 0xFF) / 255f,
        )
    }

    private fun styleRgb(styleId: Int): FloatArray = styleRgbCache.getOrPut(styleId) {
        parseHexRgbArr(catalog.shot(styleId).core)
    }

    private fun heroRgb(heroId: Int, hex: String): FloatArray = heroRgbCache.getOrPut(heroId) {
        parseHexRgbArr(hex)
    }

    private fun cachedHexRgb(hex: String): FloatArray = hexRgbCache.getOrPut(hex) {
        parseHexRgbArr(hex)
    }

    fun triggerCaseOpen(caseId: Int, rewardWeaponId: Int, rarityHex: String) {
        showcaseCaseId = caseId.coerceIn(0, ArsenalCatalog.cases.lastIndex)
        caseRewardWeaponId = rewardWeaponId
        caseRewardHex = rarityHex
        caseOpenTime = 0f
        caseOpenActive = true
        val rgb = cachedHexRgb(rarityHex)
        triggerRimFlash(rgb[0], rgb[1], rgb[2], life = 0.85f)
    }

    fun resetCaseOpen() {
        caseOpenActive = false
        caseOpenTime = 0f
    }

    fun addBeam(
        x1: Float, y1: Float, z1: Float,
        x2: Float, y2: Float, z2: Float,
        thickness: Float = 1.0f,
        styleId: Int = -1,
        colorHex: String? = null,
    ) {
        val rgb = if (!colorHex.isNullOrBlank()) cachedHexRgb(colorHex) else styleRgb(styleId)
        val sx = if (hasLiveMuzzle) lastMuzzleX else x1
        val sy = if (hasLiveMuzzle) lastMuzzleY else y1
        val sz = if (hasLiveMuzzle) lastMuzzleZ else z1
        synchronized(beams) {
            if (beams.size >= 28) beams.removeAt(0)
            beams.add(BeamFx(sx, sy, sz, x2, y2, z2, 0f, 0.14f, thickness, rgb[0], rgb[1], rgb[2]))
        }
        shotAnimTimer = 0.24f
        triggerRimFlash(rgb[0], rgb[1], rgb[2], life = 0.12f)
    }

    fun addWorldBeam(
        x1: Float, y1: Float, z1: Float,
        x2: Float, y2: Float, z2: Float,
        thickness: Float = 1.15f,
        colorHex: String = "#38BDF8",
        life: Float = 0.20f,
    ) {
        val rgb = cachedHexRgb(colorHex)
        synchronized(beams) {
            if (beams.size >= 40) beams.removeAt(0)
            beams.add(BeamFx(x1, y1, z1, x2, y2, z2, 0f, life, thickness, rgb[0], rgb[1], rgb[2]))
        }
    }

    fun addRing(
        x: Float,
        y: Float,
        z: Float,
        radius: Float,
        r: Float = 1.0f,
        g: Float = 0.72f,
        b: Float = 0.25f,
    ) {
        synchronized(rings) {
            if (rings.size >= 16) rings.removeAt(0)
            rings.add(RingFx(x, y, z, radius.coerceAtLeast(1.4f), 0f, 0.36f, r, g, b))
        }
        triggerRimFlash(r, g, b, 0.18f)
    }

    private fun triggerRimFlash(r: Float, g: Float, b: Float, life: Float) {
        flashR = r; flashG = g; flashB = b
        flashMaxLife = life
        flashTimer = life
    }

    fun addShake(amount: Float) {
        shakeAmp = min(1.0f, shakeAmp + amount)
    }

    fun triggerHitStop(durationSec: Float = 0.045f) {
        // Real-time brief impact freeze (game-feel: skip re-triggering if already frozen)
        if (hitStopTimer <= 0f) {
            hitStopTimer = durationSec.coerceIn(0.02f, 0.09f)
        }
    }

    fun triggerHeroPop() {
        heroPopTimer = 0.22f
    }

    fun resetCamera() {
        camInit = false
        playerPosInit = false
        echoPosInit = false
        lastPlayerX = 0f
        lastPlayerZ = 0f
        visualYaw = 0f
        vehYaw = 0f
        echoYaw = 0f
        deathAnimTime = 0f
        hurtAnimTimer = 0f
        shotAnimTimer = 0f
        aimOverrideTimer = 0f
        hitStopTimer = 0f
        heroPopTimer = 0f
        shakeAmp = 0f
        flashTimer = 0f
        hasLiveMuzzle = false
        synchronized(beams) { beams.clear() }
        synchronized(rings) { rings.clear() }
    }

    override fun doFrame(frameTimeNanos: Long) {
        if (!choreographerRunning) return
        Choreographer.getInstance().postFrameCallback(this)

        val dtRaw = if (lastFrameNanos == 0L) 1f / 60f else (frameTimeNanos - lastFrameNanos) / 1_000_000_000f
        // Only pace 30 FPS battery-saver mode; never artificially halve 90Hz displays when set to 60/120
        if (targetFps in 24..45 && lastFrameNanos != 0L && dtRaw < (1f / targetFps) * 0.88f) {
            return
        }
        lastFrameNanos = frameTimeNanos
        val realDt = dtRaw.coerceIn(0.001f, 0.05f)
        val instFps = (1f / dtRaw.coerceAtLeast(0.004f)).coerceIn(1f, 144f)
        fpsSmooth = fpsSmooth * 0.90f + instFps * 0.10f

        val sim = simulation
        val combatFrozen = isInCombat && sim != null && (sim.paused || sim.choosing || sim.finished)
        if (!combatFrozen && hitStopTimer > 0f) hitStopTimer = max(0f, hitStopTimer - realDt)
        val simDt = when {
            combatFrozen -> 0f
            hitStopTimer > 0f -> realDt * 0.08f
            else -> realDt
        }
        if (!combatFrozen) {
            animTime += simDt
            if (shotAnimTimer > 0f) shotAnimTimer = max(0f, shotAnimTimer - realDt)
            if (hurtAnimTimer > 0f) hurtAnimTimer = max(0f, hurtAnimTimer - realDt)
            if (aimOverrideTimer > 0f) aimOverrideTimer = max(0f, aimOverrideTimer - realDt)
            if (flashTimer > 0f) flashTimer = max(0f, flashTimer - realDt)
            if (heroPopTimer > 0f) heroPopTimer = max(0f, heroPopTimer - realDt)
            if (shakeAmp > 0f) {
                shakeAmp = max(0f, shakeAmp - realDt * 1.65f)
                shakeClock += realDt * 28f
            }
        }
        showcaseTime += realDt
        if (caseOpenActive && !isInCombat && showcaseMode == SHOWCASE_CASE) {
            caseOpenTime += realDt
        }

        onFrameStep(simDt, fpsSmooth)

        val eng = engine ?: return
        val ren = renderer ?: return
        val sc = swapChain ?: return
        val v = view ?: return
        if (uiHelper?.isReadyToRender != true) return

        val desiredBiome = simulation?.biome ?: activeBiome
        if (desiredBiome != appliedBiome ||
            qualityTier != appliedQuality ||
            rayTracingEnabled != appliedRayTracing ||
            dynamicResEnabled != appliedDynRes ||
            isInCombat != appliedInCombat
        ) {
            applyBiomeAndQuality(desiredBiome, qualityTier, isInCombat)
        }

        updateScene(realDt, simDt, combatFrozen)

        if (ren.beginFrame(sc, frameTimeNanos)) {
            ren.render(v)
            ren.endFrame()
            if (!notifiedBootOk && ++renderedFrames >= 3) {
                notifiedBootOk = true
                onFirstFramesOk()
            }
        }
    }

    private fun applyBiomeAndQuality(biomeIdx: Int, quality: Int, combatMode: Boolean) {
        val eng = engine ?: return
        val scn = scene ?: return
        val v = view ?: return
        appliedBiome = biomeIdx.coerceIn(0, biomeThemes.lastIndex)
        appliedQuality = quality.coerceIn(0, 2)
        appliedRayTracing = rayTracingEnabled
        appliedDynRes = dynamicResEnabled
        appliedInCombat = combatMode
        val theme = biomeThemes[appliedBiome]

        // 1. Skybox & 3-Band SH IndirectLight (100% proven mobile-safe across all Android GLES3 GPUs)
        skybox?.let { eng.destroySkybox(it) }
        skybox = Skybox.Builder()
            .color(theme.sky[0], theme.sky[1], theme.sky[2], 1f)
            .build(eng)
        scn.skybox = skybox

        indirectLight?.let { eng.destroyIndirectLight(it) }
        indirectLight = IndirectLight.Builder()
            .irradiance(3, theme.iblSh)
            .intensity(theme.iblIntensity)
            .build(eng)
        scn.indirectLight = indirectLight

        // 2. Three-Point Proven Directional Lighting: Key Sun (Soft PCF Shadows) + Rim Light + Ground Bounce Fill
        val lm = eng.lightManager
        scn.removeEntity(sunLightEntity)
        scn.removeEntity(rimLightEntity)
        scn.removeEntity(bounceLightEntity)
        if (lm.hasComponent(sunLightEntity)) lm.destroy(sunLightEntity)
        if (lm.hasComponent(rimLightEntity)) lm.destroy(rimLightEntity)
        if (lm.hasComponent(bounceLightEntity)) lm.destroy(bounceLightEntity)

        val shadowOpts = LightManager.ShadowOptions().apply {
            mapSize = if (appliedQuality >= 2) 2048 else 1024
            shadowCascades = if (appliedQuality >= 2) 3 else if (appliedQuality == 1) 2 else 1
            constantBias = 0.0011f
            normalBias = 0.95f
            shadowNearHint = if (combatMode) 10f else 2f
            shadowFar = if (combatMode) 44f else 14f
            stable = true
            screenSpaceContactShadows = appliedQuality >= 2
        }
        LightManager.Builder(LightManager.Type.SUN)
            .color(theme.sunColor[0], theme.sunColor[1], theme.sunColor[2])
            .intensity(theme.sunIntensity)
            .direction(theme.sunDir[0], theme.sunDir[1], theme.sunDir[2])
            .castShadows(true)
            .shadowOptions(shadowOpts)
            .build(eng, sunLightEntity)
        scn.addEntity(sunLightEntity)

        LightManager.Builder(LightManager.Type.DIRECTIONAL)
            .color(theme.rimColor[0], theme.rimColor[1], theme.rimColor[2])
            .intensity(theme.rimIntensity)
            .direction(-theme.sunDir[0], -0.45f, -theme.sunDir[2])
            .castShadows(false)
            .build(eng, rimLightEntity)
        scn.addEntity(rimLightEntity)

        LightManager.Builder(LightManager.Type.DIRECTIONAL)
            .color(theme.bounceColor[0], theme.bounceColor[1], theme.bounceColor[2])
            .intensity(theme.bounceIntensity)
            .direction(bounceDir[0], bounceDir[1], bounceDir[2])
            .castShadows(false)
            .build(eng, bounceLightEntity)
        scn.addEntity(bounceLightEntity)

        // 3. ACES Filmic Color Grading
        colorGrading?.let { eng.destroyColorGrading(it) }
        colorGrading = ColorGrading.Builder()
            .toneMapper(ToneMapper.ACES())
            .luminanceScaling(true)
            .exposure(theme.exposure)
            .contrast(theme.contrast)
            .saturation(theme.saturation)
            .build(eng)
        v.colorGrading = colorGrading

        // 4. Proven mobile-safe PCF Shadows, 6-level HDR Bloom, SSAO (+ optional SSCT/DynRes), Fog, MSAA or FXAA
        v.setShadowingEnabled(true)
        v.setShadowType(View.ShadowType.PCF)
        v.setSoftShadowOptions(View.SoftShadowOptions().apply {
            penumbraScale = 1.45f
            penumbraRatioScale = 1.45f
        })
        v.isPostProcessingEnabled = true
        val useMsaa = appliedQuality >= 2 && !appliedDynRes
        // Never stack FXAA blur on top of 4x MSAA!
        v.antiAliasing = if (useMsaa) View.AntiAliasing.NONE else View.AntiAliasing.FXAA
        v.dithering = View.Dithering.TEMPORAL

        v.bloomOptions = View.BloomOptions().apply {
            enabled = appliedQuality >= 1
            strength = if (appliedQuality >= 2) 0.22f else 0.16f
            resolution = if (appliedQuality >= 2) 480 else 320
            levels = if (appliedQuality >= 2) 6 else 4
            threshold = true
            highlight = 900f
        }

        v.ambientOcclusionOptions = View.AmbientOcclusionOptions().apply {
            enabled = appliedQuality >= 2
            radius = 0.50f
            power = 1.20f
            intensity = 0.92f
            resolution = 0.5f
            this.quality = View.QualityLevel.MEDIUM
            lowPassFilter = View.QualityLevel.MEDIUM
            upsampling = View.QualityLevel.HIGH
            if (appliedRayTracing) {
                ssctEnabled = true
                ssctLightConeRad = 0.72f
                ssctShadowDistance = 1.70f
                ssctContactDistanceMax = 1.05f
                ssctIntensity = 0.85f
                ssctLightDirection = theme.sunDir
                ssctDepthBias = 0.01f
                ssctDepthSlopeBias = 0.01f
                ssctSampleCount = 4
                ssctRayCount = 2
            }
        }

        if (appliedDynRes) {
            dynResEverConfigured = true
            v.dynamicResolutionOptions = View.DynamicResolutionOptions().apply {
                enabled = true
                minScale = 0.75f
                maxScale = 1.0f
                sharpness = 0.25f
                homogeneousScaling = true
                this.quality = View.QualityLevel.MEDIUM
            }
        } else if (dynResEverConfigured) {
            v.dynamicResolutionOptions = View.DynamicResolutionOptions().apply {
                enabled = false
            }
        }

        v.multiSampleAntiAliasingOptions = View.MultiSampleAntiAliasingOptions().apply {
            enabled = useMsaa
            sampleCount = if (useMsaa) 4 else 1
        }

        v.fogOptions = View.FogOptions().apply {
            enabled = appliedQuality >= 1
            distance = theme.fogDist
            cutOffDistance = Float.POSITIVE_INFINITY
            maximumOpacity = if (appliedQuality >= 2) 0.48f else 0.38f
            density = theme.fogDensity
            height = 0.5f
            heightFalloff = 0.35f
            color = theme.fog
        }
    }

    private fun updateDynamicRimLight(sim: RunSimulation?) {
        // Pure proven Directional rim light modulation (ZERO punctual POINT lights / Froxelizer overhead)
        val eng = engine ?: return
        val lm = eng.lightManager
        val li = lm.getInstance(rimLightEntity)
        if (li == 0) return
        val theme = biomeThemes[appliedBiome.coerceIn(0, biomeThemes.lastIndex)]
        if (!isInCombat) {
            // Smooth studio rim sweep around pedestal (tinted by rarity in Armory / Case Opening!)
            val ang = showcaseTime * 0.55f
            val dx = -sin(ang) * 0.85f
            val dz = -cos(ang) * 0.85f
            lm.setDirection(li, dx, -0.38f, dz)
            val rgb = when (showcaseMode) {
                SHOWCASE_ARMORY -> cachedHexRgb(ArsenalCatalog.byId(showcaseWeaponId).rarity.hex)
                SHOWCASE_CASE -> if (caseOpenActive) cachedHexRgb(caseRewardHex) else cachedHexRgb(ArsenalCatalog.caseById(showcaseCaseId).accentHex)
                else -> floatArrayOf(0.42f, 0.86f, 1.0f)
            }
            val boost = if (showcaseMode == SHOWCASE_CASE && caseOpenActive) 1.55f else 1.20f
            lm.setColor(li, rgb[0], rgb[1], rgb[2])
            lm.setIntensity(li, theme.rimIntensity * boost)
        } else {
            // Always restore combat rim direction so exiting Hub never leaves studio sweep stuck
            lm.setDirection(li, -theme.sunDir[0], -0.45f, -theme.sunDir[2])
            if (flashTimer > 0f) {
                val fade = (flashTimer / flashMaxLife.coerceAtLeast(0.01f)).coerceIn(0f, 1f)
                val r = theme.rimColor[0] + (flashR - theme.rimColor[0]) * fade * 0.65f
                val g = theme.rimColor[1] + (flashG - theme.rimColor[1]) * fade * 0.65f
                val b = theme.rimColor[2] + (flashB - theme.rimColor[2]) * fade * 0.65f
                lm.setColor(li, r, g, b)
                lm.setIntensity(li, theme.rimIntensity * (1f + 0.45f * fade))
            } else if (sim?.activeBoss?.telegraphActive == true) {
                val pulse = 0.5f + 0.5f * sin(animTime * 16f)
                lm.setColor(li, 1.0f, 0.24f + 0.2f * (1f - pulse), 0.22f)
                lm.setIntensity(li, theme.rimIntensity * (1.15f + 0.35f * pulse))
            } else {
                lm.setColor(li, theme.rimColor[0], theme.rimColor[1], theme.rimColor[2])
                lm.setIntensity(li, theme.rimIntensity)
            }
        }
    }

    private fun updateScene(realDt: Float, simDt: Float, combatFrozen: Boolean) {
        val tm = engine?.transformManager ?: return
        for (pool in pools.values) pool.usedThisFrame = 0

        val sim = simulation
        updateDynamicRimLight(sim)

        if (isInCombat && sim != null) {
            renderCombat(sim, tm, realDt, simDt, combatFrozen)
        } else {
            renderShowcase(tm)
        }

        val scn = scene ?: return
        for (pool in pools.values) {
            for (i in pool.usedThisFrame until pool.instances.size) {
                if (pool.inScene[i]) {
                    scn.removeEntities(pool.instances[i].entities)
                    pool.inScene[i] = false
                }
            }
        }
    }

    private fun heroBaseScale(model: String): Float = when (model) {
        "vega" -> 1.32f      // CC0 Cyberpunk Rifle Operative (1.36m -> 1.80m)
        "north" -> 1.04f     // MIT Vanguard Armored Soldier (1.73m -> 1.80m)
        "fox" -> 0.076f      // Apache HVGirl Cyberpunk Heroine (23.41m -> 1.78m)
        "amber" -> 0.48f     // CC0 Armed Sci-Fi Scout (3.69m -> 1.77m)
        "hero" -> 0.48f      // CC0 Stylized Runner/Fighter (3.69m -> 1.77m)
        "cyborg" -> 0.46f    // MIT RobotExpressive (3.90m -> 1.79m)
        "titan" -> 0.32f     // CC0 Mech Stan (6.12m -> 1.96m heavy titan)
        "inferno" -> 0.38f   // CC0 Mech Mike (4.99m -> 1.90m inferno mech)
        "ghost" -> 0.98f     // MIT Xbot exo-suit (1.80m -> 1.76m)
        "cryo" -> 0.32f      // CC0 Cyber-Knight (5.60m -> 1.79m)
        else -> 1.0f
    }

    private fun heroYawOffset(model: String): Float = when (model) {
        "north", "cryo" -> PI.toFloat() // Models built facing -Z in source GLB
        else -> 0f
    }

    private fun renderShowcase(tm: TransformManager) {
        val biome = activeBiome.coerceIn(0, 4)
        placeModel("hub_pedestal", 1, 0f, 0f, 0f, 0f, 1f, 1f, 1f, tm, castShadows = false, receiveShadows = true)

        if (showcaseMode == SHOWCASE_ARMORY) {
            val wpn = ArsenalCatalog.byId(showcaseWeaponId)
            val rarRgb = cachedHexRgb(wpn.rarity.hex)
            val ringSlot = placeModelSlot("hero_ring", 2, 0f, 0.03f, 0f, showcaseTime * 0.85f, 1.15f, 1f, 1.15f, tm, castShadows = false, receiveShadows = false)
            if (ringSlot != null) {
                tintPoolSlotEmissive(ringSlot.first, ringSlot.second, rarRgb[0], rarRgb[1], rarRgb[2], 2.5f)
            }
            val wYaw = showcaseDragYaw + showcaseTime * 0.72f + 1.15f
            val wScale = 1.65f
            val wSlot = placeModelSlot(wpn.model, 2, 0f, 0.88f + sin(showcaseTime * 2.0f) * 0.05f, 0f, wYaw, wScale, wScale, wScale, tm, castShadows = true, receiveShadows = true)
            if (wSlot != null) {
                applyCachedAnimation(wSlot.first, wSlot.second, CLIP_INSPECT, showcaseTime)
            }
            camera?.lookAt(
                0.0, 1.24, 3.05,
                0.0, 0.82, 0.0,
                0.0, 1.0, 0.0
            )
            return
        }

        if (showcaseMode == SHOWCASE_CASE) {
            val cSpec = ArsenalCatalog.caseById(showcaseCaseId)
            val ringHex = if (caseOpenActive) caseRewardHex else cSpec.accentHex
            val rarRgb = cachedHexRgb(ringHex)
            val ringPulse = if (caseOpenActive) 1.38f + sin(showcaseTime * 8f) * 0.10f else 1.22f
            val ringSlot = placeModelSlot("hero_ring", 2, 0f, 0.03f, 0f, showcaseTime * (if (caseOpenActive) 2.2f else 0.7f), ringPulse, 1f, ringPulse, tm, castShadows = false, receiveShadows = false)
            if (ringSlot != null) {
                tintPoolSlotEmissive(ringSlot.first, ringSlot.second, rarRgb[0], rarRgb[1], rarRgb[2], if (caseOpenActive) 3.4f else 2.2f)
            }
            val caseYaw = if (caseOpenActive) 0.18f else showcaseDragYaw + sin(showcaseTime * 0.48f) * 0.32f
            val cSlot = placeModelSlot(cSpec.model, 1, 0f, 0.14f, 0f, caseYaw, 1.18f, 1.18f, 1.18f, tm, castShadows = true, receiveShadows = true)
            if (cSlot != null) {
                if (caseOpenActive) {
                    applyCachedAnimation(cSlot.first, cSlot.second, CLIP_OPEN, caseOpenTime, stopAtEnd = true)
                } else {
                    applyCachedAnimation(cSlot.first, cSlot.second, CLIP_IDLE, showcaseTime)
                }
            }
            // Lift the won 3D weapon out of the open loot case into the spotlight!
            if (caseOpenActive && caseOpenTime >= 0.62f) {
                val revealFrac = ((caseOpenTime - 0.62f) / 0.55f).coerceIn(0f, 1f)
                val smooth = 1f - (1f - revealFrac) * (1f - revealFrac) * (1f - revealFrac)
                val wpn = ArsenalCatalog.byId(caseRewardWeaponId)
                val wScale = 0.55f + 1.05f * smooth
                val wy = 0.42f + 0.92f * smooth + sin(showcaseTime * 2.6f) * 0.04f
                val wSlot = placeModelSlot(wpn.model, 2, 0f, wy, 0.12f, showcaseTime * 1.15f + 1.1f, wScale, wScale, wScale, tm, castShadows = true, receiveShadows = true)
                if (wSlot != null) {
                    applyCachedAnimation(wSlot.first, wSlot.second, CLIP_INSPECT, showcaseTime)
                }
            }
            camera?.lookAt(
                0.0, 1.55, 4.15,
                0.0, 0.78, 0.0,
                0.0, 1.0, 0.0
            )
            return
        }

        val hero = catalog.heroes.firstOrNull { it.id == showcaseHeroId } ?: catalog.heroes.first()
        val equippedWpn = ArsenalCatalog.byId(showcaseWeaponId)

        // Live 3D lit brushed-titanium tactical hangar bay + subtle hero-accented ring + biome diorama
        val ringSlot = placeModelSlot("hero_ring", 2, 0f, 0.02f, 0f, showcaseTime * 0.55f, 1.32f, 1f, 1.32f, tm, castShadows = false, receiveShadows = false)
        if (ringSlot != null) {
            val hRgb = heroRgb(hero.id, hero.color)
            tintPoolSlotEmissive(ringSlot.first, ringSlot.second, hRgb[0], hRgb[1], hRgb[2], 2.0f)
        }

        // Biome-themed 3D diorama props positioned cleanly BEHIND the twin hangar columns (x=±1.48, z=-4.0) with ZERO clipping!
        when (biome) {
            0 -> {
                placeModel("tree", 48, -1.96f, -0.19f, -5.5f, 0.4f, 1.18f, 1.18f, 1.18f, tm, castShadows = true, receiveShadows = true)
                placeModel("tree", 48, 1.98f, -0.19f, -5.6f, 2.1f, 1.28f, 1.28f, 1.28f, tm, castShadows = true, receiveShadows = true)
                placeModel("arena_0_moss_rock", 28, -1.16f, -0.19f, -2.45f, 0.6f, 1.05f, 0.68f, 0.88f, tm, castShadows = true, receiveShadows = true)
                placeModel("grass_forest", 1, -1.55f, -0.19f, -3.2f, 0.5f, 0.85f, 0.90f, 0.85f, tm, castShadows = false, receiveShadows = true)
                placeModel("grass_fern", 1, 1.32f, -0.19f, -2.8f, 1.8f, 0.88f, 0.92f, 0.88f, tm, castShadows = false, receiveShadows = true)
            }
            1 -> {
                placeModel("arena_1_cargo", 28, -1.92f, -0.19f, -5.4f, 0.32f, 1.48f, 1.12f, 1.02f, tm, castShadows = true, receiveShadows = true)
                placeModel("arena_1_barrier", 28, 1.18f, -0.19f, -2.45f, -0.42f, 1.32f, 0.64f, 0.55f, tm, castShadows = true, receiveShadows = true)
                placeModel("grass_urban", 1, 1.45f, -0.19f, -2.75f, 0.2f, 0.82f, 0.85f, 0.82f, tm, castShadows = false, receiveShadows = true)
            }
            2 -> {
                placeModel("cactus", 36, -1.84f, -0.19f, -5.2f, 0.3f, 1.12f, 1.12f, 1.12f, tm, castShadows = true, receiveShadows = true)
                placeModel("arena_2_solar", 28, 1.92f, -0.19f, -5.5f, -0.38f, 1.42f, 1.12f, 1.15f, tm, castShadows = true, receiveShadows = true)
                placeModel("grass_desert", 1, -1.35f, -0.19f, -3.1f, 0.8f, 0.85f, 0.88f, 0.85f, tm, castShadows = false, receiveShadows = true)
            }
            3 -> {
                placeModel("ice_spire", 36, -1.88f, -0.19f, -5.4f, 0.5f, 1.14f, 1.14f, 1.14f, tm, castShadows = true, receiveShadows = true)
                placeModel("ice_spire", 36, 1.92f, -0.19f, -5.6f, 2.2f, 1.28f, 1.28f, 1.28f, tm, castShadows = true, receiveShadows = true)
                placeModel("crystal_glacier", 1, -1.32f, -0.19f, -2.9f, 0.4f, 0.90f, 0.95f, 0.90f, tm, castShadows = false, receiveShadows = true)
            }
            else -> {
                placeModel("lava_vent", 36, -1.85f, -0.19f, -5.3f, 0.6f, 1.10f, 1.10f, 1.10f, tm, castShadows = true, receiveShadows = true)
                placeModel("arena_4_basalt", 28, 1.92f, -0.19f, -5.5f, -0.45f, 1.38f, 1.22f, 1.12f, tm, castShadows = true, receiveShadows = true)
                placeModel("ember_volcano", 1, -1.34f, -0.19f, -2.9f, 0.7f, 0.92f, 0.92f, 0.92f, tm, castShadows = false, receiveShadows = true)
            }
        }

        // Full-body animated 3D Hero centered in viewport holding equipped 3D weapon in right hand!
        val facingYaw = showcaseDragYaw + sin(showcaseTime * 0.50f) * 0.22f
        val yaw = facingYaw + heroYawOffset(hero.model)
        val sc = heroBaseScale(hero.model) * 1.06f
        val heroSlot = placeModelSlot(hero.model, 2, 0f, 0.0f, 0f, yaw, sc, sc, sc, tm, castShadows = true, receiveShadows = true)
        if (heroSlot != null) {
            setInstanceShadows(heroSlot.first, heroSlot.second, castShadows = true, receiveShadows = true)
            applyCachedAnimation(heroSlot.first, heroSlot.second, CLIP_IDLE, showcaseTime)
            placeWeaponInHeroHand(
                heroPool = heroSlot.first,
                heroInstIdx = heroSlot.second,
                fallbackX = 0f, fallbackY = 0f, fallbackZ = 0f,
                facingYaw = facingYaw,
                weapon = equippedWpn,
                growthScale = 1.06f,
                isFiring = false,
                animT = showcaseTime,
                tm = tm,
                recordMuzzle = false,
            )
        }

        // Camera pulled back to z=6.45 so EVERY hero fits completely head-to-boots between top header and bottom dock!
        val camSway = sin(showcaseTime * 0.30f) * 0.28f
        camera?.lookAt(
            camSway.toDouble(), 1.46, 6.45,
            0.0, 0.54, 0.0,
            0.0, 1.0, 0.0
        )
    }

    private fun placeWeaponInHeroHand(
        heroPool: PooledModel,
        heroInstIdx: Int,
        fallbackX: Float,
        fallbackY: Float,
        fallbackZ: Float,
        facingYaw: Float,
        weapon: com.onemore.arcade.filament.core.WeaponSpec,
        growthScale: Float,
        isFiring: Boolean,
        animT: Float,
        tm: TransformManager,
        recordMuzzle: Boolean,
    ) {
        var hx = fallbackX - cos(facingYaw) * 0.28f * growthScale
        var hy = fallbackY + 1.06f * growthScale
        var hz = fallbackZ + sin(facingYaw) * 0.28f * growthScale
        val boneEntity = heroPool.handBoneEntities.getOrElse(heroInstIdx) { 0 }
        if (boneEntity != 0) {
            val bti = tm.getInstance(boneEntity)
            if (bti != 0) {
                tm.getWorldTransform(bti, tmpHandMat)
                val bx = tmpHandMat[12]
                val by = tmpHandMat[13]
                val bz = tmpHandMat[14]
                if (bx.isFinite() && by.isFinite() && bz.isFinite() &&
                    hypot(bx - fallbackX, bz - fallbackZ) < 2.2f
                ) {
                    hx = bx
                    hy = by
                    hz = bz
                }
            }
        }
        val wScale = weapon.handScale * growthScale
        val wSlot = placeModelSlot(
            weapon.model, 2,
            hx, hy, hz,
            facingYaw,
            wScale, wScale, wScale,
            tm, castShadows = true, receiveShadows = true,
        )
        if (wSlot != null) {
            val clip = if (isFiring) CLIP_SHOOT else CLIP_IDLE
            applyCachedAnimation(wSlot.first, wSlot.second, clip, animT, stopAtEnd = false)
        }
        if (recordMuzzle) {
            val fwd = weapon.muzzleForward * wScale
            lastMuzzleX = hx + sin(facingYaw) * fwd
            lastMuzzleY = hy + 0.07f * wScale
            lastMuzzleZ = hz + cos(facingYaw) * fwd
            hasLiveMuzzle = true
        }
    }

    private fun renderCombat(sim: RunSimulation, tm: TransformManager, realDt: Float, simDt: Float, combatFrozen: Boolean) {
        val biome = sim.biome.coerceIn(0, 4)
        val bounds = sim.catalog.bounds
        fun groundY(x: Float, z: Float): Float =
            sim.arena?.surfaceHeight(x, z, bounds) ?: TerrainHeight.sample(biome, x, z, bounds)

        // 1. Ground plane (displaced 128x128 PBR textured terrain)
        placeModel("ground_$biome", 1, 0f, 0f, 0f, 0f, 1f, 1f, 1f, tm, castShadows = false, receiveShadows = true)

        val pxNow = sim.position.x
        val pzNow = sim.position.y
        val cullSq = 36f * 36f
        val enemyCullSq = 36f * 36f
        val itemCullSq = 28f * 28f

        // 2. Arena obstacles from layout.json (distance-culled around camera for high FPS!)
        val obstacles: List<ArenaObstacle> = sim.arena?.obstacles.orEmpty()
        for (obs in obstacles) {
            val odx = obs.x - pxNow
            val odz = obs.z - pzNow
            if (odx * odx + odz * odz > cullSq) continue
            val gy = TerrainHeight.sample(biome, obs.x, obs.z, bounds)
            val kitKey = if (useBlenderArenas) "arena_${biome}_${obs.kit}" else biomeFallbackProp(biome)
            val sx = obs.width.coerceAtLeast(0.8f)
            val sz = obs.depth.coerceAtLeast(0.8f)
            val sy = obs.height.coerceAtLeast(1.0f)
            val yawRad = (obs.yaw * PI / 180.0).toFloat()
            val inst = placeModel(kitKey, 28, obs.x, gy - 0.03f, obs.z, yawRad, sx, sy, sz, tm, castShadows = true, receiveShadows = true)
            if (inst == null) {
                placeModel(biomeFallbackProp(biome), 36, obs.x, gy, obs.z, yawRad, sx * 0.55f, sy * 0.55f, sz * 0.55f, tm, castShadows = true, receiveShadows = true)
            }
        }

        // 2b. Pre-filtered organic perimeter, woodland scenery & biome-aware 3D foliage (cached once per run!)
        if (cachedDecorRunId != sim.runId) {
            cachedDecorRunId = sim.runId
            cachedDecor = biomeDecor[biome].mapNotNull { dec ->
                if (dec.x * dec.x + dec.z * dec.z < 16.5f * 16.5f) null
                else if (sim.arena != null && !sim.arena.isFree(Vec2(dec.x, dec.z), 2.4f)) null
                else DecorPlaced(dec.model, dec.x, groundY(dec.x, dec.z) - 0.08f, dec.z, dec.yaw, dec.scale)
            }
            cachedFoliage = buildBiomeFoliage(biome, sim.arena, bounds)
        }
        for (dec in cachedDecor) {
            val dx = dec.x - pxNow
            val dz = dec.z - pzNow
            if (dx * dx + dz * dz > cullSq) continue
            placeModel(dec.model, 48, dec.x, dec.y, dec.z, dec.yaw, dec.scale, dec.scale, dec.scale, tm, castShadows = true, receiveShadows = true)
        }

        // 2c. Biome-aware 3D grass, ferns, urban curb weeds, desert scrub, glacier crystals & volcano embers (60 FPS!)
        val fcx = pxNow + 3.5f
        val fcz = pzNow - 4.0f
        val foliageCullSq = when (qualityTier) {
            0 -> 18f * 18f
            1 -> 20f * 20f
            else -> 22.5f * 22.5f
        }
        val fStride = if (qualityTier == 0) 2 else 1
        var fi = 0
        while (fi < cachedFoliage.size) {
            val f = cachedFoliage[fi]
            fi += fStride
            val dx = f.x - fcx
            val dz = f.z - fcz
            if (dx * dx + dz * dz > foliageCullSq) continue
            placeModel(f.model, 1, f.x, f.y, f.z, f.yaw, f.sx, f.sy, f.sz, tm, castShadows = false, receiveShadows = true)
        }

        // 2d. Red Alert 2 Command Base: Construction Yard HQ + 12 Tactical Slots + Golden Ore Nodes + 3D Ore Harvesters!
        val base = sim.base
        val baseCullSq = 44f * 44f
        if (base.hq.isAlive) {
            val hq = base.hq
            val hdx = hq.position.x - pxNow
            val hdz = hq.position.y - pzNow
            if (hdx * hdx + hdz * hdz <= baseCullSq) {
                val hy = groundY(hq.position.x, hq.position.y)
                val hf = (hq.hitFlash / 0.20f).coerceIn(0f, 1f)
                val sc = 1.0f + (hq.level - 1) * 0.08f
                val hqSlot = placeModelSlot(
                    hq.type.model, 1,
                    hq.position.x, hy, hq.position.y,
                    hq.yaw, sc * (1f + 0.08f * hf), sc * (1f - 0.06f * hf), sc * (1f + 0.08f * hf),
                    tm, castShadows = true, receiveShadows = true,
                )
                if (hqSlot != null) {
                    applyCachedAnimation(hqSlot.first, hqSlot.second, CLIP_IDLE, animTime)
                }
            }
        }
        for (slot in base.slots) {
            val sdx = slot.position.x - pxNow
            val sdz = slot.position.y - pzNow
            if (sdx * sdx + sdz * sdz > baseCullSq) continue
            val sy = groundY(slot.position.x, slot.position.y)
            val b = slot.building
            if (b != null && b.isAlive) {
                val hf = (b.hitFlash / 0.20f).coerceIn(0f, 1f)
                val sc = 1.0f + (b.level - 1) * 0.09f
                val bSlot = placeModelSlot(
                    b.type.model, 1,
                    b.position.x, sy, b.position.y,
                    b.yaw, sc * (1f + 0.10f * hf), sc * (1f - 0.08f * hf), sc * (1f + 0.10f * hf),
                    tm, castShadows = true, receiveShadows = true,
                )
                if (bSlot != null) {
                    val clip = if (b.fireAnimTimer > 0f) CLIP_SHOOT else CLIP_IDLE
                    val t = if (b.fireAnimTimer > 0f) (0.28f - b.fireAnimTimer).coerceAtLeast(0f) else animTime + slot.index * 0.4f
                    applyCachedAnimation(bSlot.first, bSlot.second, clip, t)
                }
                if (b.level >= 2) {
                    val uRing = placeModelSlot("vfx_ring", 1, b.position.x, sy + 0.12f, b.position.y, animTime * 1.1f, 1.35f, 1f, 1.35f, tm, castShadows = false, receiveShadows = false)
                    if (uRing != null) {
                        if (b.level >= 3) tintPoolSlotEmissive(uRing.first, uRing.second, 0.35f, 0.92f, 1.0f, 1.9f)
                        else tintPoolSlotEmissive(uRing.first, uRing.second, 1.0f, 0.78f, 0.24f, 1.7f)
                    }
                }
            } else if (sdx * sdx + sdz * sdz <= 26f * 26f) {
                // Subtle empty build-pad tactical ring so player can see constructible pads on the ground!
                val pRing = placeModelSlot("vfx_ring", 1, slot.position.x, sy + 0.10f, slot.position.y, animTime * 0.35f, 0.96f, 1f, 0.96f, tm, castShadows = false, receiveShadows = false)
                if (pRing != null) {
                    if (slot.isInner) tintPoolSlotEmissive(pRing.first, pRing.second, 0.22f, 0.80f, 1.0f, 0.85f)
                    else tintPoolSlotEmissive(pRing.first, pRing.second, 0.92f, 0.72f, 0.22f, 0.85f)
                }
            }
        }
        // Golden Ore Crystal Fields
        for (i in base.oreNodes.indices) {
            val np = base.oreNodes[i]
            val ndx = np.x - pxNow
            val ndz = np.y - pzNow
            if (ndx * ndx + ndz * ndz > baseCullSq) continue
            val ny = groundY(np.x, np.y)
            val oSlot = placeModelSlot("ore_node", 1, np.x, ny, np.y, i * 1.1f, 1.15f, 1.15f, 1.15f, tm, castShadows = true, receiveShadows = true)
            if (oSlot != null) {
                applyCachedAnimation(oSlot.first, oSlot.second, CLIP_IDLE, animTime + i * 0.7f)
            }
        }
        // Automated 3D Ore Harvesters
        for (h in base.harvesters) {
            val hdx = h.position.x - pxNow
            val hdz = h.position.y - pzNow
            if (hdx * hdx + hdz * hdz > baseCullSq) continue
            val hy = groundY(h.position.x, h.position.y)
            val hYaw = atan2(h.heading.x, h.heading.y)
            val hSlot = placeModelSlot("bld_harvester", 1, h.position.x, hy + 0.04f, h.position.y, hYaw, 1.10f, 1.10f, 1.10f, tm, castShadows = true, receiveShadows = true)
            if (hSlot != null) {
                applyCachedAnimation(hSlot.first, hSlot.second, CLIP_IDLE, animTime * 1.5f)
            }
        }

        // 3. Hero + Hero-Accented Tactical Ring + Route Echo Hologram + Active Vehicle Mount
        val px = sim.position.x
        val pz = sim.position.y
        val py = groundY(px, pz)
        if (!playerPosInit) {
            lastPlayerX = px
            lastPlayerZ = pz
            visualYaw = atan2(sim.heading.x, sim.heading.y)
            vehYaw = visualYaw
            playerPosInit = true
        }
        val moveSpeed = if (simDt > 0.0005f) hypot(px - lastPlayerX, pz - lastPlayerZ) / simDt else 0f
        if (!combatFrozen) {
            lastPlayerX = px
            lastPlayerZ = pz
        }
        val targetYaw = if (moveSpeed < 0.6f && aimOverrideTimer > 0f) aimYaw else atan2(sim.heading.x, sim.heading.y)
        if (!combatFrozen) {
            var diff = targetYaw - visualYaw
            while (diff > PI) diff -= (PI * 2.0).toFloat()
            while (diff < -PI) diff += (PI * 2.0).toFloat()
            visualYaw += diff * (1f - exp(-realDt * 14f))

            val rawVehYaw = atan2(sim.heading.x, sim.heading.y)
            var vDiff = rawVehYaw - vehYaw
            while (vDiff > PI) vDiff -= (PI * 2.0).toFloat()
            while (vDiff < -PI) vDiff += (PI * 2.0).toFloat()
            vehYaw += vDiff * (1f - exp(-realDt * 11f))
        }
        val playerYaw = visualYaw
        val growthScale = RunSimulation.growthScale(sim.level)

        val hasVehicle = sim.vehicleRemaining > 0f
        val ringScale = (if (hasVehicle) 1.66f else 1.0f) * (1.0f + sin(animTime * 4.5f) * 0.04f) * growthScale
        val pRingSlot = placeModelSlot("hero_ring", 2, px, py + 0.16f, pz, animTime * 0.8f, ringScale, 1f, ringScale, tm, castShadows = false, receiveShadows = false)
        if (pRingSlot != null) {
            val hRgb = heroRgb(sim.hero.id, sim.hero.color)
            tintPoolSlotEmissive(pRingSlot.first, pRingSlot.second, hRgb[0], hRgb[1], hRgb[2], 2.2f)
        }

        val mountHeight = when {
            !hasVehicle -> 0.0f
            sim.vehicleKind == 0 -> 0.34f // open buggy driver seat
            sim.vehicleKind == 1 -> 0.48f // hovercraft deck
            sim.vehicleKind == 2 -> 0.26f // tank commander emerging from turret hatch
            else -> 0.42f                 // mech pilot hatch
        }
        val heroY = py + mountHeight * growthScale
        val heroBase = heroBaseScale(sim.hero.model)
        val mountedFactor = when {
            !hasVehicle -> 1.06f
            sim.vehicleKind == 2 || sim.vehicleKind == 3 -> 0.76f
            else -> 0.86f
        }
        val popFrac = if (heroPopTimer > 0f) sin((heroPopTimer / 0.22f) * PI).toFloat() else 0f
        val popXZ = 1f + 0.14f * popFrac
        val popY = 1f - 0.10f * popFrac
        val heroScale = heroBase * mountedFactor * growthScale
        val modelYaw = playerYaw + heroYawOffset(sim.hero.model)
        val heroSlot = placeModelSlot(
            sim.hero.model, 2, px, heroY, pz, modelYaw,
            heroScale * popXZ, heroScale * popY, heroScale * popXZ,
            tm, castShadows = true, receiveShadows = true,
        )
        if (heroSlot != null) {
            setInstanceShadows(heroSlot.first, heroSlot.second, castShadows = true, receiveShadows = true)
            val isDead = sim.loadout.health <= 0f
            if (isDead) {
                deathAnimTime += realDt
                applyCachedAnimation(heroSlot.first, heroSlot.second, CLIP_DEATH, deathAnimTime, stopAtEnd = true)
            } else {
                deathAnimTime = 0f
                val (clipSlot, sampleT) = when {
                    hurtAnimTimer > 0f -> CLIP_HIT to (0.28f - hurtAnimTimer).coerceAtLeast(0f)
                    hasVehicle && shotAnimTimer > 0f -> CLIP_SHOOT to (0.24f - shotAnimTimer).coerceAtLeast(0f)
                    hasVehicle -> CLIP_IDLE to animTime
                    moveSpeed > 0.9f && shotAnimTimer > 0f -> CLIP_RUN_SHOOT to animTime
                    moveSpeed > 0.9f -> CLIP_RUN to animTime
                    shotAnimTimer > 0f -> CLIP_SHOOT to (0.24f - shotAnimTimer).coerceAtLeast(0f)
                    else -> CLIP_IDLE to animTime
                }
                applyCachedAnimation(heroSlot.first, heroSlot.second, clipSlot, sampleT, stopAtEnd = false)
                // Attach the equipped 3D weapon LIVE to the hero's animated right-hand bone!
                val wpnAnimT = if (shotAnimTimer > 0f) (0.24f - shotAnimTimer).coerceAtLeast(0f) else animTime
                placeWeaponInHeroHand(
                    heroPool = heroSlot.first,
                    heroInstIdx = heroSlot.second,
                    fallbackX = px, fallbackY = heroY, fallbackZ = pz,
                    facingYaw = playerYaw,
                    weapon = sim.weapon,
                    growthScale = growthScale * (if (hasVehicle) 0.85f else 1.0f),
                    isFiring = shotAnimTimer > 0f,
                    animT = wpnAnimT,
                    tm = tm,
                    recordMuzzle = true,
                )
            }
        }

        // Active vehicle mount (0=buggy, 1=hovercraft, 2=tank, 3=mech)
        if (hasVehicle) {
            val vModel = when (sim.vehicleKind) {
                0 -> "buggy"
                1 -> "hovercraft"
                2 -> "tank"
                else -> "mech"
            }
            val vScale = (if (sim.vehicleKind == 3) 1.18f else 1.02f) * growthScale
            placeModel(vModel, 6, px, py + 0.04f, pz, vehYaw, vScale, vScale, vScale, tm, castShadows = true, receiveShadows = true)
        }

        // Route Echo Decoy Hologram (correct velocity-driven heading, base hero scale, non-shadow-casting!)
        if (sim.echo.isActive) {
            val ep = sim.echo.position
            val ey = groundY(ep.x, ep.y)
            if (!echoPosInit) {
                lastEchoX = ep.x
                lastEchoZ = ep.y
                echoYaw = playerYaw
                echoPosInit = true
            } else if (!combatFrozen) {
                val edx = ep.x - lastEchoX
                val edz = ep.y - lastEchoZ
                if (edx * edx + edz * edz > 0.0004f) {
                    val targetEchoYaw = atan2(edx, edz)
                    var eDiff = targetEchoYaw - echoYaw
                    while (eDiff > PI) eDiff -= (PI * 2.0).toFloat()
                    while (eDiff < -PI) eDiff += (PI * 2.0).toFloat()
                    echoYaw += eDiff * (1f - exp(-realDt * 12f))
                }
                lastEchoX = ep.x
                lastEchoZ = ep.y
            }
            val eRingSlot = placeModelSlot("hero_ring", 2, ep.x, ey + 0.16f, ep.y, -animTime * 2.2f, 1.12f * growthScale, 1f, 1.12f * growthScale, tm, castShadows = false, receiveShadows = false)
            if (eRingSlot != null) {
                tintPoolSlotEmissive(eRingSlot.first, eRingSlot.second, 0.44f, 0.36f, 1.0f, 2.5f)
            }
            val echoScale = heroBase * 1.00f * growthScale
            val echoSlot = placeModelSlot(sim.hero.model, 2, ep.x, ey + 0.06f, ep.y, echoYaw + heroYawOffset(sim.hero.model), echoScale, echoScale, echoScale, tm, castShadows = true, receiveShadows = true)
            if (echoSlot != null) {
                setInstanceShadows(echoSlot.first, echoSlot.second, castShadows = false, receiveShadows = false)
                applyCachedAnimation(echoSlot.first, echoSlot.second, CLIP_RUN, animTime)
            }
        } else {
            echoPosInit = false
        }

        // 4. Incoming Wave Portal Telegraph (crimson warning ring)
        sim.incomingWave?.let { wp ->
            val wy = groundY(wp.x, wp.y)
            val pulse = 1.30f + sin(animTime * 14f) * 0.18f
            val wSlot = placeModelSlot("vfx_ring", 24, wp.x, wy + 0.18f, wp.y, animTime * 3f, pulse, 1f, pulse, tm, castShadows = false, receiveShadows = false)
            if (wSlot != null) {
                tintPoolSlotEmissive(wSlot.first, wSlot.second, 1.0f, 0.22f, 0.28f, 2.6f)
            }
        }

        // 5. Rigged & Animated Enemies & Giant Battle-Mech Bosses + Exact Shape Danger Telegraphs
        for (e in sim.enemies) {
            val ex = e.position.x
            val ez = e.position.y
            val edx = ex - pxNow
            val edz = ez - pzNow
            if (!e.isBoss && edx * edx + edz * edz > enemyCullSq) continue

            val ey = groundY(ex, ez)
            val tg = e.telegraph
            val yaw = if (e.isBoss && e.telegraphActive && tg != null && (tg.shape == BossAttackShape.Corridor || tg.shape == BossAttackShape.Cross)) {
                atan2(tg.heading.x, tg.heading.y)
            } else {
                atan2(px - ex, pz - ez)
            }
            val modelName = when (e.kind) {
                ActorKind.Fast -> "enemy_fast"
                ActorKind.Armored -> "enemy_armored"
                ActorKind.Overlord -> "boss_overlord"
                ActorKind.Crystal -> "boss_crystal"
                ActorKind.Inferno -> "boss_inferno"
                else -> "enemy"
            }
            val scale = when (e.kind) {
                ActorKind.Overlord -> 0.48f
                ActorKind.Crystal -> 0.58f
                ActorKind.Inferno -> 0.60f
                ActorKind.Armored -> 1.26f
                ActorKind.Fast -> 1.14f
                else -> 1.12f
            }
            val hoverOff = if (e.kind == ActorKind.Fast) 0.24f + sin(animTime * 6.0f + e.id) * 0.16f else 0f
            val hitF = (e.hitFlash / 0.16f).coerceIn(0f, 1f)
            val sx = scale * (1f + 0.16f * hitF)
            val sy = scale * (1f - 0.11f * hitF)
            val cap = if (e.isBoss) 3 else 44
            val placedSlot = placeModelSlot(modelName, cap, ex, ey + hoverOff, ez, yaw, sx, sy, sx, tm, castShadows = true, receiveShadows = true)
            if (placedSlot != null) {
                val clipSlot = when {
                    e.isBoss && e.telegraphActive -> CLIP_ATTACK
                    else -> CLIP_RUN
                }
                applyCachedAnimation(placedSlot.first, placedSlot.second, clipSlot, animTime * 1.15f + (e.id % 13) * 0.37f)
            }

            if (e.isBoss && e.telegraphActive && tg != null) {
                val tx = tg.center.x
                val tz = tg.center.y
                val pulse = 0.94f + 0.06f * sin(animTime * 18f)
                when (tg.shape) {
                    BossAttackShape.Corridor -> {
                        val dirYaw = atan2(tg.heading.x, tg.heading.y)
                        val cx = tx + tg.heading.x * (tg.reach * 0.5f)
                        val cz = tz + tg.heading.y * (tg.reach * 0.5f)
                        val cy = groundY(cx, cz) + 0.18f
                        placeModel("boss_zone_rect", 8, cx, cy, cz, dirYaw, tg.halfWidth * pulse, 1f, tg.reach * 0.5f, tm, castShadows = false, receiveShadows = false)
                    }
                    BossAttackShape.Cross -> {
                        val dirYaw = atan2(tg.heading.x, tg.heading.y)
                        val ty = groundY(tx, tz) + 0.18f
                        placeModel("boss_zone_rect", 8, tx, ty, tz, dirYaw, tg.halfWidth * pulse, 1f, tg.reach, tm, castShadows = false, receiveShadows = false)
                        placeModel("boss_zone_rect", 8, tx, ty + 0.02f, tz, dirYaw + (PI * 0.5).toFloat(), tg.halfWidth * pulse, 1f, tg.reach, tm, castShadows = false, receiveShadows = false)
                    }
                    BossAttackShape.Ring -> {
                        val ty = groundY(tx, tz) + 0.18f
                        val r = tg.outer.coerceAtLeast(1.8f) * pulse
                        placeModel("boss_zone_ring", 8, tx, ty, tz, animTime * 1.2f, r, 1f, r, tm, castShadows = false, receiveShadows = false)
                    }
                    else -> {
                        val ty = groundY(tx, tz) + 0.18f
                        val r = max(tg.outer, tg.reach).coerceAtLeast(1.4f) * pulse
                        placeModel("boss_zone", 8, tx, ty, tz, animTime * 1.4f, r, 1f, r, tm, castShadows = false, receiveShadows = false)
                    }
                }
            }
        }

        // 6. Items (distance-culled Crates, XP Crystals, Fusion Cells, Parked Vehicles)
        for (item in sim.items) {
            val ix = item.position.x
            val iz = item.position.y
            val idx = ix - pxNow
            val idz = iz - pzNow
            if (idx * idx + idz * idz > itemCullSq) continue
            val iy = groundY(ix, iz)
            val bob = sin(animTime * 4.0f + item.id) * 0.10f
            when (item.kind) {
                ActorKind.Crate -> {
                    placeModel("crate", 32, ix, iy, iz, (item.id * 0.7f), 0.92f, 0.92f, 0.92f, tm, castShadows = true, receiveShadows = true)
                }
                ActorKind.Experience -> {
                    placeModel("xp_crystal", 48, ix, iy + 0.10f + bob * 0.6f, iz, animTime * 2.2f + item.id, 0.72f, 0.72f, 0.72f, tm, castShadows = false, receiveShadows = false)
                }
                ActorKind.FusionCell -> {
                    placeModel("fusion_cell", 16, ix, iy + 0.16f + bob, iz, animTime * 2.6f + item.id, 1.05f, 1.05f, 1.05f, tm, castShadows = false, receiveShadows = false)
                }
                ActorKind.Vehicle -> {
                    val vModel = when (item.variant) {
                        0 -> "buggy"
                        1 -> "hovercraft"
                        2 -> "tank"
                        else -> "mech"
                    }
                    val vScale = if (item.variant == 3) 1.18f else 1.02f
                    placeModel(vModel, 6, ix, iy + 0.06f, iz, animTime * 0.9f, vScale, vScale, vScale, tm, castShadows = true, receiveShadows = true)
                    val vRingSlot = placeModelSlot("vfx_ring", 24, ix, iy + 0.16f, iz, -animTime, 1.18f, 1f, 1.18f, tm, castShadows = false, receiveShadows = false)
                    if (vRingSlot != null) {
                        tintPoolSlotEmissive(vRingSlot.first, vRingSlot.second, 0.22f, 0.88f, 1.0f, 2.2f)
                    }
                }
                else -> {}
            }
        }

        // 7. 3D Pitch+Yaw Laser Tracer Beams & Purpose-Tinted Shockwave Rings (HDR Bloom!)
        val vfxDt = if (combatFrozen) 0f else realDt
        synchronized(beams) {
            val it = beams.iterator()
            while (it.hasNext()) {
                val fx = it.next()
                fx.age += vfxDt
                if (fx.age >= fx.life) {
                    it.remove()
                    continue
                }
                val dx = fx.x2 - fx.x1
                val dy = fx.y2 - fx.y1
                val dz = fx.z2 - fx.z1
                val len = sqrt(dx * dx + dy * dy + dz * dz).coerceAtLeast(0.1f)
                val horiz = hypot(dx, dz).coerceAtLeast(0.0001f)
                val mx = (fx.x1 + fx.x2) * 0.5f
                val my = (fx.y1 + fx.y2) * 0.5f
                val mz = (fx.z1 + fx.z2) * 0.5f
                val yaw = atan2(dx, dz)
                val pitch = -atan2(dy, horiz)
                val fade = (1f - fx.age / fx.life).coerceIn(0.16f, 1f)
                val beamSlot = placeModelSlotOriented(
                    "vfx_beam", 28, mx, my, mz, yaw, pitch,
                    fx.thickness * fade, fx.thickness * fade, len,
                    tm, castShadows = false, receiveShadows = false,
                )
                if (beamSlot != null) {
                    tintPoolSlotEmissive(beamSlot.first, beamSlot.second, fx.r, fx.g, fx.b, 1.2f + 2.6f * fade)
                }
            }
        }
        synchronized(rings) {
            val it = rings.iterator()
            while (it.hasNext()) {
                val fx = it.next()
                fx.age += vfxDt
                if (fx.age >= fx.life) {
                    it.remove()
                    continue
                }
                val progress = (fx.age / fx.life).coerceIn(0f, 1f)
                val fade = (1f - progress).coerceIn(0.1f, 1f)
                val r = (0.35f + min(fx.maxRadius * 0.58f, 2.4f) * progress)
                val ringSlot = placeModelSlot("vfx_ring", 24, fx.x, fx.y + 0.18f, fx.z, progress * 2.5f, r, 1f, r, tm, castShadows = false, receiveShadows = false)
                if (ringSlot != null) {
                    tintPoolSlotEmissive(ringSlot.first, ringSlot.second, fx.r, fx.g, fx.b, 0.8f + 2.4f * fade)
                }
            }
        }

        // 8. Diagonal Isometric Follow Camera
        if (!camInit) {
            camX = px
            camZ = pz
            camInit = true
        } else if (!combatFrozen) {
            val alpha = 1f - exp(-realDt * 8.5f)
            camX += (px - camX) * alpha
            camZ += (pz - camZ) * alpha
        }
        val sqShake = if (cameraShakeEnabled) shakeAmp * shakeAmp else 0f
        val shakeX = if (sqShake > 0.001f) (sin(shakeClock * 1.7f) + 0.5f * sin(shakeClock * 3.1f)) * sqShake * 0.42f else 0f
        val shakeZ = if (sqShake > 0.001f) (sin(shakeClock * 2.3f) + 0.5f * cos(shakeClock * 2.9f)) * sqShake * 0.42f else 0f
        val lookY = groundY(camX, camZ) + 0.85f
        camera?.lookAt(
            (camX - 10.8f + shakeX).toDouble(),
            (lookY + 15.8f).toDouble(),
            (camZ + 12.2f + shakeZ).toDouble(),
            (camX + shakeX * 0.4f).toDouble(),
            lookY.toDouble(),
            (camZ + shakeZ * 0.4f).toDouble(),
            0.0, 1.0, 0.0
        )
    }

    private fun tintPoolSlotEmissive(pool: PooledModel, idx: Int, r: Float, g: Float, b: Float, boost: Float) {
        val mats = pool.instanceMaterials[idx]
        val baseFlags = pool.hasBaseColor[idx]
        val emFlags = pool.hasEmissive[idx]
        // Convert sRGB color to linear space before HDR emissive boost!
        val lr = r.coerceIn(0f, 1f).pow(2.2f) * boost
        val lg = g.coerceIn(0f, 1f).pow(2.2f) * boost
        val lb = b.coerceIn(0f, 1f).pow(2.2f) * boost
        tmpFloat3[0] = lr
        tmpFloat3[1] = lg
        tmpFloat3[2] = lb
        for (i in mats.indices) {
            val mi = mats[i]
            if (baseFlags[i]) {
                mi.setParameter("baseColorFactor", Colors.RgbaType.SRGB, r, g, b, 1f)
            }
            if (emFlags[i]) {
                mi.setParameter("emissiveFactor", MaterialInstance.FloatElement.FLOAT3, tmpFloat3, 0, 1)
            }
        }
    }

    private fun setInstanceShadows(pool: PooledModel, idx: Int, castShadows: Boolean, receiveShadows: Boolean) {
        val rm = engine?.renderableManager ?: return
        val entities = pool.instances[idx].entities
        for (entity in entities) {
            val ri = rm.getInstance(entity)
            if (ri != 0) {
                rm.setCastShadows(ri, castShadows)
                rm.setReceiveShadows(ri, receiveShadows)
            }
        }
    }

    private fun biomeFallbackProp(biome: Int): String = when (biome) {
        0 -> "forest"
        1 -> "city"
        2 -> "desert"
        3 -> "ice"
        else -> "volcano"
    }

    private fun applyCachedAnimation(
        pool: PooledModel,
        idx: Int,
        clipSlot: Int,
        timeSec: Float,
        stopAtEnd: Boolean = false,
    ) {
        if (!pool.hasAnimations) return
        val chosen = pool.clipIndices[clipSlot]
        if (chosen < 0) return
        val animator = pool.instances[idx].animator
        val dur = pool.clipDurations[clipSlot]
        val t = if (stopAtEnd) min(timeSec, dur) else (timeSec % dur)
        animator.applyAnimation(chosen, t)
        animator.updateBoneMatrices()
    }

    private fun placeModel(
        modelKey: String,
        poolCap: Int,
        x: Float,
        y: Float,
        z: Float,
        yawRad: Float,
        sx: Float,
        sy: Float,
        sz: Float,
        tm: TransformManager,
        castShadows: Boolean,
        receiveShadows: Boolean,
    ): FilamentInstance? {
        val slot = placeModelSlot(modelKey, poolCap, x, y, z, yawRad, sx, sy, sz, tm, castShadows, receiveShadows)
        return slot?.first?.instances?.get(slot.second)
    }

    private fun placeModelSlot(
        modelKey: String,
        poolCap: Int,
        x: Float,
        y: Float,
        z: Float,
        yawRad: Float,
        sx: Float,
        sy: Float,
        sz: Float,
        tm: TransformManager,
        castShadows: Boolean,
        receiveShadows: Boolean,
    ): Pair<PooledModel, Int>? {
        val pool = getOrLoadPool(modelKey, poolCap, castShadows, receiveShadows) ?: return null
        if (pool.usedThisFrame >= pool.instances.size) return null
        val idx = pool.usedThisFrame++
        val inst = pool.instances[idx]
        if (!pool.inScene[idx]) {
            scene?.addEntities(inst.entities)
            pool.inScene[idx] = true
        }
        val ti = tm.getInstance(inst.root)
        if (ti != 0) {
            Matrix.setIdentityM(matTrans, 0)
            Matrix.translateM(matTrans, 0, x, y, z)
            Matrix.setRotateM(matRot, 0, (yawRad * 180.0 / PI).toFloat(), 0f, 1f, 0f)
            Matrix.multiplyMM(matOut, 0, matTrans, 0, matRot, 0)
            Matrix.scaleM(matOut, 0, sx, sy, sz)
            tm.setTransform(ti, matOut)
        }
        return pool to idx
    }

    private fun placeModelSlotOriented(
        modelKey: String,
        poolCap: Int,
        x: Float,
        y: Float,
        z: Float,
        yawRad: Float,
        pitchRad: Float,
        sx: Float,
        sy: Float,
        sz: Float,
        tm: TransformManager,
        castShadows: Boolean,
        receiveShadows: Boolean,
    ): Pair<PooledModel, Int>? {
        val pool = getOrLoadPool(modelKey, poolCap, castShadows, receiveShadows) ?: return null
        if (pool.usedThisFrame >= pool.instances.size) return null
        val idx = pool.usedThisFrame++
        val inst = pool.instances[idx]
        if (!pool.inScene[idx]) {
            scene?.addEntities(inst.entities)
            pool.inScene[idx] = true
        }
        val ti = tm.getInstance(inst.root)
        if (ti != 0) {
            Matrix.setIdentityM(matOut, 0)
            Matrix.translateM(matOut, 0, x, y, z)
            Matrix.rotateM(matOut, 0, (yawRad * 180.0 / PI).toFloat(), 0f, 1f, 0f)
            Matrix.rotateM(matOut, 0, (pitchRad * 180.0 / PI).toFloat(), 1f, 0f, 0f)
            Matrix.scaleM(matOut, 0, sx, sy, sz)
            tm.setTransform(ti, matOut)
        }
        return pool to idx
    }

    private fun canonicalPoolCap(modelKey: String, requestedCap: Int): Int {
        // Prevent Hub showcase from ever capping shared combat pools to tiny sizes!
        val minCombatCap = when {
            modelKey.startsWith("arena_") -> 28
            modelKey == "tree" -> 48
            modelKey == "grass_forest" -> 84
            modelKey == "grass_fern" -> 32
            modelKey == "grass_urban" -> 36
            modelKey == "grass_desert" -> 44
            modelKey == "crystal_glacier" -> 32
            modelKey == "ember_volcano" -> 32
            modelKey == "rock" || modelKey == "ruin" ||
                modelKey == "cactus" || modelKey == "ice_spire" || modelKey == "lava_vent" ||
                modelKey == "forest" || modelKey == "city" || modelKey == "desert" ||
                modelKey == "ice" || modelKey == "volcano" -> 36
            modelKey == "hero_ring" -> 2
            modelKey == "vfx_ring" -> 40
            modelKey == "vfx_beam" -> 42
            modelKey == "bld_conyard" -> 1
            modelKey == "bld_power" || modelKey == "bld_refinery" || modelKey == "bld_repair" ||
                modelKey == "bld_radar" || modelKey == "bld_harvester" || modelKey == "ore_node" -> 4
            modelKey == "bld_pillbox" || modelKey == "bld_tesla" || modelKey == "bld_prism" || modelKey == "bld_wall" -> 8
            modelKey == "boss_zone" || modelKey == "boss_zone_rect" || modelKey == "boss_zone_ring" -> 8
            modelKey == "crate" -> 32
            modelKey == "xp_crystal" -> 48
            modelKey == "fusion_cell" -> 16
            modelKey == "buggy" || modelKey == "hovercraft" || modelKey == "tank" || modelKey == "mech" -> 6
            modelKey.startsWith("wpn_") -> 2
            modelKey.startsWith("case_") -> 1
            modelKey == "hub_pedestal" || modelKey.startsWith("ground_") -> 1
            modelKey.startsWith("boss_") -> 3
            modelKey.startsWith("enemy") -> 44
            else -> 2 // Heroes need 2 instances (Player + Route Echo hologram!)
        }
        return max(requestedCap, minCombatCap)
    }

    private fun resolveClipIndex(names: Array<String>, keywords: Array<String>): Int {
        for (kw in keywords) {
            for (i in names.indices) {
                val n = names[i]
                if (n.equals(kw, ignoreCase = true) || n.endsWith("|$kw", ignoreCase = true)) {
                    return i
                }
            }
            for (i in names.indices) {
                if (names[i].contains(kw, ignoreCase = true)) {
                    return i
                }
            }
        }
        return if (names.isNotEmpty()) 0 else -1
    }

    private fun getOrLoadPool(
        modelKey: String,
        capacity: Int,
        castShadows: Boolean,
        receiveShadows: Boolean,
    ): PooledModel? {
        pools[modelKey]?.let { return it }
        if (failedModels.contains(modelKey)) return null
        val loader = assetLoader ?: return null
        val resLoader = resourceLoader ?: return null
        val eng = engine ?: return null

        val bytes = runCatching {
            context.assets.open("models/$modelKey.glb").use { it.readBytes() }
        }.getOrNull()
        if (bytes == null) {
            failedModels.add(modelKey)
            return null
        }

        val finalCap = canonicalPoolCap(modelKey, capacity)
        return runCatching {
            val buffer = ByteBuffer.allocateDirect(bytes.size).put(bytes).apply { flip() }
            val instances = arrayOfNulls<FilamentInstance>(finalCap.coerceAtLeast(1))
            val asset = loader.createInstancedAsset(buffer, instances) ?: return@runCatching null
            resLoader.loadResources(asset)
            asset.releaseSourceData()

            val rm = eng.renderableManager
            val nonNull = instances.filterNotNull().toTypedArray()
            val instMats = Array(nonNull.size) { i -> nonNull[i].materialInstances }
            val hasBase = Array(nonNull.size) { i ->
                BooleanArray(instMats[i].size) { j -> instMats[i][j].material.hasParameter("baseColorFactor") }
            }
            val hasEm = Array(nonNull.size) { i ->
                BooleanArray(instMats[i].size) { j -> instMats[i][j].material.hasParameter("emissiveFactor") }
            }

            for (inst in nonNull) {
                for (entity in inst.entities) {
                    val ri = rm.getInstance(entity)
                    if (ri != 0) {
                        rm.setCastShadows(ri, castShadows)
                        rm.setReceiveShadows(ri, receiveShadows)
                    }
                }
            }

            // Pre-resolve animation clip indices & durations ONCE at load time (zero hot-loop string lookups!)
            val clipIndices = IntArray(CLIP_SLOT_COUNT) { -1 }
            val clipDurations = FloatArray(CLIP_SLOT_COUNT) { 0.1f }
            var hasAnims = false
            if (nonNull.isNotEmpty()) {
                val anim = nonNull[0].animator
                val count = anim.animationCount
                if (count > 0) {
                    hasAnims = true
                    val names = Array(count) { i -> anim.getAnimationName(i) }
                    for (slot in 0 until CLIP_SLOT_COUNT) {
                        val ci = resolveClipIndex(names, CLIP_KEYWORDS[slot])
                        clipIndices[slot] = ci
                        if (ci >= 0) {
                            clipDurations[slot] = anim.getAnimationDuration(ci).coerceAtLeast(0.1f)
                        }
                    }
                }
            }

            // Resolve right-hand bone entity per instance for live modular 3D weapon attachment!
            val handBones = IntArray(nonNull.size) { 0 }
            for (idx in nonNull.indices) {
                val ents = nonNull[idx].entities
                var found = 0
                for (bName in HAND_BONE_PRIORITY) {
                    for (e in ents) {
                        val n = asset.getName(e)
                        if (n != null && n.equals(bName, ignoreCase = true)) {
                            found = e
                            break
                        }
                    }
                    if (found != 0) break
                }
                handBones[idx] = found
            }

            PooledModel(
                asset = asset,
                instances = nonNull,
                inScene = BooleanArray(nonNull.size),
                instanceMaterials = instMats,
                hasBaseColor = hasBase,
                hasEmissive = hasEm,
                clipIndices = clipIndices,
                clipDurations = clipDurations,
                hasAnimations = hasAnims,
                handBoneEntities = handBones,
                usedThisFrame = 0,
                castShadows = castShadows,
                receiveShadows = receiveShadows,
            )
        }.onSuccess { pool ->
            if (pool != null) pools[modelKey] = pool else failedModels.add(modelKey)
        }.onFailure {
            failedModels.add(modelKey)
        }.getOrNull()
    }

    fun detach() {
        stopLoop()
        attachedSurfaceView = null
        val eng = engine ?: return
        uiHelper?.detach()
        uiHelper = null

        val scn = scene
        for (pool in pools.values) {
            for (i in pool.instances.indices) {
                if (pool.inScene[i]) scn?.removeEntities(pool.instances[i].entities)
            }
            assetLoader?.destroyAsset(pool.asset)
        }
        pools.clear()
        failedModels.clear()

        val lm = eng.lightManager
        scn?.removeEntity(sunLightEntity)
        scn?.removeEntity(rimLightEntity)
        scn?.removeEntity(bounceLightEntity)
        if (lm.hasComponent(sunLightEntity)) lm.destroy(sunLightEntity)
        if (lm.hasComponent(rimLightEntity)) lm.destroy(rimLightEntity)
        if (lm.hasComponent(bounceLightEntity)) lm.destroy(bounceLightEntity)
        EntityManager.get().destroy(sunLightEntity)
        EntityManager.get().destroy(rimLightEntity)
        EntityManager.get().destroy(bounceLightEntity)

        skybox?.let { eng.destroySkybox(it) }; skybox = null
        indirectLight?.let { eng.destroyIndirectLight(it) }; indirectLight = null
        colorGrading?.let { eng.destroyColorGrading(it) }; colorGrading = null

        resourceLoader?.destroy(); resourceLoader = null
        assetLoader?.destroy(); assetLoader = null
        materialProvider?.destroyMaterials()
        materialProvider?.destroy(); materialProvider = null

        view?.scene = null
        view?.camera = null
        swapChain?.let { eng.destroySwapChain(it) }; swapChain = null
        view?.let { eng.destroyView(it) }; view = null
        scene?.let { eng.destroyScene(it) }; scene = null
        renderer?.let { eng.destroyRenderer(it) }; renderer = null
        if (cameraEntity != 0) {
            eng.destroyCameraComponent(cameraEntity)
            EntityManager.get().destroy(cameraEntity)
            cameraEntity = 0
        }
        camera = null
        eng.flushAndWait()
        eng.destroy()
        engine = null
    }
}
