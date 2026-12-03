using System;

namespace OneMore.Core
{
    // JsonUtility serializes public fields (not dictionaries, properties or nullable structs).
    [Serializable]
    public sealed class RunCheckpoint
    {
        public const int CurrentVersion = 1;
        public int version;
        public string runId;
        public int biome, hero, gateRank, mode;
        public bool usesArena, usesSpawnLayout, paused, choosing, finished, cleared;
        public float x, z, headingX, headingZ, elapsed;
        public int sequence, waves, shotSequence, vehicleKind, score, kills, collected, combo;
        public float vehicleRemaining, nextSpawn, nextShot, comboRemaining, nextEvent;
        public bool bossSpawned, fusionDropAdded, wavePending;
        public float pendingX, pendingZ, waveDelay;
        public int previousSpawnIndex = -1;
        public bool hasLastWave;
        public float lastWaveX, lastWaveZ;
        public int lastWaveRole = -1;
        public long mainRandom, lootRandom, upgradeRandom, spawnRandom;
        public int[] offers;
        public RunActorSnapshot[] enemies, items;
        public RunGrowthSnapshot growth;
        public RunLoadoutSnapshot loadout;
        public RunEchoSnapshot echo;
        public bool resultRecorded;
        public RunRewardSnapshot reward;
    }

    [Serializable]
    public sealed class RunActorSnapshot
    {
        public int id, kind, variant;
        public float x, z, health, maximum, nextPulse;
        public bool telegraphActive;
        public float telegraphUntil;
        public BossTelegraph telegraph;
    }

    [Serializable]
    public sealed class RunRewardSnapshot
    {
        public int combat, survival, objective, firstGate, xp;
        public bool qualifies;
    }

    [Serializable]
    public sealed class RunGrowthSnapshot
    {
        public int level, points, focus, killsThisFocus, shardsThisFocus, shardPoints;
        public float nextUpgradeAt;
    }

    [Serializable]
    public sealed class RunLoadoutSnapshot
    {
        public int[] startingStats;
        public StatsDelta stats;
        public float remainingHealth;
        public int scoreBonus, charge;
        public int[] abilities, ranks;
    }

    // A versioned, explicit stream. Saving exact state avoids any framework-specific Random internals
    // or replay cost after an extended endless run. Existing calls use only Next(int)/NextDouble().
    internal sealed class CheckpointRandom : Random
    {
        private uint state;
        internal CheckpointRandom(int seed)
        {
            state = unchecked((uint)seed + 0x9e3779b9u);
            if (state == 0) state = 0x6d2b79f5u;
            Draw();
        }

        internal long State
        {
            get => state;
            set => state = (uint)value;
        }

        internal static bool ValidState(long value) => value > 0 && value <= uint.MaxValue;

        private uint Draw()
        {
            uint x = state;
            x ^= x << 13; x ^= x >> 17; x ^= x << 5;
            state = x;
            return x;
        }

        protected override double Sample() => Draw() * (1d / 4294967296d);
        public override double NextDouble() => Sample();

        public override int Next(int maxValue)
        {
            if (maxValue < 0) throw new ArgumentOutOfRangeException(nameof(maxValue));
            if (maxValue == 0) return 0;
            return (int)((ulong)Draw() * (uint)maxValue >> 32);
        }
    }
}
