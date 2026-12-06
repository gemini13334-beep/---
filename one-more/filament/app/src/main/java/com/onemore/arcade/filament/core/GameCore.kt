package com.onemore.arcade.filament.core

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID
import kotlin.math.*

data class Vec2(val x: Float = 0f, val y: Float = 0f) {
    fun lengthSquared(): Float = x * x + y * y
    fun length(): Float = sqrt(lengthSquared())
    fun normalized(): Vec2 {
        val len = length()
        return if (len > 1e-6f) Vec2(x / len, y / len) else Zero
    }
    operator fun plus(o: Vec2) = Vec2(x + o.x, y + o.y)
    operator fun minus(o: Vec2) = Vec2(x - o.x, y - o.y)
    operator fun times(s: Float) = Vec2(x * s, y * s)
    operator fun unaryMinus() = Vec2(-x, -y)

    companion object {
        val Zero = Vec2(0f, 0f)
        val UnitX = Vec2(1f, 0f)
        val UnitY = Vec2(0f, 1f)
        fun dot(a: Vec2, b: Vec2): Float = a.x * b.x + a.y * b.y
        fun distance(a: Vec2, b: Vec2): Float = (a - b).length()
        fun distanceSquared(a: Vec2, b: Vec2): Float = (a - b).lengthSquared()
        fun lerp(a: Vec2, b: Vec2, t: Float): Vec2 = Vec2(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t)
    }
}

enum class RunMode { Endless, Sprint, Gate }
enum class RunFocus { Neutral, Assault, Endurance, Scavenge }
enum class ActorKind { Enemy, Fast, Armored, Overlord, Crystal, Inferno, Crate, Experience, FusionCell, Vehicle }
enum class BossAttackShape { Pulse, Corridor, TargetedPulse, Ring, Cross }

data class HeroSpec(
    val id: Int,
    val name: String,
    val model: String,
    val color: String,
    val cost: Int,
    val health: Float,
    val moveBonus: Float,
    val magnet: Float,
    val power: Int
)

data class AbilitySpec(
    val id: Int,
    val name: String,
    val description: String,
    val rarity: Int
)

data class StatsDelta(
    var damage: Int = 0,
    var blast: Int = 0,
    var power: Int = 0,
    var reach: Float = 0f,
    var magnet: Float = 0f,
    var speed: Float = 0f,
    var regen: Float = 0f,
    var armor: Float = 0f,
    var health: Float = 0f
)

data class RecipeSpec(
    val id: Int,
    val name: String,
    val description: String,
    val cost: Int,
    val ingredients: IntArray,
    val stats: StatsDelta
)

data class BiomeSpec(
    val id: Int,
    val name: String,
    val sun: String,
    val surface: String,
    val fog: String
)

data class ShotSpec(
    val id: Int,
    val core: String,
    val halo: String,
    val shape: Int,
    val recoil: Float
)

data class Catalog(
    val heroes: List<HeroSpec>,
    val abilities: List<AbilitySpec>,
    val recipes: List<RecipeSpec>,
    val biomes: List<BiomeSpec>,
    val shotStyles: List<ShotSpec>,
    val gateLevels: IntArray,
    val defaultHero: Int,
    val bounds: Float
) {
    fun recipe(id: Int): RecipeSpec? = recipes.firstOrNull { it.id == id }
    fun shot(id: Int): ShotSpec = shotStyles.firstOrNull { it.id == id } ?: shotStyles.first()

    companion object {
        fun parse(jsonText: String): Catalog {
            val root = JSONObject(jsonText)
            val heroes = buildList {
                val arr = root.getJSONArray("heroes")
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(
                        HeroSpec(
                            id = o.getInt("id"),
                            name = o.getString("name"),
                            model = o.getString("model"),
                            color = o.getString("color"),
                            cost = o.getInt("cost"),
                            health = o.getDouble("health").toFloat(),
                            moveBonus = o.getDouble("moveBonus").toFloat(),
                            magnet = o.getDouble("magnet").toFloat(),
                            power = o.getInt("power")
                        )
                    )
                }
            }
            val abilities = buildList {
                val arr = root.getJSONArray("abilities")
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(
                        AbilitySpec(
                            id = o.getInt("id"),
                            name = o.getString("name"),
                            description = o.getString("description"),
                            rarity = o.getInt("rarity")
                        )
                    )
                }
            }
            val recipes = buildList {
                val arr = root.getJSONArray("recipes")
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val ingArr = o.getJSONArray("ingredients")
                    val ing = IntArray(ingArr.length()) { ingArr.getInt(it) }
                    val st = o.getJSONObject("stats")
                    add(
                        RecipeSpec(
                            id = o.getInt("id"),
                            name = o.getString("name"),
                            description = o.getString("description"),
                            cost = o.getInt("cost"),
                            ingredients = ing,
                            stats = StatsDelta(
                                damage = st.optInt("damage", 0),
                                blast = st.optInt("blast", 0),
                                power = st.optInt("power", 0),
                                reach = st.optDouble("reach", 0.0).toFloat(),
                                magnet = st.optDouble("magnet", 0.0).toFloat(),
                                speed = st.optDouble("speed", 0.0).toFloat(),
                                regen = st.optDouble("regen", 0.0).toFloat(),
                                armor = st.optDouble("armor", 0.0).toFloat(),
                                health = st.optDouble("health", 0.0).toFloat()
                            )
                        )
                    )
                }
            }
            val biomes = buildList {
                val arr = root.getJSONArray("biomes")
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(
                        BiomeSpec(
                            id = o.getInt("id"),
                            name = o.getString("name"),
                            sun = o.getString("sun"),
                            surface = o.getString("surface"),
                            fog = o.getString("fog")
                        )
                    )
                }
            }
            val shotStyles = buildList {
                val arr = root.getJSONArray("shotStyles")
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(
                        ShotSpec(
                            id = o.getInt("id"),
                            core = o.getString("core"),
                            halo = o.getString("halo"),
                            shape = o.getInt("shape"),
                            recoil = o.getDouble("recoil").toFloat()
                        )
                    )
                }
            }
            val gateArr = root.getJSONArray("gateLevels")
            val gates = IntArray(gateArr.length()) { gateArr.getInt(it) }
            return Catalog(
                heroes = heroes,
                abilities = abilities,
                recipes = recipes,
                biomes = biomes,
                shotStyles = shotStyles,
                gateLevels = gates,
                defaultHero = root.getInt("defaultHero"),
                bounds = root.getDouble("bounds").toFloat()
            )
        }
    }
}

object TerrainHeight {
    private fun smoothstep(a: Double, b: Double, x: Double): Double {
        val t = ((x - a) / (b - a)).coerceIn(0.0, 1.0)
        return t * t * (3.0 - 2.0 * t)
    }

    /** Obstacle-free world-space road/trail/magma weight in [0..1] (100% synced with Blender ground bake). */
    fun pathWeight(biome: Int, xf: Float, zf: Float): Float {
        val x = xf.toDouble()
        val z = zf.toDouble()
        val w = when (biome) {
            0 -> {
                val cx = 1.5 * sin(z * 0.048) + 0.8 * sin(z * 0.022)
                val ex = x / 9.5
                val cz = -8.4 * (1.0 - exp(-(ex * ex)))
                max(
                    1.0 - smoothstep(1.8, 3.0, abs(x - cx)),
                    1.0 - smoothstep(1.3, 2.3, abs(z - cz)),
                )
            }
            1 -> {
                val dNs = abs(x)
                val dEw1 = abs(z - 18.8)
                val dEw2 = abs(z - 35.0)
                val dEw3 = abs(z + 42.8)
                val dRx = abs(abs(x) - 74.0)
                val dRz = abs(abs(z) - 82.0)
                max(
                    max(1.0 - smoothstep(2.45, 2.75, dNs), 1.0 - smoothstep(1.70, 1.95, dEw1)),
                    max(
                        max(1.0 - smoothstep(2.40, 2.70, dEw2), 1.0 - smoothstep(1.80, 2.05, dEw3)),
                        max(1.0 - smoothstep(2.50, 2.80, dRx), 1.0 - smoothstep(2.50, 2.80, dRz)),
                    ),
                )
            }
            2 -> {
                val cx = 0.25 + 1.15 * sin(z * 0.065 - 0.52)
                val czS = -28.8 + 0.35 * cos(x * 0.04)
                val czN = 32.5 + 0.35 * sin(x * 0.045)
                max(
                    1.0 - smoothstep(1.85, 2.75, abs(x - cx)),
                    max(1.0 - smoothstep(1.50, 2.30, abs(z - czS)), 1.0 - smoothstep(1.45, 2.25, abs(z - czN))),
                )
            }
            3 -> {
                val cx = 1.7 * sin(z * 0.045)
                val t4 = (x / 24.0)
                val cz = 14.0 + 6.3 * exp(-(t4 * t4 * t4 * t4))
                max(1.0 - smoothstep(2.0, 3.0, abs(x - cx)), 1.0 - smoothstep(1.4, 2.2, abs(z - cz)))
            }
            else -> {
                val r = hypot(x, z)
                val lavaGate = smoothstep(15.0, 20.0, r)
                val dz = (z - 25.0) / 10.5
                val cx = -8.5 * exp(-(dz * dz)) + 0.8 * sin(z * 0.055)
                val cz = -2.0 - 7.5 * smoothstep(16.0, 29.0, x) + 1.2 * sin(x * 0.06) * (1.0 - smoothstep(0.0, 14.0, x))
                val rRing = 86.0 + 4.0 * sin(3.0 * atan2(z, x) + 0.7)
                max(
                    1.0 - smoothstep(1.4, 2.4, abs(x - cx)),
                    max(1.0 - smoothstep(1.3, 2.3, abs(z - cz)), 1.0 - smoothstep(1.4, 2.5, abs(r - rRing))),
                ) * lavaGate
            }
        }
        return w.toFloat()
    }

    private fun pathGrade(biome: Int, x: Double, z: Double): Double = when (biome) {
        0 -> {
            val cx = 1.5 * sin(z * 0.048) + 0.8 * sin(z * 0.022)
            val ex = x / 9.5
            val cz = -8.4 * (1.0 - exp(-(ex * ex)))
            max(1.0 - smoothstep(1.6, 4.2, abs(x - cx)), 1.0 - smoothstep(1.2, 3.8, abs(z - cz)))
        }
        1 -> {
            val dNs = abs(x)
            val dEw1 = abs(z - 18.8)
            val dEw2 = abs(z - 35.0)
            val dEw3 = abs(z + 42.8)
            val dRx = abs(abs(x) - 74.0)
            val dRz = abs(abs(z) - 82.0)
            max(
                max(1.0 - smoothstep(2.20, 3.00, dNs), 1.0 - smoothstep(1.30, 2.10, dEw1)),
                max(
                    max(1.0 - smoothstep(2.15, 2.95, dEw2), 1.0 - smoothstep(1.40, 2.20, dEw3)),
                    max(1.0 - smoothstep(2.25, 3.05, dRx), 1.0 - smoothstep(2.25, 3.05, dRz)),
                ),
            )
        }
        2 -> {
            val cx = 0.25 + 1.15 * sin(z * 0.065 - 0.52)
            val czS = -28.8 + 0.35 * cos(x * 0.04)
            val czN = 32.5 + 0.35 * sin(x * 0.045)
            max(
                1.0 - smoothstep(1.8, 5.0, abs(x - cx)),
                max(1.0 - smoothstep(1.5, 4.7, abs(z - czS)), 1.0 - smoothstep(1.5, 4.7, abs(z - czN))),
            )
        }
        3 -> {
            val cx = 1.7 * sin(z * 0.045)
            val t4 = (x / 24.0)
            val cz = 14.0 + 6.3 * exp(-(t4 * t4 * t4 * t4))
            max(1.0 - smoothstep(1.9, 4.5, abs(x - cx)), 1.0 - smoothstep(1.3, 3.8, abs(z - cz)))
        }
        else -> {
            val r = hypot(x, z)
            val lavaGate = smoothstep(15.0, 20.0, r)
            val dz = (z - 25.0) / 10.5
            val cx = -8.5 * exp(-(dz * dz)) + 0.8 * sin(z * 0.055)
            val cz = -2.0 - 7.5 * smoothstep(16.0, 29.0, x) + 1.2 * sin(x * 0.06) * (1.0 - smoothstep(0.0, 14.0, x))
            val rRing = 86.0 + 4.0 * sin(3.0 * atan2(z, x) + 0.7)
            max(
                1.0 - smoothstep(1.4, 4.4, abs(x - cx)),
                max(1.0 - smoothstep(1.3, 4.3, abs(z - cz)), 1.0 - smoothstep(1.4, 4.4, abs(r - rRing))),
            ) * lavaGate
        }
    }

    fun sample(biome: Int, xf: Float, zf: Float, bounds: Float): Float {
        val x = xf.toDouble()
        val z = zf.toDouble()
        val r = hypot(x, z)
        val centerMask = smoothstep(14.5, 24.0, r)
        var h = when (biome) {
            0 -> {
                val oct1 = 1.55 * sin(x * 0.042 + 0.4) * cos(z * 0.038 - 0.3)
                val oct2 = 0.85 * sin(x * 0.065 + z * 0.052 + 1.1)
                val oct3 = 0.42 * cos(x * 0.115 - z * 0.095)
                val bowl = 1.10 * smoothstep(28.0, 108.0, r)
                (oct1 + oct2 + oct3 + bowl - 0.45 * pathGrade(0, x, z)) * centerMask
            }
            1 -> {
                val blockX = smoothstep(16.0, 32.0, abs(x)) * 0.65 + smoothstep(58.0, 82.0, abs(x)) * 0.55
                val blockZ = smoothstep(34.0, 62.0, abs(z)) * 0.45
                val grade = 0.22 * sin(x * 0.028) * cos(z * 0.028)
                (blockX + blockZ + grade - 0.24 * pathGrade(1, x, z)) * centerMask
            }
            2 -> {
                val u = x * 0.048 + z * 0.028
                val v = -x * 0.026 + z * 0.050
                val ph = u + 0.85 * sin(v * 0.9)
                val dune1 = 1.65 * (sin(ph) + 0.26 * sin(2.0 * ph - 0.4))
                val dune2 = 0.65 * cos(v * 1.45 + 0.5 * sin(u))
                val dune3 = 0.25 * sin(x * 0.12 - z * 0.085)
                (dune1 + dune2 + dune3 - 0.48 * pathGrade(2, x, z)) * centerMask
            }
            3 -> {
                val u = x * 0.046 - z * 0.036
                val v = x * 0.034 + z * 0.048
                val t = u + 0.65 * sin(v * 1.1)
                val ridges = 1.55 * (sin(t) + 0.28 * sin(3.0 * t))
                val bowls = -0.85 * (0.5 + 0.5 * cos(x * 0.062) * cos(z * 0.058))
                val sastrugi = 0.26 * sin(x * 0.125 + z * 0.09)
                val cirque = 1.25 * smoothstep(28.0, 108.0, r)
                (ridges + bowls + sastrugi + cirque - 0.38 * pathGrade(3, x, z)) * centerMask
            }
            else -> {
                val ang = atan2(z, x)
                val rim = (2.60 + 0.65 * sin(3.0 * ang + 0.5) + 0.35 * cos(5.0 * ang - 1.1)) * smoothstep(28.0, 108.0, r)
                val rawMesa = sin(x * 0.055 + 0.3) * cos(z * 0.052 - 0.5) + 0.45 * sin((x - z) * 0.048)
                val mesa = 1.15 * tanh(rawMesa * 1.85)
                val crag = 0.32 * sin(x * 0.115 + z * 0.085) * cos(x * 0.07 - z * 0.12)
                (rim + mesa + crag) * centerMask - 0.72 * pathGrade(4, x, z)
            }
        }
        val dist = max(abs(x), abs(z))
        if (dist > bounds) {
            val extra = dist - bounds
            val rimK = when (biome) {
                0 -> 0.018
                1 -> 0.012
                2 -> 0.022
                3 -> 0.026
                else -> 0.032
            }
            h += extra * extra * rimK
        }
        return h.toFloat()
    }
}

class ArenaObstacle(
    val kit: String,
    val x: Float,
    val z: Float,
    val width: Float,
    val depth: Float,
    val height: Float,
    val yaw: Float
) {
    private val rad = yaw * (PI.toFloat() / 180f)
    internal val c = cos(rad)
    internal val s = sin(rad)
    internal val surfaceReach = hypot(width * 0.5f + 1.55f, depth * 0.5f + 1.55f)

    fun half(radius: Float) = Vec2(width * 0.5f + radius, depth * 0.5f + radius)
    fun toLocalDir(d: Vec2) = Vec2(c * d.x - s * d.y, s * d.x + c * d.y)
    fun toWorldDir(d: Vec2) = Vec2(c * d.x + s * d.y, -s * d.x + c * d.y)
    fun toLocal(p: Vec2) = toLocalDir(Vec2(p.x - x, p.y - z))
    fun toWorld(p: Vec2) = toWorldDir(p) + Vec2(x, z)
    fun contains(p: Vec2, radius: Float): Boolean {
        val rx = p.x - x
        val rz = p.y - z
        val lx = c * rx - s * rz
        val lz = s * rx + c * rz
        return abs(lx) < width * 0.5f + radius && abs(lz) < depth * 0.5f + radius
    }
}

data class ArenaSpawn(val x: Float, val z: Float, val role: Int) {
    val point: Vec2 get() = Vec2(x, z)
}

class ArenaLayout(
    val biome: Int,
    val obstacles: List<ArenaObstacle>,
    val spawns: List<ArenaSpawn>
) {
    fun surfaceHeight(x: Float, z: Float, limit: Float): Float {
        var height = TerrainHeight.sample(biome, x, z, limit).toDouble()
        var influence = 1.0
        for (o in obstacles) {
            val rx = x - o.x
            val rz = z - o.z
            if (abs(rx) > o.surfaceReach || abs(rz) > o.surfaceReach) continue
            // Zero-allocation scalar local projection
            val lx = o.c * rx - o.s * rz
            val lz = o.s * rx + o.c * rz
            val dx = max(0f, abs(lx) - o.width * 0.5f)
            val dz = max(0f, abs(lz) - o.depth * 0.5f)
            val q = max(dx, dz) / 1.55f
            if (q >= 1f) continue
            val baseY = TerrainHeight.sample(biome, o.x, o.z, limit)
            if (q < 0.0001f) return baseY
            val ratio = (1.0 - q) / q
            val weight = ratio * ratio
            height += baseY * weight
            influence += weight
        }
        return (height / influence).toFloat()
    }

    fun isFree(point: Vec2, radius: Float): Boolean {
        for (o in obstacles) if (o.contains(point, radius)) return false
        return true
    }

    fun findFree(point: Vec2, radius: Float, limit: Float): Vec2 {
        val clamped = Vec2(point.x.coerceIn(-limit, limit), point.y.coerceIn(-limit, limit))
        if (isFree(clamped, radius)) return clamped
        for (r in 1..24) {
            for (n in 0 until 8) {
                val a = n * PI / 4.0
                val p = clamped + Vec2(cos(a).toFloat(), sin(a).toFloat()) * (0.5f * r)
                if (abs(p.x) <= limit && abs(p.y) <= limit && isFree(p, radius)) return p
            }
        }
        return Vec2.Zero
    }

    private data class HitInfo(val obstacle: ArenaObstacle, val fraction: Float, val normal: Vec2)

    private fun hit(from: Vec2, delta: Vec2, radius: Float): HitInfo? {
        if (delta.lengthSquared() < 1e-12f) return null
        var bestObs: ArenaObstacle? = null
        var bestT = 1f
        var bestN = Vec2.Zero
        for (o in obstacles) {
            val hx = o.width * 0.5f + radius
            val hy = o.depth * 0.5f + radius
            val rx = from.x - o.x
            val rz = from.y - o.z
            val lfx = o.c * rx - o.s * rz
            val lfy = o.s * rx + o.c * rz
            // Detect starting overlap (prevents wall tunneling on shallow grazing angles!)
            if (abs(lfx) < hx && abs(lfy) < hy) {
                val penX = hx - abs(lfx)
                val penY = hy - abs(lfy)
                val exitLocal = if (penX < penY) Vec2(if (lfx >= 0f) 1f else -1f, 0f) else Vec2(0f, if (lfy >= 0f) 1f else -1f)
                return HitInfo(o, 0f, o.toWorldDir(exitLocal))
            }
            val ldx = o.c * delta.x - o.s * delta.y
            val ldy = o.s * delta.x + o.c * delta.y
            var near = 0f
            var far = 1f
            var axis = Vec2.Zero
            fun slab(p: Float, d: Float, lo: Float, hi: Float, ax: Vec2): Boolean {
                if (abs(d) < 1e-7f) return p > lo && p < hi
                var a = (lo - p) / d
                var b = (hi - p) / d
                var useAxis = ax
                if (a > b) { val tmp = a; a = b; b = tmp } else useAxis = -ax
                if (a >= near) { near = a; axis = useAxis }
                far = min(far, b)
                return near < far && far > 0f
            }
            if (slab(lfx, ldx, -hx, hx, Vec2.UnitX) &&
                slab(lfy, ldy, -hy, hy, Vec2.UnitY) &&
                near < bestT && axis != Vec2.Zero
            ) {
                bestObs = o
                bestT = near
                bestN = o.toWorldDir(axis)
            }
        }
        return bestObs?.let { HitInfo(it, bestT, bestN) }
    }

    fun blocks(from: Vec2, to: Vec2, radius: Float = 0f): Boolean = hit(from, to - from, radius) != null

    fun move(start: Vec2, disp: Vec2, radius: Float, corners: MutableList<Pair<Vec2, Float>>? = null): Vec2 {
        var from = start
        var displacement = disp
        var used = 0f
        for (contact in 0 until 3) {
            if (displacement.lengthSquared() <= 1e-10f) break
            val h = hit(from, displacement, radius) ?: return from + displacement
            // Push cleanly along surface normal so grazing angles never cross inside the obstacle!
            from += displacement * h.fraction + h.normal * 0.004f
            if (corners != null) {
                used += (1f - used) * h.fraction
                corners.add(from to used)
            }
            displacement *= (1f - h.fraction)
            val inward = Vec2.dot(displacement, h.normal)
            if (inward < 0f) displacement -= h.normal * inward
        }
        return from
    }

    fun steer(from: Vec2, target: Vec2, distance: Float, radius: Float): Vec2 {
        var route = target - from
        if (route.lengthSquared() <= 1e-9f) return from
        val firstHit = hit(from, route, radius)
        val blocker = firstHit?.obstacle
        if (blocker != null) {
            val half = blocker.half(radius + 0.18f)
            var best = Float.MAX_VALUE
            var waypoint = from
            fun corner(i: Int) = blocker.toWorld(Vec2(if ((i and 1) == 0) -half.x else half.x, if ((i and 2) == 0) -half.y else half.y))
            fun clearsFirst(p: Vec2) = hit(p, target - p, radius)?.obstacle != blocker
            for (i in 0 until 4) {
                val p = corner(i)
                if (!isFree(p, radius) || Vec2.distanceSquared(p, from) < 0.0025f || blocks(from, p, radius)) continue
                var rest = Vec2.distance(p, target)
                if (!clearsFirst(p)) {
                    rest = Float.MAX_VALUE
                    for (j in 0 until 4) {
                        if (j == i) continue
                        val q = corner(j)
                        if (isFree(q, radius) && clearsFirst(q) && !blocks(p, q, radius))
                            rest = min(rest, Vec2.distance(p, q) + Vec2.distance(q, target))
                    }
                }
                val score = Vec2.distance(from, p) + rest
                if (score < best) { best = score; waypoint = p }
            }
            if (best < Float.MAX_VALUE) {
                route = waypoint - from
            } else {
                // Tangent-slide fallback when all 4 corners are occluded by neighboring obstacles
                val n = firstHit.normal
                val t1 = Vec2(-n.y, n.x)
                route = if (Vec2.dot(t1, target - from) >= 0f) t1 * distance else -t1 * distance
            }
        }
        return move(from, route.normalized() * min(route.length(), distance), radius)
    }

    companion object {
        fun parse(jsonText: String): ArenaLayout {
            val root = JSONObject(jsonText)
            val obsArr = root.getJSONArray("obstacles")
            val obs = buildList {
                for (i in 0 until obsArr.length()) {
                    val o = obsArr.getJSONObject(i)
                    add(
                        ArenaObstacle(
                            kit = o.getString("kit"),
                            x = o.getDouble("x").toFloat(),
                            z = o.getDouble("z").toFloat(),
                            width = o.getDouble("width").toFloat(),
                            depth = o.getDouble("depth").toFloat(),
                            height = o.getDouble("height").toFloat(),
                            yaw = o.optDouble("yaw", 0.0).toFloat()
                        )
                    )
                }
            }
            val spArr = root.getJSONArray("spawns")
            val sp = buildList {
                for (i in 0 until spArr.length()) {
                    val s = spArr.getJSONObject(i)
                    add(ArenaSpawn(s.getDouble("x").toFloat(), s.getDouble("z").toFloat(), s.getInt("role")))
                }
            }
            return ArenaLayout(root.getInt("biome"), obs, sp)
        }
    }
}

data class BossProfile(
    val name: String,
    val kind: ActorKind,
    val shape: BossAttackShape,
    val baseHealth: Int,
    val moveSpeed: Float,
    val windup: Float,
    val cooldown: Float,
    val damage: Float,
    val triggerRadius: Float,
    val reach: Float = 0f,
    val halfWidth: Float = 0f,
    val inner: Float = 0f,
    val outer: Float = 0f
) {
    fun health(stage: Int, gateRank: Int = -1): Int =
        baseHealth + stage.coerceIn(0, 100) * 4 + gateRank.coerceIn(0, 6) * 12
}

data class BossTelegraph(
    val shape: BossAttackShape,
    val center: Vec2,
    val heading: Vec2,
    val reach: Float,
    val halfWidth: Float,
    val inner: Float,
    val outer: Float
) {
    val right: Vec2 get() = Vec2(heading.y, -heading.x)

    fun contains(p: Vec2): Boolean {
        val delta = p - center
        val d2 = delta.lengthSquared()
        return when (shape) {
            BossAttackShape.Pulse, BossAttackShape.TargetedPulse -> d2 <= outer * outer
            BossAttackShape.Ring -> d2 >= inner * inner && d2 <= outer * outer
            BossAttackShape.Corridor -> {
                val f = Vec2.dot(delta, heading)
                f >= 0f && f <= reach && abs(Vec2.dot(delta, right)) <= halfWidth
            }
            BossAttackShape.Cross -> {
                val x = abs(Vec2.dot(delta, right))
                val z = abs(Vec2.dot(delta, heading))
                (x <= halfWidth && z <= reach) || (x <= reach && z <= halfWidth)
            }
        }
    }
}

object BossRules {
    private val profiles = listOf(
        BossProfile("Лесной страж", ActorKind.Overlord, BossAttackShape.Pulse, 24, 1.5f, 0.90f, 4f, 24f, 3.45f, outer = 3.6f),
        BossProfile("Начальник депо", ActorKind.Overlord, BossAttackShape.Corridor, 26, 1.6f, 1.05f, 4.3f, 27f, 7.1f, reach = 7.5f, halfWidth = 1.25f),
        BossProfile("Песчаный охотник", ActorKind.Overlord, BossAttackShape.TargetedPulse, 25, 1.75f, 1.0f, 3.8f, 22f, 9f, outer = 2.35f),
        BossProfile("Полярный страж", ActorKind.Crystal, BossAttackShape.Ring, 30, 1.4f, 1.2f, 4.6f, 28f, 5.55f, inner = 2.15f, outer = 5.65f),
        BossProfile("Сердце вулкана", ActorKind.Inferno, BossAttackShape.Cross, 36, 1.45f, 1.3f, 4.75f, 31f, 6.15f, reach = 6.25f, halfWidth = 1.1f)
    )
    fun forBiome(biome: Int): BossProfile = profiles[biome.coerceIn(0, profiles.lastIndex)]
    fun telegraph(profile: BossProfile, bossPos: Vec2, playerPos: Vec2): BossTelegraph {
        val delta = playerPos - bossPos
        val aim = if (delta.lengthSquared() > 0.0001f) delta.normalized() else Vec2.UnitY
        val anchor = if (profile.shape == BossAttackShape.TargetedPulse) playerPos else bossPos
        return BossTelegraph(profile.shape, anchor, aim, profile.reach, profile.halfWidth, profile.inner, profile.outer)
    }
}

data class RunReward(
    val combat: Int = 0,
    val survival: Int = 0,
    val objective: Int = 0,
    val firstGate: Int = 0,
    val hunterXp: Int = 0,
    val countsForQuests: Boolean = false,
    val weaponParts: Int = 0,
    val bpXp: Int = 0,
) {
    val credits: Int get() = combat + survival + objective + firstGate
}

object EconomyRules {
    const val SprintSeconds = 60
    const val GateSeconds = 120
    const val MaxHunterLevel = 1000
    const val MaxStatPoints = 3000
    const val MaxQuestTier = 1000
    const val StartingCharge = 12
    const val MaxCharge = 99
    const val PaidSynthesisRanks = 3
    private val questBases = intArrayOf(20, 3, 5000)
    private val statCaps = intArrayOf(100, 100, 80, 75, 70)

    fun statCap(stat: Int): Int = statCaps[stat.coerceIn(0, statCaps.lastIndex)]
    fun heroPrice(hero: HeroSpec): Int = if (hero.cost <= 0) 0 else (60 + hero.cost * 3 / 5 + 2) / 5 * 5
    fun craftPrice(recipe: RecipeSpec, rank: Int): Int =
        18 + ((recipe.cost - 300) / 12).coerceIn(0, 20) + rank.coerceIn(0, PaidSynthesisRanks) * 8
    fun hunterThreshold(level: Int): Int =
        if (level >= MaxHunterLevel) MaxHunterLevel * 100
        else if (level <= 20) 65 + max(1, level) * 45 else 965 + (level - 20) * 70
    fun questTarget(index: Int, claimed: Long): Long {
        val tier = claimed.coerceIn(0L, MaxQuestTier.toLong())
        return questBases[index] * (1L + tier + tier / 5L)
    }
    fun questCredits(index: Int, claimed: Long): Int = (50 + index * 10) + 12 * claimed.coerceIn(0L, 20L).toInt()
    fun questXp(index: Int, claimed: Long): Int = (110 + index * 15) + 30 * claimed.coerceIn(0L, 40L).toInt()
    fun gateWinBonus(gateRank: Int): Int = 45 + gateRank.coerceIn(0, 6) * 15
    fun gateFirstClearBonus(gateRank: Int): Int = 90 + gateRank.coerceIn(0, 6) * 25

    fun settlement(
        mode: RunMode, elapsedRaw: Float, killsRaw: Int, shardsRaw: Int,
        scoreRaw: Int, gateRank: Int, cleared: Boolean, firstGate: Boolean
    ): RunReward {
        val elapsed = if (elapsedRaw.isFinite()) elapsedRaw.coerceIn(0f, 600f) else 0f
        val kills = killsRaw.coerceIn(0, 1_000_000)
        val shards = shardsRaw.coerceIn(0, 1_000_000)
        val score = max(0, scoreRaw)
        val gate = mode == RunMode.Gate && cleared
        val sprint = mode == RunMode.Sprint && elapsed >= SprintSeconds
        val active = kills > 0 || shards >= 3
        if (!(gate || sprint || (active && elapsed >= 12f))) return RunReward()
        val combat = min(120, kills * 2 + shards / 2 + score / 160)
        val survival = min(72, (elapsed.toInt() / 10) * 6)
        val objective = when {
            gate -> gateWinBonus(gateRank)
            sprint -> 40
            mode == RunMode.Endless -> min(3, elapsed.toInt() / 90) * 12
            else -> 0
        }
        val first = if (gate && firstGate) gateFirstClearBonus(gateRank) else 0
        val xp = 35 + min(220, kills * 4 + score / 100) + min(90, elapsed.toInt()) + objective + first
        val parts = 10 + min(90, kills / 2 + shards / 3) + (if (gate || sprint) 18 else 0)
        val bp = 45 + min(260, kills * 3 + elapsed.toInt() + score / 150) + (if (gate || sprint) 85 else 0)
        return RunReward(combat, survival, objective, first, xp, true, parts, bp)
    }
}

class Profile(val catalog: Catalog) {
    var best: Long = 0
    var sprintBest: Long = 0
    var credits: Long = 0
    var runs: Long = 0
    var kills: Long = 0
    var hunterLevel: Int = 1
    var hunterXp: Int = 0
    var points: Int = 0
    var selected: Int = catalog.defaultHero
    val owned: MutableSet<Int> = mutableSetOf(0, catalog.defaultHero)
    val stats: IntArray = IntArray(5)
    val questProgress: LongArray = LongArray(3)
    val questTiers: LongArray = LongArray(3)
    val gateWins: LongArray = LongArray(catalog.gateLevels.size)

    // Arsenal, Weapons & Cases (v5)
    var equippedWeapon: Int = ArsenalCatalog.STARTER_WEAPON_ID
    var weaponParts: Long = 35L
    val ownedWeapons: MutableSet<Int> = mutableSetOf(ArsenalCatalog.STARTER_WEAPON_ID)
    val weaponLevels: IntArray = IntArray(ArsenalCatalog.weapons.size) { 1 }
    val freeCases: IntArray = IntArray(ArsenalCatalog.cases.size).apply { this[0] = 1 }
    var casesOpened: Int = 0
    var pityCounter: Int = 0

    // 100% Free Season 1 Battle Pass (v5)
    var bpXp: Int = 0
    val bpClaimedTiers: MutableSet<Int> = mutableSetOf()
    val bpMissionProgress: LongArray = LongArray(BattlePassCatalog.missions.size)
    val bpMissionStages: IntArray = IntArray(BattlePassCatalog.missions.size)

    fun weaponLevel(id: Int): Int =
        if (id in weaponLevels.indices) weaponLevels[id].coerceIn(1, ArsenalCatalog.byId(id).rarity.maxLevel) else 1

    fun equipWeapon(id: Int): Boolean {
        if (id !in ArsenalCatalog.weapons.indices || !ownedWeapons.contains(id)) return false
        equippedWeapon = id
        return true
    }

    fun canUpgradeWeapon(id: Int): Boolean {
        if (!ownedWeapons.contains(id)) return false
        val w = ArsenalCatalog.byId(id)
        val lv = weaponLevel(id)
        if (lv >= w.rarity.maxLevel) return false
        return credits >= w.upgradeCredits(lv) && weaponParts >= w.upgradeParts(lv)
    }

    fun upgradeWeapon(id: Int): Boolean {
        if (!canUpgradeWeapon(id)) return false
        val w = ArsenalCatalog.byId(id)
        val lv = weaponLevel(id)
        credits -= w.upgradeCredits(lv)
        weaponParts -= w.upgradeParts(lv)
        weaponLevels[id] = lv + 1
        addBpMission(BattlePassCatalog.MISSION_UPGRADES, 1)
        return true
    }

    fun grantWeaponOrDuplicate(id: Int): Triple<Boolean, Int, Int> {
        val w = ArsenalCatalog.byId(id)
        return if (ownedWeapons.add(w.id)) {
            if (w.id in weaponLevels.indices) weaponLevels[w.id] = max(1, weaponLevels[w.id])
            Triple(false, 0, 0)
        } else {
            val dupP = w.rarity.dupParts
            val dupC = w.rarity.dupCredits
            weaponParts += dupP
            credits += dupC
            Triple(true, dupP, dupC)
        }
    }

    fun openCase(caseId: Int, rng: java.util.Random = java.util.Random()): CaseDropResult? {
        val spec = ArsenalCatalog.cases.getOrNull(caseId) ?: return null
        val usedFree = freeCases[caseId] > 0
        if (usedFree) {
            freeCases[caseId]--
        } else {
            if (credits < spec.priceCredits) return null
            credits -= spec.priceCredits
        }
        val (weapon, pityTriggered) = ArsenalCatalog.rollCase(spec, pityCounter, rng)
        casesOpened++
        pityCounter = if (weapon.rarity.id >= WeaponRarity.LEGENDARY.id) 0 else pityCounter + 1
        val (isDup, bonusParts, bonusCredits) = grantWeaponOrDuplicate(weapon.id)
        addBpMission(BattlePassCatalog.MISSION_CASES, 1)
        return CaseDropResult(caseId, weapon, isDup, bonusParts, bonusCredits, usedFree, pityTriggered)
    }

    fun addBpMission(missionId: Int, delta: Long) {
        if (missionId in bpMissionProgress.indices && delta > 0) {
            bpMissionProgress[missionId] += delta
        }
    }

    fun canClaimBpMission(missionId: Int): Boolean {
        val spec = BattlePassCatalog.missions.getOrNull(missionId) ?: return false
        return bpMissionProgress[missionId] >= spec.targetForStage(bpMissionStages[missionId])
    }

    fun claimBpMission(missionId: Int): Boolean {
        val spec = BattlePassCatalog.missions.getOrNull(missionId) ?: return false
        val target = spec.targetForStage(bpMissionStages[missionId])
        if (bpMissionProgress[missionId] < target) return false
        bpMissionProgress[missionId] -= target
        bpMissionStages[missionId]++
        bpXp += spec.bpXp
        weaponParts += spec.bonusParts
        credits += spec.bonusCredits
        return true
    }

    fun bpTier(): Int = BattlePassCatalog.progressFromXp(bpXp).first

    fun canClaimBpTier(tier: Int): Boolean =
        tier in 1..BattlePassCatalog.MAX_TIER && bpTier() >= tier && !bpClaimedTiers.contains(tier)

    fun claimBpTier(tier: Int): String? {
        if (!canClaimBpTier(tier)) return null
        val spec = BattlePassCatalog.tiers.firstOrNull { it.tier == tier } ?: return null
        bpClaimedTiers.add(tier)
        fun applyOne(kind: BpRewardKind, amount: Int): String = when (kind) {
            BpRewardKind.CREDITS -> { credits += amount; "+$amount кредитов" }
            BpRewardKind.PARTS -> { weaponParts += amount; "+$amount деталей" }
            BpRewardKind.CASE -> {
                val cid = amount.coerceIn(0, freeCases.lastIndex)
                freeCases[cid]++
                ArsenalCatalog.caseById(cid).name
            }
            BpRewardKind.WEAPON -> {
                val w = ArsenalCatalog.byId(amount)
                val (dup, dp, dc) = grantWeaponOrDuplicate(w.id)
                if (dup) "${w.name} (дубль: +$dp дет., +$dc кр.)" else "Получено: ${w.name}!"
            }
            BpRewardKind.HUNTER_XP -> { addHunterExperience(amount); "+$amount XP охотника" }
            BpRewardKind.POINTS -> { points = min(EconomyRules.MaxStatPoints, points + amount); "+$amount оч. пробуждения" }
        }
        val mainMsg = applyOne(spec.kind, spec.amount)
        val extraMsg = spec.extraKind?.let { applyOne(it, spec.extraAmount) }
        return if (extraMsg != null) "$mainMsg · $extraMsg" else mainMsg
    }

    fun claimableBpCount(): Int {
        val unlocked = bpTier()
        val tiersReady = (1..unlocked).count { !bpClaimedTiers.contains(it) }
        val missionsReady = BattlePassCatalog.missions.indices.count { canClaimBpMission(it) }
        return tiersReady + missionsReady
    }

    fun totalFreeCases(): Int = freeCases.sum()

    fun addHunterExperience(amount: Int) {
        var exp = hunterXp.toLong() + max(0, amount)
        while (hunterLevel < EconomyRules.MaxHunterLevel && exp >= EconomyRules.hunterThreshold(hunterLevel)) {
            exp -= EconomyRules.hunterThreshold(hunterLevel)
            hunterLevel++
            points = min(EconomyRules.MaxStatPoints, points + 3)
        }
        hunterXp = min(exp, (EconomyRules.hunterThreshold(hunterLevel) - 1).toLong()).toInt()
    }

    fun selectOrBuyHero(hero: HeroSpec): Boolean {
        if (owned.contains(hero.id)) {
            selected = hero.id
            return true
        }
        val cost = EconomyRules.heroPrice(hero)
        if (credits < cost) return false
        credits -= cost
        owned.add(hero.id)
        selected = hero.id
        return true
    }

    fun raiseStat(stat: Int): Boolean {
        if (stat !in stats.indices || points <= 0 || stats[stat] >= EconomyRules.statCap(stat)) return false
        points--
        stats[stat]++
        return true
    }

    fun claimQuest(index: Int): Boolean {
        if (index !in 0..2 || questTiers[index] >= EconomyRules.MaxQuestTier) return false
        val target = EconomyRules.questTarget(index, questTiers[index])
        if (questProgress[index] < target) return false
        addHunterExperience(EconomyRules.questXp(index, questTiers[index]))
        credits += EconomyRules.questCredits(index, questTiers[index])
        questTiers[index]++
        questProgress[index] -= target
        return true
    }

    fun serialize(): String {
        val sb = StringBuilder()
        sb.append("[records]\n")
        sb.append("best=").append(best).append('\n')
        sb.append("sprint=").append(sprintBest).append('\n')
        sb.append("credits=").append(credits).append('\n')
        sb.append("runs=").append(runs).append('\n')
        sb.append("kills=").append(kills).append("\n\n")
        sb.append("[collection]\n")
        sb.append("owned=Array[int]([").append(owned.sorted().joinToString(", ")).append("])\n")
        sb.append("selected=").append(selected).append("\n\n")
        sb.append("[awakening]\n")
        sb.append("level=").append(hunterLevel).append('\n')
        sb.append("xp=").append(hunterXp).append('\n')
        sb.append("points=").append(points).append('\n')
        sb.append("stats=Array[int]([").append(stats.joinToString(", ")).append("])\n\n")
        sb.append("[quests]\n")
        sb.append("progress=Array[int]([").append(questProgress.joinToString(", ")).append("])\n")
        sb.append("tiers=Array[int]([").append(questTiers.joinToString(", ")).append("])\n\n")
        sb.append("[gates]\n")
        sb.append("wins=Array[int]([").append(gateWins.joinToString(", ")).append("])\n\n")
        sb.append("[arsenal]\n")
        sb.append("equipped=").append(equippedWeapon).append('\n')
        sb.append("parts=").append(weaponParts).append('\n')
        sb.append("owned=Array[int]([").append(ownedWeapons.sorted().joinToString(", ")).append("])\n")
        sb.append("levels=Array[int]([").append(weaponLevels.joinToString(", ")).append("])\n")
        sb.append("cases=Array[int]([").append(freeCases.joinToString(", ")).append("])\n")
        sb.append("opened=").append(casesOpened).append('\n')
        sb.append("pity=").append(pityCounter).append("\n\n")
        sb.append("[battlepass]\n")
        sb.append("xp=").append(bpXp).append('\n')
        sb.append("claimed=Array[int]([").append(bpClaimedTiers.sorted().joinToString(", ")).append("])\n")
        sb.append("mprog=Array[int]([").append(bpMissionProgress.joinToString(", ")).append("])\n")
        sb.append("mstage=Array[int]([").append(bpMissionStages.joinToString(", ")).append("])\n\n")
        sb.append("[meta]\nversion=5\n")
        return sb.toString()
    }

    fun save(file: File, sync: Boolean = false) {
        val payload = serialize()
        if (sync) {
            writeAtomic(file, payload)
        } else {
            saveExecutor.execute { writeAtomic(file, payload) }
        }
    }

    companion object {
        private val saveExecutor = java.util.concurrent.Executors.newSingleThreadExecutor { r ->
            Thread(r, "OneMoreProfileSave").apply { isDaemon = true }
        }

        private fun writeAtomic(file: File, payload: String) {
            try {
                file.parentFile?.mkdirs()
                val tmp = File(file.parentFile, file.name + ".tmp")
                val bak = File(file.parentFile, "records.backup.cfg")
                java.io.FileOutputStream(tmp).use { fos ->
                    fos.write(payload.toByteArray(Charsets.UTF_8))
                    fos.flush()
                    runCatching { fos.fd.sync() }
                }
                if (file.exists() && file.length() > 32L) {
                    file.copyTo(bak, overwrite = true)
                }
                if (!tmp.renameTo(file)) {
                    tmp.copyTo(file, overwrite = true)
                    tmp.delete()
                }
            } catch (_: Exception) { }
        }

        fun load(file: File, catalog: Catalog): Profile {
            val bak = File(file.parentFile, "records.backup.cfg")
            return parseFile(file, catalog) ?: parseFile(bak, catalog) ?: Profile(catalog)
        }

        private fun parseFile(file: File, catalog: Catalog): Profile? {
            if (!file.exists()) return null
            return try {
                val sections = mutableMapOf<String, MutableMap<String, String>>()
                var cur: MutableMap<String, String>? = null
                file.forEachLine { raw ->
                    val line = raw.trim()
                    if (line.isEmpty() || line.startsWith("#") || line.startsWith(";")) return@forEachLine
                    if (line.startsWith("[") && line.endsWith("]")) {
                        cur = sections.getOrPut(line.substring(1, line.length - 1)) { mutableMapOf() }
                    } else {
                        val eq = line.indexOf('=')
                        if (eq > 0 && cur != null) cur!![line.substring(0, eq).trim()] = line.substring(eq + 1).trim()
                    }
                }
                if (sections.isEmpty() || !sections.containsKey("records")) return null
                val ver = sections["meta"]?.get("version")?.toIntOrNull() ?: 1
                if (ver > 5) return null
                val p = Profile(catalog)
                fun num(sec: String, key: String, def: Long = 0L) =
                    sections[sec]?.get(key)?.toLongOrNull()?.coerceAtLeast(0L) ?: def
                fun arr(sec: String, key: String): List<Long> {
                    val v = sections[sec]?.get(key) ?: return emptyList()
                    val open = v.indexOf('[')
                    val close = v.lastIndexOf(']')
                    if (open < 0 || close <= open) return emptyList()
                    val inner = v.substring(open + 1, close).trim()
                    if (inner.isEmpty()) return emptyList()
                    return inner.split(",").mapNotNull { it.trim().toLongOrNull() }
                }
                p.best = num("records", "best")
                p.sprintBest = num("records", "sprint")
                p.credits = num("records", "credits")
                p.runs = num("records", "runs")
                p.kills = num("records", "kills")
                p.hunterLevel = num("awakening", "level", 1).toInt().coerceIn(1, EconomyRules.MaxHunterLevel)
                p.hunterXp = num("awakening", "xp").toInt().coerceIn(0, EconomyRules.hunterThreshold(p.hunterLevel) - 1)
                p.points = num("awakening", "points").toInt().coerceIn(0, EconomyRules.MaxStatPoints)
                arr("awakening", "stats").take(5).forEachIndexed { i, v -> p.stats[i] = v.toInt().coerceIn(0, EconomyRules.statCap(i)) }
                arr("quests", "progress").take(3).forEachIndexed { i, v -> p.questProgress[i] = v.coerceAtLeast(0) }
                arr("quests", "tiers").take(3).forEachIndexed { i, v -> p.questTiers[i] = v.coerceIn(0, EconomyRules.MaxQuestTier.toLong()) }
                arr("gates", "wins").take(p.gateWins.size).forEachIndexed { i, v -> p.gateWins[i] = v.coerceAtLeast(0) }
                val validIds = catalog.heroes.map { it.id }.toSet()
                arr("collection", "owned").forEach { id ->
                    val hid = id.toInt()
                    if (hid in validIds) p.owned.add(hid)
                }
                val sel = num("collection", "selected", catalog.defaultHero.toLong()).toInt()
                p.selected = if (sel in validIds && p.owned.contains(sel)) sel else catalog.defaultHero
                if (sections.containsKey("arsenal")) {
                    p.weaponParts = num("arsenal", "parts", 35L)
                    p.casesOpened = num("arsenal", "opened", 0L).toInt()
                    p.pityCounter = num("arsenal", "pity", 0L).toInt().coerceIn(0, 100)
                    arr("arsenal", "owned").forEach { id ->
                        val wid = id.toInt()
                        if (wid in ArsenalCatalog.weapons.indices) p.ownedWeapons.add(wid)
                    }
                    arr("arsenal", "levels").take(p.weaponLevels.size).forEachIndexed { i, v ->
                        p.weaponLevels[i] = v.toInt().coerceIn(1, ArsenalCatalog.byId(i).rarity.maxLevel)
                    }
                    arr("arsenal", "cases").take(p.freeCases.size).forEachIndexed { i, v ->
                        p.freeCases[i] = v.toInt().coerceIn(0, 999)
                    }
                    val eq = num("arsenal", "equipped", 0L).toInt()
                    p.equippedWeapon = if (p.ownedWeapons.contains(eq)) eq else ArsenalCatalog.STARTER_WEAPON_ID
                }
                if (sections.containsKey("battlepass")) {
                    p.bpXp = num("battlepass", "xp", 0L).toInt().coerceAtLeast(0)
                    arr("battlepass", "claimed").forEach { t ->
                        val ti = t.toInt()
                        if (ti in 1..BattlePassCatalog.MAX_TIER) p.bpClaimedTiers.add(ti)
                    }
                    arr("battlepass", "mprog").take(p.bpMissionProgress.size).forEachIndexed { i, v ->
                        p.bpMissionProgress[i] = v.coerceAtLeast(0L)
                    }
                    arr("battlepass", "mstage").take(p.bpMissionStages.size).forEachIndexed { i, v ->
                        p.bpMissionStages[i] = v.toInt().coerceIn(0, 999)
                    }
                }
                p
            } catch (_: Exception) { null }
        }
    }
}

class Actor(
    val id: Int,
    val kind: ActorKind,
    var position: Vec2,
    var health: Float = 1f,
    var maximum: Float = 1f,
    var variant: Int = 0
) {
    var nextPulse: Float = 0f
    var hitFlash: Float = 0f
    var telegraphActive: Boolean = false
    var telegraphUntil: Float = 0f
    var telegraph: BossTelegraph? = null
    val isBoss: Boolean get() = kind == ActorKind.Overlord || kind == ActorKind.Crystal || kind == ActorKind.Inferno
}

class RunGrowth {
    var level: Int = 1; private set
    var points: Int = 0; private set
    var nextUpgradeAt: Float = 12f; private set
    var focus: RunFocus = RunFocus.Neutral; private set
    private var killsThisFocus = 0
    private var shardsThisFocus = 0
    private var shardPoints = 0
    val required: Int get() = if (level >= MaxLevel) 0 else requiredFor(level)

    fun chooseFocus(f: RunFocus) {
        if (focus == f) return
        focus = f; killsThisFocus = 0; shardsThisFocus = 0
    }
    fun registerKill(boss: Boolean, armored: Boolean) {
        var amount = if (boss) 4 else if (armored) 2 else 1
        if (focus == RunFocus.Assault && ++killsThisFocus % 4 == 0) amount++
        add(amount)
    }
    fun registerShard() {
        if (level >= MaxLevel) return
        val limit = if (focus == RunFocus.Scavenge) required / 2 else required / 3
        if (shardPoints >= limit) return
        if (focus != RunFocus.Scavenge && ++shardsThisFocus % 2 != 0) return
        shardPoints++
        add(1)
    }
    fun tryAdvance(elapsed: Float): Boolean {
        if (level >= MaxLevel || !elapsed.isFinite() || elapsed < nextUpgradeAt || points < required) return false
        points -= required
        level++
        shardPoints = 0
        nextUpgradeAt = elapsed + min(19f, 10f + level)
        if (level >= MaxLevel) points = 0
        return true
    }
    private fun add(v: Int) {
        if (level >= MaxLevel) return
        points = min(required + requiredFor(level + 1), points + v)
    }
    companion object {
        const val MaxLevel = 18
        fun requiredFor(level: Int): Int = 7 + (max(1, level) - 1) * 3
        fun abilityLimit(rarity: Int): Int = if (rarity == 2) 2 else 3
        fun abilityFocus(id: Int): RunFocus = when (id) {
            0, 3, 4, 10, 13 -> RunFocus.Assault
            5, 7, 8, 11, 14, 15 -> RunFocus.Endurance
            1, 2, 6, 9, 12 -> RunFocus.Scavenge
            else -> RunFocus.Neutral
        }
    }
}

class RunLoadout(val catalog: Catalog, hero: HeroSpec, hunterStats: IntArray) {
    val ranks = mutableMapOf<Int, Int>()
    val stats = StatsDelta(damage = 1)
    var health: Float
    var scoreBonus: Int = 0; private set
    var synthesisCharge: Int = EconomyRules.StartingCharge; private set
    private val baseDamage: Int
    private val basePower: Int
    private val baseBlast: Int
    private val baseHealth: Float
    private val baseSpeed: Float
    private val baseMagnet: Float
    private val baseArmor: Float
    val attackDamage: Float get() = baseDamage + (stats.damage - baseDamage) * 0.5f

    init {
        stats.health = hero.health + hunterStats[1] * 3
        health = stats.health
        stats.damage += hunterStats[0] / 5
        stats.speed = hero.moveBonus + min(2f, hunterStats[2] * 0.025f)
        stats.magnet = hero.magnet + min(3f, hunterStats[3] * 0.04f)
        stats.power = hero.power
        stats.armor = min(0.35f, hunterStats[4] * 0.005f)
        if (hero.id == 2) stats.blast += 1
        baseDamage = stats.damage; basePower = stats.power; baseBlast = stats.blast
        baseHealth = stats.health; baseSpeed = stats.speed; baseMagnet = stats.magnet; baseArmor = stats.armor
    }

    fun rank(id: Int): Int = ranks[id] ?: 0
    fun canAddAbility(id: Int): Boolean = id in catalog.abilities.indices && rank(id) < RunGrowth.abilityLimit(catalog.abilities[id].rarity)
    fun earnCharge(amount: Int) { synthesisCharge = (synthesisCharge + amount.coerceIn(0, EconomyRules.MaxCharge)).coerceIn(0, EconomyRules.MaxCharge) }

    fun addAbility(id: Int) {
        if (!canAddAbility(id)) return
        ranks[id] = rank(id) + 1
        applyAbility(id)
        if (rank(0) > 0 && rank(3) > 0 && rank(100) == 0) { ranks[100] = 1; stats.blast += 2 }
        if (rank(1) > 0 && rank(2) > 0 && rank(101) == 0) { ranks[101] = 1; stats.magnet += 2f }
        clampBonuses()
    }

    fun canCraft(recipe: RecipeSpec?): Boolean = recipe != null &&
        rank(recipe.id) < EconomyRules.PaidSynthesisRanks &&
        synthesisCharge >= EconomyRules.craftPrice(recipe, rank(recipe.id)) &&
        recipe.ingredients.all { rank(it) > 0 }

    fun craft(id: Int): Boolean {
        val r = catalog.recipe(id) ?: return false
        if (!canCraft(r)) return false
        synthesisCharge -= EconomyRules.craftPrice(r, rank(id))
        for (ing in r.ingredients) {
            val cur = rank(ing)
            if (cur <= 1) ranks.remove(ing) else ranks[ing] = cur - 1
        }
        ranks[id] = rank(id) + 1
        applyStats(r.stats)
        return true
    }

    fun pickUpCell(id: Int): Boolean {
        val r = catalog.recipe(id) ?: return false
        if (rank(id) >= EconomyRules.PaidSynthesisRanks) { earnCharge(6); return false }
        ranks[id] = rank(id) + 1
        applyStats(r.stats)
        earnCharge(4)
        return true
    }

    private fun applyStats(d: StatsDelta) {
        stats.damage += d.damage; stats.blast += d.blast; stats.power += d.power
        stats.reach += d.reach; stats.speed += d.speed; stats.magnet += d.magnet
        stats.regen += d.regen; stats.health += d.health
        stats.armor = min(0.65f, stats.armor + d.armor)
        health = min(stats.health, health + d.health)
        clampBonuses()
    }

    private fun applyAbility(id: Int) {
        when (id) {
            0 -> stats.power++
            1 -> stats.speed += 0.65f
            2 -> { stats.magnet += 0.65f; health = min(stats.health, health + 20f) }
            3 -> stats.blast++
            4 -> stats.damage++
            5 -> stats.armor = min(0.65f, stats.armor + 0.08f)
            6 -> stats.reach += 0.7f
            7 -> stats.regen += 0.5f
            8 -> { stats.health += 25f; health = min(stats.health, health + 25f) }
            9 -> scoreBonus++
            10 -> { stats.damage++; stats.blast++ }
            11 -> { stats.speed += 0.7f; stats.armor = min(0.65f, stats.armor + 0.1f) }
            12 -> { stats.magnet += 1f; stats.reach += 0.8f }
            13 -> { stats.damage++; stats.power++ }
            14 -> { health = stats.health; stats.regen += 1f }
            15 -> { stats.health += 35f; health = min(stats.health, health + 35f); stats.armor = min(0.65f, stats.armor + 0.1f) }
        }
    }

    private fun clampBonuses() {
        stats.damage = min(baseDamage + 12, stats.damage)
        stats.power = min(basePower + 4, stats.power)
        stats.blast = min(baseBlast + 4, stats.blast)
        stats.health = min(baseHealth + 100f, stats.health)
        stats.speed = min(baseSpeed + 3f, stats.speed)
        stats.magnet = min(baseMagnet + 3f, stats.magnet)
        stats.armor = min(min(0.65f, baseArmor + 0.30f), stats.armor)
        stats.regen = min(3.6f, stats.regen)
        stats.reach = min(5.2f, stats.reach)
        scoreBonus = min(3, scoreBonus)
        health = min(stats.health, health)
    }
}

class RunEcho {
    private val recent = mutableListOf<Pair<Vec2, Float>>()
    private val replay = mutableListOf<Pair<Vec2, Float>>()
    private var clock = 0f
    var remaining: Float = 0f; private set
    var earned: Int = 0; private set
    var used: Int = 0; private set
    val isActive: Boolean get() = remaining > 0f && replay.size >= 2
    val isCharged: Boolean get() = earned >= KillsRequired && used < UsesPerRun

    val position: Vec2
        get() {
            if (!isActive) return Vec2.Zero
            val t = remaining.coerceIn(0f, ReplaySeconds)
            var first = 0
            var last = replay.lastIndex
            while (last - first > 1) {
                val mid = (first + last) / 2
                if (replay[mid].second <= t) first = mid else last = mid
            }
            val a = replay[first]; val b = replay[last]
            val f = if (b.second > a.second) ((t - a.second) / (b.second - a.second)).coerceIn(0f, 1f) else 0f
            return Vec2.lerp(a.first, b.first, f)
        }

    fun step(dt: Float, pos: Vec2, corners: List<Pair<Vec2, Float>>) {
        remaining = max(0f, remaining - dt)
        if (remaining <= 0f && replay.isNotEmpty()) replay.clear()
        for (c in corners) record(c.first, clock + dt * c.second)
        clock += dt
        record(pos, clock)
        val cutoff = clock - ReplaySeconds
        while (recent.size > 2 && recent[1].second <= cutoff) recent.removeAt(0)
        if (recent.size > 1 && recent[0].second < cutoff) {
            val a = recent[0]; val b = recent[1]
            val f = ((cutoff - a.second) / max(1e-5f, b.second - a.second)).coerceIn(0f, 1f)
            recent[0] = Vec2.lerp(a.first, b.first, f) to cutoff
        }
    }

    private fun record(p: Vec2, t: Float) {
        if (recent.isNotEmpty() && recent.last().second == t) recent[recent.lastIndex] = p to t
        else recent.add(p to t)
    }

    fun addKill() { if (used < UsesPerRun) earned = min(KillsRequired, earned + 1) }

    fun refreshUse() {
        if (used > 0) used--
        earned = KillsRequired
    }

    fun canTrigger(pos: Vec2): Boolean {
        if (!isCharged || isActive || recent.size < 2 || clock - recent[0].second < 0.6f) return false
        var dist = Vec2.distance(recent.last().first, pos)
        for (i in 1 until recent.size) {
            dist += Vec2.distance(recent[i - 1].first, recent[i].first)
            if (dist >= 1.6f) return true
        }
        return false
    }

    fun trigger(pos: Vec2): Boolean {
        if (!canTrigger(pos)) return false
        replay.clear()
        for (p in recent) {
            val t = (ReplaySeconds - (clock - p.second)).coerceIn(0f, ReplaySeconds)
            if (replay.isEmpty() || t > replay.last().second) replay.add(p.first to t)
        }
        replay[replay.lastIndex] = pos to ReplaySeconds
        earned = 0; used++; remaining = ReplaySeconds
        return true
    }

    fun distracts(enemy: Vec2, player: Vec2, arena: ArenaLayout?): Boolean {
        if (!isActive) return false
        val decoy = position
        val toPlayer = Vec2.distanceSquared(enemy, player)
        val toEcho = Vec2.distanceSquared(enemy, decoy)
        return toPlayer > 2.25f && toEcho < 64f && toEcho + 2f < toPlayer && (arena == null || !arena.blocks(enemy, decoy))
    }

    companion object {
        const val KillsRequired = 8
        const val UsesPerRun = 2
        const val ReplaySeconds = 3f
    }
}

interface RunCallbacks {
    fun onShot(
        from: Vec2,
        to: Vec2,
        styleId: Int,
        beamColorHex: String? = null,
        thickness: Float = 1.0f,
        soundPitch: Float = 1.0f,
        isCrit: Boolean = false,
    )
    fun onEnemyDefeated(at: Vec2, boss: Boolean, armored: Boolean)
    fun onPlayerDamaged(amount: Float, isHeavy: Boolean = false)
    fun onLevelUp(level: Int)
    fun onItemPickedUp(kind: ActorKind, at: Vec2)
    fun onCellCollected(recipeId: Int, upgraded: Boolean)
    fun onBossTelegraph(center: Vec2) {}
    fun onBossSlammed(center: Vec2)
    fun onBaseBeam(from: Vec2, fromY: Float, to: Vec2, hex: String, thickness: Float) {}
    fun onBaseRing(at: Vec2, radius: Float, r: Float, g: Float, b: Float) {}
    fun onBaseUnderAttack() {}
    fun onBaseBuildingDestroyed(title: String, isHq: Boolean) {}
    fun onOreDeposited(amount: Int) {}
}

class RunSimulation(
    val catalog: Catalog,
    profile: Profile,
    val mode: RunMode,
    val biome: Int,
    seed: Int,
    val gateRank: Int = 0,
    val arena: ArenaLayout? = null,
    val spawnLayout: ArenaLayout? = arena,
    var callbacks: RunCallbacks? = null
) {
    private val formations = arrayOf(
        arrayOf(ActorKind.Armored, ActorKind.Fast),
        arrayOf(ActorKind.Fast, ActorKind.Fast),
        arrayOf(ActorKind.Enemy, ActorKind.Armored, ActorKind.Fast)
    )
    private val vehicleTime = floatArrayOf(10f, 8f, 12f, 15f)
    private val vehicleSpeed = floatArrayOf(4f, 6f, 1.5f, 2.5f)
    private val vehicleFire = floatArrayOf(0.3f, 0.15f, 0.45f, 0.35f)
    private val rng = java.util.Random(seed.toLong())

    val runId: String = UUID.randomUUID().toString().replace("-", "")
    val hero: HeroSpec = catalog.heroes.firstOrNull { it.id == profile.selected } ?: catalog.heroes.first()
    val weapon: WeaponSpec = ArsenalCatalog.byId(profile.equippedWeapon)
    val weaponLevel: Int = profile.weaponLevel(weapon.id)
    val loadout = RunLoadout(catalog, hero, profile.stats)
    val base = BaseSystem(arena, catalog.bounds)
    val growth = RunGrowth()
    val echo = RunEcho()
    val enemies = mutableListOf<Actor>()
    val items = mutableListOf<Actor>()
    val offers = mutableListOf<Int>()

    var position: Vec2 = Vec2.Zero; private set
    var heading: Vec2 = Vec2.UnitY; private set
    var elapsed: Float = 0f; private set
    var score: Int = 0; private set
    var kills: Int = 0; private set
    var collected: Int = 0; private set
    var combo: Int = 0; private set
    var vehicleKind: Int = 0; private set
    var vehicleRemaining: Float = 0f; private set
    var paused: Boolean = false
    var choosing: Boolean = false; private set
    var finished: Boolean = false; private set
    var cleared: Boolean = false; private set

    private var seq = 0
    private var waves = 0
    private var shotSeq = 0
    private var nextSpawn = 0.35f
    private var nextShot = 0.15f
    private var comboRemaining = 0f
    private var nextEvent = 15f
    private var nextBossAt = 45f
    private var bossesDefeated = 0
    private var synthOrCellUses = 0
    private var combo10Counted = 0
    private var tacticalUses = 0
    private var bossSpawnedOnce = false
    private var settled = false
    private var graceTimer = 0f
    private var lastContactFeedbackAt = -1f
    private var wavePending = false
    private var waveDelay = 0f
    private var pendingSpawn = Vec2.Zero
    private var previousSpawn: ArenaSpawn? = null
    private val corners = mutableListOf<Pair<Vec2, Float>>()

    val level: Int get() = growth.level
    val experience: Int get() = growth.points
    val experienceTarget: Int get() = growth.required
    val focus: RunFocus get() = growth.focus
    val incomingWave: Vec2? get() = if (wavePending) pendingSpawn else null
    val incomingWaveTime: Float get() = if (wavePending) max(0f, waveDelay) else 0f
    val activeBoss: Actor? get() = enemies.firstOrNull { it.isBoss }

    init {
        // Spawn hero cleanly in front of the Construction Yard HQ on the flat Base Apron
        position = free(Vec2(0f, 3.2f), 0.43f, catalog.bounds)
        val supply = spawnLayout?.spawns?.filter { it.role == 2 }.orEmpty()
        for (i in 0 until 96) {
            val r = if (i < 16) 24f else catalog.bounds - 3f
            var loc = Vec2(range(r), range(r))
            if (loc.lengthSquared() < 256f) loc = Vec2(loc.x + (if (loc.x >= 0f) 16f else -16f), loc.y)
            if (i >= 16 && i < 16 + supply.size) loc = supply[i - 16].point
            addItem(ActorKind.Crate, loc)
        }
    }

    fun fireSuperweapon(): Boolean {
        if (finished || paused || choosing) return false
        val target = activeBoss?.position
            ?: enemies.minByOrNull { Vec2.distanceSquared(it.position, base.hq.position) }?.position
            ?: position
        return base.fireSuperweapon(
            targetPos = target,
            enemies = enemies,
            onBeam = { f, fy, t, hex, th -> callbacks?.onBaseBeam(f, fy, t, hex, th) },
            onRing = { at, rad, r, g, b -> callbacks?.onBaseRing(at, rad, r, g, b) },
            onHitEnemy = { e, dmg -> hitEnemy(e, dmg) },
        )
    }

    fun grantGrace(seconds: Float = 0.45f) {
        graceTimer = max(graceTimer, seconds)
    }

    fun step(dtRaw: Float, dirRaw: Vec2) {
        if (!dtRaw.isFinite() || dtRaw <= 0f) return
        val dir = if (dirRaw.x.isFinite() && dirRaw.y.isFinite()) dirRaw else Vec2.Zero
        var rem = min(dtRaw, 0.25f)
        while (rem > 0f && !finished && !paused && !choosing) {
            val slice = min(rem, 0.05f)
            stepSlice(slice, dir)
            rem -= slice
        }
    }

    private fun stepSlice(dt: Float, dirIn: Vec2) {
        elapsed += dt
        if (graceTimer > 0f) graceTimer = max(0f, graceTimer - dt)
        if ((mode == RunMode.Sprint && elapsed >= EconomyRules.SprintSeconds) ||
            (mode == RunMode.Gate && elapsed >= EconomyRules.GateSeconds)
        ) {
            finished = true
            return
        }
        val st = loadout.stats
        loadout.health = min(st.health, loadout.health + st.regen * dt)
        comboRemaining -= dt
        if (comboRemaining <= 0f) combo = 0
        val dir = if (dirIn.lengthSquared() > 1f) dirIn.normalized() else dirIn
        if (dir.lengthSquared() >= 0.04f) heading = dir.normalized()
        if (vehicleRemaining > 0f) vehicleRemaining = max(0f, vehicleRemaining - dt)
        val boost = if (vehicleRemaining > 0f) vehicleSpeed[vehicleKind] else 0f
        val moveVec = dir * (dt * (6f + st.speed + boost))
        corners.clear()
        val nextPos = if (arena == null) position + moveVec else arena.move(position, moveVec, 0.43f, corners)
        position = clamp(nextPos, catalog.bounds)
        echo.step(dt, position, corners)
        val stage = level / 5
        tickWave(dt, stage)
        // Repeating escalating bosses in Endless mode; one-shot boss in Sprint/Gate
        val canSpawnBoss = when (mode) {
            RunMode.Endless -> elapsed >= nextBossAt && activeBoss == null
            else -> elapsed >= 45f && !bossSpawnedOnce
        }
        if (canSpawnBoss) spawnBoss(stage + bossesDefeated * 2)
        updateCombat(dt, stage)
        base.step(
            dt = dt,
            enemies = enemies,
            heroPos = position,
            heroLoadout = loadout,
            onBeam = { f, fy, t, hex, th -> callbacks?.onBaseBeam(f, fy, t, hex, th) },
            onRing = { at, rad, r, g, b -> callbacks?.onBaseRing(at, rad, r, g, b) },
            onHitEnemy = { e, dmg -> hitEnemy(e, dmg) },
            onOreDeposited = { amt -> callbacks?.onOreDeposited(amt) },
        )
        if (loadout.health <= 0f || !base.hq.isAlive || cleared) {
            finished = true
            return
        }
        updateItems(dt)
        if (cleared) {
            finished = true
            return
        }
        if (growth.tryAdvance(elapsed)) {
            if (level / 5 > stage) {
                for (e in enemies) { val b = if (e.isBoss) 4f else 1f; e.health += b; e.maximum += b }
                waves = 3
                nextSpawn = min(nextSpawn, 0.6f)
            }
            callbacks?.onLevelUp(level)
            rollOffers()
        }
    }

    fun noteCraftedSynth() {
        synthOrCellUses++
    }

    fun triggerEcho(): Boolean {
        val ok = !finished && !paused && !choosing && echo.trigger(position)
        if (ok) tacticalUses++
        return ok
    }

    fun choose(slot: Int): Boolean {
        if (!choosing || slot !in offers.indices) return false
        val id = offers[slot]
        loadout.addAbility(id)
        growth.chooseFocus(RunGrowth.abilityFocus(id))
        choosing = false
        grantGrace(0.45f)
        return true
    }

    fun settle(profile: Profile): RunReward {
        val safeGate = gateRank.coerceIn(0, profile.gateWins.lastIndex.coerceAtLeast(0))
        val firstGate = mode == RunMode.Gate && cleared && profile.gateWins[safeGate] == 0L
        val reward = EconomyRules.settlement(mode, elapsed, kills, collected, score, safeGate, cleared, firstGate)
        if (settled) return reward
        settled = true
        if (reward.hunterXp > 0) profile.addHunterExperience(reward.hunterXp)
        if (mode == RunMode.Endless) profile.best = max(profile.best, score.toLong())
        if (mode == RunMode.Sprint) profile.sprintBest = max(profile.sprintBest, score.toLong())
        if (mode == RunMode.Gate && cleared) profile.gateWins[safeGate]++
        profile.credits += reward.credits
        profile.weaponParts += reward.weaponParts
        profile.bpXp += reward.bpXp
        profile.runs++
        profile.kills += kills
        if (reward.countsForQuests) {
            profile.questProgress[0] += kills
            profile.questProgress[1] += 1
            profile.questProgress[2] += score
            profile.addBpMission(BattlePassCatalog.MISSION_KILLS, kills.toLong())
            profile.addBpMission(BattlePassCatalog.MISSION_BOSSES, bossesDefeated.toLong())
            profile.addBpMission(BattlePassCatalog.MISSION_RUNS, 1L)
            profile.addBpMission(BattlePassCatalog.MISSION_SYNTH, synthOrCellUses.toLong())
            profile.addBpMission(BattlePassCatalog.MISSION_COMBO10, combo10Counted.toLong())
            profile.addBpMission(BattlePassCatalog.MISSION_TACTICAL, tacticalUses.toLong())
        }
        return reward
    }

    private fun pickSpawn(): ArenaSpawn? {
        val sp = spawnLayout?.spawns ?: return null
        val desired = when (focus) {
            RunFocus.Assault -> 0
            RunFocus.Endurance -> 1
            RunFocus.Scavenge -> 2
            RunFocus.Neutral -> -1
        }
        var best: ArenaSpawn? = null
        var bestScore = Float.NEGATIVE_INFINITY
        for (c in sp) {
            val dVec = c.point - position
            val d2 = dVec.lengthSquared()
            if (d2 < 81f || d2 > 900f) continue
            val d = sqrt(d2)
            val front = Vec2.dot(heading, dVec * (1f / d))
            val dirBonus = when (focus) {
                RunFocus.Assault -> front * 3.25f
                RunFocus.Endurance -> (1f - abs(front)) * 3.25f
                RunFocus.Scavenge -> -front * 1.8f
                RunFocus.Neutral -> 0f
            }
            val sc = -abs(d - 14f) * 0.42f + dirBonus + (if (c.role == desired) 6.5f else 0f) -
                (if (c == previousSpawn) 3.5f else 0f) + rng.nextFloat() * 0.85f
            if (sc > bestScore) { bestScore = sc; best = c }
        }
        return best
    }

    private fun tickWave(dt: Float, stage: Int) {
        nextSpawn -= dt
        if (wavePending) {
            waveDelay -= dt
            if (waveDelay > 0f) return
            wavePending = false
            if (Vec2.distanceSquared(pendingSpawn, position) >= 49f && enemies.size < 42) spawnWave(stage, pendingSpawn)
            return
        }
        if (nextSpawn > 0f || enemies.size >= 42) return
        nextSpawn = max(0.32f, (1.15f - elapsed / 150f) * 0.94f.pow(min(stage, 8)))
        val pt = pickSpawn()
        if (pt == null) {
            // Procedural spawn-ring fallback on expanded 224x224m maps so waves NEVER stall far from center!
            spawnWave(stage, null)
            return
        }
        previousSpawn = pt
        pendingSpawn = pt.point
        waveDelay = max(0.38f, 0.65f - stage * 0.04f)
        nextSpawn = max(nextSpawn, waveDelay + 0.05f)
        wavePending = true
    }

    private fun spawnWave(stage: Int, entry: Vec2?) {
        waves++
        val roll = rng.nextDouble()
        val form = if (stage > 0 && waves % 4 == 0) formations[(stage + waves / 4 - 2).coerceAtLeast(0) % formations.size]
        else arrayOf(if (roll < 0.25) ActorKind.Armored else if (roll < 0.5125) ActorKind.Fast else ActorKind.Enemy)
        val baseAngle = rng.nextDouble() * PI * 2.0
        val count = min(form.size, 42 - enemies.size)
        for (i in 0 until count) {
            val angle = baseAngle + (i - (count - 1) * 0.5) * 0.42
            val off = Vec2(cos(angle).toFloat(), sin(angle).toFloat()) * 12f
            val kind = form[i]
            var sp = if (entry != null) entry + (off * (1f / 12f)) * (if (i == 0) 0f else 1.1f) else position + off
            sp = free(clamp(sp, catalog.bounds + 4f), 0.36f, catalog.bounds + 4f)
            if (entry != null && Vec2.distanceSquared(sp, position) < 36f) continue
            val hp = ((if (kind == ActorKind.Armored) 3 else 1) + stage + (if (mode == RunMode.Gate) gateRank else 0)).toFloat()
            enemies.add(Actor(++seq, kind, sp, hp, hp))
        }
    }

    private fun spawnBoss(stage: Int) {
        bossSpawnedOnce = true
        nextBossAt = elapsed + 65f
        val bp = BossRules.forBiome(biome)
        val pt = pickSpawn()?.point ?: (position + Vec2(9f, 0f))
        val pos = free(clamp(pt, catalog.bounds), 0.36f, catalog.bounds)
        val hp = bp.health(stage, if (mode == RunMode.Gate) gateRank else -1).toFloat()
        val boss = Actor(++seq, bp.kind, pos, hp, hp)
        boss.nextPulse = elapsed + min(2.5f, bp.cooldown)
        enemies.add(boss)
    }

    private fun updateCombat(dt: Float, stage: Int) {
        val turretRangeBonus = if (vehicleRemaining > 0f && vehicleKind == 2) 1.6f else 0f
        val weaponRange = weapon.rangeAt(weaponLevel)
        val maxRange = (4.6f + level * 0.3f + loadout.stats.reach + turretRangeBonus + weaponRange).coerceAtLeast(3.2f)
        var bestRange = maxRange
        var nearest: Actor? = null
        val inRangeTargets = ArrayList<Pair<Actor, Float>>(8)
        val bp = BossRules.forBiome(biome)
        // Lightweight pairwise enemy separation so swarms spread naturally instead of stacking on 1 pixel
        val enCount = enemies.size
        for (i in 0 until enCount) {
            val a = enemies[i]
            if (a.isBoss) continue
            var sepX = 0f
            var sepY = 0f
            for (j in 0 until enCount) {
                if (i == j) continue
                val b = enemies[j]
                val dx = a.position.x - b.position.x
                val dy = a.position.y - b.position.y
                val d2 = dx * dx + dy * dy
                if (d2 > 1e-5f && d2 < 0.45f) {
                    val inv = (0.67f - sqrt(d2)) / sqrt(d2)
                    sepX += dx * inv
                    sepY += dy * inv
                }
            }
            if (sepX != 0f || sepY != 0f) {
                val push = Vec2(sepX, sepY) * min(1f, dt * 2.2f)
                a.position = clamp(if (arena == null) a.position + push else arena.move(a.position, push, 0.36f), catalog.bounds + 3f)
            }
        }
        val raiderThreshold = if (base.assaultActiveTimer > 0f) 55 else 35
        for (a in enemies) {
            if (a.hitFlash > 0f) a.hitFlash = max(0f, a.hitFlash - dt)
            val heroDistSq = Vec2.distanceSquared(a.position, position)
            val isRaider = !a.isBoss && (a.id % 100) < raiderThreshold && heroDistSq > 20.25f
            val baseTargetStruct = if (isRaider || (a.isBoss && heroDistSq > 144f)) base.nearestAliveStructure(a.position) else null
            val target = when {
                baseTargetStruct != null -> baseTargetStruct.position
                !a.isBoss && echo.distracts(a.position, position, arena) -> echo.position
                else -> position
            }
            val off = target - a.position
            val dist = off.length()
            val speed = if (a.isBoss) bp.moveSpeed else if (a.kind == ActorKind.Fast) 3.8f else if (a.kind == ActorKind.Armored) 1.3f else 2f
            val wallSlow = base.wallSlowFactor(a.position)
            if (dist > 0.01f && !a.telegraphActive) {
                val stride = min(dist, dt * wallSlow * (speed + min(elapsed / 90f, 2f)) * (1f + min(0.65f, stage * 0.065f)))
                a.position = if (arena == null) a.position + off * (stride / dist) else arena.steer(a.position, target, stride, 0.36f)
            }
            // Melee damage to nearest Base building / Construction Yard
            val nearStruct = baseTargetStruct ?: base.nearestAliveStructure(a.position)
            if (nearStruct != null && nearStruct.isAlive) {
                val reach = if (nearStruct.isHq) 2.25f else 1.65f
                if (Vec2.distanceSquared(a.position, nearStruct.position) <= reach * reach) {
                    val structDps = when {
                        a.isBoss -> 28f
                        a.kind == ActorKind.Armored -> 18f
                        a.kind == ActorKind.Fast -> 12f
                        else -> 10f
                    }
                    base.damageStructure(
                        b = nearStruct,
                        amount = structDps * dt,
                        onAlert = { callbacks?.onBaseUnderAttack() },
                        onDestroyed = { destroyed ->
                            callbacks?.onBaseRing(destroyed.position, if (destroyed.isHq) 5.5f else 3.0f, 1.0f, 0.30f, 0.14f)
                            callbacks?.onBaseBuildingDestroyed(destroyed.type.title, destroyed.isHq)
                        },
                    )
                }
            }
            val curDist = Vec2.distance(a.position, position)
            val vis = arena == null || !arena.blocks(a.position, position)
            val wasWarn = a.telegraphActive
            if (a.isBoss) {
                if (a.telegraphActive && elapsed >= a.telegraphUntil) {
                    val tg = a.telegraph
                    a.telegraphActive = false
                    a.nextPulse = elapsed + bp.cooldown
                    if (tg != null) {
                        callbacks?.onBossSlammed(tg.center)
                        val hitTarget = tg.contains(position) && (tg.shape == BossAttackShape.TargetedPulse || vis)
                        if (hitTarget) damage(bp.damage, stage, isHeavy = true)
                        // Boss slam also damages any Base structure caught in telegraph!
                        if (base.hq.isAlive && tg.contains(base.hq.position)) {
                            base.damageStructure(base.hq, bp.damage * 2.2f, { callbacks?.onBaseUnderAttack() }) { d ->
                                callbacks?.onBaseBuildingDestroyed(d.type.title, d.isHq)
                            }
                        }
                        for (sl in base.slots) {
                            val sb = sl.building ?: continue
                            if (sb.isAlive && tg.contains(sb.position)) {
                                base.damageStructure(sb, bp.damage * 2.2f, { callbacks?.onBaseUnderAttack() }) { d ->
                                    callbacks?.onBaseRing(d.position, 3.0f, 1.0f, 0.30f, 0.14f)
                                    callbacks?.onBaseBuildingDestroyed(d.type.title, d.isHq)
                                }
                            }
                        }
                    }
                } else if (!a.telegraphActive && elapsed >= a.nextPulse && vis && curDist <= bp.triggerRadius) {
                    val tg = BossRules.telegraph(bp, a.position, position)
                    a.telegraph = tg
                    a.telegraphUntil = elapsed + bp.windup
                    a.telegraphActive = true
                    callbacks?.onBossTelegraph(tg.center)
                }
            }
            if (vis && curDist < 0.9f && !wasWarn && !a.telegraphActive)
                damage(dt * (if (a.isBoss) 24f else 12f), stage, isHeavy = false)
            if (vis && curDist < maxRange) {
                inRangeTargets.add(a to curDist)
                if (curDist < bestRange) { nearest = a; bestRange = curDist }
            }
        }
        nextShot -= dt
        if (nearest == null || nextShot > 0f || loadout.health <= 0f) return
        val veh = if (vehicleRemaining > 0f) vehicleFire[vehicleKind] else 0f
        val rateMult = weapon.fireRateAt(weaponLevel).coerceIn(0.6f, 2.4f)
        val fireFloor = if (vehicleRemaining > 0f && vehicleKind == 2) 0.11f else 0.12f
        val baseInterval = max(0.20f, 0.68f - loadout.stats.power * 0.055f - veh)
        nextShot = max(fireFloor, baseInterval / rateMult)

        val pellets = weapon.pellets.coerceIn(1, 4)
        val targetsToHit = if (pellets <= 1 || inRangeTargets.size <= 1) {
            listOf(nearest)
        } else {
            inRangeTargets.sortedBy { it.second }.take(pellets).map { it.first }
        }
        val critChance = weapon.critAt(weaponLevel)
        val wpnDmgMult = weapon.damageAt(weaponLevel)
        val style = shotStyle()
        val mechBlast = if (vehicleRemaining > 0f && vehicleKind == 3) 1 else 0
        val totalBlast = loadout.stats.blast + mechBlast + weapon.blastAt(weaponLevel)

        for (idx in targetsToHit.indices) {
            val tgt = targetsToHit[idx]
            if (tgt.health <= 0f) continue
            val shotTarget = tgt.position
            val isCrit = rng.nextFloat() < critChance
            val dmg = loadout.attackDamage * wpnDmgMult * (if (isCrit) 1.75f else 1.0f)
            val colorHex = if (isCrit) "#FFF3B0" else weapon.beamColor
            val thick = weapon.beamThickness * (if (isCrit) 1.32f else 1.0f) * (if (style >= 110) 1.22f else 1.0f)
            callbacks?.onShot(position, shotTarget, style, colorHex, thick, weapon.soundPitch, isCrit)
            hitEnemy(tgt, dmg)
            if (totalBlast > 0) {
                val blastDmg = dmg * 0.62f
                for (i in enemies.lastIndex downTo 0) {
                    if (i >= enemies.size) continue
                    val e = enemies[i]
                    if (e != tgt && Vec2.distance(e.position, shotTarget) < 1.5f + totalBlast * 0.4f &&
                        (arena == null || !arena.blocks(shotTarget, e.position))
                    ) hitEnemy(e, blastDmg)
                }
            }
        }
    }

    private fun shotStyle(): Int {
        val normal = loadout.ranks.keys.filter { it < 110 }.sorted()
        val fused = loadout.ranks.keys.filter { it >= 110 }.sorted()
        val s = shotSeq++
        if (fused.isEmpty()) return if (normal.isEmpty()) -1 else normal[s % normal.size]
        if (normal.isEmpty()) return fused[s % fused.size]
        return if (s % 2 == 0) fused[(s / 2) % fused.size] else normal[(s / 2) % normal.size]
    }

    private fun hitEnemy(a: Actor, customDamage: Float = loadout.attackDamage) {
        if (a.health <= 0f) return
        a.health -= customDamage
        a.hitFlash = 0.16f
        if (a.health > 0f) return
        enemies.remove(a)
        kills++
        echo.addKill()
        growth.registerKill(a.isBoss, a.kind == ActorKind.Armored)
        loadout.earnCharge(2)
        base.earnOre(if (a.isBoss) 120 else if (a.kind == ActorKind.Armored) 14 else 7)
        award(if (a.isBoss) 1500 else 100)
        callbacks?.onEnemyDefeated(a.position, a.isBoss, a.kind == ActorKind.Armored)
        addItem(ActorKind.Experience, a.position)
        if (a.isBoss) {
            bossesDefeated++
            if (mode == RunMode.Endless) {
                nextBossAt = elapsed + 60f
                echo.refreshUse()
            }
            repeat(8) { addItem(ActorKind.Experience, a.position + Vec2(range(2f), range(2f))) }
        }
        val dropChance = if (a.isBoss) 0.55f else if (a.kind == ActorKind.Armored) 0.08f else 0.03f
        if (rng.nextFloat() < dropChance) {
            val cell = addItem(ActorKind.FusionCell, a.position)
            cell.variant = catalog.recipes[rng.nextInt(catalog.recipes.size)].id
        }
        if (mode == RunMode.Gate && a.isBoss) cleared = true
    }

    private fun updateItems(dt: Float) {
        if (elapsed >= nextEvent) {
            nextEvent += 20f
            val vehCount = items.count { it.kind == ActorKind.Vehicle }
            if (rng.nextFloat() < 0.55f && vehCount < 3) {
                // Guarantee event vehicle spawns at least 3.8m away so it doesn't silently auto-mount on frame 0
                val ang = rng.nextDouble() * PI * 2.0
                val dist = 4.2f + rng.nextFloat() * 4.5f
                val vPos = clamp(position + Vec2(cos(ang).toFloat(), sin(ang).toFloat()) * dist, catalog.bounds)
                val v = addItem(ActorKind.Vehicle, vPos)
                v.variant = rng.nextInt(4)
            } else {
                repeat(10) {
                    val ang = rng.nextDouble() * PI * 2.0
                    val dist = 3.2f + rng.nextFloat() * 4.2f
                    addItem(ActorKind.Experience, clamp(position + Vec2(cos(ang).toFloat(), sin(ang).toFloat()) * dist, catalog.bounds))
                }
            }
        }
        // Keep item list bounded in long Endless runs so performance stays locked at 60 FPS
        if (items.size > 140) {
            var removed = 0
            for (i in 0 until items.size) {
                if (items[i].kind == ActorKind.Experience && Vec2.distanceSquared(items[i].position, position) > 900f) {
                    items.removeAt(i)
                    if (++removed >= 12 || items.size <= 130) break
                }
            }
        }
        val turboMagnet = if (vehicleRemaining > 0f && vehicleKind == 1) 2.2f else 0f
        val effMagnet = loadout.stats.magnet + turboMagnet
        val crateRange = 1f + level * 0.12f
        val maxCheckDist = max(max(effMagnet, crateRange), 1.5f)
        val maxCheckSq = maxCheckDist * maxCheckDist
        for (i in items.lastIndex downTo 0) {
            if (i >= items.size) continue
            val a = items[i]
            val off = position - a.position
            val d2 = off.lengthSquared()
            // Skip expensive obstacle raycasts for distant items!
            if (d2 > maxCheckSq) continue
            val dist = sqrt(d2)
            when {
                a.kind == ActorKind.Crate && dist < crateRange -> {
                    if (arena != null && arena.blocks(a.position, position)) continue
                    items.removeAt(i)
                    callbacks?.onItemPickedUp(ActorKind.Crate, a.position)
                    addItem(ActorKind.Experience, a.position)
                    for (e in enemies.lastIndex downTo 0) {
                        if (e >= enemies.size) continue
                        val enemy = enemies[e]
                        if (Vec2.distance(enemy.position, a.position) < 2.2f &&
                            (arena == null || !arena.blocks(a.position, enemy.position))
                        ) hitEnemy(enemy)
                    }
                    award(50)
                    base.earnOre(10)
                }
                a.kind == ActorKind.Vehicle && dist < 1.4f -> {
                    if (arena != null && arena.blocks(a.position, position)) continue
                    val nextKind = a.variant.coerceIn(0, 3)
                    val nextDur = vehicleTime[nextKind]
                    // Don't accidentally overwrite a much longer remaining active vehicle
                    if (vehicleRemaining <= 2.5f || nextDur >= vehicleRemaining) {
                        vehicleKind = nextKind
                        vehicleRemaining = nextDur
                        tacticalUses++
                        items.removeAt(i)
                        callbacks?.onItemPickedUp(ActorKind.Vehicle, a.position)
                    }
                }
                a.kind == ActorKind.Experience || a.kind == ActorKind.FusionCell -> {
                    val isCell = a.kind == ActorKind.FusionCell
                    if (dist < (if (isCell) 0.85f else 0.70f)) {
                        if (arena != null && arena.blocks(a.position, position)) continue
                        items.removeAt(i)
                        callbacks?.onItemPickedUp(a.kind, a.position)
                        if (isCell) {
                            val upg = loadout.pickUpCell(a.variant)
                            synthOrCellUses++
                            callbacks?.onCellCollected(a.variant, upg)
                        } else {
                            growth.registerShard()
                            collected++
                            loadout.earnCharge(1)
                            award(20)
                        }
                    } else if (dist < effMagnet && dist > 1e-4f) {
                        val step = off * min(1f, dt * (if (isCell) 8f else 9.5f) / dist)
                        a.position = if (arena == null) a.position + step else arena.move(a.position, step, 0.19f)
                    }
                }
            }
        }
    }

    private fun rollOffers() {
        offers.clear()
        offerFrom(RunFocus.Assault)
        offerFrom(RunFocus.Endurance)
        offerFrom(RunFocus.Scavenge)
        while (offers.size < 3 && offerFrom(RunFocus.Neutral)) {}
        choosing = offers.isNotEmpty()
    }

    private fun offerFrom(f: RunFocus): Boolean {
        var total = 0
        var picked = -1
        for (i in catalog.abilities.indices) {
            val r = catalog.abilities[i].rarity
            if (!loadout.canAddAbility(i) || offers.contains(i) ||
                (f != RunFocus.Neutral && RunGrowth.abilityFocus(i) != f) ||
                (level < 3 && r == 2)
            ) continue
            // Boost modules that complete an auto-synergy or Fusion Lab recipe with currently owned abilities!
            val completesAuto = (i == 0 && loadout.rank(3) > 0 && loadout.rank(100) == 0) ||
                (i == 3 && loadout.rank(0) > 0 && loadout.rank(100) == 0) ||
                (i == 1 && loadout.rank(2) > 0 && loadout.rank(101) == 0) ||
                (i == 2 && loadout.rank(1) > 0 && loadout.rank(101) == 0)
            val completesRecipe = catalog.recipes.any { rec ->
                rec.ingredients.contains(i) && rec.ingredients.any { ing -> ing != i && loadout.rank(ing) > 0 }
            }
            val w = when {
                completesAuto || completesRecipe -> 14
                r == 2 -> 5
                r == 1 -> 6
                else -> 7
            }
            total += w
            if (rng.nextInt(total) < w) picked = i
        }
        if (picked < 0) return false
        offers.add(picked)
        return true
    }

    private fun addItem(kind: ActorKind, pos: Vec2): Actor {
        val a = Actor(++seq, kind, free(pos, 0.19f, catalog.bounds))
        items.add(a)
        return a
    }

    private fun damage(value: Float, stage: Int, isHeavy: Boolean = false) {
        if (graceTimer > 0f) return
        val mechArmor = if (vehicleRemaining > 0f && vehicleKind == 3) 0.18f else 0f
        val totalArmor = min(0.75f, loadout.stats.armor + mechArmor)
        val applied = value * (1f + 0.16f * sqrt(stage.toFloat())) * (1f - totalArmor)
        loadout.health = max(0f, loadout.health - applied)
        if (applied > 0f && (isHeavy || elapsed - lastContactFeedbackAt >= 0.30f)) {
            lastContactFeedbackAt = elapsed
            callbacks?.onPlayerDamaged(applied, isHeavy)
        }
    }

    private fun award(value: Int) {
        val prev = combo
        combo = min(combo + 1, 20)
        if (prev < 10 && combo >= 10) combo10Counted++
        comboRemaining = 3f
        val pts = value * (1 + combo / 5) * (1f + loadout.scoreBonus * 0.1f)
        score = min(Int.MAX_VALUE.toDouble(), score.toDouble() + floor(pts.toDouble())).toInt()
    }

    private fun free(p: Vec2, r: Float, limit: Float) = arena?.findFree(p, r, limit) ?: p
    private fun clamp(v: Vec2, limit: Float) = Vec2(v.x.coerceIn(-limit, limit), v.y.coerceIn(-limit, limit))
    private fun range(radius: Float) = (rng.nextFloat() * 2f - 1f) * radius

    companion object {
        fun growthScale(level: Int): Float = 1f + 0.22f * (1f - exp(-max(0, level - 1) / 14f))
    }
}
