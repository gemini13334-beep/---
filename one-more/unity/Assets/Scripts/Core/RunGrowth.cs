using System;

namespace OneMore.Core
{
    public enum RunFocus { Neutral, Assault, Endurance, Scavenge }

    // This is only the temporary run curve; profile levels and saved attributes are separate.
    public sealed class RunGrowth
    {
        public const int MaxLevel = 18;
        public int Level { get; private set; } = 1;
        public int Points { get; private set; }
        public float NextUpgradeAt { get; private set; } = 12f;
        public RunFocus Focus { get; private set; }
        public int Required => Level >= MaxLevel ? 0 : RequiredFor(Level);
        private int killsThisFocus, shardsThisFocus, shardPoints;
        public static int RequiredFor(int level) => 7 + (Math.Max(1, level) - 1) * 3;
        public static int AbilityLimit(int rarity) => rarity == 2 ? 2 : 3;

        public static RunFocus AbilityFocus(int id)
        {
            switch (id)
            {
                case 0: case 3: case 4: case 10: case 13: return RunFocus.Assault;
                case 5: case 7: case 8: case 11: case 14: case 15: return RunFocus.Endurance;
                case 1: case 2: case 6: case 9: case 12: return RunFocus.Scavenge;
                default: return RunFocus.Neutral;
            }
        }

        public void ChooseFocus(RunFocus focus)
        {
            if (Focus == focus) return;
            Focus = focus;
            killsThisFocus = 0;
            shardsThisFocus = 0;
        }

        private void Add(int value)
        {
            if (Level >= MaxLevel) return;
            // Carry progress across a cooldown without banking a long queue of instant upgrades.
            Points = Math.Min(Required + RequiredFor(Level + 1), Points + value);
        }

        public void RegisterKill(bool boss, bool armored)
        {
            int amount = boss ? 4 : armored ? 2 : 1;
            if (Focus == RunFocus.Assault && ++killsThisFocus % 4 == 0) amount++;
            Add(amount);
        }

        public void RegisterShard()
        {
            if (Level >= MaxLevel) return;
            int limit = Focus == RunFocus.Scavenge ? Required / 2 : Required / 3;
            if (shardPoints >= limit) return;
            if (Focus != RunFocus.Scavenge && ++shardsThisFocus % 2 != 0) return;
            shardPoints++;
            Add(1);
        }

        internal RunGrowthSnapshot CaptureCheckpoint() => new RunGrowthSnapshot
        {
            level = Level, points = Points, focus = (int)Focus, nextUpgradeAt = NextUpgradeAt,
            killsThisFocus = killsThisFocus, shardsThisFocus = shardsThisFocus, shardPoints = shardPoints
        };

        internal bool TryLoadCheckpoint(RunGrowthSnapshot saved, float elapsed, int kills, int shards)
        {
            if (saved == null || saved.level < 1 || saved.level > MaxLevel || saved.points < 0 ||
                saved.points > (saved.level == MaxLevel ? 0 : RequiredFor(saved.level) + RequiredFor(saved.level + 1)) ||
                saved.focus < (int)RunFocus.Neutral || saved.focus > (int)RunFocus.Scavenge ||
                !float.IsFinite(saved.nextUpgradeAt) || saved.nextUpgradeAt < 12f || saved.nextUpgradeAt > elapsed + 20f ||
                saved.killsThisFocus < 0 || saved.killsThisFocus > kills || saved.shardsThisFocus < 0 ||
                saved.shardsThisFocus > shards || saved.shardPoints < 0 || saved.shardPoints > RequiredFor(saved.level) / 2)
                return false;
            Level = saved.level;
            Points = saved.points;
            Focus = (RunFocus)saved.focus;
            NextUpgradeAt = saved.nextUpgradeAt;
            killsThisFocus = saved.killsThisFocus;
            shardsThisFocus = saved.shardsThisFocus;
            shardPoints = saved.shardPoints;
            return true;
        }

        public bool TryAdvance(float elapsed)
        {
            if (Level >= MaxLevel || !float.IsFinite(elapsed) || elapsed < NextUpgradeAt || Points < Required)
                return false;
            Points -= Required;
            Level++;
            shardPoints = 0;
            NextUpgradeAt = elapsed + Math.Min(19f, 10f + Level);
            if (Level >= MaxLevel) Points = 0;
            return true;
        }
    }
}
