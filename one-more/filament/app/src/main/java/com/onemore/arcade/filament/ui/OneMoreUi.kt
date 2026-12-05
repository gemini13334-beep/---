package com.onemore.arcade.filament.ui

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Typeface
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.onemore.arcade.filament.core.AbilitySpec
import com.onemore.arcade.filament.core.Catalog
import com.onemore.arcade.filament.core.EconomyRules
import com.onemore.arcade.filament.core.HeroSpec
import com.onemore.arcade.filament.core.Profile
import com.onemore.arcade.filament.core.RecipeSpec
import com.onemore.arcade.filament.core.RunReward
import com.onemore.arcade.filament.core.RunSimulation
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

// Tactical Obsidian + Warm Gold + Cyan Palette (aligned with depot-menu.png & depot-combat.png)
private val Obsidian = Color(0xFF0A0E16)
private val ObsidianGlass = Color(0xD90D131E)
private val PanelBg = Color(0xE8121926)
private val CardBg = Color(0xCC172133)
private val Gold = Color(0xFFE8AE45)
private val GoldBright = Color(0xFFF6C96A)
private val GoldDim = Color(0xFF7D5C24)
private val Cyan = Color(0xFF39D5F5)
private val Crimson = Color(0xFFEF4444)
private val Emerald = Color(0xFF34D399)
private val TextMain = Color(0xFFF3F6FB)
private val TextSub = Color(0xFF9FB0C7)
private val BorderSubtle = Color(0xFF28364C)

enum class UiScreen {
    HUB, COMBAT, HEROES, AWAKENING, GATES, SETTINGS, PAUSE, OFFERS, SYNTH, RESULTS
}

data class HudSnapshot(
    val elapsed: Float = 0f,
    val score: Int = 0,
    val kills: Int = 0,
    val level: Int = 1,
    val xp: Float = 0f,
    val xpNeed: Float = 45f,
    val hp: Float = 100f,
    val maxHp: Float = 100f,
    val combo: Int = 0,
    val cells: Int = 0,
    val runCredits: Int = 0,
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
    val synthReadyCount: Int = 0,
    val modeLabel: String = "B",
    val waveText: String = "",
    val toast: String = "",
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
    catalog: Catalog,
    profile: Profile,
    screen: UiScreen,
    selectedBiome: Int,
    selectedMode: Int,
    selectedGate: Int,
    qualityTier: Int,
    fpsCap: Int,
    musicOn: Boolean,
    sfxOn: Boolean,
    blenderArenas: Boolean,
    hud: HudSnapshot,
    simulation: RunSimulation?,
    offers: List<AbilitySpec>,
    result: RunResultData?,
    onSelectBiome: (Int) -> Unit,
    onSelectMode: (Int) -> Unit,
    onSelectGate: (Int) -> Unit,
    onNavigate: (UiScreen) -> Unit,
    onStartRun: () -> Unit,
    onSelectHero: (Int) -> Unit,
    onBuyHero: (Int) -> Unit,
    onUpgradeStat: (Int) -> Unit,
    onClaimQuest: (Int) -> Unit,
    onSetQuality: (Int) -> Unit,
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
    val context = LocalContext.current
    val cache = remember { AssetBitmapCache(context) }
    val font = remember { cache.exoFontFamily() }

    Box(modifier = Modifier.fillMaxSize()) {
        // Approved full-bleed Hangar art for Vega on Hub (other 9 heroes show live 3D Filament showcase!)
        if (screen != UiScreen.COMBAT && screen != UiScreen.PAUSE && screen != UiScreen.OFFERS && screen != UiScreen.SYNTH && profile.selected == 0) {
            val bg = cache.get("ui/hangar-vega.jpg")
            if (bg != null) {
                Image(
                    bitmap = bg,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                // Subtle cinematic top/bottom vignette for crisp text readability
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                0.0f to Color(0xCC070B12),
                                0.22f to Color(0x22070B12),
                                0.58f to Color(0x28070B12),
                                0.84f to Color(0xDF070B12),
                                1.0f to Color(0xF5070B12),
                            )
                        )
                )
            }
        }

        when (screen) {
            UiScreen.HUB -> HubScreen(
                catalog = catalog,
                profile = profile,
                cache = cache,
                font = font,
                selectedBiome = selectedBiome,
                selectedMode = selectedMode,
                selectedGate = selectedGate,
                qualityTier = qualityTier,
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
                onTriggerEcho = onTriggerEcho,
            )

            UiScreen.HEROES -> HeroesOverlay(
                catalog = catalog,
                profile = profile,
                cache = cache,
                font = font,
                onSelectHero = onSelectHero,
                onBuyHero = onBuyHero,
                onBack = { onNavigate(UiScreen.HUB) },
            )

            UiScreen.AWAKENING -> AwakeningOverlay(
                profile = profile,
                font = font,
                onUpgrade = onUpgradeStat,
                onClaimQuest = onClaimQuest,
                onBack = { onNavigate(UiScreen.HUB) },
            )

            UiScreen.GATES -> GatesOverlay(
                catalog = catalog,
                profile = profile,
                font = font,
                selectedGate = selectedGate,
                onSelectGate = { idx ->
                    onSelectGate(idx)
                    onSelectMode(2)
                    onStartRun()
                },
                onBack = { onNavigate(UiScreen.HUB) },
            )

            UiScreen.SETTINGS -> SettingsOverlay(
                font = font,
                qualityTier = qualityTier,
                fpsCap = fpsCap,
                musicOn = musicOn,
                sfxOn = sfxOn,
                blenderArenas = blenderArenas,
                onSetQuality = onSetQuality,
                onSetFpsCap = onSetFpsCap,
                onToggleMusic = onToggleMusic,
                onToggleSfx = onToggleSfx,
                onToggleBlenderArenas = onToggleBlenderArenas,
                onBack = { onNavigate(UiScreen.HUB) },
            )

            UiScreen.PAUSE -> PauseOverlay(
                font = font,
                qualityTier = qualityTier,
                musicOn = musicOn,
                sfxOn = sfxOn,
                onSetQuality = onSetQuality,
                onToggleMusic = onToggleMusic,
                onToggleSfx = onToggleSfx,
                onResume = onResume,
                onExitToHub = onExitToHub,
            )

            UiScreen.OFFERS -> OffersOverlay(
                offers = offers,
                simulation = simulation,
                cache = cache,
                font = font,
                onPick = onPickOffer,
            )

            UiScreen.SYNTH -> SynthOverlay(
                catalog = catalog,
                simulation = simulation,
                cache = cache,
                font = font,
                onCraft = onCraftSynth,
                onClose = onResume,
            )

            UiScreen.RESULTS -> ResultsOverlay(
                result = result,
                font = font,
                onRetry = onRetry,
                onHub = onExitToHub,
            )
        }
    }
}

@Composable
private fun HubScreen(
    catalog: Catalog,
    profile: Profile,
    cache: AssetBitmapCache,
    font: FontFamily,
    selectedBiome: Int,
    selectedMode: Int,
    selectedGate: Int,
    qualityTier: Int,
    onSelectBiome: (Int) -> Unit,
    onSelectMode: (Int) -> Unit,
    onNavigate: (UiScreen) -> Unit,
    onStartRun: () -> Unit,
) {
    val hero = catalog.heroes.getOrElse(profile.selected) { catalog.heroes.first() }
    val biome = catalog.biomes.getOrNull(selectedBiome) ?: catalog.biomes.first()
    val gateLabels = arrayOf("E", "D", "C", "B", "A", "S", "SS")
    val modeNames = listOf("Бесконечный", "Спринт 1:00", "Врата ${gateLabels.getOrElse(selectedGate) { "E" }}")
    val qualityName = when (qualityTier) {
        0 -> "Низкая"
        1 -> "Высокая"
        else -> "Максимум"
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding(),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        // Top Obsidian Cinema Bar with thin gold hairline (matches depot-menu.png)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(ObsidianGlass)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(
                        text = "ONE MORE",
                        color = TextMain,
                        fontFamily = font,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 20.sp,
                        letterSpacing = 2.sp,
                    )
                    Text(
                        text = "${biome.name} · ${modeNames.getOrElse(selectedMode) { "Бесконечный" }}",
                        color = GoldBright,
                        fontFamily = font,
                        fontWeight = FontWeight.Medium,
                        fontSize = 11.sp,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatChip("РЕКОРД", "${profile.best}", Gold, font)
                    StatChip("КРЕДИТЫ", "${profile.credits}", Cyan, font)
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
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Selected Hero + Engine Quality Strip
            Surface(
                color = ObsidianGlass,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, BorderSubtle),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        HeroAvatar(hero, cache, 46)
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
                                text = "HP ${hero.health.toInt()} · МОЩЬ ${hero.power} · УР. ОХОТНИКА ${profile.hunterLevel}",
                                color = TextSub,
                                fontFamily = font,
                                fontSize = 11.sp,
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
                            text = "Filament · $qualityName",
                            color = GoldBright,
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
                        color = if (active) Color(0x44E8AE45) else ObsidianGlass,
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

            // Mode Picker Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                listOf("Бесконечный", "Спринт 1:00", "Врата").forEachIndexed { idx, label ->
                    val active = idx == selectedMode
                    Surface(
                        color = if (active) Color(0x3839D5F5) else ObsidianGlass,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, if (active) Cyan else BorderSubtle),
                        modifier = Modifier
                            .weight(1f)
                            .clickable {
                                if (idx == 2) onNavigate(UiScreen.GATES) else onSelectMode(idx)
                            },
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 8.dp)) {
                            Text(
                                text = label,
                                color = if (active) Cyan else TextSub,
                                fontFamily = font,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                fontSize = 11.sp,
                            )
                        }
                    }
                }
            }

            // Primary Gold Launch CTA (depot-menu.png)
            Button(
                onClick = onStartRun,
                colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = Obsidian),
                shape = RoundedCornerShape(14.dp),
                contentPadding = PaddingValues(vertical = 15.dp),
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

            // 4-tab Bottom Navigation
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                NavTabButton("Герои", font, Modifier.weight(1f)) { onNavigate(UiScreen.HEROES) }
                NavTabButton("Пробуждение", font, Modifier.weight(1f)) { onNavigate(UiScreen.AWAKENING) }
                NavTabButton("Врата", font, Modifier.weight(1f)) { onNavigate(UiScreen.GATES) }
                NavTabButton("Настройки", font, Modifier.weight(1f)) { onNavigate(UiScreen.SETTINGS) }
            }
        }
    }
}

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
    onTriggerEcho: () -> Unit,
) {
    val hero = catalog.heroes.getOrElse(profile.selected) { catalog.heroes.first() }
    var joyOrigin by remember { mutableStateOf<Offset?>(null) }
    var joyThumb by remember { mutableStateOf<Offset?>(null) }

    Box(modifier = Modifier.fillMaxSize()) {
        // Fullscreen touch surface for Floating Tactical Diamond Joystick
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    val maxRadius = 118f
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        joyOrigin = down.position
                        joyThumb = down.position
                        onJoystick(0f, 0f)
                        while (true) {
                            val ev = awaitPointerEvent()
                            val change = ev.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                joyOrigin = null
                                joyThumb = null
                                onJoystick(0f, 0f)
                                break
                            }
                            val dx = change.position.x - down.position.x
                            val dy = change.position.y - down.position.y
                            val dist = hypot(dx, dy)
                            val clamped = min(dist, maxRadius)
                            val nx = if (dist > 4f) dx / dist else 0f
                            val ny = if (dist > 4f) dy / dist else 0f
                            val mag = clamped / maxRadius
                            joyThumb = Offset(down.position.x + nx * clamped, down.position.y + ny * clamped)
                            // Project screen drag into diagonal isometric camera XZ basis!
                            val jx = nx * mag
                            val jy = ny * mag
                            val wx = (jx + jy) * 0.7071f
                            val wz = (jy - jx) * 0.7071f
                            onJoystick(wx, wz)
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
                            1.0f to Crimson.copy(alpha = (hud.hurtAlpha * 0.52f).coerceIn(0f, 0.55f)),
                        )
                    )
            )
        }

        // Tactical Diamond Floating Joystick Overlay
        val origin = joyOrigin
        val thumb = joyThumb
        if (origin != null && thumb != null) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val r = 112f
                val diamond = Path().apply {
                    moveTo(origin.x, origin.y - r)
                    lineTo(origin.x + r, origin.y)
                    lineTo(origin.x, origin.y + r)
                    lineTo(origin.x - r, origin.y)
                    close()
                }
                drawPath(diamond, color = Color(0x440A0E16))
                drawPath(diamond, color = Gold.copy(alpha = 0.75f), style = Stroke(width = 3f))
                // Amber cardinal ticks
                val tick = 14f
                drawLine(GoldBright, Offset(origin.x, origin.y - r - 6f), Offset(origin.x, origin.y - r + tick), 3.5f)
                drawLine(GoldBright, Offset(origin.x, origin.y + r - tick), Offset(origin.x, origin.y + r + 6f), 3.5f)
                drawLine(GoldBright, Offset(origin.x - r - 6f, origin.y), Offset(origin.x - r + tick, origin.y), 3.5f)
                drawLine(GoldBright, Offset(origin.x + r - tick, origin.y), Offset(origin.x + r + 6f, origin.y), 3.5f)
                drawLine(Cyan.copy(alpha = 0.65f), origin, thumb, 3f)
                // Glowing thumb diamond
                val tr = 28f
                val thumbDiamond = Path().apply {
                    moveTo(thumb.x, thumb.y - tr)
                    lineTo(thumb.x + tr, thumb.y)
                    lineTo(thumb.x, thumb.y + tr)
                    lineTo(thumb.x - tr, thumb.y)
                    close()
                }
                drawPath(thumbDiamond, color = Gold.copy(alpha = 0.90f))
                drawPath(thumbDiamond, color = TextMain, style = Stroke(width = 2.5f))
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
            // Slim Top Strip: ONE MORE | 00:56 | M | 60 FPS | || (matches depot-combat.png)
            Surface(
                color = ObsidianGlass,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, GoldDim),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "ONE MORE",
                        color = GoldBright,
                        fontFamily = font,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 12.sp,
                        letterSpacing = 1.2.sp,
                    )
                    Text(
                        text = formatClock(hud.elapsed),
                        color = TextMain,
                        fontFamily = font,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = hud.modeLabel,
                            color = Cyan,
                            fontFamily = font,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                        )
                        Text(
                            text = "${hud.fps} FPS",
                            color = if (hud.fps >= 45) Emerald else GoldBright,
                            fontFamily = font,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 11.sp,
                        )
                        Surface(
                            color = Color(0x44E8AE45),
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(1.dp, Gold),
                            modifier = Modifier.clickable { onPause() },
                        ) {
                            Text(
                                text = "||",
                                color = TextMain,
                                fontFamily = font,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 12.sp,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                            )
                        }
                    }
                }
            }

            // Left Hero Card & Right Score/Combo Card
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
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
                        HeroAvatar(hero, cache, 36)
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text(
                                text = "${hero.name} · Lv.${hud.level}",
                                color = TextMain,
                                fontFamily = font,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                            )
                            Text(
                                text = hud.vehicleKind?.let { "ТЕХНИКА ${hud.vehicleTimer.toInt()}с" }
                                    ?: "ЯЧЕЙКИ: ${hud.cells}",
                                color = if (hud.vehicleKind != null) GoldBright else Cyan,
                                fontFamily = font,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 10.sp,
                            )
                        }
                    }
                }

                Surface(
                    color = ObsidianGlass,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, BorderSubtle),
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
                            text = if (hud.combo > 1) "x${hud.combo} КОМБО · ${hud.kills}" else "УБИЙСТВ: ${hud.kills}",
                            color = if (hud.combo > 1) Cyan else TextSub,
                            fontFamily = font,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 10.sp,
                        )
                    }
                }
            }

            // Boss Health Banner + Pulsing АТАКА! Warning
            if (hud.bossName != null) {
                Surface(
                    color = Color(0xE01A0C12),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, if (hud.bossWarning) Crimson else Gold),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = hud.bossName,
                                color = TextMain,
                                fontFamily = font,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 12.sp,
                            )
                            Text(
                                text = if (hud.bossWarning) "АТАКА!" else "${hud.bossHp.toInt()} / ${hud.bossMaxHp.toInt()}",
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

            // Live Event Toast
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
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                        )
                    }
                }
            }
        }

        // Bottom HUD: Synth / Echo Pills + Full-Width HP (Gold/Crimson) & XP (Cyan) Bars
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
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Surface(
                    color = if (hud.synthReadyCount > 0) Color(0xDD0F2F3E) else ObsidianGlass,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, if (hud.synthReadyCount > 0) Cyan else BorderSubtle),
                    modifier = Modifier.clickable { onOpenSynth() },
                ) {
                    Text(
                        text = if (hud.synthReadyCount > 0) "СИНТЕЗ (${hud.synthReadyCount})" else "СИНТЕЗ · ${hud.cells}",
                        color = if (hud.synthReadyCount > 0) Cyan else TextSub,
                        fontFamily = font,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                    )
                }

                if (hud.echoReady || hud.echoActive) {
                    Surface(
                        color = Color(0xDD2E230E),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, Gold),
                        modifier = Modifier.clickable(enabled = hud.echoReady) { onTriggerEcho() },
                    ) {
                        Text(
                            text = if (hud.echoActive) "ЭХО АКТИВНО" else "ЭХО МАРШРУТА",
                            color = GoldBright,
                            fontFamily = font,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        )
                    }
                }
            }

            // HP Bar
            val hpFrac = (hud.hp / max(1f, hud.maxHp)).coerceIn(0f, 1f)
            val hpBrush = if (hpFrac > 0.35f) {
                Brush.horizontalGradient(listOf(Color(0xFFD98B2B), GoldBright))
            } else {
                Brush.horizontalGradient(listOf(Color(0xFFB91C1C), Crimson))
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(18.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xCC0D131E))
                    .border(1.dp, BorderSubtle, RoundedCornerShape(6.dp))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(hpFrac)
                        .height(18.dp)
                        .background(hpBrush)
                )
                Text(
                    text = "HP ${hud.hp.toInt()} / ${hud.maxHp.toInt()}",
                    color = TextMain,
                    fontFamily = font,
                    fontWeight = FontWeight.Bold,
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
                    .background(Color(0xCC0D131E))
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
    catalog: Catalog,
    profile: Profile,
    cache: AssetBitmapCache,
    font: FontFamily,
    onSelectHero: (Int) -> Unit,
    onBuyHero: (Int) -> Unit,
    onBack: () -> Unit,
) {
    var confirmBuy by remember { mutableStateOf<HeroSpec?>(null) }

    OverlayShell("ГЕРОИ · КРЕДИТЫ ${profile.credits}", font, onBack) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            items(catalog.heroes) { hero ->
                val owned = profile.owned.contains(hero.id)
                val selected = profile.selected == hero.id
                val price = EconomyRules.heroPrice(hero)
                Surface(
                    color = if (selected) Color(0xDD1F293B) else CardBg,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.5.dp, if (selected) Gold else BorderSubtle),
                    modifier = Modifier.clickable {
                        if (owned) onSelectHero(hero.id) else confirmBuy = hero
                    },
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        HeroAvatar(hero, cache, 64)
                        Text(hero.name, color = TextMain, fontFamily = font, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        Text(
                            text = "HP ${hero.health.toInt()} · МОЩЬ ${hero.power}",
                            color = GoldBright,
                            fontFamily = font,
                            fontSize = 10.sp,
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
    profile: Profile,
    font: FontFamily,
    onUpgrade: (Int) -> Unit,
    onClaimQuest: (Int) -> Unit,
    onBack: () -> Unit,
) {
    val statNames = listOf(
        "Сила атаки (+урон)",
        "Живучесть (+HP)",
        "Ловкость (+скорость)",
        "Притяжение (+магнит)",
        "Броня (+защита)",
    )
    val questTitles = listOf("Уничтожить врагов", "Завершить забеги", "Набрать очки")

    OverlayShell("ПРОБУЖДЕНИЕ · ОЧКОВ: ${profile.points}", font, onBack) {
        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Text(
                    "ОХОТНИК УР. ${profile.hunterLevel} · ОПЫТ ${profile.hunterXp}/${EconomyRules.hunterThreshold(profile.hunterLevel)}",
                    color = GoldBright,
                    fontFamily = font,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                )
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
                        Column {
                            Text("${statNames[idx]} · $rank / $cap", color = TextMain, fontFamily = font, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            Text("Постоянное усиление всех героев", color = TextSub, fontFamily = font, fontSize = 11.sp)
                        }
                        Button(
                            onClick = { onUpgrade(idx) },
                            enabled = profile.points > 0 && rank < cap,
                            colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = Obsidian),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            Text(if (rank >= cap) "MAX" else "+1", fontFamily = font, fontWeight = FontWeight.ExtraBold, fontSize = 12.sp)
                        }
                    }
                }
            }
            item {
                Spacer(Modifier.height(6.dp))
                Text("КОНТРАКТЫ", color = Cyan, fontFamily = font, fontWeight = FontWeight.Bold, fontSize = 12.sp)
            }
            items(questTitles.indices.toList()) { idx ->
                val tier = profile.questTiers[idx]
                val target = EconomyRules.questTarget(idx, tier)
                val progress = profile.questProgress[idx]
                val rewardCr = EconomyRules.questCredits(idx, tier)
                val rewardXp = EconomyRules.questXp(idx, tier)
                val ready = progress >= target
                Surface(color = CardBg, shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, if (ready) Emerald else BorderSubtle)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${questTitles[idx]} (Этап ${tier + 1})", color = TextMain, fontFamily = font, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            Text("${min(progress, target)} / $target · +$rewardCr кр. · +$rewardXp XP", color = TextSub, fontFamily = font, fontSize = 11.sp)
                        }
                        Button(
                            onClick = { onClaimQuest(idx) },
                            enabled = ready,
                            colors = ButtonDefaults.buttonColors(containerColor = Emerald, contentColor = Obsidian),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            Text("ЗАБРАТЬ", fontFamily = font, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GatesOverlay(
    catalog: Catalog,
    profile: Profile,
    font: FontFamily,
    selectedGate: Int,
    onSelectGate: (Int) -> Unit,
    onBack: () -> Unit,
) {
    val ranks = arrayOf("E", "D", "C", "B", "A", "S", "SS")
    OverlayShell("ВРАТА · УР. ОХОТНИКА ${profile.hunterLevel}", font, onBack) {
        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(catalog.gateLevels.indices.toList()) { idx ->
                val reqLevel = catalog.gateLevels[idx]
                val unlocked = profile.hunterLevel >= reqLevel
                val wins = profile.gateWins.getOrElse(idx) { 0L }
                val rankName = ranks.getOrElse(idx) { "S+" }
                val bonus = EconomyRules.gateWinBonus(idx)
                Surface(
                    color = if (idx == selectedGate) Color(0xDD1F293B) else CardBg,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, if (unlocked) Gold else BorderSubtle),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Врата ранга $rankName · Побед: $wins", color = if (unlocked) TextMain else TextSub, fontFamily = font, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            Text("Треб. ур. охотника $reqLevel · Награда +$bonus кр.", color = TextSub, fontFamily = font, fontSize = 11.sp)
                        }
                        Button(
                            onClick = { onSelectGate(idx) },
                            enabled = unlocked,
                            colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = Obsidian),
                            shape = RoundedCornerShape(10.dp),
                        ) {
                            Text(if (unlocked) "ВОЙТИ" else "УР. $reqLevel", fontFamily = font, fontWeight = FontWeight.ExtraBold, fontSize = 11.sp)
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
    fpsCap: Int,
    musicOn: Boolean,
    sfxOn: Boolean,
    blenderArenas: Boolean,
    onSetQuality: (Int) -> Unit,
    onSetFpsCap: (Int) -> Unit,
    onToggleMusic: (Boolean) -> Unit,
    onToggleSfx: (Boolean) -> Unit,
    onToggleBlenderArenas: (Boolean) -> Unit,
    onBack: () -> Unit,
) {
    OverlayShell("НАСТРОЙКИ FILAMENT PBR", font, onBack) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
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
    qualityTier: Int,
    musicOn: Boolean,
    sfxOn: Boolean,
    onSetQuality: (Int) -> Unit,
    onToggleMusic: (Boolean) -> Unit,
    onToggleSfx: (Boolean) -> Unit,
    onResume: () -> Unit,
    onExitToHub: () -> Unit,
) {
    var askExit by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xC8070B12))
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            color = PanelBg,
            shape = RoundedCornerShape(18.dp),
            border = BorderStroke(1.dp, Gold),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("ПАУЗА", color = GoldBright, fontFamily = font, fontWeight = FontWeight.ExtraBold, fontSize = 22.sp, letterSpacing = 2.sp)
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
    offers: List<AbilitySpec>,
    simulation: RunSimulation?,
    cache: AssetBitmapCache,
    font: FontFamily,
    onPick: (Int) -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xD8070B12))
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("НОВЫЙ УРОВЕНЬ", color = GoldBright, fontFamily = font, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp, letterSpacing = 1.6.sp)
            Text("Выберите улучшение модуля", color = TextSub, fontFamily = font, fontSize = 12.sp)
            offers.forEachIndexed { slot, ab ->
                val curLvl = simulation?.loadout?.rank(ab.id) ?: 0
                val iconIdx = ab.id.coerceIn(0, 15)
                val iconPath = "hud/${iconIdx.toString().padStart(2, '0')}.webp"
                val borderCol = when (ab.rarity) {
                    2 -> GoldBright
                    1 -> Cyan
                    else -> Color(0xFF60A5FA)
                }
                Surface(
                    color = PanelBg,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.5.dp, borderCol),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onPick(slot) },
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
                            Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                                Text(ab.name, color = TextMain, fontFamily = font, fontWeight = FontWeight.Bold, fontSize = 15.sp)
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
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SynthOverlay(
    catalog: Catalog,
    simulation: RunSimulation?,
    cache: AssetBitmapCache,
    font: FontFamily,
    onCraft: (Int) -> Unit,
    onClose: () -> Unit,
) {
    val charge = simulation?.loadout?.synthesisCharge ?: 0
    OverlayShell("ЛАБОРАТОРИЯ СИНТЕЗА · ЗАРЯД: $charge", font, onClose) {
        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(catalog.recipes) { recipe: RecipeSpec ->
                val rank = simulation?.loadout?.rank(recipe.id) ?: 0
                val canCraft = simulation?.loadout?.canCraft(recipe) == true
                val price = EconomyRules.craftPrice(recipe, rank)
                val ingText = recipe.ingredients.joinToString(" + ") { id ->
                    val name = catalog.abilities.getOrNull(id)?.name ?: "#$id"
                    val ok = (simulation?.loadout?.rank(id) ?: 0) > 0
                    "$name${if (ok) " [OK]" else ""}"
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
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${recipe.name}${if (rank > 0) " · Ур.$rank" else ""}", color = TextMain, fontFamily = font, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            Text(recipe.description, color = TextSub, fontFamily = font, fontSize = 11.sp)
                            Text(ingText, color = if (canCraft) Cyan else TextSub, fontFamily = font, fontSize = 10.sp)
                        }
                        Spacer(Modifier.width(8.dp))
                        Button(
                            onClick = { onCraft(recipe.id) },
                            enabled = canCraft,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (rank >= EconomyRules.PaidSynthesisRanks) Emerald else Cyan,
                                contentColor = Obsidian,
                            ),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            Text(
                                if (rank >= EconomyRules.PaidSynthesisRanks) "MAX" else "$price",
                                fontFamily = font,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 11.sp,
                            )
                        }
                    }
                }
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
    val r = result ?: return
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xDD070B12))
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            color = PanelBg,
            shape = RoundedCornerShape(18.dp),
            border = BorderStroke(1.5.dp, if (r.victory) Emerald else Gold),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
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
            .background(Color(0xE80A0E16))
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
            Text(title, color = GoldBright, fontFamily = font, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
            Surface(
                color = CardBg,
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, BorderSubtle),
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
        color = Color(0xAA131C2B),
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
private fun NavTabButton(label: String, font: FontFamily, modifier: Modifier, onClick: () -> Unit) {
    Surface(
        color = ObsidianGlass,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, BorderSubtle),
        modifier = modifier.clickable { onClick() },
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 10.dp)) {
            Text(label, color = TextMain, fontFamily = font, fontWeight = FontWeight.SemiBold, fontSize = 11.sp, maxLines = 1)
        }
    }
}

@Composable
private fun HeroAvatar(hero: HeroSpec, cache: AssetBitmapCache, sizeDp: Int) {
    val path = if (hero.id == 0) "ui/vega-portrait.jpg" else "portraits/${hero.model}.png"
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
    Surface(color = CardBg, shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, BorderSubtle)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, color = TextMain, fontFamily = font, fontWeight = FontWeight.Medium, fontSize = 13.sp)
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
    ) {
        Text(label, color = TextSub, fontFamily = font, fontSize = 13.sp)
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
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xB8000000))
            .padding(28.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(color = PanelBg, shape = RoundedCornerShape(16.dp), border = BorderStroke(1.dp, Gold)) {
            Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(title, color = GoldBright, fontFamily = font, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Text(body, color = TextSub, fontFamily = font, fontSize = 13.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(onClick = onCancel, modifier = Modifier.weight(1f), border = BorderStroke(1.dp, BorderSubtle)) {
                        Text("Отмена", color = TextMain, fontFamily = font)
                    }
                    Button(
                        onClick = onConfirm,
                        enabled = enabled,
                        colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = Obsidian),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(confirmText, fontFamily = font, fontWeight = FontWeight.Bold)
                    }
                }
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
