package com.onemore.arcade.filament.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.onemore.arcade.filament.core.ArsenalCatalog
import com.onemore.arcade.filament.core.BattlePassCatalog
import com.onemore.arcade.filament.core.BpRewardKind
import com.onemore.arcade.filament.core.CaseDropResult
import com.onemore.arcade.filament.core.Profile
import com.onemore.arcade.filament.core.WeaponRarity
import com.onemore.arcade.filament.core.WeaponSpec
import kotlin.math.min

private val BgObsidian = Color(0xFF0A0E16)
private val BgGlass = Color(0xE00D131E)
private val BgCard = Color(0xE8162133)
private val BgOverlayTop = Color(0xF5090D15)
private val BgOverlayBot = Color(0xFC0E1522)
private val ColGold = Color(0xFFE8AE45)
private val ColGoldBright = Color(0xFFF6C96A)
private val ColGoldDim = Color(0xFF7D5C24)
private val ColCyan = Color(0xFF39D5F5)
private val ColEmerald = Color(0xFF34D399)
private val ColCrimson = Color(0xFFEF4444)
private val ColTextMain = Color(0xFFF3F6FB)
private val ColTextSub = Color(0xFF9FB0C7)
private val ColBorder = Color(0xFF2A3950)
private val ColDisabledBg = Color(0xFF1F2A3C)

fun rarityColor(rarity: WeaponRarity): Color = when (rarity) {
    WeaponRarity.COMMON -> Color(0xFF94A3B8)
    WeaponRarity.RARE -> Color(0xFF38BDF8)
    WeaponRarity.EPIC -> Color(0xFFA855F7)
    WeaponRarity.LEGENDARY -> Color(0xFFF59E0B)
    WeaponRarity.MYTHIC -> Color(0xFFF43F5E)
}

fun parseUiHex(hex: String, fallback: Color = ColCyan): Color {
    val clean = hex.trim().removePrefix("#")
    val v = clean.toLongOrNull(16) ?: return fallback
    return Color(0xFF000000L or v)
}

@Composable
fun ArsenalOverlay(
    stateVersion: Int,
    profile: Profile,
    inspectedWeaponId: Int,
    font: FontFamily,
    onInspectWeapon: (Int) -> Unit,
    onRotateShowcase: (Float) -> Unit,
    onEquipWeapon: (Int) -> Unit,
    onUpgradeWeapon: (Int) -> Unit,
    onOpenCases: () -> Unit,
    onBack: () -> Unit,
) {
    @Suppress("UNUSED_VARIABLE")
    val sync = stateVersion
    var rarityFilter by remember { mutableIntStateOf(-1) } // -1 = All
    val weapon = ArsenalCatalog.byId(inspectedWeaponId)
    val owned = profile.ownedWeapons.contains(weapon.id)
    val equipped = profile.equippedWeapon == weapon.id
    val lv = profile.weaponLevel(weapon.id)
    val maxLv = weapon.rarity.maxLevel
    val rarCol = rarityColor(weapon.rarity)
    val upgCredits = weapon.upgradeCredits(lv)
    val upgParts = weapon.upgradeParts(lv)
    val canUpg = profile.canUpgradeWeapon(weapon.id)

    val filtered = remember(rarityFilter) {
        if (rarityFilter < 0) ArsenalCatalog.weapons
        else ArsenalCatalog.weapons.filter { it.rarity.id == rarityFilter }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        // Top Header Bar
        Surface(
            color = BgGlass,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "АРСЕНАЛ (${profile.ownedWeapons.size}/${ArsenalCatalog.weapons.size})",
                        color = ColGoldBright,
                        fontFamily = font,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "Кредиты: ${profile.credits} · Детали: ${profile.weaponParts}",
                        color = ColCyan,
                        fontFamily = font,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(8.dp))
                Surface(
                    color = BgCard,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, ColGoldDim),
                    modifier = Modifier.clickable { onBack() },
                ) {
                    Text(
                        text = "НАЗАД",
                        color = ColTextMain,
                        fontFamily = font,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                    )
                }
            }
        }

        // Open Live 3D Weapon Showcase Window (swipe to rotate the 3D Blender gun!)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(0.36f)
                .pointerInput(Unit) {
                    detectHorizontalDragGestures { _, dragAmount ->
                        onRotateShowcase(dragAmount * 0.015f)
                    }
                },
        ) {
            Surface(
                color = Color(0xBB0A0E16),
                shape = RoundedCornerShape(99.dp),
                border = BorderStroke(1.dp, rarCol),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(12.dp),
            ) {
                Text(
                    text = "${weapon.rarity.label.uppercase()} · ${weapon.category}",
                    color = rarCol,
                    fontFamily = font,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 10.sp,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
            Text(
                text = "Поверните 3D-модель свайпом",
                color = ColTextSub.copy(alpha = 0.78f),
                fontFamily = font,
                fontSize = 10.sp,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 6.dp),
            )
        }

        // Bottom Frosted Armory Deck
        Surface(
            color = BgOverlayTop,
            shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
            border = BorderStroke(1.dp, rarCol.copy(alpha = 0.65f)),
            modifier = Modifier
                .fillMaxWidth()
                .weight(0.64f)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                // Weapon Header + Level
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = weapon.name,
                        color = ColTextMain,
                        fontFamily = font,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 18.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (owned) "УР. $lv / $maxLv" else "НЕ ОТКРЫТО",
                        color = if (owned) ColGoldBright else ColTextSub,
                        fontFamily = font,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 12.sp,
                    )
                }
                Text(
                    text = weapon.description,
                    color = ColTextSub,
                    fontFamily = font,
                    fontSize = 11.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )

                // Compact Live Stats Grid (with next-level preview!)
                val dmgNow = weapon.damageAt(lv)
                val rateNow = weapon.fireRateAt(lv)
                val rngNow = weapon.rangeAt(lv)
                val critNow = (weapon.critAt(lv) * 100f).toInt()
                val blastNow = weapon.blastAt(lv)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    WeaponStatTile("УРОН", "×${"%.2f".format(dmgNow)}", (dmgNow / 4.2f).coerceIn(0.15f, 1f), rarCol, font, Modifier.weight(1f))
                    WeaponStatTile("ТЕМП", "×${"%.2f".format(rateNow)}", (rateNow / 2.2f).coerceIn(0.15f, 1f), ColCyan, font, Modifier.weight(1f))
                    WeaponStatTile("КРИТ", "$critNow%", (critNow / 55f).coerceIn(0.1f, 1f), ColGoldBright, font, Modifier.weight(1f))
                    WeaponStatTile(
                        label = "ЗАЛП/ВЗР",
                        value = "${weapon.pellets} / +$blastNow",
                        frac = ((weapon.pellets + blastNow) / 9f).coerceIn(0.15f, 1f),
                        accent = ColEmerald,
                        font = font,
                        modifier = Modifier.weight(1f),
                    )
                }
                if (rngNow != 0f) {
                    Text(
                        text = "Дальность: ${if (rngNow > 0f) "+" else ""}${"%.1f".format(rngNow)} м · На каждом 5-м ур. +1 к взрыву",
                        color = ColTextSub,
                        fontFamily = font,
                        fontSize = 10.sp,
                    )
                }

                // Action Buttons: Equip + Upgrade (or Go to Cases if locked!)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (owned) {
                        Button(
                            onClick = { onEquipWeapon(weapon.id) },
                            enabled = !equipped,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ColCyan,
                                contentColor = BgObsidian,
                                disabledContainerColor = Color(0xFF17362D),
                                disabledContentColor = ColEmerald,
                            ),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(vertical = 10.dp, horizontal = 8.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(
                                text = if (equipped) "В РУКАХ" else "ВЗЯТЬ В РУКИ",
                                fontFamily = font,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Button(
                            onClick = { onUpgradeWeapon(weapon.id) },
                            enabled = canUpg,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ColGold,
                                contentColor = BgObsidian,
                                disabledContainerColor = ColDisabledBg,
                                disabledContentColor = ColTextSub,
                            ),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(vertical = 10.dp, horizontal = 8.dp),
                            modifier = Modifier.weight(1.3f),
                        ) {
                            Text(
                                text = if (lv >= maxLv) "МАКС. УРОВЕНЬ" else "УЛУЧШИТЬ · $upgCredits кр / $upgParts д.",
                                fontFamily = font,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 10.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    } else {
                        Button(
                            onClick = onOpenCases,
                            colors = ButtonDefaults.buttonColors(containerColor = ColGold, contentColor = BgObsidian),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(vertical = 10.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = "ПОЛУЧИТЬ В КЕЙСАХ ИЛИ БАТТЛ ПАССЕ",
                                fontFamily = font,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 12.sp,
                            )
                        }
                    }
                }

                // Rarity Filter Chips
                LazyRow(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    item {
                        FilterPill("Все", rarityFilter == -1, ColGoldBright, font) { rarityFilter = -1 }
                    }
                    items(WeaponRarity.entries) { r ->
                        FilterPill(r.label, rarityFilter == r.id, rarityColor(r), font) { rarityFilter = r.id }
                    }
                }

                // Weapon Collection List (scrollable)
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    contentPadding = PaddingValues(bottom = 8.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    items(filtered, key = { it.id }) { w ->
                        val isOwn = profile.ownedWeapons.contains(w.id)
                        val isEq = profile.equippedWeapon == w.id
                        val isSel = w.id == weapon.id
                        val rc = rarityColor(w.rarity)
                        Surface(
                            color = if (isSel) Color(0xF022314A) else BgCard,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(if (isSel) 1.5.dp else 1.dp, if (isSel) rc else ColBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onInspectWeapon(w.id) },
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(10.dp)
                                            .clip(CircleShape)
                                            .background(rc)
                                    )
                                    Column {
                                        Text(
                                            text = w.name,
                                            color = if (isOwn) ColTextMain else ColTextSub,
                                            fontFamily = font,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = "${w.category} · ${w.rarity.label}",
                                            color = rc,
                                            fontFamily = font,
                                            fontSize = 10.sp,
                                            maxLines = 1,
                                        )
                                    }
                                }
                                Spacer(Modifier.width(8.dp))
                                val badge = when {
                                    isEq -> "В РУКАХ · Ур.${profile.weaponLevel(w.id)}"
                                    isOwn -> "Ур.${profile.weaponLevel(w.id)}"
                                    else -> "ЗАКРЫТО"
                                }
                                Surface(
                                    color = if (isEq) ColEmerald else if (isOwn) Color(0x3339D5F5) else Color(0x332A3950),
                                    shape = RoundedCornerShape(6.dp),
                                ) {
                                    Text(
                                        text = badge,
                                        color = if (isEq) BgObsidian else if (isOwn) ColCyan else ColTextSub,
                                        fontFamily = font,
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 10.sp,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CasesOverlay(
    stateVersion: Int,
    profile: Profile,
    selectedCaseId: Int,
    lastDrop: CaseDropResult?,
    openingBusy: Boolean,
    font: FontFamily,
    onSelectCase: (Int) -> Unit,
    onRotateShowcase: (Float) -> Unit,
    onOpenCase: (Int) -> Unit,
    onEquipWeapon: (Int) -> Unit,
    onBack: () -> Unit,
) {
    @Suppress("UNUSED_VARIABLE")
    val sync = stateVersion
    val cSpec = ArsenalCatalog.caseById(selectedCaseId)
    val accent = parseUiHex(cSpec.accentHex, ColCyan)
    val freeCount = profile.freeCases.getOrElse(cSpec.id) { 0 }
    val canAfford = freeCount > 0 || profile.credits >= cSpec.priceCredits
    val pityLeft = (ArsenalCatalog.PITY_LEGENDARY_AT - profile.pityCounter).coerceAtLeast(1)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        // Top Header
        Surface(color = BgGlass, modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "КЕЙСЫ С ОРУЖИЕМ",
                        color = ColGoldBright,
                        fontFamily = font,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 14.sp,
                    )
                    Text(
                        text = "Кредиты: ${profile.credits} · Детали: ${profile.weaponParts} · Гарант Лег.: $pityLeft",
                        color = ColCyan,
                        fontFamily = font,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 10.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(8.dp))
                Surface(
                    color = BgCard,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, ColGoldDim),
                    modifier = Modifier.clickable { onBack() },
                ) {
                    Text(
                        text = "НАЗАД",
                        color = ColTextMain,
                        fontFamily = font,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                    )
                }
            }
        }

        // Open Live 3D Animated Loot Case Window
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(0.42f)
                .pointerInput(Unit) {
                    detectHorizontalDragGestures { _, dragAmount ->
                        onRotateShowcase(dragAmount * 0.014f)
                    }
                },
        ) {
            if (lastDrop != null && !openingBusy) {
                val dc = rarityColor(lastDrop.weapon.rarity)
                Surface(
                    color = Color(0xE80A0E16),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.5.dp, dc),
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 10.dp, start = 14.dp, end = 14.dp),
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = if (lastDrop.pityTriggered) "ГАРАНТИРОВАННЫЙ ДРОП · ${lastDrop.weapon.rarity.label.uppercase()}" else lastDrop.weapon.rarity.label.uppercase(),
                            color = dc,
                            fontFamily = font,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 10.sp,
                        )
                        Text(
                            text = lastDrop.weapon.name,
                            color = ColTextMain,
                            fontFamily = font,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 17.sp,
                        )
                        Text(
                            text = if (lastDrop.isDuplicate) {
                                "Дубликат -> +${lastDrop.bonusParts} деталей и +${lastDrop.bonusCredits} кредитов!"
                            } else {
                                "НОВОЕ ОРУЖИЕ ДОБАВЛЕНО В АРСЕНАЛ!"
                            },
                            color = if (lastDrop.isDuplicate) ColGoldBright else ColEmerald,
                            fontFamily = font,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                        )
                    }
                }
            } else if (openingBusy) {
                Surface(
                    color = Color(0xCC0A0E16),
                    shape = RoundedCornerShape(99.dp),
                    border = BorderStroke(1.dp, accent),
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 12.dp),
                ) {
                    Text(
                        text = "ВСКРЫТИЕ КЕЙСА...",
                        color = ColGoldBright,
                        fontFamily = font,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 5.dp),
                    )
                }
            }
        }

        // Bottom Controls & Drop Rates
        Surface(
            color = BgOverlayTop,
            shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
            border = BorderStroke(1.dp, accent.copy(alpha = 0.7f)),
            modifier = Modifier
                .fillMaxWidth()
                .weight(0.58f)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // 3 Case Picker Tabs
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    ArsenalCatalog.cases.forEach { cs ->
                        val active = cs.id == cSpec.id
                        val ac = parseUiHex(cs.accentHex, ColCyan)
                        val fc = profile.freeCases.getOrElse(cs.id) { 0 }
                        Surface(
                            color = if (active) ac.copy(alpha = 0.24f) else BgCard,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(if (active) 1.5.dp else 1.dp, if (active) ac else ColBorder),
                            modifier = Modifier
                                .weight(1f)
                                .clickable(enabled = !openingBusy) { onSelectCase(cs.id) },
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Text(
                                    text = when (cs.id) {
                                        0 -> "Стандарт"
                                        1 -> "Тактика"
                                        else -> "Обсидиан"
                                    },
                                    color = if (active) ac else ColTextMain,
                                    fontFamily = font,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                )
                                Text(
                                    text = if (fc > 0) "БЕСПЛ. ×$fc" else "${cs.priceCredits} кр.",
                                    color = if (fc > 0) ColEmerald else ColTextSub,
                                    fontFamily = font,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 10.sp,
                                )
                            }
                        }
                    }
                }

                Text(cSpec.name, color = ColTextMain, fontFamily = font, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                Text(cSpec.subtitle, color = ColTextSub, fontFamily = font, fontSize = 11.sp)

                // Transparent Drop Chance Table
                Text("ШАНСЫ ВЫПАДЕНИЯ РЕДКОСТИ", color = ColGoldBright, fontFamily = font, fontWeight = FontWeight.Bold, fontSize = 10.sp)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    WeaponRarity.entries.forEachIndexed { idx, rar ->
                        val pct = cSpec.chances.getOrElse(idx) { 0f }
                        val rc = rarityColor(rar)
                        Surface(
                            color = rc.copy(alpha = if (pct > 0f) 0.16f else 0.05f),
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, if (pct > 0f) rc.copy(alpha = 0.7f) else ColBorder),
                        ) {
                            Text(
                                text = "${rar.label}: ${"%.1f".format(pct).removeSuffix(".0")}%",
                                color = if (pct > 0f) rc else ColTextSub.copy(alpha = 0.5f),
                                fontFamily = font,
                                fontWeight = FontWeight.Bold,
                                fontSize = 10.sp,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }
                    }
                }

                // Quick Equip button if a new unequipped weapon just dropped
                if (lastDrop != null && !openingBusy && profile.equippedWeapon != lastDrop.weapon.id) {
                    OutlinedButton(
                        onClick = { onEquipWeapon(lastDrop.weapon.id) },
                        border = BorderStroke(1.dp, ColCyan),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = "ВЗЯТЬ В РУКИ: ${lastDrop.weapon.name}",
                            color = ColCyan,
                            fontFamily = font,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 12.sp,
                        )
                    }
                }

                // Open Case Primary CTA
                Button(
                    onClick = { onOpenCase(cSpec.id) },
                    enabled = canAfford && !openingBusy,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (freeCount > 0) ColEmerald else ColGold,
                        contentColor = BgObsidian,
                        disabledContainerColor = ColDisabledBg,
                        disabledContentColor = ColTextSub,
                    ),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(vertical = 13.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    val label = when {
                        openingBusy -> "ОТКРЫВАЕТСЯ..."
                        freeCount > 0 -> "ОТКРЫТЬ БЕСПЛАТНО (ОСТАЛОСЬ $freeCount)"
                        canAfford -> "ОТКРЫТЬ ЗА ${cSpec.priceCredits} КРЕДИТОВ"
                        else -> "НУЖНО ${cSpec.priceCredits} КРЕДИТОВ"
                    }
                    Text(label, fontFamily = font, fontWeight = FontWeight.ExtraBold, fontSize = 13.sp)
                }

                Text(
                    text = "Каждые 10 кейсов — гарант Эпического+, каждые 25 — Легендарного+! Бесплатные кейсы выдаются в Баттл Пассе.",
                    color = ColTextSub,
                    fontFamily = font,
                    fontSize = 10.sp,
                )
            }
        }
    }
}

@Composable
fun BattlePassOverlay(
    stateVersion: Int,
    profile: Profile,
    font: FontFamily,
    onClaimTier: (Int) -> Unit,
    onClaimMission: (Int) -> Unit,
    onBack: () -> Unit,
) {
    @Suppress("UNUSED_VARIABLE")
    val sync = stateVersion
    var tab by remember { mutableIntStateOf(0) } // 0=Rewards, 1=Missions
    val (tier, curXp, needXp) = BattlePassCatalog.progressFromXp(profile.bpXp)
    val frac = (curXp.toFloat() / needXp.coerceAtLeast(1)).coerceIn(0f, 1f)
    val readyTiers = (1..tier).count { !profile.bpClaimedTiers.contains(it) }
    val readyMissions = BattlePassCatalog.missions.indices.count { profile.canClaimBpMission(it) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(BgOverlayTop, BgOverlayBot)))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = BattlePassCatalog.SEASON_TITLE,
                color = ColGoldBright,
                fontFamily = font,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            Surface(
                color = BgCard,
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, ColGoldDim),
                modifier = Modifier.clickable { onBack() },
            ) {
                Text(
                    text = "НАЗАД",
                    color = ColTextMain,
                    fontFamily = font,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        }

        // Season Progress Banner
        Surface(
            color = BgCard,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, ColGold),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "УРОВЕНЬ ПАССА: $tier / ${BattlePassCatalog.MAX_TIER}",
                        color = ColGoldBright,
                        fontFamily = font,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 14.sp,
                    )
                    Text(
                        text = if (tier >= BattlePassCatalog.MAX_TIER) "МАКС." else "$curXp / $needXp BP XP",
                        color = ColCyan,
                        fontFamily = font,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(BgObsidian)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(frac)
                            .height(8.dp)
                            .background(Brush.horizontalGradient(listOf(ColGold, ColEmerald)))
                    )
                }
                Text(
                    text = "Все 25 уровней полностью бесплатны! Выполняй задания и забеги, чтобы забрать кейсы и Мифический «Феникс».",
                    color = ColTextSub,
                    fontFamily = font,
                    fontSize = 10.sp,
                )
            }
        }

        // Segmented Tabs: Rewards vs Missions
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            BpTabChip(
                label = if (readyTiers > 0) "НАГРАДЫ ($readyTiers)" else "НАГРАДЫ (1–25)",
                active = tab == 0,
                alert = readyTiers > 0,
                font = font,
                modifier = Modifier.weight(1f),
            ) { tab = 0 }
            BpTabChip(
                label = if (readyMissions > 0) "ЗАДАНИЯ ($readyMissions)" else "ЗАДАНИЯ (${BattlePassCatalog.missions.size})",
                active = tab == 1,
                alert = readyMissions > 0,
                font = font,
                modifier = Modifier.weight(1f),
            ) { tab = 1 }
        }

        if (tab == 0) {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 16.dp),
                modifier = Modifier.weight(1f),
            ) {
                items(BattlePassCatalog.tiers, key = { it.tier }) { spec ->
                    val unlocked = tier >= spec.tier
                    val claimed = profile.bpClaimedTiers.contains(spec.tier)
                    val canClaim = unlocked && !claimed
                    val accent = when {
                        spec.kind == BpRewardKind.WEAPON -> rarityColor(ArsenalCatalog.byId(spec.amount).rarity)
                        spec.highlight -> ColGoldBright
                        else -> ColCyan
                    }
                    Surface(
                        color = if (canClaim) Color(0xF0182C32) else BgCard,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(if (canClaim || spec.highlight) 1.5.dp else 1.dp, if (canClaim) ColEmerald else if (spec.highlight) accent else ColBorder),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                Surface(
                                    color = if (unlocked) accent.copy(alpha = 0.25f) else BgObsidian,
                                    shape = RoundedCornerShape(8.dp),
                                    border = BorderStroke(1.dp, if (unlocked) accent else ColBorder),
                                ) {
                                    Text(
                                        text = "${spec.tier}",
                                        color = if (unlocked) accent else ColTextSub,
                                        fontFamily = font,
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 13.sp,
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                                    )
                                }
                                Column {
                                    Text(
                                        text = spec.title,
                                        color = if (unlocked || spec.highlight) ColTextMain else ColTextSub,
                                        fontFamily = font,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = if (spec.highlight) "КЛЮЧЕВАЯ БЕСПЛАТНАЯ НАГРАДА" else "Бесплатная награда этапа",
                                        color = if (spec.highlight) accent else ColTextSub,
                                        fontFamily = font,
                                        fontSize = 10.sp,
                                    )
                                }
                            }
                            Spacer(Modifier.width(8.dp))
                            Button(
                                onClick = { onClaimTier(spec.tier) },
                                enabled = canClaim,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = ColEmerald,
                                    contentColor = BgObsidian,
                                    disabledContainerColor = if (claimed) Color(0xFF17362D) else ColDisabledBg,
                                    disabledContentColor = if (claimed) ColEmerald else ColTextSub,
                                ),
                                shape = RoundedCornerShape(9.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            ) {
                                Text(
                                    text = if (claimed) "ВЗЯТО" else if (canClaim) "ЗАБРАТЬ" else "УР. ${spec.tier}",
                                    fontFamily = font,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 10.sp,
                                )
                            }
                        }
                    }
                }
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 16.dp),
                modifier = Modifier.weight(1f),
            ) {
                items(BattlePassCatalog.missions, key = { it.id }) { m ->
                    val stage = profile.bpMissionStages[m.id]
                    val target = m.targetForStage(stage).toLong().coerceAtLeast(1L)
                    val prog = profile.bpMissionProgress[m.id]
                    val ready = prog >= target
                    val pFrac = (prog.toFloat() / target.toFloat()).coerceIn(0f, 1f)
                    Surface(
                        color = BgCard,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(if (ready) 1.5.dp else 1.dp, if (ready) ColEmerald else ColBorder),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = "${m.title} · Этап ${stage + 1}",
                                    color = ColTextMain,
                                    fontFamily = font,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                )
                                Text(
                                    text = "${min(prog, target)} / $target · +${m.bpXp} BP XP · +${m.bonusParts} дет. · +${m.bonusCredits} кр.",
                                    color = ColCyan,
                                    fontFamily = font,
                                    fontSize = 10.sp,
                                )
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(0.92f)
                                        .height(5.dp)
                                        .clip(RoundedCornerShape(3.dp))
                                        .background(BgObsidian)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth(pFrac)
                                            .height(5.dp)
                                            .background(if (ready) ColEmerald else ColGold)
                                    )
                                }
                            }
                            Spacer(Modifier.width(8.dp))
                            Button(
                                onClick = { onClaimMission(m.id) },
                                enabled = ready,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = ColEmerald,
                                    contentColor = BgObsidian,
                                    disabledContainerColor = ColDisabledBg,
                                    disabledContentColor = ColTextSub,
                                ),
                                shape = RoundedCornerShape(9.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            ) {
                                Text("ЗАБРАТЬ", fontFamily = font, fontWeight = FontWeight.ExtraBold, fontSize = 10.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WeaponStatTile(
    label: String,
    value: String,
    frac: Float,
    accent: Color,
    font: FontFamily,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = BgCard,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, ColBorder),
        modifier = modifier,
    ) {
        Column(modifier = Modifier.padding(horizontal = 7.dp, vertical = 5.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(label, color = ColTextSub, fontFamily = font, fontSize = 8.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            Text(value, color = accent, fontFamily = font, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(BgObsidian)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(frac)
                        .height(3.dp)
                        .background(accent)
                )
            }
        }
    }
}

@Composable
private fun FilterPill(label: String, active: Boolean, color: Color, font: FontFamily, onClick: () -> Unit) {
    Surface(
        color = if (active) color.copy(alpha = 0.25f) else BgCard,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, if (active) color else ColBorder),
        modifier = Modifier.clickable { onClick() },
    ) {
        Text(
            text = label,
            color = if (active) color else ColTextSub,
            fontFamily = font,
            fontWeight = if (active) FontWeight.ExtraBold else FontWeight.Medium,
            fontSize = 10.sp,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
        )
    }
}

@Composable
private fun BpTabChip(
    label: String,
    active: Boolean,
    alert: Boolean,
    font: FontFamily,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Surface(
        color = if (active) ColGold else BgCard,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, if (alert && !active) ColEmerald else if (active) ColGoldBright else ColBorder),
        modifier = modifier.clickable { onClick() },
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 9.dp)) {
            Text(
                text = label,
                color = if (active) BgObsidian else if (alert) ColEmerald else ColTextMain,
                fontFamily = font,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 12.sp,
            )
        }
    }
}
