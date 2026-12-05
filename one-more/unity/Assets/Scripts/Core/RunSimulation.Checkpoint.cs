using System;
using System.Collections.Generic;
using System.Numerics;

namespace OneMore.Core
{
    public sealed partial class RunSimulation
    {
        public RunCheckpoint CaptureCheckpoint() => new RunCheckpoint
        {
            version = RunCheckpoint.CurrentVersion, runId = RunId, biome = Biome,
            hero = Hero.id, gateRank = GateRank, mode = (int)Mode,
            usesArena = arena != null, usesSpawnLayout = spawnLayout != null,
            paused = Paused, choosing = Choosing, finished = Finished, cleared = Cleared,
            x = Position.X, z = Position.Y, headingX = heading.X, headingZ = heading.Y, elapsed = Elapsed,
            sequence = sequence, waves = waves, shotSequence = shotSequence, vehicleKind = vehicleKind,
            score = Score, kills = Kills, collected = Collected, combo = Combo,
            vehicleRemaining = vehicleRemaining, nextSpawn = nextSpawn, nextShot = nextShot,
            comboRemaining = comboRemaining, nextEvent = nextEvent, bossSpawned = bossSpawned,
            fusionDropAdded = fusionDropAdded, wavePending = wavePending,
            pendingX = pendingSpawn.X, pendingZ = pendingSpawn.Y, waveDelay = waveDelay,
            previousSpawnIndex = previousSpawn == null ? -1 : Array.IndexOf(spawnLayout.spawns, previousSpawn),
            hasLastWave = LastWavePoint.HasValue, lastWaveX = LastWavePoint.GetValueOrDefault().X,
            lastWaveZ = LastWavePoint.GetValueOrDefault().Y, lastWaveRole = LastWaveRole,
            mainRandom = random.State, lootRandom = loot.State, upgradeRandom = upgradeRandom.State, spawnRandom = spawnRandom.State,
            offers = offers.ToArray(), enemies = SaveActors(enemies), items = SaveActors(items),
            growth = growth.CaptureCheckpoint(), loadout = Loadout.CaptureCheckpoint(), echo = Echo.Capture(), resultRecorded = resultRecorded,
            reward = resultRecorded ? new RunRewardSnapshot
            {
                combat = recordedReward.Combat, survival = recordedReward.Survival, objective = recordedReward.Objective,
                firstGate = recordedReward.FirstGate, xp = recordedReward.HunterXp, qualifies = recordedReward.CountsForQuests
            } : null
        };

        public static bool TryRestore(RunCheckpoint saved, Catalog catalog, Profile profile,
            ArenaLayout arena, ArenaLayout spawnLayout, out RunSimulation run)
        {
            run = null;
            if (saved == null || catalog == null || profile == null || !catalog.IsPlayable() ||
                saved.version != RunCheckpoint.CurrentVersion || !Guid.TryParseExact(saved.runId, "N", out var id) ||
                id == Guid.Empty || saved.biome < 0 || saved.biome >= catalog.biomes.Length ||
                saved.hero < 0 || saved.hero >= catalog.heroes.Length || !profile.Owned.Contains(saved.hero) ||
                saved.mode < (int)RunMode.Endless || saved.mode > (int)RunMode.Gate ||
                saved.gateRank < 0 || saved.gateRank >= catalog.gateLevels.Length ||
                !RunLoadout.ValidStartingStats(saved.loadout))
                return false;
            var mode = (RunMode)saved.mode;
            if (!ValidTimer(saved.elapsed) || saved.elapsed < 0 ||
                (mode == RunMode.Sprint && saved.elapsed > InterfaceRules.SprintSeconds + .1f) ||
                (mode == RunMode.Gate && saved.elapsed > InterfaceRules.GateSeconds + .1f) ||
                ((mode == RunMode.Sprint && saved.elapsed >= InterfaceRules.SprintSeconds ||
                  mode == RunMode.Gate && saved.elapsed >= InterfaceRules.GateSeconds) && !saved.finished) ||
                saved.cleared && (!saved.finished || mode != RunMode.Gate) ||
                saved.finished && saved.choosing ||
                !WithinMap(saved.x, saved.z, catalog.bounds + .001f) ||
                !WithinMap(saved.headingX, saved.headingZ, 1.001f))
                return false;
            if (saved.sequence < 0 || saved.waves < 0 || saved.shotSequence < 0 || saved.score < 0 ||
                saved.kills < 0 || saved.collected < 0 || saved.combo < 0 || saved.combo > 20 ||
                saved.vehicleKind < 0 || saved.vehicleKind >= VehicleTime.Length ||
                !ValidTimer(saved.vehicleRemaining) || saved.vehicleRemaining < -.051f || saved.vehicleRemaining > MaxVehicleTime + .05f ||
                !ValidTimer(saved.nextSpawn) || !ValidTimer(saved.nextShot) || !ValidTimer(saved.comboRemaining) ||
                !ValidTimer(saved.nextEvent) || saved.nextEvent <= 0 || saved.nextEvent > saved.elapsed + 20.1f ||
                !WithinMap(saved.pendingX, saved.pendingZ, catalog.bounds) || !ValidTimer(saved.waveDelay) ||
                saved.waveDelay < -.051f || saved.waveDelay > WarningSeconds ||
                saved.wavePending && (!saved.usesSpawnLayout || saved.waveDelay <= 0) ||
                saved.lastWaveRole < -1 || saved.lastWaveRole > 2 ||
                saved.hasLastWave && (!saved.usesSpawnLayout || saved.lastWaveRole < 0 ||
                    !WithinMap(saved.lastWaveX, saved.lastWaveZ, catalog.bounds)) ||
                !saved.hasLastWave && saved.lastWaveRole != -1 ||
                !CheckpointRandom.ValidState(saved.mainRandom) || !CheckpointRandom.ValidState(saved.lootRandom) ||
                !CheckpointRandom.ValidState(saved.upgradeRandom) || !CheckpointRandom.ValidState(saved.spawnRandom) ||
                !ValidReward(saved))
                return false;

            var restored = new RunSimulation(catalog, mode, saved.biome, 0, saved.gateRank,
                saved.usesArena ? arena : null, saved.usesSpawnLayout ? spawnLayout ?? arena : null,
                saved.runId, saved.hero, saved.loadout.startingStats, false);
            if (saved.usesArena != (restored.arena != null) || saved.usesSpawnLayout != (restored.spawnLayout != null) ||
                !restored.growth.TryLoadCheckpoint(saved.growth, saved.elapsed, saved.kills, saved.collected) ||
                !restored.Loadout.TryLoadCheckpoint(saved.loadout) || !restored.Echo.TryLoad(saved.echo,catalog.bounds,saved.kills) ||
                !saved.finished && restored.Loadout.Health <= 0 ||
                restored.arena != null && !restored.arena.IsFree(new Vector2(saved.x, saved.z), PlayerRadius - .001f))
                return false;

            if (saved.previousSpawnIndex < -1 ||
                saved.previousSpawnIndex >= (restored.spawnLayout?.spawns.Length ?? 0) ||
                saved.wavePending && saved.previousSpawnIndex < 0)
                return false;
            if (saved.previousSpawnIndex >= 0)
            {
                restored.previousSpawn = restored.spawnLayout.spawns[saved.previousSpawnIndex];
                if (saved.wavePending &&
                    Vector2.DistanceSquared(new Vector2(saved.pendingX, saved.pendingZ), restored.previousSpawn.Point) > .0001f)
                    return false;
            }
            if (saved.hasLastWave)
            {
                var last = new Vector2(saved.lastWaveX, saved.lastWaveZ);
                if (!Array.Exists(restored.spawnLayout.spawns, p =>
                        p.role == saved.lastWaveRole && Vector2.DistanceSquared(p.Point,last) < .0001f))
                    return false;
                restored.LastWavePoint = last;
                restored.LastWaveRole = saved.lastWaveRole;
            }
            if (saved.offers == null || saved.offers.Length > 3 || saved.choosing && saved.offers.Length == 0)
                return false;
            foreach (int offer in saved.offers)
            {
                if (offer < 0 || offer >= catalog.abilities.Length || restored.offers.Contains(offer) ||
                    saved.choosing && !restored.Loadout.CanAddAbility(offer)) return false;
                restored.offers.Add(offer);
            }

            var ids = new HashSet<int>();
            if (!restored.LoadActors(saved.enemies, restored.enemies, saved.sequence, ids, true) ||
                !restored.LoadActors(saved.items, restored.items, saved.sequence, ids, false)) return false;
            restored.Position = new Vector2(saved.x, saved.z);
            restored.heading = new Vector2(saved.headingX, saved.headingZ);
            restored.Elapsed = saved.elapsed;
            restored.Paused = saved.paused;
            restored.Choosing = saved.choosing;
            restored.Finished = saved.finished;
            restored.Cleared = saved.cleared;
            restored.Score = saved.score;
            restored.Kills = saved.kills;
            restored.Collected = saved.collected;
            restored.Combo = saved.combo;
            restored.sequence = saved.sequence;
            restored.waves = saved.waves;
            restored.shotSequence = saved.shotSequence;
            restored.vehicleKind = saved.vehicleKind;
            restored.vehicleRemaining = saved.vehicleRemaining;
            restored.nextSpawn = saved.nextSpawn;
            restored.nextShot = saved.nextShot;
            restored.comboRemaining = saved.comboRemaining;
            restored.nextEvent = saved.nextEvent;
            restored.bossSpawned = saved.bossSpawned;
            restored.fusionDropAdded = saved.fusionDropAdded;
            restored.wavePending = saved.wavePending;
            restored.pendingSpawn = new Vector2(saved.pendingX, saved.pendingZ);
            restored.waveDelay = saved.waveDelay;
            restored.random.State = saved.mainRandom;
            restored.loot.State = saved.lootRandom;
            restored.upgradeRandom.State = saved.upgradeRandom;
            restored.spawnRandom.State = saved.spawnRandom;
            restored.resultRecorded = saved.resultRecorded;
            if (saved.resultRecorded)
            {
                var r = saved.reward;
                restored.recordedReward = new RunReward(r.combat, r.survival, r.objective, r.firstGate, r.xp, r.qualifies);
            }
            run = restored;
            return true;
        }

        private static bool ValidReward(RunCheckpoint saved)
        {
            if (!saved.resultRecorded) return true;
            var r = saved.reward;
            return saved.finished && r != null && r.combat >= 0 && r.combat <= 120 &&
                r.survival >= 0 && r.survival <= 72 && r.objective >= 0 && r.objective <= 135 &&
                r.firstGate >= 0 && r.firstGate <= 240 && r.xp >= 0 && r.xp <= 720;
        }

        private static bool ValidTimer(float value) => float.IsFinite(value) && Math.Abs(value) < 10000000f;

        private static bool WithinMap(float x, float z, float max) =>
            float.IsFinite(x) && float.IsFinite(z) && Math.Abs(x) <= max && Math.Abs(z) <= max;

        private static RunActorSnapshot[] SaveActors(List<Actor> source)
        {
            var result = new RunActorSnapshot[source.Count];
            for (int i = 0; i < result.Length; i++)
            {
                var a = source[i];
                result[i] = new RunActorSnapshot
                {
                    id = a.Id, kind = (int)a.Kind, variant = a.Variant, x = a.Position.X, z = a.Position.Y,
                    health = a.Health, maximum = a.Maximum, nextPulse = a.NextPulse,
                    telegraphActive = a.TelegraphActive,
                    telegraphUntil = a.TelegraphActive ? a.TelegraphUntil : 0f,
                    telegraph = a.TelegraphActive ? a.Telegraph : default
                };
            }
            return result;
        }

        private bool LoadActors(RunActorSnapshot[] source, List<Actor> target, int maxId, HashSet<int> ids, bool hostiles)
        {
            if (source == null || source.Length > (hostiles ? 101 : 20000)) return false;
            int first = hostiles ? (int)ActorKind.Enemy : (int)ActorKind.Crate;
            int last = hostiles ? (int)ActorKind.Inferno : (int)ActorKind.Vehicle;
            foreach (var a in source)
            {
                if (a == null || a.id <= 0 || a.id > maxId || !ids.Add(a.id) ||
                    a.kind < first || a.kind > last || !WithinMap(a.x, a.z, catalog.bounds + 8f) ||
                    !float.IsFinite(a.health) || !float.IsFinite(a.maximum) ||
                    a.health < 0 || a.maximum < a.health || a.maximum > 100000 ||
                    hostiles && a.health <= 0 || !ValidTimer(a.nextPulse))
                    return false;
                var kind = (ActorKind)a.kind;
                if (!ValidTimer(a.telegraphUntil) || a.telegraphUntil < 0 ||
                    a.telegraphActive && (kind < ActorKind.Overlord || kind > ActorKind.Inferno ||
                        !a.telegraph.IsValid() || !WithinMap(a.telegraph.centerX,a.telegraph.centerZ,catalog.bounds + 8f)))
                    return false;
                if (kind == ActorKind.Vehicle ? a.variant < 0 || a.variant >= VehicleTime.Length
                    : kind == ActorKind.FusionCell ? catalog.Recipe(a.variant) == null : a.variant != 0)
                    return false;
                target.Add(new Actor(a.id, kind, new Vector2(a.x, a.z))
                {
                    Variant = a.variant, Health = a.health, Maximum = a.maximum, NextPulse = a.nextPulse,
                    TelegraphActive = a.telegraphActive,
                    TelegraphUntil = a.telegraphActive ? a.telegraphUntil : 0f,
                    Telegraph = a.telegraphActive ? a.telegraph : default
                });
            }
            return true;
        }
    }
}
