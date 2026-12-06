package com.onemore.arcade.filament.core

import java.util.Random
import kotlin.math.max
import kotlin.math.min

enum class WeaponRarity(
    val id: Int,
    val label: String,
    val hex: String,
    val maxLevel: Int,
    val dupParts: Int,
    val dupCredits: Int,
) {
    COMMON(0, "Обычное", "#94A3B8", 10, 18, 35),
    RARE(1, "Редкое", "#38BDF8", 12, 35, 70),
    EPIC(2, "Эпическое", "#A855F7", 15, 75, 140),
    LEGENDARY(3, "Легендарное", "#F59E0B", 18, 150, 280),
    MYTHIC(4, "Мифическое", "#F43F5E", 20, 320, 550);

    companion object {
        fun byId(id: Int): WeaponRarity = entries.firstOrNull { it.id == id } ?: COMMON
    }
}

data class WeaponSpec(
    val id: Int,
    val name: String,
    val category: String,
    val model: String,
    val rarity: WeaponRarity,
    val description: String,
    val beamColor: String,
    val beamThickness: Float,
    val baseDamage: Float,
    val fireRateMult: Float,
    val rangeBonus: Float,
    val pellets: Int,
    val blastBonus: Int,
    val critChance: Float,
    val soundPitch: Float,
    val handScale: Float,
    val muzzleForward: Float,
) {
    fun damageAt(level: Int): Float {
        val lv = level.coerceIn(1, rarity.maxLevel)
        return baseDamage * (1f + (lv - 1) * 0.11f)
    }

    fun fireRateAt(level: Int): Float {
        val lv = level.coerceIn(1, rarity.maxLevel)
        return fireRateMult * (1f + (lv - 1) * 0.024f)
    }

    fun rangeAt(level: Int): Float {
        val lv = level.coerceIn(1, rarity.maxLevel)
        return rangeBonus + (lv - 1) * 0.16f
    }

    fun critAt(level: Int): Float {
        val lv = level.coerceIn(1, rarity.maxLevel)
        return (critChance + (lv - 1) * 0.008f).coerceAtMost(0.55f)
    }

    fun blastAt(level: Int): Int {
        val lv = level.coerceIn(1, rarity.maxLevel)
        return blastBonus + (lv / 5)
    }

    fun upgradeCredits(currentLevel: Int): Int {
        val lv = currentLevel.coerceIn(1, rarity.maxLevel)
        return 50 + rarity.id * 35 + (lv - 1) * (25 + rarity.id * 15)
    }

    fun upgradeParts(currentLevel: Int): Int {
        val lv = currentLevel.coerceIn(1, rarity.maxLevel)
        return 10 + rarity.id * 8 + (lv - 1) * (6 + rarity.id * 5)
    }
}

data class CaseSpec(
    val id: Int,
    val name: String,
    val subtitle: String,
    val model: String,
    val accentHex: String,
    val priceCredits: Int,
    val chances: FloatArray, // [COMMON, RARE, EPIC, LEGENDARY, MYTHIC] summing to 100f
)

data class CaseDropResult(
    val caseId: Int,
    val weapon: WeaponSpec,
    val isDuplicate: Boolean,
    val bonusParts: Int,
    val bonusCredits: Int,
    val usedFreeCase: Boolean,
    val pityTriggered: Boolean,
)

enum class BpRewardKind {
    CREDITS,
    PARTS,
    CASE,
    WEAPON,
    HUNTER_XP,
    POINTS,
}

data class BpTierSpec(
    val tier: Int,
    val title: String,
    val kind: BpRewardKind,
    val amount: Int,
    val extraKind: BpRewardKind? = null,
    val extraAmount: Int = 0,
    val highlight: Boolean = false,
)

data class BpMissionSpec(
    val id: Int,
    val title: String,
    val baseTarget: Int,
    val stepTarget: Int,
    val bpXp: Int,
    val bonusParts: Int,
    val bonusCredits: Int,
) {
    fun targetForStage(stage: Int): Int = baseTarget + stage.coerceAtLeast(0) * stepTarget
}

object ArsenalCatalog {
    const val STARTER_WEAPON_ID = 0
    const val PITY_EPIC_AT = 10
    const val PITY_LEGENDARY_AT = 25

    val weapons: List<WeaponSpec> = listOf(
        // COMMON (0..3)
        WeaponSpec(
            id = 0, name = "Импульс М1", category = "Пистолет", model = "wpn_00",
            rarity = WeaponRarity.COMMON,
            description = "Базовый тактический пистолет оперативника. Надёжен и точен на старте.",
            beamColor = "#38BDF8", beamThickness = 0.85f,
            baseDamage = 1.00f, fireRateMult = 1.00f, rangeBonus = 0.0f,
            pellets = 1, blastBonus = 0, critChance = 0.06f, soundPitch = 1.12f,
            handScale = 1.15f, muzzleForward = 0.34f,
        ),
        WeaponSpec(
            id = 1, name = "Вектор-9", category = "ПП", model = "wpn_01",
            rarity = WeaponRarity.COMMON,
            description = "Компактный скорострельный ПП с высокой плотностью огня.",
            beamColor = "#60A5FA", beamThickness = 0.78f,
            baseDamage = 0.90f, fireRateMult = 1.32f, rangeBonus = 0.2f,
            pellets = 1, blastBonus = 0, critChance = 0.08f, soundPitch = 1.28f,
            handScale = 1.12f, muzzleForward = 0.48f,
        ),
        WeaponSpec(
            id = 2, name = "Штурм К4", category = "Штурмовая", model = "wpn_02",
            rarity = WeaponRarity.COMMON,
            description = "Сбалансированная штурмовая винтовка с повышенной дальностью.",
            beamColor = "#FACC15", beamThickness = 0.95f,
            baseDamage = 1.14f, fireRateMult = 1.08f, rangeBonus = 0.8f,
            pellets = 1, blastBonus = 0, critChance = 0.09f, soundPitch = 0.96f,
            handScale = 1.10f, muzzleForward = 0.70f,
        ),
        WeaponSpec(
            id = 3, name = "Молот-8", category = "Дробовик", model = "wpn_03",
            rarity = WeaponRarity.COMMON,
            description = "Тяжёлый помповый дробовик: залп по 2 ближайшим целям с мощной отдачей.",
            beamColor = "#FB923C", beamThickness = 1.15f,
            baseDamage = 1.02f, fireRateMult = 0.82f, rangeBonus = -0.3f,
            pellets = 2, blastBonus = 1, critChance = 0.08f, soundPitch = 0.76f,
            handScale = 1.08f, muzzleForward = 0.72f,
        ),

        // RARE (4..6)
        WeaponSpec(
            id = 4, name = "Крио-Стрела", category = "Карабин", model = "wpn_04",
            rarity = WeaponRarity.RARE,
            description = "Криогенный карабин с высокой точностью, дальностью и шансом крита.",
            beamColor = "#22D3EE", beamThickness = 1.05f,
            baseDamage = 1.28f, fireRateMult = 1.14f, rangeBonus = 1.3f,
            pellets = 1, blastBonus = 1, critChance = 0.14f, soundPitch = 1.18f,
            handScale = 1.10f, muzzleForward = 0.68f,
        ),
        WeaponSpec(
            id = 5, name = "Беркут-7", category = "Снайперская", model = "wpn_05",
            rarity = WeaponRarity.RARE,
            description = "Дальнобойная марксманская винтовка с сокрушительным критическим уроном.",
            beamColor = "#38BDF8", beamThickness = 1.25f,
            baseDamage = 1.65f, fireRateMult = 0.84f, rangeBonus = 2.6f,
            pellets = 1, blastBonus = 0, critChance = 0.22f, soundPitch = 0.80f,
            handScale = 1.06f, muzzleForward = 0.95f,
        ),
        WeaponSpec(
            id = 6, name = "Оса-Двойник", category = "Двойной ПП", model = "wpn_06",
            rarity = WeaponRarity.RARE,
            description = "Двуствольный импульсный ПП: выпускает 2 быстрых луча за один залп.",
            beamColor = "#34D399", beamThickness = 0.88f,
            baseDamage = 0.98f, fireRateMult = 1.28f, rangeBonus = 0.6f,
            pellets = 2, blastBonus = 0, critChance = 0.12f, soundPitch = 1.32f,
            handScale = 1.12f, muzzleForward = 0.56f,
        ),

        // EPIC (7..10)
        WeaponSpec(
            id = 7, name = "Шквал-12", category = "Авто-дробовик", model = "wpn_07",
            rarity = WeaponRarity.EPIC,
            description = "Барабанный авто-дробовик: накрывает 3 цели шквальным разрывным огнём.",
            beamColor = "#E879F9", beamThickness = 1.18f,
            baseDamage = 1.14f, fireRateMult = 1.02f, rangeBonus = 0.5f,
            pellets = 3, blastBonus = 1, critChance = 0.14f, soundPitch = 0.78f,
            handScale = 1.08f, muzzleForward = 0.68f,
        ),
        WeaponSpec(
            id = 8, name = "Плазма «Орион»", category = "Плазменная", model = "wpn_08",
            rarity = WeaponRarity.EPIC,
            description = "Плазменная винтовка с мощным взрывным всплеском по группе врагов.",
            beamColor = "#C084FC", beamThickness = 1.32f,
            baseDamage = 1.56f, fireRateMult = 1.16f, rangeBonus = 1.5f,
            pellets = 1, blastBonus = 2, critChance = 0.16f, soundPitch = 0.92f,
            handScale = 1.10f, muzzleForward = 0.68f,
        ),
        WeaponSpec(
            id = 9, name = "Вулкан М6", category = "Миниган", model = "wpn_09",
            rarity = WeaponRarity.EPIC,
            description = "Шестиствольный роторный миниган с ураганной скорострельностью.",
            beamColor = "#F59E0B", beamThickness = 1.08f,
            baseDamage = 1.16f, fireRateMult = 1.65f, rangeBonus = 1.2f,
            pellets = 2, blastBonus = 1, critChance = 0.12f, soundPitch = 1.06f,
            handScale = 1.14f, muzzleForward = 0.84f,
        ),
        WeaponSpec(
            id = 10, name = "Дуговая Пушка", category = "Тесла", model = "wpn_10",
            rarity = WeaponRarity.EPIC,
            description = "Электрические разряды поражают сразу 3 врагов молниеносными дугами.",
            beamColor = "#22D3EE", beamThickness = 1.22f,
            baseDamage = 1.24f, fireRateMult = 1.18f, rangeBonus = 1.7f,
            pellets = 3, blastBonus = 1, critChance = 0.17f, soundPitch = 1.38f,
            handScale = 1.10f, muzzleForward = 0.78f,
        ),

        // LEGENDARY (11..13)
        WeaponSpec(
            id = 11, name = "Магма-Шторм", category = "Гранатомёт", model = "wpn_11",
            rarity = WeaponRarity.LEGENDARY,
            description = "Револьверный магма-гранатомёт с огромным радиусом огненного взрыва.",
            beamColor = "#FF5722", beamThickness = 1.55f,
            baseDamage = 1.92f, fireRateMult = 1.05f, rangeBonus = 1.8f,
            pellets = 2, blastBonus = 3, critChance = 0.18f, soundPitch = 0.68f,
            handScale = 1.10f, muzzleForward = 0.70f,
        ),
        WeaponSpec(
            id = 12, name = "Рельсотрон «Титан»", category = "Рельсотрон", model = "wpn_12",
            rarity = WeaponRarity.LEGENDARY,
            description = "Гиперзвуковой рельсотрон с колоссальным уроном, критом и пробитием.",
            beamColor = "#38BDF8", beamThickness = 1.68f,
            baseDamage = 2.45f, fireRateMult = 1.02f, rangeBonus = 3.2f,
            pellets = 2, blastBonus = 2, critChance = 0.28f, soundPitch = 0.72f,
            handScale = 1.08f, muzzleForward = 0.94f,
        ),
        WeaponSpec(
            id = 13, name = "Солярис Х", category = "Фотонный луч", model = "wpn_13",
            rarity = WeaponRarity.LEGENDARY,
            description = "Золотое фотонное копьё из Баттл Пасса: быстрые солнечные импульсы с взрывом.",
            beamColor = "#FBBF24", beamThickness = 1.48f,
            baseDamage = 1.78f, fireRateMult = 1.42f, rangeBonus = 2.4f,
            pellets = 2, blastBonus = 2, critChance = 0.24f, soundPitch = 1.14f,
            handScale = 1.10f, muzzleForward = 0.84f,
        ),

        // MYTHIC (14..15)
        WeaponSpec(
            id = 14, name = "Затмение Ω", category = "Миф. Пушка", model = "wpn_14",
            rarity = WeaponRarity.MYTHIC,
            description = "Сингулярная пушка с вращающимися кольцами бездны: тройной сокрушительный залп.",
            beamColor = "#F43F5E", beamThickness = 1.72f,
            baseDamage = 2.28f, fireRateMult = 1.38f, rangeBonus = 2.9f,
            pellets = 3, blastBonus = 3, critChance = 0.30f, soundPitch = 0.86f,
            handScale = 1.12f, muzzleForward = 0.84f,
        ),
        WeaponSpec(
            id = 15, name = "Авангард «Феникс»", category = "Миф. Винтовка", model = "wpn_15",
            rarity = WeaponRarity.MYTHIC,
            description = "Главная награда Баттл Пасса: крылатый гипер-бластер с 4 целями за залп.",
            beamColor = "#FB7185", beamThickness = 1.64f,
            baseDamage = 2.15f, fireRateMult = 1.56f, rangeBonus = 3.1f,
            pellets = 4, blastBonus = 3, critChance = 0.32f, soundPitch = 1.08f,
            handScale = 1.12f, muzzleForward = 0.88f,
        ),
    )

    fun byId(id: Int): WeaponSpec = weapons.getOrNull(id) ?: weapons[STARTER_WEAPON_ID]

    val cases: List<CaseSpec> = listOf(
        CaseSpec(
            id = 0,
            name = "Стандартный кейс",
            subtitle = "Базовое снабжение сектора",
            model = "case_standard",
            accentHex = "#38BDF8",
            priceCredits = 120,
            chances = floatArrayOf(58.0f, 28.0f, 11.0f, 2.6f, 0.4f),
        ),
        CaseSpec(
            id = 1,
            name = "Тактический кейс",
            subtitle = "Повышенный шанс редких и эпических пушек",
            model = "case_tactical",
            accentHex = "#A855F7",
            priceCredits = 280,
            chances = floatArrayOf(22.0f, 42.0f, 26.0f, 8.5f, 1.5f),
        ),
        CaseSpec(
            id = 2,
            name = "Элитный «Обсидиан»",
            subtitle = "Без обычных пушек · Максимум Легенд и Мификов",
            model = "case_elite",
            accentHex = "#F43F5E",
            priceCredits = 550,
            chances = floatArrayOf(0.0f, 26.0f, 44.0f, 24.0f, 6.0f),
        ),
    )

    fun caseById(id: Int): CaseSpec = cases.getOrNull(id) ?: cases[0]

    fun rollCase(caseSpec: CaseSpec, pityCounter: Int, rng: Random): Pair<WeaponSpec, Boolean> {
        val roll = rng.nextFloat() * 100f
        var acc = 0f
        var rarityId = 0
        for (i in caseSpec.chances.indices) {
            acc += caseSpec.chances[i]
            if (roll <= acc) {
                rarityId = i
                break
            }
        }
        var pityTriggered = false
        if (pityCounter + 1 >= PITY_LEGENDARY_AT && rarityId < WeaponRarity.LEGENDARY.id) {
            rarityId = if (rng.nextFloat() < 0.22f) WeaponRarity.MYTHIC.id else WeaponRarity.LEGENDARY.id
            pityTriggered = true
        } else if (pityCounter + 1 >= PITY_EPIC_AT && (pityCounter + 1) % PITY_EPIC_AT == 0 && rarityId < WeaponRarity.EPIC.id) {
            rarityId = WeaponRarity.EPIC.id
            pityTriggered = true
        }
        val pool = weapons.filter { it.rarity.id == rarityId }
        val chosen = if (pool.isNotEmpty()) pool[rng.nextInt(pool.size)] else weapons[0]
        return chosen to pityTriggered
    }
}

object BattlePassCatalog {
    const val SEASON_TITLE = "СЕЗОН 1 · ОРУЖЕЙНЫЙ ПРОРЫВ (БЕСПЛАТНО)"
    const val MAX_TIER = 25

    val tiers: List<BpTierSpec> = listOf(
        BpTierSpec(1, "150 кредитов", BpRewardKind.CREDITS, 150),
        BpTierSpec(2, "Стандартный кейс ×1", BpRewardKind.CASE, 0, highlight = true),
        BpTierSpec(3, "45 деталей оружия", BpRewardKind.PARTS, 45),
        BpTierSpec(4, "200 кр. + 1 очко пробужд.", BpRewardKind.CREDITS, 200, BpRewardKind.POINTS, 1),
        BpTierSpec(5, "Редкое: Крио-Стрела", BpRewardKind.WEAPON, 4, highlight = true),
        BpTierSpec(6, "65 деталей оружия", BpRewardKind.PARTS, 65),
        BpTierSpec(7, "Стандартный кейс ×2", BpRewardKind.CASE, 0, BpRewardKind.CASE, 0),
        BpTierSpec(8, "300 кр. + 250 XP охотника", BpRewardKind.CREDITS, 300, BpRewardKind.HUNTER_XP, 250),
        BpTierSpec(9, "Тактический кейс ×1", BpRewardKind.CASE, 1, highlight = true),
        BpTierSpec(10, "Эпическое: Плазма «Орион»", BpRewardKind.WEAPON, 8, highlight = true),
        BpTierSpec(11, "90 деталей оружия", BpRewardKind.PARTS, 90),
        BpTierSpec(12, "400 кр. + 2 очка пробужд.", BpRewardKind.CREDITS, 400, BpRewardKind.POINTS, 2),
        BpTierSpec(13, "Тактический кейс ×2", BpRewardKind.CASE, 1, BpRewardKind.CASE, 1),
        BpTierSpec(14, "120 деталей оружия", BpRewardKind.PARTS, 120),
        BpTierSpec(15, "Легендарное: Солярис Х", BpRewardKind.WEAPON, 13, highlight = true),
        BpTierSpec(16, "500 кредитов", BpRewardKind.CREDITS, 500),
        BpTierSpec(17, "Элитный кейс «Обсидиан»", BpRewardKind.CASE, 2, highlight = true),
        BpTierSpec(18, "150 деталей + 400 XP", BpRewardKind.PARTS, 150, BpRewardKind.HUNTER_XP, 400),
        BpTierSpec(19, "Тактический кейс ×2", BpRewardKind.CASE, 1, BpRewardKind.CASE, 1),
        BpTierSpec(20, "Легендарное: Рельсотрон «Титан»", BpRewardKind.WEAPON, 12, highlight = true),
        BpTierSpec(21, "650 кр. + 3 очка пробужд.", BpRewardKind.CREDITS, 650, BpRewardKind.POINTS, 3),
        BpTierSpec(22, "Элитный кейс «Обсидиан»", BpRewardKind.CASE, 2, highlight = true),
        BpTierSpec(23, "220 деталей оружия", BpRewardKind.PARTS, 220),
        BpTierSpec(24, "Элитный кейс ×2", BpRewardKind.CASE, 2, BpRewardKind.CASE, 2, highlight = true),
        BpTierSpec(25, "МИФИК: Авангард «Феникс» + 1000 кр.", BpRewardKind.WEAPON, 15, BpRewardKind.CREDITS, 1000, highlight = true),
    )

    fun xpForTier(tier: Int): Int = 160 + (tier.coerceIn(1, MAX_TIER) - 1) * 20

    fun progressFromXp(totalXp: Int): Triple<Int, Int, Int> {
        var rem = max(0, totalXp)
        var tier = 0
        while (tier < MAX_TIER) {
            val need = xpForTier(tier + 1)
            if (rem < need) return Triple(tier, rem, need)
            rem -= need
            tier++
        }
        val cap = xpForTier(MAX_TIER)
        return Triple(MAX_TIER, cap, cap)
    }

    // 8 varied Battle Pass missions (indexes 0..7)
    const val MISSION_KILLS = 0
    const val MISSION_BOSSES = 1
    const val MISSION_UPGRADES = 2
    const val MISSION_CASES = 3
    const val MISSION_RUNS = 4
    const val MISSION_SYNTH = 5
    const val MISSION_COMBO10 = 6
    const val MISSION_TACTICAL = 7

    val missions: List<BpMissionSpec> = listOf(
        BpMissionSpec(MISSION_KILLS, "Зачистка сектора: уничтожить врагов", 25, 30, 180, 25, 60),
        BpMissionSpec(MISSION_BOSSES, "Охотник на боссов: победить боссов", 1, 1, 260, 45, 110),
        BpMissionSpec(MISSION_UPGRADES, "Оружейный мастер: улучшить оружие", 1, 2, 200, 30, 100),
        BpMissionSpec(MISSION_CASES, "Испытатель удачи: открыть кейсы", 1, 2, 220, 35, 90),
        BpMissionSpec(MISSION_RUNS, "Полевой выход: завершить забеги", 1, 2, 160, 20, 80),
        BpMissionSpec(MISSION_SYNTH, "Энергетик: синтезы и энергоячейки", 2, 3, 200, 30, 85),
        BpMissionSpec(MISSION_COMBO10, "Мастер серии: достичь комбо ×10+", 1, 2, 190, 30, 75),
        BpMissionSpec(MISSION_TACTICAL, "Тактик: применить Эхо или технику", 2, 3, 210, 35, 85),
    )
}
