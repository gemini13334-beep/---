using System;
using System.Collections.Generic;
using System.Numerics;

namespace OneMore.Core
{
    public enum RunMode { Endless, Sprint, Gate }

    public enum ActorKind
    {
        Enemy, Fast, Armored, Overlord, Crystal, Inferno, Crate, Experience, FusionCell, Vehicle
    }

    public sealed class Actor
    {
        public readonly int Id;
        public readonly ActorKind Kind;
        public Vector2 Position;
        public float Health;
        public float Maximum;
        public int Variant;
        public float NextPulse;
        public bool TelegraphActive;
        public float TelegraphUntil;
        public BossTelegraph Telegraph;
        public bool Boss => Kind >= ActorKind.Overlord && Kind <= ActorKind.Inferno;

        internal Actor(int id, ActorKind kind, Vector2 position)
        {
            Id = id;
            Kind = kind;
            Position = position;
        }
    }

    public sealed partial class RunSimulation
    {
        private static readonly ActorKind[][] Formations =
        {
            new[] { ActorKind.Armored, ActorKind.Fast },
            new[] { ActorKind.Fast, ActorKind.Fast },
            new[] { ActorKind.Enemy, ActorKind.Armored, ActorKind.Fast }
        };
        private static readonly float[] VehicleTime = { 10, 8, 12, 15 };
        private const float MaxVehicleTime = 15f;
        private static readonly float[] VehicleSpeed = { 4f, 6f, 1.5f, 2.5f };
        private static readonly float[] VehicleFire = { .3f, .15f, .45f, .35f };
        private readonly Catalog catalog;
        private readonly ArenaLayout arena;
        private readonly ArenaLayout spawnLayout;
        private readonly CheckpointRandom spawnRandom;
        private Vector2 heading = Vector2.UnitY, pendingSpawn;
        private ArenaSpawn previousSpawn;
        private float waveDelay;
        private bool wavePending;
        private const float WarningSeconds = .65f;
        private const float PlayerRadius = .43f;
        private const float EnemyRadius = .36f;
        private readonly CheckpointRandom random;
        private readonly CheckpointRandom loot;
        private readonly List<Actor> enemies = new List<Actor>();
        private readonly List<Actor> items = new List<Actor>();
        private readonly List<int> offers = new List<int>(3);
        private readonly RunGrowth growth = new RunGrowth();
        public RunEcho Echo { get; } = new RunEcho();
        private readonly List<(Vector2 point, float fraction)> movementCorners = new List<(Vector2, float)>(3);
        private readonly CheckpointRandom upgradeRandom;
        private int sequence;
        private int waves;
        private int shotSequence;
        private int vehicleKind;
        private float vehicleRemaining;
        private float nextSpawn;
        private float nextShot;
        private float comboRemaining;
        private float nextEvent = 15f;
        private bool bossSpawned;
        private bool fusionDropAdded;
        private bool resultRecorded;
        private RunReward recordedReward;

        public RunSimulation(Catalog catalog, Profile profile, RunMode mode, int biome, int seed, int gate = 0, ArenaLayout arena = null, ArenaLayout spawnLayout = null)
            : this(catalog, mode, biome, seed, gate, arena, spawnLayout, Guid.NewGuid().ToString("N"),
                  profile.Selected, profile.Stats, true)
        {
        }

        private RunSimulation(Catalog catalog, RunMode mode, int biome, int seed, int gate,
            ArenaLayout arena, ArenaLayout spawnLayout, string runId, int hero, int[] startingStats, bool populate)
        {
            this.catalog = catalog;
            this.arena = arena != null && arena.IsValid(biome, catalog.bounds) ? arena : null;
            ArenaLayout candidateLayout = spawnLayout ?? this.arena;
            this.spawnLayout = candidateLayout != null && candidateLayout.biome == biome &&
                candidateLayout.IsValid(biome,catalog.bounds) && candidateLayout.SpawnsValid(catalog.bounds)
                ? candidateLayout : null;
            random = new CheckpointRandom(seed);
            loot = new CheckpointRandom(seed ^ 0x153b671c);
            upgradeRandom = new CheckpointRandom(seed ^ 0x528d01ab);
            spawnRandom = new CheckpointRandom(seed ^ 0x5d73c20b);
            RunId = runId;
            Mode = mode;
            Biome = biome;
            GateRank = gate;
            Hero = catalog.heroes[hero];
            Loadout = new RunLoadout(catalog, Hero, startingStats);
            if (!populate) return;
            var supplyPoints = new List<ArenaSpawn>();
            if (this.spawnLayout != null)
                foreach (var spawn in this.spawnLayout.spawns)
                    if (spawn.role == 2) supplyPoints.Add(spawn);
            for (int i = 0; i < 72; i++)
            {
                float radius = i < 12 ? 16f : catalog.bounds - 1;
                var location = new Vector2(Range(radius), Range(radius));
                if (location.LengthSquared() < 16) location.X += 6;
                if (i >= 12 && i < 12 + supplyPoints.Count)
                    location = supplyPoints[i - 12].Point;
                AddItem(ActorKind.Crate, location);
            }
        }

        public string RunId { get; }
        public RunMode Mode { get; }
        public int Biome { get; }
        public int GateRank { get; }
        public HeroSpec Hero { get; }
        public RunLoadout Loadout { get; }
        public Vector2 Position { get; private set; }
        public float Elapsed { get; private set; }
        public int Level => growth.Level;
        public int Experience => growth.Points;
        public int ExperienceTarget => growth.Required;
        public float NextUpgradeAt => growth.NextUpgradeAt;
        public RunFocus Focus => growth.Focus;
        public Vector2? IncomingWave => wavePending ? pendingSpawn : (Vector2?)null;
        public float IncomingWaveTime => wavePending ? Math.Max(0,waveDelay) : 0;
        public Vector2? LastWavePoint { get; private set; }
        public int LastWaveRole { get; private set; } = -1;
        public int Score { get; private set; }
        public int Kills { get; private set; }
        public int Collected { get; private set; }
        public int Combo { get; private set; }
        public float VehicleRemaining => Math.Max(0f, vehicleRemaining);
        public int VehicleKind => vehicleKind;
        public bool Paused { get; set; }
        public bool Choosing { get; private set; }
        public bool Finished { get; private set; }
        public bool Cleared { get; private set; }
        public IReadOnlyList<Actor> Enemies => enemies;
        public IReadOnlyList<Actor> Items => items;
        public IReadOnlyList<int> Offers => offers;
        public Actor ActiveBoss
        {
            get
            {
                foreach (var actor in enemies) if (actor.Boss) return actor;
                return null;
            }
        }
        public event Action<Vector2, Vector2, int> Fired;
        public event Action<int, bool> CellCollected;
        public event Action<Vector2, bool, bool> EnemyDefeated;
        public event Action<float> PlayerDamaged;
        public event Action<int> LeveledUp;
        public event Action<ActorKind, Vector2> ItemPickedUp;
        public event Action<Vector2> BossSlammed;

        public static float Growth(int level) => 1f + .22f * (1f - MathF.Exp(-Math.Max(0, level - 1) / 14f));
        public static int Stage(int level) => level / 5;
        public static float DropChance(bool boss, bool armored) => boss ? .55f : armored ? .08f : .03f;

        public void Step(float dt, Vector2 direction)
        {
            if (!float.IsFinite(dt) || dt <= 0)
                return;
            if (!float.IsFinite(direction.X) || !float.IsFinite(direction.Y))
                direction = Vector2.Zero;
            dt = Math.Min(dt, .25f);
            while (dt > 0 && !Finished && !Paused && !Choosing)
            {
                float slice = Math.Min(dt, .05f);
                StepSlice(slice, direction);
                dt -= slice;
            }
        }

        private void StepSlice(float dt, Vector2 direction)
        {
            Elapsed += dt;
            if ((Mode == RunMode.Sprint && Elapsed >= InterfaceRules.SprintSeconds) ||
                (Mode == RunMode.Gate && Elapsed >= InterfaceRules.GateSeconds))
            {
                Finished = true;
                return;
            }
            var stats = Loadout.Stats;
            Loadout.Health = Math.Min(stats.health, Loadout.Health + stats.regen * dt);
            if ((comboRemaining -= dt) <= 0) Combo = 0;
            if (direction.LengthSquared() > 1) direction = Vector2.Normalize(direction);
            if (direction.LengthSquared() >= .04f) heading = Vector2.Normalize(direction);
            if (vehicleRemaining > 0) vehicleRemaining -= dt;
            float boost = vehicleRemaining > 0 ? VehicleSpeed[vehicleKind] : 0f;
            Vector2 movement = direction * dt * (6f + stats.speed + boost);
            movementCorners.Clear();
            Position = Clamp(arena == null ? Position + movement : arena.Move(Position, movement, PlayerRadius, movementCorners),
                catalog.bounds);
            Echo.Step(dt, Position, movementCorners);
            int stage = Stage(Level);
            TickWave(dt,stage);
            if (Elapsed >= 45 && !bossSpawned)
                SpawnBoss(stage);
            UpdateCombat(dt, stage);
            if (Loadout.Health <= 0 || Cleared)
            {
                Finished = true;
                return;
            }
            UpdateItems(dt);
            TrimFusionDrops();
            if (Cleared)
            {
                Finished = true;
                return;
            }
            if (growth.TryAdvance(Elapsed))
            {
                if (Stage(Level) > stage)
                {
                    foreach (Actor actor in enemies) Strengthen(actor);
                    waves = 3;
                    nextSpawn = Math.Min(nextSpawn, .6f);
                }
                LeveledUp?.Invoke(Level);
                RollOffers();
            }
        }

        public bool TriggerEcho() => !Finished && !Paused && !Choosing && Echo.Trigger(Position);

        public void Choose(int slot)
        {
            if (!Choosing || slot < 0 || slot >= offers.Count) return;
            int id = offers[slot];
            Loadout.AddAbility(id);
            growth.ChooseFocus(RunGrowth.AbilityFocus(id));
            Choosing = false;
        }

        public RunReward QuoteReward(Profile profile)
        {
            if (resultRecorded) return recordedReward;
            return EconomyRules.Settlement(Mode, Elapsed, Kills, Collected, Score, GateRank, Cleared,
                Mode == RunMode.Gate && Cleared && profile.GateWins[GateRank] == 0);
        }

        public bool TryRecordResult(Profile profile, Func<bool> save, out RunReward reward)
        {
            if (!Finished) throw new InvalidOperationException("Run must end before its result is recorded.");
            if (!resultRecorded && string.Equals(profile.LastSettledRunId, RunId, StringComparison.Ordinal))
            {
                reward = default;
                return true;
            }
            reward = QuoteReward(profile);
            if (resultRecorded) return true;
            string previouslySettled = profile.LastSettledRunId;
            long best = profile.Best, sprint = profile.SprintBest, credits = profile.Credits, runs = profile.Runs, kills = profile.Kills;
            int level = profile.HunterLevel, xp = profile.HunterXp, points = profile.Points;
            long[] quests = (long[])profile.QuestProgress.Clone();
            bool gate = Mode == RunMode.Gate && Cleared;
            long wins = gate ? profile.GateWins[GateRank] : 0;
            if (reward.HunterXp > 0) profile.AddHunterExperience(reward.HunterXp);
            if (Mode == RunMode.Endless) profile.Best = Math.Max(profile.Best, Score);
            if (Mode == RunMode.Sprint) profile.SprintBest = Math.Max(profile.SprintBest, Score);
            if (gate) profile.GateWins[GateRank] = EconomyRules.AddBounded(wins, 1);
            profile.Credits = EconomyRules.AddBounded(credits, reward.Credits);
            profile.Runs = EconomyRules.AddBounded(runs, 1);
            profile.Kills = EconomyRules.AddBounded(kills, Kills);
            if (reward.CountsForQuests)
            {
                profile.QuestProgress[0] = EconomyRules.AddBounded(quests[0], Kills, EconomyRules.MaxQuestProgress);
                profile.QuestProgress[1] = EconomyRules.AddBounded(quests[1], 1, EconomyRules.MaxQuestProgress);
                profile.QuestProgress[2] = EconomyRules.AddBounded(quests[2], Score, EconomyRules.MaxQuestProgress);
            }
            profile.LastSettledRunId = RunId;
            if (save())
            {
                recordedReward = reward;
                resultRecorded = true;
                return true;
            }
            profile.LastSettledRunId = previouslySettled;
            profile.Best = best; profile.SprintBest = sprint; profile.Credits = credits;
            profile.Runs = runs; profile.Kills = kills;
            profile.HunterLevel = level; profile.HunterXp = xp; profile.Points = points;
            if (gate) profile.GateWins[GateRank] = wins;
            Array.Copy(quests, profile.QuestProgress, quests.Length);
            return false;
        }

        private void TickWave(float dt,int stage)
        {
            nextSpawn -= dt;
            if (wavePending)
            {
                waveDelay -= dt;
                if (waveDelay > 0) return;
                wavePending = false;
                // The player can run into the marked point during the warning. Cancel rather than spawning at their feet.
                if (Vector2.DistanceSquared(pendingSpawn,Position) >= 49f && enemies.Count < 100)
                    SpawnWave(stage,pendingSpawn);
                return;
            }
            if (nextSpawn > 0 || enemies.Count >= 100) return;
            nextSpawn = Math.Max(.25f, (1.1f - Elapsed / 150) * MathF.Pow(.94f, Math.Min(stage, 8)));
            ArenaSpawn point = SpawnNetwork.Pick(spawnLayout,Position,heading,Focus,previousSpawn,spawnRandom);
            if (point == null)
            {
                if (spawnLayout == null) SpawnWave(stage);
                else nextSpawn = .25f; // try again after motion; don't use an unmarked cell on authored maps
                return;
            }
            previousSpawn = point;
            pendingSpawn = point.Point;
            waveDelay = WarningSeconds;
            nextSpawn = Math.Max(nextSpawn, WarningSeconds + .1f);
            wavePending = true;
        }

        private void SpawnWave(int stage, Vector2? entry = null)
        {
            waves++;
            LastWavePoint = entry;
            LastWaveRole = entry.HasValue && previousSpawn != null ? previousSpawn.role : -1;
            double roll = random.NextDouble();
            ActorKind[] formation = stage > 0 && waves % 4 == 0
                ? Formations[(stage + waves / 4 - 2) % Formations.Length]
                : new[] { roll < .25 ? ActorKind.Armored : roll < .5125 ? ActorKind.Fast : ActorKind.Enemy };
            double baseAngle = random.NextDouble() * Math.PI * 2;
            int count = Math.Min(formation.Length, 100 - enemies.Count);
            for (int i = 0; i < count; i++)
            {
                double angle = baseAngle + (i - (count - 1) * .5) * .42;
                Vector2 offset = new Vector2((float)Math.Cos(angle), (float)Math.Sin(angle)) * 12;
                ActorKind kind = formation[i];
                Vector2 spawn = entry.HasValue ? entry.Value + (offset / 12f) * (i == 0 ? 0f : 1.1f) : Position + offset;
                spawn = Free(Clamp(spawn, catalog.bounds + 4f), EnemyRadius, catalog.bounds + 4f);
                if (entry.HasValue && Vector2.DistanceSquared(spawn, Position) < 36f) continue;
                var actor = new Actor(++sequence, kind, spawn);
                actor.Health = (kind == ActorKind.Armored ? 3 : 1) + stage + (Mode == RunMode.Gate ? GateRank : 0);
                actor.Maximum = actor.Health;
                enemies.Add(actor);
            }
        }

        private void SpawnBoss(int stage)
        {
            bossSpawned = true;
            BossProfile boss = BossRules.ForBiome(Biome);
            ArenaSpawn entry = SpawnNetwork.Pick(spawnLayout,Position,heading,Focus,previousSpawn,spawnRandom);
            Vector2 bossPoint = entry != null ? entry.Point : Position + new Vector2(9,0);
            var actor = new Actor(++sequence, boss.Kind, Free(Clamp(bossPoint, catalog.bounds), EnemyRadius, catalog.bounds));
            actor.Health = boss.Health(stage,Mode == RunMode.Gate ? GateRank : -1);
            actor.Maximum = actor.Health;
            actor.NextPulse = Elapsed + Math.Min(2.5f,boss.Cooldown);
            enemies.Add(actor);
        }

        private void UpdateCombat(float dt, int stage)
        {
            float range = 4f + Level * .3f + Loadout.Stats.reach;
            Actor nearest = null;
            BossProfile boss = BossRules.ForBiome(Biome);
            foreach (Actor actor in enemies)
            {
                Vector2 target = !actor.Boss && Echo.Distracts(actor.Position,Position,arena) ? Echo.Position : Position;
                Vector2 offset = target - actor.Position;
                float distance = offset.Length();
                float speed = actor.Boss ? boss.MoveSpeed : actor.Kind == ActorKind.Fast ? 3.8f : actor.Kind == ActorKind.Armored ? 1.3f : 2f;
                if (distance > .01f && !actor.TelegraphActive)
                {
                    float stride = Math.Min(distance, dt * (speed + Math.Min(Elapsed / 90, 2f)) * (1f + Math.Min(.65f, stage * .065f)));
                    actor.Position = arena == null ? actor.Position + offset / distance * stride
                        : arena.Steer(actor.Position, target, stride, EnemyRadius);
                }
                // Contact, pulse damage and targeting must all use the post-movement position.
                distance = Vector2.Distance(actor.Position, Position);
                bool visible = arena == null || !arena.Blocks(actor.Position, Position);
                bool wasWarning = actor.TelegraphActive;
                if (actor.Boss)
                {
                    if (actor.TelegraphActive && Elapsed >= actor.TelegraphUntil)
                    {
                        actor.TelegraphActive = false;
                        actor.NextPulse = Elapsed + boss.Cooldown;
                        BossSlammed?.Invoke(actor.Telegraph.Center);
                        if (visible && actor.Telegraph.Contains(Position)) Damage(boss.Damage,stage);
                    }
                    else if (!actor.TelegraphActive && Elapsed >= actor.NextPulse && visible && distance <= boss.TriggerRadius)
                    {
                        actor.Telegraph = BossRules.Telegraph(boss,actor.Position,Position);
                        actor.TelegraphUntil = Elapsed + boss.Windup;
                        actor.TelegraphActive = true;
                    }
                }
                if (visible && distance < .9f && !wasWarning && !actor.TelegraphActive)
                    Damage(dt * (actor.Boss ? 24 : 12), stage);
                if (visible && distance < range)
                {
                    nearest = actor;
                    range = distance;
                }
            }
            nextShot -= dt;
            if (nearest == null || nextShot > 0 || Loadout.Health <= 0) return;
            float vehicle = vehicleRemaining > 0 ? VehicleFire[vehicleKind] : 0;
            nextShot = Math.Max(.24f, .7f - Loadout.Stats.power * .055f - vehicle);
            Fired?.Invoke(Position, nearest.Position, ShotStyle());
            Vector2 point = nearest.Position;
            Hit(nearest);
            if (Loadout.Stats.blast <= 0) return;
            for (int i = enemies.Count - 1; i >= 0; i--)
                if (enemies[i] != nearest && Vector2.Distance(enemies[i].Position, point) < 1.5f + Loadout.Stats.blast * .4f &&
                    (arena == null || !arena.Blocks(point, enemies[i].Position)))
                    Hit(enemies[i]);
        }

        private int ShotStyle()
        {
            var normal = new List<int>();
            var fused = new List<int>();
            foreach (int id in Loadout.Ranks.Keys)
                (id >= 110 ? fused : normal).Add(id);
            // Keys can reuse dictionary slots after crafting. Stable ordering keeps visuals
            // deterministic even after reconstructing the dictionary from a checkpoint.
            normal.Sort();
            fused.Sort();
            int serial = shotSequence++;
            if (fused.Count == 0) return normal.Count == 0 ? -1 : normal[serial % normal.Count];
            if (normal.Count == 0) return fused[serial % fused.Count];
            return serial % 2 == 0 ? fused[serial / 2 % fused.Count] : normal[serial / 2 % normal.Count];
        }

        private void Hit(Actor actor)
        {
            if (actor.Health <= 0) return;
            actor.Health -= Loadout.AttackDamage;
            if (actor.Health > 0) return;
            enemies.Remove(actor);
            Kills++;
            Echo.AddKill();
            growth.RegisterKill(actor.Boss, actor.Kind == ActorKind.Armored);
            Loadout.EarnCharge(2);
            Award(actor.Boss ? 1500 : 100);
            EnemyDefeated?.Invoke(actor.Position, actor.Boss, actor.Kind == ActorKind.Armored);
            AddItem(ActorKind.Experience, actor.Position);
            if (actor.Boss)
                for (int i = 0; i < 8; i++) AddItem(ActorKind.Experience, actor.Position + new Vector2(Range(2), Range(2)));
            if (loot.NextDouble() < DropChance(actor.Boss, actor.Kind == ActorKind.Armored))
            {
                AddItem(ActorKind.FusionCell, actor.Position).Variant = catalog.recipes[loot.Next(catalog.recipes.Length)].id;
                fusionDropAdded = true;
            }
            if (Mode == RunMode.Gate && actor.Boss)
                Cleared = true;
        }

        private void TrimFusionDrops()
        {
            if (!fusionDropAdded) return;
            fusionDropAdded = false;
            int count = 0;
            for (int i = items.Count - 1; i >= 0; i--)
                if (items[i].Kind == ActorKind.FusionCell && ++count > 8)
                    items.RemoveAt(i);
        }

        private void UpdateItems(float dt)
        {
            if (Elapsed >= nextEvent)
            {
                nextEvent += 20;
                if (random.NextDouble() < .55)
                    AddItem(ActorKind.Vehicle, Clamp(Position + new Vector2(Range(7), Range(7)), catalog.bounds)).Variant = random.Next(4);
                else
                    for (int i = 0; i < 12; i++)
                        AddItem(ActorKind.Experience, Clamp(Position + new Vector2(Range(6), Range(6)), catalog.bounds));
            }
            for (int i = items.Count - 1; i >= 0; i--)
            {
                Actor actor = items[i];
                Vector2 offset = Position - actor.Position;
                float distance = offset.Length();
                bool visible = arena == null || !arena.Blocks(actor.Position, Position);
                if (visible && actor.Kind == ActorKind.Crate && distance < 1f + Level * .12f)
                {
                    items.RemoveAt(i);
                    ItemPickedUp?.Invoke(ActorKind.Crate, actor.Position);
                    AddItem(ActorKind.Experience, actor.Position);
                    for (int e = enemies.Count - 1; e >= 0; e--)
                        if (Vector2.Distance(enemies[e].Position, actor.Position) < 2.2f &&
                            (arena == null || !arena.Blocks(actor.Position, enemies[e].Position))) Hit(enemies[e]);
                    Award(50);
                }
                else if (visible && actor.Kind == ActorKind.Vehicle && distance < 1.4f)
                {
                    vehicleKind = actor.Variant;
                    vehicleRemaining = VehicleTime[vehicleKind];
                    items.RemoveAt(i);
                    ItemPickedUp?.Invoke(ActorKind.Vehicle, actor.Position);
                }
                else if (actor.Kind == ActorKind.Experience || actor.Kind == ActorKind.FusionCell)
                {
                    bool cell = actor.Kind == ActorKind.FusionCell;
                    if (visible && distance < (cell ? .8f : .65f))
                    {
                        items.RemoveAt(i);
                        ItemPickedUp?.Invoke(actor.Kind, actor.Position);
                        if (cell)
                        {
                            bool upgraded = Loadout.PickUpCell(actor.Variant);
                            CellCollected?.Invoke(actor.Variant, upgraded);
                        }
                        else
                        {
                            growth.RegisterShard();
                            Collected++;
                            Loadout.EarnCharge(1);
                            Award(20);
                        }
                    }
                    else if (distance < Loadout.Stats.magnet)
                        {
                        Vector2 step = offset * Math.Min(1, dt * (cell ? 8f : 9f) / distance);
                        actor.Position = arena == null ? actor.Position + step : arena.Move(actor.Position, step, .19f);
                    }
                }
            }
        }

        private void RollOffers()
        {
            offers.Clear();
            OfferFrom(RunFocus.Assault);
            OfferFrom(RunFocus.Endurance);
            OfferFrom(RunFocus.Scavenge);
            // Exhausted categories cannot create duplicate offers or freeze the run.
            while (offers.Count < 3 && OfferFrom(RunFocus.Neutral)) { }
            Choosing = offers.Count > 0;
        }

        private bool OfferFrom(RunFocus focus)
        {
            int total = 0, picked = -1;
            for (int i = 0; i < catalog.abilities.Length; i++)
            {
                int rarity = catalog.abilities[i].rarity;
                if (!Loadout.CanAddAbility(i) || offers.Contains(i) ||
                    (focus != RunFocus.Neutral && RunGrowth.AbilityFocus(i) != focus) ||
                    (Level < 4 && rarity == 2)) continue;
                int weight = rarity == 2 ? 2 : rarity == 1 ? 5 : 7;
                total += weight;
                if (upgradeRandom.Next(total) < weight) picked = i;
            }
            if (picked < 0) return false;
            offers.Add(picked);
            return true;
        }

        private Actor AddItem(ActorKind kind, Vector2 position)
        {
            var actor = new Actor(++sequence, kind, Free(position, .19f, catalog.bounds));
            items.Add(actor);
            return actor;
        }

        private void Damage(float value, int stage)
        {
            float applied = value * (1f + .16f * MathF.Sqrt(stage)) * (1f - Loadout.Stats.armor);
            Loadout.Health = Math.Max(0, Loadout.Health - applied);
            if (applied > 0f) PlayerDamaged?.Invoke(applied);
        }

        private void Award(int value)
        {
            Combo = Math.Min(Combo + 1, 20);
            comboRemaining = 3;
            double points = value * (1 + Combo / 5) * (1f + Loadout.ScoreBonus * .1f);
            Score = (int)Math.Min(int.MaxValue, (double)Score + Math.Floor(points));
        }

        private static void Strengthen(Actor actor)
        {
            int bonus = actor.Boss ? 4 : 1;
            actor.Health += bonus;
            actor.Maximum += bonus;
        }

        private Vector2 Free(Vector2 p, float radius, float limit) => arena == null ? p : arena.FindFree(p, radius, limit);
        private static Vector2 Clamp(Vector2 v, float limit) => Vector2.Clamp(v, new Vector2(-limit), new Vector2(limit));
        private float Range(float radius) => (float)(random.NextDouble() * 2 - 1) * radius;
    }
}
