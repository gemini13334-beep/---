package com.onemore.arcade.filament.core

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

enum class BaseBuildingType(
    val id: Int,
    val title: String,
    val shortTitle: String,
    val model: String,
    val isInner: Boolean,
    val cost: Int,
    val powerDelta: Int, // >0 produces power, <0 consumes power
    val baseHp: Float,
    val range: Float,
    val baseDamage: Float,
    val baseCooldown: Float,
    val accentHex: String,
    val description: String,
) {
    CONYARD(
        0, "Строительный двор", "Штаб", "bld_conyard", true,
        0, 15, 1200f, 0f, 0f, 0f, "#38BDF8",
        "Главный штаб базы. Улучшение повышает прочность, энерговыход и доход руды.",
    ),
    POWER(
        1, "Электростанция", "Энергия", "bld_power", true,
        50, 50, 260f, 0f, 0f, 0f, "#22D3EE",
        "Вырабатывает +50/+80/+120 энергии для турелей, Теслы, Призм и Радара.",
    ),
    REFINERY(
        2, "Завод руды", "Завод", "bld_refinery", true,
        110, -20, 340f, 0f, 0f, 0f, "#F59E0B",
        "Выпускает 3D Харвестер, который возит золотую руду (+$55/$80/$110 за рейс).",
    ),
    REPAIR(
        3, "Ремонтный док", "Ремонт", "bld_repair", true,
        95, -15, 300f, 18.0f, 0f, 0f, "#34D399",
        "Автоматически чинит здания базы и лечит героя рядом со штабом.",
    ),
    RADAR(
        4, "Радар / Супероружие", "Радар", "bld_radar", true,
        140, -30, 280f, 0f, 0f, 0f, "#F43F5E",
        "Усиливает турели (+20% дальности) и заряжает «Орбитальный удар»!",
    ),
    PILLBOX(
        5, "ДОТ-турель", "ДОТ", "bld_pillbox", false,
        75, -10, 240f, 11.5f, 1.25f, 0.52f, "#FACC15",
        "Скорострельный спаренный пулемёт против быстрых волн врагов.",
    ),
    TESLA(
        6, "Катушка Тесла", "Тесла", "bld_tesla", false,
        130, -25, 300f, 13.0f, 3.6f, 1.45f, "#38BDF8",
        "Культовая башня: бьёт цепной молнией сразу по 3 врагам!",
    ),
    PRISM(
        7, "Призма-башня", "Призма", "bld_prism", false,
        170, -30, 270f, 15.5f, 4.2f, 1.70f, "#FFF3B0",
        "Дальнобойный фотонный луч: +35% урона за каждую соседнюю Призму!",
    ),
    WALL(
        8, "Энерго-барьер", "Стена", "bld_wall", false,
        45, -5, 480f, 2.8f, 1.8f, 0.50f, "#60A5FA",
        "Тяжёлая защитная стена: тормозит рейдеров и бьёт током вблизи.",
    );

    companion object {
        val buildableInner = listOf(POWER, REFINERY, REPAIR, RADAR)
        val buildableOuter = listOf(PILLBOX, TESLA, PRISM, WALL)
        val allBuildable = listOf(POWER, PILLBOX, REFINERY, TESLA, PRISM, REPAIR, WALL, RADAR)
        fun byId(id: Int): BaseBuildingType = entries.firstOrNull { it.id == id } ?: PILLBOX
    }
}

class BaseBuilding(
    val type: BaseBuildingType,
    val position: Vec2,
    var yaw: Float,
    var level: Int = 1,
    val isHq: Boolean = false,
) {
    var health: Float = maxHpFor(type, level)
    var maxHealth: Float = health
    var cooldown: Float = 0.2f
    var fireAnimTimer: Float = 0f
    var hitFlash: Float = 0f
    var totalInvested: Int = type.cost

    val isAlive: Boolean get() = health > 0f

    fun powerDelta(): Int = when (type) {
        BaseBuildingType.CONYARD -> 15 + (level - 1) * 15
        BaseBuildingType.POWER -> when (level) {
            1 -> 50
            2 -> 80
            else -> 120
        }
        else -> type.powerDelta
    }

    fun upgradeCost(): Int {
        if (level >= 3) return 0
        val base = if (isHq) 140 else type.cost
        return if (level == 1) (base * 0.75f).toInt() else (base * 1.20f).toInt()
    }

    fun repairCost(): Int {
        val missing = (maxHealth - health).coerceAtLeast(0f)
        if (missing < 2f) return 0
        val base = if (isHq) 140 else type.cost
        val frac = (missing / max(1f, maxHealth)).coerceIn(0f, 1f)
        return max(5, (base * 0.30f * frac).toInt())
    }

    fun sellRefund(): Int = if (isHq) 0 else (totalInvested * 0.60f).toInt()

    fun applyUpgrade() {
        val prevMax = maxHealth
        level = min(3, level + 1)
        maxHealth = maxHpFor(type, level)
        health = min(maxHealth, health + (maxHealth - prevMax) + maxHealth * 0.25f)
    }

    fun damageAmount(): Float = when (level) {
        1 -> type.baseDamage
        2 -> type.baseDamage * 1.55f
        else -> type.baseDamage * 2.25f
    }

    fun fireInterval(): Float = when (level) {
        1 -> type.baseCooldown
        2 -> type.baseCooldown * 0.84f
        else -> type.baseCooldown * 0.70f
    }

    companion object {
        fun maxHpFor(type: BaseBuildingType, level: Int): Float = when (level) {
            1 -> type.baseHp
            2 -> type.baseHp * 1.55f
            else -> type.baseHp * 2.25f
        }
    }
}

class BaseSlot(
    val index: Int,
    val isInner: Boolean,
    val label: String,
    val position: Vec2,
    val defaultYaw: Float,
) {
    var building: BaseBuilding? = null
}

enum class HarvesterState {
    TO_ORE, MINING, TO_REFINERY, UNLOADING
}

class OreHarvester(
    val id: Int,
    val refinerySlotIndex: Int,
    var position: Vec2,
    var heading: Vec2 = Vec2.UnitY,
) {
    var state: HarvesterState = HarvesterState.TO_ORE
    var stateTimer: Float = 0f
    var targetOreIndex: Int = 0
    var cargo: Int = 0
}

class BaseSystem(
    private val arena: ArenaLayout?,
    private val bounds: Float,
) {
    val hq = BaseBuilding(BaseBuildingType.CONYARD, Vec2.Zero, 0f, level = 1, isHq = true)
    val slots: List<BaseSlot>
    val oreNodes: List<Vec2>
    val harvesters = mutableListOf<OreHarvester>()

    var ore: Int = 160
    var powerProduced: Int = 15
    var powerUsed: Int = 0
    val lowPower: Boolean get() = powerUsed > powerProduced

    var superweaponCharge: Float = 0f // 0..1
    val hasRadar: Boolean get() = slots.any { it.building?.type == BaseBuildingType.RADAR && it.building?.isAlive == true }
    val superweaponReady: Boolean get() = hasRadar && superweaponCharge >= 1f && !lowPower

    var baseUnderAttackTimer: Float = 0f
    var assaultWaveTimer: Float = 42f
    var assaultActiveTimer: Float = 0f
    private var oreIncomeAccum: Float = 0f
    private var nextHarvesterId: Int = 1
    private var lastAlertCooldown: Float = 0f

    init {
        val list = ArrayList<BaseSlot>(12)
        // 4 Cardinal Inner Support Pads at r = 5.5m (verified >= 3.0m clear on ALL 5 maps!)
        val innerCoords = arrayOf(
            Triple("Внутр. С", Vec2(0f, -5.5f), 0f),
            Triple("Внутр. В", Vec2(5.5f, 0f), (PI * 0.5).toFloat()),
            Triple("Внутр. Ю", Vec2(0f, 5.5f), PI.toFloat()),
            Triple("Внутр. З", Vec2(-5.5f, 0f), (-PI * 0.5).toFloat()),
        )
        innerCoords.forEachIndexed { idx, (lbl, pos, yaw) ->
            val p = arena?.findFree(pos, 1.5f, 14f) ?: pos
            list.add(BaseSlot(idx, true, lbl, p, yaw))
        }

        // 8 Outer Defense Perimeter Pads at r = 11.2m (22.5° rotated octagon dodging 45° map obstacles!)
        val outerLabels = arrayOf("Обор. СЗ", "Обор. СВ", "Обор. ВС", "Обор. ВЮ", "Обор. ЮВ", "Обор. ЮЗ", "Обор. ЗЮ", "Обор. ЗС")
        val resolved = ArrayList<Vec2>(12)
        for (s in list) resolved.add(s.position)
        for (k in 0 until 8) {
            val ang = (-PI * 0.5 - PI / 8.0 + k * (PI / 4.0)).toFloat()
            val raw = Vec2(cos(ang) * 11.2f, sin(ang) * 11.2f)
            var p = arena?.findFree(raw, 1.75f, 16f) ?: raw
            // Avoid stacking on an existing pad if nudged
            if (resolved.any { Vec2.distanceSquared(it, p) < 11.0f }) {
                p = Vec2(cos(ang) * 12.2f, sin(ang) * 12.2f)
            }
            resolved.add(p)
            val outwardYaw = atan2(p.x, p.y)
            list.add(BaseSlot(4 + k, false, outerLabels[k], p, outwardYaw))
        }
        slots = list

        // 3 Golden Ore Crystal Fields at r ~ 21m
        val oreRaw = listOf(Vec2(0f, -21.0f), Vec2(-18.2f, 10.5f), Vec2(18.2f, 10.5f))
        oreNodes = oreRaw.map { p -> arena?.findFree(p, 2.0f, 30f) ?: p }

        recalcPower()
    }

    fun recalcPower() {
        var prod = if (hq.isAlive) hq.powerDelta() else 0
        var used = 0
        for (s in slots) {
            val b = s.building ?: continue
            if (!b.isAlive) continue
            val d = b.powerDelta()
            if (d >= 0) prod += d else used += -d
        }
        powerProduced = prod
        powerUsed = used
    }

    fun earnOre(amount: Int) {
        if (amount > 0) ore = min(99999, ore + amount)
    }

    fun buildingAtSlot(slotIdx: Int): BaseBuilding? =
        if (slotIdx == -1) hq else slots.getOrNull(slotIdx)?.building

    fun buildOnSlot(slotIdx: Int, type: BaseBuildingType): Boolean {
        val slot = slots.getOrNull(slotIdx) ?: return false
        if (slot.building != null || slot.isInner != type.isInner) return false
        if (ore < type.cost) return false
        ore -= type.cost
        val b = BaseBuilding(type, slot.position, slot.defaultYaw, level = 1)
        slot.building = b
        recalcPower()
        if (type == BaseBuildingType.REFINERY) {
            spawnHarvesterFor(slot)
        }
        return true
    }

    fun quickBuild(type: BaseBuildingType, preferDirFrom: Vec2? = null): Int {
        if (ore < type.cost) return -1
        val candidates = slots.filter { it.isInner == type.isInner && it.building == null }
        if (candidates.isEmpty()) return -1
        val chosen = if (preferDirFrom != null) {
            candidates.minByOrNull { Vec2.distanceSquared(it.position, preferDirFrom) }
        } else {
            candidates.firstOrNull()
        } ?: return -1
        return if (buildOnSlot(chosen.index, type)) chosen.index else -1
    }

    fun upgradeSlot(slotIdx: Int): Boolean {
        val b = buildingAtSlot(slotIdx) ?: return false
        if (!b.isAlive || b.level >= 3) return false
        val cost = b.upgradeCost()
        if (ore < cost) return false
        ore -= cost
        b.totalInvested += cost
        b.applyUpgrade()
        recalcPower()
        return true
    }

    fun repairSlot(slotIdx: Int): Boolean {
        val b = buildingAtSlot(slotIdx) ?: return false
        if (!b.isAlive) return false
        val cost = b.repairCost()
        if (cost <= 0 || ore < cost) return false
        ore -= cost
        b.health = b.maxHealth
        return true
    }

    fun repairAll(): Int {
        var repaired = 0
        if (repairSlot(-1)) repaired++
        for (s in slots) {
            if (s.building != null && repairSlot(s.index)) repaired++
        }
        return repaired
    }

    fun sellSlot(slotIdx: Int): Boolean {
        val slot = slots.getOrNull(slotIdx) ?: return false
        val b = slot.building ?: return false
        ore += b.sellRefund()
        slot.building = null
        harvesters.removeAll { it.refinerySlotIndex == slotIdx }
        recalcPower()
        return true
    }

    private fun spawnHarvesterFor(refinerySlot: BaseSlot) {
        val h = OreHarvester(
            id = nextHarvesterId++,
            refinerySlotIndex = refinerySlot.index,
            position = refinerySlot.position + Vec2(0f, 1.4f),
        )
        h.targetOreIndex = oreNodes.indices.minByOrNull {
            Vec2.distanceSquared(oreNodes[it], refinerySlot.position)
        } ?: 0
        harvesters.add(h)
    }

    fun nearestAliveStructure(pos: Vec2): BaseBuilding? {
        var best: BaseBuilding? = if (hq.isAlive) hq else null
        var bestD2 = if (best != null) Vec2.distanceSquared(pos, best.position) else Float.MAX_VALUE
        for (s in slots) {
            val b = s.building ?: continue
            if (!b.isAlive) continue
            val d2 = Vec2.distanceSquared(pos, b.position)
            if (d2 < bestD2) {
                bestD2 = d2
                best = b
            }
        }
        return best
    }

    fun damageStructure(b: BaseBuilding, amount: Float, onAlert: () -> Unit, onDestroyed: (BaseBuilding) -> Unit) {
        if (!b.isAlive || amount <= 0f) return
        b.health = max(0f, b.health - amount)
        b.hitFlash = 0.20f
        baseUnderAttackTimer = 3.0f
        if (lastAlertCooldown <= 0f) {
            lastAlertCooldown = 6.0f
            onAlert()
        }
        if (b.health <= 0f) {
            if (!b.isHq) {
                val slot = slots.firstOrNull { it.building === b }
                if (slot != null) {
                    slot.building = null
                    harvesters.removeAll { it.refinerySlotIndex == slot.index }
                }
            }
            recalcPower()
            onDestroyed(b)
        }
    }

    fun wallSlowFactor(pos: Vec2): Float {
        for (s in slots) {
            val b = s.building ?: continue
            if (b.isAlive && b.type == BaseBuildingType.WALL && Vec2.distanceSquared(pos, b.position) <= 7.8f) {
                return 0.65f
            }
        }
        return 1.0f
    }

    fun fireSuperweapon(
        targetPos: Vec2,
        enemies: MutableList<Actor>,
        onBeam: (from: Vec2, fromY: Float, to: Vec2, hex: String, thick: Float) -> Unit,
        onRing: (at: Vec2, radius: Float, r: Float, g: Float, b: Float) -> Unit,
        onHitEnemy: (Actor, Float) -> Unit,
    ): Boolean {
        if (!superweaponReady) return false
        val maxRadarLv = slots.mapNotNull { it.building }.filter { it.type == BaseBuildingType.RADAR && it.isAlive }.maxOfOrNull { it.level } ?: 1
        superweaponCharge = 0f
        val radius = 11.5f
        val baseDmg = when (maxRadarLv) {
            1 -> 24f
            2 -> 36f
            else -> 52f
        }
        // 5 Orbital Sky-Beams hammering the target zone!
        onRing(targetPos, 6.2f, 0.25f, 0.88f, 1.0f)
        for (k in 0 until 5) {
            val ang = k * (PI * 2.0 / 5.0).toFloat()
            val rad = if (k == 0) 0f else 4.2f
            val pt = Vec2(targetPos.x + cos(ang) * rad, targetPos.y + sin(ang) * rad)
            onBeam(pt, 22f, pt, "#38BDF8", 2.4f)
            if (k > 0) onRing(pt, 3.6f, 0.96f, 0.35f, 0.55f)
        }
        for (i in enemies.lastIndex downTo 0) {
            if (i >= enemies.size) continue
            val e = enemies[i]
            val d = Vec2.distance(e.position, targetPos)
            if (d <= radius) {
                val falloff = (1f - (d / radius) * 0.4f).coerceIn(0.6f, 1f)
                onHitEnemy(e, baseDmg * falloff)
            }
        }
        return true
    }

    fun step(
        dt: Float,
        enemies: MutableList<Actor>,
        heroPos: Vec2,
        heroLoadout: RunLoadout,
        onBeam: (from: Vec2, fromY: Float, to: Vec2, hex: String, thick: Float) -> Unit,
        onRing: (at: Vec2, radius: Float, r: Float, g: Float, b: Float) -> Unit,
        onHitEnemy: (Actor, Float) -> Unit,
        onOreDeposited: (Int) -> Unit,
    ) {
        if (baseUnderAttackTimer > 0f) baseUnderAttackTimer = max(0f, baseUnderAttackTimer - dt)
        if (lastAlertCooldown > 0f) lastAlertCooldown = max(0f, lastAlertCooldown - dt)

        // Periodic Base Assault waves every 45s
        assaultWaveTimer -= dt
        if (assaultWaveTimer <= 0f) {
            assaultWaveTimer = 45f
            assaultActiveTimer = 14f
        }
        if (assaultActiveTimer > 0f) assaultActiveTimer = max(0f, assaultActiveTimer - dt)

        // HQ passive ore income + self-regen
        if (hq.isAlive) {
            if (hq.hitFlash > 0f) hq.hitFlash = max(0f, hq.hitFlash - dt)
            hq.health = min(hq.maxHealth, hq.health + (1.5f + hq.level * 0.6f) * dt)
            oreIncomeAccum += (3.0f + (hq.level - 1) * 2.2f) * dt
            if (oreIncomeAccum >= 1f) {
                val whole = oreIncomeAccum.toInt()
                oreIncomeAccum -= whole
                earnOre(whole)
            }
            // Hero passive heal near HQ
            if (Vec2.distanceSquared(heroPos, hq.position) <= 36f) {
                heroLoadout.health = min(heroLoadout.stats.health, heroLoadout.health + 2.5f * dt)
            }
        }

        // Radar Superweapon charging + global range boost
        val radarLevel = slots.mapNotNull { it.building }
            .filter { it.type == BaseBuildingType.RADAR && it.isAlive }
            .maxOfOrNull { it.level } ?: 0
        if (radarLevel > 0 && !lowPower && superweaponCharge < 1f) {
            val chargeDur = when (radarLevel) {
                1 -> 45f
                2 -> 38f
                else -> 30f
            }
            superweaponCharge = min(1f, superweaponCharge + dt / chargeDur)
        }
        val rangeMult = if (radarLevel > 0 && !lowPower) 1.20f else 1.0f
        val powerRateMult = if (lowPower) 1.80f else 1.0f

        // Pre-collect online Prism Towers for Red Alert 2 Prism-Link refraction!
        val onlinePrisms = slots.mapNotNull { it.building }
            .filter { it.isAlive && it.type == BaseBuildingType.PRISM }

        // Step every built base structure
        for (slot in slots) {
            val b = slot.building ?: continue
            if (!b.isAlive) continue
            if (b.hitFlash > 0f) b.hitFlash = max(0f, b.hitFlash - dt)
            if (b.fireAnimTimer > 0f) b.fireAnimTimer = max(0f, b.fireAnimTimer - dt)

            when (b.type) {
                BaseBuildingType.REPAIR -> {
                    val repairRate = (if (lowPower) 0.55f else 1.0f) * when (b.level) {
                        1 -> 12f
                        2 -> 22f
                        else -> 36f
                    }
                    if (hq.isAlive && hq.health < hq.maxHealth) {
                        hq.health = min(hq.maxHealth, hq.health + repairRate * dt)
                    }
                    for (other in slots) {
                        val ob = other.building ?: continue
                        if (ob.isAlive && ob.health < ob.maxHealth && Vec2.distanceSquared(b.position, ob.position) <= 324f) {
                            ob.health = min(ob.maxHealth, ob.health + repairRate * dt)
                        }
                    }
                    if (Vec2.distanceSquared(heroPos, b.position) <= 64f) {
                        val heal = when (b.level) { 1 -> 4.5f; 2 -> 7.5f; else -> 11.5f }
                        heroLoadout.health = min(heroLoadout.stats.health, heroLoadout.health + heal * dt)
                    }
                }

                BaseBuildingType.PILLBOX, BaseBuildingType.TESLA, BaseBuildingType.PRISM, BaseBuildingType.WALL -> {
                    b.cooldown -= dt
                    if (b.cooldown > 0f) continue
                    val effRange = b.type.range * (if (b.type == BaseBuildingType.WALL) 1f else rangeMult)
                    val effRangeSq = effRange * effRange
                    var nearest: Actor? = null
                    var bestD2 = effRangeSq
                    for (e in enemies) {
                        if (e.health <= 0f) continue
                        val d2 = Vec2.distanceSquared(b.position, e.position)
                        if (d2 < bestD2) {
                            bestD2 = d2
                            nearest = e
                        }
                    }
                    if (nearest == null) continue
                    b.cooldown = b.fireInterval() * powerRateMult
                    b.fireAnimTimer = 0.28f
                    val dx = nearest.position.x - b.position.x
                    val dz = nearest.position.y - b.position.y
                    if (b.type != BaseBuildingType.WALL && dx * dx + dz * dz > 0.01f) {
                        b.yaw = atan2(dx, dz)
                    }
                    val dmg = b.damageAmount()
                    when (b.type) {
                        BaseBuildingType.PILLBOX -> {
                            onBeam(b.position, 1.35f, nearest.position, "#FACC15", 0.95f)
                            onHitEnemy(nearest, dmg)
                        }
                        BaseBuildingType.WALL -> {
                            onBeam(b.position, 1.05f, nearest.position, "#60A5FA", 0.85f)
                            onHitEnemy(nearest, dmg)
                        }
                        BaseBuildingType.TESLA -> {
                            // Chain Lightning across up to 3 targets!
                            val firstTgt: Actor = nearest
                            onBeam(b.position, 2.75f, firstTgt.position, "#38BDF8", 1.55f)
                            onHitEnemy(firstTgt, dmg)
                            var prev: Actor = firstTgt
                            var chainMult = 0.70f
                            val hitSet = HashSet<Int>(4).apply { add(firstTgt.id) }
                            repeat(2) {
                                var nextTgt: Actor? = null
                                var nd2 = 30.25f // 5.5m chain jump
                                for (cand in enemies) {
                                    if (cand.health <= 0f || hitSet.contains(cand.id)) continue
                                    val d2 = Vec2.distanceSquared(prev.position, cand.position)
                                    if (d2 < nd2) { nd2 = d2; nextTgt = cand }
                                }
                                if (nextTgt != null) {
                                    hitSet.add(nextTgt.id)
                                    onBeam(prev.position, 1.0f, nextTgt.position, "#7DD3FC", 1.20f)
                                    onHitEnemy(nextTgt, dmg * chainMult)
                                    prev = nextTgt
                                    chainMult = 0.50f
                                }
                            }
                        }
                        BaseBuildingType.PRISM -> {
                            // Iconic Red Alert 2 Prism Tower Refraction Link!
                            val linkBonus = if (lowPower) 0.15f else 0.35f
                            var links = 0
                            for (p in onlinePrisms) {
                                if (p === b || links >= 4) continue
                                if (Vec2.distanceSquared(b.position, p.position) <= 256f) { // 16m link
                                    links++
                                    onBeam(p.position, 2.95f, b.position, "#FDE047", 1.05f)
                                }
                            }
                            val finalDmg = dmg * (1f + links * linkBonus)
                            onBeam(b.position, 2.95f, nearest.position, "#FFF7CC", 1.65f + links * 0.22f)
                            onRing(nearest.position, 1.9f, 1.0f, 0.92f, 0.50f)
                            val tgtPos = nearest.position
                            onHitEnemy(nearest, finalDmg)
                            // Thermal splash
                            for (i in enemies.lastIndex downTo 0) {
                                if (i >= enemies.size) continue
                                val e = enemies[i]
                                if (e != nearest && Vec2.distanceSquared(e.position, tgtPos) <= 3.6f) {
                                    onHitEnemy(e, finalDmg * 0.45f)
                                }
                            }
                        }
                        else -> {}
                    }
                }
                else -> {}
            }
        }

        // Step automated 3D Ore Harvesters!
        for (h in harvesters) {
            val refSlot = slots.getOrNull(h.refinerySlotIndex)
            val refBld = refSlot?.building ?: continue
            if (!refBld.isAlive || refBld.type != BaseBuildingType.REFINERY) continue
            val orePos = oreNodes.getOrElse(h.targetOreIndex) { oreNodes.first() }
            val dockPos = refBld.position + Vec2(0f, 1.6f)
            when (h.state) {
                HarvesterState.TO_ORE -> {
                    val off = orePos - h.position
                    val d = off.length()
                    if (d <= 1.6f) {
                        h.state = HarvesterState.MINING
                        h.stateTimer = 2.0f
                    } else {
                        h.heading = off * (1f / d)
                        val stride = min(d, dt * 4.4f)
                        h.position = if (arena == null) h.position + h.heading * stride else arena.steer(h.position, orePos, stride, 0.55f)
                    }
                }
                HarvesterState.MINING -> {
                    h.stateTimer -= dt
                    if (h.stateTimer <= 0f) {
                        h.cargo = when (refBld.level) { 1 -> 55; 2 -> 80; else -> 110 }
                        h.state = HarvesterState.TO_REFINERY
                    }
                }
                HarvesterState.TO_REFINERY -> {
                    val off = dockPos - h.position
                    val d = off.length()
                    if (d <= 1.5f) {
                        h.state = HarvesterState.UNLOADING
                        h.stateTimer = 0.7f
                    } else {
                        h.heading = off * (1f / d)
                        val stride = min(d, dt * 4.4f)
                        h.position = if (arena == null) h.position + h.heading * stride else arena.steer(h.position, dockPos, stride, 0.55f)
                    }
                }
                HarvesterState.UNLOADING -> {
                    h.stateTimer -= dt
                    if (h.stateTimer <= 0f) {
                        val dep = h.cargo
                        h.cargo = 0
                        if (dep > 0) {
                            earnOre(dep)
                            onOreDeposited(dep)
                        }
                        h.targetOreIndex = (h.targetOreIndex + 1) % oreNodes.size
                        h.state = HarvesterState.TO_ORE
                    }
                }
            }
        }
    }
}
