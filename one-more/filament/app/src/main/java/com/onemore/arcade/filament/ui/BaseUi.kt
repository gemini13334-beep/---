package com.onemore.arcade.filament.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.onemore.arcade.filament.core.BaseBuildingType
import com.onemore.arcade.filament.core.RunSimulation
import kotlin.math.max

private val BBaseObsidian = Color(0xFF0A0E16)
private val BBaseTop = Color(0xF5090D15)
private val BBaseBot = Color(0xFC0E1522)
private val BBaseCard = Color(0xEC162133)
private val BBaseGold = Color(0xFFE8AE45)
private val BBaseGoldBright = Color(0xFFF6C96A)
private val BBaseGoldDim = Color(0xFF7D5C24)
private val BBaseCyan = Color(0xFF39D5F5)
private val BBaseEmerald = Color(0xFF34D399)
private val BBaseCrimson = Color(0xFFEF4444)
private val BBaseMain = Color(0xFFF3F6FB)
private val BBaseSub = Color(0xFF9FB0C7)
private val BBaseBorder = Color(0xFF2A3950)
private val BBaseDisabledBg = Color(0xFF1F2A3C)

@Composable
fun BaseBuildOverlay(
    stateVersion: Int,
    simulation: RunSimulation?,
    font: FontFamily,
    onQuickBuild: (BaseBuildingType) -> Unit,
    onUpgradeSlot: (Int) -> Unit,
    onRepairSlot: (Int) -> Unit,
    onRepairAll: () -> Unit,
    onSellSlot: (Int) -> Unit,
    onClose: () -> Unit,
) {
    @Suppress("UNUSED_VARIABLE")
    val sync = stateVersion
    val base = simulation?.base
    var tab by remember { mutableIntStateOf(0) } // 0=Build, 1=Manage 12 Slots

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(BBaseTop, BBaseBot)))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "СТРОИТЕЛЬНЫЙ ДВОР · БАЗА",
                    color = BBaseGoldBright,
                    fontFamily = font,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (base != null) {
                    val powerCol = if (base.lowPower) BBaseCrimson else BBaseCyan
                    val powerTxt = if (base.lowPower) {
                        "МАЛО ЭНЕРГИИ! ${base.powerProduced}/${base.powerUsed}"
                    } else {
                        "ЭНЕРГИЯ: ${base.powerProduced}/${base.powerUsed}"
                    }
                    Text(
                        text = "РУДА: $${base.ore} · $powerTxt",
                        color = powerCol,
                        fontFamily = font,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            Surface(
                color = BBaseGold,
                shape = RoundedCornerShape(9.dp),
                modifier = Modifier.clickable { onClose() },
            ) {
                Text(
                    text = "В БОЙ",
                    color = BBaseObsidian,
                    fontFamily = font,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 11.sp,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                )
            }
        }

        if (base == null) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("База доступна во время вылазки", color = BBaseSub, fontFamily = font)
            }
            return@Column
        }

        // Construction Yard HQ Status + 1-Tap Repair All
        val hq = base.hq
        val hqFrac = (hq.health / max(1f, hq.maxHealth)).coerceIn(0f, 1f)
        val hqUpgCost = hq.upgradeCost()
        val anyDamaged = hq.repairCost() > 0 || base.slots.any { (it.building?.repairCost() ?: 0) > 0 }
        Surface(
            color = BBaseCard,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, if (hqFrac < 0.4f) BBaseCrimson else BBaseGold),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "ШТАБ (Ур.${hq.level}/3) · HP ${hq.health.toInt()}/${hq.maxHealth.toInt()}",
                        color = BBaseMain,
                        fontFamily = font,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 12.sp,
                    )
                    Text(
                        text = "Харвестеры: ${base.harvesters.size}",
                        color = BBaseGoldBright,
                        fontFamily = font,
                        fontWeight = FontWeight.Bold,
                        fontSize = 10.sp,
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(BBaseObsidian)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(hqFrac)
                            .height(6.dp)
                            .background(if (hqFrac > 0.35f) BBaseEmerald else BBaseCrimson)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = { onUpgradeSlot(-1) },
                        enabled = hq.level < 3 && base.ore >= hqUpgCost,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = BBaseCyan,
                            contentColor = BBaseObsidian,
                            disabledContainerColor = BBaseDisabledBg,
                            disabledContentColor = BBaseSub,
                        ),
                        shape = RoundedCornerShape(9.dp),
                        contentPadding = PaddingValues(vertical = 6.dp, horizontal = 8.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(
                            text = if (hq.level >= 3) "ШТАБ MAX" else "УЛУЧШИТЬ · $$hqUpgCost",
                            fontFamily = font,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 10.sp,
                        )
                    }
                    Button(
                        onClick = onRepairAll,
                        enabled = anyDamaged && base.ore >= 5,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = BBaseEmerald,
                            contentColor = BBaseObsidian,
                            disabledContainerColor = BBaseDisabledBg,
                            disabledContentColor = BBaseSub,
                        ),
                        shape = RoundedCornerShape(9.dp),
                        contentPadding = PaddingValues(vertical = 6.dp, horizontal = 8.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(
                            text = if (anyDamaged) "ПОЧИНИТЬ ВСЁ" else "БАЗА ЦЕЛА",
                            fontFamily = font,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 10.sp,
                        )
                    }
                }
            }
        }

        val freeInner = base.slots.count { it.isInner && it.building == null }
        val freeOuter = base.slots.count { !it.isInner && it.building == null }
        val builtCount = base.slots.count { it.building != null }

        // Tabs: Construction vs 12-Slot Base Control
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            BaseTabButton("СТРОИТЬ (Тыл $freeInner · Обор. $freeOuter)", tab == 0, font, Modifier.weight(1.2f)) { tab = 0 }
            BaseTabButton("СЛОТЫ БАЗЫ ($builtCount/12)", tab == 1, font, Modifier.weight(0.95f)) { tab = 1 }
        }

        if (tab == 0) {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 16.dp),
                modifier = Modifier.weight(1f),
            ) {
                item {
                    Text(
                        text = "ТЫЛ И ЭНЕРГЕТИКА (СВОБОДНО МЕСТ: $freeInner / 4)",
                        color = BBaseCyan,
                        fontFamily = font,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 10.sp,
                    )
                }
                items(BaseBuildingType.buildableInner, key = { it.id }) { type ->
                    BuildCatalogCard(type, base.ore, freeInner > 0, font) { onQuickBuild(type) }
                }
                item {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "ОБОРОНА ПЕРИМЕТРА (СВОБОДНО МЕСТ: $freeOuter / 8)",
                        color = BBaseGoldBright,
                        fontFamily = font,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 10.sp,
                    )
                }
                items(BaseBuildingType.buildableOuter, key = { it.id }) { type ->
                    BuildCatalogCard(type, base.ore, freeOuter > 0, font) { onQuickBuild(type) }
                }
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 16.dp),
                modifier = Modifier.weight(1f),
            ) {
                items(base.slots, key = { it.index }) { slot ->
                    val b = slot.building
                    Surface(
                        color = BBaseCard,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(
                            1.dp,
                            if (b != null) parseUiHex(b.type.accentHex, BBaseCyan) else BBaseBorder,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = if (b != null) "${slot.label} · ${b.type.title} (Ур.${b.level})" else "${slot.label} · ПУСТОЙ СЛОТ",
                                    color = if (b != null) BBaseMain else BBaseSub,
                                    fontFamily = font,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                if (b != null) {
                                    Text(
                                        text = "HP ${b.health.toInt()}/${b.maxHealth.toInt()}",
                                        color = if (b.health < b.maxHealth * 0.45f) BBaseCrimson else BBaseEmerald,
                                        fontFamily = font,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 10.sp,
                                    )
                                }
                            }
                            if (b != null) {
                                val upg = b.upgradeCost()
                                val rep = b.repairCost()
                                val sell = b.sellRefund()
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Button(
                                        onClick = { onUpgradeSlot(slot.index) },
                                        enabled = b.level < 3 && base.ore >= upg,
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = BBaseGold,
                                            contentColor = BBaseObsidian,
                                            disabledContainerColor = BBaseDisabledBg,
                                            disabledContentColor = BBaseSub,
                                        ),
                                        shape = RoundedCornerShape(8.dp),
                                        contentPadding = PaddingValues(vertical = 5.dp, horizontal = 6.dp),
                                        modifier = Modifier.weight(1.1f),
                                    ) {
                                        Text(
                                            text = if (b.level >= 3) "MAX" else "УЛУЧШ. $$upg",
                                            fontFamily = font,
                                            fontWeight = FontWeight.ExtraBold,
                                            fontSize = 10.sp,
                                        )
                                    }
                                    if (rep > 0) {
                                        Button(
                                            onClick = { onRepairSlot(slot.index) },
                                            enabled = base.ore >= rep,
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = BBaseEmerald,
                                                contentColor = BBaseObsidian,
                                                disabledContainerColor = BBaseDisabledBg,
                                                disabledContentColor = BBaseSub,
                                            ),
                                            shape = RoundedCornerShape(8.dp),
                                            contentPadding = PaddingValues(vertical = 5.dp, horizontal = 6.dp),
                                            modifier = Modifier.weight(0.95f),
                                        ) {
                                            Text("ЧИН. $$rep", fontFamily = font, fontWeight = FontWeight.ExtraBold, fontSize = 10.sp)
                                        }
                                    }
                                    OutlinedButton(
                                        onClick = { onSellSlot(slot.index) },
                                        border = BorderStroke(1.dp, BBaseCrimson.copy(alpha = 0.7f)),
                                        shape = RoundedCornerShape(8.dp),
                                        contentPadding = PaddingValues(vertical = 5.dp, horizontal = 6.dp),
                                        modifier = Modifier.weight(0.95f),
                                    ) {
                                        Text("ПРОД. +$$sell", color = BBaseCrimson, fontFamily = font, fontWeight = FontWeight.Bold, fontSize = 10.sp)
                                    }
                                }
                            } else {
                                Text(
                                    text = if (slot.isInner) "Площадка для Энергии / Завода / Ремонта / Радара" else "Оборонительная точка для ДОТ / Теслы / Призмы / Стены",
                                    color = BBaseSub,
                                    fontFamily = font,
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

@Composable
private fun BuildCatalogCard(
    type: BaseBuildingType,
    currentOre: Int,
    hasFreeSlot: Boolean,
    font: FontFamily,
    onBuild: () -> Unit,
) {
    val accent = parseUiHex(type.accentHex, BBaseCyan)
    val canBuild = hasFreeSlot && currentOre >= type.cost
    val pwrStr = if (type.powerDelta >= 0) "+${type.powerDelta} ЭН." else "${type.powerDelta} ЭН."
    Surface(
        color = BBaseCard,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, if (canBuild) accent.copy(alpha = 0.85f) else BBaseBorder),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 11.dp, vertical = 9.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = type.title,
                        color = BBaseMain,
                        fontFamily = font,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = pwrStr,
                        color = if (type.powerDelta >= 0) BBaseEmerald else BBaseGoldBright,
                        fontFamily = font,
                        fontWeight = FontWeight.Bold,
                        fontSize = 10.sp,
                    )
                }
                Text(
                    text = type.description,
                    color = BBaseSub,
                    fontFamily = font,
                    fontSize = 10.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            Button(
                onClick = onBuild,
                enabled = canBuild,
                colors = ButtonDefaults.buttonColors(
                    containerColor = accent,
                    contentColor = BBaseObsidian,
                    disabledContainerColor = BBaseDisabledBg,
                    disabledContentColor = BBaseSub,
                ),
                shape = RoundedCornerShape(9.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
            ) {
                Text(
                    text = if (!hasFreeSlot) "НЕТ МЕСТ" else "СТРОИТЬ · $${type.cost}",
                    fontFamily = font,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 10.sp,
                )
            }
        }
    }
}

@Composable
private fun BaseTabButton(label: String, active: Boolean, font: FontFamily, modifier: Modifier, onClick: () -> Unit) {
    Surface(
        color = if (active) BBaseGold else BBaseCard,
        shape = RoundedCornerShape(9.dp),
        border = BorderStroke(1.dp, if (active) BBaseGoldBright else BBaseBorder),
        modifier = modifier.clickable { onClick() },
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 8.dp, horizontal = 6.dp)) {
            Text(
                text = label,
                color = if (active) BBaseObsidian else BBaseMain,
                fontFamily = font,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 10.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
