package com.onemore.arcade.filament.ui

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Typeface
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.onemore.arcade.filament.core.AbilitySpec
import com.onemore.arcade.filament.core.ArsenalCatalog
import com.onemore.arcade.filament.core.BaseBuildingType
import com.onemore.arcade.filament.core.BattlePassCatalog
import com.onemore.arcade.filament.core.CaseDropResult
import com.onemore.arcade.filament.core.Catalog
import com.onemore.arcade.filament.core.EconomyRules
import com.onemore.arcade.filament.core.HeroSpec
import com.onemore.arcade.filament.core.Profile
import com.onemore.arcade.filament.core.RecipeSpec
import com.onemore.arcade.filament.core.RunEcho
import com.onemore.arcade.filament.core.RunReward
import com.onemore.arcade.filament.core.RunSimulation
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

private val Obsidian = Color(0xFF0A0E16)
private val ObsidianGlass = Color(0xDF0D131E)
private val OverlayTop = Color(0xF5090D15)
private val OverlayBottom = Color(0xFC0E1522)
private val PanelBg = Color(0xF2121A28)
private val CardBg = Color(0xE6172234)
private val Gold = Color(0xFFE8AE45)
private val GoldBright = Color(0xFFF6C96A)
private val GoldDim = Color(0xFF7D5C24)
private val Cyan = Color(0xFF39D5F5)
private val Crimson = Color(0xFFEF4444)
private val Emerald = Color(0xFF34D399)
private val TextMain = Color(0xFFF3F6FB)
private val TextSub = Color(0xFF9FB0C7)
private val BorderSubtle = Color(0xFF2A3950)

enum class UiScreen {
    HUB, COMBAT, HEROES, ARSENAL, CASES, BATTLEPASS, AWAKENING, GATES, SETTINGS, PAUSE, OFFERS, SYNTH, BASE_BUILD, RESULTS
}

data class MinimapBlip(
    val x: Float,
    val z: Float,
    val kind: Int, // 0=enemy, 1=armored, 2=boss, 3=crate, 4=cell, 5=vehicle, 6=wave, 7=echo
)

data class MinimapObstacle(
    val x: Float,
    val z: Float,
    val w: Float,
    val d: Float,
    val cosYaw: Float,
    val sinYaw: Float,
)

data class MinimapSnapshot(
    val playerX: Float = 0f,
    val playerZ: Float = 0f,
    val headingX: Float = 0f,
    val headingZ: Float = 1f,
    val bounds: Float = 32f,
    val obstacles: List<MinimapObstacle> = emptyList(),
    val blips: List<MinimapBlip> = emptyList(),
)

data class HudSnapshot(
    val elapsed: Float = 0f,
    val score: Int = 0,
    val kills: Int = 0,
    val level: Int = 1,
    val xp: Float = 0f,
    val xpNeed: Float = 7f,
    val hp: Float = 100f,
    val maxHp: Float = 100f,
    val combo: Int = 0,
    val charge: Int = 12,
    val fps: Int = 60,
    val hurtAlpha: Float = 0f,
    val bossName: String? = null,
    val bossHp: Float = 0f,
    val bossMaxHp: Float = 1f,
    val bossWarning: Boolean = false,
    val vehicleKind: String? = null,
    val vehicleTimer: Float = 0f,
    val echoReady: Boolean = false,
    val echoActive: Boolean = false,
    val echoEarned: Int = 0,
    val echoUsesLeft: Int = 2,
    val synthReadyCount: Int = 0,
    val activeAbilityIcons: List<Pair<Int, Int>> = emptyList(), // (abilityId, rank)
    val activeSynthCount: Int = 0,
    val modeLabel: String = "БЕСК.",
    val focusLabel: String = "",
    val toast: String = "",
    val baseOre: Int = 160,
    val baseHqHp: Float = 1200f,
    val baseHqMaxHp: Float = 1200f,
    val basePowerProd: Int = 15,
    val basePowerUsed: Int = 0,
    val baseLowPower: Boolean = false,
    val baseUnderAttack: Boolean = false,
    val baseHasRadar: Boolean = false,
    val baseSuperCharge: Float = 0f,
    val baseSuperReady: Boolean = false,
    val baseBuildingsCount: Int = 0,
    val minimap: MinimapSnapshot = MinimapSnapshot(),
)

data class RunResultData(
    val victory: Boolean,
    val score: Int,
    val kills: Int,
    val level: Int,
    val elapsed: Float,
    val reward: RunReward,
    val newRecord: Boolean,
)

class AssetBitmapCache(private val context: Context) {
    private val map = HashMap<String, ImageBitmap?>()

    fun get(path: String): ImageBitmap? = map.getOrPut(path) {
        runCatching {
            context.assets.open(path).use { stream ->
                BitmapFactory.decodeStream(stream)?.asImageBitmap()
            }
        }.getOrNull()
    }

    fun exoFontFamily(): FontFamily = runCatching {
        FontFamily(Typeface.createFromAsset(context.assets, "fonts/Exo2.ttf"))
    }.getOrDefault(FontFamily.SansSerif)
}

@Composable
fun OneMoreRootUi(
    stateVersion: Int,
    catalog: Catalog,
    profile: Profile,
    screen: UiScreen,
    selectedBiome: Int,
    selectedMode: Int,
    selectedGate: Int,
    qualityTier: Int,
    rayTracingOn: Boolean,
    dynamicResOn: Boolean,
    cameraShakeOn: Boolean = true,
    fpsCap: Int,
    musicOn: Boolean,
    sfxOn: Boolean,
    blenderArenas: Boolean,
    hud: HudSnapshot,
    simulation: RunSimulation?,
    offers: List<AbilitySpec>,
    result: RunResultData?,
    inspectedWeaponId: Int = 0,
    selectedCaseId: Int = 0,
    lastCaseDrop: CaseDropResult? = null,
    caseOpeningBusy: Boolean = false,
    lastCrashText: String? = null,
    onDismissCrash: () -> Unit = {},
    onInspectWeapon: (Int) -> Unit = {},
    onEquipWeapon: (Int) -> Unit = {},
    onUpgradeWeapon: (Int) -> Unit = {},
    onSelectCase: (Int) -> Unit = {},
    onOpenCase: (Int) -> Unit = {},
    onClaimBpTier: (Int) -> Unit = {},
    onClaimBpMission: (Int) -> Unit = {},
    onQuickBuildBase: (BaseBuildingType) -> Unit = {},
    onUpgradeBaseSlot: (Int) -> Unit = {},
    onRepairBaseSlot: (Int) -> Unit = {},
    onRepairAllBase: () -> Unit = {},
    onSellBaseSlot: (Int) -> Unit = {},
    onFireSuperweapon: () -> Unit = {},
    onSelectBiome: (Int) -> Unit,
    onSelectMode: (Int) -> Unit,
    onSelectGate: (Int) -> Unit,
    onStartGateRun: (Int) -> Unit,
    onNavigate: (UiScreen) -> Unit,
    onStartRun: () -> Unit,
    onRotateShowcase: (Float) -> Unit,
    onSelectHero: (Int) -> Unit,
    onBuyHero: (Int) -> Unit,
    onUpgradeStat: (Int) -> Unit,
    onClaimQuest: (Int) -> Unit,
    onSetQuality: (Int) -> Unit,
    onToggleRayTracing: (Boolean) -> Unit,
    onToggleDynamicRes: (Boolean) -> Unit,
    onToggleCameraShake: (Boolean) -> Unit = {},
    onSetFpsCap: (Int) -> Unit,
    onToggleMusic: (Boolean) -> Unit,
    onToggleSfx: (Boolean) -> Unit,
    onToggleBlenderArenas: (Boolean) -> Unit,
    onJoystick: (Float, Float) -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onExitToHub: () -> Unit,
    onPickOffer: (Int) -> Unit,
    onCraftSynth: (Int) -> Unit,
    onTriggerEcho: () -> Unit,
    onRetry: () -> Unit,
) {
    // Explicitly read stateVersion so mutable Profile/Loadout mutations ALWAYS recompose every screen
    val ver = stateVersion
    val context = LocalContext.current
    val cache = remember { AssetBitmapCache(context) }
    val font = remember { cache.exoFontFamily() }
    Box(modifier = Modifier.fillMaxSize()) {
        // Live 3D Filament PBR Hangar Showcase for ALL 10 heroes (including Vega!) — zero static 2D image!
        if (screen == UiScreen.HUB) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectHorizontalDragGestures { _, dragAmount ->
                            onRotateShowcase(dragAmount * 0.012f)
                        }
                    }
                    .background(
                        Brush.verticalGradient(
                            0.0f to Color(0xA8070B12),
                            0.16f to Color.Transparent,
                            0.58f to Color.Transparent,
                            0.85f to Color(0xDC070B12),
                            1.0f to Color(0xF5070B12),
                        )
                    )
            )
        }

        when (screen) {
            UiScreen.HUB -> HubScreen(
                stateVersion = ver,
                catalog = catalog,
                profile = profile,
                cache = cache,
                font = font,
                selectedBiome = selectedBiome,
                selectedMode = selectedMode,
                selectedGate = selectedGate,
                qualityTier = qualityTier,
                rayTracingOn = rayTracingOn,
                onSelectBiome = onSelectBiome,
                onSelectMode = onSelectMode,
                onNavigate = onNavigate,
                onStartRun = onStartRun,
            )

            UiScreen.COMBAT -> CombatHudScreen(
                catalog = catalog,
                profile = profile,
                cache = cache,
                font = font,
                hud = hud,
                onJoystick = onJoystick,
                onPause = onPause,
                onOpenSynth = { onNavigate(UiScreen.SYNTH) },
                onOpenBaseBuild = { onNavigate(UiScreen.BASE_BUILD) },
                onFireSuperweapon = onFireSuperweapon,
                onTriggerEcho = onTriggerEcho,
            )

            UiScreen.HEROES -> HeroesOverlay(
                stateVersion = ver,
                catalog = catalog,
                profile = profile,
                cache = cache,
                font = font,
                onSelectHero = onSelectHero,
                onBuyHero = onBuyHero,
                onBack = { onNavigate(UiScreen.HUB) },
            )

            UiScreen.ARSENAL -> ArsenalOverlay(
                stateVersion = ver,
                profile = profile,
                inspectedWeaponId = inspectedWeaponId,
                font = font,
                onInspectWeapon = onInspectWeapon,
                onRotateShowcase = onRotateShowcase,
                onEquipWeapon = onEquipWeapon,
                onUpgradeWeapon = onUpgradeWeapon,
                onOpenCases = { onNavigate(UiScreen.CASES) },
                onBack = { onNavigate(UiScreen.HUB) },
            )

            UiScreen.CASES -> CasesOverlay(
                stateVersion = ver,
                profile = profile,
                selectedCaseId = selectedCaseId,
                lastDrop = lastCaseDrop,
                openingBusy = caseOpeningBusy,
                font = font,
                onSelectCase = onSelectCase,
                onRotateShowcase = onRotateShowcase,
                onOpenCase = onOpenCase,
                onEquipWeapon = onEquipWeapon,
                onBack = { onNavigate(UiScreen.HUB) },
            )

            UiScreen.BATTLEPASS -> BattlePassOverlay(
                stateVersion = ver,
                profile = profile,
                font = font,
                onClaimTier = onClaimBpTier,
                onClaimMission = onClaimBpMission,
                onBack = { onNavigate(UiScreen.HUB) },
            )

            UiScreen.AWAKENING -> AwakeningOverlay(
                stateVersion = ver,
                profile = profile,
                font = font,
                onUpgrade = onUpgradeStat,
                onClaimQuest = onClaimQuest,
                onBack = { onNavigate(UiScreen.HUB) },
            )

            UiScreen.GATES -> GatesOverlay(
                stateVersion = ver,
                catalog = catalog,
                profile = profile,
                font = font,
                selectedGate = selectedGate,
                onSelectGate = onSelectGate,
                onStartGateRun = onStartGateRun,
                onBack = { onNavigate(UiScreen.HUB) },
            )

            UiScreen.SETTINGS -> SettingsOverlay(
                font = font,
                qualityTier = qualityTier,
                rayTracingOn = rayTracingOn,
                dynamicResOn = dynamicResOn,
                cameraShakeOn = cameraShakeOn,
                fpsCap = fpsCap,
                musicOn = musicOn,
                sfxOn = sfxOn,
                blenderArenas = blenderArenas,
                onSetQuality = onSetQuality,
                onToggleRayTracing = onToggleRayTracing,
                onToggleDynamicRes = onToggleDynamicRes,
                onToggleCameraShake = onToggleCameraShake,
                onSetFpsCap = onSetFpsCap,
                onToggleMusic = onToggleMusic,
                onToggleSfx = onToggleSfx,
                onToggleBlenderArenas = onToggleBlenderArenas,
                onBack = { onNavigate(UiScreen.HUB) },
            )

            UiScreen.PAUSE -> PauseOverlay(
                font = font,
                hud = hud,
                qualityTier = qualityTier,
                rayTracingOn = rayTracingOn,
                cameraShakeOn = cameraShakeOn,
                musicOn = musicOn,
                sfxOn = sfxOn,
                onSetQuality = onSetQuality,
                onToggleRayTracing = onToggleRayTracing,
                onToggleCameraShake = onToggleCameraShake,
                onToggleMusic = onToggleMusic,
                onToggleSfx = onToggleSfx,
                onResume = onResume,
                onExitToHub = onExitToHub,
            )

            UiScreen.OFFERS -> OffersOverlay(
                catalog = catalog,
                offers = offers,
                simulation = simulation,
                cache = cache,
                font = font,
                onPick = onPickOffer,
            )

            UiScreen.SYNTH -> SynthOverlay(
                stateVersion = ver,
                catalog = catalog,
                simulation = simulation,
                cache = cache,
                font = font,
                onCraft = onCraftSynth,
                onClose = { if (simulation != null) onResume() else onNavigate(UiScreen.HUB) },
            )

            UiScreen.BASE_BUILD -> BaseBuildOverlay(
                stateVersion = ver,
                simulation = simulation,
                font = font,
                onQuickBuild = onQuickBuildBase,
                onUpgradeSlot = onUpgradeBaseSlot,
                onRepairSlot = onRepairBaseSlot,
                onRepairAll = onRepairAllBase,
                onSellSlot = onSellBaseSlot,
                onClose = onResume,
            )

            UiScreen.RESULTS -> ResultsOverlay(
                result = result,
                font = font,
                onRetry = onRetry,
                onHub = onExitToHub,
            )
        }

        if (!lastCrashText.isNullOrBlank()) {
            ConfirmModal(
                title = "Диагностика прошлого запуска",
                body = lastCrashText,
                confirmText = "Закрыть",
                enabled = true,
                font = font,
                onConfirm = onDismissCrash,
                onCancel = onDismissCrash,
            )
        }
    }
}

@Composable
private fun HubScreen(
    stateVersion: Int,
    catalog: Catalog,
    profile: Profile,
    cache: AssetBitmapCache,
    font: FontFamily,
    selectedBiome: Int,
    selectedMode: Int,
    selectedGate: Int,
    qualityTier: Int,
    rayTracingOn: Boolean,
    onSelectBiome: (Int) -> Unit,
    onSelectMode: (Int) -> Unit,
    onNavigate: (UiScreen) -> Unit,
    onStartRun: () -> Unit,
) {
    @Suppress("UNUSED_VARIABLE")
    val sync = stateVersion
    val hero = catalog.heroes.firstOrNull { it.id == profile.selected } ?: catalog.heroes.first()
    val biome = catalog.biomes.getOrNull(selectedBiome) ?: catalog.biomes.first()
    val gateLabels = arrayOf("E", "D", "C", "B", "A", "S", "SS")
    val gateTag = gateLabels.getOrElse(selectedGate) { "E" }
    val modeNames = listOf("Бесконечный", "Спринт 1:00", "Врата $gateTag")
    val qualityName = when (qualityTier) {
        0 -> "Низкая"
        1 -> "Высокая"
        else -> "Максимум"
    }
    val claimableQuests = (0..2).count { i ->
        profile.questTiers[i] < EconomyRules.MaxQuestTier &&
            profile.questProgress[i] >= EconomyRules.questTarget(i, profile.questTiers[i])
    }
    val awakenAlert = profile.points > 0 || claimableQuests > 0
    val equippedWpn = ArsenalCatalog.byId(profile.equippedWeapon)
    val equippedLv = profile.weaponLevel(equippedWpn.id)
    val wpnCol = rarityColor(equippedWpn.rarity)
    val bpTier = profile.bpTier()
    val bpAlert = profile.claimableBpCount()
    val freeCaseTotal = profile.totalFreeCases()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding(),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        // Top Obsidian Cinema Bar with gold hairline
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(ObsidianGlass)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "ONE MORE",
                        color = TextMain,
                        fontFamily = font,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 19.sp,
                        letterSpacing = 2.sp,
                    )
                    Text(
                        text = "${biome.name} · ${modeNames.getOrElse(selectedMode) { "Бесконечный" }}",
                        color = GoldBright,
                        fontFamily = font,
                        fontWeight = FontWeight.Medium,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StatChip("ДЕТАЛИ", "${profile.weaponParts}", Emerald, font)
                    StatChip("КРЕДИТЫ", "${profile.credits}", Cyan, font)
                }
            }
            // Quick Free Battle Pass & Cases Banner Strip right below top bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 12.dp, bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Surface(
                    color = if (bpAlert > 0) Color(0xCC12342C) else Color(0xB8131C2B),
                    shape = RoundedCornerShape(9.dp),
                    border = BorderStroke(1.dp, if (bpAlert > 0) Emerald else GoldDim),
                    modifier = Modifier
                        .weight(1.25f)
                        .clickable { onNavigate(UiScreen.BATTLEPASS) },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = if (bpAlert > 0) "ПАСС УР.$bpTier · НАГРАДЫ ($bpAlert)" else "БАТТЛ ПАСС · УР.$bpTier/${BattlePassCatalog.MAX_TIER}",
                            color = if (bpAlert > 0) Emerald else GoldBright,
                            fontFamily = font,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 10.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                Surface(
                    color = if (freeCaseTotal > 0) Color(0xCC2E1D3A) else Color(0xB8131C2B),
                    shape = RoundedCornerShape(9.dp),
                    border = BorderStroke(1.dp, if (freeCaseTotal > 0) Color(0xFFA855F7) else BorderSubtle),
                    modifier = Modifier
                        .weight(0.85f)
                        .clickable { onNavigate(UiScreen.CASES) },
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
                        Text(
                            text = if (freeCaseTotal > 0) "КЕЙСЫ (×$freeCaseTotal)" else "КЕЙСЫ",
                            color = if (freeCaseTotal > 0) Color(0xFFE879F9) else Cyan,
                            fontFamily = font,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 10.sp,
                            maxLines = 1,
                        )
                    }
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(Brush.horizontalGradient(listOf(GoldDim, Gold, GoldDim)))
            )
        }

        // Bottom Tactical Dock
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Selected Hero + Engine Quality Strip
            Surface(
                color = ObsidianGlass,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, BorderSubtle),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onNavigate(UiScreen.HEROES) },
            ) {
                Row(
                    modifier = Modifier.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        HeroAvatar(hero, cache, 44)
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(
                                text = hero.name,
                                color = TextMain,
                                fontFamily = font,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                            )
                            Text(
                                text = "HP ${hero.health.toInt()} · МОЩЬ ${hero.power} · УР. ${profile.hunterLevel}",
                                color = TextSub,
                                fontFamily = font,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "В руках: ${equippedWpn.name} (Ур.$equippedLv)",
                                color = wpnCol,
                                fontFamily = font,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 10.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Surface(
                        color = Color(0x33E8AE45),
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, GoldDim),
                        modifier = Modifier.clickable { onNavigate(UiScreen.SETTINGS) },
                    ) {
                        Text(
                            text = if (rayTracingOn && qualityTier >= 1) "RT · $qualityName" else "PBR · $qualityName",
                            color = if (rayTracingOn && qualityTier >= 1) Cyan else GoldBright,
                            fontFamily = font,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 10.sp,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                        )
                    }
                }
            }

            // Arena Picker Row
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(catalog.biomes.indices.toList()) { idx ->
                    val b = catalog.biomes[idx]
                    val active = idx == selectedBiome
                    Surface(
                        color = if (active) Color(0x4DE8AE45) else ObsidianGlass,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, if (active) Gold else BorderSubtle),
                        modifier = Modifier.clickable { onSelectBiome(idx) },
                    ) {
                        Text(
                            text = b.name,
                            color = if (active) GoldBright else TextSub,
                            fontFamily = font,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                            fontSize = 11.sp,
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
                        )
                    }
                }
            }

            // Mode Picker Row (selecting Gate mode no longer hijacks screen away from Hub)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                modeNames.forEachIndexed { idx, label ->
                    val active = idx == selectedMode
                    Surface(
                        color = if (active) Color(0x4039D5F5) else ObsidianGlass,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, if (active) Cyan else BorderSubtle),
                        modifier = Modifier
                            .weight(1f)
                            .clickable { onSelectMode(idx) },
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 8.dp)) {
                            Text(
                                text = label,
                                color = if (active) Cyan else TextSub,
                                fontFamily = font,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            // Primary Gold Launch CTA
            Button(
                onClick = onStartRun,
                colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = Obsidian),
                shape = RoundedCornerShape(14.dp),
                contentPadding = PaddingValues(vertical = 14.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = "НАЧАТЬ ЗАБЕГ",
                    fontFamily = font,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 16.sp,
                    letterSpacing = 1.6.sp,
                )
            }

            // 5-tab Primary Bottom Navigation (Арсенал, Герои, Пробужд., Врата, Опции) + Синтез quick strip
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                NavTabButton("Арсенал", profile.canUpgradeWeapon(profile.equippedWeapon), font, Modifier.weight(1.1f)) { onNavigate(UiScreen.ARSENAL) }
                NavTabButton("Герои", false, font, Modifier.weight(0.95f)) { onNavigate(UiScreen.HEROES) }
                NavTabButton("Пробужд.", awakenAlert, font, Modifier.weight(1.1f)) { onNavigate(UiScreen.AWAKENING) }
                NavTabButton("Врата", false, font, Modifier.weight(0.9f)) { onNavigate(UiScreen.GATES) }
                NavTabButton("Синтез", false, font, Modifier.weight(0.95f)) { onNavigate(UiScreen.SYNTH) }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CombatHudScreen(
    catalog: Catalog,
    profile: Profile,
    cache: AssetBitmapCache,
    font: FontFamily,
    hud: HudSnapshot,
    onJoystick: (Float, Float) -> Unit,
    onPause: () -> Unit,
    onOpenSynth: () -> Unit,
    onOpenBaseBuild: () -> Unit,
    onFireSuperweapon: () -> Unit,
    onTriggerEcho: () -> Unit,
) {
    val hero = catalog.heroes.firstOrNull { it.id == profile.selected } ?: catalog.heroes.first()
    var joyOrigin by remember { mutableStateOf<Offset?>(null) }
    var joyThumb by remember { mutableStateOf<Offset?>(null) }
    val density = LocalDensity.current
    val maxRadiusPx = with(density) { 44.dp.toPx() }
    val deadZonePx = with(density) { 4.dp.toPx() }
    val followLimitPx = with(density) { 58.dp.toPx() }
    val joyRingPx = with(density) { 42.dp.toPx() }
    val joyTickPx = with(density) { 5.5.dp.toPx() }
    val joyThumbPx = with(density) { 10.dp.toPx() }
    val topSafePx = with(density) { 104.dp.toPx() }
    val bottomSafePx = with(density) { 126.dp.toPx() }
    val joyStroke = remember(density) { Stroke(width = with(density) { 1.2.dp.toPx() }) }
    val thumbStroke = remember(density) { Stroke(width = with(density) { 1.0.dp.toPx() }) }
    val joyPath = remember { Path() }
    val thumbPath = remember { Path() }

    // Guarantee joystick clears cleanly whenever CombatHudScreen leaves composition (level-up, pause, synth, results)
    DisposableEffect(Unit) {
        onDispose {
            onJoystick(0f, 0f)
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // Fullscreen touch surface for dp-scaled Floating Tactical Diamond Joystick (safe-zone guarded)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(maxRadiusPx, deadZonePx, followLimitPx, topSafePx, bottomSafePx) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = true)
                        // Ignore taps inside Top HUD bar or Bottom HUD dock so button clicks never spawn a stray joystick
                        if (down.position.y < topSafePx || down.position.y > size.height - bottomSafePx) {
                            return@awaitEachGesture
                        }
                        var origin = down.position
                        joyOrigin = origin
                        joyThumb = origin
                        onJoystick(0f, 0f)
                        try {
                            while (true) {
                                val ev = awaitPointerEvent()
                                val change = ev.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) break
                                var dx = change.position.x - origin.x
                                var dy = change.position.y - origin.y
                                var dist = hypot(dx, dy)
                                if (dist > followLimitPx) {
                                    val shift = dist - followLimitPx
                                    origin = Offset(origin.x + (dx / dist) * shift, origin.y + (dy / dist) * shift)
                                    joyOrigin = origin
                                    dx = change.position.x - origin.x
                                    dy = change.position.y - origin.y
                                    dist = hypot(dx, dy)
                                }
                                if (dist <= deadZonePx) {
                                    joyThumb = change.position
                                    onJoystick(0f, 0f)
                                } else {
                                    val clamped = min(dist, maxRadiusPx)
                                    val nx = dx / dist
                                    val ny = dy / dist
                                    val linearMag = ((clamped - deadZonePx) / (maxRadiusPx - deadZonePx)).coerceIn(0f, 1f)
                                    val mag = Math.pow(linearMag.toDouble(), 1.25).toFloat()
                                    joyThumb = Offset(origin.x + nx * clamped, origin.y + ny * clamped)
                                    val jx = nx * mag
                                    val jy = ny * mag
                                    val wx = jx * 0.749f - jy * 0.663f
                                    val wz = jx * 0.663f + jy * 0.749f
                                    onJoystick(wx, wz)
                                }
                                change.consume()
                            }
                        } finally {
                            joyOrigin = null
                            joyThumb = null
                            onJoystick(0f, 0f)
                        }
                    }
                }
        )

        // Crimson Edge Hurt Vignette Flash
        if (hud.hurtAlpha > 0.02f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.radialGradient(
                            0.45f to Color.Transparent,
                            1.0f to Crimson.copy(alpha = (hud.hurtAlpha * 0.50f).coerceIn(0f, 0.52f)),
                        )
                    )
            )
        }

        // Tactical Diamond Floating Joystick Overlay (zero per-frame Path/Stroke allocations)
        val origin = joyOrigin
        val thumb = joyThumb
        if (origin != null && thumb != null) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val r = joyRingPx
                joyPath.reset()
                joyPath.moveTo(origin.x, origin.y - r)
                joyPath.lineTo(origin.x + r, origin.y)
                joyPath.lineTo(origin.x, origin.y + r)
                joyPath.lineTo(origin.x - r, origin.y)
                joyPath.close()
                drawPath(joyPath, color = Color(0x400A0E16))
                drawPath(joyPath, color = Gold.copy(alpha = 0.75f), style = joyStroke)
                val tick = joyTickPx
                val ext = tick * 0.45f
                drawLine(GoldBright, Offset(origin.x, origin.y - r - ext), Offset(origin.x, origin.y - r + tick), joyStroke.width * 1.15f)
                drawLine(GoldBright, Offset(origin.x, origin.y + r - tick), Offset(origin.x, origin.y + r + ext), joyStroke.width * 1.15f)
                drawLine(GoldBright, Offset(origin.x - r - ext, origin.y), Offset(origin.x - r + tick, origin.y), joyStroke.width * 1.15f)
                drawLine(GoldBright, Offset(origin.x + r - tick, origin.y), Offset(origin.x + r + ext, origin.y), joyStroke.width * 1.15f)
                drawLine(Cyan.copy(alpha = 0.65f), origin, thumb, joyStroke.width)
                val tr = joyThumbPx
                thumbPath.reset()
                thumbPath.moveTo(thumb.x, thumb.y - tr)
                thumbPath.lineTo(thumb.x + tr, thumb.y)
                thumbPath.lineTo(thumb.x, thumb.y + tr)
                thumbPath.lineTo(thumb.x - tr, thumb.y)
                thumbPath.close()
                drawPath(thumbPath, color = Gold.copy(alpha = 0.90f))
                drawPath(thumbPath, color = TextMain, style = thumbStroke)
            }
        }

        // Top HUD Column
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Surface(
                color = ObsidianGlass,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, GoldDim),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "ONE MORE",
                        color = GoldBright,
                        fontFamily = font,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 11.sp,
                        letterSpacing = 1.0.sp,
                    )
                    Text(
                        text = formatClock(hud.elapsed),
                        color = TextMain,
                        fontFamily = font,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = hud.modeLabel,
                            color = Cyan,
                            fontFamily = font,
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.sp,
                        )
                        Text(
                            text = "${hud.fps} FPS",
                            color = if (hud.fps >= 45) Emerald else GoldBright,
                            fontFamily = font,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 10.sp,
                        )
                        Surface(
                            color = Color(0x44E8AE45),
                            shape = RoundedCornerShape(7.dp),
                            border = BorderStroke(1.dp, Gold),
                            modifier = Modifier
                                .sizeIn(minWidth = 44.dp, minHeight = 32.dp)
                                .clickable { onPause() },
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
                                Text(
                                    text = "||",
                                    color = TextMain,
                                    fontFamily = font,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 12.sp,
                                )
                            }
                        }
                    }
                }
            }

            // Boss Health Banner docked cleanly under Top Status Bar (never buried below Minimap!)
            if (hud.bossName != null) {
                Surface(
                    color = if (hud.bossWarning) Color(0xF02B0B12) else Color(0xE81A0C12),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(if (hud.bossWarning) 2.dp else 1.dp, if (hud.bossWarning) Crimson else Gold),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = hud.bossName,
                                color = TextMain,
                                fontFamily = font,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = if (hud.bossWarning) "ОПАСНОСТЬ: АТАКА!" else "${hud.bossHp.toInt()} / ${hud.bossMaxHp.toInt()}",
                                color = if (hud.bossWarning) Crimson else GoldBright,
                                fontFamily = font,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 11.sp,
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        val frac = (hud.bossHp / max(1f, hud.bossMaxHp)).coerceIn(0f, 1f)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(Color(0xFF2B1218))
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(frac)
                                    .height(6.dp)
                                    .background(Brush.horizontalGradient(listOf(Crimson, Gold)))
                            )
                        }
                    }
                }
            }

            // Left Hero Card + Wrapping Active Abilities Strip & Right Score/Combo + Tactical Minimap
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Surface(
                        color = ObsidianGlass,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, BorderSubtle),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            HeroAvatar(hero, cache, 34)
                            Spacer(Modifier.width(7.dp))
                            Column {
                                Text(
                                    text = "${hero.name} · Lv.${hud.level}",
                                    color = TextMain,
                                    fontFamily = font,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                val sub = when {
                                    hud.vehicleKind != null -> "${hud.vehicleKind} ${kotlin.math.ceil(hud.vehicleTimer).toInt().coerceAtLeast(1)}с"
                                    hud.focusLabel.isNotEmpty() -> "${hud.focusLabel} · ЗАРЯД ${hud.charge}"
                                    else -> "ЗАРЯД: ${hud.charge}"
                                }
                                Text(
                                    text = sub,
                                    color = if (hud.vehicleKind != null) GoldBright else Cyan,
                                    fontFamily = font,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 10.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }

                    // Red Alert 2 Base Status Mini-Strip (HQ HP, Ore $, Power Grid!)
                    val hqFrac = (hud.baseHqHp / max(1f, hud.baseHqMaxHp)).coerceIn(0f, 1f)
                    Surface(
                        color = if (hud.baseUnderAttack) Color(0xE82D0D14) else ObsidianGlass,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(
                            if (hud.baseUnderAttack || hud.baseLowPower) 1.5.dp else 1.dp,
                            when {
                                hud.baseUnderAttack -> Crimson
                                hud.baseLowPower -> GoldBright
                                else -> GoldDim
                            },
                        ),
                        modifier = Modifier.clickable { onOpenBaseBuild() },
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = if (hud.baseUnderAttack) "БАЗА В БОЮ!" else "ШТАБ ${hud.baseHqHp.toInt()}",
                                    color = if (hud.baseUnderAttack) Crimson else Emerald,
                                    fontFamily = font,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 9.sp,
                                )
                                Text(
                                    text = "$${hud.baseOre}",
                                    color = GoldBright,
                                    fontFamily = font,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 10.sp,
                                )
                                Text(
                                    text = if (hud.baseLowPower) "НЕТ ЭН!" else "ЭН ${hud.basePowerProd}/${hud.basePowerUsed}",
                                    color = if (hud.baseLowPower) Crimson else Cyan,
                                    fontFamily = font,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 9.sp,
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .width(126.dp)
                                    .height(4.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(Color(0xFF1A2232))
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(hqFrac)
                                        .height(4.dp)
                                        .background(if (hqFrac > 0.35f) Emerald else Crimson)
                                )
                            }
                        }
                    }

                    // Active acquired abilities & synthesis count strip (wraps cleanly on narrow screens!)
                    if (hud.activeAbilityIcons.isNotEmpty() || hud.activeSynthCount > 0) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            hud.activeAbilityIcons.take(8).forEach { (abId, rank) ->
                                val bmp = cache.get("hud/${abId.coerceIn(0, 15).toString().padStart(2, '0')}.webp")
                                Box(
                                    modifier = Modifier
                                        .size(24.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(ObsidianGlass)
                                        .border(1.dp, GoldDim, RoundedCornerShape(6.dp)),
                                ) {
                                    if (bmp != null) {
                                        Image(bitmap = bmp, contentDescription = null, modifier = Modifier.fillMaxSize())
                                    }
                                    Text(
                                        text = "$rank",
                                        color = GoldBright,
                                        fontFamily = font,
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 8.sp,
                                        modifier = Modifier
                                            .align(Alignment.BottomEnd)
                                            .background(Color(0xCC0A0E16), RoundedCornerShape(3.dp))
                                            .padding(horizontal = 2.dp),
                                    )
                                }
                            }
                            if (hud.activeAbilityIcons.size > 8) {
                                Surface(
                                    color = ObsidianGlass,
                                    shape = RoundedCornerShape(6.dp),
                                    border = BorderStroke(1.dp, BorderSubtle),
                                ) {
                                    Text(
                                        text = "+${hud.activeAbilityIcons.size - 8}",
                                        color = TextSub,
                                        fontFamily = font,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 9.sp,
                                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
                                    )
                                }
                            }
                            if (hud.activeSynthCount > 0) {
                                Surface(
                                    color = Color(0xDD11333E),
                                    shape = RoundedCornerShape(6.dp),
                                    border = BorderStroke(1.dp, Cyan),
                                ) {
                                    Text(
                                        text = "S×${hud.activeSynthCount}",
                                        color = Cyan,
                                        fontFamily = font,
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 9.sp,
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 4.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.width(8.dp))

                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val comboColor = when {
                        hud.combo >= 20 -> Crimson
                        hud.combo >= 12 -> GoldBright
                        hud.combo >= 5 -> Cyan
                        else -> TextSub
                    }
                    Surface(
                        color = ObsidianGlass,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(if (hud.combo >= 10) 1.5.dp else 1.dp, if (hud.combo >= 10) comboColor else BorderSubtle),
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            horizontalAlignment = Alignment.End,
                        ) {
                            Text(
                                text = "${hud.score}",
                                color = GoldBright,
                                fontFamily = font,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 15.sp,
                            )
                            Text(
                                text = if (hud.combo > 1) "×${hud.combo} КОМБО · ${hud.kills}" else "УБИЙСТВ: ${hud.kills}",
                                color = comboColor,
                                fontFamily = font,
                                fontWeight = if (hud.combo >= 5) FontWeight.ExtraBold else FontWeight.SemiBold,
                                fontSize = if (hud.combo >= 12) 11.sp else 10.sp,
                            )
                        }
                    }

                    TacticalMinimap(minimap = hud.minimap)
                }
            }

            if (hud.toast.isNotEmpty()) {
                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Surface(
                        color = ObsidianGlass,
                        shape = RoundedCornerShape(99.dp),
                        border = BorderStroke(1.dp, Gold),
                    ) {
                        Text(
                            text = hud.toast,
                            color = GoldBright,
                            fontFamily = font,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                        )
                    }
                }
            }
        }

        // Bottom HUD: Synth / Echo Pills + Full-Width HP & XP Bars
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    color = if (hud.baseOre >= 50) Color(0xE82A200C) else ObsidianGlass,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.5.dp, if (hud.baseLowPower) Crimson else Gold),
                    modifier = Modifier.clickable { onOpenBaseBuild() },
                ) {
                    Text(
                        text = "БАЗА $${hud.baseOre}",
                        color = if (hud.baseLowPower) Crimson else GoldBright,
                        fontFamily = font,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 10.sp,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                    )
                }

                Surface(
                    color = if (hud.synthReadyCount > 0) Color(0xE00F2F3E) else ObsidianGlass,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, if (hud.synthReadyCount > 0) Cyan else BorderSubtle),
                    modifier = Modifier.clickable { onOpenSynth() },
                ) {
                    Text(
                        text = if (hud.synthReadyCount > 0) "СИНТЕЗ (${hud.synthReadyCount})" else "СИНТЕЗ · ${hud.charge}",
                        color = if (hud.synthReadyCount > 0) Cyan else TextSub,
                        fontFamily = font,
                        fontWeight = FontWeight.Bold,
                        fontSize = 10.sp,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 9.dp),
                    )
                }

                Spacer(Modifier.weight(1f))

                if (hud.baseHasRadar) {
                    Surface(
                        color = if (hud.baseSuperReady) Color(0xF038101E) else ObsidianGlass,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(if (hud.baseSuperReady) 1.5.dp else 1.dp, if (hud.baseSuperReady) Crimson else BorderSubtle),
                        modifier = Modifier.clickable(enabled = hud.baseSuperReady) { onFireSuperweapon() },
                    ) {
                        Text(
                            text = if (hud.baseSuperReady) "ОРБ. УДАР!" else "УДАР ${(hud.baseSuperCharge * 100f).toInt()}%",
                            color = if (hud.baseSuperReady) GoldBright else TextSub,
                            fontFamily = font,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 10.sp,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 9.dp),
                        )
                    }
                }

                if (hud.echoActive || hud.echoReady || hud.echoUsesLeft > 0) {
                    val echoBg = when {
                        hud.echoActive -> Color(0xE80D363D)
                        hud.echoReady -> Color(0xE833250C)
                        else -> ObsidianGlass
                    }
                    val echoBorder = when {
                        hud.echoActive -> Emerald
                        hud.echoReady -> GoldBright
                        else -> BorderSubtle
                    }
                    val echoFg = when {
                        hud.echoActive -> Emerald
                        hud.echoReady -> GoldBright
                        else -> TextSub
                    }
                    val echoLabel = when {
                        hud.echoActive -> "ЭХО!"
                        hud.echoReady -> "ЭХО ГОТ."
                        else -> "ЭХО ${hud.echoEarned}/${RunEcho.KillsRequired}"
                    }
                    Surface(
                        color = echoBg,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(if (hud.echoReady || hud.echoActive) 1.5.dp else 1.dp, echoBorder),
                        modifier = Modifier.clickable(enabled = hud.echoReady) { onTriggerEcho() },
                    ) {
                        Text(
                            text = echoLabel,
                            color = echoFg,
                            fontFamily = font,
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.sp,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 9.dp),
                        )
                    }
                }
            }

            // HP Bar (high-contrast dark text over bright gold fill, bright text over dark/crimson fill)
            val hpFrac = (hud.hp / max(1f, hud.maxHp)).coerceIn(0f, 1f)
            val hpBrush = if (hpFrac > 0.35f) {
                Brush.horizontalGradient(listOf(Color(0xFFD98B2B), GoldBright))
            } else {
                Brush.horizontalGradient(listOf(Color(0xFFB91C1C), Crimson))
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(19.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xD80D131E))
                    .border(1.dp, BorderSubtle, RoundedCornerShape(6.dp))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(hpFrac)
                        .height(19.dp)
                        .background(hpBrush)
                )
                Text(
                    text = "HP ${hud.hp.toInt()} / ${hud.maxHp.toInt()}",
                    color = if (hpFrac > 0.45f) Obsidian else TextMain,
                    fontFamily = font,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 10.sp,
                    modifier = Modifier.align(Alignment.Center),
                )
            }

            // XP Bar
            val xpFrac = (hud.xp / max(1f, hud.xpNeed)).coerceIn(0f, 1f)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color(0xD80D131E))
                    .border(1.dp, BorderSubtle, RoundedCornerShape(4.dp))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(xpFrac)
                        .height(8.dp)
                        .background(Brush.horizontalGradient(listOf(Color(0xFF0EA5E9), Cyan)))
                )
            }
        }
    }
}

@Composable
private fun HeroesOverlay(
    stateVersion: Int,
    catalog: Catalog,
    profile: Profile,
    cache: AssetBitmapCache,
    font: FontFamily,
    onSelectHero: (Int) -> Unit,
    onBuyHero: (Int) -> Unit,
    onBack: () -> Unit,
) {
    @Suppress("UNUSED_VARIABLE")
    val sync = stateVersion
    var confirmBuy by remember { mutableStateOf<HeroSpec?>(null) }

    BackHandler(enabled = confirmBuy != null) { confirmBuy = null }

    OverlayShell("ГЕРОИ · КРЕДИТЫ ${profile.credits}", font, onBack) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(bottom = 16.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            items(catalog.heroes, key = { it.id }) { hero ->
                val owned = profile.owned.contains(hero.id)
                val selected = profile.selected == hero.id
                val price = EconomyRules.heroPrice(hero)
                val spdStr = when {
                    hero.moveBonus > 0.01f -> "+${"%.2f".format(hero.moveBonus).trimEnd('0').trimEnd('.')}"
                    hero.moveBonus < -0.01f -> "%.2f".format(hero.moveBonus).trimEnd('0').trimEnd('.')
                    else -> "0"
                }
                val magStr = "%.1f".format(hero.magnet).trimEnd('0').trimEnd('.')
                Surface(
                    color = if (selected) Color(0xF0212E44) else CardBg,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) Gold else BorderSubtle),
                    modifier = Modifier.clickable {
                        if (owned) onSelectHero(hero.id) else confirmBuy = hero
                    },
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        HeroAvatar(hero, cache, 64)
                        Text(hero.name, color = TextMain, fontFamily = font, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        Text(
                            text = "HP ${hero.health.toInt()} · МОЩЬ ${hero.power}",
                            color = TextSub,
                            fontFamily = font,
                            fontSize = 10.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "СКР $spdStr · МАГН. $magStr",
                            color = Cyan,
                            fontFamily = font,
                            fontSize = 10.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val badgeText = when {
                            selected -> "ВЫБРАН"
                            owned -> "ВЫБРАТЬ"
                            else -> "КУПИТЬ · $price"
                        }
                        Surface(
                            color = if (selected) Gold else if (owned) Color(0x3339D5F5) else Color(0x33E8AE45),
                            shape = RoundedCornerShape(8.dp),
                        ) {
                            Text(
                                text = badgeText,
                                color = if (selected) Obsidian else if (owned) Cyan else GoldBright,
                                fontFamily = font,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 10.sp,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            )
                        }
                    }
                }
            }
        }
    }

    confirmBuy?.let { hero ->
        val price = EconomyRules.heroPrice(hero)
        ConfirmModal(
            title = "Открыть героя ${hero.name}?",
            body = "Стоимость: $price кредитов. У вас: ${profile.credits}.",
            confirmText = if (profile.credits >= price) "Купить" else "Недостаточно",
            enabled = profile.credits >= price,
            font = font,
            onConfirm = {
                onBuyHero(hero.id)
                confirmBuy = null
            },
            onCancel = { confirmBuy = null },
        )
    }
}

@Composable
private fun AwakeningOverlay(
    stateVersion: Int,
    profile: Profile,
    font: FontFamily,
    onUpgrade: (Int) -> Unit,
    onClaimQuest: (Int) -> Unit,
    onBack: () -> Unit,
) {
    @Suppress("UNUSED_VARIABLE")
    val sync = stateVersion
    val statNames = listOf(
        "Сила атаки (+урон)",
        "Живучесть (+HP)",
        "Ловкость (+скорость)",
        "Притяжение (+магнит)",
        "Броня (+защита)",
    )
    val questTitles = listOf("Уничтожить врагов", "Завершить забеги", "Набрать очки")
    val needXp = max(1, EconomyRules.hunterThreshold(profile.hunterLevel))
    val xpFrac = (profile.hunterXp.toFloat() / needXp).coerceIn(0f, 1f)

    OverlayShell("ПРОБУЖДЕНИЕ · ОЧКОВ: ${profile.points}", font, onBack) {
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(bottom = 16.dp),
        ) {
            item {
                Surface(color = CardBg, shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, GoldDim)) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("ОХОТНИК УР. ${profile.hunterLevel}", color = GoldBright, fontFamily = font, fontWeight = FontWeight.ExtraBold, fontSize = 13.sp)
                            Text("${profile.hunterXp} / $needXp XP", color = Cyan, fontFamily = font, fontWeight = FontWeight.SemiBold, fontSize = 11.sp)
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(7.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(Obsidian)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(xpFrac)
                                    .height(7.dp)
                                    .background(Brush.horizontalGradient(listOf(Gold, Cyan)))
                            )
                        }
                    }
                }
            }
            items(statNames.indices.toList()) { idx ->
                val rank = profile.stats[idx]
                val cap = EconomyRules.statCap(idx)
                Surface(color = CardBg, shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, BorderSubtle)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${statNames[idx]} · $rank / $cap", color = TextMain, fontFamily = font, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            Spacer(Modifier.height(4.dp))
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(0.82f)
                                    .height(5.dp)
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(Obsidian)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth((rank.toFloat() / max(1, cap)).coerceIn(0f, 1f))
                                        .height(5.dp)
                                        .background(Gold)
                                )
                            }
                        }
                        Spacer(Modifier.width(8.dp))
                        Button(
                            onClick = { onUpgrade(idx) },
                            enabled = profile.points > 0 && rank < cap,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Gold,
                                contentColor = Obsidian,
                                disabledContainerColor = Color(0xFF1F2A3C),
                                disabledContentColor = TextSub,
                            ),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        ) {
                            Text(if (rank >= cap) "MAX" else "+1", fontFamily = font, fontWeight = FontWeight.ExtraBold, fontSize = 12.sp)
                        }
                    }
                }
            }
            item {
                Spacer(Modifier.height(4.dp))
                Text("КОНТРАКТЫ", color = Cyan, fontFamily = font, fontWeight = FontWeight.Bold, fontSize = 12.sp)
            }
            items(questTitles.indices.toList()) { idx ->
                val tier = profile.questTiers[idx]
                val target = max(1L, EconomyRules.questTarget(idx, tier))
                val progress = profile.questProgress[idx]
                val rewardCr = EconomyRules.questCredits(idx, tier)
                val rewardXp = EconomyRules.questXp(idx, tier)
                val ready = progress >= target && tier < EconomyRules.MaxQuestTier
                val frac = (progress.toFloat() / target.toFloat()).coerceIn(0f, 1f)
                Surface(color = CardBg, shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, if (ready) Emerald else BorderSubtle)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("${questTitles[idx]} · Этап ${tier + 1}", color = TextMain, fontFamily = font, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            Text("${min(progress, target)} / $target · +$rewardCr кр. · +$rewardXp XP", color = TextSub, fontFamily = font, fontSize = 11.sp)
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(0.9f)
                                    .height(5.dp)
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(Obsidian)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(frac)
                                        .height(5.dp)
                                        .background(if (ready) Emerald else Cyan)
                                )
                            }
                        }
                        Spacer(Modifier.width(8.dp))
                        val maxedQuest = tier >= EconomyRules.MaxQuestTier
                        Button(
                            onClick = { onClaimQuest(idx) },
                            enabled = ready,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Emerald,
                                contentColor = Obsidian,
                                disabledContainerColor = Color(0xFF1F2A3C),
                                disabledContentColor = TextSub,
                            ),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            Text(if (maxedQuest) "ГОТОВО" else "ЗАБРАТЬ", fontFamily = font, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GatesOverlay(
    stateVersion: Int,
    catalog: Catalog,
    profile: Profile,
    font: FontFamily,
    selectedGate: Int,
    onSelectGate: (Int) -> Unit,
    onStartGateRun: (Int) -> Unit,
    onBack: () -> Unit,
) {
    @Suppress("UNUSED_VARIABLE")
    val sync = stateVersion
    val ranks = arrayOf("E", "D", "C", "B", "A", "S", "SS")
    OverlayShell("ВРАТА · УР. ОХОТНИКА ${profile.hunterLevel}", font, onBack) {
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(bottom = 16.dp),
        ) {
            items(catalog.gateLevels.indices.toList()) { idx ->
                val reqLevel = catalog.gateLevels[idx]
                val unlocked = profile.hunterLevel >= reqLevel
                val wins = profile.gateWins.getOrElse(idx) { 0L }
                val rankName = ranks.getOrElse(idx) { "S+" }
                val bonus = EconomyRules.gateWinBonus(idx)
                val firstBonus = EconomyRules.gateFirstClearBonus(idx)
                val isSelected = idx == selectedGate
                Surface(
                    color = if (isSelected) Color(0xF01F2C42) else CardBg,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(if (isSelected) 1.5.dp else 1.dp, if (isSelected) Cyan else if (unlocked) GoldDim else BorderSubtle),
                    modifier = Modifier.clickable(enabled = unlocked) { onSelectGate(idx) },
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Врата $rankName · Побед: $wins",
                                color = if (unlocked) TextMain else TextSub,
                                fontFamily = font,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                            )
                            Text(
                                text = if (wins == 0L) "Ур. $reqLevel · Бонус +$bonus (+$firstBonus 1-й раз)" else "Ур. $reqLevel · Награда +$bonus кр.",
                                color = TextSub,
                                fontFamily = font,
                                fontSize = 11.sp,
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Button(
                            onClick = { onStartGateRun(idx) },
                            enabled = unlocked,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Gold,
                                contentColor = Obsidian,
                                disabledContainerColor = Color(0xFF1F2A3C),
                                disabledContentColor = TextSub,
                            ),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            Text(if (unlocked) "В БОЙ" else "УР. $reqLevel", fontFamily = font, fontWeight = FontWeight.ExtraBold, fontSize = 11.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsOverlay(
    font: FontFamily,
    qualityTier: Int,
    rayTracingOn: Boolean,
    dynamicResOn: Boolean,
    cameraShakeOn: Boolean,
    fpsCap: Int,
    musicOn: Boolean,
    sfxOn: Boolean,
    blenderArenas: Boolean,
    onSetQuality: (Int) -> Unit,
    onToggleRayTracing: (Boolean) -> Unit,
    onToggleDynamicRes: (Boolean) -> Unit,
    onToggleCameraShake: (Boolean) -> Unit,
    onSetFpsCap: (Int) -> Unit,
    onToggleMusic: (Boolean) -> Unit,
    onToggleSfx: (Boolean) -> Unit,
    onToggleBlenderArenas: (Boolean) -> Unit,
    onBack: () -> Unit,
) {
    OverlayShell("НАСТРОЙКИ FILAMENT PBR + RT", font, onBack) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("КАЧЕСТВО ГРАФИКИ (PBR, BLOOM, SSAO, ТЕНИ)", color = GoldBright, fontFamily = font, fontWeight = FontWeight.Bold, fontSize = 11.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                listOf("Низкая", "Высокая", "Максимум").forEachIndexed { idx, label ->
                    val active = qualityTier == idx
                    Surface(
                        color = if (active) Gold else CardBg,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, if (active) GoldBright else BorderSubtle),
                        modifier = Modifier
                            .weight(1f)
                            .clickable { onSetQuality(idx) },
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 10.dp)) {
                            Text(label, color = if (active) Obsidian else TextMain, fontFamily = font, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                    }
                }
            }

            SettingToggleRow("Лучи контактных теней (SSCT)", rayTracingOn, font, onToggleRayTracing)
            SettingToggleRow("Динамическое разрешение (Dynamic Res)", dynamicResOn, font, onToggleDynamicRes)
            SettingToggleRow("Тряска камеры (отдача ударов)", cameraShakeOn, font, onToggleCameraShake)

            Text("ОГРАНИЧЕНИЕ КАДРОВ (FPS)", color = GoldBright, fontFamily = font, fontWeight = FontWeight.Bold, fontSize = 11.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                listOf(30, 60, 120).forEach { cap ->
                    val active = fpsCap == cap
                    Surface(
                        color = if (active) Cyan else CardBg,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, if (active) Cyan else BorderSubtle),
                        modifier = Modifier
                            .weight(1f)
                            .clickable { onSetFpsCap(cap) },
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 10.dp)) {
                            Text("$cap FPS", color = if (active) Obsidian else TextMain, fontFamily = font, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                    }
                }
            }

            SettingToggleRow("Музыка (Vega Signal)", musicOn, font, onToggleMusic)
            SettingToggleRow("Звуковые эффекты боя", sfxOn, font, onToggleSfx)
            SettingToggleRow("Детальные 3D арены Blender", blenderArenas, font, onToggleBlenderArenas)
        }
    }
}

@Composable
private fun PauseOverlay(
    font: FontFamily,
    hud: HudSnapshot,
    qualityTier: Int,
    rayTracingOn: Boolean,
    cameraShakeOn: Boolean,
    musicOn: Boolean,
    sfxOn: Boolean,
    onSetQuality: (Int) -> Unit,
    onToggleRayTracing: (Boolean) -> Unit,
    onToggleCameraShake: (Boolean) -> Unit,
    onToggleMusic: (Boolean) -> Unit,
    onToggleSfx: (Boolean) -> Unit,
    onResume: () -> Unit,
    onExitToHub: () -> Unit,
) {
    var askExit by remember { mutableStateOf(false) }

    BackHandler(enabled = askExit) { askExit = false }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xD8070B12))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(20.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            color = PanelBg,
            shape = RoundedCornerShape(18.dp),
            border = BorderStroke(1.dp, Gold),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("ПАУЗА", color = GoldBright, fontFamily = font, fontWeight = FontWeight.ExtraBold, fontSize = 22.sp, letterSpacing = 2.sp)
                Text(
                    text = "Счёт ${hud.score} · Ур.${hud.level} · ${formatClock(hud.elapsed)} · Убийств ${hud.kills}",
                    color = Cyan,
                    fontFamily = font,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 11.sp,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    listOf("Низк.", "Высок.", "Макс.").forEachIndexed { idx, label ->
                        val active = qualityTier == idx
                        Surface(
                            color = if (active) Gold else CardBg,
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .weight(1f)
                                .clickable { onSetQuality(idx) },
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 8.dp)) {
                                Text(label, color = if (active) Obsidian else TextMain, fontFamily = font, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            }
                        }
                    }
                }
                SettingToggleRow("Лучи контактных теней (SSCT)", rayTracingOn, font, onToggleRayTracing)
                SettingToggleRow("Тряска камеры (отдача)", cameraShakeOn, font, onToggleCameraShake)
                SettingToggleRow("Музыка", musicOn, font, onToggleMusic)
                SettingToggleRow("Эффекты", sfxOn, font, onToggleSfx)
                Button(
                    onClick = onResume,
                    colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = Obsidian),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("ПРОДОЛЖИТЬ", fontFamily = font, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                }
                OutlinedButton(
                    onClick = { askExit = true },
                    border = BorderStroke(1.dp, Crimson),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("ВЫЙТИ В ХАБ", color = Crimson, fontFamily = font, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                }
            }
        }
    }

    if (askExit) {
        ConfirmModal(
            title = "Завершить забег?",
            body = "Текущий прогресс боя будет остановлен и вы вернётесь в ангар.",
            confirmText = "Выйти",
            enabled = true,
            font = font,
            onConfirm = {
                askExit = false
                onExitToHub()
            },
            onCancel = { askExit = false },
        )
    }
}

@Composable
private fun OffersOverlay(
    catalog: Catalog,
    offers: List<AbilitySpec>,
    simulation: RunSimulation?,
    cache: AssetBitmapCache,
    font: FontFamily,
    onPick: (Int) -> Unit,
) {
    // Brief accidental-tap guard so thumb movement right as level-up pops never picks slot 0 blindly
    var acceptInput by remember(offers) { mutableStateOf(false) }
    LaunchedEffect(offers) {
        delay(280L)
        acceptInput = true
    }

    fun synthHint(abilityId: Int): Pair<String, Boolean>? {
        val lo = simulation?.loadout ?: return null
        if (abilityId == 0 && lo.rank(3) > 0 && lo.rank(100) == 0) return "ОТКРОЕТ СИНТЕЗ: ПЕРЕГРУЗКА!" to true
        if (abilityId == 3 && lo.rank(0) > 0 && lo.rank(100) == 0) return "ОТКРОЕТ СИНТЕЗ: ПЕРЕГРУЗКА!" to true
        if (abilityId == 1 && lo.rank(2) > 0 && lo.rank(101) == 0) return "ОТКРОЕТ СИНТЕЗ: ВИХРЬ!" to true
        if (abilityId == 2 && lo.rank(1) > 0 && lo.rank(101) == 0) return "ОТКРОЕТ СИНТЕЗ: ВИХРЬ!" to true
        val matching = catalog.recipes.filter {
            it.ingredients.contains(abilityId) && lo.rank(it.id) < EconomyRules.PaidSynthesisRanks
        }
        val completable = matching.firstOrNull { r ->
            r.ingredients.all { ing -> ing == abilityId || lo.rank(ing) > 0 }
        }
        if (completable != null) return "ГОТОВ СИНТЕЗ: ${completable.name}" to true
        if (matching.isNotEmpty()) return "Рецепт синтеза: ${matching.first().name}" to false
        return when (abilityId) {
            0, 3 -> if (lo.rank(100) == 0) "Синергия: ПЕРЕГРУЗКА (Форсаж + Нова)" to false else null
            1, 2 -> if (lo.rank(101) == 0) "Синергия: ВИХРЬ (Рывок + Магнит)" to false else null
            else -> null
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xE0070B12))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier.verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("НОВЫЙ УРОВЕНЬ", color = GoldBright, fontFamily = font, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp, letterSpacing = 1.6.sp)
            Text("Выберите улучшение модуля", color = TextSub, fontFamily = font, fontSize = 12.sp)
            if (offers.isEmpty()) {
                Button(
                    onClick = { onPick(-1) },
                    colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = Obsidian),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Text("ПРОДОЛЖИТЬ БОЙ", fontFamily = font, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
                }
            } else {
                offers.forEachIndexed { slot, ab ->
                    val curLvl = simulation?.loadout?.rank(ab.id) ?: 0
                    val iconIdx = ab.id.coerceIn(0, 15)
                    val iconPath = "hud/${iconIdx.toString().padStart(2, '0')}.webp"
                    val hint = synthHint(ab.id)
                    val borderCol = when {
                        hint?.second == true -> Emerald
                        ab.rarity == 2 -> GoldBright
                        ab.rarity == 1 -> Cyan
                        else -> Color(0xFF60A5FA)
                    }
                    Surface(
                        color = PanelBg,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.5.dp, borderCol),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = acceptInput) { onPick(slot) },
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            val bmp = cache.get(iconPath)
                            if (bmp != null) {
                                Image(
                                    bitmap = bmp,
                                    contentDescription = null,
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .border(1.dp, borderCol, RoundedCornerShape(10.dp)),
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(
                                        text = ab.name,
                                        color = TextMain,
                                        fontFamily = font,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 15.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = "Ур. $curLvl -> ${curLvl + 1}",
                                        color = borderCol,
                                        fontFamily = font,
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 12.sp,
                                    )
                                }
                                Spacer(Modifier.height(3.dp))
                                Text(ab.description, color = TextSub, fontFamily = font, fontSize = 12.sp)
                                if (hint != null) {
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = hint.first,
                                        color = if (hint.second) Emerald else Cyan,
                                        fontFamily = font,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 10.sp,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SynthOverlay(
    stateVersion: Int,
    catalog: Catalog,
    simulation: RunSimulation?,
    cache: AssetBitmapCache,
    font: FontFamily,
    onCraft: (Int) -> Unit,
    onClose: () -> Unit,
) {
    @Suppress("UNUSED_VARIABLE")
    val sync = stateVersion
    val inRun = simulation != null
    val charge = simulation?.loadout?.synthesisCharge ?: 0
    val headerTitle = if (inRun) "СИНТЕЗ УМЕНИЙ · ЗАРЯД: $charge" else "СИНТЕЗЫ УМЕНИЙ · 12 РЕЦЕПТОВ"
    val autoSynergies = listOf(
        Triple(100, "ПЕРЕГРУЗКА", "+2 к радиусу взрыва (активируется автоматически)") to intArrayOf(0, 3),
        Triple(101, "ВИХРЬ", "+2 к радиусу магнита (активируется автоматически)") to intArrayOf(1, 2),
    )

    OverlayShell(headerTitle, font, onClose) {
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(bottom = 16.dp),
        ) {
            if (inRun) {
                val ownedAb = catalog.abilities.filter { (simulation?.loadout?.rank(it.id) ?: 0) > 0 }
                item {
                    Surface(color = CardBg, shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, GoldDim)) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = if (ownedAb.isEmpty()) "АКТИВНЫЕ УМЕНИЯ: ПОКА НЕТ (ПОЛУЧИ УРОВЕНЬ В БОЮ)" else "ТВОИ УМЕНИЯ В ЗАБЕГЕ",
                                color = GoldBright,
                                fontFamily = font,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp,
                            )
                            if (ownedAb.isNotEmpty()) {
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    items(ownedAb) { ab ->
                                        val r = simulation?.loadout?.rank(ab.id) ?: 0
                                        val bmp = cache.get("hud/${ab.id.coerceIn(0, 15).toString().padStart(2, '0')}.webp")
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(ObsidianGlass)
                                                .border(1.dp, Cyan, RoundedCornerShape(8.dp))
                                                .padding(horizontal = 6.dp, vertical = 4.dp),
                                        ) {
                                            if (bmp != null) {
                                                Image(bitmap = bmp, contentDescription = null, modifier = Modifier.size(18.dp).clip(RoundedCornerShape(4.dp)))
                                            }
                                            Text("${ab.name} $r", color = TextMain, fontFamily = font, fontWeight = FontWeight.Bold, fontSize = 10.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                item {
                    Surface(color = CardBg, shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, Cyan)) {
                        Text(
                            text = "Собирай нужные умения при повышении уровня в бою и объединяй их в Лаборатории синтеза (кнопка СИНТЕЗ внизу экрана боя) или подбирай Энергоячейки из врагов и боссов.",
                            color = TextSub,
                            fontFamily = font,
                            fontSize = 11.sp,
                            modifier = Modifier.padding(10.dp),
                        )
                    }
                }
            }

            item {
                Text("АВТОМАТИЧЕСКИЕ СИНЕРГИИ (С 1 УРОВНЯ)", color = GoldBright, fontFamily = font, fontWeight = FontWeight.Bold, fontSize = 11.sp)
            }

            items(autoSynergies) { (meta, ings) ->
                val (synId, synName, synDesc) = meta
                val active = (simulation?.loadout?.rank(synId) ?: 0) > 0
                Surface(
                    color = CardBg,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, if (active) Emerald else GoldDim),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(synName, color = TextMain, fontFamily = font, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            Text(synDesc, color = TextSub, fontFamily = font, fontSize = 11.sp)
                            IngredientChipsRow(ings, catalog, simulation, cache, font)
                        }
                        Spacer(Modifier.width(8.dp))
                        Surface(
                            color = if (active) Emerald else Color(0x33E8AE45),
                            shape = RoundedCornerShape(8.dp),
                        ) {
                            Text(
                                text = if (active) "АКТИВНО" else "АВТО",
                                color = if (active) Obsidian else GoldBright,
                                fontFamily = font,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 10.sp,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            )
                        }
                    }
                }
            }

            item {
                Spacer(Modifier.height(2.dp))
                Text("ЛАБОРАТОРИЯ СИНТЕЗА (10 ЭПИЧЕСКИХ СЛИЯНИЙ)", color = Cyan, fontFamily = font, fontWeight = FontWeight.Bold, fontSize = 11.sp)
            }

            items(catalog.recipes, key = { it.id }) { recipe: RecipeSpec ->
                val rank = simulation?.loadout?.rank(recipe.id) ?: 0
                val canCraft = simulation?.loadout?.canCraft(recipe) == true
                val price = EconomyRules.craftPrice(recipe, rank)
                val hasAllIng = recipe.ingredients.all { (simulation?.loadout?.rank(it) ?: 0) > 0 }
                val btnLabel = when {
                    !inRun -> "ЗАРЯД $price"
                    rank >= EconomyRules.PaidSynthesisRanks -> "MAX"
                    canCraft -> "СИНТЕЗ · $price"
                    !hasAllIng -> "МОДУЛИ"
                    else -> "ЗАРЯД $price"
                }
                Surface(
                    color = CardBg,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, if (rank > 0) Emerald else if (canCraft) Cyan else BorderSubtle),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("${recipe.name}${if (rank > 0) " · Ур.$rank" else ""}", color = TextMain, fontFamily = font, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            Text(recipe.description, color = TextSub, fontFamily = font, fontSize = 11.sp)
                            IngredientChipsRow(recipe.ingredients, catalog, simulation, cache, font)
                        }
                        Spacer(Modifier.width(8.dp))
                        if (inRun) {
                            Button(
                                onClick = { onCraft(recipe.id) },
                                enabled = canCraft,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (rank >= EconomyRules.PaidSynthesisRanks) Emerald else Cyan,
                                    contentColor = Obsidian,
                                    disabledContainerColor = Color(0xFF1F2A3C),
                                    disabledContentColor = TextSub,
                                ),
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            ) {
                                Text(btnLabel, fontFamily = font, fontWeight = FontWeight.ExtraBold, fontSize = 10.sp)
                            }
                        } else {
                            Surface(
                                color = Color(0x2839D5F5),
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(1.dp, BorderSubtle),
                            ) {
                                Text(
                                    text = btnLabel,
                                    color = Cyan,
                                    fontFamily = font,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 10.sp,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun IngredientChipsRow(
    ingredients: IntArray,
    catalog: Catalog,
    simulation: RunSimulation?,
    cache: AssetBitmapCache,
    font: FontFamily,
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        ingredients.forEach { ingId ->
            val ok = (simulation?.loadout?.rank(ingId) ?: 0) > 0
            val iconPath = "hud/${ingId.coerceIn(0, 15).toString().padStart(2, '0')}.webp"
            val bmp = cache.get(iconPath)
            val abName = catalog.abilities.getOrNull(ingId)?.name ?: "#$ingId"
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (ok) Color(0x3334D399) else Color(0x289FB0C7))
                    .border(1.dp, if (ok) Emerald else BorderSubtle, RoundedCornerShape(6.dp))
                    .padding(horizontal = 5.dp, vertical = 3.dp),
            ) {
                if (bmp != null) {
                    Image(
                        bitmap = bmp,
                        contentDescription = null,
                        modifier = Modifier
                            .size(16.dp)
                            .clip(RoundedCornerShape(3.dp)),
                    )
                }
                Text(
                    text = abName,
                    color = if (ok) Emerald else TextSub,
                    fontFamily = font,
                    fontSize = 9.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun ResultsOverlay(
    result: RunResultData?,
    font: FontFamily,
    onRetry: () -> Unit,
    onHub: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xE8070B12))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(20.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (result == null) {
            Button(
                onClick = onHub,
                colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = Obsidian),
                shape = RoundedCornerShape(12.dp),
            ) {
                Text("В АНГАР", fontFamily = font, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
            }
            return@Box
        }
        val r = result
        Surface(
            color = PanelBg,
            shape = RoundedCornerShape(18.dp),
            border = BorderStroke(1.5.dp, if (r.victory) Emerald else Gold),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = if (r.victory) "СЕКТОР ЗАЧИЩЕН" else "ЗАБЕГ ЗАВЕРШЁН",
                    color = if (r.victory) Emerald else GoldBright,
                    fontFamily = font,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 22.sp,
                    letterSpacing = 1.5.sp,
                )
                if (r.newRecord) {
                    Text("НОВЫЙ РЕКОРД!", color = Cyan, fontFamily = font, fontWeight = FontWeight.ExtraBold, fontSize = 13.sp)
                }
                ResultLine("Счёт", "${r.score}", font)
                ResultLine("Время", formatClock(r.elapsed), font)
                ResultLine("Уничтожено врагов", "${r.kills}", font)
                ResultLine("Достигнут уровень", "${r.level}", font)
                ResultLine("Бой / Выживание / Цель", "+${r.reward.combat} / +${r.reward.survival} / +${r.reward.objective + r.reward.firstGate}", font)
                ResultLine("Всего кредитов", "+${r.reward.credits}", font, GoldBright)
                ResultLine("Детали оружия", "+${r.reward.weaponParts}", font, Emerald)
                ResultLine("Опыт Баттл Пасса", "+${r.reward.bpXp} BP XP", font, Color(0xFFE879F9))
                ResultLine("Опыт охотника", "+${r.reward.hunterXp} XP", font, Cyan)
                Spacer(Modifier.height(6.dp))
                Button(
                    onClick = onRetry,
                    colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = Obsidian),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("ЕЩЁ РАЗ", fontFamily = font, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                }
                OutlinedButton(
                    onClick = onHub,
                    border = BorderStroke(1.dp, BorderSubtle),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("В АНГАР", color = TextMain, fontFamily = font, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                }
            }
        }
    }
}

@Composable
private fun OverlayShell(
    title: String,
    font: FontFamily,
    onBack: () -> Unit,
    content: @Composable () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(OverlayTop, OverlayBottom)))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                color = GoldBright,
                fontFamily = font,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            Surface(
                color = CardBg,
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, GoldDim),
                modifier = Modifier.clickable { onBack() },
            ) {
                Text("НАЗАД", color = TextMain, fontFamily = font, fontWeight = FontWeight.Bold, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
            }
        }
        Box(modifier = Modifier.weight(1f)) {
            content()
        }
    }
}

@Composable
private fun StatChip(label: String, value: String, accent: Color, font: FontFamily) {
    Surface(
        color = Color(0xB8131C2B),
        shape = RoundedCornerShape(9.dp),
        border = BorderStroke(1.dp, BorderSubtle),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
            horizontalAlignment = Alignment.End,
        ) {
            Text(label, color = TextSub, fontFamily = font, fontSize = 8.sp, fontWeight = FontWeight.SemiBold)
            Text(value, color = accent, fontFamily = font, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
        }
    }
}

@Composable
private fun NavTabButton(label: String, hasAlert: Boolean, font: FontFamily, modifier: Modifier, onClick: () -> Unit) {
    Surface(
        color = ObsidianGlass,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, if (hasAlert) Emerald else BorderSubtle),
        modifier = modifier.clickable { onClick() },
    ) {
        Row(
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 4.dp),
        ) {
            Text(label, color = if (hasAlert) Emerald else TextMain, fontFamily = font, fontWeight = FontWeight.SemiBold, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (hasAlert) {
                Spacer(Modifier.width(4.dp))
                Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(Emerald))
            }
        }
    }
}

@Composable
private fun HeroAvatar(hero: HeroSpec, cache: AssetBitmapCache, sizeDp: Int) {
    val path = if (hero.model == "vega") "ui/vega-portrait.jpg" else "portraits/${hero.model}.png"
    val bmp = cache.get(path) ?: cache.get("portraits/vega.png")
    Box(
        modifier = Modifier
            .size(sizeDp.dp)
            .clip(CircleShape)
            .background(Color(0xFF1A2436))
            .border(1.5.dp, Gold, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (bmp != null) {
            Image(
                bitmap = bmp,
                contentDescription = hero.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
private fun SettingToggleRow(label: String, checked: Boolean, font: FontFamily, onChange: (Boolean) -> Unit) {
    Surface(
        color = CardBg,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, BorderSubtle),
        modifier = Modifier.clickable { onChange(!checked) },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                color = TextMain,
                fontFamily = font,
                fontWeight = FontWeight.Medium,
                fontSize = 13.sp,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(10.dp))
            Switch(
                checked = checked,
                onCheckedChange = onChange,
                colors = SwitchDefaults.colors(checkedThumbColor = Obsidian, checkedTrackColor = Gold),
            )
        }
    }
}

@Composable
private fun ResultLine(label: String, value: String, font: FontFamily, valueColor: Color = TextMain) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = TextSub, fontFamily = font, fontSize = 13.sp, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(8.dp))
        Text(value, color = valueColor, fontFamily = font, fontWeight = FontWeight.Bold, fontSize = 14.sp)
    }
}

@Composable
private fun ConfirmModal(
    title: String,
    body: String,
    confirmText: String,
    enabled: Boolean,
    font: FontFamily,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
) {
    BackHandler(enabled = true) { onCancel() }
    val singleAction = confirmText == "Закрыть"
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xCC000000))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(color = PanelBg, shape = RoundedCornerShape(16.dp), border = BorderStroke(1.dp, Gold)) {
            Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(title, color = GoldBright, fontFamily = font, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 260.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    Text(body, color = TextSub, fontFamily = font, fontSize = 13.sp)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    if (!singleAction) {
                        OutlinedButton(onClick = onCancel, modifier = Modifier.weight(1f), border = BorderStroke(1.dp, BorderSubtle)) {
                            Text("Отмена", color = TextMain, fontFamily = font)
                        }
                    }
                    Button(
                        onClick = onConfirm,
                        enabled = enabled,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Gold,
                            contentColor = Obsidian,
                            disabledContainerColor = Color(0xFF1F2A3C),
                            disabledContentColor = TextSub,
                        ),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(confirmText, fontFamily = font, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun TacticalMinimap(minimap: MinimapSnapshot) {
    var expanded by remember { mutableStateOf(false) }
    val sizeDp = if (expanded) 138.dp else 98.dp
    val radarRange = if (expanded) 34f else 24f
    val density = LocalDensity.current
    val strokeThin = remember(density) { Stroke(width = with(density) { 0.7.dp.toPx() }) }
    val strokeMed = remember(density) { Stroke(width = with(density) { 1.1.dp.toPx() }) }
    val strokeThick = remember(density) { Stroke(width = with(density) { 1.4.dp.toPx() }) }
    val dp1 = with(density) { 1.dp.toPx() }
    val scratchPath = remember { Path() }

    Surface(
        color = Color(0xD4080D16),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, GoldDim),
        modifier = Modifier
            .size(sizeDp)
            .clickable { expanded = !expanded },
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val cx = w * 0.5f
            val cy = h * 0.5f
            val scale = (min(w, h) * 0.45f) / radarRange
            val cullRangeSq = (radarRange * 1.45f) * (radarRange * 1.45f)

            fun projectX(wx: Float, wz: Float): Float {
                val dx = wx - minimap.playerX
                val dz = wz - minimap.playerZ
                return cx + (dx * 0.749f + dz * 0.663f) * scale
            }
            fun projectY(wx: Float, wz: Float): Float {
                val dx = wx - minimap.playerX
                val dz = wz - minimap.playerZ
                return cy - (dx * 0.663f - dz * 0.749f) * scale
            }

            clipRect(0f, 0f, w, h) {
                // Subtle radar crosshairs & range rings
                drawLine(Color(0x229FB0C7), Offset(cx, 0f), Offset(cx, h), strokeThin.width)
                drawLine(Color(0x229FB0C7), Offset(0f, cy), Offset(w, cy), strokeThin.width)
                drawCircle(Color(0x24E8AE45), radius = min(w, h) * 0.24f, center = Offset(cx, cy), style = strokeThin)
                drawCircle(Color(0x1EE8AE45), radius = min(w, h) * 0.44f, center = Offset(cx, cy), style = strokeThin)

                // Arena boundary box projected into camera basis
                val b = minimap.bounds
                scratchPath.reset()
                scratchPath.moveTo(projectX(-b, -b), projectY(-b, -b))
                scratchPath.lineTo(projectX(b, -b), projectY(b, -b))
                scratchPath.lineTo(projectX(b, b), projectY(b, b))
                scratchPath.lineTo(projectX(-b, b), projectY(-b, b))
                scratchPath.close()
                drawPath(scratchPath, color = Color(0x66E8AE45), style = strokeThick)

                // Viewport-culled arena obstacles (precomputed cosYaw/sinYaw, reused Path)
                for (o in minimap.obstacles) {
                    val odx = o.x - minimap.playerX
                    val odz = o.z - minimap.playerZ
                    if (odx * odx + odz * odz > cullRangeSq) continue
                    val co = o.cosYaw
                    val si = o.sinYaw
                    val hw = o.w * 0.5f
                    val hd = o.d * 0.5f
                    val wx0 = o.x - co * hw - si * hd; val wz0 = o.z + si * hw - co * hd
                    val wx1 = o.x + co * hw - si * hd; val wz1 = o.z - si * hw - co * hd
                    val wx2 = o.x + co * hw + si * hd; val wz2 = o.z - si * hw + co * hd
                    val wx3 = o.x - co * hw + si * hd; val wz3 = o.z + si * hw + co * hd
                    scratchPath.reset()
                    scratchPath.moveTo(projectX(wx0, wz0), projectY(wx0, wz0))
                    scratchPath.lineTo(projectX(wx1, wz1), projectY(wx1, wz1))
                    scratchPath.lineTo(projectX(wx2, wz2), projectY(wx2, wz2))
                    scratchPath.lineTo(projectX(wx3, wz3), projectY(wx3, wz3))
                    scratchPath.close()
                    drawPath(scratchPath, color = Color(0x8842556E))
                    drawPath(scratchPath, color = Color(0xAA7B92AE), style = strokeThin)
                }

                // Blips (crates, cells, vehicles, enemies, boss, wave, echo, HQ, base buildings, ore nodes)
                val pad = 4f * dp1
                for (blip in minimap.blips) {
                    var px = projectX(blip.x, blip.z)
                    var py = projectY(blip.x, blip.z)
                    val clamped = blip.kind == 2 || blip.kind == 4 || blip.kind == 5 || blip.kind == 6 || blip.kind == 8
                    if (clamped) {
                        px = px.coerceIn(pad, w - pad)
                        py = py.coerceIn(pad, h - pad)
                    } else if (px < -pad || px > w + pad || py < -pad || py > h + pad) {
                        continue
                    }
                    val pt = Offset(px, py)
                    when (blip.kind) {
                        0 -> drawCircle(Crimson, radius = 1.6f * dp1, center = pt)
                        1 -> drawCircle(Color(0xFFF59E0B), radius = 2.2f * dp1, center = pt)
                        2 -> {
                            drawCircle(Crimson.copy(alpha = 0.35f), radius = 5.5f * dp1, center = pt)
                            drawCircle(Crimson, radius = 3.2f * dp1, center = pt)
                            drawCircle(GoldBright, radius = 3.2f * dp1, center = pt, style = strokeMed)
                        }
                        3 -> drawCircle(Gold.copy(alpha = 0.65f), radius = 1.3f * dp1, center = pt)
                        4 -> {
                            val r = 2.8f * dp1
                            scratchPath.reset()
                            scratchPath.moveTo(px, py - r); scratchPath.lineTo(px + r, py)
                            scratchPath.lineTo(px, py + r); scratchPath.lineTo(px - r, py); scratchPath.close()
                            drawPath(scratchPath, color = Cyan)
                        }
                        5 -> {
                            val s = 4.6f * dp1
                            drawRect(Emerald, topLeft = Offset(px - s * 0.5f, py - s * 0.5f), size = Size(s, s))
                        }
                        6 -> drawCircle(GoldBright, radius = 3.6f * dp1, center = pt, style = strokeThick)
                        7 -> drawCircle(Cyan, radius = 3.0f * dp1, center = pt, style = strokeThick)
                        8 -> {
                            // Construction Yard HQ marker (always visible!)
                            val s = 6.2f * dp1
                            drawRect(Cyan, topLeft = Offset(px - s * 0.5f, py - s * 0.5f), size = Size(s, s))
                            drawRect(GoldBright, topLeft = Offset(px - s * 0.5f, py - s * 0.5f), size = Size(s, s), style = strokeMed)
                        }
                        9 -> {
                            // Built base defense/support structure
                            val s = 3.6f * dp1
                            drawRect(Emerald, topLeft = Offset(px - s * 0.5f, py - s * 0.5f), size = Size(s, s))
                        }
                        10 -> drawCircle(GoldBright, radius = 2.4f * dp1, center = pt)
                    }
                }

                // Player arrow at center pointing in camera-projected heading
                val hx = minimap.headingX * 0.749f + minimap.headingZ * 0.663f
                val hy = -(minimap.headingX * 0.663f - minimap.headingZ * 0.749f)
                val hLen = hypot(hx, hy).coerceAtLeast(0.001f)
                val fx = hx / hLen
                val fy = hy / hLen
                val rx = -fy
                val ry = fx
                val s = 1.0f * dp1
                scratchPath.reset()
                scratchPath.moveTo(cx + fx * 4.5f * s, cy + fy * 4.5f * s)
                scratchPath.lineTo(cx - fx * 3.0f * s + rx * 2.8f * s, cy - fy * 3.0f * s + ry * 2.8f * s)
                scratchPath.lineTo(cx - fx * 1.4f * s, cy - fy * 1.4f * s)
                scratchPath.lineTo(cx - fx * 3.0f * s - rx * 2.8f * s, cy - fy * 3.0f * s - ry * 2.8f * s)
                scratchPath.close()
                drawPath(scratchPath, color = TextMain)
                drawPath(scratchPath, color = Cyan, style = strokeMed)
            }
        }
    }
}

private fun formatClock(seconds: Float): String {
    val total = max(0, seconds.toInt())
    val m = total / 60
    val s = total % 60
    return "%02d:%02d".format(m, s)
}
