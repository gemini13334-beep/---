package com.onemore.arcade.filament

import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.SurfaceView
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import com.onemore.arcade.filament.audio.SoundEngine
import com.onemore.arcade.filament.core.AbilitySpec
import com.onemore.arcade.filament.core.ActorKind
import com.onemore.arcade.filament.core.ArenaLayout
import com.onemore.arcade.filament.core.BaseBuildingType
import com.onemore.arcade.filament.core.BossRules
import com.onemore.arcade.filament.core.CaseDropResult
import com.onemore.arcade.filament.core.Catalog
import com.onemore.arcade.filament.core.Profile
import com.onemore.arcade.filament.core.RunCallbacks
import com.onemore.arcade.filament.core.RunEcho
import com.onemore.arcade.filament.core.RunFocus
import com.onemore.arcade.filament.core.RunMode
import com.onemore.arcade.filament.core.RunSimulation
import com.onemore.arcade.filament.core.TerrainHeight
import com.onemore.arcade.filament.core.Vec2
import com.onemore.arcade.filament.render.FilamentArenaController
import com.onemore.arcade.filament.ui.HudSnapshot
import com.onemore.arcade.filament.ui.MinimapBlip
import com.onemore.arcade.filament.ui.MinimapObstacle
import com.onemore.arcade.filament.ui.MinimapSnapshot
import com.onemore.arcade.filament.ui.OneMoreRootUi
import com.onemore.arcade.filament.ui.RunResultData
import com.onemore.arcade.filament.ui.UiScreen
import java.io.File
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

class MainActivity : ComponentActivity() {

    companion object {
        @Volatile private var crashHandlerInstalled = false
    }

    private lateinit var catalog: Catalog
    private lateinit var profile: Profile
    private lateinit var profileFile: File
    private lateinit var sound: SoundEngine
    private lateinit var filament: FilamentArenaController
    private val arenaLayouts = arrayOfNulls<ArenaLayout>(5)

    private var screen by mutableStateOf(UiScreen.HUB)
    private var selectedBiome by mutableIntStateOf(1) // Default City Depot
    private var selectedMode by mutableIntStateOf(0)
    private var selectedGate by mutableIntStateOf(0)
    private var qualityTier by mutableIntStateOf(2)
    private var rayTracingOn by mutableStateOf(false)
    private var dynamicResOn by mutableStateOf(false)
    private var cameraShakeOn by mutableStateOf(true)
    private var lastCrashText by mutableStateOf<String?>(null)
    private var fpsCap by mutableIntStateOf(60)
    private var musicOn by mutableStateOf(true)
    private var sfxOn by mutableStateOf(true)
    private var blenderArenas by mutableStateOf(true)
    private var profileTick by mutableIntStateOf(0)
    private var hud by mutableStateOf(HudSnapshot())
    private var offers by mutableStateOf<List<AbilitySpec>>(emptyList())
    private var lastResult by mutableStateOf<RunResultData?>(null)
    private var inspectedWeaponId by mutableIntStateOf(0)
    private var selectedCaseId by mutableIntStateOf(0)
    private var lastCaseDrop by mutableStateOf<CaseDropResult?>(null)
    private var caseOpeningBusy by mutableStateOf(false)
    private val mainHandler = Handler(Looper.getMainLooper())

    private var sim: RunSimulation? = null
    private var cachedMinimapObstacles: List<MinimapObstacle> = emptyList()
    @Volatile private var joyX = 0f
    @Volatile private var joyZ = 0f
    private var hurtFlash = 0f
    private var toastMsg = ""
    private var toastTimer = 0f
    private var hudPublishAccum = 0f
    private var lastFps = 60f

    private fun setUiScreen(next: UiScreen) {
        screen = next
        if (::filament.isInitialized) {
            when (next) {
                UiScreen.ARSENAL -> {
                    inspectedWeaponId = profile.equippedWeapon
                    filament.showcaseWeaponId = inspectedWeaponId
                    filament.showcaseDragYaw = 0f
                    filament.showcaseMode = FilamentArenaController.SHOWCASE_ARMORY
                }
                UiScreen.CASES -> {
                    filament.showcaseCaseId = selectedCaseId
                    filament.showcaseDragYaw = 0f
                    filament.resetCaseOpen()
                    lastCaseDrop = null
                    caseOpeningBusy = false
                    filament.showcaseMode = FilamentArenaController.SHOWCASE_CASE
                }
                UiScreen.HUB -> {
                    filament.showcaseHeroId = profile.selected
                    filament.showcaseWeaponId = profile.equippedWeapon
                    filament.resetCaseOpen()
                    lastCaseDrop = null
                    caseOpeningBusy = false
                    filament.showcaseMode = FilamentArenaController.SHOWCASE_HUB
                }
                else -> {}
            }
        }
        if (::sound.isInitialized) {
            val keepFull = next == UiScreen.COMBAT || next == UiScreen.HUB || next == UiScreen.ARSENAL || next == UiScreen.CASES
            sound.setMusicDucked(!keepFull)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val crashFile = File(filesDir, "last_crash.txt")
        if (crashFile.exists()) {
            lastCrashText = runCatching { crashFile.readText().take(900) }.getOrNull()
            runCatching { crashFile.delete() }
        }
        if (!crashHandlerInstalled) {
            crashHandlerInstalled = true
            val prevHandler = Thread.getDefaultUncaughtExceptionHandler()
            Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
                runCatching {
                    val trace = android.util.Log.getStackTraceString(throwable)
                    crashFile.writeText("Thread=${thread.name}\n$trace")
                }
                prevHandler?.uncaughtException(thread, throwable)
            }
        }

        catalog = Catalog.parse(assets.open("catalog.json").bufferedReader().use { it.readText() })
        for (i in 0 until 5) {
            runCatching {
                val txt = assets.open("arenas/layout_$i.json").bufferedReader().use { it.readText() }
                arenaLayouts[i] = ArenaLayout.parse(txt)
            }
        }
        profileFile = File(filesDir, "records.cfg")
        profile = Profile.load(profileFile, catalog)
        inspectedWeaponId = profile.equippedWeapon

        val prefs = getSharedPreferences("onemore_filament_prefs", Context.MODE_PRIVATE)
        val prefsVer = prefs.getInt("prefsVer", 1)
        val prevCrash = prefsVer >= 3 && prefs.getBoolean("bootInProgress", false)
        selectedBiome = prefs.getInt("biome", 1).coerceIn(0, 4)
        qualityTier = if (prevCrash) 1 else prefs.getInt("quality", 2).coerceIn(0, 2)
        rayTracingOn = if (prefsVer < 3 || prevCrash) false else prefs.getBoolean("rayTracing", false)
        dynamicResOn = if (prefsVer < 3 || prevCrash) false else prefs.getBoolean("dynamicRes", false)
        cameraShakeOn = prefs.getBoolean("cameraShake", true)
        fpsCap = prefs.getInt("fpsCap", 60)
        musicOn = prefs.getBoolean("music", true)
        sfxOn = prefs.getBoolean("sfx", true)
        blenderArenas = prefs.getBoolean("blenderArenas", true)
        prefs.edit()
            .putInt("prefsVer", 3)
            .putBoolean("rayTracing", rayTracingOn)
            .putBoolean("dynamicRes", dynamicResOn)
            .putBoolean("bootInProgress", true)
            .commit()

        sound = SoundEngine(this).apply {
            musicEnabled = musicOn
            sfxEnabled = sfxOn
        }

        filament = FilamentArenaController(
            context = this,
            catalog = catalog,
            onFrameStep = { dt, fps -> stepGameLoop(dt, fps) },
            onFirstFramesOk = {
                prefs.edit().putBoolean("bootInProgress", false).apply()
            },
        ).apply {
            activeBiome = selectedBiome
            showcaseHeroId = profile.selected
            showcaseWeaponId = profile.equippedWeapon
            showcaseMode = FilamentArenaController.SHOWCASE_HUB
            qualityTier = this@MainActivity.qualityTier
            rayTracingEnabled = this@MainActivity.rayTracingOn
            dynamicResEnabled = this@MainActivity.dynamicResOn
            cameraShakeEnabled = this@MainActivity.cameraShakeOn
            targetFps = this@MainActivity.fpsCap
            useBlenderArenas = this@MainActivity.blenderArenas
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (!lastCrashText.isNullOrBlank()) {
                    lastCrashText = null
                    return
                }
                when (screen) {
                    UiScreen.COMBAT -> pauseRun()
                    UiScreen.PAUSE -> resumeRun()
                    UiScreen.SYNTH, UiScreen.BASE_BUILD -> if (sim != null) resumeRun() else setUiScreen(UiScreen.HUB)
                    UiScreen.HEROES, UiScreen.ARSENAL, UiScreen.CASES, UiScreen.BATTLEPASS,
                    UiScreen.AWAKENING, UiScreen.GATES, UiScreen.SETTINGS -> setUiScreen(UiScreen.HUB)
                    UiScreen.RESULTS -> exitToHub()
                    UiScreen.OFFERS -> {} // Wait for offer choice
                    UiScreen.HUB -> finish()
                }
            }
        })

        setContent {
            @Suppress("UNUSED_VARIABLE")
            val _refresh = profileTick
            Box(modifier = Modifier.fillMaxSize()) {
                AndroidView(
                    factory = { ctx ->
                        SurfaceView(ctx).also { sv ->
                            filament.attach(sv)
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                )
                OneMoreRootUi(
                    stateVersion = profileTick,
                    catalog = catalog,
                    profile = profile,
                    screen = screen,
                    selectedBiome = selectedBiome,
                    selectedMode = selectedMode,
                    selectedGate = selectedGate,
                    qualityTier = qualityTier,
                    rayTracingOn = rayTracingOn,
                    dynamicResOn = dynamicResOn,
                    cameraShakeOn = cameraShakeOn,
                    fpsCap = fpsCap,
                    musicOn = musicOn,
                    sfxOn = sfxOn,
                    blenderArenas = blenderArenas,
                    hud = hud,
                    simulation = sim,
                    offers = offers,
                    result = lastResult,
                    inspectedWeaponId = inspectedWeaponId,
                    selectedCaseId = selectedCaseId,
                    lastCaseDrop = lastCaseDrop,
                    caseOpeningBusy = caseOpeningBusy,
                    lastCrashText = lastCrashText,
                    onDismissCrash = { lastCrashText = null },
                    onInspectWeapon = { id ->
                        inspectedWeaponId = id
                        filament.showcaseWeaponId = id
                        filament.showcaseDragYaw = 0f
                        sound.playUiClick()
                    },
                    onEquipWeapon = { id ->
                        if (profile.equipWeapon(id)) {
                            inspectedWeaponId = id
                            filament.showcaseWeaponId = id
                            sound.playUiClick()
                            persistProfile()
                        }
                    },
                    onUpgradeWeapon = { id ->
                        if (profile.upgradeWeapon(id)) {
                            sound.playUpgrade()
                            persistProfile()
                        }
                    },
                    onSelectCase = { id ->
                        selectedCaseId = id
                        filament.showcaseCaseId = id
                        filament.showcaseDragYaw = 0f
                        filament.resetCaseOpen()
                        lastCaseDrop = null
                        sound.playUiClick()
                    },
                    onOpenCase = { caseId ->
                        if (caseOpeningBusy) return@OneMoreRootUi
                        val drop = profile.openCase(caseId) ?: return@OneMoreRootUi
                        persistProfile()
                        caseOpeningBusy = true
                        lastCaseDrop = drop
                        filament.triggerCaseOpen(caseId, drop.weapon.id, drop.weapon.rarity.hex)
                        sound.playCaseOpen()
                        mainHandler.postDelayed({
                            caseOpeningBusy = false
                            sound.playCaseReveal(drop.weapon.rarity.id)
                            profileTick++
                        }, 900L)
                    },
                    onClaimBpTier = { tier ->
                        if (profile.claimBpTier(tier) != null) {
                            sound.playLevelUp()
                            persistProfile()
                        }
                    },
                    onClaimBpMission = { mid ->
                        if (profile.claimBpMission(mid)) {
                            sound.playPickup(true)
                            persistProfile()
                        }
                    },
                    onQuickBuildBase = { type ->
                        val s = sim ?: return@OneMoreRootUi
                        val threat = s.enemies.minByOrNull { com.onemore.arcade.filament.core.Vec2.distanceSquared(it.position, s.base.hq.position) }?.position ?: s.position
                        val slotIdx = s.base.quickBuild(type, threat)
                        if (slotIdx >= 0) {
                            sound.playUpgrade()
                            showToast("ПОСТРОЕНО: ${type.title}")
                            profileTick++
                            publishHud(s, lastFps)
                        }
                    },
                    onUpgradeBaseSlot = { slotIdx ->
                        val s = sim ?: return@OneMoreRootUi
                        if (s.base.upgradeSlot(slotIdx)) {
                            sound.playUpgrade()
                            val name = s.base.buildingAtSlot(slotIdx)?.type?.title ?: "Штаб"
                            showToast("УЛУЧШЕНО: $name")
                            profileTick++
                            publishHud(s, lastFps)
                        }
                    },
                    onRepairBaseSlot = { slotIdx ->
                        val s = sim ?: return@OneMoreRootUi
                        if (s.base.repairSlot(slotIdx)) {
                            sound.playPickup(true)
                            profileTick++
                            publishHud(s, lastFps)
                        }
                    },
                    onRepairAllBase = {
                        val s = sim ?: return@OneMoreRootUi
                        val cnt = s.base.repairAll()
                        if (cnt > 0) {
                            sound.playPickup(true)
                            showToast("ОТРЕМОНТИРОВАНО ОБЪЕКТОВ: $cnt")
                            profileTick++
                            publishHud(s, lastFps)
                        }
                    },
                    onSellBaseSlot = { slotIdx ->
                        val s = sim ?: return@OneMoreRootUi
                        if (s.base.sellSlot(slotIdx)) {
                            sound.playCrate()
                            profileTick++
                            publishHud(s, lastFps)
                        }
                    },
                    onFireSuperweapon = {
                        val s = sim ?: return@OneMoreRootUi
                        if (s.fireSuperweapon()) {
                            filament.addShake(0.85f)
                            filament.triggerHitStop(0.055f)
                            sound.playSlam()
                            showToast("ОРБИТАЛЬНЫЙ УДАР НАНЕСЁН!")
                            publishHud(s, lastFps)
                        }
                    },
                    onSelectBiome = { idx ->
                        selectedBiome = idx.coerceIn(0, 4)
                        filament.activeBiome = selectedBiome
                        sound.playUiClick()
                        savePrefs()
                    },
                    onSelectMode = { m ->
                        selectedMode = m.coerceIn(0, 2)
                        sound.playUiClick()
                    },
                    onSelectGate = { g ->
                        selectedGate = g.coerceIn(0, catalog.gateLevels.lastIndex)
                        selectedMode = 2
                        sound.playUiClick()
                        profileTick++
                    },
                    onStartGateRun = { g ->
                        selectedGate = g.coerceIn(0, catalog.gateLevels.lastIndex)
                        selectedMode = 2
                        sound.playUiClick()
                        startRun()
                    },
                    onNavigate = { target ->
                        sound.playUiClick()
                        if ((target == UiScreen.SYNTH || target == UiScreen.BASE_BUILD) && sim != null) {
                            sim?.paused = true
                            joyX = 0f
                            joyZ = 0f
                        }
                        setUiScreen(target)
                    },
                    onStartRun = {
                        sound.playUiClick()
                        startRun()
                    },
                    onRotateShowcase = { delta -> filament.showcaseDragYaw += delta },
                    onSelectHero = { id ->
                        val h = catalog.heroes.firstOrNull { it.id == id } ?: return@OneMoreRootUi
                        if (profile.selectOrBuyHero(h)) {
                            filament.showcaseHeroId = profile.selected
                            sound.playUiClick()
                            persistProfile()
                        }
                    },
                    onBuyHero = { id ->
                        val h = catalog.heroes.firstOrNull { it.id == id } ?: return@OneMoreRootUi
                        if (profile.selectOrBuyHero(h)) {
                            filament.showcaseHeroId = profile.selected
                            sound.playLevelUp()
                            persistProfile()
                        }
                    },
                    onUpgradeStat = { statIdx ->
                        if (profile.raiseStat(statIdx)) {
                            sound.playPickup(true)
                            persistProfile()
                        }
                    },
                    onClaimQuest = { qIdx ->
                        if (profile.claimQuest(qIdx)) {
                            sound.playLevelUp()
                            persistProfile()
                        }
                    },
                    onSetQuality = { q ->
                        qualityTier = q.coerceIn(0, 2)
                        filament.qualityTier = qualityTier
                        sound.playUiClick()
                        savePrefs()
                    },
                    onToggleRayTracing = { on ->
                        rayTracingOn = on
                        filament.rayTracingEnabled = on
                        sound.playUiClick()
                        savePrefs()
                    },
                    onToggleDynamicRes = { on ->
                        dynamicResOn = on
                        filament.dynamicResEnabled = on
                        sound.playUiClick()
                        savePrefs()
                    },
                    onToggleCameraShake = { on ->
                        cameraShakeOn = on
                        filament.cameraShakeEnabled = on
                        sound.playUiClick()
                        savePrefs()
                    },
                    onSetFpsCap = { cap ->
                        fpsCap = cap
                        filament.targetFps = cap
                        sound.playUiClick()
                        savePrefs()
                    },
                    onToggleMusic = { on ->
                        musicOn = on
                        sound.setMusicEnabledLive(on)
                        savePrefs()
                    },
                    onToggleSfx = { on ->
                        sfxOn = on
                        sound.sfxEnabled = on
                        if (on) sound.playUiClick()
                        savePrefs()
                    },
                    onToggleBlenderArenas = { on ->
                        blenderArenas = on
                        filament.useBlenderArenas = on
                        sound.playUiClick()
                        savePrefs()
                    },
                    onJoystick = { x, z ->
                        joyX = x
                        joyZ = z
                    },
                    onPause = { pauseRun() },
                    onResume = { resumeRun() },
                    onExitToHub = { exitToHub() },
                    onPickOffer = { slot ->
                        val s = sim
                        if (slot < 0 && s != null) {
                            // Emergency fallback if offers list ever arrived empty
                            s.paused = false
                            offers = emptyList()
                            setUiScreen(UiScreen.COMBAT)
                            publishHud(s, lastFps)
                            return@OneMoreRootUi
                        }
                        if (s == null) return@OneMoreRootUi
                        val had100 = s.loadout.rank(100) > 0
                        val had101 = s.loadout.rank(101) > 0
                        if (!s.choose(slot)) return@OneMoreRootUi
                        s.grantGrace(0.40f)
                        offers = emptyList()
                        if (!had100 && s.loadout.rank(100) > 0) {
                            sound.playSynth()
                            showToast("СИНТЕЗ ОТКРЫТ: ПЕРЕГРУЗКА!")
                        } else if (!had101 && s.loadout.rank(101) > 0) {
                            sound.playSynth()
                            showToast("СИНТЕЗ ОТКРЫТ: ВИХРЬ!")
                        } else {
                            sound.playPickup(true)
                        }
                        setUiScreen(UiScreen.COMBAT)
                        publishHud(s, lastFps)
                    },
                    onCraftSynth = { recipeId ->
                        val s = sim ?: return@OneMoreRootUi
                        if (s.loadout.craft(recipeId)) {
                            s.noteCraftedSynth()
                            s.grantGrace(0.45f)
                            sound.playSynth()
                            showToast("СИНТЕЗ: ${catalog.recipe(recipeId)?.name ?: ""}")
                            profileTick++
                            publishHud(s, lastFps)
                        }
                    },
                    onTriggerEcho = {
                        if (sim?.triggerEcho() == true) {
                            filament.triggerHeroPop()
                            sound.playEcho()
                            showToast("ЭХО МАРШРУТА АКТИВИРОВАНО")
                        }
                    },
                    onRetry = {
                        sound.playUiClick()
                        startRun()
                    },
                )
            }
        }
    }

    private fun startRun() {
        val mode = when (selectedMode) {
            1 -> RunMode.Sprint
            2 -> RunMode.Gate
            else -> RunMode.Endless
        }
        val biome = selectedBiome.coerceIn(0, 4)
        val maxUnlockedGate = catalog.gateLevels.indices.lastOrNull { profile.hunterLevel >= catalog.gateLevels[it] } ?: 0
        val effectiveGate = selectedGate.coerceIn(0, maxUnlockedGate)
        if (mode == RunMode.Gate) selectedGate = effectiveGate
        val layout = arenaLayouts[biome]
        val activeArena = if (blenderArenas) layout else null
        fun surfaceY(x: Float, z: Float): Float =
            activeArena?.surfaceHeight(x, z, catalog.bounds) ?: TerrainHeight.sample(biome, x, z, catalog.bounds)
        val seed = (System.nanoTime() xor (profile.runs shl 7)).toInt()
        val run = RunSimulation(
            catalog = catalog,
            profile = profile,
            mode = mode,
            biome = biome,
            seed = seed,
            gateRank = effectiveGate,
            arena = activeArena,
            spawnLayout = layout,
            callbacks = object : RunCallbacks {
                override fun onShot(
                    from: Vec2,
                    to: Vec2,
                    styleId: Int,
                    beamColorHex: String?,
                    thickness: Float,
                    soundPitch: Float,
                    isCrit: Boolean,
                ) {
                    val dir = (to - from).normalized()
                    val muzzleX = from.x + dir.x * 0.55f
                    val muzzleZ = from.y + dir.y * 0.55f
                    val mounted = (sim?.vehicleRemaining ?: 0f) > 0f
                    val y1 = surfaceY(muzzleX, muzzleZ) + (if (mounted) 1.56f else 1.22f)
                    val y2 = surfaceY(to.x, to.y) + 0.92f
                    filament.addBeam(muzzleX, y1, muzzleZ, to.x, y2, to.y, thickness, styleId, beamColorHex)
                    filament.aimToward(to.x - from.x, to.y - from.y)
                    sound.playShot(soundPitch, isCrit)
                }

                override fun onEnemyDefeated(at: Vec2, boss: Boolean, armored: Boolean) {
                    val y = surfaceY(at.x, at.y)
                    when {
                        boss -> {
                            filament.addRing(at.x, y, at.y, 5.2f, 1.0f, 0.34f, 0.16f)
                            filament.addShake(0.75f)
                            filament.triggerHitStop(0.055f)
                            sound.playSlam()
                            showToast("БОСС ПОВЕРЖЕН! +ЭХО")
                        }
                        armored -> {
                            filament.addRing(at.x, y, at.y, 2.3f, 1.0f, 0.68f, 0.22f)
                            filament.addShake(0.22f)
                            sound.playHit()
                        }
                        else -> {
                            filament.addRing(at.x, y, at.y, 1.4f, 1.0f, 0.80f, 0.32f)
                            sound.playHit()
                        }
                    }
                }

                override fun onPlayerDamaged(amount: Float, isHeavy: Boolean) {
                    hurtFlash = if (isHeavy) 1.0f else 0.72f
                    filament.triggerHurtAnim(isHeavy)
                    sound.playHurt()
                }

                override fun onLevelUp(level: Int) {
                    filament.triggerHeroPop()
                    sound.playLevelUp()
                    showToast("УРОВЕНЬ $level!")
                }

                override fun onItemPickedUp(kind: ActorKind, at: Vec2) {
                    when (kind) {
                        ActorKind.Experience -> sound.playPickup(false)
                        ActorKind.FusionCell -> sound.playPickup(true)
                        ActorKind.Crate -> {
                            val y = surfaceY(at.x, at.y)
                            filament.addRing(at.x, y, at.y, 2.4f, 0.32f, 0.90f, 1.0f)
                            sound.playCrate()
                        }
                        ActorKind.Vehicle -> {
                            sound.playVehicle()
                            showToast("ТЕХНИКА АКТИВИРОВАНА!")
                        }
                        else -> {}
                    }
                }

                override fun onCellCollected(recipeId: Int, upgraded: Boolean) {
                    val name = catalog.recipe(recipeId)?.name ?: "СИНТЕЗ"
                    showToast(if (upgraded) "ЭНЕРГОЯЧЕЙКА: $name" else "+6 ЗАРЯД СИНТЕЗА")
                }

                override fun onBossTelegraph(center: Vec2) {
                    sound.playBossWarn()
                    showToast("БОСС АТАКУЕТ!")
                }

                override fun onBossSlammed(center: Vec2) {
                    val y = surfaceY(center.x, center.y)
                    filament.addRing(center.x, y, center.y, 4.8f, 1.0f, 0.16f, 0.20f)
                    filament.addShake(0.68f)
                    filament.triggerHitStop(0.045f)
                    sound.playSlam()
                }

                override fun onBaseBeam(from: Vec2, fromY: Float, to: Vec2, hex: String, thickness: Float) {
                    val y1 = surfaceY(from.x, from.y) + fromY
                    val y2 = surfaceY(to.x, to.y) + 0.95f
                    filament.addWorldBeam(from.x, y1, from.y, to.x, y2, to.y, thickness, hex, if (fromY > 10f) 0.45f else 0.18f)
                    sound.playShot(if (hex == "#38BDF8") 1.38f else if (hex == "#FFF7CC") 0.84f else 1.15f, false)
                }

                override fun onBaseRing(at: Vec2, radius: Float, r: Float, g: Float, b: Float) {
                    val y = surfaceY(at.x, at.y)
                    filament.addRing(at.x, y, at.y, radius, r, g, b)
                }

                override fun onBaseUnderAttack() {
                    sound.playBossWarn()
                    showToast("ВНИМАНИЕ: БАЗА ПОД АТАКОЙ!")
                }

                override fun onBaseBuildingDestroyed(title: String, isHq: Boolean) {
                    filament.addShake(if (isHq) 0.90f else 0.45f)
                    sound.playSlam()
                    showToast(if (isHq) "ШТАБ УНИЧТОЖЕН!" else "РАЗРУШЕНО: $title")
                }

                override fun onOreDeposited(amount: Int) {
                    sound.playPickup(false)
                    showToast("ХАРВЕСТЕР ДОСТАВИЛ +$$amount РУДЫ")
                }
            }
        )
        sim = run
        cachedMinimapObstacles = run.arena?.obstacles?.map { o ->
            val rad = o.yaw * PI / 180.0
            MinimapObstacle(o.x, o.z, o.width, o.depth, cos(rad).toFloat(), sin(rad).toFloat())
        }.orEmpty()
        joyX = 0f
        joyZ = 0f
        hurtFlash = 0f
        toastMsg = ""
        toastTimer = 0f
        hudPublishAccum = 0f
        offers = emptyList()
        lastResult = null
        filament.simulation = run
        filament.activeBiome = biome
        filament.isInCombat = true
        filament.resetCamera()
        setUiScreen(UiScreen.COMBAT)
        publishHud(run, lastFps)
    }

    private fun stepGameLoop(dt: Float, fps: Float) {
        lastFps = fps
        val run = sim ?: return
        if (screen != UiScreen.COMBAT) return

        if (hurtFlash > 0f) hurtFlash = max(0f, hurtFlash - dt * 2.8f)
        if (toastTimer > 0f) {
            toastTimer = max(0f, toastTimer - dt)
            if (toastTimer <= 0f) toastMsg = ""
        }

        if (!run.paused && !run.choosing && !run.finished) {
            run.step(dt, Vec2(joyX, joyZ))
            if (run.choosing && run.offers.isNotEmpty()) {
                joyX = 0f
                joyZ = 0f
                offers = run.offers.mapNotNull { id -> catalog.abilities.getOrNull(id) }
                publishHud(run, fps)
                setUiScreen(UiScreen.OFFERS)
                return
            } else if (run.finished) {
                joyX = 0f
                joyZ = 0f
                finishRun(run)
                return
            }
        }

        hudPublishAccum += dt
        if (hudPublishAccum >= 0.05f) {
            hudPublishAccum = 0f
            publishHud(run, fps)
        }
    }

    private fun publishHud(run: RunSimulation, fps: Float) {
        val boss = run.activeBoss
        val bp = if (boss != null) BossRules.forBiome(run.biome) else null
        val readySynths = catalog.recipes.count { run.loadout.canCraft(it) }
        val modeTag = when (run.mode) {
            RunMode.Sprint -> "СПРИНТ"
            RunMode.Gate -> "ВРАТА"
            RunMode.Endless -> "БЕСК."
        }
        val vehLabel = if (run.vehicleRemaining > 0f) {
            when (run.vehicleKind) {
                0 -> "БАЙК"
                1 -> "ТУРБО"
                2 -> "ТУРЕЛЬ"
                else -> "МЕХ"
            }
        } else null

        val focusStr = when (run.focus) {
            RunFocus.Assault -> "ШТУРМ"
            RunFocus.Endurance -> "СТОЙКОСТЬ"
            RunFocus.Scavenge -> "ДОБЫЧА"
            RunFocus.Neutral -> ""
        }

        val blips = ArrayList<MinimapBlip>(run.enemies.size + 24)
        for (item in run.items) {
            when (item.kind) {
                ActorKind.Crate -> blips.add(MinimapBlip(item.position.x, item.position.y, 3))
                ActorKind.FusionCell -> blips.add(MinimapBlip(item.position.x, item.position.y, 4))
                ActorKind.Vehicle -> blips.add(MinimapBlip(item.position.x, item.position.y, 5))
                else -> {}
            }
        }
        for (e in run.enemies) {
            val k = when {
                e.isBoss -> 2
                e.kind == ActorKind.Armored -> 1
                else -> 0
            }
            blips.add(MinimapBlip(e.position.x, e.position.y, k))
        }
        run.incomingWave?.let { wp -> blips.add(MinimapBlip(wp.x, wp.y, 6)) }
        if (run.echo.isActive) {
            val ep = run.echo.position
            blips.add(MinimapBlip(ep.x, ep.y, 7))
        }
        // Base HQ, Built Structures, Ore Crystal Fields & Harvesters on Minimap
        if (run.base.hq.isAlive) {
            blips.add(MinimapBlip(run.base.hq.position.x, run.base.hq.position.y, 8))
        }
        for (sl in run.base.slots) {
            val b = sl.building ?: continue
            if (b.isAlive) blips.add(MinimapBlip(b.position.x, b.position.y, 9))
        }
        for (node in run.base.oreNodes) {
            blips.add(MinimapBlip(node.x, node.y, 10))
        }
        for (h in run.base.harvesters) {
            blips.add(MinimapBlip(h.position.x, h.position.y, 10))
        }

        val activeAb = run.loadout.ranks.entries
            .filter { it.key in 0..15 && it.value > 0 }
            .sortedBy { it.key }
            .map { it.key to it.value }
        val activeSynths = run.loadout.ranks.entries.count { it.key >= 100 && it.value > 0 }

        hud = HudSnapshot(
            elapsed = run.elapsed,
            score = run.score,
            kills = run.kills,
            level = run.level,
            xp = run.experience.toFloat(),
            xpNeed = max(1, run.experienceTarget).toFloat(),
            hp = run.loadout.health,
            maxHp = run.loadout.stats.health,
            combo = run.combo,
            charge = run.loadout.synthesisCharge,
            fps = fps.toInt(),
            hurtAlpha = hurtFlash,
            bossName = bp?.name,
            bossHp = boss?.health ?: 0f,
            bossMaxHp = boss?.maximum ?: 1f,
            bossWarning = boss?.telegraphActive == true,
            vehicleKind = vehLabel,
            vehicleTimer = run.vehicleRemaining,
            echoReady = run.echo.canTrigger(run.position),
            echoActive = run.echo.isActive,
            echoEarned = run.echo.earned,
            echoUsesLeft = max(0, RunEcho.UsesPerRun - run.echo.used),
            synthReadyCount = readySynths,
            activeAbilityIcons = activeAb,
            activeSynthCount = activeSynths,
            modeLabel = modeTag,
            focusLabel = focusStr,
            toast = toastMsg,
            baseOre = run.base.ore,
            baseHqHp = run.base.hq.health,
            baseHqMaxHp = run.base.hq.maxHealth,
            basePowerProd = run.base.powerProduced,
            basePowerUsed = run.base.powerUsed,
            baseLowPower = run.base.lowPower,
            baseUnderAttack = run.base.baseUnderAttackTimer > 0f,
            baseHasRadar = run.base.hasRadar,
            baseSuperCharge = run.base.superweaponCharge,
            baseSuperReady = run.base.superweaponReady,
            baseBuildingsCount = run.base.slots.count { it.building?.isAlive == true },
            minimap = MinimapSnapshot(
                playerX = run.position.x,
                playerZ = run.position.y,
                headingX = run.heading.x,
                headingZ = run.heading.y,
                bounds = catalog.bounds,
                obstacles = cachedMinimapObstacles,
                blips = blips,
            ),
        )
    }

    private fun finishRun(run: RunSimulation) {
        val prevBest = if (run.mode == RunMode.Sprint) profile.sprintBest else profile.best
        val reward = run.settle(profile)
        val newRec = (if (run.mode == RunMode.Sprint) profile.sprintBest else profile.best) > prevBest
        persistProfile()
        val victory = run.cleared || (run.mode == RunMode.Sprint && run.loadout.health > 0f)
        if (victory) sound.playVictory() else sound.playDefeat()
        lastResult = RunResultData(
            victory = victory,
            score = run.score,
            kills = run.kills,
            level = run.level,
            elapsed = run.elapsed,
            reward = reward,
            newRecord = newRec,
        )
        setUiScreen(UiScreen.RESULTS)
    }

    private fun pauseRun() {
        sim?.paused = true
        joyX = 0f
        joyZ = 0f
        sound.playUiClick()
        setUiScreen(UiScreen.PAUSE)
    }

    private fun resumeRun() {
        val s = sim
        s?.paused = false
        s?.grantGrace(0.45f)
        sound.playUiClick()
        setUiScreen(UiScreen.COMBAT)
        if (s != null) publishHud(s, lastFps)
    }

    private fun exitToHub() {
        sim = null
        filament.simulation = null
        filament.isInCombat = false
        filament.showcaseHeroId = profile.selected
        joyX = 0f
        joyZ = 0f
        sound.playUiClick()
        setUiScreen(UiScreen.HUB)
        profileTick++
    }

    private fun showToast(text: String) {
        toastMsg = text
        toastTimer = 2.4f
    }

    private fun persistProfile() {
        profile.save(profileFile, sync = false)
        profileTick++
    }

    private fun savePrefs() {
        getSharedPreferences("onemore_filament_prefs", Context.MODE_PRIVATE).edit()
            .putInt("biome", selectedBiome)
            .putInt("quality", qualityTier)
            .putBoolean("rayTracing", rayTracingOn)
            .putBoolean("dynamicRes", dynamicResOn)
            .putBoolean("cameraShake", cameraShakeOn)
            .putInt("fpsCap", fpsCap)
            .putBoolean("music", musicOn)
            .putBoolean("sfx", sfxOn)
            .putBoolean("blenderArenas", blenderArenas)
            .apply()
    }

    override fun onResume() {
        super.onResume()
        sound.startMusic()
        sound.setMusicDucked(screen != UiScreen.COMBAT && screen != UiScreen.HUB)
        filament.startLoop()
    }

    override fun onPause() {
        super.onPause()
        getSharedPreferences("onemore_filament_prefs", Context.MODE_PRIVATE).edit()
            .putBoolean("bootInProgress", false)
            .apply()
        if (screen == UiScreen.COMBAT) pauseRun()
        sound.pauseMusic()
        filament.stopLoop()
        profile.save(profileFile, sync = true)
    }

    override fun onDestroy() {
        super.onDestroy()
        mainHandler.removeCallbacksAndMessages(null)
        filament.detach()
        sound.release()
    }
}
