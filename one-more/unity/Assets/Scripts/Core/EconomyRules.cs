using System;

namespace OneMore.Core
{
    public readonly struct RunReward
    {
        public readonly int Combat, Survival, Objective, FirstGate, HunterXp;
        public readonly bool CountsForQuests;
        public int Credits => Combat + Survival + Objective + FirstGate;
        internal RunReward(int combat, int survival, int objective, int firstGate, int xp, bool qualifies)
        {
            Combat = combat; Survival = survival; Objective = objective; FirstGate = firstGate;
            HunterXp = xp; CountsForQuests = qualifies;
        }
    }

    public static class EconomyRules
    {
        public const int MaxHunterLevel = 1000;
        public const int MaxStatPoints = 3000;
        public const int MaxQuestTier = 1000;
        public const long MaxQuestProgress = 1000000000;
        public const int StartingCharge = 12;
        public const int MaxCharge = 99;
        public const int PaidSynthesisRanks = 3;
        private static readonly int[] QuestBases = { 20, 3, 5000 };
        private static readonly int[] StatCaps = { 100, 100, 80, 75, 70 };
        public static int StatCap(int stat) => StatCaps[stat];
        public static int QuestCount => QuestBases.Length;

        public static int HeroPrice(HeroSpec hero) =>
            hero.cost <= 0 ? 0 : (60 + hero.cost * 3 / 5 + 2) / 5 * 5;

        public static int CraftPrice(RecipeSpec recipe, int rank) =>
            18 + Math.Clamp((recipe.cost - 300) / 12, 0, 20) + Math.Clamp(rank, 0, PaidSynthesisRanks) * 8;

        public static int HunterThreshold(int level) =>
            level >= MaxHunterLevel ? MaxHunterLevel * 100
                : level <= 20 ? 65 + Math.Max(1, level) * 45 : 965 + (level - 20) * 70;

        public static long QuestTarget(int index, long claimed)
        {
            long tier = Math.Clamp(claimed, 0, MaxQuestTier);
            return QuestBases[index] * (1 + tier + tier / 5);
        }

        public static int QuestCredits(int index, long claimed) =>
            (50 + index * 10) + 12 * (int)Math.Clamp(claimed, 0, 20);

        public static int QuestXp(int index, long claimed) =>
            (110 + index * 15) + 30 * (int)Math.Clamp(claimed, 0, 40);

        public static int GateWinBonus(int gateRank) => 45 + Math.Clamp(gateRank, 0, 6) * 15;
        public static int GateFirstClearBonus(int gateRank) => 90 + Math.Clamp(gateRank, 0, 6) * 25;

        public static RunReward Settlement(RunMode mode, float elapsed, int kills, int shards, int score,
            int gateRank, bool cleared, bool firstGate)
        {
            elapsed = float.IsFinite(elapsed) ? Math.Clamp(elapsed, 0f, 600f) : 0f;
            kills = Math.Clamp(kills, 0, 1000000);
            shards = Math.Clamp(shards, 0, 1000000);
            score = Math.Max(0, score);
            bool gate = mode == RunMode.Gate && cleared;
            bool sprint = mode == RunMode.Sprint && elapsed >= InterfaceRules.SprintSeconds;
            bool active = kills > 0 || shards >= 3;
            if (!(gate || (active && (sprint || elapsed >= 12f)))) return default;
            int combat = Math.Min(120, kills * 2 + shards / 2 + score / 160);
            int survival = Math.Min(72, (int)elapsed / 10 * 6);
            int objective = gate ? GateWinBonus(gateRank) : sprint ? 40
                : mode == RunMode.Endless ? Math.Min(3, (int)elapsed / 90) * 12 : 0;
            int first = gate && firstGate ? GateFirstClearBonus(gateRank) : 0;
            int xp = 35 + Math.Min(220, kills * 4 + score / 100) + Math.Min(90, (int)elapsed)
                + objective + first;
            return new RunReward(combat, survival, objective, first, xp, true);
        }

        public static long AddBounded(long previous, long value, long cap = long.MaxValue) =>
            previous >= cap || value >= cap - previous ? cap : previous + value;
    }
}
