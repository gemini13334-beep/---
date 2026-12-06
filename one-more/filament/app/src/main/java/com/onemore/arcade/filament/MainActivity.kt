package com.onemore.arcade.filament

import android.content.Context
import android.os.Bundle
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
import com.onemore.arcade.filament.core.BossRules
import com.onemore.arcade.filament.core.Catalog
import com.onemore.arcade.filament.core.Profile
import com.onemore.arcade.filament.core.RunCallbacks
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
import kotlin.math.max

class MainActivity : ComponentActivity() {

    private lateinit var catalog: Catalog
    private lateinit var profile: Profile
    private lateinit var profileFile: File
    private lateinit var sound: SoundEngine
    private lateinit var filament: FilamentArenaController
    private val arenaLayouts = arrayOfNulls<ArenaLayout>(5)

    private var screen by mutableStateOf(UiScreen.HUB)
    private var selectedBiome by mutableIntStateOf(1) // Default City Depot (depot-combat.png)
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

    private var sim: RunSimulation? = null
    private var cachedMinimapObstacles: List<MinimapObstacle> = emptyList()
    @Volatile private var joyX = 0f
    @Volatile private var joyZ = 0f
    private var hurtFlash = 0f
    private var toastMsg = ""
    private var toastTimer = 0f
    private var hudPublishAccum = 0f

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val crashFile = File(filesDir, "last_crash.txt")
        if (crashFile.exists()) {
            lastCrashText = runCatching { crashFile.readText().take(900) }.getOrNull()
            runCatching { crashFile.delete() }
        }
        val prevHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                val trace = android.util.Log.getStackTraceString(throwable)
                crashFile.writeText("Thread=${thread.name}\n$trace")
            }
            prevHandler?.uncaughtException(thread, throwable)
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
            qualityTier = this@MainActivity.qualityTier
            rayTracingEnabled = this@MainActivity.rayTracingOn
            dynamicResEnabled = this@MainActivity.dynamicResOn
            cameraShakeEnabled = this@MainActivity.cameraShakeOn
            targetFps = this@MainActivity.fpsCap
            useBlenderArenas = this@MainActivity.blenderArenas
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when (screen) {
                    UiScreen.COMBAT -> pauseRun()
                    UiScreen.PAUSE -> resumeRun()
                    UiScreen.SYNTH -> if (sim != null) resumeRun() else screen = UiScreen.HUB
                    UiScreen.HEROES, UiScreen.AWAKENING, UiScreen.GATES, UiScreen.SETTINGS -> screen = UiScreen.HUB
                    UiScreen.RESULTS -> exitToHub()
                    UiScreen.OFFERS -> {} // Wait for offer choice
                    UiScreen.HUB -> finish()
                }
            }
        })

        setContent {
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
                    lastCrashText = lastCrashText,
                    onDismissCrash = { lastCrashText = null },
                    onSelectBiome = { idx ->
                        selectedBiome = idx.coerceIn(0, 4)
                        filament.activeBiome = selectedBiome
                        savePrefs()
                    },
                    onSelectMode = { m -> selectedMode = m.coerceIn(0, 2) },
                    onSelectGate = { g ->
                        selectedGate = g.coerceIn(0, catalog.gateLevels.lastIndex)
                        selectedMode = 2
                        profileTick++
                    },
                    onStartGateRun = { g ->
                        selectedGate = g.coerceIn(0, catalog.gateLevels.lastIndex)
                        selectedMode = 2
                        startRun()
                    },
                    onNavigate = { target ->
                        if (target == UiScreen.SYNTH && sim != null) {
                            sim?.paused = true
                            joyX = 0f
                            joyZ = 0f
                        }
                        screen = target
                    },
                    onStartRun = { startRun() },
                    onRotateShowcase = { delta -> filament.showcaseDragYaw += delta },
                    onSelectHero = { id ->
                        val h = catalog.heroes.firstOrNull { it.id == id } ?: return@OneMoreRootUi
                        if (profile.selectOrBuyHero(h)) {
                            filament.showcaseHeroId = profile.selected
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
                        savePrefs()
                    },
                    onToggleRayTracing = { on ->
                        rayTracingOn = on
                        filament.rayTracingEnabled = on
                        savePrefs()
                    },
                    onToggleDynamicRes = { on ->
                        dynamicResOn = on
                        filament.dynamicResEnabled = on
                        savePrefs()
                    },
                    onToggleCameraShake = { on ->
                        cameraShakeOn = on
                        filament.cameraShakeEnabled = on
                        savePrefs()
                    },
                    onSetFpsCap = { cap ->
                        fpsCap = cap
                        filament.targetFps = cap
                        savePrefs()
                    },
                    onToggleMusic = { on ->
                        musicOn = on
                        sound.musicEnabled = on
                        savePrefs()
                    },
                    onToggleSfx = { on ->
                        sfxOn = on
                        sound.sfxEnabled = on
                        savePrefs()
                    },
                    onToggleBlenderArenas = { on ->
                        blenderArenas = on
                        filament.useBlenderArenas = on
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
                        val had100 = (s?.loadout?.rank(100) ?: 0) > 0
                        val had101 = (s?.loadout?.rank(101) ?: 0) > 0
                        s?.choose(slot)
                        offers = emptyList()
                        if (!had100 && (s?.loadout?.rank(100) ?: 0) > 0) {
                            sound.playSynth()
                            showToast("СИНТЕЗ ОТКРЫТ: ПЕРЕГРУЗКА!")
                        } else if (!had101 && (s?.loadout?.rank(101) ?: 0) > 0) {
                            sound.playSynth()
                            showToast("СИНТЕЗ ОТКРЫТ: ВИХРЬ!")
                        } else {
                            sound.playPickup(true)
                        }
                        screen = UiScreen.COMBAT
                    },
                    onCraftSynth = { recipeId ->
                        val s = sim ?: return@OneMoreRootUi
                        if (s.loadout.craft(recipeId)) {
                            sound.playSynth()
                            showToast("СИНТЕЗ: ${catalog.recipe(recipeId)?.name ?: ""}")
                            profileTick++
                        }
                    },
                    onTriggerEcho = {
                        if (sim?.triggerEcho() == true) {
                            filament.triggerHeroPop()
                            sound.playSynth()
                            showToast("ЭХО МАРШРУТА АКТИВИРОВАНО")
                        }
                    },
                    onRetry = { startRun() },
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
                override fun onShot(from: Vec2, to: Vec2, styleId: Int) {
                    val dir = (to - from).normalized()
                    val muzzleX = from.x + dir.x * 0.55f
                    val muzzleZ = from.y + dir.y * 0.55f
                    val mounted = (sim?.vehicleRemaining ?: 0f) > 0f
                    val y1 = surfaceY(muzzleX, muzzleZ) + (if (mounted) 1.56f else 1.22f)
                    val y2 = surfaceY(to.x, to.y) + 0.92f
                    filament.addBeam(muzzleX, y1, muzzleZ, to.x, y2, to.y, if (styleId >= 110) 1.45f else 0.95f, styleId)
                    filament.aimToward(to.x - from.x, to.y - from.y)
                    sound.playShot()
                }

                override fun onEnemyDefeated(at: Vec2, boss: Boolean, armored: Boolean) {
                    val y = surfaceY(at.x, at.y)
                    filament.addRing(at.x, y, at.y, if (boss) 5.0f else if (armored) 2.2f else 1.4f)
                    if (boss) {
                        filament.addShake(0.75f)
                        filament.triggerHitStop(0.055f)
                        sound.playSlam()
                        showToast("БОСС ПОВЕРЖЕН!")
                    } else {
                        if (armored) filament.addShake(0.22f)
                        sound.playHit()
                    }
                }

                override fun onPlayerDamaged(amount: Float) {
                    hurtFlash = 1.0f
                    filament.triggerHurtAnim()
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
                            filament.addRing(at.x, y, at.y, 2.4f)
                            sound.playHit()
                        }
                        ActorKind.Vehicle -> {
                            sound.playSynth()
                            showToast("ТЕХНИКА АКТИВИРОВАНА!")
                        }
                        else -> {}
                    }
                }

                override fun onCellCollected(recipeId: Int, upgraded: Boolean) {
                    val name = catalog.recipe(recipeId)?.name ?: "СИНТЕЗ"
                    showToast(if (upgraded) "ЭНЕРГОЯЧЕЙКА: $name" else "+6 ЗАРЯД СИНТЕЗА")
                }

                override fun onBossSlammed(center: Vec2) {
                    val y = surfaceY(center.x, center.y)
                    filament.addRing(center.x, y, center.y, 4.6f)
                    filament.addShake(0.68f)
                    filament.triggerHitStop(0.045f)
                    sound.playSlam()
                }
            }
        )
        sim = run
        cachedMinimapObstacles = run.arena?.obstacles?.map { o ->
            MinimapObstacle(o.x, o.z, o.width, o.depth, o.yaw)
        }.orEmpty()
        joyX = 0f
        joyZ = 0f
        hurtFlash = 0f
        toastMsg = ""
        toastTimer = 0f
        offers = emptyList()
        lastResult = null
        filament.simulation = run
        filament.activeBiome = biome
        filament.isInCombat = true
        filament.resetCamera()
        screen = UiScreen.COMBAT
    }

    private fun stepGameLoop(dt: Float, fps: Float) {
        if (hurtFlash > 0f) hurtFlash = max(0f, hurtFlash - dt * 2.8f)
        if (toastTimer > 0f) {
            toastTimer = max(0f, toastTimer - dt)
            if (toastTimer <= 0f) toastMsg = ""
        }

        val run = sim ?: return
        if (screen == UiScreen.COMBAT && !run.paused && !run.choosing && !run.finished) {
            run.step(dt, Vec2(joyX, joyZ))
            if (run.choosing && run.offers.isNotEmpty()) {
                joyX = 0f
                joyZ = 0f
                offers = run.offers.mapNotNull { id -> catalog.abilities.getOrNull(id) }
                screen = UiScreen.OFFERS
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
            val boss = run.activeBoss
            val bp = if (boss != null) BossRules.forBiome(run.biome) else null
            val readySynths = catalog.recipes.count { run.loadout.canCraft(it) }
            val modeChar = when (run.mode) {
                RunMode.Sprint -> "S"
                RunMode.Gate -> "G"
                RunMode.Endless -> "M"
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
                synthReadyCount = readySynths,
                activeAbilityIcons = activeAb,
                activeSynthCount = activeSynths,
                modeLabel = modeChar,
                focusLabel = focusStr,
                toast = toastMsg,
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
    }

    private fun finishRun(run: RunSimulation) {
        val prevBest = if (run.mode == RunMode.Sprint) profile.sprintBest else profile.best
        val reward = run.settle(profile)
        val newRec = (if (run.mode == RunMode.Sprint) profile.sprintBest else profile.best) > prevBest
        persistProfile()
        val victory = run.cleared || (run.mode == RunMode.Sprint && run.loadout.health > 0f)
        lastResult = RunResultData(
            victory = victory,
            score = run.score,
            kills = run.kills,
            level = run.level,
            elapsed = run.elapsed,
            reward = reward,
            newRecord = newRec,
        )
        screen = UiScreen.RESULTS
    }

    private fun pauseRun() {
        sim?.paused = true
        joyX = 0f
        joyZ = 0f
        screen = UiScreen.PAUSE
    }

    private fun resumeRun() {
        sim?.paused = false
        screen = UiScreen.COMBAT
    }

    private fun exitToHub() {
        sim = null
        filament.simulation = null
        filament.isInCombat = false
        filament.showcaseHeroId = profile.selected
        joyX = 0f
        joyZ = 0f
        screen = UiScreen.HUB
        profileTick++
    }

    private fun showToast(text: String) {
        toastMsg = text
        toastTimer = 2.4f
    }

    private fun persistProfile() {
        profile.save(profileFile)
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
        filament.startLoop()
    }

    override fun onPause() {
        super.onPause()
        if (screen == UiScreen.COMBAT) pauseRun()
        sound.pauseMusic()
        filament.stopLoop()
        profile.save(profileFile)
    }

    override fun onDestroy() {
        super.onDestroy()
        filament.detach()
        sound.release()
    }
}
