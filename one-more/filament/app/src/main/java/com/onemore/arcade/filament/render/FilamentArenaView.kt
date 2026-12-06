package com.onemore.arcade.filament.render

import android.content.Context
import android.opengl.Matrix
import android.view.Choreographer
import android.view.Surface
import android.view.SurfaceView
import com.google.android.filament.Camera
import com.google.android.filament.ColorGrading
import com.google.android.filament.Engine
import com.google.android.filament.EntityManager
import com.google.android.filament.IndirectLight
import com.google.android.filament.LightManager
import com.google.android.filament.Renderer
import com.google.android.filament.Scene
import com.google.android.filament.Skybox
import com.google.android.filament.SwapChain
import com.google.android.filament.Texture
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
import com.onemore.arcade.filament.core.ArenaObstacle
import com.onemore.arcade.filament.core.BossAttackShape
import com.onemore.arcade.filament.core.Catalog
import com.onemore.arcade.filament.core.RunSimulation
import com.onemore.arcade.filament.core.TerrainHeight
import com.onemore.arcade.filament.core.Vec2
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

data class BeamFx(
    val x1: Float, val y1: Float, val z1: Float,
    val x2: Float, val y2: Float, val z2: Float,
    var age: Float = 0f,
    val life: Float = 0.14f,
    val thickness: Float = 1.0f,
)

data class RingFx(
    val x: Float, val y: Float, val z: Float,
    val maxRadius: Float,
    var age: Float = 0f,
    val life: Float = 0.34f,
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
    }

    private data class BiomeTheme(
        val sky: FloatArray,
        val fog: FloatArray,
        val sunColor: FloatArray,
        val sunIntensity: Float,
        val sunDir: FloatArray,
        val rimColor: FloatArray,
        val rimIntensity: Float,
        val iblSh: FloatArray,
        val iblIntensity: Float,
        val exposure: Float,
        val contrast: Float,
        val saturation: Float,
        val fogDist: Float,
        val fogDensity: Float,
    )

    private val biomeThemes = arrayOf(
        // 0: Forest Crossing — natural warm late-afternoon woodland sun + soft forest mist (organic, zero neon green)
        BiomeTheme(
            sky = floatArrayOf(0.15f, 0.20f, 0.17f, 1f),
            fog = floatArrayOf(0.24f, 0.28f, 0.23f),
            sunColor = floatArrayOf(1.0f, 0.91f, 0.76f),
            sunIntensity = 110000f,
            sunDir = norm3(0.56f, -0.78f, -0.36f),
            rimColor = floatArrayOf(0.62f, 0.78f, 0.92f),
            rimIntensity = 24000f,
            iblSh = shBands(0.44f, 0.47f, 0.41f, 0.16f, 0.19f, 0.22f),
            iblIntensity = 34000f,
            exposure = 0.06f, contrast = 1.07f, saturation = 0.98f,
            fogDist = 29f, fogDensity = 0.0085f,
        ),
        // 1: City Depot — warm amber late-day sun + cool slate asphalt shadow (depot-combat.png)
        BiomeTheme(
            sky = floatArrayOf(0.10f, 0.13f, 0.18f, 1f),
            fog = floatArrayOf(0.18f, 0.22f, 0.28f),
            sunColor = floatArrayOf(1.0f, 0.86f, 0.66f),
            sunIntensity = 122000f,
            sunDir = norm3(0.58f, -0.78f, -0.36f),
            rimColor = floatArrayOf(0.45f, 0.72f, 1.0f),
            rimIntensity = 32000f,
            iblSh = shBands(0.42f, 0.48f, 0.56f, 0.22f, 0.19f, 0.15f),
            iblIntensity = 38000f,
            exposure = 0.16f, contrast = 1.11f, saturation = 1.08f,
            fogDist = 28f, fogDensity = 0.011f,
        ),
        // 2: Solar Desert — crisp desert gold sun + warm ochre bounce
        BiomeTheme(
            sky = floatArrayOf(0.22f, 0.16f, 0.11f, 1f),
            fog = floatArrayOf(0.38f, 0.28f, 0.19f),
            sunColor = floatArrayOf(1.0f, 0.88f, 0.64f),
            sunIntensity = 132000f,
            sunDir = norm3(0.50f, -0.84f, -0.32f),
            rimColor = floatArrayOf(0.95f, 0.74f, 0.52f),
            rimIntensity = 26000f,
            iblSh = shBands(0.62f, 0.50f, 0.36f, 0.24f, 0.18f, 0.12f),
            iblIntensity = 39000f,
            exposure = 0.08f, contrast = 1.10f, saturation = 1.14f,
            fogDist = 25f, fogDensity = 0.013f,
        ),
        // 3: Glacial Shelf — bright arctic blue-white sun + cyan glacial rim
        BiomeTheme(
            sky = floatArrayOf(0.11f, 0.19f, 0.26f, 1f),
            fog = floatArrayOf(0.22f, 0.34f, 0.44f),
            sunColor = floatArrayOf(0.92f, 0.96f, 1.0f),
            sunIntensity = 124000f,
            sunDir = norm3(0.46f, -0.80f, -0.44f),
            rimColor = floatArrayOf(0.38f, 0.82f, 1.0f),
            rimIntensity = 36000f,
            iblSh = shBands(0.46f, 0.62f, 0.74f, 0.16f, 0.26f, 0.34f),
            iblIntensity = 42000f,
            exposure = 0.06f, contrast = 1.09f, saturation = 1.10f,
            fogDist = 24f, fogDensity = 0.014f,
        ),
        // 4: Volcano Core — ember magma rim + smoky basalt shadows + high bloom
        BiomeTheme(
            sky = floatArrayOf(0.14f, 0.06f, 0.05f, 1f),
            fog = floatArrayOf(0.24f, 0.10f, 0.08f),
            sunColor = floatArrayOf(1.0f, 0.72f, 0.44f),
            sunIntensity = 112000f,
            sunDir = norm3(0.48f, -0.76f, -0.42f),
            rimColor = floatArrayOf(1.0f, 0.34f, 0.12f),
            rimIntensity = 48000f,
            iblSh = shBands(0.56f, 0.28f, 0.20f, 0.32f, 0.12f, 0.08f),
            iblIntensity = 36000f,
            exposure = 0.15f, contrast = 1.14f, saturation = 1.16f,
            fogDist = 22f, fogDensity = 0.016f,
        ),
    )

    private fun norm3(x: Float, y: Float, z: Float): FloatArray {
        val len = sqrt(x * x + y * y + z * z).coerceAtLeast(0.0001f)
        return floatArrayOf(x / len, y / len, z / len)
    }

    private fun shBands(r0: Float, g0: Float, b0: Float, r1: Float, g1: Float, b1: Float): FloatArray = floatArrayOf(
        r0, g0, b0,
        r1 * 0.4f, g1 * 0.4f, b1 * 0.4f,
        r1, g1, b1,
        r1 * 0.2f, g1 * 0.2f, b1 * 0.2f,
        0f, 0f, 0f,
        0f, 0f, 0f,
        0f, 0f, 0f,
        0f, 0f, 0f,
        0f, 0f, 0f,
    )

    private class PooledModel(
        val asset: FilamentAsset,
        val instances: Array<FilamentInstance>,
        val inScene: BooleanArray,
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
    private var actionLightEntity: Int = 0
    private var bossLightEntity: Int = 0
    private var actionLightActive: Boolean = false
    private var bossLightActive: Boolean = false
    private var flashTimer: Float = 0f
    private var flashMaxLife: Float = 0.14f
    private var flashX: Float = 0f
    private var flashY: Float = 1f
    private var flashZ: Float = 0f
    private var flashR: Float = 1f
    private var flashG: Float = 0.82f
    private var flashB: Float = 0.42f
    private var flashPower: Float = 26000f

    private var skybox: Skybox? = null
    private var indirectLight: IndirectLight? = null
    private var iblTexture: Texture? = null
    private var colorGrading: ColorGrading? = null

    private val pools = HashMap<String, PooledModel>()
    private val failedModels = HashSet<String>()
    private val matTrans = FloatArray(16)
    private val matRot = FloatArray(16)
    private val matOut = FloatArray(16)

    // Dynamic scene state driven by MainActivity
    @Volatile var simulation: RunSimulation? = null
    @Volatile var activeBiome: Int = 1
    @Volatile var showcaseHeroId: Int = 0
    @Volatile var isInCombat: Boolean = false
    @Volatile var qualityTier: Int = 2 // 0=Low, 1=High, 2=Max
    @Volatile var rayTracingEnabled: Boolean = true // SSR + SSCT Cone-Traced Contact Shadows + Dynamic Point Lights
    @Volatile var dynamicResEnabled: Boolean = true // Native Filament Dynamic Resolution Scaling
    @Volatile var targetFps: Int = 60
    @Volatile var useBlenderArenas: Boolean = true

    private var appliedBiome = -1
    private var appliedQuality = -1
    private var appliedRayTracing = false
    private var appliedDynRes = false
    private var cachedDecorRunId = ""
    private var cachedDecor: List<DecorPlaced> = emptyList()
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
    private var attachedSurfaceView: SurfaceView? = null
    private var choreographerRunning = false
    private var lastFrameNanos = 0L
    private var fpsSmooth = 60f
    private var camX = 0f
    private var camZ = 0f
    private var camInit = false
    private var shakeAmp = 0f
    private var showcaseTime = 0f
    private var animTime = 0f
    private var lastPlayerX = 0f
    private var lastPlayerZ = 0f
    private var hurtAnimTimer = 0f
    private var shotAnimTimer = 0f
    private var visualYaw = 0f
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
        // Outer perimeter ring framing the true 72m arena boundary
        val perimCount = if (biome == 0) 96 else 44
        for (i in 0 until perimCount) {
            val side = i % 4
            val t = ((i / 4).toFloat() / (perimCount / 4).coerceAtLeast(1)) * 2f - 1f
            val jitter = (rng.nextFloat() - 0.5f) * 4.5f
            val edge = 73.5f + rng.nextFloat() * 7.5f
            val (x, z) = when (side) {
                0 -> (t * 74f + jitter) to -edge
                1 -> (t * 74f + jitter) to edge
                2 -> -edge to (t * 74f + jitter)
                else -> edge to (t * 74f + jitter)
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
            list.add(DecorProp(model, x.coerceIn(-83f, 83f), z.coerceIn(-83f, 83f), yaw, scale))
        }
        // Natural woodland pine & rock scatter in outer clearing (radius 44..69m) for Forest & biomes
        val scatterCount = if (biome == 0) 48 else 18
        for (i in 0 until scatterCount) {
            val ang = (i.toFloat() / scatterCount) * (PI * 2.0).toFloat() + rng.nextFloat() * 0.25f
            val rad = 44f + rng.nextFloat() * 24f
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
        return list
    }

    private val beams = ArrayList<BeamFx>(32)
    private val rings = ArrayList<RingFx>(24)

    fun triggerHurtAnim() {
        hurtAnimTimer = 0.28f
        addShake(0.42f)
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
        actionLightEntity = EntityManager.get().create()
        bossLightEntity = EntityManager.get().create()
        actionLightActive = false
        bossLightActive = false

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

    fun addBeam(x1: Float, y1: Float, z1: Float, x2: Float, y2: Float, z2: Float, thickness: Float = 1.0f) {
        synchronized(beams) {
            if (beams.size >= 24) beams.removeAt(0)
            beams.add(BeamFx(x1, y1, z1, x2, y2, z2, 0f, 0.13f, thickness))
        }
        shotAnimTimer = 0.24f
        triggerPointFlash(
            x = (x1 + x2) * 0.5f,
            y = max(y1, y2) + 0.3f,
            z = (z1 + z2) * 0.5f,
            r = if (thickness > 1.2f) 0.35f else 1.0f,
            g = if (thickness > 1.2f) 0.90f else 0.80f,
            b = if (thickness > 1.2f) 1.0f else 0.36f,
            power = if (thickness > 1.2f) 36000f else 22000f,
            life = 0.11f,
        )
    }

    fun addRing(x: Float, y: Float, z: Float, radius: Float) {
        synchronized(rings) {
            if (rings.size >= 16) rings.removeAt(0)
            rings.add(RingFx(x, y, z, radius.coerceAtLeast(1.4f), 0f, 0.36f))
        }
        triggerPointFlash(x, y + 1.2f, z, 1.0f, 0.62f, 0.22f, 48000f * (radius / 2.5f).coerceIn(0.8f, 2.2f), 0.22f)
    }

    private fun triggerPointFlash(x: Float, y: Float, z: Float, r: Float, g: Float, b: Float, power: Float, life: Float) {
        flashX = x; flashY = y; flashZ = z
        flashR = r; flashG = g; flashB = b
        flashPower = power
        flashMaxLife = life
        flashTimer = life
    }

    fun addShake(amount: Float) {
        shakeAmp = max(shakeAmp, amount.coerceIn(0f, 0.9f))
    }

    fun resetCamera() {
        camInit = false
    }

    override fun doFrame(frameTimeNanos: Long) {
        if (!choreographerRunning) return
        Choreographer.getInstance().postFrameCallback(this)

        val dtRaw = if (lastFrameNanos == 0L) 1f / 60f else (frameTimeNanos - lastFrameNanos) / 1_000_000_000f
        if (targetFps in 24..90 && lastFrameNanos != 0L && dtRaw < (1f / targetFps) * 0.88f) {
            return
        }
        lastFrameNanos = frameTimeNanos
        val dt = dtRaw.coerceIn(0.001f, 0.05f)
        val instFps = (1f / dtRaw.coerceAtLeast(0.004f)).coerceIn(1f, 144f)
        fpsSmooth = fpsSmooth * 0.90f + instFps * 0.10f
        animTime += dt
        showcaseTime += dt
        if (shotAnimTimer > 0f) shotAnimTimer = max(0f, shotAnimTimer - dt)
        if (hurtAnimTimer > 0f) hurtAnimTimer = max(0f, hurtAnimTimer - dt)
        if (aimOverrideTimer > 0f) aimOverrideTimer = max(0f, aimOverrideTimer - dt)
        if (flashTimer > 0f) flashTimer = max(0f, flashTimer - dt)
        if (shakeAmp > 0f) shakeAmp = max(0f, shakeAmp - dt * 2.4f)

        onFrameStep(dt, fpsSmooth)

        val eng = engine ?: return
        val ren = renderer ?: return
        val sc = swapChain ?: return
        val v = view ?: return
        if (uiHelper?.isReadyToRender != true) return

        val desiredBiome = simulation?.biome ?: activeBiome
        if (desiredBiome != appliedBiome ||
            qualityTier != appliedQuality ||
            rayTracingEnabled != appliedRayTracing ||
            dynamicResEnabled != appliedDynRes
        ) {
            applyBiomeAndQuality(desiredBiome, qualityTier)
        }

        updateScene(dt)

        if (ren.beginFrame(sc, frameTimeNanos)) {
            ren.render(v)
            ren.endFrame()
            if (!notifiedBootOk && ++renderedFrames >= 3) {
                notifiedBootOk = true
                onFirstFramesOk()
            }
        }
    }

    private fun buildBiomeIblCubemap(eng: Engine, theme: BiomeTheme): Texture? = runCatching {
        val fmt = Texture.InternalFormat.RGBA8
        if (!Texture.isTextureFormatSupported(eng, fmt) ||
            !Texture.isTextureFormatMipmappable(eng, fmt) ||
            !Texture.validatePixelFormatAndType(fmt, Texture.Format.RGBA, Texture.Type.UBYTE)
        ) {
            return null
        }
        val baseSize = 32
        val levels = 6 // 32, 16, 8, 4, 2, 1
        val tex = Texture.Builder()
            .width(baseSize)
            .height(baseSize)
            .levels(levels)
            .sampler(Texture.Sampler.SAMPLER_CUBEMAP)
            .format(fmt)
            .usage(Texture.Usage.DEFAULT or Texture.Usage.GEN_MIPMAPPABLE)
            .build(eng)

        val sx = -theme.sunDir[0]
        val sy = -theme.sunDir[1]
        val sz = -theme.sunDir[2]
        val skyR = theme.sky[0] * 1.9f + 0.12f
        val skyG = theme.sky[1] * 1.9f + 0.14f
        val skyB = theme.sky[2] * 1.9f + 0.16f
        val horR = theme.fog[0] * 1.7f + theme.sunColor[0] * 0.22f
        val horG = theme.fog[1] * 1.7f + theme.sunColor[1] * 0.20f
        val horB = theme.fog[2] * 1.7f + theme.sunColor[2] * 0.16f
        val gndR = theme.fog[0] * 0.36f
        val gndG = theme.fog[1] * 0.36f
        val gndB = theme.fog[2] * 0.34f

        for (level in 0 until levels) {
            val szMip = (baseSize shr level).coerceAtLeast(1)
            val rough = level.toFloat() / (levels - 1).toFloat()
            val discPow = 120.0 * Math.pow(1.0 - rough * 0.88, 2.2) + 2.5
            val discGain = (1.65f * (1f - rough * 0.72f))
            val haloPow = 10.0 * (1.0 - rough * 0.75) + 1.5
            val haloGain = 0.55f * (1f - rough * 0.45f)

            val buf = ByteBuffer.allocateDirect(szMip * szMip * 4 * 6)
            for (face in 0 until 6) {
                for (y in 0 until szMip) {
                    val vv = (y + 0.5f) / szMip * 2f - 1f
                    for (x in 0 until szMip) {
                        val uu = (x + 0.5f) / szMip * 2f - 1f
                        var dx = 0f; var dy = 0f; var dz = 0f
                        when (face) {
                            0 -> { dx = 1f; dy = -vv; dz = -uu }
                            1 -> { dx = -1f; dy = -vv; dz = uu }
                            2 -> { dx = uu; dy = 1f; dz = vv }
                            3 -> { dx = uu; dy = -1f; dz = -vv }
                            4 -> { dx = uu; dy = -vv; dz = 1f }
                            else -> { dx = -uu; dy = -vv; dz = -1f }
                        }
                        val invL = 1f / sqrt(dx * dx + dy * dy + dz * dz)
                        dx *= invL; dy *= invL; dz *= invL

                        var r: Float; var g: Float; var b: Float
                        if (dy >= 0f) {
                            val t = Math.pow(dy.toDouble(), 0.6).toFloat()
                            r = horR * (1f - t) + skyR * t
                            g = horG * (1f - t) + skyG * t
                            b = horB * (1f - t) + skyB * t
                        } else {
                            val t = (-dy).coerceIn(0f, 1f)
                            r = horR * (1f - t) + gndR * t
                            g = horG * (1f - t) + gndG * t
                            b = horB * (1f - t) + gndB * t
                        }
                        val sunDot = (dx * sx + dy * sy + dz * sz).coerceAtLeast(0f)
                        val halo = Math.pow(sunDot.toDouble(), haloPow).toFloat() * haloGain
                        val disc = Math.pow(sunDot.toDouble(), discPow).toFloat() * discGain
                        r += theme.sunColor[0] * (halo + disc)
                        g += theme.sunColor[1] * (halo + disc)
                        b += theme.sunColor[2] * (halo + disc)

                        // Soft Reinhard compression into 0..255 sRGB-like byte range
                        val br = ((r / (1f + r * 0.45f)).coerceIn(0f, 1f) * 255f).toInt().toByte()
                        val bg = ((g / (1f + g * 0.45f)).coerceIn(0f, 1f) * 255f).toInt().toByte()
                        val bb = ((b / (1f + b * 0.45f)).coerceIn(0f, 1f) * 255f).toInt().toByte()
                        buf.put(br); buf.put(bg); buf.put(bb); buf.put(255.toByte())
                    }
                }
            }
            buf.flip()
            val pbd = Texture.PixelBufferDescriptor(buf, Texture.Format.RGBA, Texture.Type.UBYTE)
            tex.setImage(eng, level, 0, 0, 0, szMip, szMip, 6, pbd)
        }
        tex
    }.getOrNull()

    private fun applyBiomeAndQuality(biomeIdx: Int, quality: Int) {
        val eng = engine ?: return
        val scn = scene ?: return
        val v = view ?: return
        appliedBiome = biomeIdx.coerceIn(0, biomeThemes.lastIndex)
        appliedQuality = quality.coerceIn(0, 2)
        appliedRayTracing = rayTracingEnabled
        appliedDynRes = dynamicResEnabled
        val theme = biomeThemes[appliedBiome]

        // 1. Skybox & Prefiltered Specular HDR IBL Cubemap + 3-Band SH Irradiance
        skybox?.let { eng.destroySkybox(it) }
        skybox = Skybox.Builder()
            .color(theme.sky[0], theme.sky[1], theme.sky[2], 1f)
            .build(eng)
        scn.skybox = skybox

        indirectLight?.let { eng.destroyIndirectLight(it) }
        iblTexture?.let { eng.destroyTexture(it) }
        iblTexture = if (appliedQuality >= 1) buildBiomeIblCubemap(eng, theme) else null
        val iblBuilder = IndirectLight.Builder()
            .irradiance(3, theme.iblSh)
            .intensity(theme.iblIntensity)
        iblTexture?.let { iblBuilder.reflections(it) }
        indirectLight = iblBuilder.build(eng)
        scn.indirectLight = indirectLight

        val flOk = eng.activeFeatureLevel.ordinal >= Engine.FeatureLevel.FEATURE_LEVEL_1.ordinal
        val canRgba16f = Texture.isTextureFormatSupported(eng, Texture.InternalFormat.RGBA16F) &&
            Texture.isTextureFormatMipmappable(eng, Texture.InternalFormat.RGBA16F)
        val rtActive = appliedRayTracing && appliedQuality >= 1 && flOk

        // 2. Key Sun Light with Soft PCF Shadows + Contact Shadows + Rim Light
        scn.removeEntity(sunLightEntity)
        scn.removeEntity(rimLightEntity)
        val shadowOpts = LightManager.ShadowOptions().apply {
            mapSize = if (appliedQuality >= 2) 2048 else 1024
            shadowCascades = if (appliedQuality >= 1) 2 else 1
            constantBias = 0.0012f
            normalBias = 1.0f
            shadowFar = 46f
            stable = true
            screenSpaceContactShadows = rtActive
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

        // 4. Shadows (proven mobile-safe PCF + SoftShadowOptions), HDR Bloom, guarded SSR, SAO+SSCT Ray Tracing, Dynamic Resolution
        v.setShadowingEnabled(true)
        v.setShadowType(View.ShadowType.PCF)
        v.softShadowOptions = View.SoftShadowOptions().apply {
            penumbraScale = 1.4f
            penumbraRatioScale = 1.6f
        }
        v.isPostProcessingEnabled = true
        v.antiAliasing = View.AntiAliasing.FXAA
        v.dithering = View.Dithering.TEMPORAL

        v.renderQuality = View.RenderQuality().apply {
            hdrColorBuffer = if (appliedQuality >= 2 && canRgba16f) View.QualityLevel.HIGH else View.QualityLevel.MEDIUM
        }

        // Screen-Space Ray-Marched Reflections (SSR): ONLY enable if GPU natively supports mipmappable RGBA16F
        v.screenSpaceReflectionsOptions = View.ScreenSpaceReflectionsOptions().apply {
            enabled = rtActive && canRgba16f && appliedQuality >= 2
            thickness = 0.14f
            bias = 0.02f
            maxDistance = 12.0f
            stride = 2.0f
        }

        // Screen-Space Cone Tracing (SSCT ray-traced contact shadows) + SAO + Bent Normals
        v.ambientOcclusionOptions = View.AmbientOcclusionOptions().apply {
            enabled = appliedQuality >= 1
            aoType = View.AmbientOcclusionOptions.AmbientOcclusionType.SAO
            radius = 0.48f
            power = 1.18f
            intensity = if (appliedQuality >= 2) 0.90f else 0.68f
            resolution = 0.5f
            this.quality = if (appliedQuality >= 2) View.QualityLevel.MEDIUM else View.QualityLevel.LOW
            lowPassFilter = View.QualityLevel.MEDIUM
            upsampling = View.QualityLevel.LOW
            bentNormals = rtActive && appliedQuality >= 2
            ssctEnabled = rtActive
            ssctLightConeRad = 0.72f
            ssctShadowDistance = 1.75f
            ssctContactDistanceMax = 1.05f
            ssctIntensity = if (appliedQuality >= 2) 0.88f else 0.68f
            ssctLightDirection = theme.sunDir
            ssctDepthBias = 0.01f
            ssctDepthSlopeBias = 0.01f
            ssctSampleCount = if (appliedQuality >= 2) 4 else 3
            ssctRayCount = if (appliedQuality >= 2) 2 else 1
        }

        v.bloomOptions = View.BloomOptions().apply {
            enabled = appliedQuality >= 1
            strength = if (appliedQuality >= 2) 0.28f else 0.20f
            resolution = if (appliedQuality >= 2) 480 else 320
            levels = if (appliedQuality >= 2) 6 else 4
            threshold = true
            highlight = 900f
        }

        v.vignetteOptions = View.VignetteOptions().apply {
            enabled = appliedQuality >= 1
            midPoint = 0.56f
            roundness = 0.65f
            feather = 0.62f
            color = floatArrayOf(0.03f, 0.04f, 0.06f, 0.40f)
        }

        // Native GPU Dynamic Resolution Scaling (MEDIUM = mobile-safe bilinear on all GLES3 GPUs)
        v.dynamicResolutionOptions = View.DynamicResolutionOptions().apply {
            enabled = appliedDynRes && flOk
            minScale = if (appliedQuality >= 2) 0.76f else 0.68f
            maxScale = 1.0f
            sharpness = 0.25f
            homogeneousScaling = true
            this.quality = View.QualityLevel.MEDIUM
        }

        renderer?.frameRateOptions = Renderer.FrameRateOptions().apply {
            interval = if (targetFps <= 30) 2f else 1f
            headRoomRatio = 0.08f
            scaleRate = 0.12f
            history = 12
        }

        v.multiSampleAntiAliasingOptions = View.MultiSampleAntiAliasingOptions().apply {
            enabled = false
            sampleCount = 1
        }

        v.fogOptions = View.FogOptions().apply {
            enabled = appliedQuality >= 1
            distance = theme.fogDist
            cutOffDistance = 125f
            maximumOpacity = if (appliedQuality >= 2) 0.48f else 0.38f
            density = theme.fogDensity
            height = 0.5f
            heightFalloff = 0.35f
            color = theme.fog
        }
    }

    private fun setOrUpdatePointLight(
        eng: Engine,
        scn: Scene,
        entity: Int,
        currentlyActive: Boolean,
        shouldBeActive: Boolean,
        x: Float,
        y: Float,
        z: Float,
        r: Float,
        g: Float,
        b: Float,
        intensity: Float,
        falloff: Float,
    ): Boolean {
        val lm = eng.lightManager
        if (shouldBeActive) {
            if (!lm.hasComponent(entity)) {
                LightManager.Builder(LightManager.Type.POINT)
                    .color(r, g, b)
                    .intensity(intensity)
                    .position(x, y, z)
                    .falloff(falloff)
                    .build(eng, entity)
            } else {
                val li = lm.getInstance(entity)
                if (li != 0) {
                    lm.setColor(li, r, g, b)
                    lm.setIntensity(li, intensity)
                    lm.setPosition(li, x, y, z)
                }
            }
            if (!currentlyActive) scn.addEntity(entity)
            return true
        } else {
            if (currentlyActive) scn.removeEntity(entity)
            return false
        }
    }

    private fun updateDynamicPointLights(sim: RunSimulation?) {
        val eng = engine ?: return
        val scn = scene ?: return

        // 1. Muzzle Flash / Explosion Dynamic Point Light (or cinematic sweeping cyan rim light in 3D Hub!)
        if (!isInCombat && rayTracingEnabled && qualityTier >= 1) {
            val lx = sin(showcaseTime * 0.65f) * 2.4f
            val lz = cos(showcaseTime * 0.65f) * 2.2f + 1.0f
            actionLightActive = setOrUpdatePointLight(
                eng, scn, actionLightEntity, actionLightActive, true,
                lx, 2.2f, lz, 0.34f, 0.86f, 1.0f, 18000f, 9.5f,
            )
        } else if (rayTracingEnabled && qualityTier >= 1 && flashTimer > 0f) {
            val fade = (flashTimer / flashMaxLife.coerceAtLeast(0.01f)).coerceIn(0f, 1f)
            actionLightActive = setOrUpdatePointLight(
                eng, scn, actionLightEntity, actionLightActive, true,
                flashX, flashY, flashZ, flashR, flashG, flashB, flashPower * fade, 10.5f,
            )
        } else {
            actionLightActive = setOrUpdatePointLight(
                eng, scn, actionLightEntity, actionLightActive, false,
                0f, 0f, 0f, 1f, 1f, 1f, 0f, 10f,
            )
        }

        // 2. Active Boss Pulsing Aura Point Light
        val boss = if (isInCombat) sim?.activeBoss else null
        if (rayTracingEnabled && qualityTier >= 1 && boss != null && sim != null) {
            val bx = boss.position.x
            val bz = boss.position.y
            val by = TerrainHeight.sample(sim.biome, bx, bz, sim.catalog.bounds) + 2.0f
            val pulse = if (boss.telegraphActive) 1.55f + 0.45f * sin(animTime * 16f) else 0.85f + 0.15f * sin(animTime * 4f)
            bossLightActive = setOrUpdatePointLight(
                eng, scn, bossLightEntity, bossLightActive, true,
                bx, by, bz, 1.0f, if (boss.telegraphActive) 0.18f else 0.36f, 0.16f, 34000f * pulse, 13.0f,
            )
        } else {
            bossLightActive = setOrUpdatePointLight(
                eng, scn, bossLightEntity, bossLightActive, false,
                0f, 0f, 0f, 1f, 1f, 1f, 0f, 12f,
            )
        }
    }

    private fun updateScene(dt: Float) {
        val tm = engine?.transformManager ?: return
        // Begin frame: reset pool counters
        for (pool in pools.values) pool.usedThisFrame = 0

        val sim = simulation
        updateDynamicPointLights(sim)

        if (isInCombat && sim != null) {
            renderCombat(sim, tm, dt)
        } else {
            renderShowcase(tm)
        }

        // Hide any pool instances not used this frame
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

    private fun renderShowcase(tm: TransformManager) {
        val hero = catalog.heroes.firstOrNull { it.id == showcaseHeroId } ?: catalog.heroes.first()
        val biome = activeBiome.coerceIn(0, 4)

        // Live 3D tactical hangar pedestal + animated holographic ring + biome 3D backdrop props!
        placeModel("hub_pedestal", 1, 0f, 0f, 0f, 0f, 1f, 1f, 1f, tm, castShadows = false, receiveShadows = true)
        placeModel("hero_ring", 1, 0f, 0.03f, 0f, showcaseTime * 0.55f, 1.38f, 1f, 1.38f, tm, castShadows = false, receiveShadows = false)

        // Subtle biome-themed 3D diorama silhouettes framing the hangar background
        when (biome) {
            0 -> {
                placeModel("tree", 4, -3.1f, -0.18f, -3.6f, 0.4f, 1.45f, 1.45f, 1.45f, tm, castShadows = true, receiveShadows = true)
                placeModel("tree", 4, 3.2f, -0.18f, -3.9f, 2.1f, 1.65f, 1.65f, 1.65f, tm, castShadows = true, receiveShadows = true)
                placeModel("arena_0_moss_rock", 2, -2.3f, -0.16f, -2.4f, 0.6f, 1.8f, 1.1f, 1.4f, tm, castShadows = true, receiveShadows = true)
            }
            1 -> {
                placeModel("arena_1_cargo", 2, -3.0f, -0.16f, -3.6f, 0.35f, 2.4f, 1.7f, 1.6f, tm, castShadows = true, receiveShadows = true)
                placeModel("arena_1_barrier", 2, 2.6f, -0.16f, -2.8f, -0.45f, 2.2f, 0.9f, 0.8f, tm, castShadows = true, receiveShadows = true)
            }
            2 -> {
                placeModel("cactus", 4, -2.8f, -0.18f, -3.2f, 0.3f, 1.3f, 1.3f, 1.3f, tm, castShadows = true, receiveShadows = true)
                placeModel("arena_2_solar", 2, 3.0f, -0.16f, -3.6f, -0.4f, 2.2f, 1.6f, 1.8f, tm, castShadows = true, receiveShadows = true)
            }
            3 -> {
                placeModel("ice_spire", 4, -2.9f, -0.18f, -3.4f, 0.5f, 1.4f, 1.4f, 1.4f, tm, castShadows = true, receiveShadows = true)
                placeModel("ice_spire", 4, 3.0f, -0.18f, -3.8f, 2.2f, 1.6f, 1.6f, 1.6f, tm, castShadows = true, receiveShadows = true)
            }
            else -> {
                placeModel("lava_vent", 4, -2.8f, -0.18f, -3.2f, 0.6f, 1.35f, 1.35f, 1.35f, tm, castShadows = true, receiveShadows = true)
                placeModel("arena_4_basalt", 2, 2.9f, -0.16f, -3.4f, -0.5f, 2.1f, 1.8f, 1.7f, tm, castShadows = true, receiveShadows = true)
            }
        }

        // Live animated 3D Hero with gentle idle sway + interactive touch rotation
        val yaw = showcaseDragYaw + sin(showcaseTime * 0.55f) * 0.24f
        val heroInst = placeModel(hero.model, 1, 0f, 0.02f, 0f, yaw, 1.30f, 1.30f, 1.30f, tm, castShadows = true, receiveShadows = true)
        if (heroInst != null) {
            applyHeroAnimation(heroInst, "Idle", showcaseTime)
        }

        // Hero framed cleanly in upper-center viewport right above the Hub bottom dock
        val camSway = sin(showcaseTime * 0.32f) * 0.26f
        camera?.lookAt(
            camSway.toDouble(), 1.68, 4.55,
            0.0, 0.52, 0.0,
            0.0, 1.0, 0.0
        )
    }

    private fun renderCombat(sim: RunSimulation, tm: TransformManager, dt: Float) {
        val biome = sim.biome.coerceIn(0, 4)
        val bounds = sim.catalog.bounds
        fun groundY(x: Float, z: Float): Float =
            sim.arena?.surfaceHeight(x, z, bounds) ?: TerrainHeight.sample(biome, x, z, bounds)

        // 1. Ground plane (displaced PBR textured terrain)
        placeModel("ground_$biome", 1, 0f, 0f, 0f, 0f, 1f, 1f, 1f, tm, castShadows = false, receiveShadows = true)

        val pxNow = sim.position.x
        val pzNow = sim.position.y
        val cullSq = 36f * 36f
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
            val inst = placeModel(kitKey, 24, obs.x, gy - 0.03f, obs.z, yawRad, sx, sy, sz, tm, castShadows = true, receiveShadows = true)
            if (inst == null) {
                placeModel(biomeFallbackProp(biome), 24, obs.x, gy, obs.z, yawRad, sx * 0.55f, sy * 0.55f, sz * 0.55f, tm, castShadows = true, receiveShadows = true)
            }
        }

        // 2b. Pre-filtered organic perimeter & woodland 3D scenery (cached once per run!)
        if (cachedDecorRunId != sim.runId) {
            cachedDecorRunId = sim.runId
            cachedDecor = biomeDecor[biome].mapNotNull { dec ->
                if (sim.arena != null && !sim.arena.isFree(Vec2(dec.x, dec.z), 2.4f)) null
                else DecorPlaced(dec.model, dec.x, groundY(dec.x, dec.z) - 0.08f, dec.z, dec.yaw, dec.scale)
            }
        }
        for (dec in cachedDecor) {
            val dx = dec.x - pxNow
            val dz = dec.z - pzNow
            if (dx * dx + dz * dz > cullSq) continue
            placeModel(dec.model, 32, dec.x, dec.y, dec.z, dec.yaw, dec.scale, dec.scale, dec.scale, tm, castShadows = true, receiveShadows = true)
        }

        // 3. Hero + tactical cyan ring + Route Echo hologram + active vehicle mount
        val px = sim.position.x
        val pz = sim.position.y
        val py = groundY(px, pz)
        val moveSpeed = hypot(px - lastPlayerX, pz - lastPlayerZ) / dt.coerceAtLeast(0.008f)
        lastPlayerX = px
        lastPlayerZ = pz
        val targetYaw = if (moveSpeed < 0.6f && aimOverrideTimer > 0f) aimYaw else atan2(sim.heading.x, sim.heading.y)
        var diff = targetYaw - visualYaw
        while (diff > PI) diff -= (PI * 2.0).toFloat()
        while (diff < -PI) diff += (PI * 2.0).toFloat()
        visualYaw += diff * (1f - kotlin.math.exp(-dt * 14f))
        val playerYaw = visualYaw
        val growthScale = RunSimulation.growthScale(sim.level)

        val ringPulse = (1.0f + sin(animTime * 4.5f) * 0.05f) * growthScale
        placeModel("hero_ring", 1, px, py + 0.06f, pz, animTime * 0.8f, ringPulse, 1f, ringPulse, tm, castShadows = false, receiveShadows = false)

        val hasVehicle = sim.vehicleRemaining > 0f
        val heroY = py + if (hasVehicle) 0.40f else 0.0f
        val heroScale = (if (hasVehicle) 0.92f else 1.08f) * growthScale
        val heroInst = placeModel(sim.hero.model, 2, px, heroY, pz, playerYaw, heroScale, heroScale, heroScale, tm, castShadows = true, receiveShadows = true)
        if (heroInst != null) {
            val clip = when {
                sim.loadout.health <= 0f -> "Fall"
                hurtAnimTimer > 0f -> "Hit"
                moveSpeed > 0.9f -> "Run"
                shotAnimTimer > 0f -> "Fire"
                else -> "Idle"
            }
            applyHeroAnimation(heroInst, clip, animTime)
        }

        // Active vehicle mount (0=buggy, 1=hovercraft, 2=tank, 3=mech)
        if (hasVehicle) {
            val vModel = when (sim.vehicleKind) {
                0 -> "buggy"
                1 -> "hovercraft"
                2 -> "tank"
                else -> "mech"
            }
            val vScale = if (sim.vehicleKind == 3) 1.32f else 1.08f
            placeModel(vModel, 4, px, py, pz, playerYaw, vScale, vScale, vScale, tm, castShadows = true, receiveShadows = true)
        }

        // Route Echo Decoy Hologram (with live Run animation!)
        if (sim.echo.isActive) {
            val ep = sim.echo.position
            val ey = groundY(ep.x, ep.y)
            placeModel("hero_ring", 2, ep.x, ey + 0.08f, ep.y, -animTime * 2.2f, 1.15f, 1f, 1.15f, tm, castShadows = false, receiveShadows = false)
            val echoInst = placeModel(sim.hero.model, 2, ep.x, ey + 0.06f, ep.y, playerYaw, heroScale * 0.95f, heroScale * 0.95f, heroScale * 0.95f, tm, castShadows = false, receiveShadows = false)
            if (echoInst != null) {
                applyHeroAnimation(echoInst, "Run", animTime)
            }
        }

        // 4. Incoming Wave Portal Telegraph
        sim.incomingWave?.let { wp ->
            val wy = groundY(wp.x, wp.y)
            val pulse = 1.6f + sin(animTime * 14f) * 0.25f
            placeModel("vfx_ring", 20, wp.x, wy + 0.12f, wp.y, animTime * 3f, pulse, 1f, pulse, tm, castShadows = false, receiveShadows = false)
        }

        // 5. Enemies & Bosses + Filled Crimson Boss Danger Telegraphs
        for (e in sim.enemies) {
            val ex = e.position.x
            val ez = e.position.y
            val ey = groundY(ex, ez)
            val yaw = atan2(px - ex, pz - ez)
            val modelName = when (e.kind) {
                ActorKind.Fast -> "enemy_fast"
                ActorKind.Armored -> "enemy_armored"
                ActorKind.Overlord -> "boss_overlord"
                ActorKind.Crystal -> "boss_crystal"
                ActorKind.Inferno -> "boss_inferno"
                else -> "enemy"
            }
            val scale = when (e.kind) {
                ActorKind.Overlord, ActorKind.Crystal, ActorKind.Inferno -> 1.88f
                ActorKind.Armored -> 1.28f
                ActorKind.Fast -> 0.96f
                else -> 1.04f
            }
            val bob = if (e.kind == ActorKind.Fast) kotlin.math.abs(sin(animTime * 6.0f + e.id)) * 0.28f else 0f
            val cap = if (e.isBoss) 3 else 46
            val placed = placeModel(modelName, cap, ex, ey + bob, ez, yaw, scale, scale, scale, tm, castShadows = true, receiveShadows = true)
            if (placed == null) {
                placeModel("enemy", 46, ex, ey + bob, ez, yaw, scale, scale, scale, tm, castShadows = true, receiveShadows = true)
            }

            if (e.isBoss && e.telegraphActive) {
                val tg = e.telegraph
                if (tg != null) {
                    val tx = tg.center.x
                    val tz = tg.center.y
                    val ty = groundY(tx, tz) + 0.08f
                    val pulse = 0.92f + 0.08f * sin(animTime * 18f)
                    when (tg.shape) {
                        BossAttackShape.Corridor -> {
                            val dirYaw = atan2(tg.heading.x, tg.heading.y)
                            val cx = tx + tg.heading.x * (tg.reach * 0.5f)
                            val cz = tz + tg.heading.y * (tg.reach * 0.5f)
                            placeModel("boss_zone", 8, cx, ty, cz, dirYaw, tg.halfWidth * pulse, 1f, tg.reach * 0.5f, tm, castShadows = false, receiveShadows = false)
                        }
                        BossAttackShape.Cross -> {
                            val dirYaw = atan2(tg.heading.x, tg.heading.y)
                            placeModel("boss_zone", 8, tx, ty, tz, dirYaw, tg.halfWidth * pulse, 1f, tg.reach, tm, castShadows = false, receiveShadows = false)
                            placeModel("boss_zone", 8, tx, ty + 0.02f, tz, dirYaw + (PI * 0.5).toFloat(), tg.halfWidth * pulse, 1f, tg.reach, tm, castShadows = false, receiveShadows = false)
                        }
                        else -> {
                            val r = max(tg.outer, tg.reach).coerceAtLeast(2.6f) * pulse
                            placeModel("boss_zone", 8, tx, ty, tz, animTime * 1.4f, r, 1f, r, tm, castShadows = false, receiveShadows = false)
                        }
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
                    placeModel("crate", 28, ix, iy, iz, (item.id * 0.7f), 0.92f, 0.92f, 0.92f, tm, castShadows = true, receiveShadows = true)
                }
                ActorKind.Experience -> {
                    placeModel("xp_crystal", 44, ix, iy + 0.12f + bob, iz, animTime * 2.2f + item.id, 0.95f, 0.95f, 0.95f, tm, castShadows = false, receiveShadows = false)
                }
                ActorKind.FusionCell -> {
                    placeModel("fusion_cell", 14, ix, iy + 0.18f + bob, iz, animTime * 2.6f + item.id, 1.15f, 1.15f, 1.15f, tm, castShadows = false, receiveShadows = false)
                }
                ActorKind.Vehicle -> {
                    val vModel = when (item.variant) {
                        0 -> "buggy"
                        1 -> "hovercraft"
                        2 -> "tank"
                        else -> "mech"
                    }
                    placeModel(vModel, 6, ix, iy + 0.06f, iz, animTime * 0.9f, 1.05f, 1.05f, 1.05f, tm, castShadows = true, receiveShadows = true)
                    placeModel("vfx_ring", 20, ix, iy + 0.08f, iz, -animTime, 1.35f, 1f, 1.35f, tm, castShadows = false, receiveShadows = false)
                }
                else -> {}
            }
        }

        // 7. Laser Tracer Beams & Shockwave Rings (HDR Bloom!)
        synchronized(beams) {
            val it = beams.iterator()
            while (it.hasNext()) {
                val fx = it.next()
                fx.age += dt
                if (fx.age >= fx.life) {
                    it.remove()
                    continue
                }
                val dx = fx.x2 - fx.x1
                val dy = fx.y2 - fx.y1
                val dz = fx.z2 - fx.z1
                val len = sqrt(dx * dx + dy * dy + dz * dz).coerceAtLeast(0.1f)
                val mx = (fx.x1 + fx.x2) * 0.5f
                val my = (fx.y1 + fx.y2) * 0.5f
                val mz = (fx.z1 + fx.z2) * 0.5f
                val yaw = atan2(dx, dz)
                val fade = (1f - fx.age / fx.life).coerceIn(0.18f, 1f)
                placeModel("vfx_beam", 24, mx, my, mz, yaw, fx.thickness * fade, fx.thickness * fade, len, tm, castShadows = false, receiveShadows = false)
            }
        }
        synchronized(rings) {
            val it = rings.iterator()
            while (it.hasNext()) {
                val fx = it.next()
                fx.age += dt
                if (fx.age >= fx.life) {
                    it.remove()
                    continue
                }
                val progress = (fx.age / fx.life).coerceIn(0f, 1f)
                val r = 0.45f + fx.maxRadius * progress
                placeModel("vfx_ring", 20, fx.x, fx.y + 0.12f, fx.z, progress * 2.5f, r, 1f, r, tm, castShadows = false, receiveShadows = false)
            }
        }

        // 8. Diagonal Isometric Follow Camera (matches depot-combat.png framing!)
        if (!camInit) {
            camX = px
            camZ = pz
            camInit = true
        } else {
            val alpha = 1f - kotlin.math.exp(-dt * 8.5f)
            camX += (px - camX) * alpha
            camZ += (pz - camZ) * alpha
        }
        val shakeX = if (shakeAmp > 0.01f) sin(animTime * 68f) * shakeAmp * 0.35f else 0f
        val shakeZ = if (shakeAmp > 0.01f) cos(animTime * 57f) * shakeAmp * 0.35f else 0f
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

    private fun biomeFallbackProp(biome: Int): String = when (biome) {
        0 -> "forest"
        1 -> "city"
        2 -> "desert"
        3 -> "ice"
        else -> "volcano"
    }

    private fun applyHeroAnimation(inst: FilamentInstance, clipKeyword: String, timeSec: Float) {
        val animator = inst.animator
        val count = animator.animationCount
        if (count <= 0) return
        var chosen = 0
        for (i in 0 until count) {
            val n = animator.getAnimationName(i)
            if (n.contains(clipKeyword, ignoreCase = true)) {
                chosen = i
                break
            }
        }
        val dur = animator.getAnimationDuration(chosen).coerceAtLeast(0.1f)
        val t = if (clipKeyword == "Fall") min(timeSec, dur) else (timeSec % dur)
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
        val pool = getOrLoadPool(modelKey, poolCap, castShadows, receiveShadows) ?: return null
        if (pool.usedThisFrame >= pool.instances.size) return null
        val idx = pool.usedThisFrame++
        val inst = pool.instances[idx]
        if (!pool.inScene[idx]) {
            scene?.addEntities(inst.entities)
            pool.inScene[idx] = true
        }
        val root = inst.root
        val ti = tm.getInstance(root)
        if (ti != 0) {
            // Zero-allocation matrix assembly
            Matrix.setIdentityM(matTrans, 0)
            Matrix.translateM(matTrans, 0, x, y, z)
            Matrix.setRotateM(matRot, 0, (yawRad * 180.0 / PI).toFloat(), 0f, 1f, 0f)
            Matrix.multiplyMM(matOut, 0, matTrans, 0, matRot, 0)
            Matrix.scaleM(matOut, 0, sx, sy, sz)
            tm.setTransform(ti, matOut)
        }
        return inst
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

        val buffer = ByteBuffer.allocateDirect(bytes.size).put(bytes).apply { flip() }
        val instances = arrayOfNulls<FilamentInstance>(capacity.coerceAtLeast(1))
        val asset = loader.createInstancedAsset(buffer, instances)
        if (asset == null) {
            failedModels.add(modelKey)
            return null
        }
        resLoader.loadResources(asset)
        asset.releaseSourceData()

        val rm = eng.renderableManager
        val nonNull = instances.filterNotNull().toTypedArray()
        for (inst in nonNull) {
            for (entity in inst.entities) {
                val ri = rm.getInstance(entity)
                if (ri != 0) {
                    rm.setCastShadows(ri, castShadows)
                    rm.setReceiveShadows(ri, receiveShadows)
                }
            }
        }
        val pool = PooledModel(asset, nonNull, BooleanArray(nonNull.size), 0, castShadows, receiveShadows)
        pools[modelKey] = pool
        return pool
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

        scn?.removeEntity(sunLightEntity)
        scn?.removeEntity(rimLightEntity)
        if (actionLightActive) scn?.removeEntity(actionLightEntity)
        if (bossLightActive) scn?.removeEntity(bossLightEntity)
        EntityManager.get().destroy(sunLightEntity)
        EntityManager.get().destroy(rimLightEntity)
        EntityManager.get().destroy(actionLightEntity)
        EntityManager.get().destroy(bossLightEntity)
        actionLightActive = false
        bossLightActive = false

        skybox?.let { eng.destroySkybox(it) }; skybox = null
        indirectLight?.let { eng.destroyIndirectLight(it) }; indirectLight = null
        iblTexture?.let { eng.destroyTexture(it) }; iblTexture = null
        colorGrading?.let { eng.destroyColorGrading(it) }; colorGrading = null

        resourceLoader?.destroy(); resourceLoader = null
        assetLoader?.destroy(); assetLoader = null
        materialProvider?.destroyMaterials()
        materialProvider?.destroy(); materialProvider = null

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
        eng.destroy()
        engine = null
    }
}
